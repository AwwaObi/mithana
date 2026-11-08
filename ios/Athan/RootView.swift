import SwiftUI

struct RootView: View {
    @StateObject private var model = AppModel()
    @ObservedObject private var player = AdhanPlayer.shared

    var body: some View {
        TabView {
            NavigationStack { TimesView() }
                .tabItem { Label("الأوقات", systemImage: "clock") }
            NavigationStack { AlertsView() }
                .tabItem { Label("التنبيهات", systemImage: "bell") }
            NavigationStack { WidgetDesignView() }
                .tabItem { Label("الويدجت", systemImage: "square.grid.2x2") }
            NavigationStack { SettingsView() }
                .tabItem { Label("الإعدادات", systemImage: "gearshape") }
        }
        .environmentObject(model)
        .overlay(alignment: .bottom) {
            if let title = player.playingTitle {
                stopBar(title)
            }
        }
        .animation(.easeInOut, value: player.playingTitle)
        .task {
            // Alerts name the converted sound files, so plan them once those exist.
            SoundLibrary.prepareAll { Alerts.refresh() }
        }
    }

    /// Shown while the full adhan plays in the app.
    private func stopBar(_ title: String) -> some View {
        HStack(spacing: 12) {
            Image(systemName: "speaker.wave.2.fill").foregroundStyle(Color.gold)
            Text(title).font(AppFont.font(14, .semibold)).lineLimit(1)
            Spacer(minLength: 8)
            Button("إيقاف الأذان") { player.stop() }
                .font(AppFont.font(14, .semibold))
                .buttonStyle(.borderedProminent)
        }
        .padding(14)
        .background(.regularMaterial, in: RoundedRectangle(cornerRadius: 18, style: .continuous))
        .padding(.horizontal, 16)
        .padding(.bottom, 64)
        .transition(.move(edge: .bottom).combined(with: .opacity))
    }
}
