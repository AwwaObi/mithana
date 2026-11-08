import SwiftUI
import WidgetKit

enum WidgetSize: String, CaseIterable, Identifiable {
    case small, medium, large, rectangular, circular, inline
    var id: String { rawValue }

    /// Home-screen sizes on a typical iPhone, for the in-app preview.
    var previewSize: CGSize {
        switch self {
        case .small: return CGSize(width: 170, height: 170)
        case .medium: return CGSize(width: 364, height: 170)
        case .large: return CGSize(width: 364, height: 382)
        default: return CGSize(width: 170, height: 76)
        }
    }
}

/// What every widget size shows at moment `now`.
struct WidgetSnapshot {
    let now: Date
    let place: Place
    let next: NextPrayer
    let today: [Date]
    let iqamaWindow: IqamaWindow?

    init(now: Date, place: Place) {
        self.now = now
        self.place = place
        next = Times.next(after: now, place: place)
        today = Times.times(on: now, place: place)
        iqamaWindow = Times.currentIqama(now: now, place: place)
    }

    /// Between adhan and iqama the widget counts down to the iqama.
    var heading: String { iqamaWindow == nil ? "الصلاة القادمة" : "الإقامة" }
    var focus: Prayer { iqamaWindow?.prayer ?? next.prayer }
    var focusName: String { Times.name(focus, on: iqamaWindow?.adhan ?? next.time, place: place) }
    var focusTime: Date { iqamaWindow?.iqama ?? next.time }
    var target: Date { max(focusTime, now) }
}

struct PrayerWidgetView: View {
    let size: WidgetSize
    let now: Date
    var style: WidgetStyle = Store.customStyle
    var content: WidgetContent = Store.widgetContent
    var place: Place = Store.place

    private var k: CGFloat { CGFloat(style.scale) }
    private func f(_ s: CGFloat, _ w: Font.Weight = .regular) -> Font { AppFont.font(s * k, w) }
    private func d(_ s: String) -> String { Times.digits(s, arabic: style.arabicDigits) }
    private var dim: Color { style.textColor.opacity(0.72) }

    var body: some View {
        let snap = WidgetSnapshot(now: now, place: place)
        Group {
            switch size {
            case .small: small(snap)
            case .medium: medium(snap)
            case .large: large(snap)
            case .rectangular: rectangular(snap)
            case .circular: circular(snap)
            case .inline: inline(snap)
            }
        }
        .environment(\.layoutDirection, .rightToLeft)
    }

    // MARK: - Home screen

    private func small(_ s: WidgetSnapshot) -> some View {
        VStack(alignment: .leading, spacing: 0) {
            if content.showCity {
                Label(s.place.name, systemImage: "location.fill")
                    .labelStyle(TightLabel())
                    .font(f(11, .medium))
                    .foregroundStyle(dim)
                    .lineLimit(1)
            }
            Spacer(minLength: 2)
            Text(s.heading).font(f(11)).foregroundStyle(dim)
            Text(s.focusName)
                .font(f(24, .bold))
                .foregroundStyle(style.accentColor)
                .lineLimit(1)
                .minimumScaleFactor(0.6)
            Text(d(Times.time(s.focusTime, ampm: true, place: s.place)))
                .font(f(16, .semibold))
                .foregroundStyle(style.numbersColor)
            if content.showCountdown {
                timer(s).font(f(15, .medium)).foregroundStyle(style.textColor)
            }
            if content.showHijri {
                Text(d(Times.hijri(s.now, withYear: false, place: s.place)))
                    .font(f(10))
                    .foregroundStyle(dim)
                    .lineLimit(1)
                    .padding(.top, 2)
            }
        }
        .frame(maxWidth: .infinity, maxHeight: .infinity, alignment: .leading)
    }

    private func medium(_ s: WidgetSnapshot) -> some View {
        VStack(spacing: 8) {
            HStack(alignment: .top) {
                VStack(alignment: .leading, spacing: 0) {
                    Text(s.heading).font(f(11)).foregroundStyle(dim)
                    HStack(alignment: .firstTextBaseline, spacing: 6) {
                        Text(s.focusName).font(f(20, .bold)).foregroundStyle(style.accentColor)
                        Text(d(Times.time(s.focusTime, ampm: true, place: s.place)))
                            .font(f(14, .semibold))
                            .foregroundStyle(style.numbersColor)
                    }
                    .lineLimit(1)
                    .minimumScaleFactor(0.7)
                }
                Spacer(minLength: 4)
                VStack(alignment: .trailing, spacing: 0) {
                    if content.showCountdown {
                        timer(s, alignment: .trailing).font(f(18, .semibold)).foregroundStyle(style.textColor)
                    }
                    Text(d(headerLine(s, short: true)))
                        .font(f(10))
                        .foregroundStyle(dim)
                        .lineLimit(1)
                }
            }
            HStack(spacing: 4) {
                ForEach(listed) { p in
                    VStack(spacing: 1) {
                        Text(Times.name(p, on: s.now, place: s.place)).font(f(11, .medium))
                            .foregroundStyle(p == s.focus ? style.accentColor : dim)
                        Text(d(Times.time(s.today[p.rawValue], place: s.place)))
                            .font(f(13, .semibold))
                            .foregroundStyle(style.numbersColor)
                    }
                    .lineLimit(1)
                    .minimumScaleFactor(0.6)
                    .frame(maxWidth: .infinity)
                    .padding(.vertical, 6)
                    .background(highlight(p == s.focus))
                }
            }
        }
        .frame(maxWidth: .infinity, maxHeight: .infinity)
    }

    private func large(_ s: WidgetSnapshot) -> some View {
        VStack(alignment: .leading, spacing: 6) {
            HStack {
                if content.showCity {
                    Label(s.place.name, systemImage: "location.fill").labelStyle(TightLabel())
                }
                Spacer(minLength: 4)
                Text(d(headerLine(s, short: false)))
            }
            .font(f(11, .medium))
            .foregroundStyle(dim)
            .lineLimit(1)

            VStack(alignment: .leading, spacing: 0) {
                Text(s.heading).font(f(12)).foregroundStyle(dim)
                HStack(alignment: .firstTextBaseline, spacing: 8) {
                    Text(s.focusName).font(f(28, .bold)).foregroundStyle(style.accentColor)
                    Text(d(Times.time(s.focusTime, ampm: true, place: s.place)))
                        .font(f(18, .semibold))
                        .foregroundStyle(style.numbersColor)
                }
                if content.showCountdown {
                    timer(s).font(f(30, .bold)).foregroundStyle(style.textColor)
                }
            }

            Rectangle().fill(style.textColor.opacity(0.15)).frame(height: 1)

            VStack(spacing: 2) {
                ForEach(listed) { p in
                    let adhan = s.today[p.rawValue]
                    HStack(spacing: 8) {
                        Image(systemName: p.symbol)
                            .font(.system(size: 12 * k))
                            .frame(width: 18)
                            .foregroundStyle(p == s.focus ? style.accentColor : dim)
                        Text(Times.name(p, on: s.now, place: s.place))
                            .font(f(14, p == s.focus ? .bold : .medium))
                            .foregroundStyle(p == s.focus ? style.accentColor : style.textColor)
                        if content.showIqama, let iq = Times.iqama(p, adhan: adhan, place: s.place) {
                            Text(d("الإقامة " + Times.time(iq, place: s.place)))
                                .font(f(10))
                                .foregroundStyle(dim)
                        }
                        Spacer(minLength: 4)
                        Text(d(Times.time(adhan, ampm: true, place: s.place)))
                            .font(f(14, .semibold))
                            .foregroundStyle(style.numbersColor)
                    }
                    .lineLimit(1)
                    .padding(.horizontal, 8)
                    .padding(.vertical, 4)
                    .background(highlight(p == s.focus))
                }
            }
        }
        .frame(maxWidth: .infinity, maxHeight: .infinity, alignment: .top)
    }

    // MARK: - Lock screen (iOS tints these itself)

    private func rectangular(_ s: WidgetSnapshot) -> some View {
        VStack(alignment: .leading, spacing: 0) {
            Text("\(s.focusName) \(Times.time(s.focusTime, place: s.place))")
                .font(AppFont.font(16, .bold))
                .widgetAccentable()
            timer(s).font(AppFont.font(15, .medium))
            Text(s.iqamaWindow == nil ? Times.hijri(s.now, withYear: false, place: s.place) : "حتى الإقامة")
                .font(AppFont.font(11))
                .foregroundStyle(.secondary)
        }
        .lineLimit(1)
        .frame(maxWidth: .infinity, alignment: .leading)
    }

    private func circular(_ s: WidgetSnapshot) -> some View {
        ZStack {
            AccessoryWidgetBackground()
            VStack(spacing: -2) {
                Text(s.focusName).font(AppFont.font(11, .semibold))
                Text(Times.time(s.focusTime, place: s.place)).font(AppFont.font(14, .bold))
            }
            .lineLimit(1)
            .minimumScaleFactor(0.6)
            .padding(4)
        }
    }

    private func inline(_ s: WidgetSnapshot) -> some View {
        Text("\(s.focusName) \(Times.time(s.focusTime, ampm: true, place: s.place))")
    }

    // MARK: - Parts

    private var listed: [Prayer] {
        Prayer.allCases.filter { $0 != .sunrise || content.showSunrise }
    }

    private func headerLine(_ s: WidgetSnapshot, short: Bool) -> String {
        var parts: [String] = []
        if content.showHijri { parts.append(Times.hijri(s.now, withYear: !short, place: s.place)) }
        if content.showGregorian { parts.append(Times.gregorian(s.now, withYear: !short, place: s.place)) }
        if parts.isEmpty && short && content.showCity { parts.append(s.place.name) }
        return parts.joined(separator: " · ")
    }

    /// Live countdown that stops at zero (the next timeline entry takes over from there).
    /// It is laid out left-to-right so "1:05:09" isn't reversed, so `alignment` (given in the
    /// widget's right-to-left terms) is mirrored.
    private func timer(_ s: WidgetSnapshot, alignment: TextAlignment = .leading) -> some View {
        let toRight = alignment == .leading
        return Text(timerInterval: s.now...s.target, countsDown: true)
            .monospacedDigit()
            .multilineTextAlignment(toRight ? .trailing : .leading)
            .frame(maxWidth: .infinity, alignment: toRight ? .trailing : .leading)
            .environment(\.layoutDirection, .leftToRight)
    }

    @ViewBuilder
    private func highlight(_ on: Bool) -> some View {
        if on {
            RoundedRectangle(cornerRadius: 10, style: .continuous).fill(style.accentColor.opacity(0.18))
        } else {
            Color.clear
        }
    }
}

/// Icon and text close together.
private struct TightLabel: LabelStyle {
    func makeBody(configuration: Configuration) -> some View {
        HStack(spacing: 3) {
            configuration.icon.imageScale(.small)
            configuration.title
        }
    }
}

struct WidgetBackground: View {
    let style: WidgetStyle

    var body: some View {
        switch style.fill {
        case .solid:
            Color(hex: style.color1)
        case .gradient:
            LinearGradient(
                colors: [Color(hex: style.color1), Color(hex: style.color2)],
                startPoint: style.vertical ? .top : .topLeading,
                endPoint: style.vertical ? .bottom : .bottomTrailing
            )
        case .image:
            if let image = UIImage(contentsOfFile: Store.backgroundImageURL.path) {
                Image(uiImage: image)
                    .resizable()
                    .scaledToFill()
                    .overlay(Color.black.opacity(style.dim))
            } else {
                Color(hex: style.color1)
            }
        }
    }
}

/// The Kaaba as two stacked blocks (roof and body, split by the gold band), for watermarks.
struct KaabaShape: Shape {
    func path(in r: CGRect) -> Path {
        func p(_ x: CGFloat, _ y: CGFloat) -> CGPoint { CGPoint(x: r.minX + x * r.width, y: r.minY + y * r.height) }
        var path = Path()
        path.addLines([p(0, 0.2), p(0.5, 0), p(1, 0.2), p(1, 0.45), p(0.5, 0.65), p(0, 0.45)])
        path.closeSubpath()
        path.addLines([p(0, 0.53), p(0.5, 0.73), p(1, 0.53), p(1, 0.8), p(0.5, 1), p(0, 0.8)])
        path.closeSubpath()
        return path
    }
}
