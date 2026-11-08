import Foundation

enum Prayer: Int, CaseIterable, Identifiable {
    case fajr, sunrise, dhuhr, asr, maghrib, isha

    var id: Int { rawValue }

    var title: String {
        ["الفجر", "الشروق", "الظهر", "العصر", "المغرب", "العشاء"][rawValue]
    }

    var symbol: String {
        switch self {
        case .fajr: return "sun.haze"
        case .sunrise: return "sunrise"
        case .dhuhr: return "sun.max"
        case .asr: return "sun.min"
        case .maghrib: return "sunset"
        case .isha: return "moon.stars"
        }
    }

    /// Iqama delay followed in Saudi mosques (Ministry of Islamic Affairs); none for sunrise.
    var iqamaMinutes: Int? {
        switch self {
        case .fajr: return 25
        case .sunrise: return nil
        case .dhuhr, .asr, .isha: return 20
        case .maghrib: return 10
        }
    }
}

struct NextPrayer: Equatable {
    let prayer: Prayer
    let time: Date
}

struct IqamaWindow {
    let prayer: Prayer
    let adhan: Date
    let iqama: Date
}

/// Prayer times for the chosen place, plus the date and time text shown everywhere.
enum Times {
    static func calendar(_ place: Place = Store.place) -> Calendar {
        var c = Calendar(identifier: .gregorian)
        c.timeZone = place.timeZone
        return c
    }

    static func times(on day: Date, place: Place = Store.place) -> [Date] {
        PrayerCalculator.compute(
            day: day, lat: place.lat, lng: place.lng, timeZone: place.timeZone,
            ramadan: isRamadan(day, place: place)
        )
    }

    /// The next prayer (sunrise is skipped, it is not a prayer).
    static func next(after now: Date = Date(), place: Place = Store.place) -> NextPrayer {
        let t = times(on: now, place: place)
        for p in Prayer.allCases where p != .sunrise && t[p.rawValue] > now {
            return NextPrayer(prayer: p, time: t[p.rawValue])
        }
        let tomorrow = calendar(place).date(byAdding: .day, value: 1, to: now) ?? now.addingTimeInterval(86_400)
        return NextPrayer(prayer: .fajr, time: times(on: tomorrow, place: place)[Prayer.fajr.rawValue])
    }

    /// The prayer before `next` (sunrise skipped), for the progress bar between prayers.
    static func previous(before next: NextPrayer, place: Place = Store.place) -> Date {
        let t = times(on: next.time, place: place)
        if let i = (0..<next.prayer.rawValue).reversed().first(where: { $0 != Prayer.sunrise.rawValue }) {
            return t[i]
        }
        let yesterday = calendar(place).date(byAdding: .day, value: -1, to: next.time) ?? next.time
        return times(on: yesterday, place: place)[Prayer.isha.rawValue]
    }

    static func isFriday(_ date: Date, place: Place = Store.place) -> Bool {
        calendar(place).component(.weekday, from: date) == 6
    }

    /// Dhuhr is called Jumu'ah on Fridays.
    static func name(_ p: Prayer, on date: Date, place: Place = Store.place) -> String {
        p == .dhuhr && isFriday(date, place: place) ? "الجمعة" : p.title
    }

    /// Iqama time, or nil for sunrise and for Friday (Jumu'ah follows the khutbah).
    static func iqama(_ p: Prayer, adhan: Date, place: Place = Store.place) -> Date? {
        guard let minutes = p.iqamaMinutes else { return nil }
        if p == .dhuhr && isFriday(adhan, place: place) { return nil }
        return adhan.addingTimeInterval(Double(minutes) * 60)
    }

    /// A prayer whose adhan has passed but whose iqama hasn't yet.
    static func currentIqama(now: Date = Date(), place: Place = Store.place) -> IqamaWindow? {
        let t = times(on: now, place: place)
        for p in Prayer.allCases {
            guard let iq = iqama(p, adhan: t[p.rawValue], place: place) else { continue }
            if now >= t[p.rawValue] && now < iq {
                return IqamaWindow(prayer: p, adhan: t[p.rawValue], iqama: iq)
            }
        }
        return nil
    }

    // MARK: - Text

    /// Arabic text (ص / م, Arabic month names) with Latin digits.
    static let arabic = Locale(identifier: "ar@numbers=latn")

    private static func formatter(_ pattern: String, place: Place, hijri: Bool = false) -> DateFormatter {
        let f = DateFormatter()
        f.locale = arabic
        f.timeZone = place.timeZone
        if hijri {
            var c = Calendar(identifier: .islamicUmmAlQura)
            c.timeZone = place.timeZone
            f.calendar = c
        } else {
            f.calendar = calendar(place)
        }
        f.dateFormat = pattern
        return f
    }

    static func time(_ date: Date, ampm: Bool = false, place: Place = Store.place) -> String {
        let pattern = Store.use24h ? "HH:mm" : (ampm ? "h:mm a" : "h:mm")
        return formatter(pattern, place: place).string(from: date)
    }

    private static func noon(_ day: Date, place: Place) -> Date {
        calendar(place).date(bySettingHour: 12, minute: 0, second: 0, of: day) ?? day
    }

    static func isRamadan(_ day: Date, place: Place = Store.place) -> Bool {
        var c = Calendar(identifier: .islamicUmmAlQura)
        c.timeZone = place.timeZone
        return c.component(.month, from: noon(day, place: place)) == 9
    }

    /// e.g. "13 جمادى الأولى 1448 هـ", or without the year for small widgets.
    static func hijri(_ day: Date, withYear: Bool = true, place: Place = Store.place) -> String {
        let text = formatter(withYear ? "d MMMM y" : "d MMMM", place: place, hijri: true)
            .string(from: noon(day, place: place))
        return withYear ? text + " هـ" : text
    }

    static func dayName(_ day: Date, place: Place = Store.place) -> String {
        formatter("EEEE", place: place).string(from: day)
    }

    /// e.g. "24 أكتوبر 2026"
    static func gregorian(_ day: Date, withYear: Bool = true, place: Place = Store.place) -> String {
        formatter(withYear ? "d MMMM y" : "d MMMM", place: place).string(from: day)
    }

    /// e.g. "السبت · 13 جمادى الأولى 1448 هـ"
    static func header(_ day: Date, place: Place = Store.place) -> String {
        "\(dayName(day, place: place)) · \(hijri(day, place: place))"
    }

    /// Latin → Arabic-Indic digits (٠١٢٣…), for widgets that ask for them.
    static func digits(_ text: String, arabic: Bool) -> String {
        guard arabic else { return text }
        let map: [Character: Character] = [
            "0": "٠", "1": "١", "2": "٢", "3": "٣", "4": "٤",
            "5": "٥", "6": "٦", "7": "٧", "8": "٨", "9": "٩",
        ]
        return String(text.map { map[$0] ?? $0 })
    }

    /// "1:05:09" style countdown text for places that can't use a live timer.
    static func countdown(from now: Date, to target: Date) -> String {
        let s = max(0, Int(target.timeIntervalSince(now)))
        return String(format: "%d:%02d:%02d", s / 3600, s / 60 % 60, s % 60)
    }
}
