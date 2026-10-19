import BlazixCore
import SwiftUI

// The pages opened from a feed: a channel, a playlist, a topic, and all of one shelf.

struct PlaylistView: View {
    @EnvironmentObject private var sheet: PlayerSheetModel
    @EnvironmentObject private var library: LibraryModel
    @Environment(\.colors) private var colors
    @Environment(\.open) private var open
    let id: String
    let title: String?
    @State private var page: Loadable<PlaylistPage> = .loading
    @StateObject private var videos = PagedModel(
        name: "videos",
        first: { nil },
        more: { next in (try? await Services.engine.playlists.more(next: next)) ?? nil }
    )

    var body: some View {
        VStack(spacing: 0) {
            ScreenHeader(page.value?.title ?? title ?? "")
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
    }

    @ViewBuilder private func content(_ playlist: PlaylistPage) -> some View {
        Thumbnail(url: playlist.cover.first.flatMap { URL(string: $0.url) }, corner: playlist.sizeText, radius: Corners.card)
            .aspectRatio(16 / 9, contentMode: .fit)
        VStack(alignment: .leading, spacing: 4) {
            Text(playlist.title).font(TextStyle.heading).foregroundStyle(colors.text)
            Text([playlist.ownerName, playlist.viewsText].compactMap { $0 }.joined(separator: " · ")).font(TextStyle.caption).foregroundStyle(colors.muted)
            if let about = playlist.description_, !about.isEmpty {
                Text(about).font(TextStyle.caption).foregroundStyle(colors.muted).lineLimit(3)
            }
        }
        HStack(spacing: 8) {
            if videos.items.contains(where: { $0 is ItemVideo }) {
                ActionPill(glyph: .play, label: "Play all") { sheet.playAll(videos.items.compactMap { $0 as? ItemVideo }.map(VideoData.init)) }
            }
            let saved = library.state.isSaved(playlistId: playlist.id)
            ActionPill(glyph: saved ? .saveFilled : .save, label: saved ? "Saved" : "Save", on: saved) {
                library.store.togglePlaylist(playlist: SavedPlaylist.Companion.shared.from(page: playlist))
            }
        }
        PagedFeed(model: videos)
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
                    case .ready(let list): ShelvesView(shelves: list.map { prefs.current.shortsInFeeds ? $0 : $0.withoutShorts() }.filter { !$0.items.isEmpty })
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
