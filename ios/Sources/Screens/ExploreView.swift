import BlazixCore
import SwiftUI

/// Explore: one search field at the top. Before searching it shows the topic
/// pages and recent searches; while typing, suggestions; after, the results,
/// which the chips narrow to one kind.
struct ExploreView: View {
    @EnvironmentObject private var library: LibraryModel
    @EnvironmentObject private var sheet: PlayerSheetModel
    @Environment(\.open) private var open
    @Environment(\.colors) private var colors
    @State private var text = ""
    @State private var query: String?
    @State private var options = SearchOptions(kind: .all, sort: .relevance, uploaded: .anytime, length: .anylength, features: [])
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
                ResultsView(query: query, options: $options).id("\(query)|\(options)")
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
        // A pasted link opens what it links to, instead of searching for its letters.
        if trimmed.hasPrefix("http"), open.link(trimmed, sheet: sheet) {
            text = ""
            typing = false
            return
        }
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

/// Search results, page after page, narrowed by the chips and the filters sheet.
private struct ResultsView: View {
    @Environment(\.colors) private var colors
    @Binding var options: SearchOptions
    @StateObject private var results: PagedModel
    @State private var narrowing = false

    init(query: String, options: Binding<SearchOptions>) {
        _options = options
        let asked = options.wrappedValue
        _results = StateObject(wrappedValue: PagedModel(
            first: { (try? await Services.engine.search.first(query: query, options: asked)) ?? nil },
            more: { next in (try? await Services.engine.search.more(next: next)) ?? nil }
        ))
    }

    var body: some View {
        ScrollView {
            LazyVStack(alignment: .leading, spacing: 16) {
                ScrollView(.horizontal, showsIndicators: false) {
                    HStack(spacing: 8) {
                        let count = Int(options.narrowedBy)
                        Button { narrowing = true } label: {
                            HStack(spacing: 6) {
                                SwiftUI.Image(systemName: "slider.horizontal.3").font(.system(size: 14, weight: .semibold))
                                Text(count > 0 ? "Filters · \(count)" : "Filters").font(TextStyle.label)
                            }
                            .foregroundStyle(count > 0 ? colors.ground : colors.text)
                            .padding(.horizontal, 14)
                            .frame(height: 40)
                            .background(count > 0 ? colors.text : colors.surface, in: Capsule())
                            .overlay(Capsule().stroke(count > 0 ? colors.text : colors.line, lineWidth: 1))
                        }
                        .buttonStyle(PressStyle())
                        ForEach(filters, id: \.1) { kind, label in
                            Chip(label: label, selected: options.kind == kind) { options = options.withKind(kind: kind) }
                        }
                    }
                }
                PagedFeed(model: results) {
                    EmptyStateView(symbol: "magnifyingglass", title: "Nothing found", help: "Try other words, fewer of them, or fewer filters.")
                }
            }
            .padding(.horizontal, 20)
            .padding(.bottom, 32)
        }
        .scrollDismissesKeyboard(.immediately)
        .sheet(isPresented: $narrowing) { FiltersSheet(options: options) { options = $0 } }
    }
}

/// Narrows a search by order, how recent, how long and what the videos must
/// have. The choices are tried out here and only searched for on Show results.
private struct FiltersSheet: View {
    @Environment(\.colors) private var colors
    @Environment(\.dismiss) private var dismiss
    @State private var draft: SearchOptions
    let apply: (SearchOptions) -> Void

    init(options: SearchOptions, apply: @escaping (SearchOptions) -> Void) {
        _draft = State(initialValue: options)
        self.apply = apply
    }

    var body: some View {
        ScrollView {
            VStack(alignment: .leading, spacing: 14) {
                Text("Filters").font(TextStyle.heading).foregroundStyle(colors.text)
                section("Sort by") {
                    ForEach(sorts, id: \.1) { each, label in Chip(label: label, selected: draft.sort == each) { draft = draft.withSort(sort: each) } }
                }
                section("Uploaded") {
                    ForEach(uploaded, id: \.1) { each, label in Chip(label: label, selected: draft.uploaded == each) { draft = draft.withUploaded(uploaded: each) } }
                }
                section("Length") {
                    ForEach(lengths, id: \.1) { each, label in Chip(label: label, selected: draft.length == each) { draft = draft.withLength(length: each) } }
                }
                section("Must have") {
                    ForEach(features, id: \.1) { each, label in Chip(label: label, selected: draft.features.contains(each)) { draft = draft.toggling(feature: each) } }
                }
                HStack {
                    Button("Reset") { draft = SearchOptions(kind: draft.kind, sort: .relevance, uploaded: .anytime, length: .anylength, features: []) }
                        .font(TextStyle.label)
                        .foregroundStyle(colors.text)
                    Spacer()
                    PrimaryButton(label: "Show results") {
                        apply(draft)
                        dismiss()
                    }
                }
                .padding(.top, 6)
            }
            .padding(20)
        }
        .background(colors.surface)
        .presentationDetents([.large])
    }

    @ViewBuilder private func section<Content: View>(_ title: String, @ViewBuilder chips: () -> Content) -> some View {
        Text(title).font(TextStyle.title).foregroundStyle(colors.text)
        ScrollView(.horizontal, showsIndicators: false) {
            HStack(spacing: 8) { chips() }
        }
    }
}

private let sorts: [(SearchSort, String)] = [
    (SearchSort.relevance, "Relevance"),
    (SearchSort.uploaddate, "Newest"),
    (SearchSort.views, "Most viewed"),
    (SearchSort.rating, "Top rated"),
]

private let uploaded: [(UploadedWithin, String)] = [
    (UploadedWithin.anytime, "Any time"),
    (UploadedWithin.lasthour, "Last hour"),
    (UploadedWithin.today, "Today"),
    (UploadedWithin.thisweek, "This week"),
    (UploadedWithin.thismonth, "This month"),
    (UploadedWithin.thisyear, "This year"),
]

private let lengths: [(VideoLength, String)] = [
    (VideoLength.anylength, "Any length"),
    (VideoLength.underfour, "Under 4 minutes"),
    (VideoLength.fourtotwenty, "4 to 20 minutes"),
    (VideoLength.overtwenty, "Over 20 minutes"),
]

private let features: [(SearchFeature, String)] = [
    (SearchFeature.live, "Live"),
    (SearchFeature.fourk, "4K"),
    (SearchFeature.hd, "HD"),
    (SearchFeature.subtitles, "Subtitles"),
    (SearchFeature.creativecommons, "Creative Commons"),
    (SearchFeature.video360, "360°"),
    (SearchFeature.hdr, "HDR"),
    (SearchFeature.vr180, "VR180"),
]

/// Before searching: videos picked for the person, recent searches and the topic pages as tiles.
private struct BrowseView: View {
    @Environment(\.open) private var open
    @EnvironmentObject private var library: LibraryModel
    let recent: [String]
    let pick: (String) -> Void
    /// Seven videos picked for the person; nil while they are found, empty when there are none.
    @State private var picks: [VideoData]?

    var body: some View {
        ScrollView {
            LazyVStack(alignment: .leading, spacing: 14) {
                if picks?.isEmpty != true {
                    SectionHeader(title: "You may like").padding(.top, 8)
                    if let picks {
                        ForEach(picks) { video in
                            VideoRow(video: video) { if let item = video.item { open(item) } }
                        }
                    } else {
                        RowsSkeleton(rows: 7)
                    }
                }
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
                    // Both tiles take the height of the taller one, so a two-line name leaves no ragged row.
                    .fixedSize(horizontal: false, vertical: true)
                    .riseIn(start / 2)
                }
            }
            .padding(.horizontal, 20)
            .padding(.bottom, 32)
        }
        // Found again when the person has watched something new.
        .task(id: library.state.history.first?.id) {
            let found = (try? await Services.engine.home.picks(library: library.state, count: 7)) ?? []
            picks = found.map { VideoData($0) }
        }
    }
}

/// A topic as a tile: its own colour, its name, and three of today's videos
/// fanned like a hand of cards off the bottom-right corner, the first in front
/// and leaning out, the others spread behind it, the same as on Android.
private struct TopicTile: View {
    let topic: Topic
    let action: () -> Void
    @State private var pictures: [URL] = []

    /// Where each picture sits and how far it leans, measured from the tile's bottom-right corner, front first.
    private static let fan: [(x: CGFloat, y: CGFloat, angle: Double)] = [
        (x: 14, y: 14, angle: 16),
        (x: -14, y: 10, angle: 2),
        (x: -40, y: 16, angle: -12),
    ]

    var body: some View {
        let rgb = UInt32(truncatingIfNeeded: topic.argb) & 0xFFFFFF
        Button(action: action) {
            ZStack(alignment: .topLeading) {
                LinearGradient(
                    colors: [Self.mix(rgb, towards: 1, 0.24), Self.mix(rgb, towards: 0, 0), Self.mix(rgb, towards: 0, 0.18)],
                    startPoint: .topLeading,
                    endPoint: .bottomTrailing
                )
                // Drawn back to front, and trimmed by the tile's own corner.
                ZStack(alignment: .bottomTrailing) {
                    Color.clear
                    ForEach(Array(pictures.prefix(3).enumerated()).reversed(), id: \.offset) { index, url in
                        let place = Self.fan[index]
                        RemotePicture(url: url, points: 56, placeholder: Color.black.opacity(0.15))
                            .frame(width: 56, height: 56)
                            .clipShape(RoundedRectangle(cornerRadius: 6, style: .continuous))
                            // A painted shadow, not a live one, so a screen of tilted pictures stays smooth.
                            .background(
                                RoundedRectangle(cornerRadius: 6, style: .continuous)
                                    .fill(Color.black.opacity(0.28))
                                    .offset(x: 2, y: 4)
                            )
                            .rotationEffect(.degrees(place.angle))
                            .offset(x: place.x, y: place.y)
                    }
                }
                Text(topic.title)
                    .font(Typeface.sans(14, weight: 700))
                    // Light tiles need dark words on them; the rest take white.
                    .foregroundStyle(Self.isLight(rgb) ? Color.black : Color.white)
                    .lineLimit(2)
                    .multilineTextAlignment(.leading)
                    // Clear of the pictures in the corner.
                    .frame(maxWidth: pictures.isEmpty ? .infinity : 110, alignment: .leading)
                    .padding(14)
            }
            .frame(maxWidth: .infinity, minHeight: 92, maxHeight: .infinity, alignment: .topLeading)
            .clipShape(RoundedRectangle(cornerRadius: 16, style: .continuous))
        }
        .buttonStyle(PressStyle())
        .task {
            guard pictures.isEmpty, let shelves = (try? await Services.engine.topics.get(topic: topic)) ?? nil else { return }
            pictures = shelves.flatMap { $0.items }.compactMap { $0 as? ItemVideo }.filter { !$0.isShort }.prefix(3)
                .compactMap { URL(string: "https://i.ytimg.com/vi/\($0.id)/mqdefault.jpg") }
        }
    }

    /// The colour `rgb` moved `amount` of the way towards white (1) or black (0), for the ends of the gradient.
    private static func mix(_ rgb: UInt32, towards other: Double, _ amount: Double) -> Color {
        func part(_ shift: UInt32) -> Double {
            let value = Double((rgb >> shift) & 0xFF) / 255
            return value + (other - value) * amount
        }
        return Color(red: part(16), green: part(8), blue: part(0))
    }

    private static func isLight(_ rgb: UInt32) -> Bool {
        let red = Double((rgb >> 16) & 0xFF), green = Double((rgb >> 8) & 0xFF), blue = Double(rgb & 0xFF)
        return (0.299 * red + 0.587 * green + 0.114 * blue) / 255 > 0.6
    }
}
