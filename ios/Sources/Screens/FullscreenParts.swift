import BlazixCore
import SwiftUI

/// What the full-screen player shows beyond playing and seeking, as the service's app has it: the
/// title and channel along the top with autoplay, the video's own buttons along the bottom, and more
/// videos to go on to.
struct FullscreenExtras {
    let title: String
    let channel: String?
    let liked: Bool
    let disliked: Bool
    let saved: Bool
    let autoplay: Bool
    let onLike: () -> Void
    let onDislike: () -> Void
    let onComments: () -> Void
    let onSave: () -> Void
    let onShare: () -> Void
    let onMenu: () -> Void
    let onAutoplay: () -> Void
    /// Videos to go on to: the queue, then the related ones.
    let more: [VideoData]
    let onOpen: (VideoData) -> Void
    /// True when the comments button opens a broadcast's live chat instead.
    var liveChat = false
}

/// The full-screen controls: leave full screen, the title and channel, then autoplay, cast, captions
/// and settings along the top; previous, play and next in the middle; the time and "In this video"
/// over the bar, and under it the video's buttons in one pill with "More videos" and the next video's
/// picture on the right.
struct FullscreenControls: View {
    @Environment(\.appearance) private var appearance
    let position: Double
    let duration: Double
    let playing: Bool
    let loading: Bool
    let live: Bool
    /// For a broadcast that can be rewound, how far back it reaches, in seconds, `position` counted from there; 0 when it can't be.
    var liveWindow: Double = 0
    /// How far behind the live edge a rewound broadcast plays, in seconds.
    var behindLive: Double = 0
    /// Jumps a rewound broadcast back to its live edge.
    var onLive: () -> Void = {}
    let actions: PlayerActions
    let extras: FullscreenExtras
    var segments: [Segment] = []
    var chapters: [Chapter] = []
    var replays: [Float] = []
    var storyboard: Storyboard? = nil
    var buffered: Double = 0
    /// Frame by frame, while paused; nil hides it.
    var onStep: ((Int) -> Void)? = nil
    let onToggle: () -> Void
    let onSeek: (Double) -> Void
    let onMoreVideos: () -> Void
    let onChapters: () -> Void
    /// The room the buttons keep from the Dynamic Island and the home bar. The shade behind them still
    /// covers the whole screen, edge to edge, so no bright band is left down the sides or along the foot.
    var room = EdgeInsets()

    var body: some View {
        let minimal = appearance.player == PlayerStyle.minimal
        ZStack {
            Color.black.opacity(0.38)
            HStack(spacing: 40) {
                if !minimal, let previous = actions.onPrevious { RoundButton(.previous, label: "Previous", size: 52, action: previous) }
                PlayOrWait(loading: loading, playing: playing, size: 72, action: onToggle)
                if !minimal, let next = actions.onNext { RoundButton(.next, label: "Next video", size: 52, action: next) }
            }
            .padding(room)
            VStack(spacing: 0) {
                top
                Spacer(minLength: 0)
                overBar
                if live && liveWindow <= 0 {
                    Spacer().frame(height: 8)
                } else if live {
                    SeekBar(position: position, duration: liveWindow, playing: playing, style: appearance.seekBar, buffered: buffered, onSeek: onSeek)
                } else {
                    SeekBar(position: position, duration: duration, segments: segments, chapters: chapters, replays: replays, playing: playing,
                            style: appearance.seekBar, storyboard: storyboard, buffered: buffered, onSeek: onSeek)
                }
                underBar
            }
            .padding(.bottom, 8)
            .padding(room)
        }
    }

    private var top: some View {
        HStack(spacing: 0) {
            if let leave = actions.onFullscreen { FullscreenBare(glyph: .down, label: "Leave full screen", action: leave) }
            VStack(alignment: .leading, spacing: 1) {
                Text(extras.title).font(TextStyle.title).foregroundStyle(fullscreenInk).lineLimit(1)
                if let channel = extras.channel {
                    Text(channel).font(TextStyle.caption).foregroundStyle(fullscreenInk.opacity(0.75)).lineLimit(1)
                }
            }
            .padding(.leading, 8)
            .padding(.trailing, 12)
            .frame(maxWidth: .infinity, alignment: .leading)
            AutoplaySwitch(on: extras.autoplay, action: extras.onAutoplay)
            CastButton(tint: fullscreenInk)
            if let captions = actions.onCaptions {
                FullscreenBare(glyph: .captions, label: actions.captionsOn ? "Captions off" : "Captions on", on: actions.captionsOn, action: captions)
            }
            if let settings = actions.onSettings { FullscreenBare(glyph: .settings, label: "Settings", action: settings) }
        }
        .padding(EdgeInsets(top: 8, leading: 12, bottom: 0, trailing: 12))
    }

    private var overBar: some View {
        HStack(spacing: 8) {
            if live {
                // Rewound, how far behind the live edge it plays; LIVE turns grey, and a tap goes back to the edge.
                if behindLive > liveEdgeSlack { FullscreenChip(words: "-\(durationText(Int64(behindLive)))") }
                LivePill(behind: behindLive > liveEdgeSlack, onTap: liveWindow > 0 ? onLive : nil)
            } else {
                FullscreenChip(words: duration > 0 ? "\(durationText(Int64(position))) / \(durationText(Int64(duration)))" : durationText(Int64(position)))
            }
            if !chapters.isEmpty {
                let now = chapters.last { Double($0.startMs) / 1000 <= position }?.title
                FullscreenChip(words: "\(now ?? "In this video")  ›", action: onChapters)
                    .frame(maxWidth: 320, alignment: .leading)
            }
            Spacer(minLength: 0)
            if let onStep { FramePill(onStep: onStep) }
            if let leave = actions.onFullscreen {
                Button(action: leave) {
                    LineIcon(.exitFullscreen, size: 22)
                        .foregroundStyle(fullscreenInk)
                        .frame(width: 44, height: 44)
                        .background(Color.black.opacity(0.45), in: Circle())
                }
                .buttonStyle(.plain)
                .accessibilityLabel("Leave full screen")
            }
        }
        .padding(.horizontal, 16)
    }

    private var underBar: some View {
        HStack(spacing: 0) {
            HStack(spacing: 0) {
                FullscreenBare(glyph: extras.liked ? .thumbUpFilled : .thumbUp, label: extras.liked ? "Liked" : "Like", on: extras.liked, action: extras.onLike)
                FullscreenBare(glyph: extras.disliked ? .thumbDownFilled : .thumbDown, label: extras.disliked ? "Disliked" : "Dislike", on: extras.disliked, action: extras.onDislike)
                FullscreenBare(glyph: .comment, label: extras.liveChat ? "Live chat" : "Comments", action: extras.onComments)
                FullscreenBare(glyph: extras.saved ? .saveFilled : .save, label: "Save", on: extras.saved, action: extras.onSave)
                FullscreenBare(glyph: .share, label: "Share", action: extras.onShare)
                FullscreenBare(glyph: .dots, label: "More", action: extras.onMenu)
            }
            .padding(.horizontal, 6)
            .background(Color.black.opacity(0.5), in: Capsule())
            Spacer(minLength: 0)
            if let next = extras.more.first {
                Button(action: onMoreVideos) {
                    HStack(spacing: 12) {
                        Text("More videos").font(TextStyle.label).foregroundStyle(fullscreenInk)
                        Thumbnail(url: next.picture, radius: 8).frame(width: 64, height: 36)
                    }
                    .padding(EdgeInsets(top: 6, leading: 16, bottom: 6, trailing: 6))
                    .background(Color.black.opacity(0.5), in: Capsule())
                }
                .buttonStyle(PressStyle())
            }
        }
        .padding(.horizontal, 16)
    }
}

/// More videos, risen from the foot of the full-screen player over a shade, as the service's app does
/// on a swipe up: one row of cards to go on to, without leaving full screen.
struct MoreVideosPanel: View {
    let more: [VideoData]
    let onOpen: (VideoData) -> Void
    let onClose: () -> Void
    /// The room the row keeps from the Dynamic Island and the home bar; its shade still reaches every edge.
    var room = EdgeInsets()

    var body: some View {
        let card = Self.cardWidth
        VStack(spacing: 0) {
            Spacer(minLength: 0)
            VStack(alignment: .leading, spacing: 10) {
                HStack(spacing: 0) {
                    Text("More videos").font(TextStyle.title).foregroundStyle(fullscreenInk)
                        .frame(maxWidth: .infinity, alignment: .leading)
                    FullscreenBare(glyph: .close, label: "Close", action: onClose)
                }
                .padding(.leading, 24)
                .padding(.trailing, 12)
                ScrollView(.horizontal, showsIndicators: false) {
                    HStack(alignment: .top, spacing: 14) {
                        ForEach(more) { video in
                            Button { onOpen(video) } label: {
                                VStack(alignment: .leading, spacing: 6) {
                                    Thumbnail(url: video.picture, corner: video.corner, radius: Corners.small)
                                        .frame(width: card, height: card * 9 / 16)
                                    Text(video.title).font(TextStyle.label).foregroundStyle(fullscreenInk).lineLimit(2)
                                        .multilineTextAlignment(.leading)
                                    let line = [video.channel, Focus.countsHidden ? nil : video.item?.viewsText.map(viewsWords)].compactMap { $0 }.filter { !$0.isEmpty }.joined(separator: " · ")
                                    if !line.isEmpty {
                                        Text(line).font(TextStyle.caption).foregroundStyle(fullscreenInk.opacity(0.7)).lineLimit(1)
                                    }
                                }
                                .frame(width: card, alignment: .leading)
                            }
                            .buttonStyle(PressStyle(pressed: 0.97))
                        }
                    }
                    .padding(.horizontal, 24)
                }
                // Only as tall as its cards: a sideways list takes all the height it is offered, which held the
                // row up at the top of the screen, with the empty rest of the list under it.
                .fixedSize(horizontal: false, vertical: true)
            }
            .padding(.top, 28)
            .padding(.bottom, 12)
            .padding(EdgeInsets(top: 0, leading: room.leading, bottom: room.bottom, trailing: room.trailing))
            .background(LinearGradient(colors: [.clear, Color.black.opacity(0.92)], startPoint: .top, endPoint: .bottom))
        }
        .padding(.top, room.top)
    }

    /// A card's width: two fifths of the screen's height, so the row stays low across the foot of the picture
    /// as the service's app has it, rather than filling most of a phone held sideways.
    @MainActor private static var cardWidth: CGFloat {
        let bounds = UIScreen.main.bounds
        return min(240, max(150, (min(bounds.width, bounds.height) * 0.4).rounded()))
    }
}

/// "In this video": the video's chapters down the right of the full-screen player, each a tap away.
struct ChaptersPanel: View {
    @Environment(\.colors) private var colors
    let chapters: [Chapter]
    let position: Double
    /// The video's picture, for a chapter that has none.
    let fallback: URL?
    let onSeek: (Double) -> Void
    let onClose: () -> Void
    /// The room the list keeps from the Dynamic Island and the home bar; its dark side still reaches the edges.
    var room = EdgeInsets()

    var body: some View {
        let current = chapters.last { Double($0.startMs) / 1000 <= position }
        HStack(spacing: 0) {
            Spacer(minLength: 0)
            VStack(alignment: .leading, spacing: 0) {
                HStack(spacing: 0) {
                    Text("In this video").font(TextStyle.title).foregroundStyle(fullscreenInk)
                        .frame(maxWidth: .infinity, alignment: .leading)
                    FullscreenBare(glyph: .close, label: "Close", action: onClose)
                }
                .padding(.leading, 20)
                .padding(.trailing, 8)
                ScrollView {
                    LazyVStack(spacing: 0) {
                        ForEach(Array(chapters.enumerated()), id: \.offset) { _, chapter in
                            let here = current?.startMs == chapter.startMs
                            Button { onSeek(Double(chapter.startMs) / 1000) } label: {
                                HStack(spacing: 12) {
                                    Thumbnail(url: chapter.picture.flatMap { URL(string: $0) } ?? fallback, radius: Corners.small)
                                        .frame(width: 112, height: 112 * 9 / 16)
                                    VStack(alignment: .leading, spacing: 2) {
                                        Text(chapter.title).font(TextStyle.label).foregroundStyle(fullscreenInk).lineLimit(2)
                                            .multilineTextAlignment(.leading)
                                        Text(durationText(chapter.startMs / 1000)).font(TextStyle.caption).foregroundStyle(colors.accent)
                                    }
                                    .frame(maxWidth: .infinity, alignment: .leading)
                                }
                                .padding(.horizontal, 16)
                                .padding(.vertical, 8)
                                .background(here ? fullscreenInk.opacity(0.12) : .clear)
                                .contentShape(Rectangle())
                            }
                            .buttonStyle(.plain)
                        }
                    }
                    .padding(.bottom, 16)
                }
            }
            .padding(.top, 12)
            .frame(width: Self.width)
            .padding(EdgeInsets(top: room.top, leading: 0, bottom: room.bottom, trailing: room.trailing))
            .frame(maxHeight: .infinity)
            .background(Color.black.opacity(0.88))
        }
    }

    private static let width: CGFloat = 360
}

/// A small dark pill of words over the picture, such as the time or the chapter.
private struct FullscreenChip: View {
    let words: String
    var action: (() -> Void)? = nil

    var body: some View {
        let label = Text(words)
            .font(Typeface.sans(13, weight: 600))
            .foregroundStyle(fullscreenInk)
            .lineLimit(1)
            .padding(.horizontal, 12)
            .padding(.vertical, 7)
            .background(Color.black.opacity(0.5), in: Capsule())
        if let action {
            Button(action: action) { label }.buttonStyle(PressStyle())
        } else {
            label
        }
    }
}

/// Autoplay on or off, as a small switch with play or pause on its knob.
private struct AutoplaySwitch: View {
    @Environment(\.colors) private var colors
    let on: Bool
    let action: () -> Void

    var body: some View {
        Button(action: action) {
            ZStack(alignment: .leading) {
                Capsule().fill(on ? colors.accent.opacity(0.6) : fullscreenInk.opacity(0.3))
                Circle()
                    .fill(fullscreenInk)
                    .frame(width: 20, height: 20)
                    .overlay { LineIcon(on ? .play : .pause, size: 12).foregroundStyle(.black) }
                    .offset(x: on ? 22 : 2)
            }
            .frame(width: 44, height: 24)
            .padding(.horizontal, 6)
            .frame(height: 44)
            .contentShape(Rectangle())
            .animation(.easeOut(duration: 0.2), value: on)
        }
        .buttonStyle(.plain)
        .accessibilityLabel(on ? "Autoplay is on" : "Autoplay is off")
    }
}

/// A bare white icon on the picture, warm when on.
struct FullscreenBare: View {
    @Environment(\.colors) private var colors
    let glyph: Glyph
    let label: String
    var on = false
    let action: () -> Void

    var body: some View {
        Button(action: action) {
            LineIcon(glyph, size: 22)
                .foregroundStyle(on ? colors.accent : fullscreenInk)
                .frame(width: 44, height: 44)
                .contentShape(Circle())
        }
        .buttonStyle(.plain)
        .accessibilityLabel(label)
    }
}

/// The white of words and icons over the full-screen picture.
private let fullscreenInk = Color(hex: 0xF7F4EF)
