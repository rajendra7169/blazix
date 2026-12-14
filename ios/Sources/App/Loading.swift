import BlazixCore
import SwiftUI

/// Notes a screen's load that came back with nothing, for the problem report. Some loads answer nothing
/// on purpose and at once; one that waited on the network first is a real failure.
func noteEmpty(_ name: String, since started: Date) {
    let ms = Int(Date().timeIntervalSince(started) * 1000)
    if ms >= realLoadMs {
        Diagnostics.shared.warn(area: "screen", text: "\(name) couldn't load (nothing after \(ms) ms)")
    } else {
        Diagnostics.shared.info(area: "screen", text: "\(name): nothing to show")
    }
}

/// A load that took this long reached the network.
private let realLoadMs = 300

/// Where a load is: still going, done with a value, or failed.
enum Loadable<Value> {
    case loading
    case ready(Value)
    case failed

    var value: Value? {
        if case .ready(let value) = self { return value }
        return nil
    }
}

/// A list that loads one page at a time as the person scrolls.
@MainActor
final class PagedModel: ObservableObject {
    @Published private(set) var items: [any Item] = []
    /// True from the start: a list is loading until its first page has come, so the
    /// view that starts it always has something to show, and so always starts it.
    @Published private(set) var loading = true
    @Published private(set) var failed = false
    private var next: String?
    private var started = false
    /// How many pages have been read, so a list's foot asks for the next even when one brought nothing new to show.
    @Published private(set) var pagesRead = 0
    /// Pages in a row that brought nothing new; past a few, the list is taken to have ended.
    private var quietPages = 0
    private let first: () async -> Page?
    private let more: (String) async -> Page?
    /// The screen's name for the list, for the problem report when it couldn't load.
    private let name: String

    var hasMore: Bool { next != nil }

    private static let quietPagesMost = 3

    init(name: String = "list", first: @escaping () async -> Page?, more: @escaping (String) async -> Page?) {
        self.name = name
        self.first = first
        self.more = more
    }

    func start() async {
        guard !started else { return }
        started = true
        await load(nil, first)
    }

    /// Starts from a page already loaded, such as the related videos on a video's page.
    func seed(_ page: Page) {
        guard !started else { return }
        started = true
        items = page.items
        next = page.next
        loading = false
        PicturesAhead.fetch(page.items)
    }

    func loadMore() async {
        guard let key = next, !loading else { return }
        await load(key) { await self.more(key) }
    }

    /// Takes the video `videoId` out of the list as shown, as when it was taken out of the playlist: it and
    /// where it was, for `putBack`, or nil when it isn't there.
    func take(videoId: String) -> (item: any Item, at: Int)? {
        guard let at = items.firstIndex(where: { ($0 as? ItemVideo).map { "\($0.id)" } == videoId }) else { return nil }
        return (items.remove(at: at), at)
    }

    /// Puts `item` back where `take` found it, as when taking it out didn't go through.
    func putBack(_ item: any Item, at: Int) {
        items.insert(item, at: min(at, items.count))
    }

    func retry() async {
        if items.isEmpty {
            started = false
            await start()
        } else {
            await loadMore()
        }
    }

    private func load(_ key: String? = nil, _ fetch: () async -> Page?) async {
        loading = true
        failed = false
        defer {
            loading = false
            pagesRead += 1
        }
        let started = Date()
        guard let page = await fetch() else {
            failed = true
            noteEmpty(name, since: started)
            return
        }
        let known = Set(items.map { $0.key })
        let fresh = page.items.filter { !known.contains($0.key) }
        items += fresh
        // A page of nothing new, as a channel's list sometimes sends, is followed by the next, a few at most, and never
        // the same one again: without that the loading mark ran at the list's foot for good.
        quietPages = fresh.isEmpty ? quietPages + 1 : 0
        next = page.next.flatMap { $0 != key && quietPages < Self.quietPagesMost ? $0 : nil }
        // The new page's pictures are fetched ahead, so they are there by the time its cards are reached.
        PicturesAhead.fetch(fresh)
    }
}

/// A paged list's items as a feed, then a footer that fetches the next page
/// whenever it comes into view, a shimmer while the first page loads, and a
/// retry when a page fails.
struct PagedFeed<Empty: View>: View {
    @ObservedObject var model: PagedModel
    /// Whether short videos stay in among the others.
    var withShorts = true
    /// Whether short videos side by side always keep to one line to swipe through.
    var oneLineOfShorts = false
    /// What the items are put in order by before they show.
    var arrange: ([any Item]) -> [any Item] = { $0 }
    @ViewBuilder var empty: () -> Empty

    var body: some View {
        FeedView(items: arrange(model.items), withShorts: withShorts, oneLineOfShorts: oneLineOfShorts)
        Group {
            if model.failed {
                ProblemView { Task { await model.retry() } }
            } else if model.loading && model.items.isEmpty {
                FeedSkeleton()
            } else if model.hasMore || model.loading {
                MoreLoader()
            } else if model.items.isEmpty {
                empty()
            }
        }
        .task { await model.start() }
        .task(id: model.pagesRead) {
            if model.hasMore && !model.failed { await model.loadMore() }
        }
    }
}

extension PagedFeed where Empty == EmptyView {
    init(model: PagedModel, withShorts: Bool = true) {
        self.init(model: model, withShorts: withShorts) { EmptyView() }
    }
}

/// A shimmering stand-in for a feed while it loads, shaped like the cards that will arrive
/// in the chosen layout: large pictures from edge to edge, list rows, or a grid.
struct FeedSkeleton: View {
    @Environment(\.appearance) private var appearance
    var count = 3

    var body: some View {
        switch appearance.cards {
        case CardLayout.list:
            VStack(alignment: .leading, spacing: 14) {
                ForEach(0..<(count * 2), id: \.self) { _ in
                    HStack(alignment: .top, spacing: 12) {
                        Shimmer().frame(width: 160, height: 90).clipShape(RoundedRectangle(cornerRadius: Corners.small, style: .continuous))
                        VStack(alignment: .leading, spacing: 8) {
                            Shimmer().frame(height: 14).clipShape(Capsule())
                            Shimmer().frame(width: 100, height: 12).clipShape(Capsule())
                        }
                        .padding(.top, 2)
                    }
                }
            }
        case CardLayout.grid:
            VStack(alignment: .leading, spacing: 18) {
                ForEach(0..<count, id: \.self) { _ in
                    HStack(spacing: 12) {
                        ForEach(0..<2, id: \.self) { _ in
                            VStack(alignment: .leading, spacing: 8) {
                                Shimmer().aspectRatio(16 / 9, contentMode: .fit).clipShape(RoundedRectangle(cornerRadius: Corners.small, style: .continuous))
                                GeometryReader { box in
                                    VStack(alignment: .leading, spacing: 6) {
                                        Shimmer().frame(width: box.size.width * 0.9, height: 12).clipShape(Capsule())
                                        Shimmer().frame(width: box.size.width * 0.6, height: 12).clipShape(Capsule())
                                    }
                                }
                                .frame(height: 30)
                            }
                        }
                    }
                }
            }
        default:
            VStack(alignment: .leading, spacing: 22) {
                ForEach(0..<count, id: \.self) { _ in
                    VStack(alignment: .leading, spacing: 10) {
                        // As wide as the screen, like the cards themselves, with the words kept in from the edges.
                        Shimmer().aspectRatio(16 / 9, contentMode: .fit).padding(.horizontal, -Gutter)
                        HStack(spacing: 12) {
                            Shimmer().frame(width: 36, height: 36).clipShape(Circle())
                            VStack(alignment: .leading, spacing: 8) {
                                Shimmer().frame(height: 14).clipShape(Capsule())
                                Shimmer().frame(width: 140, height: 12).clipShape(Capsule())
                            }
                        }
                    }
                }
            }
        }
    }
}

/// The shape of `rows` videos in a list, picture on the left and words on the right, while they load.
struct RowsSkeleton: View {
    var rows = 3

    var body: some View {
        VStack(alignment: .leading, spacing: 14) {
            ForEach(0..<rows, id: \.self) { _ in
                HStack(alignment: .top, spacing: 12) {
                    Shimmer().frame(width: 160, height: 90).clipShape(RoundedRectangle(cornerRadius: Corners.small, style: .continuous))
                    VStack(alignment: .leading, spacing: 8) {
                        Shimmer().frame(height: 14).clipShape(Capsule())
                        Shimmer().frame(width: 100, height: 12).clipShape(Capsule())
                    }
                    .padding(.top, 2)
                }
            }
        }
    }
}

/// A friendly empty screen: what would be here, and how it gets filled.
struct EmptyStateView: View {
    @Environment(\.colors) private var colors
    let glyph: Glyph
    let title: String
    let help: String
    /// A button under the words, such as the way to turn something on, as on Android.
    var actionLabel: String? = nil
    var action: (() -> Void)? = nil

    var body: some View {
        VStack(spacing: 10) {
            LineIcon(glyph, size: 30)
                .foregroundStyle(colors.accent)
                .frame(width: 64, height: 64)
                .background(colors.accent.opacity(0.14), in: Circle())
            Text(title).font(TextStyle.heading).foregroundStyle(colors.text).multilineTextAlignment(.center)
            Text(help).font(TextStyle.caption).foregroundStyle(colors.muted).multilineTextAlignment(.center)
            if let actionLabel, let action {
                PrimaryButton(label: actionLabel, action: action).padding(.top, 6)
            }
        }
        .frame(maxWidth: .infinity)
        .padding(.horizontal, 32)
        .padding(.vertical, 48)
    }
}

/// Shown when something could not be loaded, with a way to try again, and the
/// reason underneath for whoever asks with Details.
struct ProblemView: View {
    @Environment(\.colors) private var colors
    var message = "Couldn't load this. Check the connection and try again."
    let retry: () -> Void
    @State private var details = false
    @State private var reason = Trouble.shared.last

    var body: some View {
        VStack(spacing: 14) {
            Text(message).font(TextStyle.body).foregroundStyle(colors.text).multilineTextAlignment(.center)
            PrimaryButton(label: "Try again", action: retry)
            if let reason {
                if details {
                    Text(reason).font(TextStyle.caption).foregroundStyle(colors.faint).multilineTextAlignment(.center).textSelection(.enabled)
                } else {
                    Button("Details") { details = true }
                        .font(TextStyle.caption)
                        .foregroundStyle(colors.muted)
                }
            }
        }
        .frame(maxWidth: .infinity)
        .padding(32)
    }
}
