import BlazixCore
import SwiftUI

/// One row of a feed, grouped the way the chosen layout draws it: one item
/// across the width, two videos side by side in the grid, or a strip of short
/// videos. Every list in the app is cut into these rows, the same way as on
/// Android, so a layout choice changes every list at once.
enum FeedRow: Identifiable {
    case video(VideoData)
    case channel(ItemChannel)
    case playlist(ItemPlaylist)
    case two([VideoData])
    case shorts([VideoData])

    var id: String {
        switch self {
        case .video(let video): "v:\(video.id)"
        case .channel(let channel): "c:\(channel.id)"
        case .playlist(let playlist): "p:\(playlist.id)"
        case .two(let videos): "two:\(videos.first?.id ?? "")"
        case .shorts(let videos): "shorts:\(videos.first?.id ?? "")"
        }
    }
}

/// `items` as rows for `layout`. Short videos next to each other share one strip.
func feedRows(_ items: [any Item], layout: CardLayout) -> [FeedRow] {
    var rows: [FeedRow] = []
    var grid: [VideoData] = []
    var shorts: [VideoData] = []

    func endGrid() {
        stride(from: 0, to: grid.count, by: 2).forEach { rows.append(.two(Array(grid[$0 ..< min($0 + 2, grid.count)]))) }
        grid = []
    }
    func endShorts() {
        if !shorts.isEmpty { rows.append(.shorts(shorts)) }
        shorts = []
    }

    for item in items {
        if let video = item as? ItemVideo {
            if video.isShort {
                endGrid()
                shorts.append(VideoData(video))
            } else if layout == CardLayout.grid {
                endShorts()
                grid.append(VideoData(video))
            } else {
                endGrid()
                endShorts()
                rows.append(.video(VideoData(video)))
            }
        } else {
            endGrid()
            endShorts()
            if let channel = item as? ItemChannel { rows.append(.channel(channel)) }
            if let playlist = item as? ItemPlaylist { rows.append(.playlist(playlist)) }
        }
    }
    endGrid()
    endShorts()
    return rows
}

/// Items in the chosen layout, without what the person hid. Only the first rows rise in, so scrolling back doesn't replay the entrance.
struct FeedView: View {
    @Environment(\.appearance) private var appearance
    @EnvironmentObject private var library: LibraryModel
    @EnvironmentObject private var prefs: PreferencesModel
    let items: [any Item]
    var startIndex = 0

    var body: some View {
        let layout = appearance.cards
        let rules = prefs.current.feedRules()
        let rows = feedRows(items.filter { !library.state.hides($0, rules: rules) }, layout: layout)
        LazyVStack(alignment: .leading, spacing: layout == CardLayout.large ? 22 : 14) {
            ForEach(Array(rows.enumerated()), id: \.element.id) { index, row in
                FeedRowView(row: row).riseIn(min(startIndex + index, 6))
            }
        }
    }
}

/// One feed row.
struct FeedRowView: View {
    @Environment(\.appearance) private var appearance
    @Environment(\.open) private var open
    let row: FeedRow

    var body: some View {
        switch row {
        case .video(let video):
            Group {
                if appearance.cards == CardLayout.large {
                    VideoCard(video: video, edgeToEdge: true) { open(.watch(video)) }
                } else {
                    VideoRow(video: video) { open(.watch(video)) }
                }
            }
            .contextMenu { ItemMenu(video: video) }
        case .channel(let channel):
            Button { open(channel) } label: {
                ChannelRow(
                    name: channel.name,
                    detail: [channel.handle, channel.subscribersText].compactMap { $0 }.joined(separator: " · "),
                    picture: channel.thumbnails.first.flatMap { URL(string: $0.url) }
                ) { EmptyView() }
            }
            .buttonStyle(PressStyle(pressed: 0.98))
        case .playlist(let playlist):
            Button { open(playlist) } label: {
                PlaylistRow(
                    title: playlist.title,
                    detail: [playlist.channelName, "Playlist"].compactMap { $0 }.joined(separator: " · "),
                    picture: playlist.thumbnails.first.flatMap { URL(string: $0.url) },
                    size: playlist.sizeText
                )
            }
            .buttonStyle(PressStyle(pressed: 0.98))
        case .two(let videos):
            HStack(alignment: .top, spacing: 12) {
                ForEach(videos) { video in
                    VideoTile(video: video) { open(.watch(video)) }.contextMenu { ItemMenu(video: video) }
                }
                if videos.count == 1 { Color.clear.frame(maxWidth: .infinity) }
            }
        case .shorts(let videos):
            ShortsStrip(videos: videos)
        }
    }
}

/// A sideways strip of short videos.
struct ShortsStrip: View {
    @Environment(\.colors) private var colors
    let videos: [VideoData]

    var body: some View {
        VStack(alignment: .leading, spacing: 10) {
            HStack(spacing: 8) {
                SwiftUI.Image(systemName: "play.square.stack").foregroundStyle(colors.accent)
                Text("Shorts").font(TextStyle.title).foregroundStyle(colors.text)
            }
            // The strip scrolls from edge to edge, while its first tile keeps the page's margin.
            ScrollView(.horizontal, showsIndicators: false) {
                LazyHStack(spacing: 10) {
                    ForEach(videos) { video in ShortTile(video: video) }
                }
                .padding(.horizontal, Gutter)
            }
            .padding(.horizontal, -Gutter)
        }
    }
}

/// The margin at each side of a page.
let Gutter: CGFloat = 20

/// A short video standing upright, its title over the bottom of the picture.
struct ShortTile: View {
    @Environment(\.colors) private var colors
    @Environment(\.open) private var open
    let video: VideoData

    var body: some View {
        Button { open(.shorts(video.id)) } label: {
            Thumbnail(url: video.picture, radius: Corners.small)
                .frame(width: 140, height: 140 * 16 / 9)
                .overlay(alignment: .bottomLeading) {
                    VStack(alignment: .leading, spacing: 2) {
                        Text(video.title).font(TextStyle.label).foregroundStyle(colors.onScrim).lineLimit(2)
                        if !video.meta.isEmpty {
                            Text(video.meta).font(TextStyle.caption).foregroundStyle(colors.onScrim.opacity(0.8)).lineLimit(1)
                        }
                    }
                    .multilineTextAlignment(.leading)
                    .padding(EdgeInsets(top: 28, leading: 10, bottom: 10, trailing: 10))
                    .frame(maxWidth: .infinity, alignment: .leading)
                    .background(LinearGradient(colors: [.clear, colors.scrim], startPoint: .top, endPoint: .bottom))
                    .clipShape(UnevenRoundedRectangle(bottomLeadingRadius: Corners.small, bottomTrailingRadius: Corners.small))
                }
        }
        .buttonStyle(PressStyle())
    }
}

/// A shelf's title, the reason it is there above it, and "See all" when there is more.
struct ShelfHeader: View {
    @Environment(\.colors) private var colors
    let reason: String?
    let title: String
    var onSeeAll: (() -> Void)?

    var body: some View {
        HStack(alignment: .bottom, spacing: 12) {
            VStack(alignment: .leading, spacing: 2) {
                if let reason { Text(reason.uppercased()).font(TextStyle.caption).foregroundStyle(colors.accent).lineLimit(1) }
                Text(title).font(TextStyle.heading).foregroundStyle(colors.text).lineLimit(2)
            }
            Spacer(minLength: 0)
            if let onSeeAll {
                Button("See all", action: onSeeAll).font(TextStyle.label).foregroundStyle(colors.muted)
            }
        }
    }
}

/// Shelves on a feed: each one's header with "See all" when there is more, and its first items in the chosen layout.
struct ShelvesView: View {
    @EnvironmentObject private var library: LibraryModel
    @EnvironmentObject private var prefs: PreferencesModel
    @Environment(\.appearance) private var appearance
    @Environment(\.open) private var open
    let shelves: [HomeShelf]

    var body: some View {
        let shown = appearance.cards == CardLayout.large ? 2 : 4
        let rules = prefs.current.feedRules()
        // The rows go straight into the feed, each with an id, so the feed knows which one is in the middle.
        ForEach(Array(shelves.enumerated()), id: \.offset) { index, shelf in
            ShelfHeader(
                reason: shelf.reason,
                title: shelf.title,
                onSeeAll: shelf.items.count > shown ? { open(.shelf(ShelfData(reason: shelf.reason, title: shelf.title, items: shelf.items))) } : nil
            )
            .padding(.top, 8)
            .id("h:\(index)")
            ForEach(feedRows(Array(shelf.items.filter { !library.state.hides($0, rules: rules) }.prefix(shown)), layout: appearance.cards)) { row in
                FeedRowView(row: row).id(index == 0 || !row.id.hasPrefix("v:") ? row.id : "\(row.id)#\(index)")
            }
        }
    }
}

/// The name, with the accent dot that is the logo.
struct Wordmark: View {
    @Environment(\.colors) private var colors

    var body: some View {
        HStack(alignment: .lastTextBaseline, spacing: 2) {
            Text("blazix").font(TextStyle.display).foregroundStyle(colors.text)
            Circle().fill(colors.accent).frame(width: 8, height: 8)
        }
    }
}

/// Videos the person started and didn't finish, sideways, with how far they got.
struct ContinueRail: View {
    @Environment(\.colors) private var colors
    @Environment(\.open) private var open
    let videos: [SavedVideo]

    var body: some View {
        VStack(alignment: .leading, spacing: 10) {
            ShelfHeader(reason: "Pick up where you left off", title: "Continue watching")
            ScrollView(.horizontal, showsIndicators: false) {
                LazyHStack(alignment: .top, spacing: 12) {
                    ForEach(videos, id: \.id) { saved in
                        Button {
                            if let item = saved.toItem() { open(.watch(VideoData(item))) }
                        } label: {
                            VStack(alignment: .leading, spacing: 6) {
                                Thumbnail(
                                    url: URL(string: saved.picture ?? "https://i.ytimg.com/vi/\(saved.id)/hqdefault.jpg"),
                                    corner: saved.lengthSeconds.map { durationText($0.int64Value) },
                                    progress: saved.progress?.doubleValue,
                                    radius: Corners.small
                                )
                                .frame(width: 220, height: 220 * 9 / 16)
                                Text(saved.title).font(TextStyle.label).foregroundStyle(colors.text).lineLimit(2)
                                    .multilineTextAlignment(.leading)
                            }
                            .frame(width: 220, alignment: .leading)
                        }
                        .buttonStyle(PressStyle(pressed: 0.97))
                    }
                }
            }
        }
    }
}

/// A pill with an icon and a word, such as Like or Save. It warms to the accent when on.
struct ActionPill: View {
    @Environment(\.colors) private var colors
    let symbol: String
    let label: String
    var on = false
    var enabled = true
    let action: () -> Void

    var body: some View {
        let ink = !enabled ? colors.faint : on ? colors.accent : colors.text
        Button(action: action) {
            HStack(spacing: 8) {
                SwiftUI.Image(systemName: symbol).font(.system(size: 15, weight: .semibold))
                Text(label).font(TextStyle.label)
            }
            .foregroundStyle(ink)
            .padding(.horizontal, 14)
            .frame(height: 40)
            .background(on ? colors.accent.opacity(0.16) : colors.surface, in: Capsule())
            .animates(Motion.change, value: on)
        }
        .buttonStyle(PressStyle())
        .disabled(!enabled)
    }
}

/// A row in a list of places or settings: an icon, what it is, and an arrow.
struct PlaceRow: View {
    @Environment(\.colors) private var colors
    let symbol: String
    let title: String
    let detail: String?
    let action: () -> Void

    var body: some View {
        Button(action: action) {
            HStack(spacing: 14) {
                SwiftUI.Image(systemName: symbol)
                    .font(.system(size: 16, weight: .medium))
                    .foregroundStyle(colors.accent)
                    .frame(width: 38, height: 38)
                    .background(colors.raised, in: Circle())
                VStack(alignment: .leading, spacing: 2) {
                    Text(title).font(Typeface.sans(14, weight: 600)).foregroundStyle(colors.text)
                    if let detail { Text(detail).font(TextStyle.caption).foregroundStyle(colors.muted).lineLimit(1) }
                }
                Spacer(minLength: 0)
                SwiftUI.Image(systemName: "chevron.right").font(.system(size: 13, weight: .semibold)).foregroundStyle(colors.faint)
            }
            .padding(.horizontal, 14)
            .padding(.vertical, 12)
            .contentShape(Rectangle())
        }
        .buttonStyle(PressStyle(pressed: 0.98))
    }
}

/// A rounded card holding rows.
struct CardGroup<Content: View>: View {
    @Environment(\.colors) private var colors
    @ViewBuilder var content: () -> Content

    var body: some View {
        VStack(spacing: 0) { content() }
            .background(colors.surface, in: RoundedRectangle(cornerRadius: Corners.card, style: .continuous))
    }
}

/// The preview playing over a card's picture: the video, a sound button and how far along it is.
struct PreviewLayer: View {
    @EnvironmentObject private var playback: PlaybackModel
    @Environment(\.colors) private var colors
    let id: String

    var body: some View {
        if playback.id == id && (playback.playing || playback.position > 0) {
            ZStack(alignment: .topTrailing) {
                VideoSurface(player: playback.player, fill: true)
                Button { playback.setMuted(!playback.muted) } label: {
                    Text(playback.muted ? "Sound off" : "Sound on")
                        .font(TextStyle.label)
                        .foregroundStyle(.white)
                        .padding(.horizontal, 12)
                        .padding(.vertical, 6)
                        .background(Color.black.opacity(0.55), in: Capsule())
                }
                .padding(10)
                if playback.duration > 0 {
                    VStack {
                        Spacer()
                        GeometryReader { bar in
                            ZStack(alignment: .leading) {
                                Rectangle().fill(Color.white.opacity(0.25))
                                Rectangle().fill(colors.accent).frame(width: bar.size.width * min(max(playback.position / playback.duration, 0), 1))
                            }
                        }
                        .frame(height: 3)
                    }
                }
            }
        }
    }
}

extension LibraryState {
    /// Whether a feed should leave `item` out: the person hid it or its channel, or
    /// the settings do, for a blocked word or a members-only video.
    func hides(_ item: any Item, rules: FeedRules) -> Bool {
        if !rules.allows(item: item) { return true }
        guard let video = item as? ItemVideo else { return false }
        return isHidden(id: "\(video.id)", channelId: video.channelId)
    }
}

/// What can be done with a video without opening it, from a long press: play
/// it next, keep it for later, download it, share it, or say it isn't wanted.
struct ItemMenu: View {
    @EnvironmentObject private var sheet: PlayerSheetModel
    @EnvironmentObject private var library: LibraryModel
    @EnvironmentObject private var downloads: DownloadsModel
    @EnvironmentObject private var prefs: PreferencesModel
    let video: VideoData

    var body: some View {
        Button { sheet.playNext(video) } label: { Label(sheet.video == nil ? "Play" : "Play next", systemImage: "text.line.first.and.arrowtriangle.forward") }
        if let item = video.item {
            Button { library.store.toggleWatchLater(video: SavedVideo.Companion.shared.from(video: item)) } label: {
                Label(library.state.isInWatchLater(id: video.id) ? "Remove from Watch later" : "Watch later", systemImage: "clock")
            }
            Button { downloads.downloads.add(video: item, maxHeight: prefs.current.downloadQuality.maxHeight?.int32Value ?? 0, audioOnly: false) } label: {
                Label("Download", systemImage: "arrow.down.to.line")
            }
        }
        if let link = URL(string: "https://youtu.be/\(video.id)") {
            ShareLink(item: link) { Label("Share", systemImage: "square.and.arrow.up") }
        }
        Button(role: .destructive) { library.store.notInterested(id: video.id) } label: { Label("Not interested", systemImage: "hand.raised") }
        if let channel = video.item?.channelId {
            Button(role: .destructive) { library.store.dontRecommend(channelId: channel) } label: {
                Label("Don't recommend \(video.channel ?? "this channel")", systemImage: "nosign")
            }
        }
    }
}
