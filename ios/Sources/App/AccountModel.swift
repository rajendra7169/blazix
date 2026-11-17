import BlazixCore
import SwiftUI
import WebKit

/// The person's accounts from the shared store, when they choose to sign in: the one in use and every
/// one kept on the phone. Views redraw when they change.
@MainActor
final class AccountModel: ObservableObject {
    let store = Services.accountStore
    private var watching: KotlinAutoCloseable?
    private var watchingAll: KotlinAutoCloseable?

    @Published private(set) var account: Account?
    @Published private(set) var accounts: AccountList

    init() {
        account = store.current
        accounts = store.all
        watching = store.watch { [weak self] next in
            Task { @MainActor in
                let switched = self?.account?.id != next?.id
                self?.account = next
                // Another account in use: the bell asks afresh, for that account's own count.
                if switched { await InboxModel.shared.checkService() }
            }
        }
        watchingAll = store.watchAccounts { [weak self] next in
            Task { @MainActor in self?.accounts = next }
        }
    }

    deinit {
        watching?.close()
        watchingAll?.close()
    }

    func signOut() {
        store.signOut()
        Diagnostics.shared.info(area: "account", text: "signed out")
        forgetSignInPage()
    }

    /// Uses the account `id` from now on, as tapping it in the list does: Home, Library and the
    /// subscriptions follow at once, and the account's library is brought over.
    func use(_ id: String, library: LibraryStore) {
        guard store.current?.id != id, store.switchTo(id: id) else { return }
        Diagnostics.shared.info(area: "account", text: "switched to another account (\(store.all.accounts.count) on this device)")
        Task {
            if store.current?.name == nil { _ = try? await Services.engine.describeAccount() }
            _ = try? await Services.engine.syncAccount(library: library)
        }
    }

    /// Forgets the account `id` on this phone; the one in use signs out.
    func remove(_ id: String) {
        store.remove(id: id)
    }

    /// Forgets the sign-in page's cookies, so the next sign-in starts fresh and asks which account
    /// rather than carrying on as the last one.
    func forgetSignInPage() {
        WKWebsiteDataStore.default().removeData(ofTypes: WKWebsiteDataStore.allWebsiteDataTypes(), modifiedSince: .distantPast) {}
    }
}

/// Google's own sign-in page for YouTube. The person types their password into
/// Google's page; once it sends them on to YouTube signed in, the cookies it
/// left are handed back. Blazix never sees the password.
struct SignInPage: UIViewRepresentable {
    let onSignedIn: (String) -> Void

    func makeCoordinator() -> Coordinator { Coordinator(onSignedIn: onSignedIn) }

    func makeUIView(context: Context) -> WKWebView {
        let view = WKWebView(frame: .zero, configuration: WKWebViewConfiguration())
        view.navigationDelegate = context.coordinator
        if let url = URL(string: Self.signIn) { view.load(URLRequest(url: url)) }
        return view
    }

    func updateUIView(_ view: WKWebView, context: Context) {}

    @MainActor
    final class Coordinator: NSObject, WKNavigationDelegate {
        let onSignedIn: (String) -> Void
        private var handedBack = false

        init(onSignedIn: @escaping (String) -> Void) {
            self.onSignedIn = onSignedIn
        }

        func webView(_ webView: WKWebView, didFail navigation: WKNavigation!, withError error: Error) {
            noteFailure(error)
        }

        func webView(_ webView: WKWebView, didFailProvisionalNavigation navigation: WKNavigation!, withError error: Error) {
            noteFailure(error)
        }

        /// The sign-in page couldn't load, for the problem report: only the error, never the address or the account.
        private func noteFailure(_ error: Error) {
            let error = error as NSError
            // A page left for the next one, as the sign-in moves on, isn't a failure.
            if error.domain == NSURLErrorDomain && error.code == NSURLErrorCancelled { return }
            Diagnostics.shared.warn(area: "account", text: "the sign-in page couldn't load: \(error.domain) \(error.code)")
        }

        func webView(_ webView: WKWebView, didFinish navigation: WKNavigation!) {
            guard !handedBack, let host = webView.url?.host, host.hasSuffix("youtube.com") else { return }
            let store = webView.configuration.websiteDataStore.httpCookieStore
            Task { @MainActor in
                let cookies = await store.allCookies().filter { $0.domain.hasSuffix("youtube.com") }
                let header = cookies.map { "\($0.name)=\($0.value)" }.joined(separator: "; ")
                guard !handedBack, header.contains("SAPISID=") else { return }
                handedBack = true
                onSignedIn(header)
            }
        }
    }

    /// Google's sign-in, continuing to YouTube once done.
    private static let signIn = "https://accounts.google.com/ServiceLogin?service=youtube&passive=true&hl=en"
        + "&continue=https%3A%2F%2Fwww.youtube.com%2Fsignin%3Faction_handle_signin%3Dtrue%26hl%3Den%26next%3Dhttps%253A%252F%252Fwww.youtube.com%252F"
}

/// The account's picture, or a person in a circle.
struct Avatar: View {
    @Environment(\.colors) private var colors
    let account: Account?
    let size: CGFloat

    var body: some View {
        ZStack {
            Circle().fill(colors.raised)
            LineIcon(.person, size: size * 0.5).foregroundStyle(colors.muted)
            if let picture = account?.picture, let url = URL(string: picture) {
                RemotePicture(url: url, points: size)
            }
        }
        .frame(width: size, height: size)
        .clipShape(Circle())
    }
}
