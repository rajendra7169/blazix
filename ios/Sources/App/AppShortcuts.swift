import BlazixCore
import SwiftUI
import UIKit

/// The app icon's quick actions, from a long press on it, as on Android: Search, Shorts and Offline always,
/// and Continue for the video last left part way through, kept up each time the app goes to the background.
/// Each is a blazix:// address, opened the way a link from another app is.
@MainActor
final class AppShortcuts: ObservableObject {
    static let shared = AppShortcuts()

    /// A quick action picked, as the address it opens, until the app has opened it.
    @Published var pending: URL?

    func picked(_ item: UIApplicationShortcutItem) {
        guard let url = URL(string: item.type), url.scheme?.lowercased() == "blazix" else { return }
        // Only which kind, never which video, for the problem report.
        Diagnostics.shared.info(area: "links", text: "a quick action on the app's icon was picked (\(url.host ?? "?"))")
        pending = url
    }

    /// Continue, for the most recent video not watched to the end.
    static func refresh(_ state: LibraryState) {
        guard let last = state.history.first(where: { !$0.isShort && $0.isUnfinished }) else {
            UIApplication.shared.shortcutItems = []
            return
        }
        let title = last.title.count > titleLength ? String(last.title.prefix(titleLength - 1)) + "…" : last.title
        UIApplication.shared.shortcutItems = [
            UIApplicationShortcutItem(
                type: "blazix://watch?v=\(last.id)&t=\(last.positionSeconds)",
                localizedTitle: "Continue \(title)",
                localizedSubtitle: nil,
                icon: UIApplicationShortcutIcon(type: .play)
            ),
        ]
    }

    private static let titleLength = 28
}

/// Takes the quick action the app was opened with, or one picked while it runs, for the app's frame to open.
final class SceneDelegate: NSObject, UIWindowSceneDelegate {
    func scene(_ scene: UIScene, willConnectTo session: UISceneSession, options connectionOptions: UIScene.ConnectionOptions) {
        if let item = connectionOptions.shortcutItem { AppShortcuts.shared.picked(item) }
    }

    func windowScene(_ windowScene: UIWindowScene, performActionFor shortcutItem: UIApplicationShortcutItem, completionHandler: @escaping (Bool) -> Void) {
        AppShortcuts.shared.picked(shortcutItem)
        completionHandler(true)
    }
}
