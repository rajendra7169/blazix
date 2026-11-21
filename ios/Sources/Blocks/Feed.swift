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
    /// Short videos side by side: a strip to swipe through, or, with `grid`, two to a row, three rows deep.
    case shorts([VideoData], grid: Bool)

    var id: String {
        switch self {
        case .video(let video): "v:\(video.id)"
        case .channel(let channel): "c:\(channel.id)"
        case .playlist(let playlist): "p:\(playlist.id)"
        case .two(let videos): "two:\(videos.first?.id ?? "")"
        case .shorts(let videos, _): "shorts:\(videos.first?.id ?? "")"
        }
    }
}

/// `items` as rows for `layout`. Short videos next to each other share one strip.
func feedRows(_ items: [any Item], layout: CardLayout, oneLineOfShorts: Bool = false) -> [FeedRow] {
    var rows: [FeedRow] = []
    var grid: [VideoData] = []
    var shorts: [VideoData] = []

    func endGrid() {
        let columns = GridColumns.count
        stride(from: 0, to: grid.count, by: columns).forEach { rows.append(.two(Array(grid[$0 ..< min($0 + columns, grid.count)]))) }
        grid = []
    }
    func endShorts() {
        // Shelves of short videos take turns between a grid, as in the service's own app, and a strip,
        // chosen by the first video so a shelf keeps its look while the feed scrolls.
        if let first = shorts.first {
            rows.append(.shorts(shorts, grid: !oneLineOfShorts && shorts.count >= gridShortsMin && first.id.utf16.reduce(0) { $0 + Int($1) } % 2 == 0))
        }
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

/// Feed rows made once for what they are made from, so a list drawn again, as when the page around it
/// changes or the library notes where a video is, doesn't make every row again: only new items, another
/// layout, other settings or a change to what is hidden makes them afresh. Each row made is the same
/// value as before, so the rows on screen aren't drawn again either.
@MainActor
final class FeedRowsMemo {
    private var made: (key: String, rows: [FeedRow])?

    nonisolated init() {}

    func rows(_ items: [any Item], layout: CardLayout, library: LibraryModel, prefs: Preferences, withShorts: Bool = true, oneLineOfShorts: Bool = false) -> [FeedRow] {
        let key = Self.key(items, layout: layout, library: library, prefs: prefs, withShorts: withShorts) + "|\(oneLineOfShorts)"
        if let made, made.key == key { return made.rows }
        let rules = prefs.feedRules()
        let kept = items.filter { item in
            if !withShorts, (item as? ItemVideo)?.isShort == true { return false }
            return !library.hides(item, rules: rules, hideWatched: prefs.hideWatched)
        }
        let rows = feedRows(kept, layout: layout, oneLineOfShorts: oneLineOfShorts)
        made = (key, rows)
        return rows
    }

    /// What the rows are made from, cheaply: every item by its key, so a list whose videos moved, as History
    /// after a video is watched again, is made afresh, and what else decides.
    static func key(_ items: [any Item], layout: CardLayout, library: LibraryModel, prefs: Preferences, withShorts: Bool) -> String {
        var hasher = Hasher()
        for item in items { hasher.combine(item.key) }
        return "\(items.count)|\(hasher.finalize())|\(ObjectIdentifier(layout))|\(ObjectIdentifier(prefs))|\(library.hiddenKey)|\(withShorts)|\(GridColumns.count)"
    }
}

/// Items in the chosen layout, without what the person hid. Only the first rows rise in, so scrolling back doesn't replay the entrance.
struct FeedView: View {
    @Environment(\.appearance) private var appearance
    @EnvironmentObject private var library: LibraryModel
    @EnvironmentObject private var prefs: PreferencesModel
    @State private var memo = FeedRowsMemo()
    let items: [any Item]
    var startIndex = 0
    /// Whether short videos stay in among the others.
    var withShorts = true
    /// The layout to show them in, when not the one the look and feel chose, as saved playlists' rows.
    var chosen: CardLayout? = nil
    /// Whether short videos side by side always keep to one line to swipe through.
    var oneLineOfShorts = false

    var body: some View {
        let layout = chosen ?? appearance.cards
        let rows = memo.rows(items, layout: layout, library: library, prefs: prefs.current, withShorts: withShorts, oneLineOfShorts: oneLineOfShorts)
        LazyVStack(alignment: .leading, spacing: layout == CardLayout.large ? 22 : 14) {
            ForEach(Array(rows.enumerated()), id: \.element.id) { index, row in
                // Only the first rows rise in, so later ones and scrolling back don't replay it.
                if startIndex + index < 6 {
                    FeedRowView(row: row, layout: chosen).riseIn(startIndex + index)
                } else {
                    FeedRowView(row: row, layout: chosen)
                }
            }
        }
    }
}

/// Videos on the phone in the person's card layout, as Home shows its feed, without what the person
/// hid. The rows go straight into the list around them, each with its id, so Home knows which one is
/// in the middle for its preview. Each has its menu, where a download is deleted.
struct DeviceFeed: View {
    @Environment(\.appearance) private var appearance
    @EnvironmentObject private var library: LibraryModel
    @EnvironmentObject private var prefs: PreferencesModel
    @State private var memo = FeedRowsMemo()
    let items: [any Item]
    /// The layout to show them in, when not the one the look and feel chose, as Offline's list.
    var layout: CardLayout? = nil

    var body: some View {
        let chosen = layout ?? appearance.cards
        ForEach(memo.rows(items, layout: chosen, library: library, prefs: prefs.current)) { row in
            FeedRowView(row: row, layout: layout).id(row.id)
        }
    }
}

/// One feed row.
struct FeedRowView: View {
    @Environment(\.appearance) private var appearance
    @Environment(\.open) private var open
    @Environment(\.videoTap) private var videoTap
    let row: FeedRow
    /// The layout to draw it in, when not the one the look and feel chose.
    var layout: CardLayout? = nil

    var body: some View {
        let cards = layout ?? appearance.cards
        switch row {
        case .video(let video):
            Group {
                if cards == CardLayout.large {
                    VideoCard(video: video, edgeToEdge: true) { play(video) }
                } else {
                    VideoRow(video: video) { play(video) }
                }
            }
        case .channel(let channel):
            Button { open(channel) } label: {
                ChannelRow(
                    name: channel.name,
                    detail: [channel.handle, Focus.countsHidden ? nil : channel.subscribersText].compactMap { $0 }.joined(separator: " · "),
                    picture: channel.thumbnails.first.flatMap { URL(string: $0.url) }
                ) { EmptyView() }
            }
            .buttonStyle(PressStyle(pressed: 0.98))
        case .playlist(let playlist):
            // A playlist or mix stands out as its own card in the large layout, as in the service's app.
            if cards == CardLayout.large {
                PlaylistCard(playlist: playlist) { open(playlist) }
            } else {
                Button { open(playlist) } label: {
                    PlaylistRow(
                        title: playlist.title,
                        // Some lists name no channel but say "Playlist" in its place, which isn't said twice.
                        detail: [playlist.channelName, "Playlist"].compactMap { $0 }.reduce(into: [String]()) { if !$0.contains($1) { $0.append($1) } }.joined(separator: " · "),
                        picture: playlist.thumbnails.first.flatMap { URL(string: $0.url) },
                        size: playlist.sizeText
                    )
                }
                .buttonStyle(PressStyle(pressed: 0.98))
            }
        case .two(let videos):
            HStack(alignment: .top, spacing: 12) {
                ForEach(videos) { video in
                    VideoTile(video: video) { play(video) }
                }
                // A last row short of videos keeps the others' widths.
                ForEach(0..<max(GridColumns.count - videos.count, 0), id: \.self) { _ in Color.clear.frame(maxWidth: .infinity) }
            }
        case .shorts(let videos, let grid):
            if grid { FeedShortsGrid(videos: videos) } else { ShortsStrip(videos: videos) }
        }
    }

    /// A video tapped: what the screen around it asks, such as playing on in a playlist, or else its page.
    private func play(_ video: VideoData) {
        if let videoTap { videoTap(video) } else { open(.watch(video)) }
    }
}

/// A sideways strip of short videos.
struct ShortsStrip: View {
    @Environment(\.colors) private var colors
    let videos: [VideoData]

    var body: some View {
        VStack(alignment: .leading, spacing: 10) {
            HStack(spacing: 8) {
                LineIcon(.shorts, size: 20).foregroundStyle(colors.accent)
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

/// Short videos two to a row, three rows deep, as the service's own app shows them among other videos.
struct FeedShortsGrid: View {
    @Environment(\.colors) private var colors
    let videos: [VideoData]
    /// How many show; Offline shows every downloaded one.
    var limit = gridShorts

    var body: some View {
        let shown = Array(videos.prefix(limit))
        VStack(alignment: .leading, spacing: 10) {
            HStack(spacing: 8) {
                LineIcon(.shorts, size: 20).foregroundStyle(colors.accent)
                Text("Shorts").font(TextStyle.title).foregroundStyle(colors.text)
            }
            ForEach(Array(stride(from: 0, to: shown.count, by: 2)), id: \.self) { start in
                HStack(alignment: .top, spacing: 10) {
                    ShortTile(video: shown[start], fill: true)
                    if start + 1 < shown.count {
                        ShortTile(video: shown[start + 1], fill: true)
                    } else {
                        Color.clear.frame(maxWidth: .infinity)
                    }
                }
            }
        }
    }
}

/// How many short videos a grid shows, and how many a shelf needs to be one.
private let gridShorts = 6
private let gridShortsMin = 4

/// The margin at each side of a page.
let Gutter: CGFloat = 20

/// A short video standing upright, its title over the bottom of the picture; with `fill`, it takes the width it is given.
struct ShortTile: View {
    @Environment(\.colors) private var colors
    @Environment(\.open) private var open
    @Environment(\.shortTap) private var shortTap
    let video: VideoData
    var fill = false
    /// What a tap does, when not opening the short on its own, as a sound's page plays its shorts one after another.
    var onOpen: (() -> Void)? = nil
    @State private var menuOpen = false

    var body: some View {
        Button { if !menuOpen { if let onOpen { onOpen() } else if let shortTap { shortTap(video) } else { open(.shorts(video.id)) } } } label: {
            Thumbnail(url: video.picture, radius: Corners.small, pickId: video.id)
                .frame(width: fill ? nil : 140, height: fill ? nil : 140 * 16 / 9)
                .frame(maxWidth: fill ? .infinity : nil)
                .aspectRatio(9 / 16, contentMode: .fit)
                // Kept to its own upright shape, so tiles side by side in a strip never overlap.
                .clipShape(RoundedRectangle(cornerRadius: Corners.small, style: .continuous))
                .overlay(alignment: .bottomLeading) {
                    VStack(alignment: .leading, spacing: 2) {
                        Text(video.title).font(TextStyle.label).foregroundStyle(colors.onScrim).lineLimit(2)
                        // Only how many watched it, as the service gives it, as on Android.
                        if let views = video.item?.viewsText, !views.isEmpty, !Focus.countsHidden {
                            Text(views).font(TextStyle.caption).foregroundStyle(colors.onScrim.opacity(0.8)).lineLimit(1)
                        }
                    }
                    .multilineTextAlignment(.leading)
                    .padding(EdgeInsets(top: 28, leading: 10, bottom: 10, trailing: 10))
                    .frame(maxWidth: .infinity, alignment: .leading)
                    .background(LinearGradient(colors: [.clear, colors.scrim], startPoint: .top, endPoint: .bottom))
                    .clipShape(UnevenRoundedRectangle(bottomLeadingRadius: Corners.small, bottomTrailingRadius: Corners.small))
                }
                // Its menu, as on every video, where a downloaded one is deleted.
                .overlay(alignment: .topTrailing) {
                    MenuDots(open: $menuOpen, tint: .white, area: 32, size: 18).padding(4)
                }
        }
        .buttonStyle(PressStyle())
        .holdsMenu(for: video, open: $menuOpen)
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
/// Short videos stay in only when the settings mix them into feeds; a shelf left empty isn't shown.
struct ShelvesView: View {
    @EnvironmentObject private var library: LibraryModel
    @EnvironmentObject private var prefs: PreferencesModel
    @Environment(\.appearance) private var appearance
    @Environment(\.open) private var open
    @State private var memo = ShelfRowsMemo()
    let shelves: [HomeShelf]

    var body: some View {
        // The rows go straight into the feed, each with an id, so the feed knows which one is in the middle.
        ForEach(memo.shelves(shelves, layout: appearance.cards, library: library, prefs: prefs.current)) { shown in
            let shelf = shown.shelf
            ShelfHeader(
                reason: shelf.reason,
                title: shelf.title,
                onSeeAll: shown.more ? { open(.shelf(ShelfData(reason: shelf.reason, title: shelf.title, items: shown.items))) } : nil
            )
            .padding(.top, 8)
            .id("h:\(shown.id)")
            ForEach(shown.rows) { row in
                FeedRowView(row: row).id(shown.id == 0 || !row.id.hasPrefix("v:") ? row.id : "\(row.id)#\(shown.id)")
            }
        }
    }
}

/// A shelf as it shows: its items, with short videos taken out when the settings ask, and the rows of its first ones.
struct ShownShelf: Identifiable {
    let id: Int
    let shelf: HomeShelf
    let items: [any Item]
    let rows: [FeedRow]
    let more: Bool
}

/// The shelves' rows made once for what they are made from, as `FeedRowsMemo` does for a feed.
@MainActor
final class ShelfRowsMemo {
    private var made: (key: String, shelves: [ShownShelf])?

    nonisolated init() {}

    func shelves(_ shelves: [HomeShelf], layout: CardLayout, library: LibraryModel, prefs: Preferences) -> [ShownShelf] {
        let key = shelves.map { "\(ObjectIdentifier($0))" }.joined(separator: ",")
            + "|\(ObjectIdentifier(layout))|\(ObjectIdentifier(prefs))|\(library.hiddenKey)|\(GridColumns.count)"
        if let made, made.key == key { return made.shelves }
        // Two rows of the grid, however many it has across.
        let first = layout == CardLayout.large ? 2 : layout == CardLayout.grid ? GridColumns.count * 2 : 4
        let rules = prefs.feedRules()
        var shown: [ShownShelf] = []
        for shelf in shelves {
            let items = prefs.shortsInFeeds ? shelf.items : shelf.items.filter { !(($0 as? ItemVideo)?.isShort ?? false) }
            guard !items.isEmpty else { continue }
            let kept = Array(items.prefix(first)).filter { !library.hides($0, rules: rules, hideWatched: prefs.hideWatched) }
            shown.append(ShownShelf(id: shown.count, shelf: shelf, items: items, rows: feedRows(kept, layout: layout), more: items.count > first))
        }
        made = (key, shown)
        return shown
    }
}

/// The flame and play, then the name with its accent dot; with the YouTube icon chosen, the service's own logo and name.
struct Wordmark: View {
    @Environment(\.colors) private var colors
    @ObservedObject private var look = AppIconLook.shared

    var body: some View {
        if look.name == AppIconLook.youtube {
            Image(colors.isDark ? "YTLogoDark" : "YTLogoLight").resizable().scaledToFit().frame(height: 22)
                .accessibilityLabel("YouTube")
        } else {
            // The flame sized from the letters, so a bigger text size grows it too, and centred on their height;
            // the picture's empty bands above and below it are cut away.
            let size = 28 * Typeface.scale
            HStack(alignment: .lastTextBaseline, spacing: 2) {
                Image("BlazixMark").resizable().scaledToFill()
                    .frame(width: size * 1.367, height: size).clipped()
                    .alignmentGuide(.lastTextBaseline) { d in d.height - size * 0.14 }
                    .padding(.trailing, 4)
                    .accessibilityHidden(true)
                Text("blazix").font(TextStyle.display).foregroundStyle(colors.text)
                Circle().fill(colors.accent).frame(width: 8, height: 8)
            }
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
                                    radius: Corners.small,
                                    points: 220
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
    let glyph: Glyph
    let label: String
    var on = false
    var enabled = true
    let action: () -> Void

    var body: some View {
        let ink = !enabled ? colors.faint : on ? colors.accent : colors.text
        Button(action: action) {
            HStack(spacing: 8) {
                LineIcon(glyph, size: 18)
                // One line always: on a narrow iPhone the row of pills scrolls instead of a word breaking.
                Text(label).font(TextStyle.label).lineLimit(1).fixedSize()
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
    let glyph: Glyph
    let title: String
    let detail: String?
    let action: () -> Void

    var body: some View {
        Button(action: action) {
            HStack(spacing: 14) {
                LineIcon(glyph, size: 20)
                    .foregroundStyle(colors.accent)
                    .frame(width: 38, height: 38)
                    .background(colors.raised, in: Circle())
                VStack(alignment: .leading, spacing: 2) {
                    Text(title).font(Typeface.sans(14, weight: 600)).foregroundStyle(colors.text)
                    if let detail { Text(detail).font(TextStyle.caption).foregroundStyle(colors.muted).lineLimit(1) }
                }
                Spacer(minLength: 0)
                LineIcon(.forward, size: 18).foregroundStyle(colors.faint)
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
    /// Where the video is, ticking as it plays, for what this shows of the time.
    @ObservedObject private var clock = PlaybackClock.shared
    @EnvironmentObject private var playback: PlaybackModel
    @Environment(\.colors) private var colors
    let id: String
    /// Where the line is held while dragged, from 0 to 1.
    @State private var held: Double?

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
                    scrubber
                }
            }
            // While the line is dragged, where it is and how long the video is, over the picture.
            .overlay(alignment: .top) {
                if let held, playback.duration > 0 {
                    Text("\(durationText(Int64(held * playback.duration))) / \(durationText(Int64(playback.duration)))")
                        .font(TextStyle.label)
                        .foregroundStyle(.white)
                        .padding(.horizontal, 12)
                        .padding(.vertical, 6)
                        .background(Color.black.opacity(0.6), in: Capsule())
                        .padding(.top, 10)
                        .allowsHitTesting(false)
                }
            }
        }
    }

    /// The line along the foot, which a tap or a sideways drag moves through, as in the service's app: on a
    /// strip of its own at the foot of the picture, which neither opens the video nor scrolls the feed.
    private var scrubber: some View {
        VStack(spacing: 0) {
            Spacer(minLength: 0)
            GeometryReader { strip in
                let width = max(strip.size.width, 1)
                let shown = held ?? min(max(playback.position / playback.duration, 0), 1)
                ZStack(alignment: .bottomLeading) {
                    Color.clear
                    Rectangle().fill(Color.white.opacity(0.25)).frame(height: held == nil ? 3 : 5)
                    Rectangle().fill(colors.accent).frame(width: width * shown, height: held == nil ? 3 : 5)
                    if held != nil {
                        Circle().fill(colors.accent).frame(width: 12, height: 12).offset(x: width * shown - 6, y: 3.5)
                    }
                }
                .contentShape(Rectangle())
                .highPriorityGesture(
                    DragGesture(minimumDistance: 0)
                        .onChanged { drag in held = min(max(drag.location.x / width, 0), 1) }
                        .onEnded { drag in
                            playback.seek(to: min(max(drag.location.x / width, 0), 1) * playback.duration)
                            held = nil
                        }
                )
            }
            .frame(height: 28)
        }
        .accessibilityElement()
        .accessibilityLabel("Where the preview is")
        .accessibilityAdjustableAction { direction in
            let step = direction == .increment ? 10.0 : -10.0
            playback.seek(to: min(max(playback.position + step, 0), playback.duration))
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

/// What can be done with a video without opening it, from a long press or its three dots: play it
/// next, save it, download it or delete its download, go to its channel, share it, or say it isn't wanted, which leaves it,
/// or its whole channel, out of feeds on this phone.
struct ItemMenuSheet: View {
    private enum Step { case menu, save, download }

    @EnvironmentObject private var sheet: PlayerSheetModel
    @EnvironmentObject private var library: LibraryModel
    @EnvironmentObject private var downloads: DownloadsModel
    @Environment(\.colors) private var colors
    @Environment(\.dismiss) private var dismiss
    @Environment(\.open) private var open
    /// In a playlist of the person's own, takes the video out of it.
    @Environment(\.removeFromList) private var removeFromList
    let video: VideoData
    let onShare: () -> Void
    @State private var step = Step.menu
    @State private var deleting = false

    var body: some View {
        switch step {
        case .save:
            if let item = whole { SaveSheet(video: SavedVideo.Companion.shared.from(video: item)) }
        case .download:
            if let item = whole { DownloadSheet(video: item) }
        case .menu:
            VStack(alignment: .leading, spacing: 0) {
                Text(video.title).font(TextStyle.title).foregroundStyle(colors.text).lineLimit(2)
                    .padding(.horizontal, 20)
                    .padding(.vertical, 6)
                row(.next, sheet.video == nil ? "Play" : "Play next") {
                    sheet.playNext(video)
                    dismiss()
                }
                if sheet.video != nil {
                    row(.queue, "Add to queue") {
                        sheet.addToQueue(video)
                        dismiss()
                    }
                }
                row(.save, "Save") { step = .save }
                if let removeFromList {
                    row(.trash, "Remove from playlist") {
                        dismiss()
                        removeFromList(video)
                    }
                }
                // A video on the phone, or on its way, is deleted here instead of downloaded again.
                if let kept {
                    // A finished download can be kept as a copy outside the app too, to play or send anywhere.
                    if kept.isDone {
                        row(.exportFile, "Save to phone") {
                            let store = downloads.downloads
                            dismiss()
                            Task { @MainActor in
                                // Once the menu has gone, so the share sheet, for a sound, has somewhere to open.
                                try? await Task.sleep(for: .milliseconds(350))
                                await DownloadExport.save(kept, downloads: store)
                            }
                        }
                    }
                    row(.trash, kept.isDone ? "Delete from this device" : "Cancel download") { deleting = true }
                } else {
                    row(.offline, "Download") { step = .download }
                }
                if let channel = video.item?.channelId {
                    row(.person, "Go to \(video.channel ?? "the channel")") {
                        dismiss()
                        open(.channel(id: channel, name: video.channel))
                    }
                }
                // Watched or not, by hand, for the bar under its picture, Continue watching and Hide watched.
                if let length = video.item?.lengthSeconds?.int64Value, length > 0 {
                    if (library.watched[video.id] ?? 0) >= Self.watchedShare {
                        row(.refresh, "Mark as not watched") {
                            library.store.progress(id: video.id, positionSeconds: 0, lengthSeconds: length)
                            dismiss()
                        }
                    } else if let item = whole {
                        row(.check, "Mark as watched") {
                            library.store.watched(video: SavedVideo.Companion.shared.from(video: item), positionSeconds: KotlinLong(value: length))
                            library.store.progress(id: video.id, positionSeconds: length, lengthSeconds: length)
                            dismiss()
                        }
                    }
                }
                row(.share, "Share", action: onShare)
                row(.close, "Not interested") {
                    library.store.notInterested(id: video.id)
                    dismiss()
                }
                if let channel = video.item?.channelId {
                    row(.close, "Don't recommend \(video.channel ?? "this channel")") {
                        library.store.dontRecommend(channelId: channel)
                        dismiss()
                    }
                }
            }
            .padding(.top, 24)
            .padding(.bottom, 12)
            .frame(maxWidth: .infinity, alignment: .leading)
            .fitsSheet(colors.surface)
            .confirmDialog(
                kept?.isDone == false ? "Cancel this download?" : "Delete this download?",
                isPresented: $deleting,
                message: "\"\(video.title)\" goes from this device. You can download it again any time.",
                confirm: "Delete"
            ) {
                if let kept { downloads.downloads.remove(id: kept.id) }
                dismiss()
            }
        }
    }

    /// The engine's item for the video, or one made from what the card shows, so Save and Download are always there.
    private var whole: ItemVideo? {
        video.item ?? SavedVideo(id: video.id, title: video.title, channelName: video.channel, channelId: nil, lengthSeconds: nil, picture: video.picture?.absoluteString, isShort: false, positionSeconds: 0, at: 0).toItem()
    }

    /// Watched this far, a video counts as watched, as History has it.
    private static let watchedShare = 0.95

    /// The video's download, done or under way, when there is one.
    private var kept: DownloadItem? { downloads.items.first { $0.id == video.id } }

    private func row(_ glyph: Glyph, _ title: String, action: @escaping () -> Void) -> some View {
        Button(action: action) {
            HStack(spacing: 16) {
                LineIcon(glyph, size: 20).foregroundStyle(colors.text)
                Text(title).font(Typeface.sans(14, weight: 600)).foregroundStyle(colors.text).lineLimit(1)
                Spacer(minLength: 0)
            }
            .padding(.horizontal, 20)
            .padding(.vertical, 14)
            .contentShape(Rectangle())
        }
        .buttonStyle(.plain)
    }
}

extension View {
    /// A long press opens the video's menu, as it does on every video in the app.
    /// `open` is the card's own, so its tap can stand aside while the menu is up.
    func holdsMenu(for video: VideoData, open: Binding<Bool>) -> some View {
        modifier(HoldsMenu(video: video, open: open))
    }
}

private struct HoldsMenu: ViewModifier {
    @Environment(\.selection) private var selection
    let video: VideoData
    @Binding var open: Bool
    @State private var sharing = false

    func body(content: Content) -> some View {
        held(content)
            .accessibilityAction(named: "More") { open = true }
            // The share sheet opens once the menu has gone, so it isn't put away with it.
            .sheet(isPresented: $open, onDismiss: {
                guard sharing else { return }
                sharing = false
                openShareSheet(for: "https://youtu.be/\(video.id)")
            }) {
                ItemMenuSheet(video: video) {
                    sharing = true
                    open = false
                }
            }
    }

    /// A hold opens the menu; where videos can be picked together it starts picking instead, and wins over
    /// the tap, so the video doesn't open as the finger lifts; while picking, a tap picks.
    @ViewBuilder private func held(_ content: Content) -> some View {
        if let selection {
            content
                .overlay { PickTap(selection: selection, id: video.id) }
                .highPriorityGesture(LongPressGesture(minimumDuration: 0.5).onEnded { _ in
                    UIImpactFeedbackGenerator(style: .medium).impactOccurred()
                    // Told on the main thread, as every gesture is.
                    MainActor.assumeIsolated { selection.toggle(video.id) }
                })
        } else {
            content
                .simultaneousGesture(LongPressGesture(minimumDuration: 0.5).onEnded { _ in
                    UIImpactFeedbackGenerator(style: .medium).impactOccurred()
                    open = true
                })
        }
    }
}

private struct VideoTapKey: EnvironmentKey {
    static let defaultValue: ((VideoData) -> Void)? = nil
}

private struct ShortTapKey: EnvironmentKey {
    static let defaultValue: ((VideoData) -> Void)? = nil
}

private struct RemoveFromListKey: EnvironmentKey {
    static let defaultValue: ((VideoData) -> Void)? = nil
}

extension EnvironmentValues {
    /// What a tap on a video in a feed does, when the screen wants other than opening its page.
    var videoTap: ((VideoData) -> Void)? {
        get { self[VideoTapKey.self] }
        set { self[VideoTapKey.self] = newValue }
    }

    /// What a tap on a short video's tile does, when the screen wants other than the short-video player on its own.
    var shortTap: ((VideoData) -> Void)? {
        get { self[ShortTapKey.self] }
        set { self[ShortTapKey.self] = newValue }
    }

    /// Takes a video out of the list on show, from its menu, in a playlist of the person's own.
    var removeFromList: ((VideoData) -> Void)? {
        get { self[RemoveFromListKey.self] }
        set { self[RemoveFromListKey.self] = newValue }
    }
}

extension View {
    /// Taps inside play on through `items`, as the service's app plays a channel's or a playlist's: a video with the
    /// list's videos after it, and a short among the list's short videos, from that one on, rather than with whatever
    /// the service would pick next. With `videos` off, only the short videos, for a screen that plays its videos itself.
    func playsAsList(_ items: [any Item], title: String, owner: String? = nil, id: String? = nil, videos: Bool = true) -> some View {
        modifier(PlaysAsList(items: items, title: title, owner: owner, id: id, videos: videos))
    }
}

@MainActor
private struct PlaysAsList: ViewModifier {
    /// The player, only handed videos to play: read without observing it, so this isn't drawn again each time the
    /// player changes, many times a second while the small player is dragged.
    @Environment(\.models) private var models
    private var sheet: PlayerSheetModel { models.sheet! }
    @Environment(\.open) private var open
    @Environment(\.videoTap) private var outerVideoTap
    let items: [any Item]
    let title: String
    let owner: String?
    let id: String?
    let videos: Bool

    func body(content: Content) -> some View {
        let tap: ((VideoData) -> Void)? = videos ? { video in play(video) } : outerVideoTap
        return content
            .environment(\.videoTap, tap)
            .environment(\.shortTap, { video in short(video) })
    }

    private func play(_ video: VideoData) {
        playAsList(video, among: items, title: title, owner: owner, id: id, sheet: sheet, open: open)
    }

    private func short(_ video: VideoData) {
        playAsList(video, among: items, title: title, owner: owner, id: id, sheet: sheet, open: open)
    }
}

/// Plays `video` as one of `items`: a video with the list's videos after it, a short among the list's short videos,
/// on that one, the ones before it a swipe back. Anything not found in the list plays on its own, as a tap anywhere else does.
@MainActor
func playAsList(_ video: VideoData, among items: [any Item], title: String, owner: String? = nil, id: String? = nil, sheet: PlayerSheetModel, open: OpenAction) {
    let listed = items.compactMap { $0 as? ItemVideo }
    let short = listed.first(where: { "\($0.id)" == video.id })?.isShort ?? false
    if short {
        var seen = Set<String>()
        let shorts = listed.filter { $0.isShort }.map { "\($0.id)" }.filter { seen.insert($0).inserted }
        guard shorts.contains(video.id) else { open(.shorts(video.id)); return }
        open(.shortsOf(start: video.id, ids: shorts))
        return
    }
    let all = listed.filter { !$0.isShort }.map(VideoData.init)
    guard let at = all.firstIndex(where: { $0.id == video.id }) else { open(.watch(video)); return }
    sheet.playList(PlayingList(title: title, videos: all, id: id, owner: owner), from: at)
}
