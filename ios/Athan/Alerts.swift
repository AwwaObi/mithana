import Foundation
import UserNotifications

/// Plans adhan, reminder and iqama notifications.
///
/// iOS keeps at most 64 pending notifications per app, so only the next few days are planned;
/// they are topped up whenever the app opens, and a last notification asks to open it.
enum Alerts {
    static let limit = 63  // + 1 "open the app" reminder

    struct Event {
        enum Kind: String { case adhan, reminder, iqama }
        let date: Date
        let prayer: Prayer
        /// Adhan time for adhan and reminder, iqama time for iqama.
        let prayerTime: Date
        let kind: Kind
    }

    static func refresh() {
        Task { await reschedule() }
    }

    static func requestPermission() async -> Bool {
        let center = UNUserNotificationCenter.current()
        let granted = (try? await center.requestAuthorization(options: [.alert, .sound, .badge])) ?? false
        return granted
    }

    static func isAllowed() async -> Bool {
        let status = await UNUserNotificationCenter.current().notificationSettings().authorizationStatus
        return status == .authorized || status == .provisional || status == .ephemeral
    }

    /// Sunrise is off by default: it is not a prayer.
    static func isOn(_ p: Prayer) -> Bool {
        let key = Keys.prayerOn(p)
        if Store.defaults.object(forKey: key) == nil { return p != .sunrise }
        return Store.defaults.bool(forKey: key)
    }

    static func events(from now: Date = Date(), days: Int = 10) -> [Event] {
        let place = Store.place
        let reminder = Store.defaults.integer(forKey: Keys.reminder)
        let iqamaOn = Store.defaults.bool(forKey: Keys.iqamaAlert)
        let cal = Times.calendar(place)
        var list: [Event] = []
        for offset in 0..<days {
            guard let day = cal.date(byAdding: .day, value: offset, to: now) else { continue }
            let t = Times.times(on: day, place: place)
            for p in Prayer.allCases where isOn(p) {
                let at = t[p.rawValue]
                list.append(Event(date: at, prayer: p, prayerTime: at, kind: .adhan))
                if reminder > 0 && p != .sunrise {
                    let before = at.addingTimeInterval(-Double(reminder) * 60)
                    list.append(Event(date: before, prayer: p, prayerTime: at, kind: .reminder))
                }
                if iqamaOn, let iq = Times.iqama(p, adhan: at, place: place) {
                    list.append(Event(date: iq, prayer: p, prayerTime: iq, kind: .iqama))
                }
            }
        }
        return list.filter { $0.date > now.addingTimeInterval(1) }.sorted { $0.date < $1.date }
    }

    static func reschedule() async {
        let center = UNUserNotificationCenter.current()
        center.removeAllPendingNotificationRequests()
        guard Store.defaults.bool(forKey: Keys.alertsOn), await isAllowed() else { return }

        let all = events()
        let planned = Array(all.prefix(limit))
        for e in planned {
            try? await center.add(request(for: e))
        }
        if all.count > planned.count, planned.count > 8 {
            // About a day before the planned alerts run out.
            let content = UNMutableNotificationContent()
            content.title = "افتح تطبيق الأذان"
            content.body = "عشان تستمر تنبيهات الأذان للأيام الجاية"
            content.sound = .default
            let at = planned[planned.count - 8].date.addingTimeInterval(120)
            try? await center.add(UNNotificationRequest(identifier: "athan.renew", content: content, trigger: trigger(at)))
        }
    }

    /// The next planned alert, for the alerts screen.
    static func describeNext() -> String {
        guard let e = events(days: 2).first else { return "لا يوجد — فعّل صلاة واحدة على الأقل" }
        let place = Store.place
        let name = Times.name(e.prayer, on: e.prayerTime, place: place)
        let what: String
        switch e.kind {
        case .iqama: what = "إقامة \(name)"
        case .reminder: what = "تذكير \(name)"
        case .adhan: what = e.prayer == .sunrise ? "الشروق" : "أذان \(name)"
        }
        let today = Times.calendar(place).isDate(e.date, inSameDayAs: Date())
        return "\(what) · \(today ? "" : "غداً ")\(Times.time(e.date, ampm: true, place: place))"
    }

    /// A test alert in 5 seconds with the sound chosen for the next prayer.
    static func test() async {
        guard await requestPermission() else { return }
        let next = Times.next()
        let e = Event(date: Date().addingTimeInterval(5), prayer: next.prayer, prayerTime: next.time, kind: .adhan)
        let r = request(for: e)
        let test = UNNotificationRequest(
            identifier: "athan.test",
            content: r.content,
            trigger: UNTimeIntervalNotificationTrigger(timeInterval: 5, repeats: false)
        )
        try? await UNUserNotificationCenter.current().add(test)
    }

    // MARK: - Building notifications

    static func request(for e: Event) -> UNNotificationRequest {
        let place = Store.place
        let name = Times.name(e.prayer, on: e.prayerTime, place: place)
        let time = Times.time(e.prayerTime, ampm: true, place: place)
        let content = UNMutableNotificationContent()
        content.threadIdentifier = "athan"
        switch e.kind {
        case .adhan where e.prayer == .sunrise:
            content.title = "حان وقت الشروق"
            content.body = "\(place.name) · \(time)"
            content.sound = chimeSound()
        case .adhan:
            content.title = "حان الآن وقت أذان \(name)"
            content.body = "\(place.name) · \(time)"
            let chosen = adhanSound(for: e.prayer)
            content.sound = chosen.sound
            if let key = chosen.key {
                content.userInfo = ["sound": key, "long": chosen.long, "at": e.date.timeIntervalSince1970]
            }
        case .reminder:
            let minutes = Int((e.prayerTime.timeIntervalSince(e.date) / 60).rounded())
            content.title = "بقي \(minutes) دقيقة على أذان \(name)"
            content.body = "الأذان الساعة \(time)"
            content.sound = chimeSound()
        case .iqama:
            content.title = "حان وقت إقامة صلاة \(name)"
            content.body = "الإقامة الساعة \(time)"
            content.sound = chimeSound()
        }
        let id = "athan.\(e.kind.rawValue).\(Int(e.date.timeIntervalSince1970))"
        return UNNotificationRequest(identifier: id, content: content, trigger: trigger(e.date))
    }

    private static func trigger(_ date: Date) -> UNCalendarNotificationTrigger {
        let parts = Calendar.current.dateComponents([.year, .month, .day, .hour, .minute, .second], from: date)
        return UNCalendarNotificationTrigger(dateMatching: parts, repeats: false)
    }

    /// The sound key that applies to prayer `p`, and whether it comes from Fajr's own setting.
    static func soundKey(for p: Prayer) -> (key: String, fajr: Bool) {
        let fajrKey = Store.defaults.string(forKey: Keys.sound(fajr: true)) ?? "same"
        if p == .fajr && fajrKey != "same" { return (fajrKey, true) }
        return (Store.defaults.string(forKey: Keys.sound(fajr: false)) ?? SoundLibrary.defaultKey, false)
    }

    private static func adhanSound(for p: Prayer) -> (sound: UNNotificationSound?, key: String?, long: Bool) {
        let (key, fajr) = soundKey(for: p)
        let long = Store.defaults.string(forKey: Keys.length(fajr: fajr)) == "long" && SoundLibrary.hasLength(key)
        switch key {
        case "silent":
            return (nil, nil, false)
        case "system":
            return (.default, nil, false)
        default:
            // Not converted yet (first minutes after install): the phone's tone instead.
            guard let url = SoundLibrary.preparedURL(for: key, long: long) else { return (.default, nil, false) }
            return (UNNotificationSound(named: UNNotificationSoundName(url.lastPathComponent)), key, long)
        }
    }

    private static func chimeSound() -> UNNotificationSound {
        guard let url = SoundLibrary.preparedURL(for: SoundLibrary.chimeKey, long: false) else { return .default }
        return UNNotificationSound(named: UNNotificationSoundName(url.lastPathComponent))
    }
}
