import BlazixCore
import SwiftUI

/// The person's account. Blazix works fully without one; signing in only adds
/// their own recommendations and subscriptions to Home.
struct AccountView: View {
    @EnvironmentObject private var account: AccountModel
    @EnvironmentObject private var library: LibraryModel
    @Environment(\.colors) private var colors
    @Environment(\.open) private var open
    @Environment(\.dismiss) private var dismiss
    @State private var leaving = false
    @State private var syncing = "Your subscriptions, liked videos, Watch later, history and playlists from YouTube join the ones on this device. It happens each time the app opens."
    @State private var busy = false

    var body: some View {
        let state = library.state
        ScrollView {
            VStack(spacing: 18) {
                banner
                VStack(spacing: 4) {
                    Text(account.account.map { $0.name ?? "Signed in" } ?? "You").font(TextStyle.heading).foregroundStyle(colors.text)
                    Text(account.account.map { $0.handle ?? "Your YouTube account" } ?? "Not signed in").font(TextStyle.caption).foregroundStyle(colors.muted)
                }
                .riseIn(0)
                HStack(spacing: 12) {
                    stat(state.history.count, "watched")
                    stat(state.liked.count, "liked")
                    stat(state.subscriptions.count, "following")
                    stat(state.myPlaylists.count, "playlists")
                }
                .padding(.horizontal, 20)
                .riseIn(1)
                if account.account == nil {
                    note("Everything works without an account", "Your history, likes, playlists and the channels you follow stay on this device. Nothing is sent anywhere.")
                        .riseIn(2)
                    note(
                        "Sign in for your own recommendations",
                        "Sign in with your Google account to bring your YouTube recommendations and subscriptions to Home. You type your password on Google's own page; Blazix never sees it. Videos still play without your account."
                    )
                    .riseIn(3)
                    PrimaryButton(label: "Sign in with Google") { open(.signIn) }.padding(.horizontal, 20).riseIn(4)
                } else {
                    note("Home shows your YouTube", "Your recommendations and the latest from your subscriptions come first on Home. The sign-in stays on this device, and videos still play without it.")
                        .riseIn(2)
                    note("Your library comes along", syncing).riseIn(3)
                    HStack(spacing: 10) {
                        PrimaryButton(label: busy ? "Bringing it over…" : "Sync now") {
                            guard !busy else { return }
                            busy = true
                            syncing = "Bringing your YouTube library over…"
                            Task {
                                let done = (try? await Services.engine.syncAccount(library: library.store))?.boolValue ?? false
                                syncing = done ? "Done. Your YouTube library is on this device too." : "YouTube didn't answer. Try again in a moment."
                                busy = false
                            }
                        }
                        PrimaryButton(label: "Sign out") { leaving = true }
                    }
                    .padding(.horizontal, 20)
                    .riseIn(4)
                }
            }
            .padding(.bottom, 32)
        }
        .background(colors.ground)
        .task(id: account.account?.cookies) {
            if let signedIn = account.account, signedIn.name == nil {
                _ = try? await Services.engine.describeAccount()
            }
        }
        .confirmDialog("Sign out?", isPresented: $leaving, message: "Home goes back to what this device knows. Your history, likes and playlists stay.", confirm: "Sign out") {
            account.signOut()
        }
    }

    /// A banner in a gradient made from the accent, with soft shapes over it,
    /// and the person's picture overlapping its lower edge.
    private var banner: some View {
        ZStack(alignment: .bottom) {
            LinearGradient(colors: [colors.accent, Color(hex: 0x6B4BFF).opacity(0.85)], startPoint: .topLeading, endPoint: .bottomTrailing)
                .overlay(alignment: .topTrailing) { Circle().fill(.white.opacity(0.12)).frame(width: 170, height: 170).offset(x: 40, y: -60) }
                .overlay(alignment: .bottomLeading) { Circle().fill(.white.opacity(0.08)).frame(width: 120, height: 120).offset(x: -30, y: 50) }
                .frame(height: 150)
                .clipped()
                .padding(.bottom, 48)
            Avatar(account: account.account, size: 96)
                .padding(4)
                .background(colors.ground, in: Circle())
        }
        // The way back sits on the banner, white, as on Android.
        .overlay(alignment: .topLeading) {
            IconButton(.back, label: "Back", tint: .white) { dismiss() }.padding(8)
        }
    }

    private func stat(_ value: Int, _ label: String) -> some View {
        VStack(spacing: 2) {
            Text("\(value)").font(TextStyle.heading).foregroundStyle(colors.text)
            Text(label).font(TextStyle.caption).foregroundStyle(colors.muted)
        }
        .frame(maxWidth: .infinity)
        .padding(.vertical, 14)
        .background(colors.surface, in: RoundedRectangle(cornerRadius: Corners.card, style: .continuous))
    }

    private func note(_ title: String, _ text: String) -> some View {
        VStack(alignment: .leading, spacing: 4) {
            Text(title).font(TextStyle.title).foregroundStyle(colors.text)
            Text(text).font(TextStyle.caption).foregroundStyle(colors.muted)
        }
        .frame(maxWidth: .infinity, alignment: .leading)
        .padding(16)
        .background(colors.surface, in: RoundedRectangle(cornerRadius: Corners.card, style: .continuous))
        .padding(.horizontal, 20)
    }
}

/// Google's own sign-in page, full screen. Once the person is in, it returns to Account.
struct SignInView: View {
    @EnvironmentObject private var account: AccountModel
    @EnvironmentObject private var library: LibraryModel
    @Environment(\.colors) private var colors
    @Environment(\.dismiss) private var dismiss
    @State private var failed = false

    var body: some View {
        Group {
            if failed {
                VStack(spacing: 14) {
                    Text("The sign-in didn't finish. Try again.").font(TextStyle.body).foregroundStyle(colors.text)
                        .multilineTextAlignment(.center)
                    PrimaryButton(label: "Try again") { failed = false }
                }
                .padding(32)
                .frame(maxWidth: .infinity, maxHeight: .infinity)
            } else {
                SignInPage { cookies in
                    if account.store.signIn(cookies: cookies) {
                        Diagnostics.shared.info(area: "account", text: "signed in")
                        Task {
                            _ = try? await Services.engine.describeAccount()
                            _ = try? await Services.engine.syncAccount(library: library.store)
                        }
                        dismiss()
                    } else {
                        failed = true
                    }
                }
            }
        }
        .safeAreaInset(edge: .top, spacing: 0) {
            ScreenHeader("Sign in").background(colors.ground)
        }
        .background(colors.ground)
    }
}
