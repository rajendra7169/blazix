import BlazixCore
import LocalAuthentication
import SwiftUI
import UIKit

/// Lock Blazix, as on Android: the app asks for the phone's own face, fingerprint or passcode when it opens,
/// and when it comes back after being away as long as chosen. Until then a cover hides everything; sound
/// playing in the background carries on, and the floating window isn't covered.
@MainActor
final class AppLock: ObservableObject {
    static let shared = AppLock()

    @Published private(set) var locked = false
    /// True while the phone's own lock is asking, which takes the app out of sight without leaving it.
    @Published private(set) var asking = false
    private var opened = false
    private var leftAt: Date?
    /// The phone's lock has asked by itself since the app was last locked, so a cancel isn't asked again at once.
    private var askedByItself = false

    /// Whether the phone has a lock of its own to ask for.
    static var canLock: Bool { LAContext().canEvaluatePolicy(.deviceOwnerAuthentication, error: nil) }

    /// The app has opened: covered when the lock is on, once per start of the app.
    func opened(_ prefs: Preferences) {
        guard !opened else { return }
        opened = true
        if prefs.appLock { lock() }
    }

    /// The app went out of sight.
    func left() {
        if !asking { leftAt = Date() }
    }

    /// The app is back in sight: covered again when it was away at least as long as chosen.
    func cameBack(_ prefs: Preferences) {
        guard let away = leftAt else { return }
        leftAt = nil
        if prefs.appLock && Date().timeIntervalSince(away) >= Double(prefs.lockAfter) * 60 { lock() }
    }

    /// The phone's lock asks by itself, once each time the app is locked, as it opens or comes back.
    func askByItself() {
        guard locked, !askedByItself, !asking else { return }
        askedByItself = true
        Task { await unlock() }
    }

    /// Asks for the phone's own lock, and uncovers the app when it was the person.
    func unlock() async {
        guard locked else { return }
        // With no lock left on the phone, the app opens: it never shuts its person out.
        guard Self.canLock else {
            locked = false
            return
        }
        if await ask("Unlock Blazix") {
            locked = false
            Diagnostics.shared.info(area: "lock", text: "the app was unlocked")
        }
    }

    /// Asks for the phone's own lock; true when it was the person.
    func ask(_ reason: String) async -> Bool {
        guard !asking else { return false }
        asking = true
        defer { asking = false }
        return (try? await LAContext().evaluatePolicy(.deviceOwnerAuthentication, localizedReason: reason)) ?? false
    }

    /// Covers the app, unless the phone has no lock of its own, when it opens freely.
    private func lock() {
        guard Self.canLock else { return }
        locked = true
        askedByItself = false
    }
}

/// What shows over the whole app while it is locked, or out of sight with the lock on, so the list of
/// recent apps shows it covered too: the mark, the words, and a button that asks for the phone's lock.
struct LockCover: View {
    @Environment(\.colors) private var colors
    @ObservedObject private var lock = AppLock.shared

    var body: some View {
        ZStack {
            colors.ground.ignoresSafeArea()
            VStack(spacing: 12) {
                Image("BlazixMark")
                    .resizable()
                    .scaledToFit()
                    .frame(width: 84, height: 84)
                    .accessibilityHidden(true)
                Text("Blazix is locked").font(TextStyle.heading).foregroundStyle(colors.text)
                Text("Unlock to carry on").font(TextStyle.caption).foregroundStyle(colors.muted)
                if lock.locked {
                    PrimaryButton(label: "Unlock") { Task { await lock.unlock() } }
                        .padding(.top, 8)
                }
            }
        }
        // Nothing under the cover can be touched.
        .contentShape(Rectangle())
    }
}

/// The cover in a window of its own over everything, sheets and dialogs included.
@MainActor
final class LockWindow {
    static let shared = LockWindow()
    private var window: UIWindow?
    private var host: UIHostingController<AnyView>?

    func show(_ shown: Bool, colors: ThemeColors) {
        guard shown else {
            window?.isHidden = true
            window = nil
            host = nil
            return
        }
        let cover = AnyView(LockCover().environment(\.colors, colors))
        if let host {
            host.rootView = cover
            return
        }
        guard let scene = UIApplication.shared.connectedScenes.compactMap({ $0 as? UIWindowScene }).first else { return }
        let made = UIWindow(windowScene: scene)
        made.windowLevel = .alert + 1
        let hosting = UIHostingController(rootView: cover)
        made.rootViewController = hosting
        made.isHidden = false
        window = made
        host = hosting
    }
}
