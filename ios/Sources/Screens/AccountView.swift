import BlazixCore
import SwiftUI

/// The person's profile, from the round picture at the top of Home. Blazix works fully without an account;
/// signed in, it shows who they are with a way to their own channel, every account kept on this phone to
/// switch between or remove, another to add, their library coming along, and signing out. As on Android.
struct AccountView: View {
    @EnvironmentObject private var account: AccountModel
    @EnvironmentObject private var library: LibraryModel
    @Environment(\.colors) private var colors
    @Environment(\.open) private var open
    @Environment(\.dismiss) private var dismiss
    @State private var leaving = false
    @State private var reporting = false
    @State private var removing: Account?
    @State private var syncing = SyncState.idle
    @ObservedObject private var updates = UpdateModel.shared

    var body: some View {
        let state = library.state
        let list = account.accounts
        let inUse = account.account
        ScrollView {
            VStack(spacing: 0) {
                header(inUse)
                VStack(spacing: 18) {
                    HStack(spacing: 10) {
                        stat(state.history.count, "watched") { open(.saved(.history)) }
                        stat(state.liked.count, "liked") { open(.saved(.liked)) }
                        stat(state.subscriptions.count, "following") { open(.saved(.subscriptions)) }
                        stat(state.myPlaylists.count, "playlists") { open(.playlists) }
                    }
                    .riseIn(1)
                    if !list.accounts.isEmpty {
                        group(inUse != nil ? "Accounts" : "Accounts on this device") {
                            ForEach(Array(list.accounts.enumerated()), id: \.element.id) { index, kept in
                                if index > 0 { divider }
                                accountRow(kept, inUse: kept.id == list.active)
                            }
                            divider
                            linkRow(.plus, "Add another account", "Sign in to one more Google account and switch with a tap") { signIn() }
                        }
                        .riseIn(2)
                    }
                    if inUse == nil {
                        note("Everything works without an account", "Your history, likes, playlists and the channels you follow stay on this device. Nothing is sent anywhere.")
                            .riseIn(3)
                        if list.accounts.isEmpty {
                            note(
                                "Sign in for your own recommendations",
                                "Sign in with your Google account to bring your YouTube recommendations and subscriptions to Home. You type your password on Google's own page; Blazix never sees it. Videos still play without your account."
                            )
                            .riseIn(4)
                        }
                    } else {
                        group("Your YouTube") {
                            linkRow(.refresh, syncing == .running ? "Bringing it over…" : "Sync now", syncing.text, trailing: syncing == .running ? .spinner : .none) { sync() }
                            divider
                            linkRow(.home, "Home shows your YouTube", "Your recommendations and the latest from your subscriptions come first. The sign-in stays on this device, and videos still play without it.", trailing: .none) {
                                dismiss()
                                SearchAsk.shared.select?(.home)
                            }
                        }
                        .riseIn(3)
                    }
                    group("More") {
                        linkRow(.settings, "Settings", "Playing, captions, downloads, privacy and more") { open(.settings) }
                        divider
                        linkRow(.palette, "Look & feel", "Theme, colours, player and layout") { open(.lookAndFeel) }
                        divider
                        linkRow(.timer, "Time watched", "Each day and week, breaks and bedtime") { open(.settingsPage("wellbeing")) }
                    }
                    .riseIn(4)
                    // Above Sign out, or at the foot when signed out: the version running and a look for a newer one.
                    reportRow.riseIn(5)
                    updateRow.riseIn(5)
                    if let inUse {
                        signOutRow(inUse).riseIn(6)
                    }
                }
                .padding(.horizontal, 20)
                .padding(.top, 18)
            }
            .padding(.bottom, 32)
        }
        .background(colors.ground)
        // Fills in the name and picture when they aren't known yet, such as right after signing in or switching.
        .task(id: inUse?.id) {
            if let signedIn = account.account, signedIn.name == nil {
                _ = try? await Services.engine.describeAccount()
            }
        }
        .sheet(isPresented: $reporting) { ReportSheet() }
        .confirmDialog(
            "Sign out?",
            isPresented: $leaving,
            message: "Home goes back to what this device knows. Your history, likes and playlists stay." + (list.accounts.count > 1 ? " Your other accounts stay here to switch to." : ""),
            confirm: "Sign out"
        ) {
            syncing = .idle
            account.signOut()
        }
        .confirmDialog(
            "Remove this account?",
            isPresented: Binding(get: { removing != nil }, set: { if !$0 { removing = nil } }),
            message: "\(removing?.name ?? "This account") is forgotten on this device. Sign in again to bring it back.",
            confirm: "Remove"
        ) {
            if let gone = removing { account.remove(gone.id) }
            removing = nil
        }
    }

    /// The sign-in page starts empty, so it asks for an account rather than carrying on as the last one.
    private func signIn() {
        account.forgetSignInPage()
        open(.signIn)
    }

    private func sync() {
        guard syncing != .running else { return }
        syncing = .running
        Task {
            let done = (try? await Services.engine.syncAccount(library: library.store))?.boolValue ?? false
            syncing = done ? .done : .failed
        }
    }

    /// The top of the profile: a banner in a gradient made from the accent, soft shapes over it, and the
    /// person's picture overlapping its lower edge, with their name and handle under it, then the way to
    /// their channel, or to signing in.
    private func header(_ inUse: Account?) -> some View {
        VStack(spacing: 0) {
            ZStack(alignment: .bottom) {
                LinearGradient(colors: [colors.accent, Color(hex: 0x6B4BFF).opacity(0.85)], startPoint: .topLeading, endPoint: .bottomTrailing)
                    .overlay(alignment: .topTrailing) { Circle().fill(.white.opacity(0.12)).frame(width: 170, height: 170).offset(x: 40, y: -60) }
                    .overlay(alignment: .bottomLeading) { Circle().fill(.white.opacity(0.08)).frame(width: 120, height: 120).offset(x: -30, y: 50) }
                    .overlay(LinearGradient(colors: [.clear, colors.ground.opacity(0.35)], startPoint: .top, endPoint: .bottom))
                    .frame(height: 150)
                    .clipped()
                    .padding(.bottom, 48)
                Avatar(account: inUse, size: 96)
                    .padding(4)
                    .background(colors.ground, in: Circle())
            }
            // The way back sits on the banner, white, as on Android.
            .overlay(alignment: .topLeading) {
                IconButton(.back, label: "Back", tint: .white) { dismiss() }.padding(8)
            }
            Text(inUse.map { $0.name ?? "Signed in" } ?? "You")
                .font(TextStyle.heading).foregroundStyle(colors.text).lineLimit(1)
                .padding(.top, 10).padding(.horizontal, 20)
                .riseIn(0)
            Text(inUse.map { $0.handle ?? "Your YouTube account" } ?? "Not signed in")
                .font(TextStyle.caption).foregroundStyle(colors.muted).lineLimit(1)
                .padding(.top, 2)
                .riseIn(0)
            if let inUse, let channel = inUse.channelId ?? inUse.handle {
                ActionPill(glyph: .person, label: "View your channel") { open(.channel(id: channel, name: inUse.name)) }
                    .padding(.top, 14)
                    .riseIn(0)
            } else if inUse == nil {
                PrimaryButton(label: "Sign in with Google") { signIn() }
                    .padding(.top, 14)
                    .riseIn(0)
            }
        }
    }

    private func stat(_ value: Int, _ label: String, action: @escaping () -> Void) -> some View {
        Button(action: action) {
            VStack(spacing: 2) {
                Text("\(value)").font(TextStyle.heading).foregroundStyle(colors.text).lineLimit(1)
                Text(label).font(TextStyle.caption).foregroundStyle(colors.muted).lineLimit(1)
            }
            .frame(maxWidth: .infinity)
            .padding(.vertical, 14)
            .background(colors.surface, in: RoundedRectangle(cornerRadius: Corners.card, style: .continuous))
            .contentShape(Rectangle())
        }
        .buttonStyle(PressStyle(pressed: 0.96))
    }

    /// A titled card of rows, as Settings groups its own.
    private func group<Rows: View>(_ title: String, @ViewBuilder rows: @escaping () -> Rows) -> some View {
        VStack(alignment: .leading, spacing: 10) {
            Text(title).font(TextStyle.title).foregroundStyle(colors.text)
            CardGroup { rows() }
        }
        .frame(maxWidth: .infinity, alignment: .leading)
    }

    private var divider: some View {
        Rectangle().fill(colors.line).frame(height: 1).padding(.leading, 64)
    }

    /// One account kept on the phone: its picture, name and handle. The one in use is marked In use;
    /// tapping another uses it. The cross at the end removes it, or signs out of the one in use.
    private func accountRow(_ kept: Account, inUse: Bool) -> some View {
        HStack(spacing: 12) {
            Button {
                account.use(kept.id, library: library.store)
                syncing = .idle
            } label: {
                HStack(spacing: 12) {
                    Avatar(account: kept, size: 38)
                        .overlay(alignment: .bottomTrailing) {
                            if inUse {
                                LineIcon(.check, size: 9)
                                    .foregroundStyle(colors.onAccent)
                                    .frame(width: 12, height: 12)
                                    .background(colors.accent, in: Circle())
                                    .padding(2)
                                    .background(colors.surface, in: Circle())
                            }
                        }
                    VStack(alignment: .leading, spacing: 2) {
                        Text(kept.name ?? "Signed in").font(Typeface.sans(14, weight: 600)).foregroundStyle(colors.text).lineLimit(1)
                        Text(inUse ? "In use" + (kept.handle.map { " · \($0)" } ?? "") : kept.handle ?? "Tap to use this account")
                            .font(TextStyle.caption).foregroundStyle(inUse ? colors.accent : colors.muted).lineLimit(1)
                    }
                    Spacer(minLength: 0)
                }
                .contentShape(Rectangle())
            }
            .buttonStyle(PressStyle(pressed: 0.98))
            .disabled(inUse)
            .accessibilityAddTraits(inUse ? [.isSelected] : [])
            IconButton(.close, label: inUse ? "Sign out" : "Remove \(kept.name ?? "this account")", tint: colors.faint) {
                if inUse { leaving = true } else { removing = kept }
            }
        }
        .padding(.leading, 14)
        .padding(.trailing, 4)
        .padding(.vertical, 10)
    }

    private enum Trailing { case arrow, spinner, none }

    /// A row that leads somewhere or does something: an icon on a soft patch, what it is, a line about it, and an arrow.
    private func linkRow(_ glyph: Glyph, _ title: String, _ help: String?, trailing: Trailing = .arrow, action: @escaping () -> Void) -> some View {
        Button(action: action) {
            HStack(spacing: 12) {
                SettingIcon(glyph: glyph)
                VStack(alignment: .leading, spacing: 2) {
                    Text(title).font(Typeface.sans(14, weight: 600)).foregroundStyle(colors.text)
                    if let help { Text(help).font(TextStyle.caption).foregroundStyle(colors.muted).fixedSize(horizontal: false, vertical: true) }
                }
                Spacer(minLength: 0)
                switch trailing {
                case .arrow: LineIcon(.forward, size: 18).foregroundStyle(colors.faint)
                case .spinner: Spinner(size: 18, line: 2)
                case .none: EmptyView()
                }
            }
            .multilineTextAlignment(.leading)
            .padding(.horizontal, 14)
            .padding(.vertical, 12)
            .contentShape(Rectangle())
        }
        .buttonStyle(PressStyle(pressed: 0.98))
    }

    /// What the update row says: the version running, a newer one found, or how the look went.
    private var updateHelp: String {
        if updates.step == .checking { return "Looking…" }
        if let found = updates.found { return "Blazix \(found.versionName) is available" }
        if updates.step == .failed { return "Couldn't check. Try again later" }
        return "Blazix \(updates.installed) · up to date"
    }

    /// Report a bug, above Check for updates: what went wrong, with the app, the phone and the recent log.
    private var reportRow: some View {
        Button { reporting = true } label: {
            HStack(spacing: 12) {
                SettingIcon(glyph: .info)
                VStack(alignment: .leading, spacing: 2) {
                    Text("Report a bug").font(Typeface.sans(14, weight: 600)).foregroundStyle(colors.text)
                    Text("Copy what went wrong, with the app, the phone and the recent log").font(TextStyle.caption).foregroundStyle(colors.muted).fixedSize(horizontal: false, vertical: true)
                }
                Spacer(minLength: 0)
            }
            .multilineTextAlignment(.leading)
            .padding(.horizontal, 14)
            .padding(.vertical, 12)
            .background(colors.surface, in: RoundedRectangle(cornerRadius: Corners.card, style: .continuous))
            .contentShape(Rectangle())
        }
        .buttonStyle(PressStyle(pressed: 0.98))
    }

    /// Check for updates: looks now and opens the update card for the version found, marked with a small dot in the
    /// accent while there is one.
    private var updateRow: some View {
        Button { updates.ask() } label: {
            HStack(spacing: 12) {
                SettingIcon(glyph: .refresh)
                VStack(alignment: .leading, spacing: 2) {
                    Text("Check for updates").font(Typeface.sans(14, weight: 600)).foregroundStyle(colors.text)
                    Text(updateHelp).font(TextStyle.caption).foregroundStyle(colors.muted).fixedSize(horizontal: false, vertical: true)
                }
                Spacer(minLength: 0)
                if updates.step == .checking {
                    Spinner(size: 18, line: 2)
                } else if updates.found != nil {
                    Circle().fill(colors.accent).frame(width: 8, height: 8).accessibilityLabel("Update available")
                }
            }
            .multilineTextAlignment(.leading)
            .padding(.horizontal, 14)
            .padding(.vertical, 12)
            .background(colors.surface, in: RoundedRectangle(cornerRadius: Corners.card, style: .continuous))
            .contentShape(Rectangle())
        }
        .buttonStyle(PressStyle(pressed: 0.98))
    }

    /// Signing out of the account in use, apart at the foot so it isn't tapped by mistake.
    private func signOutRow(_ inUse: Account) -> some View {
        Button { leaving = true } label: {
            HStack(spacing: 12) {
                SettingIcon(glyph: .back)
                VStack(alignment: .leading, spacing: 2) {
                    Text("Sign out").font(Typeface.sans(14, weight: 600)).foregroundStyle(colors.accent)
                    Text("Signs \(inUse.name ?? "this account") out on this device").font(TextStyle.caption).foregroundStyle(colors.muted).lineLimit(1)
                }
                Spacer(minLength: 0)
            }
            .padding(.horizontal, 14)
            .padding(.vertical, 12)
            .background(colors.surface, in: RoundedRectangle(cornerRadius: Corners.card, style: .continuous))
            .contentShape(Rectangle())
        }
        .buttonStyle(PressStyle(pressed: 0.98))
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

/// Where bringing the account's library over stands, and what the Sync row says about it.
private enum SyncState {
    case idle, running, done, failed

    var text: String {
        switch self {
        case .idle: "Your subscriptions, liked videos, Watch later, history and playlists from YouTube join the ones on this device. It happens each time the app opens."
        case .running: "Bringing your YouTube library over…"
        case .done: "Done. Your YouTube library is on this device too."
        case .failed: "YouTube didn't answer. Try again in a moment."
        }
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
