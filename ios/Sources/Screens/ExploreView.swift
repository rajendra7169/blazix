import BlazixCore
import SwiftUI

/// Explore: one search field at the top. Before searching it shows the topic
/// pages and recent searches; while typing, suggestions; after, the results,
/// which the chips narrow to one kind.
struct ExploreView: View {
    @EnvironmentObject private var library: LibraryModel
    /// The player's sheet without observing it, for links typed in: Explore isn't drawn again as the player changes.
    @Environment(\.models) private var models
    @EnvironmentObject private var prefs: PreferencesModel
    @Environment(\.open) private var open
    @Environment(\.colors) private var colors
    @State private var text = ""
    @State private var query: String?
    @State private var options = SearchOptions(kind: .all, sort: .relevance, uploaded: .anytime, length: .anylength, features: [])
    @State private var suggestions: [String] = []
    @FocusState private var typing: Bool
    /// A search button was pressed elsewhere and the field is about to take the focus: the search screen shows
    /// from the very first moment, so the topics never flash by on the way.
    @State private var opening = false
    @StateObject private var voice = VoiceSearch()
    /// The microphone's sheet: name the song playing nearby, or search by voice.
    @State private var soundSearch = false
    @ObservedObject private var ask = SearchAsk.shared
    @Environment(\.tabShowing) private var showing
    @Environment(\.dismiss) private var dismiss
    /// Opened from Home's search, with the Explore tab out of the bar: it has a way back.
    var opened = false

    var body: some View {
        VStack(spacing: 0) {
            if opened { ScreenHeader("Explore") }
            HStack(spacing: 10) {
                // While typing or on results, the magnifier gives way to the way back, as in the service's app.
                if typing || opening || query != nil {
                    Button(action: leave) {
                        LineIcon(.back, size: 22)
                            .foregroundStyle(colors.text)
                            .frame(width: 32, height: 32)
                            .contentShape(Circle())
                    }
                    .buttonStyle(PressStyle(pressed: 0.9))
                    .accessibilityLabel("Back")
                    .padding(.leading, -6)
                } else {
                    LineIcon(.search, size: 20).foregroundStyle(colors.muted)
                }
                TextField("", text: $text)
                    .overlay(alignment: .leading) {
                        // The hint keeps to one line, saying less on a narrow iPhone, as on Android.
                        if text.isEmpty {
                            ViewThatFits(in: .horizontal) {
                                Text("Search videos, channels, playlists")
                                Text("Search videos and channels")
                                Text("Search")
                            }
                            .lineLimit(1)
                            .font(TextStyle.body)
                            .foregroundStyle(colors.faint)
                            .allowsHitTesting(false)
                        }
                    }
                    .font(TextStyle.body)
                    .foregroundStyle(colors.text)
                    .focused($typing)
                    .submitLabel(.search)
                    .textInputAutocapitalization(.never)
                    .autocorrectionDisabled()
                    .onSubmit { search(text) }
                if !text.isEmpty {
                    IconButton(.close, label: "Clear", tint: colors.muted) {
                        text = ""
                        query = nil
                    }
                } else {
                    IconButton(.mic, label: voice.listening ? "Stop listening" : "Identify a song or search by voice", tint: voice.listening ? colors.accent : colors.muted) {
                        if voice.listening {
                            voice.stop()
                        } else {
                            typing = false
                            soundSearch = true
                        }
                    }
                }
            }
            .padding(.leading, 16)
            .padding(.trailing, 4)
            .frame(height: 52)
            .background(colors.surface, in: Capsule())
            .padding(EdgeInsets(top: 12, leading: 20, bottom: 8, trailing: 20))

            if voice.listening {
                VStack(spacing: 12) {
                    LineIcon(.mic, size: 30)
                        .foregroundStyle(colors.accent)
                        .frame(width: 64, height: 64)
                        .background(colors.accent.opacity(0.14), in: Circle())
                    Text(voice.heard.isEmpty ? "Listening…" : voice.heard).font(TextStyle.heading).foregroundStyle(colors.text).multilineTextAlignment(.center)
                }
                .frame(maxWidth: .infinity, maxHeight: .infinity)
                .padding(32)
            } else {
                Group {
                    if asked || (typing && text.trimmingCharacters(in: .whitespaces) != query) {
                        suggestionList
                    } else if let query {
                        ResultsView(query: query, options: $options).id("\(query)|\(options)")
                    } else {
                        BrowseView(recent: library.state.searches, pick: search) { library.store.forgetSearch(query: $0) } clear: {
                            library.store.clearSearches()
                        }
                    }
                }
                // A tap anywhere below the field puts the keyboard away.
                .simultaneousGesture(TapGesture().onEnded { if typing { typing = false } })
            }
        }
        .background(colors.ground)
        .sheet(isPresented: $soundSearch) {
            SongSheet(search: search) { voice.start { said in search(said) } }
        }
        // Opened from a search button elsewhere, the field takes the focus and the keyboard comes up.
        .onChange(of: ask.asked, initial: true) { _, _ in takeSearch() }
        .onChange(of: showing) { _, now in
            // Out of sight, the keyboard goes with it, so it is never left up over another tab.
            if !now {
                typing = false
                opening = false
            }
            takeSearch()
        }
        .onChange(of: typing) { _, now in if now { opening = false } }
        // A screen opened over Explore takes the keyboard away too.
        .onDisappear { typing = false }
        .task(id: text) {
            // What was suggested for other words goes at once, as on Android.
            suggestions = []
            try? await Task.sleep(for: .milliseconds(150))
            guard !Task.isCancelled else { return }
            suggestions = (try? await Services.engine.suggestions.of(typed: text)) ?? []
        }
    }

    /// The search screen is showing for a search button pressed elsewhere: from the moment it was asked for,
    /// before the field has had time to take the focus.
    private var asked: Bool { opening || (showing && ask.asked != ask.handled) }

    /// Takes a search asked for elsewhere, once, on the Explore in sight: an empty field, the recent searches
    /// under it and the keyboard up.
    private func takeSearch() {
        guard showing, ask.asked != ask.handled else { return }
        ask.handled = ask.asked
        opening = true
        text = ""
        query = nil
        Task { @MainActor in
            // After the tab or the screen has come into view, so the field can take the focus.
            try? await Task.sleep(for: .milliseconds(350))
            typing = true
        }
    }

    private var suggestionList: some View {
        let mine = library.state.searches.filter { $0.lowercased().hasPrefix(text.trimmingCharacters(in: .whitespaces).lowercased()) }.prefix(5)
        return ScrollView {
            LazyVStack(spacing: 0) {
                ForEach(Array(mine), id: \.self) { words in
                    suggestionRow(.history, words) { library.store.forgetSearch(query: words) }
                }
                ForEach(suggestions.filter { !mine.contains($0) }, id: \.self) { words in
                    suggestionRow(.search, words, forget: nil)
                }
            }
        }
        // Dragging the list down takes the keyboard down with the finger.
        .scrollDismissesKeyboard(.interactively)
    }

    /// The way out of searching, as in the service's app: while typing, the keyboard goes, and with nothing
    /// searched yet the screen or tab before comes back; on results, back to Explore's pages.
    private func leave() {
        if typing || opening {
            typing = false
            opening = false
            if query == nil && text.trimmingCharacters(in: .whitespaces).isEmpty { goBack() }
        } else if query != nil {
            query = nil
            text = ""
        } else {
            goBack()
        }
    }

    private func goBack() {
        if opened { dismiss() } else { SearchAsk.shared.returnBack() }
    }

    private func suggestionRow(_ glyph: Glyph, _ words: String, forget: (() -> Void)?) -> some View {
        HStack(spacing: 16) {
            LineIcon(glyph, size: 20).foregroundStyle(colors.muted)
            Text(words).font(TextStyle.body).foregroundStyle(colors.text).lineLimit(1)
            Spacer(minLength: 0)
            if let forget {
                IconButton(.close, label: "Forget this search", tint: colors.faint, action: forget)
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
        if trimmed.hasPrefix("http"), let sheet = models.sheet, open.link(trimmed, sheet: sheet) {
            text = ""
            typing = false
            return
        }
        text = trimmed
        query = trimmed
        typing = false
        opening = false
        // Kept only while Keep searches is on and incognito is off.
        if prefs.current.keepsSearches { library.store.searched(query: trimmed) }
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
    @Environment(\.open) private var open
    @EnvironmentObject private var prefs: PreferencesModel
    @Binding var options: SearchOptions
    @StateObject private var results: PagedModel
    @State private var narrowing = false
    /// Short videos asked for apart, for a plain search whose own answer had few.
    @State private var moreShorts: [ItemVideo] = []
    private let query: String

    /// A search with nothing narrowed, which always shows both its videos and one line of short videos.
    private var plain: Bool { options.kind == SearchFilter.all && options.narrowedBy == 0 }

    init(query: String, options: Binding<SearchOptions>) {
        self.query = query
        _options = options
        let asked = options.wrappedValue
        _results = StateObject(wrappedValue: PagedModel(
            name: "results",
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
                                LineIcon(.tune, size: 18)
                                Text(count > 0 ? "Filters · \(count)" : "Filters").font(TextStyle.label)
                            }
                            .foregroundStyle(count > 0 ? colors.ground : colors.text)
                            .padding(.leading, 12)
                            .padding(.trailing, 16)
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
                PagedFeed(model: results, oneLineOfShorts: plain, arrange: { plain ? SearchKt.withOneShortsShelf(items: $0, more: moreShorts) : $0 }) {
                    EmptyStateView(glyph: .search, title: "Nothing found", help: "Try other words, fewer of them, or fewer filters.")
                }
            }
            .padding(.horizontal, 20)
            .padding(.bottom, 32)
        }
        // Scrolling the results puts the keyboard away, so it is never left up over them.
        .scrollDismissesKeyboard(.immediately)
        // Results with chapters show them under their card, as Home does and the service's app does in search.
        .environment(\.chapterPeek, true)
        .sheet(isPresented: $narrowing) { FiltersSheet(options: options) { options = $0 } }
        .task(id: "\(plain)|\(results.items.isEmpty)") {
            guard plain, SearchKt.needsMoreShorts(items: results.items) else { return }
            let page = (try? await Services.engine.search.first(query: query, filter: SearchFilter.shorts)) ?? nil
            moreShorts = page?.items.compactMap { $0 as? ItemVideo } ?? []
        }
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
        FitScroll {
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
        // Rises only as high as what it holds, as every sheet does.
        .fitsSheet(colors.surface)
    }

    @ViewBuilder private func section<Content: View>(_ title: String, @ViewBuilder chips: () -> Content) -> some View {
        Text(title).font(TextStyle.title).foregroundStyle(colors.text)
        // Every chip in sight at once, wrapping onto more lines, as on Android.
        FlowRows(spacing: 8) { chips() }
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

/// Before searching: the person's recent searches, the way into music, and the topic pages as tiles.
private struct BrowseView: View {
    @Environment(\.open) private var open
    let recent: [String]
    let pick: (String) -> Void
    let forget: (String) -> Void
    let clear: () -> Void

    var body: some View {
        ScrollView {
            LazyVStack(alignment: .leading, spacing: 14) {
                if !recent.isEmpty {
                    SectionHeader(title: "Recent searches", action: "Clear all", onAction: clear).padding(.top, 8)
                    RecentSearches(recent: recent, pick: pick, forget: forget)
                        // The rows run to the screen's edges as they slide, and start in line with the rest.
                        .padding(.horizontal, -20)
                }
                MusicDoor { open(.music) }
                    .padding(.top, 8)
                    .riseIn(0)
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
        .scrollDismissesKeyboard(.immediately)
    }
}

/// Recent searches as chips in two rows that slide sideways together, so however many there are they never take
/// more than two lines above the rest, as on Android. A tap searches again; the cross on a chip forgets that one.
private struct RecentSearches: View {
    @Environment(\.colors) private var colors
    let recent: [String]
    let pick: (String) -> Void
    let forget: (String) -> Void

    var body: some View {
        ScrollView(.horizontal, showsIndicators: false) {
            VStack(alignment: .leading, spacing: 8) {
                ForEach(Array(SearchKt.recentRows(searches: recent, most: 20).enumerated()), id: \.offset) { _, row in
                    HStack(spacing: 8) {
                        ForEach(row, id: \.self) { words in chip(words) }
                    }
                }
            }
            .padding(.horizontal, 20)
        }
    }

    private func chip(_ words: String) -> some View {
        HStack(spacing: 2) {
            Button { pick(words) } label: {
                // A long search is cut short with an ellipsis, so one chip never runs the width of the screen.
                Text(words.count > 32 ? String(words.prefix(31)) + "…" : words)
                    .font(TextStyle.label)
                    .foregroundStyle(colors.text)
                    .lineLimit(1)
                    .fixedSize()
                    .padding(.leading, 14)
                    .frame(height: 36)
                    .contentShape(Rectangle())
            }
            .buttonStyle(.plain)
            Button { forget(words) } label: {
                LineIcon(.close, size: 14)
                    .foregroundStyle(colors.muted)
                    .frame(width: 28, height: 28)
                    .contentShape(Circle())
            }
            .buttonStyle(PressStyle(pressed: 0.9))
            .accessibilityLabel("Forget this search")
            .padding(.trailing, 4)
        }
        .frame(height: 36)
        .background(colors.surface, in: Capsule())
        .overlay(Capsule().stroke(colors.line, lineWidth: 1))
    }
}

/// The way into the music hub: a warm card with what is inside it.
private struct MusicDoor: View {
    @Environment(\.colors) private var colors
    let action: () -> Void

    var body: some View {
        Button(action: action) {
            HStack(spacing: 14) {
                // Blazify's mark: the music side comes from the same maker's music app.
                Image(uiImage: UIImage(named: "blazify_logo") ?? UIImage())
                    .resizable()
                    .scaledToFit()
                    .frame(width: 44, height: 44)
                    .frame(width: 52, height: 52)
                    .background(Color.black, in: Circle())
                    .accessibilityLabel("Blazify")
                VStack(alignment: .leading, spacing: 2) {
                    Text("Music").font(TextStyle.heading).foregroundStyle(colors.onAccent)
                    Text("Songs, albums, artists, charts, moods and the words to songs")
                        .font(TextStyle.caption)
                        .foregroundStyle(colors.onAccent.opacity(0.85))
                }
                .multilineTextAlignment(.leading)
                .frame(maxWidth: .infinity, alignment: .leading)
                LineIcon(.forward, size: 20).foregroundStyle(colors.onAccent)
            }
            .padding(18)
            .background(
                LinearGradient(colors: [colors.accent, colors.accent.opacity(0.55)], startPoint: .topLeading, endPoint: .bottomTrailing),
                in: RoundedRectangle(cornerRadius: Corners.card, style: .continuous)
            )
            .contentShape(RoundedRectangle(cornerRadius: Corners.card, style: .continuous))
        }
        .buttonStyle(PressStyle(pressed: 0.98))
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
            guard pictures.isEmpty else { return }
            let started = Date()
            guard let shelves = (try? await Services.engine.topics.get(topic: topic)) ?? nil else { return noteEmpty("pictures", since: started) }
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
