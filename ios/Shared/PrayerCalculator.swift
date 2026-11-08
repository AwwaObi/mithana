import Foundation

/// Offline prayer-time calculation (same astronomy as PrayTimes.org and the Android app).
///
/// The app follows the official Saudi times only: Umm al-Qura — Fajr at 18.5°, Isha 90 minutes
/// after Maghrib (120 in Ramadan), Asr by the majority opinion.
enum PrayerCalculator {
    private static let riseSetAngle = 0.833
    private static let fajrAngle = 18.5
    private static let ishaMinutes = 90.0

    /// Times for the calendar day that contains `day` in `timeZone`, rounded to the minute:
    /// Fajr, sunrise, Dhuhr, Asr, Maghrib, Isha.
    static func compute(day: Date, lat: Double, lng: Double, timeZone: TimeZone, ramadan: Bool) -> [Date] {
        var cal = Calendar(identifier: .gregorian)
        cal.timeZone = timeZone
        let c = cal.dateComponents([.year, .month, .day], from: day)
        let year = c.year ?? 2000, month = c.month ?? 1, dayOfMonth = c.day ?? 1
        let noon = cal.date(from: DateComponents(year: year, month: month, day: dayOfMonth, hour: 12)) ?? day
        let tz = Double(timeZone.secondsFromGMT(for: noon)) / 3600
        let jd = julian(year, month, dayOfMonth) - lng / (15 * 24)
        let shift = tz - lng / 15

        var fajr = sunAngleTime(jd, lat, fajrAngle, 5.0 / 24, ccw: true) + shift
        let sunrise = sunAngleTime(jd, lat, riseSetAngle, 6.0 / 24, ccw: true) + shift
        let dhuhr = midDay(jd, 12.0 / 24) + shift
        let asr = asrTime(jd, lat, 1, 13.0 / 24) + shift
        let sunset = sunAngleTime(jd, lat, riseSetAngle, 18.0 / 24, ccw: false) + shift

        let night = fixHour(sunrise - sunset)
        if fajr.isNaN { fajr = sunrise - night * fajrAngle / 60 }
        let isha = sunset + (ishaMinutes + (ramadan ? 30 : 0)) / 60

        // Midnight of that day (Saudi Arabia has no daylight saving, so noon's offset holds all day).
        let base = noon.timeIntervalSince1970 - 12 * 3600
        return [fajr, sunrise, dhuhr, asr, sunset, isha].map { hours in
            Date(timeIntervalSince1970: base + (hours * 60).rounded() * 60)
        }
    }

    // MARK: - Astronomy

    private static func julian(_ year: Int, _ month: Int, _ day: Int) -> Double {
        var y = Double(year), m = Double(month)
        if m <= 2 {
            y -= 1
            m += 12
        }
        let a = floor(y / 100)
        let b = 2 - a + floor(a / 4)
        return floor(365.25 * (y + 4716)) + floor(30.6001 * (m + 1)) + Double(day) + b - 1524.5
    }

    /// Declination and equation of time.
    private static func sunPosition(_ jd: Double) -> (decl: Double, eqt: Double) {
        let d = jd - 2451545.0
        let g = fixAngle(357.529 + 0.98560028 * d)
        let q = fixAngle(280.459 + 0.98564736 * d)
        let l = fixAngle(q + 1.915 * dsin(g) + 0.020 * dsin(2 * g))
        let e = 23.439 - 0.00000036 * d
        let ra = darctan2(dcos(e) * dsin(l), dcos(l)) / 15
        let eqt = q / 15 - fixHour(ra)
        let decl = darcsin(dsin(e) * dsin(l))
        return (decl, eqt)
    }

    private static func midDay(_ jd: Double, _ t: Double) -> Double {
        fixHour(12 - sunPosition(jd + t).eqt)
    }

    private static func sunAngleTime(_ jd: Double, _ lat: Double, _ angle: Double, _ t: Double, ccw: Bool) -> Double {
        let decl = sunPosition(jd + t).decl
        let noon = midDay(jd, t)
        let tt = darccos((-dsin(angle) - dsin(decl) * dsin(lat)) / (dcos(decl) * dcos(lat))) / 15
        return noon + (ccw ? -tt : tt)
    }

    private static func asrTime(_ jd: Double, _ lat: Double, _ factor: Double, _ t: Double) -> Double {
        let decl = sunPosition(jd + t).decl
        let angle = -darccot(factor + dtan(abs(lat - decl)))
        return sunAngleTime(jd, lat, angle, t, ccw: false)
    }

    private static func rad(_ d: Double) -> Double { d * .pi / 180 }
    private static func deg(_ r: Double) -> Double { r * 180 / .pi }
    private static func dsin(_ d: Double) -> Double { sin(rad(d)) }
    private static func dcos(_ d: Double) -> Double { cos(rad(d)) }
    private static func dtan(_ d: Double) -> Double { tan(rad(d)) }
    private static func darcsin(_ x: Double) -> Double { deg(asin(x)) }
    private static func darccos(_ x: Double) -> Double { deg(acos(x)) }
    private static func darctan2(_ y: Double, _ x: Double) -> Double { deg(atan2(y, x)) }
    private static func darccot(_ x: Double) -> Double { deg(atan(1 / x)) }
    private static func fixAngle(_ a: Double) -> Double { a - 360 * floor(a / 360) }
    private static func fixHour(_ a: Double) -> Double { a - 24 * floor(a / 24) }
}
