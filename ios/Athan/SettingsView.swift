import SwiftUI

struct SettingsView: View {
    @EnvironmentObject private var model: AppModel
    @AppStorage(Keys.use24h, store: Store.defaults) private var use24h = false
    @AppStorage(Keys.theme, store: Store.defaults) private var theme = 0
    @State private var pickingCity = false

    private var version: String {
        Bundle.main.object(forInfoDictionaryKey: "CFBundleShortVersionString") as? String ?? "1.0"
    }

    var body: some View {
        Form {
            Section("الموقع") {
                Button { pickingCity = true } label: {
                    LabeledContent("المدينة") {
                        Text(model.place.name)
                        Image(systemName: "chevron.left").font(.caption.weight(.semibold)).foregroundStyle(.tertiary)
                    }
                }
                .foregroundStyle(.primary)
            }

            Section("العرض") {
                Picker("المظهر", selection: $theme) {
                    Text("تلقائي").tag(0)
                    Text("فاتح").tag(1)
                    Text("داكن").tag(2)
                }
                Toggle("نظام 24 ساعة", isOn: $use24h)
            }

            Section {
                LabeledContent("طريقة الحساب", value: "تقويم أم القرى")
                LabeledContent("الإقامة", value: "حسب المعتمد في المملكة")
                LabeledContent("الإصدار", value: version)
            } header: {
                Text("حول التطبيق")
            } footer: {
                Text("الخط: IBM Plex Sans Arabic (رخصة OFL)")
            }
        }
        .navigationTitle("الإعدادات")
        .onChange(of: use24h) { model.settingsChanged() }
        .sheet(isPresented: $pickingCity) {
            CityPicker().environmentObject(model)
        }
    }
}
