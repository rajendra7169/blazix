import CoreText
import SwiftUI
import WidgetKit

// The home screen widgets, as on Android: Continue watching, with the video last left part way through,
// and Quick actions, with Search, Shorts, Offline and Subscriptions. They read only the note the app
// leaves in the group they share (WidgetShelf); with none, they offer the quick actions.

@main
struct BlazixWidgets: WidgetBundle {
    var body: some Widget {
        ContinueWidget()
        QuickActionsWidget()
    }
}

// MARK: Continue watching

struct ContinueWidget: Widget {
    var body: some WidgetConfiguration {
        StaticConfiguration(kind: WidgetShelf.continueKind, provider: NoteProvider(picture: true)) { entry in
            ContinueView(entry: entry)
        }
        .configurationDisplayName("Continue watching")
        .description("The video you left unfinished, from where you stopped. With nothing left, Search, Shorts, Offline and Subscriptions.")
        .supportedFamilies([.systemSmall, .systemMedium])
        .contentMarginsDisabled()
    }
}

struct QuickActionsWidget: Widget {
    var body: some WidgetConfiguration {
        StaticConfiguration(kind: WidgetShelf.quickKind, provider: NoteProvider(picture: false)) { entry in
            QuickActionsView(note: entry.note)
        }
        .configurationDisplayName("Quick actions")
        .description("Search, Shorts, Offline and Subscriptions, a tap away.")
        // Wide only: a small widget is one tap, which can't lead to four places.
        .supportedFamilies([.systemMedium])
        .contentMarginsDisabled()
    }
}

/// What a widget draws: the app's note, and the video's picture, fetched as the widget is drawn.
struct NoteEntry: TimelineEntry {
    let date: Date
    let note: WidgetNote
    let picture: UIImage?
}

/// Reads the app's note. The widgets are drawn again only when the app says so, as it is left.
struct NoteProvider: TimelineProvider {
    /// Whether the video's picture is fetched, which only Continue watching shows.
    let picture: Bool

    func placeholder(in context: Context) -> NoteEntry { NoteEntry(date: Date(), note: Self.sample, picture: nil) }

    func getSnapshot(in context: Context, completion: @escaping (NoteEntry) -> Void) {
        // The widget gallery shows how it looks with a video in it, before the app has left one.
        let note = WidgetShelf.read()
        if context.isPreview && note?.video == nil { return completion(placeholder(in: context)) }
        Task { completion(await entry(note ?? .standard)) }
    }

    func getTimeline(in context: Context, completion: @escaping (Timeline<NoteEntry>) -> Void) {
        Task {
            let made = await entry(WidgetShelf.read() ?? .standard)
            completion(Timeline(entries: [made], policy: .never))
        }
    }

    private func entry(_ note: WidgetNote) async -> NoteEntry {
        guard picture, let address = note.video?.picture, let url = URL(string: address) else {
            return NoteEntry(date: Date(), note: note, picture: nil)
        }
        var request = URLRequest(url: url)
        request.timeoutInterval = 8
        let data = try? await URLSession.shared.data(for: request).0
        return NoteEntry(date: Date(), note: note, picture: data.flatMap(UIImage.init(data:)))
    }

    /// How Continue watching looks in the widget gallery.
    static let sample: WidgetNote = {
        var note = WidgetNote.standard
        note.video = WidgetNote.Video(id: "", title: "The video you left part way through", channel: "Its channel", position: 0, progress: 0.6, secondsLeft: 720, picture: nil)
        return note
    }()
}

/// Continue watching: the video's picture with how far it got, its title, channel and time left; a tap opens
/// it where it was left. With nothing left unfinished, the quick actions in its place.
struct ContinueView: View {
    @Environment(\.widgetFamily) private var family
    let entry: NoteEntry

    var body: some View {
        let ink = Ink(entry.note)
        Group {
            if let video = entry.note.video {
                if family == .systemSmall {
                    VStack(alignment: .leading, spacing: 4) {
                        WidgetPicture(image: entry.picture, progress: video.progress, ink: ink)
                        Text(video.title).font(WidgetType.sans(12, weight: 600)).foregroundStyle(ink.text).lineLimit(2)
                        if let left = video.secondsLeft { Text(leftText(left)).font(WidgetType.sans(11)).foregroundStyle(ink.muted).lineLimit(1) }
                    }
                    .frame(maxWidth: .infinity, maxHeight: .infinity, alignment: .topLeading)
                    .padding(10)
                } else {
                    HStack(spacing: 12) {
                        WidgetPicture(image: entry.picture, progress: video.progress, ink: ink)
                        VStack(alignment: .leading, spacing: 3) {
                            Text("Continue watching").font(WidgetType.sans(12, weight: 600)).foregroundStyle(ink.accent).lineLimit(1)
                            Text(video.title).font(WidgetType.sans(14, weight: 600)).foregroundStyle(ink.text).lineLimit(2)
                            if let channel = video.channel, !channel.isEmpty {
                                Text(channel).font(WidgetType.sans(12)).foregroundStyle(ink.muted).lineLimit(1)
                            }
                            if let left = video.secondsLeft { Text(leftText(left)).font(WidgetType.sans(12)).foregroundStyle(ink.muted).lineLimit(1) }
                        }
                        .frame(maxWidth: .infinity, alignment: .leading)
                    }
                    .padding(14)
                }
            } else if family == .systemSmall {
                // A small widget is one tap: with nothing to continue, it opens search.
                VStack(alignment: .leading, spacing: 8) {
                    LineIcon(.search, size: 22)
                        .foregroundStyle(ink.accent)
                        .frame(width: 44, height: 44)
                        .background(ink.raised, in: Circle())
                    Spacer(minLength: 0)
                    Text("Nothing left unfinished").font(WidgetType.sans(12, weight: 600)).foregroundStyle(ink.muted).lineLimit(2)
                    Text("Search").font(WidgetType.sans(15, weight: 600)).foregroundStyle(ink.text).lineLimit(1)
                }
                .frame(maxWidth: .infinity, maxHeight: .infinity, alignment: .topLeading)
                .padding(14)
            } else {
                VStack(alignment: .leading, spacing: 4) {
                    Text("Nothing left unfinished").font(WidgetType.sans(12, weight: 600)).foregroundStyle(ink.muted).lineLimit(1)
                        .padding(.horizontal, 16)
                    QuickActionsView(note: entry.note, framed: false)
                }
                .padding(.top, 12)
            }
        }
        .widgetURL(entry.note.video?.link ?? (family == .systemSmall ? Place.all.first?.link : nil))
        .containerBackground(for: .widget) { ink.ground }
    }

    /// "12 min left", "1 h 5 min left", or "Under a minute left".
    private func leftText(_ seconds: Int64) -> String {
        let minutes = (seconds + 59) / 60
        if seconds < 60 { return "Under a minute left" }
        if minutes < 60 { return "\(minutes) min left" }
        return "\(minutes / 60) h \(minutes % 60) min left"
    }
}

/// The video's picture, its corners rounded, with how far it got along its foot in the accent.
struct WidgetPicture: View {
    let image: UIImage?
    let progress: Double?
    let ink: Ink

    var body: some View {
        ZStack(alignment: .bottomLeading) {
            ink.raised
            if let image {
                Image(uiImage: image).resizable().scaledToFill()
            } else {
                LineIcon(.play, size: 22).foregroundStyle(ink.muted)
                    .frame(maxWidth: .infinity, maxHeight: .infinity)
            }
            GeometryReader { box in
                ZStack(alignment: .leading) {
                    Rectangle().fill(Color.white.opacity(0.35))
                    Rectangle().fill(ink.accent).frame(width: box.size.width * CGFloat(min(max(progress ?? 0, 0), 1)))
                }
                .frame(height: 4)
                .frame(maxHeight: .infinity, alignment: .bottom)
            }
        }
        .aspectRatio(16 / 9, contentMode: .fit)
        .clipShape(RoundedRectangle(cornerRadius: 12, style: .continuous))
    }
}

// MARK: Quick actions

/// Search, Shorts, Offline and Subscriptions side by side, each opening its place in the app.
struct QuickActionsView: View {
    let note: WidgetNote
    /// Set on its own ground, as the Quick actions widget; inside Continue watching, on that one's.
    var framed = true

    var body: some View {
        let ink = Ink(note)
        let row = HStack(spacing: 4) { ForEach(Place.all) { PlaceButton(place: $0, ink: ink) } }
            .padding(.horizontal, 8)
            .padding(.vertical, 12)
        if framed {
            row.containerBackground(for: .widget) { ink.ground }
        } else {
            row
        }
    }
}

/// One of the four places: its line icon in the accent on a round, and its name.
private struct PlaceButton: View {
    let place: Place
    let ink: Ink

    var body: some View {
        Link(destination: place.link) {
            VStack(spacing: 6) {
                LineIcon(place.glyph, size: 22)
                    .foregroundStyle(ink.accent)
                    .frame(width: 44, height: 44)
                    .background(ink.raised, in: Circle())
                Text(place.title).font(WidgetType.sans(11, weight: 600)).foregroundStyle(ink.text).lineLimit(1).minimumScaleFactor(0.8)
            }
            .frame(maxWidth: .infinity, maxHeight: .infinity)
        }
        .accessibilityLabel(place.title)
    }
}

/// One of the app's places a widget opens, by its blazix:// address.
struct Place: Identifiable {
    let title: String
    let glyph: Glyph
    let link: URL
    var id: String { title }

    static let all: [Place] = [
        Place(title: "Search", glyph: .search, link: URL(string: "blazix://search")!),
        Place(title: "Shorts", glyph: .shorts, link: URL(string: "blazix://shorts")!),
        Place(title: "Offline", glyph: .offline, link: URL(string: "blazix://offline")!),
        Place(title: "Subscriptions", glyph: .subscriptions, link: URL(string: "blazix://subscriptions")!),
    ]
}

extension Glyph {
    /// A stack of videos, for the channels followed, as the Android widget draws it.
    static let subscriptions = Glyph(stroke: "M6 4.5h12M4 8h16a1 1 0 0 1 1 1v10a1 1 0 0 1-1 1H4a1 1 0 0 1-1-1V9a1 1 0 0 1 1-1z", fill: "M10.5 11.5l4 2.5-4 2.5z")
}

// MARK: The app's look

/// The app's colours from its note, as SwiftUI draws them.
struct Ink {
    let ground: Color
    let raised: Color
    let text: Color
    let muted: Color
    let accent: Color

    init(_ note: WidgetNote) {
        ground = Self.color(note.ground)
        raised = Self.color(note.raised)
        text = Self.color(note.text)
        muted = Self.color(note.muted)
        accent = Self.color(note.accent)
    }

    private static func color(_ rgb: UInt32) -> Color {
        Color(red: Double((rgb >> 16) & 0xFF) / 255, green: Double((rgb >> 8) & 0xFF) / 255, blue: Double(rgb & 0xFF) / 255)
    }
}

/// The app's own typeface, Instrument Sans, kept in the widgets' bundle too, at the weight asked.
enum WidgetType {
    /// The four letters 'wght' as the number the font variation dictionary expects.
    private static let weightAxis = NSNumber(value: 0x7767_6874)

    static func sans(_ size: CGFloat, weight: CGFloat = 400) -> Font {
        let descriptor = UIFontDescriptor(fontAttributes: [
            .family: "Instrument Sans",
            UIFontDescriptor.AttributeName(rawValue: kCTFontVariationAttribute as String): [weightAxis: weight],
        ])
        return Font(UIFont(descriptor: descriptor, size: size))
    }
}
