import BlazixCore
import SwiftUI

/// The tabs a channel's page shows; a store and the like are left out.
private let shownTabs: Set<ChannelTabKind> = [.home, .videos, .shorts, .live, .podcasts, .playlists, .posts, .releases, .courses]

/// Tabs whose videos can be put in another order: newest, most watched, oldest.
private let sortedTabs: Set<ChannelTabKind> = [.videos, .shorts, .live, .podcasts]

/// A channel's page, laid out as on Android and in the service's own app: its banner, its
/// picture and name with the tick, how many follow it, the start of its description and its
/// links, which open everything it says about itself, a Subscribe button across the page, and
/// its tabs, which stay at the top while the page scrolls under them. Home has the featured
/// video and shelves; Videos, Shorts and Live can be put in another order; Posts shows its
/// posts; and the channel can be searched from the bar at the top.
struct ChannelView: View {
    @Environment(\.colors) private var colors
    let id: String
    let name: String?
    /// The tab to start on once the page has loaded, such as its short videos from a short's maker.
    var startTab: ChannelTabKind? = nil
    @State private var page: Loadable<ChannelPage> = .loading
    @State private var tab: ChannelTab?
    @State private var searching = false
    @State private var query: String?
    @State private var about = false

    var body: some View {
        VStack(spacing: 0) {
            if searching {
                ChannelSearchBar(onSearch: { words in
                    let trimmed = words.trimmingCharacters(in: .whitespaces)
                    query = trimmed.isEmpty ? nil : trimmed
                }, onClose: {
                    searching = false
                    query = nil
                })
            } else {
                ScreenHeader(page.value?.name ?? name ?? "") {
                    IconButton(.search, label: "Search this channel") { searching = true }
                    if let link = URL(string: address(page.value)) {
                        ShareLink(item: link) {
                            LineIcon(.share).foregroundStyle(colors.text).frame(width: 44, height: 44)
                        }
                        .accessibilityLabel("Share")
                    }
                }
            }
            ScrollView {
                LazyVStack(alignment: .leading, spacing: 16, pinnedViews: [.sectionHeaders]) {
                    switch page {
                    case .loading: ChannelSkeleton()
                    case .failed: ProblemView { Task { await load() } }
                    case .ready(let channel):
                        if let query {
                            ChannelSearchResults(channel: channel, query: query).id(query)
                        } else {
                            ChannelHead(channel: channel) { about = true }
                            Section {
                                content(channel)
                            } header: {
                                ChannelTabsBar(tabs: channel.tabs.filter { shownTabs.contains($0.kind) }, open: tab) { tab = $0 }
                            }
                        }
                    }
                }
                .padding(.horizontal, 20)
                .padding(.bottom, 32)
            }
        }
        .background(colors.ground)
        .task { if page.value == nil { await load() } }
        .sheet(isPresented: $about) {
            if let channel = page.value { ChannelAboutSheet(channel: channel) }
        }
    }

    @ViewBuilder private func content(_ channel: ChannelPage) -> some View {
        if let tab, tab.kind != .home {
            if tab.kind == .posts {
                ChannelPosts(channel: channel, tab: tab).id(tab.title)
            } else {
                ChannelTabContent(channel: channel, tab: tab).id(tab.title)
            }
        } else {
            ChannelHome(channel: channel)
        }
    }

    private func load() async {
        page = .loading
        let started = Date()
        page = ((try? await Services.engine.channels.get(id: id)) ?? nil).map { .ready($0) } ?? .failed
        if case .failed = page { noteEmpty("page", since: started) }
        // Opened for one tab, the page starts on it.
        if let startTab, tab == nil, let loaded = page.value, let wanted = loaded.tabs.first(where: { $0.kind == startTab }) { tab = wanted }
    }

    /// The channel's link, by its handle when it has one.
    private func address(_ channel: ChannelPage?) -> String {
        if let handle = channel?.handle { return "https://www.youtube.com/\(handle)" }
        return "https://www.youtube.com/channel/\(id)"
    }
}

/// The banner, the picture and name, the description and links, and Subscribe.
private struct ChannelHead: View {
    @EnvironmentObject private var library: LibraryModel
    @Environment(\.colors) private var colors
    let channel: ChannelPage
    let onAbout: () -> Void

    var body: some View {
        if let banner = channel.banner.first {
            Thumbnail(url: URL(string: banner.url), radius: Corners.card).aspectRatio(6.2, contentMode: .fit)
        }
        HStack(spacing: 16) {
            ZStack {
                Initial(name: channel.name)
                RemotePicture(url: channel.avatar.first.flatMap { URL(string: $0.url) }, points: 80)
                    .clipShape(Circle())
            }
            .frame(width: 80, height: 80)
            VStack(alignment: .leading, spacing: 3) {
                HStack(spacing: 6) {
                    Text(channel.name).font(TextStyle.heading).foregroundStyle(colors.text).lineLimit(2)
                    if channel.verified { VerifiedTick() }
                }
                if let handle = channel.handle {
                    Text(handle).font(TextStyle.label).foregroundStyle(colors.muted).lineLimit(1)
                }
                let counts = [Focus.countsHidden ? nil : channel.subscribersText, channel.videosText].compactMap { $0 }
                if !counts.isEmpty {
                    Text(counts.joined(separator: " · ")).font(TextStyle.caption).foregroundStyle(colors.muted).lineLimit(1)
                }
            }
        }
        if let text = channel.description_, !text.trimmingCharacters(in: .whitespacesAndNewlines).isEmpty {
            Button(action: onAbout) {
                HStack(spacing: 6) {
                    Text(text).font(TextStyle.caption).foregroundStyle(colors.muted).lineLimit(2).multilineTextAlignment(.leading)
                    Spacer(minLength: 0)
                    LineIcon(.more, size: 18).foregroundStyle(colors.muted)
                }
                .contentShape(Rectangle())
            }
            .buttonStyle(.plain)
            .accessibilityLabel("More about the channel")
        }
        if let links = channel.linksText {
            Button(action: onAbout) {
                HStack(spacing: 8) {
                    LineIcon(.link, size: 16).foregroundStyle(colors.accent)
                    Text(links).font(TextStyle.label).foregroundStyle(colors.accent).lineLimit(1)
                }
                .contentShape(Rectangle())
            }
            .buttonStyle(.plain)
        }
        let following = library.state.isSubscribed(channelId: channel.id)
        Button {
            library.store.toggleSubscription(channel: SavedChannel(id: channel.id, name: channel.name, picture: channel.avatar.first?.url, at: 0))
        } label: {
            HStack(spacing: 8) {
                if following {
                    LineIcon(.bell, size: 18).foregroundStyle(colors.text)
                    Text("Subscribed").font(TextStyle.label).foregroundStyle(colors.text)
                } else {
                    Text("Subscribe").font(TextStyle.label).foregroundStyle(colors.ground)
                }
            }
            .frame(maxWidth: .infinity)
            .frame(height: 44)
            .background(following ? colors.surface : colors.text, in: Capsule())
        }
        .buttonStyle(PressStyle(pressed: 0.98))
        PlayUploads(id: channel.id, name: channel.name)
    }
}

/// Play the channel's videos from the newest, or all of them in a mixed order.
private struct PlayUploads: View {
    /// The player, only handed videos to play: read without observing it, so this isn't drawn again each time the
    /// player changes, many times a second while the small player is dragged.
    @Environment(\.models) private var models
    private var sheet: PlayerSheetModel { models.sheet! }
    let id: String
    let name: String
    @State private var busy = false
    @State private var downloading = false

    var body: some View {
        // On a narrow iPhone the pills scroll sideways rather than squeeze.
        ScrollView(.horizontal, showsIndicators: false) {
            HStack(spacing: 10) {
                ActionPill(glyph: .play, label: "Play all", enabled: !busy) { play(shuffle: false) }
                ActionPill(glyph: .shuffle, label: "Shuffle", enabled: !busy) { play(shuffle: true) }
                ActionPill(glyph: .offline, label: "Download") { downloading = true }
            }
        }
        .sheet(isPresented: $downloading) {
            DownloadManySheet(name: "the latest from \(name)", load: { [id] in
                (try? await Services.engine.uploads(channelId: id)) ?? []
            }, counts: [10, 25, 50])
        }
    }

    private func play(shuffle: Bool) {
        guard !busy else { return }
        busy = true
        Task {
            let videos = ((try? await Services.engine.uploads(channelId: id)) ?? []).map(VideoData.init)
            busy = false
            if !videos.isEmpty { sheet.playList(PlayingList(title: "Videos from \(name)", videos: shuffle ? videos.shuffled() : videos, owner: name)) }
        }
    }
}

/// The tick by a confirmed channel's name.
private struct VerifiedTick: View {
    @Environment(\.colors) private var colors

    var body: some View {
        ZStack {
            LineIcon(.dot, size: 16).foregroundStyle(colors.muted)
            LineIcon(.check, size: 10).foregroundStyle(colors.ground)
        }
        .frame(width: 16, height: 16)
        .accessibilityLabel("Verified")
    }
}

/// The tabs as words in a row, the open one underlined, kept at the top while the page scrolls.
private struct ChannelTabsBar: View {
    @Environment(\.colors) private var colors
    let tabs: [ChannelTab]
    let open: ChannelTab?
    let onPick: (ChannelTab?) -> Void

    var body: some View {
        ScrollView(.horizontal, showsIndicators: false) {
            HStack(spacing: 0) {
                ForEach(tabs, id: \.title) { each in
                    let selected = open.map { $0.title == each.title } ?? (each.kind == .home)
                    Button { onPick(each.kind == .home ? nil : each) } label: {
                        VStack(spacing: 0) {
                            Text(each.title)
                                .font(TextStyle.label)
                                .foregroundStyle(selected ? colors.text : colors.muted)
                                .padding(.vertical, 12)
                            Capsule()
                                .fill(selected ? colors.accent : colors.ground)
                                .frame(width: 28, height: 3)
                        }
                        .padding(.horizontal, 12)
                        .contentShape(Rectangle())
                    }
                    .buttonStyle(.plain)
                }
            }
            .padding(.horizontal, Gutter - 12)
        }
        .padding(.horizontal, -Gutter)
        .background(colors.ground)
    }
}

/// Home: the featured video, then each shelf as a row to swipe through.
private struct ChannelHome: View {
    @Environment(\.open) private var open
    let channel: ChannelPage

    var body: some View {
        if let featured = channel.featured {
            VideoCard(video: VideoData(featured)) { open(featured) }
        }
        ForEach(Array(channel.sections.enumerated()), id: \.offset) { _, shelf in
            ChannelShelf(shelf: shelf)
        }
        if channel.featured == nil && channel.sections.isEmpty {
            EmptyStateView(glyph: .home, title: "Nothing on Home", help: "Look through the channel's other tabs.")
        }
    }
}

/// One shelf of Home: its title, the way to its playlist, and its videos side by side.
private struct ChannelShelf: View {
    @Environment(\.open) private var open
    let shelf: Shelf

    var body: some View {
        let title = shelf.title
        let seeAll: (() -> Void)? = shelf.playlistId.map { playlist in
            { open(.playlist(id: playlist, title: title)) }
        }
        VStack(alignment: .leading, spacing: 10) {
            ShelfHeader(reason: nil, title: title, onSeeAll: seeAll)
                .padding(.top, 6)
            let videos = shelf.items.compactMap { $0 as? ItemVideo }
            ScrollView(.horizontal, showsIndicators: false) {
                HStack(alignment: .top, spacing: 12) {
                    if !videos.isEmpty && videos.count == shelf.items.count && videos.allSatisfy({ $0.isShort }) {
                        ForEach(videos.map(VideoData.init)) { video in ShortTile(video: video) }
                    } else {
                        ForEach(Array(shelf.items.enumerated()), id: \.offset) { _, item in ShelfCard(item: item) }
                    }
                }
                .padding(.horizontal, Gutter)
            }
            .padding(.horizontal, -Gutter)
            // What is tapped on a shelf plays with the shelf's own videos, or short videos, after it.
            .playsAsList(shelf.items, title: title, id: shelf.playlistId)
        }
    }
}

/// A video, playlist or channel on a shelf, small enough for the next one to peek in.
private struct ShelfCard: View {
    @Environment(\.colors) private var colors
    @Environment(\.open) private var open
    @Environment(\.videoTap) private var videoTap
    let item: any Item

    var body: some View {
        Button {
            if let video = item as? ItemVideo, !video.isShort, let videoTap { videoTap(VideoData(video)) } else { open(item) }
        } label: {
            if let video = item as? ItemVideo {
                let data = VideoData(video)
                VStack(alignment: .leading, spacing: 6) {
                    Thumbnail(url: data.picture, corner: data.corner, radius: Corners.small).aspectRatio(16 / 9, contentMode: .fit)
                    Text(data.title).font(TextStyle.label).foregroundStyle(colors.text).lineLimit(2)
                    Text(data.meta).font(TextStyle.caption).foregroundStyle(colors.muted).lineLimit(1)
                }
                .frame(width: 240, alignment: .leading)
            } else if let playlist = item as? ItemPlaylist {
                VStack(alignment: .leading, spacing: 6) {
                    StackedThumbnail(url: playlist.thumbnails.first.flatMap { URL(string: $0.url) }, width: 240, count: playlist.sizeText)
                    Text(playlist.title).font(TextStyle.label).foregroundStyle(colors.text).lineLimit(2)
                    Text("View full playlist").font(TextStyle.caption).foregroundStyle(colors.muted).lineLimit(1)
                }
                .frame(width: 240, alignment: .leading)
            } else if let channel = item as? ItemChannel {
                VStack(spacing: 8) {
                    ZStack {
                        Initial(name: channel.name)
                        RemotePicture(url: channel.thumbnails.first.flatMap { URL(string: $0.url) }, points: 80)
                            .clipShape(Circle())
                    }
                    .frame(width: 80, height: 80)
                    Text(channel.name).font(TextStyle.caption).foregroundStyle(colors.text).lineLimit(2)
                }
                .frame(width: 96)
            }
        }
        .buttonStyle(PressStyle(pressed: 0.97))
        .multilineTextAlignment(.leading)
    }
}

/// One tab of a channel besides Home and Posts: its orders when it has them, and its videos page after page.
private struct ChannelTabContent: View {
    let channel: ChannelPage
    let tab: ChannelTab
    @State private var sorts: [ChannelSort] = []
    @State private var sort: ChannelSort?

    var body: some View {
        if sortedTabs.contains(tab.kind) && sorts.count > 1 {
            ScrollView(.horizontal, showsIndicators: false) {
                HStack(spacing: 8) {
                    ForEach(sorts, id: \.title) { each in
                        let selected = sort.map { $0.title == each.title } ?? each.selected
                        Chip(label: each.title, selected: selected) {
                            sort = (sort == nil && each.selected) ? nil : each
                        }
                    }
                }
            }
        }
        ChannelTabItems(channel: channel, tab: tab, sort: sort) { found in
            if sorts.isEmpty { sorts = found }
        }
        .id(sort?.title ?? "first")
    }
}

/// A tab's videos in the order picked, page after page; short videos three to a row.
private struct ChannelTabItems: View {
    @StateObject private var model: PagedModel
    private let shorts: Bool
    /// Whose videos they are, for the player's list.
    private let name: String

    init(channel: ChannelPage, tab: ChannelTab, sort: ChannelSort?, onSorts: @escaping ([ChannelSort]) -> Void) {
        let id = channel.id
        shorts = tab.kind == .shorts
        name = channel.name
        _model = StateObject(wrappedValue: PagedModel(
            name: "content",
            first: {
                if let sort { return (try? await Services.engine.channels.sorted(sort: sort)) ?? nil }
                let opened = (try? await Services.engine.channels.open(id: id, tab: tab)) ?? nil
                if let opened {
                    let sorts = opened.sorts
                    await MainActor.run { onSorts(sorts) }
                }
                return opened?.page
            },
            more: { next in (try? await Services.engine.channels.more(next: next)) ?? nil }
        ))
    }

    var body: some View {
        // A video or short tapped plays on through the tab's own, as the service's app plays a channel's.
        if shorts {
            ShortsGrid(model: model)
                .playsAsList(model.items, title: "Shorts from \(name)", owner: name)
        } else {
            PagedFeed(model: model) {
                EmptyStateView(glyph: .library, title: "Nothing here yet", help: "This tab of the channel is empty.")
            }
            .playsAsList(model.items, title: "Videos from \(name)", owner: name)
        }
    }
}

/// Short videos three to a row, more as the page nears its end.
private struct ShortsGrid: View {
    @ObservedObject var model: PagedModel

    var body: some View {
        let videos = model.items.compactMap { $0 as? ItemVideo }.map(VideoData.init)
        LazyVGrid(columns: Array(repeating: GridItem(.flexible(), spacing: 6), count: 3), spacing: 6) {
            ForEach(videos) { video in ShortTile(video: video, fill: true) }
        }
        Group {
            if model.failed {
                ProblemView { Task { await model.retry() } }
            } else if model.loading && model.items.isEmpty {
                LazyVGrid(columns: Array(repeating: GridItem(.flexible(), spacing: 6), count: 3), spacing: 6) {
                    ForEach(0..<6, id: \.self) { _ in
                        Shimmer().aspectRatio(9 / 16, contentMode: .fit).clipShape(RoundedRectangle(cornerRadius: Corners.small, style: .continuous))
                    }
                }
            } else if model.hasMore || model.loading {
                MoreLoader()
            } else if model.items.isEmpty {
                EmptyStateView(glyph: .shorts, title: "No short videos", help: "This channel hasn't made any yet.")
            }
        }
        .task { await model.start() }
        .task(id: model.items.count) {
            if model.hasMore && !model.failed { await model.loadMore() }
        }
    }
}

/// The posts a channel has made, page after page.
@MainActor
private final class PostListModel: ObservableObject {
    @Published private(set) var posts: [ChannelPost] = []
    /// Loading until the first page has come, so the view that starts it always shows something.
    @Published private(set) var loading = true
    @Published private(set) var failed = false
    private var next: String?
    private var started = false
    private let first: () async -> PostPage?

    var hasMore: Bool { next != nil }

    init(first: @escaping () async -> PostPage?) {
        self.first = first
    }

    func start() async {
        guard !started else { return }
        started = true
        await load(first)
    }

    func loadMore() async {
        guard let key = next, !loading else { return }
        await load { (try? await Services.engine.channels.morePosts(next: key)) ?? nil }
    }

    func retry() async {
        if posts.isEmpty {
            started = false
            await start()
        } else {
            await loadMore()
        }
    }

    private func load(_ fetch: () async -> PostPage?) async {
        loading = true
        failed = false
        defer { loading = false }
        guard let page = await fetch() else {
            failed = true
            return
        }
        let known = Set(posts.map { $0.id })
        posts += page.posts.filter { !known.contains($0.id) }
        next = page.next
    }
}

private struct ChannelPosts: View {
    @StateObject private var model: PostListModel

    init(channel: ChannelPage, tab: ChannelTab) {
        let id = channel.id
        _model = StateObject(wrappedValue: PostListModel(first: { (try? await Services.engine.channels.posts(id: id, tab: tab)) ?? nil }))
    }

    var body: some View {
        ForEach(model.posts, id: \.id) { post in PostCard(post: post) }
        Group {
            if model.failed {
                ProblemView { Task { await model.retry() } }
            } else if model.loading && model.posts.isEmpty {
                ForEach(0..<2, id: \.self) { _ in PostSkeleton() }
            } else if model.hasMore || model.loading {
                MoreLoader()
            } else if model.posts.isEmpty {
                EmptyStateView(glyph: .comment, title: "No posts", help: "This channel hasn't posted anything yet.")
            }
        }
        .task { await model.start() }
        .task(id: model.posts.count) {
            if model.hasMore && !model.failed { await model.loadMore() }
        }
    }
}

/// A post: who and when, its words, its pictures, video or poll, and how many liked and commented.
private struct PostCard: View {
    @Environment(\.colors) private var colors
    @Environment(\.open) private var open
    /// The player, only handed videos to play: read without observing it, so this isn't drawn again each time the
    /// player changes, many times a second while the small player is dragged.
    @Environment(\.models) private var models
    private var sheet: PlayerSheetModel { models.sheet! }
    let post: ChannelPost
    @State private var whole = false

    var body: some View {
        VStack(alignment: .leading, spacing: 10) {
            HStack(spacing: 10) {
                ZStack {
                    Initial(name: post.authorName)
                    RemotePicture(url: post.authorAvatar.first.flatMap { URL(string: $0.url) }, points: 32)
                        .clipShape(Circle())
                }
                .frame(width: 32, height: 32)
                Text(post.authorName ?? "").font(TextStyle.label).foregroundStyle(colors.text).lineLimit(1)
                if let when = post.publishedText {
                    Text(when).font(TextStyle.caption).foregroundStyle(colors.muted).lineLimit(1)
                }
            }
            if !post.text.trimmingCharacters(in: .whitespacesAndNewlines).isEmpty {
                // Web addresses in it open, the service's own here and others in the browser; a tap shows it all.
                Text(linked(post.text, accent: colors.accent))
                    .font(TextStyle.body)
                    .foregroundStyle(colors.text)
                    .lineLimit(whole ? nil : 6)
                    .simultaneousGesture(TapGesture().onEnded { whole.toggle() })
                    .environment(\.openURL, OpenURLAction { url in
                        if url.scheme == "blazix-time" { return .discarded }
                        return open.link(url.absoluteString, sheet: sheet) ? .handled : .systemAction
                    })
            }
            if let first = post.images.first {
                if post.images.count == 1 {
                    Thumbnail(url: first.first.flatMap { URL(string: $0.url) }, radius: Corners.small).aspectRatio(1, contentMode: .fit)
                } else {
                    ScrollView(.horizontal, showsIndicators: false) {
                        HStack(spacing: 8) {
                            ForEach(Array(post.images.enumerated()), id: \.offset) { _, sizes in
                                Thumbnail(url: sizes.first.flatMap { URL(string: $0.url) }, radius: Corners.small).frame(width: 220, height: 220)
                            }
                        }
                    }
                }
            }
            if let video = post.video {
                let data = VideoData(video)
                Button { open(video) } label: {
                    VStack(alignment: .leading, spacing: 6) {
                        Thumbnail(url: data.picture, corner: data.corner, radius: Corners.small).aspectRatio(16 / 9, contentMode: .fit)
                        Text(data.title).font(TextStyle.label).foregroundStyle(colors.text).lineLimit(2)
                        Text([data.channel, data.meta].compactMap { $0 }.filter { !$0.isEmpty }.joined(separator: " · "))
                            .font(TextStyle.caption).foregroundStyle(colors.muted).lineLimit(1)
                    }
                    .multilineTextAlignment(.leading)
                }
                .buttonStyle(PressStyle(pressed: 0.98))
            }
            if !post.poll.isEmpty {
                VStack(alignment: .leading, spacing: 6) {
                    ForEach(post.poll, id: \.self) { choice in
                        Text(choice)
                            .font(TextStyle.label)
                            .foregroundStyle(colors.text)
                            .frame(maxWidth: .infinity, alignment: .leading)
                            .padding(.horizontal, 12)
                            .padding(.vertical, 10)
                            .background(colors.raised, in: RoundedRectangle(cornerRadius: Corners.small, style: .continuous))
                    }
                }
            }
            HStack(spacing: 18) {
                if let likes = post.likesText { count(.thumbUp, likes) }
                if let comments = post.commentsText { count(.comment, comments) }
            }
        }
        .padding(14)
        .frame(maxWidth: .infinity, alignment: .leading)
        .background(colors.surface, in: RoundedRectangle(cornerRadius: Corners.card, style: .continuous))
    }

    private func count(_ glyph: Glyph, _ text: String) -> some View {
        HStack(spacing: 6) {
            LineIcon(glyph, size: 16).foregroundStyle(colors.muted)
            Text(text).font(TextStyle.caption).foregroundStyle(colors.muted)
        }
    }
}

private struct PostSkeleton: View {
    @Environment(\.colors) private var colors

    var body: some View {
        VStack(alignment: .leading, spacing: 10) {
            HStack(spacing: 10) {
                Shimmer().frame(width: 32, height: 32).clipShape(Circle())
                Shimmer().frame(width: 120, height: 12).clipShape(Capsule())
            }
            Shimmer().frame(height: 12).clipShape(Capsule())
            Shimmer().frame(width: 200, height: 12).clipShape(Capsule())
            Shimmer().aspectRatio(1.6, contentMode: .fit).clipShape(RoundedRectangle(cornerRadius: Corners.small, style: .continuous))
        }
        .padding(14)
        .background(colors.surface, in: RoundedRectangle(cornerRadius: Corners.card, style: .continuous))
    }
}

/// The shape of a channel's page while it loads.
private struct ChannelSkeleton: View {
    var body: some View {
        VStack(alignment: .leading, spacing: 16) {
            Shimmer().aspectRatio(6.2, contentMode: .fit).clipShape(RoundedRectangle(cornerRadius: Corners.card, style: .continuous))
            HStack(spacing: 16) {
                Shimmer().frame(width: 80, height: 80).clipShape(Circle())
                VStack(alignment: .leading, spacing: 8) {
                    Shimmer().frame(width: 180, height: 18).clipShape(Capsule())
                    Shimmer().frame(width: 120, height: 12).clipShape(Capsule())
                    Shimmer().frame(width: 150, height: 12).clipShape(Capsule())
                }
            }
            Shimmer().frame(height: 12).clipShape(Capsule())
            Shimmer().frame(height: 44).clipShape(Capsule())
            HStack(spacing: 20) {
                ForEach(0..<4, id: \.self) { _ in Shimmer().frame(width: 56, height: 14).clipShape(Capsule()) }
            }
            Shimmer().aspectRatio(16 / 9, contentMode: .fit).clipShape(RoundedRectangle(cornerRadius: Corners.card, style: .continuous))
        }
    }
}

/// What a search inside the channel found, page after page.
private struct ChannelSearchResults: View {
    @StateObject private var model: PagedModel

    init(channel: ChannelPage, query: String) {
        _model = StateObject(wrappedValue: PagedModel(
            name: "channel search",
            first: { (try? await Services.engine.channels.search(channel: channel, query: query)) ?? nil },
            more: { next in (try? await Services.engine.channels.more(next: next)) ?? nil }
        ))
    }

    var body: some View {
        PagedFeed(model: model) {
            EmptyStateView(glyph: .search, title: "Nothing here matches", help: "Try other words, or look through the channel's tabs.")
        }
    }
}

/// The bar at the top while searching the channel: the words, Search on the keyboard, and back to the tabs.
private struct ChannelSearchBar: View {
    @Environment(\.colors) private var colors
    let onSearch: (String) -> Void
    let onClose: () -> Void
    @State private var text = ""
    @FocusState private var typing: Bool

    var body: some View {
        HStack(spacing: 4) {
            IconButton(.back, label: "Stop searching", action: onClose)
            HStack(spacing: 4) {
                TextField("Search this channel", text: $text)
                    .font(TextStyle.body)
                    .foregroundStyle(colors.text)
                    .tint(colors.accent)
                    .focused($typing)
                    .submitLabel(.search)
                    .onSubmit {
                        onSearch(text)
                        typing = false
                    }
                if !text.isEmpty {
                    IconButton(.close, label: "Clear", tint: colors.muted) { text = "" }
                }
            }
            .padding(.leading, 16)
            .frame(height: 44)
            .background(colors.surface, in: Capsule())
        }
        .padding(.leading, 8)
        .padding(.trailing, 12)
        .padding(.vertical, 6)
        .onAppear { typing = true }
    }
}

/// Everything the channel says about itself: its whole description, its links, and its numbers.
private struct ChannelAboutSheet: View {
    @Environment(\.colors) private var colors
    @Environment(\.openURL) private var openURL
    let channel: ChannelPage
    @State private var about: ChannelAbout?
    @State private var asked = false

    var body: some View {
        VStack(spacing: 0) {
            FitScroll {
                VStack(alignment: .leading, spacing: 16) {
                    Text(channel.name).font(TextStyle.heading).foregroundStyle(colors.text)
                    if let text = about?.description_ ?? channel.description_, !text.trimmingCharacters(in: .whitespacesAndNewlines).isEmpty {
                        // Its web addresses open in the browser.
                        Text(linked(text, accent: colors.accent)).font(TextStyle.body).foregroundStyle(colors.text).textSelection(.enabled)
                    }
                    let links = about?.links ?? []
                    if !links.isEmpty {
                        Text("Links").font(TextStyle.title).foregroundStyle(colors.text)
                        ForEach(Array(links.enumerated()), id: \.offset) { _, link in
                            row(.link, link.title, detail: link.url.replacingOccurrences(of: "https://", with: "").replacingOccurrences(of: "http://", with: "")) {
                                if let url = URL(string: link.url) { openURL(url) }
                            }
                        }
                    }
                    Text("More info").font(TextStyle.title).foregroundStyle(colors.text)
                    if let address = about?.address ?? channel.handle.map({ "www.youtube.com/\($0)" }) {
                        // The channel's address shares it.
                        row(.globe, address, detail: nil) {
                            openShareSheet(for: channel.handle.map { "https://www.youtube.com/\($0)" } ?? "https://www.youtube.com/channel/\(channel.id)")
                        }
                    }
                    if let subscribers = about?.subscribersText ?? channel.subscribersText, !Focus.countsHidden { row(.person, subscribers, detail: nil, action: nil) }
                    if let videos = about?.videosText ?? channel.videosText { row(.play, videos, detail: nil, action: nil) }
                    if let views = about?.viewsText, !Focus.countsHidden { row(.chart, views, detail: nil, action: nil) }
                    if let joined = about?.joinedText { row(.calendar, joined, detail: nil, action: nil) }
                    if let country = about?.country { row(.place, country, detail: nil, action: nil) }
                    if about == nil && !asked { Shimmer().frame(height: 14).clipShape(Capsule()) }
                    if let link = URL(string: channel.handle.map { "https://www.youtube.com/\($0)" } ?? "https://www.youtube.com/channel/\(channel.id)") {
                        ShareLink(item: link) {
                            HStack(spacing: 8) {
                                LineIcon(.share, size: 18).foregroundStyle(colors.text)
                                Text("Share channel").font(TextStyle.label).foregroundStyle(colors.text)
                            }
                            .frame(maxWidth: .infinity)
                            .frame(height: 44)
                            .background(colors.raised, in: Capsule())
                        }
                    }
                }
                .padding(.horizontal, 20)
                .padding(.top, 20)
                .padding(.bottom, 8)
            }
        }
        // Rises only as high as what it holds, as every sheet does.
        .fitsSheet(colors.surface)
        .task {
            about = (try? await Services.engine.channels.about(channel: channel)) ?? nil
            asked = true
        }
    }

    private func row(_ glyph: Glyph, _ title: String, detail: String?, action: (() -> Void)?) -> some View {
        Button { action?() } label: {
            HStack(spacing: 14) {
                LineIcon(glyph, size: 20).foregroundStyle(colors.muted)
                VStack(alignment: .leading, spacing: 2) {
                    Text(title).font(TextStyle.body).foregroundStyle(colors.text).lineLimit(2)
                    if let detail { Text(detail).font(TextStyle.caption).foregroundStyle(colors.accent).lineLimit(1) }
                }
                Spacer(minLength: 0)
            }
            .padding(.vertical, 6)
            .contentShape(Rectangle())
        }
        .buttonStyle(.plain)
        .disabled(action == nil)
        .multilineTextAlignment(.leading)
    }
}
