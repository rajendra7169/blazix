import BlazixCore
import SwiftUI

/// Explore: one search field at the top. Before searching it shows the topic
/// pages and recent searches; while typing, suggestions; after, the results,
/// which the chips narrow to one kind.
struct ExploreView: View {
    @EnvironmentObject private var library: LibraryModel
    @Environment(\.colors) private var colors
    @State private var text = ""
    @State private var query: String?
    @State private var filter = SearchFilter.all
    @State private var suggestions: [String] = []
    @FocusState private var typing: Bool
    @StateObject private var voice = VoiceSearch()

    var body: some View {
        VStack(spacing: 0) {
            HStack(spacing: 10) {
                SwiftUI.Image(systemName: "magnifyingglass").foregroundStyle(colors.muted)
                TextField("", text: $text, prompt: Text("Search videos, channels, playlists").foregroundStyle(colors.faint))
                    .font(TextStyle.body)
                    .foregroundStyle(colors.text)
                    .focused($typing)
                    .submitLabel(.search)
                    .textInputAutocapitalization(.never)
                    .autocorrectionDisabled()
                    .onSubmit { search(text) }
                if !text.isEmpty {
                    Button {
                        text = ""
                        query = nil
                    } label: {
                        SwiftUI.Image(systemName: "xmark").foregroundStyle(colors.muted).frame(width: 40, height: 40)
                    }
                    .accessibilityLabel("Clear")
                } else {
                    Button {
                        if voice.listening { voice.stop() } else { voice.start { said in search(said) } }
                    } label: {
                        SwiftUI.Image(systemName: voice.listening ? "waveform" : "mic")
                            .foregroundStyle(voice.listening ? colors.accent : colors.muted)
                            .frame(width: 40, height: 40)
                    }
                    .accessibilityLabel(voice.listening ? "Stop listening" : "Search by voice")
                }
            }
            .padding(.leading, 16)
            .padding(.trailing, 4)
            .frame(height: 52)
            .background(colors.surface, in: Capsule())
            .padding(EdgeInsets(top: 12, leading: 20, bottom: 8, trailing: 20))

            if voice.listening {
                VStack(spacing: 12) {
                    SwiftUI.Image(systemName: "waveform").font(.system(size: 40)).foregroundStyle(colors.accent)
                    Text(voice.heard.isEmpty ? "Listening…" : voice.heard).font(TextStyle.heading).foregroundStyle(colors.text).multilineTextAlignment(.center)
                }
                .frame(maxWidth: .infinity, maxHeight: .infinity)
                .padding(32)
            } else if typing && text.trimmingCharacters(in: .whitespaces) != query {
                suggestionList
            } else if let query {
                ResultsView(query: query, filter: $filter).id("\(query)|\(filter.name)")
            } else {
                BrowseView(recent: library.state.searches, pick: search)
            }
        }
        .background(colors.ground)
        .task(id: text) {
            try? await Task.sleep(for: .milliseconds(150))
            guard !Task.isCancelled else { return }
            suggestions = (try? await Services.engine.suggestions.of(typed: text)) ?? []
        }
    }

    private var suggestionList: some View {
        let mine = library.state.searches.filter { $0.lowercased().hasPrefix(text.trimmingCharacters(in: .whitespaces).lowercased()) }.prefix(5)
        return ScrollView {
            LazyVStack(spacing: 0) {
                ForEach(Array(mine), id: \.self) { words in
                    suggestionRow("clock.arrow.circlepath", words) { library.store.forgetSearch(query: words) }
                }
                ForEach(suggestions.filter { !mine.contains($0) }, id: \.self) { words in
                    suggestionRow("magnifyingglass", words, forget: nil)
                }
            }
        }
    }

    private func suggestionRow(_ symbol: String, _ words: String, forget: (() -> Void)?) -> some View {
        HStack(spacing: 16) {
            SwiftUI.Image(systemName: symbol).foregroundStyle(colors.muted).frame(width: 20)
            Text(words).font(TextStyle.body).foregroundStyle(colors.text).lineLimit(1)
            Spacer(minLength: 0)
            if let forget {
                Button(action: forget) {
                    SwiftUI.Image(systemName: "xmark").foregroundStyle(colors.faint).frame(width: 40, height: 40)
                }
                .accessibilityLabel("Forget this search")
            }
        }
        .padding(.leading, 24)
        .padding(.trailing, 12)
        .frame(height: 52)
        .contentShape(Rectangle())
        .onTapGesture { search(words) }
    }

    private func search(_ words: String) {
        let trimmed = words.trimmingCharacters(in: .whitespaces)
        guard !trimmed.isEmpty else { return }
        text = trimmed
        query = trimmed
        typing = false
        library.store.searched(query: trimmed)
    }
}

private let filters: [(SearchFilter, String)] = [
    (SearchFilter.all, "All"),
    (SearchFilter.videos, "Videos"),
    (SearchFilter.shorts, "Shorts"),
    (SearchFilter.channels, "Channels"),
    (SearchFilter.playlists, "Playlists"),
]

/// Search results, page after page, narrowed by the chips.
private struct ResultsView: View {
    @Binding var filter: SearchFilter
    @StateObject private var results: PagedModel

    init(query: String, filter: Binding<SearchFilter>) {
        _filter = filter
        let kind = filter.wrappedValue
        _results = StateObject(wrappedValue: PagedModel(
            first: { (try? await Services.engine.search.first(query: query, filter: kind)) ?? nil },
            more: { next in (try? await Services.engine.search.more(next: next)) ?? nil }
        ))
    }

    var body: some View {
        ScrollView {
            LazyVStack(alignment: .leading, spacing: 16) {
                ScrollView(.horizontal, showsIndicators: false) {
                    HStack(spacing: 8) {
                        ForEach(filters, id: \.1) { kind, label in
                            Chip(label: label, selected: filter == kind) { filter = kind }
                        }
                    }
                }
                PagedFeed(model: results) {
                    EmptyStateView(symbol: "magnifyingglass", title: "Nothing found", help: "Try other words, or fewer of them.")
                }
            }
            .padding(.horizontal, 20)
            .padding(.bottom, 32)
        }
        .scrollDismissesKeyboard(.immediately)
    }
}

/// Before searching: recent searches and the topic pages as tiles.
private struct BrowseView: View {
    @Environment(\.open) private var open
    let recent: [String]
    let pick: (String) -> Void

    var body: some View {
        ScrollView {
            LazyVStack(alignment: .leading, spacing: 14) {
                if !recent.isEmpty {
                    SectionHeader(title: "Recent searches").padding(.top, 8)
                    ScrollView(.horizontal, showsIndicators: false) {
                        HStack(spacing: 8) {
                            ForEach(Array(recent.prefix(10)), id: \.self) { words in
                                Chip(label: words, selected: false) { pick(words) }
                            }
                        }
                    }
                }
                SectionHeader(title: "Browse").padding(.top, 8)
                ForEach(Array(stride(from: 0, to: allTopics.count, by: 2)), id: \.self) { start in
                    HStack(spacing: 12) {
                        ForEach(allTopics[start ..< min(start + 2, allTopics.count)], id: \.self) { topic in
                            TopicTile(topic: topic) { open(.topic(topic)) }
                        }
                        if start + 1 >= allTopics.count { Color.clear.frame(maxWidth: .infinity) }
                    }
                    .riseIn(start / 2)
                }
            }
            .padding(.horizontal, 20)
            .padding(.bottom, 32)
        }
    }
}

/// A topic as a card: its colour, its name, and three of today's videos fanned
/// out at the top, from small pictures.
private struct TopicTile: View {
    let topic: Topic
    let action: () -> Void
    @State private var pictures: [URL] = []

    var body: some View {
        let tone = nameColor(topic.title)
        Button(action: action) {
            ZStack(alignment: .bottomLeading) {
                LinearGradient(colors: [tone, tone.opacity(0.5)], startPoint: .topLeading, endPoint: .bottomTrailing)
                ZStack {
                    ForEach(Array(pictures.prefix(3).enumerated()), id: \.offset) { index, url in
                        let fan: [(CGFloat, Double)] = [(-16, -9), (16, 9), (0, 0)]
                        AsyncImage(url: url) { image in image.resizable().scaledToFill() } placeholder: { Color.clear }
                            .frame(width: 80, height: 45)
                            .clipShape(RoundedRectangle(cornerRadius: 8, style: .continuous))
                            .rotationEffect(.degrees(fan[index].1))
                            .offset(x: fan[index].0)
                    }
                }
                .frame(width: 112, height: 64)
                .frame(maxWidth: .infinity, maxHeight: .infinity, alignment: .topTrailing)
                .padding(.top, 16)
                .padding(.trailing, 14)
                Text(topic.title)
                    .font(TextStyle.title)
                    // The tiles are pale in light and dark mode alike, so their words are dark ink.
                    .foregroundStyle(Color(hex: 0x1A1A1C))
                    .padding(14)
            }
            .frame(maxWidth: .infinity)
            .frame(height: 132)
            .clipShape(RoundedRectangle(cornerRadius: Corners.card, style: .continuous))
        }
        .buttonStyle(PressStyle())
        .task {
            guard pictures.isEmpty, let shelves = (try? await Services.engine.topics.get(topic: topic)) ?? nil else { return }
            pictures = shelves.flatMap { $0.items }.compactMap { $0 as? ItemVideo }.filter { !$0.isShort }.prefix(3)
                .compactMap { URL(string: "https://i.ytimg.com/vi/\($0.id)/mqdefault.jpg") }
        }
    }
}
