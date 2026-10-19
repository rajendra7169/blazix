import BlazixCore
import SwiftUI

/// Chapters already looked up, by video id; an empty list for a video that has none. Only a couple
/// of pages are read at a time, so a long feed doesn't crowd the connection.
@MainActor
final class ChapterCache: ObservableObject {
    static let shared = ChapterCache()

    @Published private(set) var known: [String: [Chapter]] = [:]
    private var reading = 0
    private var waiting: [CheckedContinuation<Void, Never>] = []

    /// The chapters of the video `id`, from its page the first time.
    func chapters(of id: String) async -> [Chapter]? {
        if let found = known[id] { return found }
        await take()
        defer { give() }
        if let found = known[id] { return found }
        if Task.isCancelled { return nil }
        guard let page = (try? await Services.engine.videoPage(id: id)) ?? nil else { return nil }
        known[id] = page.chapters
        return page.chapters
    }

    private func take() async {
        if reading < Self.atOnce {
            reading += 1
            return
        }
        await withCheckedContinuation { waiting.append($0) }
    }

    /// Hands the place to the next page waiting, or frees it.
    private func give() {
        if waiting.isEmpty {
            reading -= 1
        } else {
            waiting.removeFirst().resume()
        }
    }

    private static let atOnce = 2
}

/// Shows each video's chapters under its card, as Home does; nil elsewhere.
typealias ChapterPeekView = (VideoData) -> AnyView

private struct ChapterPeekKey: EnvironmentKey {
    static let defaultValue: ChapterPeekView? = nil
}

extension EnvironmentValues {
    /// Set where a feed shows each video's chapters under its card, as Home does.
    var chapterPeek: ChapterPeekView? {
        get { self[ChapterPeekKey.self] }
        set { self[ChapterPeekKey.self] = newValue }
    }
}

/// A video's chapters under its card, as the service's app shows them in its feed: the chapter strip,
/// which opens into the chapters' pictures side by side, each with its name.
/// A chapter tapped plays the video from there. Nothing shows for a video without chapters.
struct ChapterPeek: View {
    @ObservedObject private var cache = ChapterCache.shared
    @Environment(\.colors) private var colors
    let video: VideoData
    let onChapter: (Chapter) -> Void
    @State private var open = false

    var body: some View {
        if let item = video.item, !item.isShort, !item.isLive, (item.lengthSeconds?.int64Value ?? 0) >= Self.minSeconds {
            let list = cache.known[video.id] ?? []
            Group {
                if list.count >= 2 {
                    peek(list)
                } else {
                    Color.clear.frame(height: 0)
                }
            }
            .task(id: video.id) { _ = await cache.chapters(of: video.id) }
        }
    }

    private func peek(_ list: [Chapter]) -> some View {
        // No spacing of its own: the unrolled chapters bring their gap with them, so none is left when they roll up.
        VStack(alignment: .leading, spacing: 0) {
            ChapterStrip(chapters: list, fallback: video.picture, open: open) {
                withAnimation(.easeInOut(duration: 0.22)) { open.toggle() }
            }
            // The chapters unroll down from the strip, and roll back up into it.
            Unroll(open: open) {
                ScrollView(.horizontal, showsIndicators: false) {
                    LazyHStack(alignment: .top, spacing: 10) {
                        ForEach(Array(list.enumerated()), id: \.offset) { _, chapter in
                            Button { onChapter(chapter) } label: {
                                VStack(alignment: .leading, spacing: 4) {
                                    Thumbnail(
                                        url: chapter.picture.flatMap { URL(string: $0) } ?? video.picture,
                                        corner: durationText(chapter.startMs / 1000),
                                        radius: Corners.small
                                    )
                                    .frame(width: 150, height: 150 * 9 / 16)
                                    Text(chapter.title)
                                        .font(TextStyle.caption)
                                        .foregroundStyle(colors.text)
                                        .lineLimit(2)
                                        .multilineTextAlignment(.leading)
                                }
                                .frame(width: 150, alignment: .leading)
                            }
                            .buttonStyle(PressStyle(pressed: 0.97))
                        }
                    }
                    .padding(.trailing, Gutter)
                }
            }
        }
    }

    /// Videos shorter than this rarely have chapters, so their pages aren't read for them.
    private static let minSeconds: Int64 = 240
}

/// The row the service's app puts under a video with chapters: how many there are, then their small
/// pictures side by side, as many as fit, and the arrow that opens all of them. `current`, the chapter
/// playing on the video's page, is ringed.
struct ChapterStrip: View {
    @Environment(\.colors) private var colors
    let chapters: [Chapter]
    /// The video's own picture, for a chapter that has none.
    let fallback: URL?
    let open: Bool
    var current: Chapter? = nil
    let onToggle: () -> Void

    var body: some View {
        Button(action: onToggle) {
            HStack(spacing: 12) {
                Text("\(chapters.count) chapters").font(TextStyle.label).foregroundStyle(colors.text).lineLimit(1).fixedSize()
                // As many pictures as fit, the rest cut off at the edge; it doesn't scroll.
                Color.clear
                    .frame(maxWidth: .infinity)
                    .frame(height: Self.pictureWidth * 9 / 16)
                    .overlay(alignment: .leading) {
                        HStack(spacing: 6) {
                            ForEach(Array(chapters.prefix(Self.most).enumerated()), id: \.offset) { _, chapter in
                                Thumbnail(url: chapter.picture.flatMap { URL(string: $0) } ?? fallback, radius: 4)
                                    .frame(width: Self.pictureWidth, height: Self.pictureWidth * 9 / 16)
                                    .overlay {
                                        if let current, current.startMs == chapter.startMs {
                                            RoundedRectangle(cornerRadius: 4).strokeBorder(colors.accent, lineWidth: 2)
                                        }
                                    }
                            }
                        }
                        .fixedSize()
                    }
                    .clipped()
                LineIcon(.down, size: 22)
                    .foregroundStyle(colors.muted)
                    .rotationEffect(.degrees(open ? 180 : 0))
            }
            .padding(EdgeInsets(top: 8, leading: 14, bottom: 8, trailing: 8))
            .background(colors.surface, in: RoundedRectangle(cornerRadius: 14, style: .continuous))
            .contentShape(RoundedRectangle(cornerRadius: 14, style: .continuous))
        }
        .buttonStyle(PressStyle(pressed: 0.98))
        .accessibilityLabel("\(chapters.count) chapters")
        .accessibilityHint(open ? "Hide chapters" : "Show chapters")
    }

    /// How wide each chapter's picture is, and how many are drawn at most, more than a screen holds.
    private static let pictureWidth: CGFloat = 46
    private static let most = 20
}

/// Something that unrolls down from the top edge of its place as it opens, growing from nothing to its
/// full height with a fade, and rolls back up into it as it closes, as Android's chapters do.
struct Unroll<Content: View>: View {
    let open: Bool
    /// The room between what is above and the content, part of what unrolls.
    var gap: CGFloat = 8
    @ViewBuilder let content: () -> Content
    /// How tall the content is, measured while it is drawn.
    @State private var height: CGFloat = 0
    /// Drawn while open, and while it rolls up after closing.
    @State private var drawn = false

    init(open: Bool, gap: CGFloat = 8, @ViewBuilder content: @escaping () -> Content) {
        self.open = open
        self.gap = gap
        self.content = content
    }

    var body: some View {
        Group {
            if open || drawn {
                content()
                    .padding(.top, gap)
                    .fixedSize(horizontal: false, vertical: true)
                    .background(GeometryReader { box in
                        Color.clear
                            .onAppear { height = box.size.height }
                            .onChange(of: box.size.height) { _, now in height = now }
                    })
            }
        }
        .frame(height: open ? height : 0, alignment: .top)
        .clipped()
        .opacity(open && height > 0 ? 1 : 0)
        .animation(.timingCurve(0.4, 0, 0.2, 1, duration: open ? Self.unrollSeconds : Self.unrollSeconds * 0.75), value: open)
        .animation(.timingCurve(0.4, 0, 0.2, 1, duration: Self.unrollSeconds), value: height)
        .onChange(of: open, initial: true) { _, now in
            if now {
                drawn = true
            } else {
                Task { @MainActor in
                    try? await Task.sleep(for: .seconds(Self.unrollSeconds))
                    if !open { drawn = false }
                }
            }
        }
    }

    /// How long the chapters take to unroll, as on Android.
    private static var unrollSeconds: Double { 0.28 }
}
