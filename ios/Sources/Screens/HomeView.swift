import BlazixCore
import SwiftUI

/// The engine and the account, set up once for the whole app.
enum Services {
    static let accountStore = AccountStore()
    static let engine = Engine(account: accountStore)
}

/// The topic pages, in the order the chips and tiles show them.
let allTopics: [Topic] = [Topic.music, Topic.news, Topic.sports, Topic.live, Topic.learning, Topic.gaming, Topic.fashion]

/// Home: what to pick up again, then shelves made from what the person watched
/// and follows, and today's topic pages. The chips switch to one topic.
struct HomeView: View {
    @EnvironmentObject private var library: LibraryModel
    @EnvironmentObject private var account: AccountModel
    @Environment(\.colors) private var colors
    @Environment(\.open) private var open
    let onSearch: () -> Void

    @State private var topic: Topic?
    @State private var shelves: Loadable<[HomeShelf]> = .loading
    @State private var attempt = 0
    @State private var loadedKey: String?

    private var key: String { "\(topic?.title ?? "all")|\(attempt)|\(account.account != nil)" }

    var body: some View {
        ScrollView {
            LazyVStack(alignment: .leading, spacing: 18) {
                HStack {
                    Wordmark()
                    Spacer()
                    Button(action: onSearch) {
                        SwiftUI.Image(systemName: "magnifyingglass")
                            .font(.system(size: 20, weight: .medium))
                            .foregroundStyle(colors.text)
                            .frame(width: 44, height: 44)
                    }
                    .accessibilityLabel("Search")
                    Button { open(.account) } label: { Avatar(account: account.account, size: 32).frame(width: 44, height: 44) }
                        .accessibilityLabel("Account")
                }
                .padding(.top, 12)
                .riseIn(0)

                ScrollView(.horizontal, showsIndicators: false) {
                    HStack(spacing: 8) {
                        Chip(label: "All", selected: topic == nil) {
                            if topic == nil { attempt += 1 } else { topic = nil }
                        }
                        ForEach(allTopics, id: \.self) { each in
                            Chip(label: each.title, selected: topic == each) { topic = each }
                        }
                    }
                }
                .riseIn(1)

                if topic == nil && !library.state.unfinished.isEmpty {
                    ContinueRail(videos: Array(library.state.unfinished.prefix(12))).riseIn(2)
                }

                switch shelves {
                case .loading: FeedSkeleton()
                case .failed: ProblemView { attempt += 1 }
                case .ready(let list): ShelvesView(shelves: list)
                }
            }
            .padding(.horizontal, 20)
            .padding(.bottom, 32)
        }
        .background(colors.ground)
        .task(id: key) { await load() }
    }

    /// Built once per choice from the library as it is now, so liking a video doesn't reshuffle the page.
    private func load() async {
        guard loadedKey != key else { return }
        let asked = key
        shelves = .loading
        if let chosen = topic {
            let found = (try? await Services.engine.topics.get(topic: chosen)) ?? nil
            shelves = found.map { list in .ready(list.map { HomeShelf(reason: chosen.title, title: $0.title, items: $0.items) }) } ?? .failed
        } else {
            let found = (try? await Services.engine.home.build(library: library.state)) ?? []
            shelves = found.isEmpty ? .failed : .ready(found)
        }
        if case .ready = shelves { loadedKey = asked }
    }
}
