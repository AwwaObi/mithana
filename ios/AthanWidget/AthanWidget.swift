import AppIntents
import SwiftUI
import WidgetKit

@main
struct AthanWidgetBundle: WidgetBundle {
    init() {
        AppFont.register()
    }

    var body: some Widget {
        AthanWidget()
    }
}

/// Look chosen per widget in "Edit Widget"; "custom" follows the design made in the app.
enum WidgetTheme: String, AppEnum {
    case custom, kaaba, light, dark, night, sunset, desert, green, gold

    static var typeDisplayRepresentation: TypeDisplayRepresentation = "النمط"
    static var caseDisplayRepresentations: [WidgetTheme: DisplayRepresentation] = [
        .custom: "تصميمي (من التطبيق)",
        .kaaba: "الكعبة",
        .light: "فاتح",
        .dark: "داكن",
        .night: "ليلي",
        .sunset: "غروب",
        .desert: "صحراوي",
        .green: "أخضر",
        .gold: "ذهبي",
    ]

    var style: WidgetStyle {
        guard self != .custom else { return Store.customStyle }
        var s = StylePreset(rawValue: rawValue)?.style ?? StylePreset.kaaba.style
        let mine = Store.customStyle
        s.scale = mine.scale
        s.arabicDigits = mine.arabicDigits
        return s
    }
}

/// City per widget. "Same as the app" needs the App Group; the fixed cities work without it.
/// Cases follow the order of `Cities.all`.
enum WidgetCity: String, AppEnum {
    case app, riyadh, kharj, makkah, madinah, jeddah, dammam, khobar, ahsa, jubail, jubailIndustrial
    case rasTanura, taif, abha, khamis, baha, jazan, fifa, najran, tabuk, yanbu, buraidah, hail, arar, sakaka

    static var typeDisplayRepresentation: TypeDisplayRepresentation = "المدينة"
    static var caseDisplayRepresentations: [WidgetCity: DisplayRepresentation] = [
        .app: "مثل التطبيق",
        .riyadh: "الرياض",
        .kharj: "الخرج",
        .makkah: "مكة المكرمة",
        .madinah: "المدينة المنورة",
        .jeddah: "جدة",
        .dammam: "الدمام",
        .khobar: "الخبر",
        .ahsa: "الأحساء",
        .jubail: "الجبيل",
        .jubailIndustrial: "الجبيل الصناعية",
        .rasTanura: "رأس تنورة",
        .taif: "الطائف",
        .abha: "أبها",
        .khamis: "خميس مشيط",
        .baha: "الباحة",
        .jazan: "جيزان",
        .fifa: "فيفاء",
        .najran: "نجران",
        .tabuk: "تبوك",
        .yanbu: "ينبع",
        .buraidah: "بريدة",
        .hail: "حائل",
        .arar: "عرعر",
        .sakaka: "سكاكا",
    ]

    var place: Place {
        guard self != .app, let i = Self.allCases.firstIndex(of: self), i - 1 < Cities.all.count else {
            return Store.place
        }
        return Cities.all[i - 1].place
    }
}

struct ThemeIntent: WidgetConfigurationIntent {
    static var title: LocalizedStringResource = "إعدادات الويدجت"
    static var description = IntentDescription("اختر نمط هذا الويدجت ومدينته.")

    @Parameter(title: "النمط", default: .custom)
    var theme: WidgetTheme

    @Parameter(title: "المدينة", default: .app)
    var city: WidgetCity

    init() {}
}

struct PrayerEntry: TimelineEntry {
    let date: Date
    let theme: WidgetTheme
    let place: Place
}

/// One entry now and one at every adhan, iqama and midnight for the next day or so; the
/// countdown itself is a live timer, so no per-second entries are needed.
struct Provider: AppIntentTimelineProvider {
    func placeholder(in context: Context) -> PrayerEntry {
        PrayerEntry(date: Date(), theme: .custom, place: Store.place)
    }

    func snapshot(for configuration: ThemeIntent, in context: Context) async -> PrayerEntry {
        PrayerEntry(date: Date(), theme: configuration.theme, place: configuration.city.place)
    }

    func timeline(for configuration: ThemeIntent, in context: Context) async -> Timeline<PrayerEntry> {
        let place = configuration.city.place
        let now = Date()
        let cal = Times.calendar(place)
        var moments = Set<Date>()
        for offset in 0...1 {
            guard let day = cal.date(byAdding: .day, value: offset, to: now) else { continue }
            let t = Times.times(on: day, place: place)
            for p in Prayer.allCases {
                moments.insert(t[p.rawValue])
                if let iq = Times.iqama(p, adhan: t[p.rawValue], place: place) { moments.insert(iq) }
            }
            if let midnight = cal.date(byAdding: .day, value: 1, to: cal.startOfDay(for: day)) {
                moments.insert(midnight)
            }
        }
        let upcoming = moments.filter { $0 > now }.sorted().prefix(24)
        let entries = [PrayerEntry(date: now, theme: configuration.theme, place: place)]
            + upcoming.map { PrayerEntry(date: $0, theme: configuration.theme, place: place) }
        let reload = upcoming.last ?? now.addingTimeInterval(3600)
        return Timeline(entries: entries, policy: .after(reload))
    }
}

struct AthanWidgetView: View {
    @Environment(\.widgetFamily) private var family
    let entry: PrayerEntry

    private var size: WidgetSize {
        switch family {
        case .systemSmall: return .small
        case .systemLarge, .systemExtraLarge: return .large
        case .accessoryRectangular: return .rectangular
        case .accessoryCircular: return .circular
        case .accessoryInline: return .inline
        default: return .medium
        }
    }

    private var onLockScreen: Bool {
        family == .accessoryRectangular || family == .accessoryCircular || family == .accessoryInline
    }

    var body: some View {
        let style = entry.theme.style
        PrayerWidgetView(size: size, now: entry.date, style: style, place: entry.place)
            .containerBackground(for: .widget) {
                if onLockScreen {
                    Color.clear
                } else {
                    WidgetBackground(style: style)
                }
            }
    }
}

struct AthanWidget: Widget {
    var body: some WidgetConfiguration {
        AppIntentConfiguration(kind: "AthanWidget", intent: ThemeIntent.self, provider: Provider()) { entry in
            AthanWidgetView(entry: entry)
        }
        .configurationDisplayName("أوقات الصلاة")
        .description("الصلاة القادمة والعد التنازلي وأوقات اليوم.")
        .supportedFamilies([
            .systemSmall, .systemMedium, .systemLarge,
            .accessoryRectangular, .accessoryCircular, .accessoryInline,
        ])
    }
}
