import SwiftUI
import UniformTypeIdentifiers

/// Alerts tab: which prayers alert, how they sound, iqama and a reminder before the adhan.
struct AlertsView: View {
    @AppStorage(Keys.alertsOn, store: Store.defaults) private var alertsOn = false
    @AppStorage(Keys.reminder, store: Store.defaults) private var reminder = 0
    @AppStorage(Keys.iqamaAlert, store: Store.defaults) private var iqamaAlert = false
    @AppStorage(Keys.sound(fajr: false), store: Store.defaults) private var mainSound = SoundLibrary.defaultKey
    @AppStorage(Keys.sound(fajr: true), store: Store.defaults) private var fajrSound = "same"
    @AppStorage(Keys.length(fajr: false), store: Store.defaults) private var mainLength = "short"
    @AppStorage(Keys.length(fajr: true), store: Store.defaults) private var fajrLength = "short"
    @Environment(\.scenePhase) private var scenePhase
    @State private var prayersOn = Prayer.allCases.map(Alerts.isOn)
    @State private var denied = false
    @State private var testSent = false

    var body: some View {
        Form {
            Section("تنبيه الأذان") {
                Toggle("تفعيل تنبيه الأذان", isOn: Binding(get: { alertsOn && !denied }, set: setEnabled))
                if denied {
                    Button("الإشعارات موقوفة للتطبيق — اضغط للسماح") {
                        if let url = URL(string: UIApplication.openSettingsURLString) {
                            UIApplication.shared.open(url)
                        }
                    }
                }
                if alertsOn && !denied {
                    LabeledContent("التنبيه القادم", value: Alerts.describeNext())
                }
            }

            Section("الصلوات") {
                ForEach(Prayer.allCases) { p in
                    Toggle(isOn: $prayersOn[p.rawValue]) {
                        VStack(alignment: .leading, spacing: 2) {
                            Text(p.title)
                            if p == .sunrise {
                                Text("ليس أذاناً — تنبيه بوقت الشروق فقط")
                                    .font(AppFont.font(12))
                                    .foregroundStyle(.secondary)
                            }
                        }
                    }
                }
            }
            .disabled(!alertsOn)

            Section {
                NavigationLink {
                    SoundPicker(fajr: false)
                } label: {
                    LabeledContent("صوت الأذان", value: label(mainSound, mainLength))
                }
                NavigationLink {
                    SoundPicker(fajr: true)
                } label: {
                    LabeledContent("صوت أذان الفجر", value: label(fajrSound, fajrLength))
                }
            } header: {
                Text("الصوت")
            } footer: {
                Text("الآيفون يسمح لصوت التنبيه بـ 30 ثانية كحد أقصى. «قصير» يتوقف بعد «الله أكبر» الثانية، و«كامل» يشغّل أول 30 ثانية، وإذا كان التطبيق مفتوح أو ضغطت على الإشعار يكمّل الأذان كامل. الصوت يتبع مستوى صوت الرنين ويتوقف إذا الجوال على الصامت.")
            }

            Section {
                Toggle("تنبيه وقت الإقامة", isOn: $iqamaAlert)
            } header: {
                Text("الإقامة")
            } footer: {
                Text("حسب المعتمد في مساجد المملكة: الفجر 25 د، الظهر والعصر والعشاء 20 د، المغرب 10 د بعد الأذان")
            }

            Section("تذكير قبل الأذان") {
                Picker("التذكير", selection: $reminder) {
                    ForEach([0, 5, 10, 15, 20, 30], id: \.self) { m in
                        Text(m == 0 ? "بدون تذكير" : "قبل \(m) دقيقة").tag(m)
                    }
                }
            }

            Section {
                Button(testSent ? "تم — اقفل الشاشة وانتظر 5 ثوانٍ" : "جرّب التنبيه بعد 5 ثوانٍ") {
                    Task {
                        await Alerts.test()
                        testSent = true
                    }
                }
            } footer: {
                Text("أول مرة بعد التثبيت يحتاج التطبيق دقيقة يجهّز فيها الأصوات.")
            }
        }
        .navigationTitle("التنبيهات")
        .onChange(of: prayersOn) {
            for p in Prayer.allCases { Store.defaults.set(prayersOn[p.rawValue], forKey: Keys.prayerOn(p)) }
            Alerts.refresh()
        }
        .onChange(of: reminder) { Alerts.refresh() }
        .onChange(of: iqamaAlert) { Alerts.refresh() }
        .onChange(of: scenePhase) { Task { await checkPermission() } }
        .task { await checkPermission() }
        .onAppear { prayersOn = Prayer.allCases.map(Alerts.isOn) }
    }

    private func label(_ key: String, _ length: String) -> String {
        let name = SoundLibrary.title(for: key)
        guard SoundLibrary.hasLength(key) else { return name }
        return name + (length == "long" ? " · كامل" : " · قصير")
    }

    private func setEnabled(_ on: Bool) {
        guard on else {
            alertsOn = false
            Alerts.refresh()
            return
        }
        Task {
            let granted = await Alerts.requestPermission()
            await MainActor.run {
                alertsOn = true
                denied = !granted
                Alerts.refresh()
            }
        }
    }

    private func checkPermission() async {
        guard alertsOn else { return }
        let allowed = await Alerts.isAllowed()
        await MainActor.run { denied = !allowed }
    }
}

/// Sound list with previews; complete adhans offer short / full.
struct SoundPicker: View {
    let fajr: Bool
    @AppStorage private var key: String
    @AppStorage private var length: String
    @ObservedObject private var player = AdhanPlayer.shared
    @State private var mine = SoundLibrary.mySounds
    @State private var importing = false
    @State private var busy = false
    @State private var note: String?

    init(fajr: Bool) {
        self.fajr = fajr
        _key = AppStorage(wrappedValue: fajr ? "same" : SoundLibrary.defaultKey, Keys.sound(fajr: fajr), store: Store.defaults)
        _length = AppStorage(wrappedValue: "short", Keys.length(fajr: fajr), store: Store.defaults)
    }

    var body: some View {
        List {
            Section {
                Text("قصير: يتوقف بعد «الله أكبر» الثانية · كامل: أول 30 ثانية، ويكمل كاملاً داخل التطبيق")
                    .font(AppFont.font(13))
                    .foregroundStyle(.secondary)
                if fajr {
                    row(title: "مثل باقي الصلوات", key: "same", withLength: false, preview: false)
                }
            }

            Section("الأذان") {
                ForEach(SoundLibrary.adhans) { b in
                    row(title: b.title, key: "builtin:\(b.key)", withLength: true)
                }
                row(title: SoundLibrary.takbir.title, key: "builtin:\(SoundLibrary.takbir.key)", withLength: false)
                row(title: SoundLibrary.chime.title, key: SoundLibrary.chimeKey, withLength: false)
            }

            Section {
                ForEach(mine) { s in
                    row(title: s.name, key: "mine:\(s.id)", withLength: true)
                        .swipeActions {
                            Button(role: .destructive) { delete(s) } label: {
                                Label("حذف", systemImage: "trash")
                            }
                        }
                }
                Button { importing = true } label: {
                    HStack {
                        Label("إضافة أصوات من الجوال…", systemImage: "plus.circle.fill")
                        Spacer()
                        if busy { ProgressView() }
                    }
                }
                .disabled(busy)
                if let note {
                    Text(note).font(AppFont.font(13)).foregroundStyle(.secondary)
                }
            } header: {
                Text("أصواتي")
            } footer: {
                if !mine.isEmpty { Text("اسحب الصوت لحذفه") }
            }

            Section("أخرى") {
                row(title: "صوت الجوال الافتراضي", key: "system", withLength: false, preview: false)
                row(title: "بدون صوت", key: "silent", withLength: false, preview: false)
            }
        }
        .navigationTitle(fajr ? "صوت أذان الفجر" : "صوت الأذان")
        .navigationBarTitleDisplayMode(.inline)
        .fileImporter(isPresented: $importing, allowedContentTypes: [.audio], allowsMultipleSelection: true) { result in
            guard case .success(let urls) = result, !urls.isEmpty else { return }
            add(urls)
        }
        .onDisappear {
            player.stop()
            Alerts.refresh()
        }
    }

    private func row(title: String, key k: String, withLength: Bool, preview: Bool = true) -> some View {
        let selected = key == k
        return HStack(spacing: 12) {
            Image(systemName: "checkmark")
                .font(.body.weight(.semibold))
                .foregroundStyle(Color.accentColor)
                .opacity(selected ? 1 : 0)
            VStack(alignment: .leading, spacing: 8) {
                Text(title).foregroundStyle(.primary)
                if withLength {
                    HStack(spacing: 0) {
                        chip("قصير", key: k, value: "short", selected: selected)
                        chip("كامل", key: k, value: "long", selected: selected)
                    }
                    .overlay(Capsule().stroke(Color.secondary.opacity(0.35)))
                }
            }
            Spacer(minLength: 8)
            if preview {
                Button { togglePreview(k) } label: {
                    Image(systemName: player.previewKey == k ? "stop.fill" : "play.fill")
                        .frame(width: 40, height: 40)
                        .background(Color.accentColor.opacity(0.15), in: Circle())
                        .foregroundStyle(Color.accentColor)
                }
                .buttonStyle(.plain)
            }
        }
        .padding(.vertical, 2)
        .contentShape(Rectangle())
        .onTapGesture { key = k }
    }

    private func chip(_ title: String, key k: String, value: String, selected: Bool) -> some View {
        let on = selected && length == value
        return Button {
            key = k
            length = value
        } label: {
            Text(title)
                .font(AppFont.font(13, .medium))
                .padding(.horizontal, 16)
                .padding(.vertical, 5)
                .foregroundStyle(on ? Color.white : Color.primary)
                .background(on ? Color.accentColor : Color.clear, in: Capsule())
        }
        .buttonStyle(.plain)
    }

    /// Plays the copy that will actually be heard (short or long), or the original.
    private func togglePreview(_ k: String) {
        if player.previewKey == k {
            player.stop()
            return
        }
        let long = key == k && length == "long"
        if let url = SoundLibrary.preparedURL(for: k, long: long) ?? SoundLibrary.sourceURL(for: k) {
            player.play(url, previewKey: k)
        }
    }

    private func add(_ urls: [URL]) {
        busy = true
        note = urls.count == 1 ? "جارٍ تجهيز الصوت…" : "جارٍ إضافة \(urls.count) أصوات…"
        DispatchQueue.global(qos: .userInitiated).async {
            let result = SoundLibrary.importFiles(urls)
            DispatchQueue.main.async {
                busy = false
                mine = SoundLibrary.mySounds
                if result.added.count == 1, let s = result.added.first { key = "mine:\(s.id)" }
                note = result.failed > 0
                    ? "تمت إضافة \(result.added.count)، وتعذّر \(result.failed) (صيغة غير مدعومة)"
                    : "تمت إضافة \(result.added.count) صوت"
            }
        }
    }

    private func delete(_ s: MySound) {
        if player.previewKey == "mine:\(s.id)" { player.stop() }
        SoundLibrary.delete(s)
        mine = SoundLibrary.mySounds
        if key == "mine:\(s.id)" { key = fajr ? "same" : SoundLibrary.defaultKey }
    }
}
