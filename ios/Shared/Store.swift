import Foundation

/// Where prayer times are computed for. `zone` nil = follow the phone (used for GPS locations).
struct Place: Codable, Equatable {
    var name: String
    var lat: Double
    var lng: Double
    var zone: String?

    var timeZone: TimeZone { zone.flatMap(TimeZone.init(identifier:)) ?? .current }
}

struct City: Identifiable {
    let name: String
    let lat: Double
    let lng: Double
    var id: String { name }
    var place: Place { Place(name: name, lat: lat, lng: lng, zone: "Asia/Riyadh") }
}

enum Cities {
    static let all: [City] = [
        City(name: "الرياض", lat: 24.7136, lng: 46.6753),
        City(name: "الخرج", lat: 24.1556, lng: 47.3120),
        City(name: "مكة المكرمة", lat: 21.4225, lng: 39.8262),
        City(name: "المدينة المنورة", lat: 24.4672, lng: 39.6024),
        City(name: "جدة", lat: 21.5433, lng: 39.1728),
        City(name: "الدمام", lat: 26.4207, lng: 50.0888),
        City(name: "الخبر", lat: 26.2172, lng: 50.1971),
        City(name: "الأحساء", lat: 25.3833, lng: 49.5833),
        City(name: "الجبيل", lat: 27.0046, lng: 49.6460),
        City(name: "الجبيل الصناعية", lat: 27.0300, lng: 49.5800),
        City(name: "رأس تنورة", lat: 26.6436, lng: 50.1594),
        City(name: "الطائف", lat: 21.2703, lng: 40.4158),
        City(name: "أبها", lat: 18.2164, lng: 42.5053),
        City(name: "خميس مشيط", lat: 18.3000, lng: 42.7333),
        City(name: "الباحة", lat: 20.0129, lng: 41.4677),
        City(name: "جيزان", lat: 16.8892, lng: 42.5511),
        City(name: "فيفاء", lat: 17.2500, lng: 43.1000),
        City(name: "نجران", lat: 17.5656, lng: 44.2289),
        City(name: "تبوك", lat: 28.3835, lng: 36.5662),
        City(name: "ينبع", lat: 24.0895, lng: 38.0618),
        City(name: "بريدة", lat: 26.3260, lng: 43.9750),
        City(name: "حائل", lat: 27.5114, lng: 41.7208),
        City(name: "عرعر", lat: 30.9753, lng: 41.0381),
        City(name: "سكاكا", lat: 29.9697, lng: 40.2064),
    ]
}

/// Settings keys. Views bind to them with `@AppStorage(key, store: Store.defaults)`.
enum Keys {
    static let use24h = "use24h"
    static let theme = "theme"                // 0 = system, 1 = light, 2 = dark
    static let alertsOn = "alertsOn"
    static func prayerOn(_ p: Prayer) -> String { "prayerOn.\(p.rawValue)" }
    static let reminder = "reminderMinutes"   // 0 = off
    static let iqamaAlert = "iqamaAlert"
    static func sound(fajr: Bool) -> String { fajr ? "sound.fajr" : "sound.main" }
    static func length(fajr: Bool) -> String { fajr ? "length.fajr" : "length.main" }
}

/// Settings shared by the app and the widget through an App Group (local storage if the
/// group isn't available, e.g. before signing is set up).
enum Store {
    static let groupID = "group.com.awab.athan"
    static let defaults: UserDefaults = UserDefaults(suiteName: groupID) ?? .standard

    /// Shared folder for files the widget reads (its background picture).
    static var containerURL: URL {
        if let url = FileManager.default.containerURL(forSecurityApplicationGroupIdentifier: groupID) {
            return url
        }
        let url = FileManager.default.urls(for: .applicationSupportDirectory, in: .userDomainMask)[0]
        try? FileManager.default.createDirectory(at: url, withIntermediateDirectories: true)
        return url
    }

    static var backgroundImageURL: URL { containerURL.appendingPathComponent("widget_background.jpg") }

    static var place: Place {
        get { decode(Place.self, "place") ?? Cities.all[0].place }
        set { encode(newValue, "place") }
    }

    static var use24h: Bool { defaults.bool(forKey: Keys.use24h) }

    static var customStyle: WidgetStyle {
        get { decode(WidgetStyle.self, "widget.style") ?? StylePreset.kaaba.style }
        set { encode(newValue, "widget.style") }
    }

    static var widgetContent: WidgetContent {
        get { decode(WidgetContent.self, "widget.content") ?? WidgetContent() }
        set { encode(newValue, "widget.content") }
    }

    static func decode<T: Decodable>(_ type: T.Type, _ key: String) -> T? {
        guard let data = defaults.data(forKey: key) else { return nil }
        return try? JSONDecoder().decode(type, from: data)
    }

    static func encode<T: Encodable>(_ value: T, _ key: String) {
        defaults.set(try? JSONEncoder().encode(value), forKey: key)
    }
}
