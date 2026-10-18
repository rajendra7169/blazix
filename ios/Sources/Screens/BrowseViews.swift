import BlazixCore
import SwiftUI

// The pages opened from a feed: a channel, a playlist, a topic, and all of one shelf.

/// Tabs that hold something other than a list of videos, channels or playlists.
private let unlistedTabs: Set<String> = ["Home", "Posts", "Community", "Search", "Store", "Membership"]

struct ChannelView: View {
    @EnvironmentObject private var library: LibraryModel
    @Environment(\.colors) private var colors
    let id: String
    let name: String?
    @State private var page: Loadable<ChannelPage> = .loading
    @State private var tab: ChannelTab?

    var body: some View {
        ScrollView {
            LazyVStack(alignment: .leading, spacing: 16) {
                switch page {
                case .loading: FeedSkeleton()
                case .failed: ProblemView { Task { await load() } }
                case .ready(let channel): content(channel)
                }
            }
            .padding(.horizontal, 20)
            .padding(.bottom, 32)
        }
        .background(colors.ground)
        .navigationTitle(page.value?.name ?? name ?? "")
        .navigationBarTitleDisplayMode(.inline)
        .task { if page.value == nil { await load() } }
    }

    @ViewBuilder private func content(_ channel: ChannelPage) -> some View {
        if let banner = channel.banner.first, let url = URL(string: banner.url) {
            Thumbnail(url: url, radius: Corners.small).aspectRatio(6.2, contentMode: .fit)
        }
        HStack(spacing: 14) {
            ZStack {
                Initial(name: channel.name)
                AsyncImage(url: channel.avatar.first.flatMap { URL(string: $0.url) }) { image in image.resizable().scaledToFill() } placeholder: { Color.clear }
                    .clipShape(Circle())
            }
            .frame(width: 72, height: 72)
            VStack(alignment: .leading, spacing: 3) {
                Text(channel.name).font(TextStyle.heading).foregroundStyle(colors.text).lineLimit(2)
                Text([channel.handle, channel.subscribersText, channel.videosText].compactMap { $0 }.joined(separator: " · "))
                    .font(TextStyle.caption).foregroundStyle(colors.muted).lineLimit(2)
            }
        }
        let followed = library.state.isSubscribed(channelId: channel.id)
        ActionPill(symbol: followed ? "checkmark" : "heart", label: followed ? "Following" : "Follow", on: followed) {
            library.store.toggleSubscription(channel: SavedChannel(id: channel.id, name: channel.name, picture: channel.avatar.first?.url, at: 0))
        }
        if let about = channel.description_, !about.isEmpty {
            Text(about).font(TextStyle.caption).foregroundStyle(colors.muted).lineLimit(3)
        }
        ScrollView(.horizontal, showsIndicators: false) {
            HStack(spacing: 8) {
                Chip(label: "Home", selected: tab == nil) { tab = nil }
                ForEach(channel.tabs.filter { !unlistedTabs.contains($0.title) }, id: \.title) { each in
                    Chip(label: each.title, selected: tab == each) { tab = each }
                }
            }
        }
        ChannelTabFeed(channel: channel, tab: tab).id(tab?.title ?? "Home")
    }

    private func load() async {
        page = .loading
        page = ((try? await Services.engine.channels.get(id: id)) ?? nil).map { .ready($0) } ?? .failed
    }
}

/// The items on one of a channel's tabs, page after page.
private struct ChannelTabFeed: View {
    @StateObject private var model: PagedModel

    init(channel: ChannelPage, tab: ChannelTab?) {
        let id = channel.id
        let opening = channel.opening
        _model = StateObject(wrappedValue: PagedModel(
            first: {
                guard let tab else { return opening }
                return (try? await Services.engine.channels.tab(id: id, tab: tab)) ?? nil
            },
            more: { next in (try? await Services.engine.channels.more(next: next)) ?? nil }
        ))
    }

    var body: some View {
        PagedFeed(model: model)
    }
}

struct PlaylistView: View {
    @EnvironmentObject private var sheet: PlayerSheetModel
    @EnvironmentObject private var library: LibraryModel
    @Environment(\.colors) private var colors
    @Environment(\.open) private var open
    let id: String
    let title: String?
    @State private var page: Loadable<PlaylistPage> = .loading
    @StateObject private var videos = PagedModel(
        first: { nil },
        more: { next in (try? await Services.engine.playlists.more(next: next)) ?? nil }
    )

    var body: some View {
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
        .background(colors.ground)
        .navigationTitle(page.value?.title ?? title ?? "")
        .navigationBarTitleDisplayMode(.inline)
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
                ActionPill(symbol: "play.fill", label: "Play all") { sheet.playAll(videos.items.compactMap { $0 as? ItemVideo }.map(VideoData.init)) }
            }
            let saved = library.state.isSaved(playlistId: playlist.id)
            ActionPill(symbol: saved ? "bookmark.fill" : "bookmark", label: saved ? "Saved" : "Save", on: saved) {
                library.store.togglePlaylist(playlist: SavedPlaylist.Companion.shared.from(page: playlist))
            }
        }
        PagedFeed(model: videos)
    }

    private func load() async {
        page = .loading
        if let found = (try? await Services.engine.playlists.get(id: id)) ?? nil {
            videos.seed(found.items)
            page = .ready(found)
        } else {
            page = .failed
        }
    }
}

struct TopicView: View {
    @Environment(\.colors) private var colors
    let topic: Topic
    @State private var shelves: Loadable<[HomeShelf]> = .loading

    var body: some View {
        ScrollView {
            LazyVStack(alignment: .leading, spacing: 18) {
                switch shelves {
                case .loading: FeedSkeleton()
                case .failed: ProblemView { Task { await load() } }
                case .ready(let list): ShelvesView(shelves: list)
                }
            }
            .padding(.horizontal, 20)
            .padding(.bottom, 32)
        }
        .background(colors.ground)
        .navigationTitle(topic.title)
        .navigationBarTitleDisplayMode(.inline)
        .task { if shelves.value == nil { await load() } }
    }

    private func load() async {
        shelves = .loading
        let found = (try? await Services.engine.topics.get(topic: topic)) ?? nil
        if let found, !found.isEmpty {
            shelves = .ready(found.map { HomeShelf(reason: topic.title, title: $0.title, items: $0.items) })
        } else {
            shelves = .failed
        }
    }
}

/// Everything on one shelf.
struct ShelfView: View {
    @Environment(\.colors) private var colors
    let shelf: ShelfData

    var body: some View {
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
        .background(colors.ground)
        .navigationTitle(shelf.title)
        .navigationBarTitleDisplayMode(.inline)
    }
}
