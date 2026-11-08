import AVFoundation
import SwiftUI
import UserNotifications
import WidgetKit

@main
struct AthanApp: App {
    @UIApplicationDelegateAdaptor(AppDelegate.self) private var delegate
    @Environment(\.scenePhase) private var scenePhase
    @AppStorage(Keys.theme, store: Store.defaults) private var theme = 0

    init() {
        AppFont.register()
        Theme.applyUIKitAppearance()
    }

    var body: some Scene {
        WindowGroup {
            RootView()
                .environment(\.layoutDirection, .rightToLeft)
                .font(AppFont.font(16))
                .preferredColorScheme(theme == 1 ? .light : theme == 2 ? .dark : nil)
        }
        .onChange(of: scenePhase) { _, phase in
            // Pending alerts only cover the next few days (iOS keeps 64), so top them up.
            if phase == .active {
                Alerts.refresh()
                WidgetCenter.shared.reloadAllTimelines()
            }
        }
    }
}

/// App-wide state that several tabs show.
final class AppModel: ObservableObject {
    @Published var place: Place = Store.place {
        didSet {
            guard place != oldValue else { return }
            Store.place = place
            settingsChanged()
        }
    }

    /// Times or their text changed: redraw widgets and re-plan alerts.
    func settingsChanged() {
        WidgetCenter.shared.reloadAllTimelines()
        Alerts.refresh()
    }
}

/// Shows adhan notifications while the app is open, and plays the full adhan when "full" was
/// chosen (a notification sound itself is limited to 30 seconds).
final class AppDelegate: NSObject, UIApplicationDelegate, UNUserNotificationCenterDelegate {
    func application(
        _ application: UIApplication,
        didFinishLaunchingWithOptions launchOptions: [UIApplication.LaunchOptionsKey: Any]? = nil
    ) -> Bool {
        UNUserNotificationCenter.current().delegate = self
        return true
    }

    func userNotificationCenter(
        _ center: UNUserNotificationCenter,
        willPresent notification: UNNotification,
        withCompletionHandler completionHandler: @escaping (UNNotificationPresentationOptions) -> Void
    ) {
        let content = notification.request.content
        if let url = fullAdhanURL(content.userInfo) {
            DispatchQueue.main.async { AdhanPlayer.shared.play(url, title: content.title) }
            completionHandler([.banner, .list])
        } else {
            completionHandler([.banner, .list, .sound])
        }
    }

    func userNotificationCenter(
        _ center: UNUserNotificationCenter,
        didReceive response: UNNotificationResponse,
        withCompletionHandler completionHandler: @escaping () -> Void
    ) {
        // Tapping the adhan notification soon after it arrives plays the whole adhan.
        let content = response.notification.request.content
        if let url = fullAdhanURL(content.userInfo),
           let at = content.userInfo["at"] as? Double,
           Date().timeIntervalSince1970 - at < 5 * 60 {
            DispatchQueue.main.async { AdhanPlayer.shared.play(url, title: content.title) }
        }
        completionHandler()
    }

    private func fullAdhanURL(_ info: [AnyHashable: Any]) -> URL? {
        guard let key = info["sound"] as? String, (info["long"] as? Bool) == true else { return nil }
        return SoundLibrary.sourceURL(for: key)
    }
}

/// Plays the full adhan in the app, and sound previews in the picker.
final class AdhanPlayer: NSObject, ObservableObject, AVAudioPlayerDelegate {
    static let shared = AdhanPlayer()

    /// Set while an adhan (not a preview) is playing; the app shows a stop bar.
    @Published private(set) var playingTitle: String?
    /// Sound key being previewed in the picker.
    @Published private(set) var previewKey: String?
    private var player: AVAudioPlayer?

    func play(_ url: URL, title: String? = nil, previewKey: String? = nil) {
        stop()
        try? AVAudioSession.sharedInstance().setCategory(.playback)
        try? AVAudioSession.sharedInstance().setActive(true)
        guard let p = try? AVAudioPlayer(contentsOf: url) else { return }
        p.delegate = self
        p.play()
        player = p
        playingTitle = title
        self.previewKey = previewKey
    }

    func stop() {
        player?.stop()
        player = nil
        playingTitle = nil
        previewKey = nil
        try? AVAudioSession.sharedInstance().setActive(false, options: .notifyOthersOnDeactivation)
    }

    func audioPlayerDidFinishPlaying(_ player: AVAudioPlayer, successfully flag: Bool) {
        DispatchQueue.main.async { self.stop() }
    }
}
