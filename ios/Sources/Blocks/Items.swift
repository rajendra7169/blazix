import BlazixCore
import SwiftUI

/// What a video card or row shows, taken from the engine's items.
struct VideoData: Identifiable, Hashable {
    let id: String
    let title: String
    let channel: String?
    /// Views and age, without the channel.
    let meta: String
    let picture: URL?
    /// The duration, or LIVE, shown in the picture's corner.
    let corner: String?
    let badge: String?
    /// The engine's own item, kept for saving it to the library.
    var item: ItemVideo? = nil
}

/// The service's own larger picture of a video, when `listed`, what shows for it now, is its ordinary picture. A list
/// names nothing past 720 across, which goes soft on an iPhone's full width; most videos also have one 1280 across, at
/// an address that isn't listed. Nil for a live video, a chosen frame or a picture viewers gave it.
func largerPicture(_ id: String, listed: URL?) -> URL? {
    guard let address = listed?.absoluteString, address.contains("/vi/\(id)/"), !address.contains("_live"), !address.contains("/mq2.") else { return nil }
    return URL(string: "https://i.ytimg.com/vi/\(id)/hq720.jpg")
}

/// A video's picture: a still placeholder while it loads, a fade when it arrives, and its
/// labels on top. `progress` (0 to 1) draws how much has been watched.
struct Thumbnail: View {
    @Environment(\.colors) private var colors
    @Environment(\.selection) private var selection
    @Environment(\.picturesBlurred) private var blurred
    let url: URL?
    var corner: String?
    var badge: String?
    var progress: Double?
    var radius: CGFloat = Corners.thumbnail
    /// The video whose watched part shows under the picture, read from the library by the small part
    /// that draws it, so a card isn't drawn again each time the library notes where a video is.
    var watchedId: String? = nil
    /// The longer side it is drawn at, in points, so a small picture is decoded small: a row's is a
    /// seventh of the pixels of a full-width card's.
    var points: CGFloat = 430
    /// The video picked or not by this picture, where videos can be picked together; the watched one when nil.
    var pickId: String? = nil
    /// The picture to show when the one wanted doesn't exist, as an older video's larger one may not.
    var fallback: URL? = nil

    var body: some View {
        // A still placeholder while the picture loads: a quickly scrolled feed has many at
        // once, and a moving sheen on each costs frames for little.
        RemotePicture(url: url, points: points, placeholder: colors.surface, fallback: fallback)
        // Blurred when Focus asks, its edges kept, soft enough that the title is read first. Only then: a blur of
        // nothing still made every picture in a feed be drawn apart and filtered on every frame of a scroll.
        .modifier(PictureBlur(on: blurred))
        .overlay(alignment: .bottomTrailing) {
            if watchedId == nil, let corner { PictureLabel(corner).padding(.trailing, 8).padding(.bottom, progress == nil ? 8 : 12) }
        }
        .overlay(alignment: .topLeading) {
            if let badge { PictureLabel(badge).padding(8) }
        }
        .overlay(alignment: .bottom) {
            if let watchedId {
                WatchedFoot(id: watchedId, corner: corner)
            } else if let progress {
                WatchedLine(part: progress)
            }
        }
        .overlay { if let selection, let id = pickId ?? watchedId { PickedMark(selection: selection, id: id) } }
        .clipShape(RoundedRectangle(cornerRadius: radius, style: .continuous))
    }
}

/// Focus's blur over a picture, put on only while it is asked for.
private struct PictureBlur: ViewModifier {
    let on: Bool

    func body(content: Content) -> some View {
        if on { content.blur(radius: 18, opaque: true) } else { content }
    }
}

/// The foot of a video's picture: how much of it was watched, from the library, and its length above that.
private struct WatchedFoot: View {
    @EnvironmentObject private var library: LibraryModel
    let id: String
    let corner: String?

    var body: some View {
        let part = library.part(id)
        ZStack(alignment: .bottomTrailing) {
            if let part { WatchedLine(part: part) }
            if let corner { PictureLabel(corner).padding(.trailing, 8).padding(.bottom, part == nil ? 8 : 12) }
        }
        .frame(maxWidth: .infinity, alignment: .trailing)
    }
}

/// How much of a video was watched, as a line across the foot of its picture.
private struct WatchedLine: View {
    @Environment(\.colors) private var colors
    let part: Double

    var body: some View {
        ZStack {
            Rectangle().fill(colors.scrim)
            Rectangle().fill(colors.accent).scaleEffect(x: min(max(part, 0), 1), y: 1, anchor: .leading)
        }
        .frame(maxWidth: .infinity)
        .frame(height: 4)
    }
}

/// A playlist's, album's or mix's picture the way the service's apps show one: two thinner layers peek out
/// above it, like more cards stacked behind, and a corner label with a list mark and how many it holds.
/// The layers take a little room above the picture.
struct StackedThumbnail: View {
    @Environment(\.colors) private var colors
    let url: URL?
    let width: CGFloat
    var aspect: CGFloat = 16 / 9
    var count: String?

    var body: some View {
        VStack(spacing: 0) {
            layer(0.84, shade: 0.55)
            Spacer().frame(height: 2)
            layer(0.92, shade: 0.3)
            Spacer().frame(height: 2)
            Thumbnail(url: url, radius: Corners.small)
                .frame(width: width, height: width / aspect)
                .overlay(alignment: .bottomTrailing) {
                    if let count { label(count).padding(8) }
                }
        }
        .frame(width: width)
    }

    /// One of the layers behind: a thin strip of the same picture, `shade` darker.
    private func layer(_ part: CGFloat, shade: Double) -> some View {
        RemotePicture(url: url, points: width, placeholder: colors.surface)
            .frame(width: width * part, height: Self.layerHeight)
            .overlay(Color.black.opacity(shade))
            .clipShape(UnevenRoundedRectangle(topLeadingRadius: 6, topTrailingRadius: 6))
    }

    /// How many the list holds, with a list mark, over its picture.
    private func label(_ text: String) -> some View {
        HStack(spacing: 4) {
            LineIcon(.queue, size: 14)
            Text(text).font(Typeface.sans(12, weight: 600))
        }
        .foregroundStyle(colors.onScrim)
        .padding(.horizontal, 6)
        .padding(.vertical, 2)
        .background(colors.scrim, in: RoundedRectangle(cornerRadius: 6))
    }

    private static let layerHeight: CGFloat = 4
}

/// A small dark label over a picture, such as a duration or "4K".
struct PictureLabel: View {
    @Environment(\.colors) private var colors
    let text: String
    init(_ text: String) { self.text = text }

    var body: some View {
        Text(text)
            .font(Typeface.sans(12, weight: 600))
            .foregroundStyle(colors.onScrim)
            .padding(.horizontal, 7)
            .padding(.vertical, 2)
            .background(colors.scrim, in: RoundedRectangle(cornerRadius: 6))
    }
}

/// A video given the whole width: big picture, then its title and details.
/// `edgeToEdge` runs the picture from one side of the screen to the other, for
/// feeds; the words keep the page's margin.
struct VideoCard: View {
    @Environment(\.colors) private var colors
    @Environment(\.models) private var models
    @Environment(\.preview) private var preview
    @Environment(\.chapterPeek) private var chapterPeek
    @Environment(\.open) private var open
    let video: VideoData
    var why: String?
    var edgeToEdge = false
    var action: () -> Void = {}
    @State private var menuOpen = false
    @EnvironmentObject private var prefs: PreferencesModel
    /// What viewers gave the video in place of clickbait, when asked for.
    @State private var branding: Branding?

    var body: some View {
        // Home's chapters go under the card, with taps of their own.
        if chapterPeek {
            VStack(alignment: .leading, spacing: 10) {
                card
                ChapterPeek(video: video)
                    .padding(.horizontal, edgeToEdge ? cardEdge - Gutter : 0)
            }
        } else {
            card
        }
    }

    private var card: some View {
        Button { if !menuOpen { action() } } label: {
            VStack(alignment: .leading, spacing: 10) {
                let shown = shownPicture(video.id, video.picture, prefs.current, branding)
                Thumbnail(url: largerPicture(video.id, listed: shown) ?? shown, corner: preview == video.id ? nil : video.corner, badge: video.badge,
                          radius: edgeToEdge ? 0 : Corners.card, watchedId: preview == video.id ? nil : video.id, fallback: shown)
                    .overlay { if preview == video.id { PreviewLayer(id: video.id) } }
                    .aspectRatio(16 / 9, contentMode: .fit)
                    .padding(.horizontal, edgeToEdge ? -Gutter : 0)
                // As in the service's app: the channel's picture close to the edge, and the title running
                // right up to the dots, so most titles fit on one line.
                HStack(alignment: .top, spacing: 0) {
                    if video.channel != nil {
                        channelPicture.padding(.trailing, 10)
                    }
                    VStack(alignment: .leading, spacing: 4) {
                        Text(shownTitle(video.id, video.title, prefs.current, branding)).font(TextStyle.title).foregroundStyle(colors.text).lineLimit(2)
                        Text([video.channel, video.meta].compactMap { $0 }.filter { !$0.isEmpty }.joined(separator: " · "))
                            .font(TextStyle.caption).foregroundStyle(colors.muted).lineLimit(1)
                        if let why {
                            Text("Why this? \(why)")
                                .font(TextStyle.caption)
                                .foregroundStyle(colors.text.opacity(0.85))
                                .padding(.horizontal, 10)
                                .padding(.vertical, 4)
                                .background(colors.raised, in: Capsule())
                                .padding(.top, 4)
                        }
                    }
                    .frame(maxWidth: .infinity, alignment: .leading)
                    MenuDots(open: $menuOpen).offset(x: edgeToEdge ? 0 : 10, y: -10)
                }
                .padding(.horizontal, edgeToEdge ? cardEdge - Gutter : 0)
            }
            .multilineTextAlignment(.leading)
        }
        .buttonStyle(PressStyle(pressed: 0.98, onPress: { findStreams(video, models) }))
        .holdsMenu(for: video, open: $menuOpen)
        .findsBranding(video.id, on: prefs.current.dearrow, into: $branding)
    }

    /// The channel's picture, which opens the channel, as in the service's app, rather than playing the
    /// video. Inside the card's button, its own tap goes first.
    @ViewBuilder private var channelPicture: some View {
        let picture = Initial(name: video.channel, picture: video.item?.channelPicture.flatMap { URL(string: $0) }).frame(width: 36, height: 36)
        if let channelId = video.item?.channelId {
            picture
                .contentShape(Circle())
                .highPriorityGesture(TapGesture().onEnded { open(.channel(id: channelId, name: video.channel)) })
                .accessibilityElement()
                .accessibilityLabel("Open \(video.channel ?? "the channel")")
                .accessibilityAddTraits(.isButton)
                .accessibilityAction { open(.channel(id: channelId, name: video.channel)) }
        } else {
            picture
        }
    }
}

/// How far a feed card's words sit from the screen's edges, closer than the page's margin as in the service's app.
private let cardEdge: CGFloat = 12

/// As a finger comes down on a video, its streams start being found, so by the time the finger lifts and
/// the player opens, part of the wait is over. Only finding: nothing plays or downloads. Not for short
/// videos, which open in Shorts, or for live ones.
@MainActor
func findStreams(_ video: VideoData, _ models: AppModels) {
    let plain = video.item.map { !$0.isShort && !$0.isLive } ?? (video.corner != "LIVE")
    if plain { models.playback?.prefetch(video.id) }
}

/// The three dots that open a video's menu, as a long press does. Inside a card's button, its own
/// tap goes first, so the card doesn't open too.
struct MenuDots: View {
    @Environment(\.colors) private var colors
    @Binding var open: Bool
    /// The dots' colour; the muted ink when nil, white over a short video's picture.
    var tint: Color?
    var area: CGFloat = 44
    var size: CGFloat = 20

    var body: some View {
        LineIcon(.dots, size: size)
            .foregroundStyle(tint ?? colors.muted)
            .frame(width: area, height: area)
            .contentShape(Rectangle())
            .highPriorityGesture(TapGesture().onEnded { open = true })
            .accessibilityElement()
            .accessibilityLabel("More for this video")
            .accessibilityAddTraits(.isButton)
            .accessibilityAction { open = true }
    }
}

/// The width of a list row's picture: `widest` on a roomy iPhone, but never more than `share` of the
/// row, so on a small iPhone the words beside it still have room for a few to a line, as on Android.
enum ListPicture {
    @MainActor static func width(share: CGFloat = 0.44, narrowest: CGFloat = 112, widest: CGFloat = 160) -> CGFloat {
        // A list row runs the screen's width less the page's margins.
        let row = UIScreen.main.bounds.width - 40
        return min(widest, max(narrowest, (row * share).rounded()))
    }
}

/// Taking a video out of the list a row is in, such as History: what the cross says, and what it does.
struct RowRemoval {
    let label: String
    let action: () -> Void
}

/// A video in a list: picture on the left, words on the right. A list it can be taken out of, such as
/// History, gives it a `remove`, whose cross sits under the menu rather than beside it, to keep the words room.
struct VideoRow: View {
    @Environment(\.colors) private var colors
    @Environment(\.models) private var models
    let video: VideoData
    var remove: RowRemoval?
    var action: () -> Void = {}
    @State private var menuOpen = false
    @EnvironmentObject private var prefs: PreferencesModel
    /// What viewers gave the video in place of clickbait, when asked for.
    @State private var branding: Branding?

    var body: some View {
        let width = ListPicture.width()
        Button { if !menuOpen { action() } } label: {
            HStack(alignment: .top, spacing: 12) {
                Thumbnail(url: shownPicture(video.id, video.picture, prefs.current, branding), corner: video.corner, radius: Corners.small, watchedId: video.id, points: width)
                    .frame(width: width, height: (width * 9 / 16).rounded())
                VStack(alignment: .leading, spacing: 5) {
                    Text(shownTitle(video.id, video.title, prefs.current, branding)).font(Typeface.sans(14, weight: 600)).foregroundStyle(colors.text).lineLimit(2)
                    if let channel = video.channel {
                        Text(channel).font(TextStyle.caption).foregroundStyle(colors.muted).lineLimit(1)
                    }
                    Text(video.meta).font(TextStyle.caption).foregroundStyle(colors.muted).lineLimit(1)
                }
                .padding(.top, 2)
                .frame(maxWidth: .infinity, alignment: .leading)
                VStack(spacing: 0) {
                    MenuDots(open: $menuOpen)
                    if let remove {
                        LineIcon(.close, size: 20)
                            .foregroundStyle(colors.muted)
                            .frame(width: 44, height: 44)
                            .contentShape(Rectangle())
                            .highPriorityGesture(TapGesture().onEnded { remove.action() })
                            .accessibilityElement()
                            .accessibilityLabel(remove.label)
                            .accessibilityAddTraits(.isButton)
                            .accessibilityAction { remove.action() }
                    }
                }
                .offset(x: 10, y: -10)
            }
            .multilineTextAlignment(.leading)
        }
        .buttonStyle(PressStyle(pressed: 0.98, onPress: { findStreams(video, models) }))
        .holdsMenu(for: video, open: $menuOpen)
        .findsBranding(video.id, on: prefs.current.dearrow, into: $branding)
    }
}

/// A video in a short list, as the service's own app lists its notifications: the channel's round
/// picture on the left, the title and the channel, views and age beside it, a small picture of the
/// video on the right, and its menu.
struct CompactVideoRow: View {
    @Environment(\.colors) private var colors
    @Environment(\.models) private var models
    let video: VideoData
    var action: () -> Void = {}
    @State private var menuOpen = false
    @EnvironmentObject private var prefs: PreferencesModel
    /// What viewers gave the video in place of clickbait, when asked for.
    @State private var branding: Branding?

    var body: some View {
        HStack(alignment: .center, spacing: 12) {
            Button { if !menuOpen { action() } } label: {
                HStack(alignment: .center, spacing: 12) {
                    Initial(name: video.channel ?? video.title, picture: video.item?.channelPicture.flatMap { URL(string: $0) })
                        .frame(width: 32, height: 32)
                    VStack(alignment: .leading, spacing: 2) {
                        Text(shownTitle(video.id, video.title, prefs.current, branding)).font(TextStyle.label).foregroundStyle(colors.text).lineLimit(2)
                        Text([video.channel ?? "", video.meta].filter { !$0.isEmpty }.joined(separator: " · "))
                            .font(TextStyle.caption)
                            .foregroundStyle(colors.muted)
                            .lineLimit(1)
                    }
                    .multilineTextAlignment(.leading)
                    .frame(maxWidth: .infinity, alignment: .leading)
                    let width = ListPicture.width(share: 0.3, narrowest: 80, widest: 96)
                    Thumbnail(url: shownPicture(video.id, video.picture, prefs.current, branding), corner: video.corner, radius: Corners.small, watchedId: video.id, points: width)
                        .frame(width: width, height: (width * 9 / 16).rounded())
                }
                .contentShape(Rectangle())
            }
            .buttonStyle(PressStyle(pressed: 0.98, onPress: { findStreams(video, models) }))
            // It reaches into the page's margin, so the words before it keep that much more room.
            IconButton(.dots, label: "More for this video", tint: colors.muted) { menuOpen = true }
                .padding(.trailing, -14)
        }
        .holdsMenu(for: video, open: $menuOpen)
        .findsBranding(video.id, on: prefs.current.dearrow, into: $branding)
    }
}

/// A video in a grid: picture on top, two lines of title under it.
struct VideoTile: View {
    @Environment(\.colors) private var colors
    @Environment(\.models) private var models
    let video: VideoData
    var action: () -> Void = {}
    @State private var menuOpen = false
    @EnvironmentObject private var prefs: PreferencesModel
    /// What viewers gave the video in place of clickbait, when asked for.
    @State private var branding: Branding?

    var body: some View {
        Button { if !menuOpen { action() } } label: {
            VStack(alignment: .leading, spacing: 6) {
                // Half the screen's width, two to a row.
                Thumbnail(url: shownPicture(video.id, video.picture, prefs.current, branding), corner: video.corner, radius: Corners.small, watchedId: video.id, points: 220)
                    .aspectRatio(16 / 9, contentMode: .fit)
                Text(shownTitle(video.id, video.title, prefs.current, branding)).font(Typeface.sans(13, weight: 600)).foregroundStyle(colors.text).lineLimit(2)
                Text(video.meta).font(TextStyle.caption).foregroundStyle(colors.muted).lineLimit(1)
            }
            .multilineTextAlignment(.leading)
            .frame(maxWidth: .infinity, alignment: .leading)
        }
        .buttonStyle(PressStyle(pressed: 0.97, onPress: { findStreams(video, models) }))
        .holdsMenu(for: video, open: $menuOpen)
        .findsBranding(video.id, on: prefs.current.dearrow, into: $branding)
    }
}

/// Videos laid out the way the person chose in Look & Feel: large cards, a list
/// of rows, or a grid. Every screen that lists videos uses this, so
/// one choice changes them all. `startIndex` carries the rise-in order on from
/// whatever sits above.
struct VideoFeed: View {
    @Environment(\.appearance) private var appearance
    let videos: [VideoData]
    var startIndex = 0
    var onOpen: (VideoData) -> Void = { _ in }

    var body: some View {
        let layout = appearance.cards
        VStack(alignment: .leading, spacing: layout == CardLayout.large ? 22 : 14) {
            if layout == CardLayout.list {
                ForEach(Array(videos.enumerated()), id: \.element.id) { index, video in
                    VideoRow(video: video) { onOpen(video) }.riseIn(startIndex + index)
                }
            } else if layout == CardLayout.grid {
                ForEach(Array(pairs.enumerated()), id: \.offset) { index, pair in
                    HStack(alignment: .top, spacing: 12) {
                        ForEach(pair) { video in VideoTile(video: video) { onOpen(video) } }
                        // A last row short of videos keeps the others' widths.
                        ForEach(0..<max(GridColumns.count - pair.count, 0), id: \.self) { _ in Color.clear.frame(maxWidth: .infinity) }
                    }
                    .riseIn(startIndex + index)
                }
            } else {
                ForEach(Array(videos.enumerated()), id: \.element.id) { index, video in
                    VideoCard(video: video) { onOpen(video) }.riseIn(startIndex + index)
                }
            }
        }
    }

    /// The videos in rows of the grid, as many across as chosen in Look & feel.
    private var pairs: [[VideoData]] {
        let columns = GridColumns.count
        return stride(from: 0, to: videos.count, by: columns).map { Array(videos[$0 ..< min($0 + columns, videos.count)]) }
    }
}

/// A channel in a list, with its picture, handle and size, and room for an action.
struct ChannelRow<Action: View>: View {
    @Environment(\.colors) private var colors
    let name: String
    let detail: String
    let picture: URL?
    @ViewBuilder var trailing: () -> Action

    var body: some View {
        HStack(spacing: 14) {
            ZStack {
                Initial(name: name)
                RemotePicture(url: picture, points: 56)
                    .clipShape(Circle())
            }
            .frame(width: 56, height: 56)
            VStack(alignment: .leading, spacing: 3) {
                Text(name).font(TextStyle.title).foregroundStyle(colors.text).lineLimit(1)
                Text(detail).font(TextStyle.caption).foregroundStyle(colors.muted).lineLimit(1)
            }
            Spacer(minLength: 0)
            trailing()
        }
        .padding(14)
        .background(colors.surface, in: RoundedRectangle(cornerRadius: Corners.card, style: .continuous))
    }
}

/// A playlist in a list: its picture with the number of videos on it.
struct PlaylistRow: View {
    @Environment(\.colors) private var colors
    let title: String
    let detail: String
    let picture: URL?
    let size: String?
    /// How wide its picture is: 120 for the person's own lists; otherwise as wide as the iPhone gives a list's pictures.
    var pictureWidth: CGFloat?

    var body: some View {
        HStack(alignment: .top, spacing: 12) {
            // Stacked, as lists are in the service's apps, with how many it holds in the corner.
            StackedThumbnail(url: picture, width: pictureWidth ?? ListPicture.width(), count: size)
            VStack(alignment: .leading, spacing: 5) {
                Text(title).font(Typeface.sans(14, weight: 600)).foregroundStyle(colors.text).lineLimit(2)
                Text(detail).font(TextStyle.caption).foregroundStyle(colors.muted).lineLimit(1)
            }
            .padding(.top, 2)
            Spacer(minLength: 0)
        }
    }
}

/// A circle with the first letter of a name, standing in until a picture arrives.
struct Initial: View {
    let name: String?
    /// The channel's own picture, which covers the letter once it has loaded.
    var picture: URL?

    var body: some View {
        Circle()
            .fill(nameColor(name))
            .overlay {
                Text(name.flatMap { $0.trimmingCharacters(in: .whitespaces).first.map { String($0).uppercased() } } ?? "")
                    .font(Typeface.display(15))
                    .foregroundStyle(Color(hex: 0x1A1A1C))
            }
            .overlay {
                if let picture { RemotePicture(url: picture, points: 48).clipShape(Circle()) }
            }
    }
}

/// The same colour the Android app picks for the same name: the plain sum of
/// its UTF-16 units decides.
func nameColor(_ name: String?) -> Color {
    let palette: [UInt32] = [0x9FD3C7, 0xC3B6F2, 0xF2C9A0, 0xB8D99A, 0xF2A7B8, 0xA7C7F2]
    let sum = (name ?? "").utf16.reduce(0) { $0 + Int($1) }
    return Color(hex: palette[sum % palette.count])
}
