import BlazixCore
import SwiftUI

// The pages opened from a feed: a channel, a playlist, a topic, and all of one shelf.

/// A playlist's page: its cover, name, owner and videos, to play, shuffle or keep. The person's own playlist on
/// their account can be renamed, made public, unlisted or private, and deleted here, and a video's menu takes
/// it out of the playlist.
struct PlaylistView: View {
    /// The player, only handed videos to play: read without observing it, so this isn't drawn again each time the
    /// player changes, many times a second while the small player is dragged.
    @Environment(\.models) private var models
    private var sheet: PlayerSheetModel { models.sheet! }
    @EnvironmentObject private var library: LibraryModel
    @EnvironmentObject private var account: AccountModel
    @Environment(\.colors) private var colors
    @Environment(\.open) private var open
    @Environment(\.dismiss) private var dismiss
    @Environment(\.tabShowing) private var showing
    let id: String
    let title: String?
    @State private var page: Loadable<PlaylistPage> = .loading
    /// A mix started playing as it opened.
    @State private var started = false
    /// The whole playlist being downloaded, its sheet open.
    @State private var downloadingAll = false
    /// The account's list of playlists said this one is the person's own, asked when the page didn't say.
    @State private var ownSeen = false
    /// A new name or privacy shows at once, before the page is read again.
    @State private var renamed: String?
    @State private var privacy: PlaylistPrivacy?
    @State private var renaming = false
    @State private var choosingPrivacy = false
    @State private var deleting = false
    @State private var problem: String?
    @StateObject private var videos = PagedModel(
        name: "videos",
        first: { nil },
        more: { next in (try? await Services.engine.playlists.more(next: next)) ?? nil }
    )

    var body: some View {
        VStack(spacing: 0) {
            ScreenHeader(renamed ?? page.value?.title ?? title ?? "")
            ScrollView {
                LazyVStack(alignment: .leading, spacing: 16) {
                    switch page {
                    case .loading: FeedSkeleton()
                    case .failed: ProblemView { Task { await load() } }
                    case .ready(let playlist): content(playlist)
                    }
                }
                .padding(.horizontal, 20)
                .padding(.bottom, 32)
            }
        }
        .background(colors.ground)
        .task { if page.value == nil { await load() } }
        .sheet(isPresented: $downloadingAll) {
            // The whole playlist: its later pages are read first, up to a few hundred videos.
            DownloadManySheet(name: page.value?.title ?? title ?? "this playlist") { await allVideos() }
        }
        .task(id: "\(page.value?.id ?? "")|\(account.account?.id ?? "")") { await askWhetherOwn() }
        .task(id: problem) {
            guard problem != nil else { return }
            try? await Task.sleep(for: .seconds(3.5))
            if !Task.isCancelled { problem = nil }
        }
        .nameDialog("Rename playlist", isPresented: $renaming, initial: renamed ?? page.value?.title ?? "", confirm: "Save") { name in rename(name) }
        .sheet(isPresented: $choosingPrivacy) { PrivacySheet(chosen: shownPrivacy) { changePrivacy($0) } }
        .confirmDialog(
            "Delete this playlist?",
            isPresented: $deleting,
            message: "It goes from your account, on every device. The videos in it stay on the service.",
            confirm: "Delete"
        ) { delete() }
    }

    /// Every video of the playlist, its later pages read first, up to `manyAtMost`.
    private func allVideos() async -> [ItemVideo] {
        var idle = 0
        while videos.hasMore && videos.items.count < Self.manyAtMost && idle < 40 && !Task.isCancelled {
            let before = videos.items.count
            if videos.loading { try? await Task.sleep(for: .milliseconds(200)) } else { await videos.loadMore() }
            if videos.failed { break }
            if videos.items.count == before { idle += 1 }
        }
        return videos.items.compactMap { $0 as? ItemVideo }
    }

    private static let manyAtMost = 300

    /// The person's own playlist: its page says so, or the account's list of playlists does.
    private var own: Bool {
        guard account.account != nil, let playlist = page.value else { return false }
        return playlist.editable || ownSeen || Services.engine.accountPlaylists.isOwn(id: id)
    }

    private var shownPrivacy: PlaylistPrivacy? { privacy ?? page.value?.privacy ?? Services.engine.accountPlaylists.known(id: id)?.privacy }

    @ViewBuilder private func content(_ playlist: PlaylistPage) -> some View {
        Thumbnail(url: playlist.cover.first.flatMap { URL(string: $0.url) }, corner: playlist.sizeText, radius: Corners.card)
            .aspectRatio(16 / 9, contentMode: .fit)
        VStack(alignment: .leading, spacing: 4) {
            Text(renamed ?? playlist.title).font(TextStyle.heading).foregroundStyle(colors.text)
            // The person's own says who can see it where the owner would be.
            let about = own ? [shownPrivacy?.title ?? "Your playlist", playlist.sizeText] : [playlist.ownerName, playlist.viewsText]
            Text(about.compactMap { $0 }.joined(separator: " · ")).font(TextStyle.caption).foregroundStyle(colors.muted)
            if let about = playlist.description_, !about.isEmpty {
                Text(about).font(TextStyle.caption).foregroundStyle(colors.muted).lineLimit(3)
            }
            if let problem {
                Text(problem).font(TextStyle.caption).foregroundStyle(colors.accent)
            }
        }
        ScrollView(.horizontal, showsIndicators: false) {
            HStack(spacing: 8) {
                if videos.items.contains(where: { $0 is ItemVideo }) {
                    ActionPill(glyph: .play, label: "Play all") { playing(playlist) }
                    ActionPill(glyph: .shuffle, label: "Shuffle") { playing(playlist, shuffle: true) }
                    ActionPill(glyph: .offline, label: "Download") { downloadingAll = true }
                }
                if own {
                    // The account keeps it already; these change it there.
                    ActionPill(glyph: .edit, label: "Rename") { renaming = true }
                    ActionPill(glyph: shownPrivacy?.glyph ?? .lock, label: shownPrivacy?.title ?? "Who can see it") { choosingPrivacy = true }
                    ActionPill(glyph: .trash, label: "Delete") { deleting = true }
                } else {
                    let saved = library.state.isSaved(playlistId: playlist.id)
                    ActionPill(glyph: saved ? .saveFilled : .save, label: saved ? "Saved" : "Save", on: saved) {
                        library.store.togglePlaylist(playlist: SavedPlaylist.Companion.shared.from(page: playlist))
                    }
                }
            }
            .padding(.horizontal, 20)
        }
        .padding(.horizontal, -20)
        // A video tapped plays from there in the list, with the list after it.
        PagedFeed(model: videos) {
            if own { EmptyStateView(glyph: .save, title: "Nothing here yet", help: "Tap Save under any video and pick this playlist.") }
        }
            // A short tapped plays among the playlist's short videos, from that one on.
            .playsAsList(videos.items, title: playlist.title, owner: playlist.ownerName, id: playlist.id, videos: false)
            .environment(\.videoTap, { video in playing(playlist, from: video) })
            .environment(\.removeFromList, own ? { video in remove(video) } : nil)
            // A mix plays as soon as it opens, as in the service's app, its page staying under the player.
            .task(id: "\(videos.items.count)|\(showing)") {
                // Only while its tab is in front: a mix whose page came while the person went elsewhere waits for them.
                guard !started, showing, id.hasPrefix("RD"), videos.items.contains(where: { $0 is ItemVideo }) else { return }
                started = true
                playing(playlist)
            }
    }

    /// Plays the list from `from`, or from its first video; with `shuffle`, in a mixed order.
    private func playing(_ playlist: PlaylistPage, from: VideoData? = nil, shuffle: Bool = false) {
        let all = videos.items.compactMap { $0 as? ItemVideo }.map(VideoData.init)
        let list = PlayingList(title: playlist.title, videos: shuffle ? all.shuffled() : all, id: playlist.id, owner: playlist.ownerName)
        let at = from.flatMap { chosen in list.videos.firstIndex { $0.id == chosen.id } } ?? 0
        sheet.playList(list, from: at)
    }

    /// Signed in, a playlist of the person's own may not show it on its page, as an empty one's can't: the
    /// account's list says, asked once with a video of its own, or one the person watched.
    private func askWhetherOwn() async {
        guard account.account != nil, id.hasPrefix("PL"), let playlist = page.value, !playlist.editable,
              !Services.engine.accountPlaylists.isOwn(id: id) else { return }
        let first = videos.items.compactMap { $0 as? ItemVideo }.first.map { "\($0.id)" }
        guard let probe = first ?? library.state.history.first?.id ?? library.state.liked.first?.id else { return }
        _ = try? await Services.engine.accountPlaylists.forVideo(videoId: probe)
        ownSeen = Services.engine.accountPlaylists.isOwn(id: id)
    }

    /// Takes `video` out of the list at once, and back in its place should the account not take it.
    private func remove(_ video: VideoData) {
        guard let taken = videos.take(videoId: video.id) else { return }
        let playlistId = id
        Task { @MainActor in
            let done = ((try? await Services.engine.accountPlaylists.remove(playlistId: playlistId, videoId: video.id))?.boolValue) ?? false
            if !done {
                videos.putBack(taken.item, at: taken.at)
                problem = "\"\(video.title)\" couldn't be taken out. Try again."
            }
        }
    }

    private func rename(_ name: String) {
        let trimmed = name.trimmingCharacters(in: .whitespacesAndNewlines)
        guard !trimmed.isEmpty else { return }
        let before = renamed
        renamed = trimmed
        let playlistId = id
        Task { @MainActor in
            if ((try? await Services.engine.accountPlaylists.rename(id: playlistId, title: trimmed))?.boolValue) ?? false {
                let kept = library.state.playlists.first { $0.id == playlistId } ?? page.value.map { SavedPlaylist.Companion.shared.from(page: $0) }
                if let kept {
                    library.store.keepPlaylist(playlist: SavedPlaylist(id: kept.id, title: trimmed, channelName: kept.channelName, picture: kept.picture, sizeText: kept.sizeText, at: kept.at))
                }
            } else {
                renamed = before
                problem = "It couldn't be renamed on your account. Try again."
            }
        }
    }

    private func changePrivacy(_ chosen: PlaylistPrivacy) {
        let before = privacy
        privacy = chosen
        let playlistId = id
        Task { @MainActor in
            if !(((try? await Services.engine.accountPlaylists.changePrivacy(id: playlistId, privacy: chosen))?.boolValue) ?? false) {
                privacy = before
                problem = "Who can see it couldn't be changed. Try again."
            }
        }
    }

    private func delete() {
        let playlistId = id
        Task { @MainActor in
            if ((try? await Services.engine.accountPlaylists.delete(id: playlistId))?.boolValue) ?? false {
                library.store.forgetPlaylist(id: playlistId)
                dismiss()
            } else {
                problem = "It couldn't be deleted from your account. Try again."
            }
        }
    }

    private func load() async {
        page = .loading
        let started = Date()
        if let found = (try? await Services.engine.playlists.get(id: id)) ?? nil {
            videos.seed(found.items)
            page = .ready(found)
        } else {
            page = .failed
            noteEmpty("page", since: started)
        }
    }
}

struct TopicView: View {
    @Environment(\.colors) private var colors
    @EnvironmentObject private var prefs: PreferencesModel
    let topic: Topic
    @State private var shelves: Loadable<[HomeShelf]> = .loading

    var body: some View {
        VStack(spacing: 0) {
            ScreenHeader(topic.title)
            ScrollView {
                LazyVStack(alignment: .leading, spacing: 18) {
                    switch shelves {
                    case .loading: FeedSkeleton()
                    case .failed: ProblemView { Task { await load() } }
                    // Short videos only when the settings mix them into feeds, as on Home.
                    case .ready(let list): ShelvesView(shelves: list)
                    }
                }
                .padding(.horizontal, 20)
                .padding(.bottom, 32)
            }
        }
        .background(colors.ground)
        .task { if shelves.value == nil { await load() } }
    }

    private func load() async {
        shelves = .loading
        let started = Date()
        let found = (try? await Services.engine.topics.get(topic: topic)) ?? nil
        if let found, !found.isEmpty {
            shelves = .ready(found.map { HomeShelf(reason: topic.title, title: $0.title, items: $0.items) })
        } else {
            shelves = .failed
            noteEmpty("shelves", since: started)
        }
    }
}

/// Everything on one shelf.
struct ShelfView: View {
    @Environment(\.colors) private var colors
    let shelf: ShelfData

    var body: some View {
        VStack(spacing: 0) {
            ScreenHeader(shelf.title)
            ScrollView {
                VStack(alignment: .leading, spacing: 16) {
                    if let reason = shelf.reason {
                        Text(reason).font(TextStyle.caption).foregroundStyle(colors.muted)
                    }
                    FeedView(items: shelf.items)
                }
                .padding(.horizontal, 20)
                .padding(.bottom, 32)
            }
        }
        .background(colors.ground)
    }
}
