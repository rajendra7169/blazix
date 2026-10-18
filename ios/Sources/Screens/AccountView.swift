import BlazixCore
import SwiftUI

/// The person's account. Blazix works fully without one; signing in only adds
/// their own recommendations and subscriptions to Home.
struct AccountView: View {
    @EnvironmentObject private var account: AccountModel
    @EnvironmentObject private var library: LibraryModel
    @Environment(\.colors) private var colors
    @Environment(\.open) private var open
    @State private var leaving = false

    var body: some View {
        let state = library.state
        ScrollView {
            VStack(spacing: 18) {
                VStack(spacing: 8) {
                    Avatar(account: account.account, size: 88)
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
                .riseIn(1)
                if account.account == nil {
                    note("Everything works without an account", "Your history, likes, playlists and the channels you follow stay on this phone. Nothing is sent anywhere.")
                        .riseIn(2)
                    note(
                        "Sign in for your own recommendations",
                        "Sign in with your Google account to bring your YouTube recommendations and subscriptions to Home. You type your password on Google's own page; Blazix never sees it. Videos still play without your account."
                    )
                    .riseIn(3)
                    PrimaryButton(label: "Sign in with Google") { open(.signIn) }.riseIn(4)
                } else {
                    note("Home shows your YouTube", "Your recommendations and the latest from your subscriptions come first on Home. The sign-in stays on this phone, and videos still play without it.")
                        .riseIn(2)
                    PrimaryButton(label: "Sign out") { leaving = true }.riseIn(3)
                }
            }
            .padding(.horizontal, 20)
            .padding(.bottom, 32)
        }
        .background(colors.ground)
        .navigationTitle("Account")
        .navigationBarTitleDisplayMode(.inline)
        .task(id: account.account?.cookies) {
            if let signedIn = account.account, signedIn.name == nil {
                _ = try? await Services.engine.describeAccount()
            }
        }
        .alert("Sign out?", isPresented: $leaving) {
            Button("Sign out", role: .destructive) { account.signOut() }
            Button("Cancel", role: .cancel) {}
        } message: {
            Text("Home goes back to what this phone knows. Your history, likes and playlists stay.")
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
    }
}

/// Google's own sign-in page, full screen. Once the person is in, it returns to Account.
struct SignInView: View {
    @EnvironmentObject private var account: AccountModel
    @Environment(\.colors) private var colors
    @Environment(\.dismiss) private var dismiss
    @State private var failed = false

    var body: some View {
        Group {
            if failed {
                VStack(spacing: 14) {
                    Text("The sign-in didn't finish. Try again.").font(TextStyle.body).foregroundStyle(colors.text)
                    PrimaryButton(label: "Try again") { failed = false }
                }
                .frame(maxWidth: .infinity, maxHeight: .infinity)
            } else {
                SignInPage { cookies in
                    if account.store.signIn(cookies: cookies) {
                        Task { _ = try? await Services.engine.describeAccount() }
                        dismiss()
                    } else {
                        failed = true
                    }
                }
            }
        }
        .background(colors.ground)
        .navigationTitle("Sign in")
        .navigationBarTitleDisplayMode(.inline)
    }
}
