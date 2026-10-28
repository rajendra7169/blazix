import BlazixCore
import SwiftUI

/// Where to keep a video: Watch later, any of the person's playlists, or a new
/// one. Each row is a switch, so a video can be in several at once. Signed in,
/// the account's own playlists come first, ticked where the video is in them,
/// and a tick puts it in or takes it out there too.
struct SaveSheet: View {
    @EnvironmentObject private var library: LibraryModel
    @EnvironmentObject private var account: AccountModel
    @Environment(\.colors) private var colors
    let video: SavedVideo
    @State private var naming = false
    /// The account's own playlists, read as the sheet opens: nil until they come.
    @State private var onAccount: [AccountPlaylist]?
    @State private var unread = false
    @State private var attempt = 0
    /// Ticks changed here, by playlist, ahead of the service saying so, and the ones on their way.
    @State private var ticked: [String: Bool] = [:]
    @State private var sending: Set<String> = []
    /// The name of a playlist being made on the account, shown as a row until it is.
    @State private var making: String?
    @State private var problem: String?

    var body: some View {
        FitScroll {
            VStack(alignment: .leading, spacing: 0) {
                Text("Save to").font(TextStyle.heading).foregroundStyle(colors.text).padding(.horizontal, 20).padding(.vertical, 12)
                row(.later, "Watch later", detail: nil, on: library.state.isInWatchLater(id: video.id)) {
                    let now = !library.state.isInWatchLater(id: video.id)
                    library.store.toggleWatchLater(video: video)
                    // Signed in, the account's Watch later follows.
                    if account.account != nil {
                        let id = video.id
                        Task { _ = try? await (now ? Services.engine.actions.addToWatchLater(videoId: id) : Services.engine.actions.removeFromWatchLater(videoId: id)) }
                    }
                }
                if account.account != nil {
                    heading("On your account")
                    if unread {
                        HStack(spacing: 10) {
                            Text("Your account's playlists couldn't be read.").font(TextStyle.caption).foregroundStyle(colors.muted)
                            Button("Try again") { attempt += 1 }.font(TextStyle.label).foregroundStyle(colors.accent)
                        }
                        .padding(.horizontal, 20)
                        .padding(.vertical, 10)
                    } else if let lists = onAccount {
                        if let making { row(.save, making, detail: "Making it on your account…", on: false, onLabel: "") {} }
                        ForEach(lists, id: \.id) { playlist in
                            let on = ticked[playlist.id] ?? playlist.holds
                            row(playlist.privacy?.glyph ?? .save, playlist.title, detail: playlist.privacy?.title, on: on) { tick(playlist, on: on) }
                        }
                        if lists.isEmpty && making == nil {
                            Text("No playlists on your account yet.").font(TextStyle.caption).foregroundStyle(colors.muted)
                                .padding(.horizontal, 20)
                                .padding(.vertical, 10)
                        }
                    } else {
                        ForEach(0..<2, id: \.self) { _ in rowSkeleton }
                    }
                    if let problem {
                        Text(problem).font(TextStyle.caption).foregroundStyle(colors.accent)
                            .padding(.horizontal, 20)
                            .padding(.vertical, 6)
                    }
                    if !library.state.myPlaylists.isEmpty { heading("On this phone") }
                }
                ForEach(library.state.myPlaylists, id: \.id) { playlist in
                    row(.save, playlist.name, detail: videosText(playlist.videos.count), on: playlist.has(videoId: video.id)) {
                        library.store.toggleInPlaylist(id: playlist.id, video: video)
                    }
                }
                Button {
                    naming = true
                } label: {
                    HStack(spacing: 16) {
                        Text("+")
                            .font(TextStyle.heading)
                            .foregroundStyle(colors.onAccent)
                            .frame(width: 36, height: 36)
                            .background(colors.accent, in: Circle())
                        Text("New playlist").font(TextStyle.title).foregroundStyle(colors.text)
                        Spacer()
                    }
                    .padding(.horizontal, 20)
                    .padding(.vertical, 14)
                    .contentShape(Rectangle())
                }
                .buttonStyle(.plain)
            }
        }
        // Rises only as high as what it holds, as every sheet does.
        .fitsSheet(colors.surface)
        .task(id: "\(account.account != nil)|\(attempt)") { await readAccount() }
        .task(id: problem) {
            guard problem != nil else { return }
            try? await Task.sleep(for: .seconds(3.5))
            if !Task.isCancelled { problem = nil }
        }
        .nameDialog("New playlist", isPresented: naming(signedIn: false), initial: "", confirm: "Create") { name in
            _ = library.store.createPlaylist(name: name, first: video)
        }
        .newPlaylistDialog(isPresented: naming(signedIn: true), onPhone: { name in
            _ = library.store.createPlaylist(name: name, first: video)
        }, onAccount: { name, privacy in
            making = shownName(name)
            Task { @MainActor in
                if let id = await makeOnAccount(name, privacy: privacy, videos: [video], library: library.store, owner: account.account?.name) {
                    if let made = Services.engine.accountPlaylists.known(id: id) { onAccount = [made] + (onAccount ?? []) }
                } else {
                    problem = makeFailed
                }
                making = nil
            }
        })
    }

    /// The new playlist question that fits: on this phone for someone not signed in, or where it goes for someone who is.
    private func naming(signedIn: Bool) -> Binding<Bool> {
        Binding(get: { naming && (account.account != nil) == signedIn }, set: { naming = $0 })
    }

    private func readAccount() async {
        guard account.account != nil else { return }
        unread = false
        if let found = (try? await Services.engine.accountPlaylists.forVideo(videoId: video.id)) ?? nil {
            onAccount = found
        } else {
            unread = true
        }
    }

    /// Puts the video in `playlist` on the account, or takes it out, at once, and back as it was should the
    /// service not take it. It goes on even when the sheet closes straight after.
    private func tick(_ playlist: AccountPlaylist, on: Bool) {
        guard !sending.contains(playlist.id) else { return }
        ticked[playlist.id] = !on
        sending.insert(playlist.id)
        let id = playlist.id
        let videoId = video.id
        Task { @MainActor in
            let lists = Services.engine.accountPlaylists
            let done = ((try? await (on ? lists.remove(playlistId: id, videoId: videoId) : lists.add(playlistId: id, videoId: videoId)))?.boolValue) ?? false
            sending.remove(id)
            if !done {
                ticked[id] = on
                problem = on ? "It couldn't be taken out of \(playlist.title). Try again." : "It couldn't be added to \(playlist.title). Try again."
            }
        }
    }

    /// A small heading over a part of the sheet, such as On your account.
    private func heading(_ title: String) -> some View {
        Text(title).font(TextStyle.label).foregroundStyle(colors.muted)
            .padding(.horizontal, 20)
            .padding(.top, 12)
            .padding(.bottom, 2)
    }

    /// A row's stand-in while the account's playlists load.
    private var rowSkeleton: some View {
        HStack(spacing: 16) {
            Shimmer().frame(width: 36, height: 36).clipShape(Circle())
            Shimmer().frame(width: 160, height: 14).clipShape(Capsule())
            Spacer(minLength: 0)
        }
        .padding(.horizontal, 20)
        .padding(.vertical, 12)
    }

    private func row(_ glyph: Glyph, _ title: String, detail: String?, on: Bool, onLabel: String = "Saved here", action: @escaping () -> Void) -> some View {
        SaveRow(glyph: glyph, title: title, detail: detail, on: on, onLabel: onLabel, action: action)
    }
}

/// One row of the Save sheet or the privacy sheet: an icon, the name with a line under it, and a tick when on.
private struct SaveRow: View {
    @Environment(\.colors) private var colors
    let glyph: Glyph
    let title: String
    let detail: String?
    let on: Bool
    var onLabel = "Saved here"
    let action: () -> Void

    var body: some View {
        Button(action: action) {
            HStack(spacing: 16) {
                LineIcon(glyph, size: 18)
                    .foregroundStyle(colors.accent)
                    .frame(width: 36, height: 36)
                    .background(colors.raised, in: Circle())
                VStack(alignment: .leading, spacing: 2) {
                    Text(title).font(TextStyle.title).foregroundStyle(colors.text).lineLimit(1)
                    if let detail { Text(detail).font(TextStyle.caption).foregroundStyle(colors.muted) }
                }
                Spacer()
                ZStack {
                    Circle().fill(on ? colors.accent : colors.raised)
                    if on { LineIcon(.check, size: 16).foregroundStyle(colors.onAccent) }
                }
                .frame(width: 24, height: 24)
                .accessibilityLabel(on ? onLabel : "Not chosen")
            }
            .padding(.horizontal, 20)
            .padding(.vertical, 12)
            .contentShape(Rectangle())
        }
        .buttonStyle(.plain)
    }
}

/// Who can see one of the account's playlists, to choose: Public, Unlisted or Private, each with what it means.
struct PrivacySheet: View {
    @Environment(\.colors) private var colors
    @Environment(\.dismiss) private var dismiss
    let chosen: PlaylistPrivacy?
    let onPick: (PlaylistPrivacy) -> Void

    var body: some View {
        VStack(alignment: .leading, spacing: 0) {
            Text("Who can see it").font(TextStyle.heading).foregroundStyle(colors.text).padding(.horizontal, 20).padding(.vertical, 12)
            ForEach(PlaylistPrivacy.entries, id: \.self) { each in
                SaveRow(glyph: each.glyph, title: each.title, detail: each.help, on: each == chosen, onLabel: "Chosen") {
                    dismiss()
                    onPick(each)
                }
            }
        }
        .padding(.top, 12)
        .padding(.bottom, 12)
        .frame(maxWidth: .infinity, alignment: .leading)
        .fitsSheet(colors.surface)
    }
}

extension PlaylistPrivacy {
    /// The mark for who can see a playlist: the world for public, a link for unlisted, a lock for private.
    var glyph: Glyph { self == .anyone ? .globe : self == .unlisted ? .link : .lock }
}

/// What a playlist with no name typed is called, as the service calls it.
func shownName(_ name: String) -> String {
    let trimmed = name.trimmingCharacters(in: .whitespacesAndNewlines)
    return trimmed.isEmpty ? "My playlist" : trimmed
}

/// Said when the service didn't make a playlist on the account.
let makeFailed = "The playlist couldn't be made on your account. Try again."

/// Makes a playlist named `name` on the account, seen as `privacy` says, holding `videos`, and keeps it among
/// the library's playlists so it shows there at once. Its id, or nil when the service didn't make it.
@MainActor func makeOnAccount(_ name: String, privacy: PlaylistPrivacy, videos: [SavedVideo], library: LibraryStore, owner: String?) async -> String? {
    guard let id = (try? await Services.engine.accountPlaylists.create(title: name, privacy: privacy, videoIds: videos.map(\.id))) ?? nil else { return nil }
    library.keepPlaylist(playlist: SavedPlaylist(id: id, title: shownName(name), channelName: owner, picture: videos.first?.picture, sizeText: videosText(videos.count), at: 0))
    return id
}

extension View {
    /// The new playlist the Library and the Playlists page make, empty, opened once made: on this phone, or
    /// for someone signed in, on their account if they choose, once the service has made it. `onProblem`
    /// hears when the service didn't make it.
    func newPlaylistAsk(isPresented: Binding<Bool>, onProblem: @escaping (String) -> Void) -> some View {
        modifier(NewPlaylistAsk(isPresented: isPresented, onProblem: onProblem))
    }
}

@MainActor
private struct NewPlaylistAsk: ViewModifier {
    @EnvironmentObject private var library: LibraryModel
    @EnvironmentObject private var account: AccountModel
    @Environment(\.open) private var open
    @Binding var isPresented: Bool
    let onProblem: (String) -> Void

    func body(content: Content) -> some View {
        content
            .nameDialog("New playlist", isPresented: asked(signedIn: false), initial: "", confirm: "Create", onDone: onPhone)
            .newPlaylistDialog(isPresented: asked(signedIn: true), onPhone: onPhone) { name, privacy in
                let store = library.store
                let owner = account.account?.name
                Task { @MainActor in
                    if let id = await makeOnAccount(name, privacy: privacy, videos: [], library: store, owner: owner) {
                        open(.playlist(id: id, title: shownName(name)))
                    } else {
                        onProblem(makeFailed)
                    }
                }
            }
    }

    private func onPhone(_ name: String) {
        open(.myPlaylist(library.store.createPlaylist(name: name, first: nil)))
    }

    private func asked(signedIn: Bool) -> Binding<Bool> {
        Binding(get: { isPresented && (account.account != nil) == signedIn }, set: { isPresented = $0 })
    }
}

/// "1 video", "12 videos".
func videosText(_ count: Int) -> String { count == 1 ? "1 video" : "\(count) videos" }

/// "1 song", "12 songs".
func songsText(_ count: Int) -> String { count == 1 ? "1 song" : "\(count) songs" }

// MARK: Sheets that fit what they hold

/// The tallest a sheet that fits its content rises: most of the screen, leaving the top in view.
@MainActor var sheetCap: CGFloat { UIScreen.main.bounds.height * 0.9 }

/// The strip at the screen's foot kept for the home bar, which a sheet's content stays above: a sheet that
/// fits its content rises this much more, or its last row sits under the bar until scrolled to.
@MainActor var homeBarRoom: CGFloat {
    UIApplication.shared.connectedScenes.compactMap { ($0 as? UIWindowScene)?.keyWindow }.first?.safeAreaInsets.bottom ?? 0
}

extension View {
    /// A bottom sheet that rises only as high as its content, as the item menu does, on `background`;
    /// content taller than most of the screen scrolls inside it, in a `FitScroll`.
    func fitsSheet(_ background: Color) -> some View {
        modifier(FitSheet(background: background))
    }
}

private struct FitSheet: ViewModifier {
    let background: Color
    /// How tall the content is, once measured; until then the sheet opens at half the screen.
    @State private var height: CGFloat?

    func body(content: Content) -> some View {
        content
            .fixedSize(horizontal: false, vertical: true)
            .background(GeometryReader { box in
                Color.clear
                    .onAppear { height = box.size.height }
                    .onChange(of: box.size.height) { _, now in height = now }
            })
            .frame(maxWidth: .infinity, maxHeight: .infinity, alignment: .top)
            .background(background)
            .presentationDetents(height.map { [.height(min(max($0 + homeBarRoom, 120), sheetCap))] } ?? [.medium])
            .presentationBackground(background)
            .presentationDragIndicator(.visible)
    }
}

/// The scrolling part of a sheet that fits its content: as tall as what it holds, up to most of the
/// screen with room left for what stands above it, scrolling beyond that.
struct FitScroll<Content: View>: View {
    @ViewBuilder let content: () -> Content
    @State private var height: CGFloat = 0

    init(@ViewBuilder content: @escaping () -> Content) {
        self.content = content
    }

    var body: some View {
        ScrollView {
            content()
                .background(GeometryReader { box in
                    Color.clear
                        .onAppear { height = box.size.height }
                        .onChange(of: box.size.height) { _, now in height = now }
                })
        }
        .frame(height: height > 0 ? min(height, sheetCap - fitScrollRoomAbove - homeBarRoom) : nil)
        .scrollBounceBehavior(.basedOnSize)
    }
}

/// Room kept for a sheet's heading and buttons outside its scrolling part.
private let fitScrollRoomAbove: CGFloat = 120
