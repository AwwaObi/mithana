import PhotosUI
import SwiftUI
import WidgetKit

/// Designs the "custom" widget style (the default for new widgets) with a live preview.
struct WidgetDesignView: View {
    @EnvironmentObject private var model: AppModel
    @State private var style = Store.customStyle
    @State private var content = Store.widgetContent
    @State private var size: WidgetSize = .medium
    @State private var photo: PhotosPickerItem?

    var body: some View {
        Form {
            Section {
                Picker("الحجم", selection: $size) {
                    Text("صغير").tag(WidgetSize.small)
                    Text("متوسط").tag(WidgetSize.medium)
                    Text("كبير").tag(WidgetSize.large)
                }
                .pickerStyle(.segmented)
                TimelineView(.periodic(from: .now, by: 1)) { context in
                    WidgetPreview(size: size, now: context.date, style: style, content: content, place: model.place)
                }
                .frame(maxWidth: .infinity)
                .padding(.vertical, 8)
                .listRowBackground(Color.clear)
            }

            Section("أنماط جاهزة") {
                ScrollView(.horizontal, showsIndicators: false) {
                    HStack(spacing: 14) {
                        ForEach(StylePreset.allCases) { preset in
                            Button { apply(preset) } label: { swatch(preset) }
                                .buttonStyle(.plain)
                        }
                    }
                    .padding(.vertical, 6)
                }
            }

            Section("الخلفية") {
                Picker("النوع", selection: $style.fill) {
                    Text("لون").tag(WidgetStyle.Fill.solid)
                    Text("تدرّج").tag(WidgetStyle.Fill.gradient)
                    Text("صورة").tag(WidgetStyle.Fill.image)
                }
                .pickerStyle(.segmented)
                switch style.fill {
                case .solid:
                    ColorPicker("اللون", selection: hex(\.color1), supportsOpacity: false)
                case .gradient:
                    ColorPicker("اللون الأول", selection: hex(\.color1), supportsOpacity: false)
                    ColorPicker("اللون الثاني", selection: hex(\.color2), supportsOpacity: false)
                    Toggle("تدرّج من فوق لتحت", isOn: $style.vertical)
                case .image:
                    PhotosPicker(selection: $photo, matching: .images) {
                        Label("اختر صورة من الألبوم", systemImage: "photo.on.rectangle")
                    }
                    VStack(alignment: .leading) {
                        Text("تعتيم الصورة \(Int(style.dim * 100))%")
                        Slider(value: $style.dim, in: 0...0.8, step: 0.05)
                    }
                }
            }

            Section("النص") {
                ColorPicker("لون النص", selection: hex(\.text), supportsOpacity: false)
                Toggle("لون مختلف للأرقام", isOn: Binding(
                    get: { style.numbers != nil },
                    set: { style.numbers = $0 ? style.accent : nil }
                ))
                if style.numbers != nil {
                    ColorPicker("لون الأرقام", selection: Binding(
                        get: { Color(hex: style.numbers ?? style.text) },
                        set: { style.numbers = $0.hexString }
                    ), supportsOpacity: false)
                }
                ColorPicker("لون التمييز (الصلاة القادمة)", selection: hex(\.accent), supportsOpacity: false)
                VStack(alignment: .leading) {
                    Text("حجم الخط \(Int((style.scale * 100).rounded()))%")
                    Slider(value: $style.scale, in: 0.8...1.3, step: 0.05)
                }
                Toggle("أرقام عربية (١٢٣)", isOn: $style.arabicDigits)
            }

            Section("المحتوى") {
                Toggle("اسم المدينة", isOn: $content.showCity)
                Toggle("التاريخ الهجري", isOn: $content.showHijri)
                Toggle("التاريخ الميلادي", isOn: $content.showGregorian)
                Toggle("الشروق", isOn: $content.showSunrise)
                Toggle("العد التنازلي", isOn: $content.showCountdown)
                Toggle("وقت الإقامة (الحجم الكبير)", isOn: $content.showIqama)
            }

            Section("إضافة الويدجت") {
                Text("اضغط مطولاً على مكان فاضي في الشاشة الرئيسية ← زر «تعديل» أو + ← ابحث عن «الأذان» واختر الحجم. للشاشة المقفلة: اضغط مطولاً عليها ← تخصيص ← أضف الأدوات.")
                Text("كل ويدجت يأخذ هذا التصميم، وتقدر تعطي ويدجت معيّن نمط جاهز: اضغط عليه مطولاً ← تعديل الأداة.")
            }
            .font(AppFont.font(14))
            .foregroundStyle(.secondary)
        }
        .navigationTitle("الويدجت")
        .onChange(of: style) {
            Store.customStyle = style
            WidgetCenter.shared.reloadAllTimelines()
        }
        .onChange(of: content) {
            Store.widgetContent = content
            WidgetCenter.shared.reloadAllTimelines()
        }
        .onChange(of: photo) {
            Task { await loadPhoto() }
        }
    }

    private func hex(_ path: WritableKeyPath<WidgetStyle, String>) -> Binding<Color> {
        Binding(
            get: { Color(hex: style[keyPath: path]) },
            set: { style[keyPath: path] = $0.hexString }
        )
    }

    /// Takes the preset's colours but keeps the user's content choices and text size.
    private func apply(_ preset: StylePreset) {
        var next = preset.style
        next.scale = style.scale
        next.arabicDigits = style.arabicDigits
        style = next
    }

    private func swatch(_ preset: StylePreset) -> some View {
        VStack(spacing: 6) {
            ZStack {
                WidgetBackground(style: preset.style)
                VStack(spacing: 0) {
                    Text("المغرب").font(AppFont.font(11, .bold)).foregroundStyle(preset.style.accentColor)
                    Text("5:19").font(AppFont.font(13, .semibold)).foregroundStyle(preset.style.numbersColor)
                }
            }
            .frame(width: 64, height: 64)
            .clipShape(RoundedRectangle(cornerRadius: 16, style: .continuous))
            .overlay(RoundedRectangle(cornerRadius: 16, style: .continuous).stroke(Color.secondary.opacity(0.25)))
            Text(preset.title).font(AppFont.font(12)).foregroundStyle(.primary)
        }
    }

    /// Saves the picture small enough for the widget (widgets have little memory).
    private func loadPhoto() async {
        guard let item = photo,
              let data = try? await item.loadTransferable(type: Data.self),
              let image = UIImage(data: data)
        else { return }
        let scale = min(1, 900 / max(image.size.width, image.size.height))
        let size = CGSize(width: image.size.width * scale, height: image.size.height * scale)
        let format = UIGraphicsImageRendererFormat()
        format.scale = 1
        let resized = UIGraphicsImageRenderer(size: size, format: format).image { _ in
            image.draw(in: CGRect(origin: .zero, size: size))
        }
        guard let jpeg = resized.jpegData(compressionQuality: 0.85) else { return }
        try? jpeg.write(to: Store.backgroundImageURL, options: .atomic)
        await MainActor.run {
            style.fill = .image
            style.imageStamp = Date().timeIntervalSince1970
        }
    }
}

/// The widget as it looks on the home screen.
struct WidgetPreview: View {
    let size: WidgetSize
    let now: Date
    let style: WidgetStyle
    let content: WidgetContent
    let place: Place

    var body: some View {
        let box = size.previewSize
        let fit: CGFloat = size == .small ? 1 : 0.86
        PrayerWidgetView(size: size, now: now, style: style, content: content, place: place)
            .padding(16)
            .frame(width: box.width, height: box.height)
            .background(WidgetBackground(style: style))
            .clipShape(RoundedRectangle(cornerRadius: 22, style: .continuous))
            .shadow(color: .black.opacity(0.18), radius: 10, y: 4)
            .scaleEffect(fit)
            .frame(width: box.width * fit, height: box.height * fit)
    }
}
