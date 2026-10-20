import SwiftUI
import UIKit

/// The ways the screen may turn right now, asked by the system through the app delegate.
enum ScreenTurning {
    static var allowed: UIInterfaceOrientationMask = .portrait
}

/// Hands the system the ways the screen may turn, whenever it asks.
final class AppDelegate: NSObject, UIApplicationDelegate {
    func application(_ application: UIApplication, supportedInterfaceOrientationsFor window: UIWindow?) -> UIInterfaceOrientationMask {
        ScreenTurning.allowed
    }

    /// New video alerts take the notifications' taps from the start, so one that opened the app opens its video.
    func application(_ application: UIApplication, didFinishLaunchingWithOptions launchOptions: [UIApplication.LaunchOptionsKey: Any]? = nil) -> Bool {
        NewVideoAlerts.shared.start()
        // Offline picks' background turn is registered as the app starts, as the iPhone asks; with picks on, they freshen.
        OfflinePicksWork.register()
        OfflinePicksWork.start()
        // Downloads say when they are done or have failed, even when the app was only woken for them.
        DownloadNotices.shared.start()
        // Stream packages under way, for pictures taller than the files go, are picked up too.
        HLSDownloads.shared.start()
        return true
    }

    /// The window's scene hears the app icon's quick actions, through a delegate of its own.
    func application(_ application: UIApplication, configurationForConnecting connectingSceneSession: UISceneSession, options: UIScene.ConnectionOptions) -> UISceneConfiguration {
        let configuration = UISceneConfiguration(name: nil, sessionRole: connectingSceneSession.role)
        configuration.delegateClass = SceneDelegate.self
        return configuration
    }

    /// The iPhone woke the app for its downloads' background session: the session hears its news, then says so.
    func application(_ application: UIApplication, handleEventsForBackgroundURLSession identifier: String, completionHandler: @escaping () -> Void) {
        if identifier == HLSDownloads.identifier { return HLSDownloads.shared.woken(completionHandler) }
        guard identifier == BackgroundFetcher.identifier else { return completionHandler() }
        BackgroundFetcher.shared.woken(completionHandler)
    }
}

/// Turns the screen as the service's own app does. On a video's page it follows the
/// phone, which never turns with the rotation lock on; turned sideways there, the
/// video goes full screen, and upright again, back to its page. Full screen from the
/// button or a swipe is sideways whatever the lock says. The rest of the app stays upright.
@MainActor
final class ScreenTurner: ObservableObject {
    private enum Held { case upright, sideways }

    private weak var sheet: PlayerSheetModel?

    /// In full screen, the phone's own turning decides: turning it upright leaves full screen. True when
    /// turning it sideways went full screen, or, after the button or a swipe did, once it is held sideways
    /// with the rotation lock off. Otherwise full screen stays sideways until it is left by hand.
    private var followTurning = false

    /// Full screen was left by hand while the screen was sideways: the screen stays upright until the
    /// phone is held upright too, or it would go straight back to full screen.
    private var keepUpright = false

    /// The screen has turned by itself since the app last came to the front, so the phone's rotation
    /// lock is off. Nothing tells an app about the lock, and the lock only changes from Control Center
    /// or Settings, which both take the app out of the front, so it is forgotten each time that happens.
    private var turnsFreely = false

    // How the phone is held, and the check that it is still held so a moment later.
    private var heldNow: Held?
    private var holdCheck: Task<Void, Never>?
    private var watching: NSObjectProtocol?

    func attach(_ sheet: PlayerSheetModel) {
        self.sheet = sheet
        guard watching == nil else { return }
        UIDevice.current.beginGeneratingDeviceOrientationNotifications()
        watching = NotificationCenter.default.addObserver(forName: UIDevice.orientationDidChangeNotification, object: nil, queue: .main) { [weak self] _ in
            Task { @MainActor in self?.consider(UIDevice.current.orientation) }
        }
        turnScreen()
    }

    /// Full screen on or off, however it came: the screen's turning follows.
    func fullscreen(_ on: Bool) {
        if !on {
            // Left by hand while the screen is sideways: upright until the phone is too, or it would go
            // straight back to full screen. Left by turning the phone upright, the screen already is.
            keepUpright = screenSideways
            followTurning = false
            // A phone already upright, or locked, says nothing more, so how it is held now counts.
            consider(UIDevice.current.orientation, again: true)
        }
        turnScreen()
    }

    /// The system turned the screen. Sideways on a video's page, the video takes the whole screen;
    /// upright again after the phone's turning took it there, back to the page.
    func turned(sideways: Bool) {
        guard let sheet else { return }
        if sideways && !sheet.fullscreen && sheet.video != nil && sheet.expanded {
            turnsFreely = true
            followTurning = true
            sheet.fullscreen = true
        } else if !sideways && sheet.fullscreen && followTurning {
            turnsFreely = true
            sheet.fullscreen = false
        }
    }

    /// The app came to the front, or left it, perhaps for the switch that locks the screen's turning.
    func front(_ active: Bool) {
        if !active { turnsFreely = false }
    }

    /// Asks for the ways the screen may turn now, and turns it where only one way is left.
    func turnScreen() {
        guard let sheet else { return }
        let wanted: UIInterfaceOrientationMask
        if sheet.fullscreen {
            wanted = followTurning ? .allButUpsideDown : .landscape
        } else if sheet.video != nil && sheet.expanded && !keepUpright {
            wanted = .allButUpsideDown
        } else {
            wanted = .portrait
        }
        guard wanted != ScreenTurning.allowed else { return }
        ScreenTurning.allowed = wanted
        guard let scene = UIApplication.shared.connectedScenes.compactMap({ $0 as? UIWindowScene }).first else { return }
        scene.keyWindow?.rootViewController?.setNeedsUpdateOfSupportedInterfaceOrientations()
        if wanted == .landscape || wanted == .portrait {
            scene.requestGeometryUpdate(.iOS(interfaceOrientations: wanted)) { _ in }
        }
    }

    private var screenSideways: Bool {
        UIApplication.shared.connectedScenes.compactMap { $0 as? UIWindowScene }.first?.interfaceOrientation.isLandscape ?? false
    }

    /// Only lets the system's turning take over again, never turns the screen itself: after full screen
    /// from the button, once the phone is held sideways; after full screen is left by hand, once it is
    /// upright. A phone lying flat says nothing, and a way of holding it only counts once kept for a moment.
    private func consider(_ reading: UIDeviceOrientation, again: Bool = false) {
        let now: Held?
        switch reading {
        case .portrait: now = .upright
        case .landscapeLeft, .landscapeRight: now = .sideways
        case .unknown, .faceUp, .faceDown: now = nil
        default: return
        }
        if now == heldNow && !again { return }
        heldNow = now
        holdCheck?.cancel()
        guard let now else { return }
        holdCheck = Task { @MainActor [weak self] in
            try? await Task.sleep(for: .milliseconds(350))
            guard !Task.isCancelled, let self, self.heldNow == now else { return }
            self.held(now)
        }
    }

    private func held(_ way: Held) {
        guard let sheet else { return }
        switch way {
        case .sideways:
            // Held sideways counts only once the screen is known to turn by itself.
            if sheet.fullscreen && !followTurning && turnsFreely {
                followTurning = true
                turnScreen()
            }
        case .upright:
            if keepUpright {
                keepUpright = false
                turnScreen()
            }
        }
    }
}
