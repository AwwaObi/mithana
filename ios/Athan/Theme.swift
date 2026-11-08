import SwiftUI
import UIKit

extension Color {
    static let gold = Color(hex: "#E0B84F")
    static let heroStart = Color(hex: "#1E1F25")
    static let heroEnd = Color(hex: "#3A3222")
}

enum Theme {
    /// Arabic font and right-to-left layout for the parts SwiftUI draws with UIKit
    /// (navigation bars, tab bar, segmented pickers).
    static func applyUIKitAppearance() {
        UIView.appearance().semanticContentAttribute = .forceRightToLeft

        let bar = UINavigationBarAppearance()
        bar.configureWithDefaultBackground()
        bar.largeTitleTextAttributes = [.font: AppFont.uiFont(32, .bold)]
        bar.titleTextAttributes = [.font: AppFont.uiFont(17, .semibold)]
        let edge = UINavigationBarAppearance()
        edge.configureWithTransparentBackground()
        edge.largeTitleTextAttributes = bar.largeTitleTextAttributes
        edge.titleTextAttributes = bar.titleTextAttributes
        UINavigationBar.appearance().standardAppearance = bar
        UINavigationBar.appearance().compactAppearance = bar
        UINavigationBar.appearance().scrollEdgeAppearance = edge

        UITabBarItem.appearance().setTitleTextAttributes([.font: AppFont.uiFont(11, .medium)], for: .normal)
        UISegmentedControl.appearance().setTitleTextAttributes([.font: AppFont.uiFont(13, .medium)], for: .normal)
    }
}
