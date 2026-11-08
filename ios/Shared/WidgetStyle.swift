import SwiftUI
import UIKit

/// Look of the widget. The app edits one custom style; presets are fixed.
struct WidgetStyle: Codable, Equatable {
    enum Fill: String, Codable, CaseIterable {
        case solid, gradient, image
    }

    var fill: Fill = .gradient
    var color1 = "#1E1F25"
    var color2 = "#3A3222"
    /// Gradient runs top → bottom instead of corner to corner.
    var vertical = false
    /// Darkening over a background picture, 0…0.8.
    var dim = 0.35
    var text = "#FFFFFF"
    /// Colour of the prayer times; nil = same as `text`.
    var numbers: String? = nil
    var accent = "#E0B84F"
    /// Text size, 0.8…1.3.
    var scale = 1.0
    var arabicDigits = false
    /// Changes whenever a new picture is chosen, so the widget redraws it.
    var imageStamp = 0.0

    var textColor: Color { Color(hex: text) }
    var numbersColor: Color { Color(hex: numbers ?? text) }
    var accentColor: Color { Color(hex: accent) }
}

/// What the widget shows (the same for every widget).
struct WidgetContent: Codable, Equatable {
    var showCity = true
    var showHijri = true
    var showGregorian = false
    var showSunrise = true
    var showCountdown = true
    var showIqama = true
}

enum StylePreset: String, CaseIterable, Identifiable {
    case kaaba, light, dark, night, sunset, desert, green, gold

    var id: String { rawValue }

    var title: String {
        switch self {
        case .kaaba: return "الكعبة"
        case .light: return "فاتح"
        case .dark: return "داكن"
        case .night: return "ليلي"
        case .sunset: return "غروب"
        case .desert: return "صحراوي"
        case .green: return "أخضر"
        case .gold: return "ذهبي"
        }
    }

    var style: WidgetStyle {
        switch self {
        case .kaaba:
            return WidgetStyle()
        case .light:
            return WidgetStyle(fill: .solid, color1: "#FFFFFF", text: "#1C1C1E", accent: "#9A7425")
        case .dark:
            return WidgetStyle(fill: .solid, color1: "#1F1F21", text: "#FFFFFF", accent: "#6FB1FF")
        case .night:
            return WidgetStyle(color1: "#0F2027", color2: "#2C5364", text: "#FFFFFF", accent: "#FFD54F")
        case .sunset:
            return WidgetStyle(color1: "#2D1B4E", color2: "#E07A5F", vertical: true, text: "#FFFFFF", accent: "#FFE0A3")
        case .desert:
            return WidgetStyle(color1: "#5D4037", color2: "#D7A86E", text: "#FFFFFF", accent: "#FFF3C4")
        case .green:
            return WidgetStyle(color1: "#004D40", color2: "#26A69A", text: "#FFFFFF", accent: "#FFE082")
        case .gold:
            return WidgetStyle(fill: .solid, color1: "#14110B", text: "#F3E6C4", numbers: "#E0B84F", accent: "#FFFFFF")
        }
    }
}

extension Color {
    /// "#RRGGBB" or "#AARRGGBB".
    init(hex: String) {
        var s = hex.trimmingCharacters(in: .whitespaces)
        if s.hasPrefix("#") { s.removeFirst() }
        var v: UInt64 = 0
        Scanner(string: s).scanHexInt64(&v)
        let a = s.count == 8 ? Double((v >> 24) & 0xFF) / 255 : 1
        self.init(
            .sRGB,
            red: Double((v >> 16) & 0xFF) / 255,
            green: Double((v >> 8) & 0xFF) / 255,
            blue: Double(v & 0xFF) / 255,
            opacity: a
        )
    }

    /// "#RRGGBB" (opacity is dropped).
    var hexString: String {
        var r: CGFloat = 0, g: CGFloat = 0, b: CGFloat = 0, a: CGFloat = 0
        UIColor(self).getRed(&r, green: &g, blue: &b, alpha: &a)
        func byte(_ x: CGFloat) -> Int { Int((min(max(x, 0), 1) * 255).rounded()) }
        return String(format: "#%02X%02X%02X", byte(r), byte(g), byte(b))
    }
}
