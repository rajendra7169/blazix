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

/// A video's chapters under its card, as the service's app shows them in its feed: one row with the
/// first chapter's small picture, its name and how many there are, which opens into the chapters'
/// pictures side by side.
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
        VStack(alignment: .leading, spacing: 8) {
            Button {
                withAnimation(.easeInOut(duration: 0.22)) { open.toggle() }
            } label: {
                // One row: a small picture of the first chapter, its name and how many there are, opening the rest.
                HStack(spacing: 10) {
                    Thumbnail(url: list[0].picture.flatMap { URL(string: $0) } ?? video.picture, radius: Corners.small)
                        .frame(width: Self.previewWidth, height: Self.previewWidth * 9 / 16)
                    VStack(alignment: .leading, spacing: 2) {
                        Text(list[0].title).font(TextStyle.label).foregroundStyle(colors.text).lineLimit(1)
                        Text("\(list.count) chapters").font(TextStyle.caption).foregroundStyle(colors.muted).lineLimit(1)
                    }
                    .frame(maxWidth: .infinity, alignment: .leading)
                    LineIcon(.down, size: 20)
                        .foregroundStyle(colors.muted)
                        .rotationEffect(.degrees(open ? 180 : 0))
                }
                .padding(6)
                .background(colors.surface, in: RoundedRectangle(cornerRadius: Corners.small, style: .continuous))
                .contentShape(Rectangle())
            }
            .buttonStyle(PressStyle(pressed: 0.98))
            .accessibilityLabel("\(list[0].title) · \(list.count) chapters")
            .accessibilityHint(open ? "Hide chapters" : "Show chapters")
            if open {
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
                .transition(.opacity.combined(with: .move(edge: .top)))
            }
        }
    }

    /// How wide the first chapter's picture is in the row.
    private static let previewWidth: CGFloat = 72

    /// Videos shorter than this rarely have chapters, so their pages aren't read for them.
    private static let minSeconds: Int64 = 240
}
