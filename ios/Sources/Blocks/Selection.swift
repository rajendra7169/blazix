import BlazixCore
import SwiftUI

/// Videos picked together in a list, to act on at once, as on Android: a hold on a video starts picking;
/// while any are picked, a tap picks or lets go instead of opening. In History, Liked videos, Watch later,
/// the person's own playlists and Offline.
@MainActor
final class Selection: ObservableObject {
    @Published private(set) var ids: [String] = []
    /// Picking was started with a Select button: it goes on with none picked, until it is stopped.
    @Published private(set) var choosing = false

    var active: Bool { choosing || !ids.isEmpty }

    /// Starts picking with none picked yet, every video showing its empty ring.
    func begin() { choosing = true }

    /// Lets go of every picked video, still picking.
    func pickNone() { ids = [] }

    func toggle(_ id: String) {
        if let index = ids.firstIndex(of: id) { ids.remove(at: index) } else { ids.append(id) }
    }

    func pick(_ all: [String]) { ids = all }

    func clear() {
        ids = []
        choosing = false
    }
}

private struct SelectionKey: EnvironmentKey {
    static let defaultValue: Selection? = nil
}

extension EnvironmentValues {
    /// The picking going on in the list a video is in, where videos can be picked together; nil elsewhere.
    var selection: Selection? {
        get { self[SelectionKey.self] }
        set { self[SelectionKey.self] = newValue }
    }
}

/// On a picked video's picture: a veil and a filled tick; on the others while picking, an empty ring.
struct PickedMark: View {
    @Environment(\.colors) private var colors
    @ObservedObject var selection: Selection
    let id: String

    var body: some View {
        if selection.active {
            let picked = selection.ids.contains(id)
            ZStack(alignment: .topLeading) {
                if picked { Color.black.opacity(0.35) }
                ZStack {
                    Circle().fill(picked ? colors.accent : Color.black.opacity(0.35))
                    Circle().strokeBorder(Color.white, lineWidth: 2)
                    if picked { LineIcon(.check, size: 15).foregroundStyle(Color.white) }
                }
                .frame(width: 24, height: 24)
                .padding(8)
            }
            .frame(maxWidth: .infinity, maxHeight: .infinity, alignment: .topLeading)
            .allowsHitTesting(false)
        }
    }
}

/// While videos are being picked, a tap anywhere on one picks it or lets it go, in place of opening it.
struct PickTap: View {
    @ObservedObject var selection: Selection
    let id: String

    var body: some View {
        if selection.active {
            Color.clear
                .contentShape(Rectangle())
                .onTapGesture { selection.toggle(id) }
                .accessibilityElement()
                .accessibilityLabel(selection.ids.contains(id) ? "Picked" : "Pick")
                .accessibilityAddTraits(.isButton)
        }
    }
}

/// The bar over a list while videos are picked: how many, and what to do with them all at once: play, download,
/// add to a playlist or take out of the list, with all picked or none in a tap.
struct SelectionBar: View {
    /// The player, only handed videos to play: read without observing it, so this isn't drawn again each time the
    /// player changes, many times a second while the small player is dragged.
    @Environment(\.models) private var models
    private var sheet: PlayerSheetModel { models.sheet! }
    @EnvironmentObject private var downloads: DownloadsModel
    @EnvironmentObject private var prefs: PreferencesModel
    @Environment(\.colors) private var colors
    @ObservedObject var selection: Selection
    /// Every video that can be picked in the list, in its order.
    let videos: [VideoData]
    var canDownload = true
    var removeLabel = "Take these out"
    var onRemove: (([VideoData]) -> Void)?
    @State private var adding: [SavedVideo] = []

    var body: some View {
        let picked = videos.filter { selection.ids.contains($0.id) }
        let all = !videos.isEmpty && picked.count == videos.count
        HStack(spacing: 0) {
            IconButton(.close, label: "Stop picking") { selection.clear() }
            Text("\(picked.count) picked")
                .font(TextStyle.title)
                .foregroundStyle(colors.text)
                .lineLimit(1)
                .padding(.leading, 4)
                .frame(maxWidth: .infinity, alignment: .leading)
            IconButton(.check, label: all ? "Pick none" : "Pick all") {
                if all { selection.pickNone() } else { selection.pick(videos.map(\.id)) }
            }
            IconButton(.play, label: "Play these") {
                if !picked.isEmpty { sheet.playList(PlayingList(title: "Picked videos", videos: picked)) }
                selection.clear()
            }
            if canDownload {
                IconButton(.offline, label: "Download these") {
                    // At the download quality set, leaving out what is on the phone already and live broadcasts.
                    let have = Set(downloads.items.map(\.id))
                    let height = prefs.current.downloadQuality.maxHeight?.int32Value ?? 0
                    for video in picked {
                        guard let item = video.item, !have.contains(video.id), !item.isLive else { continue }
                        downloads.downloads.add(video: item, maxHeight: height, audioOnly: false)
                    }
                    selection.clear()
                }
            }
            IconButton(.plus, label: "Add these to a playlist") {
                let saved = picked.compactMap { $0.item.map { SavedVideo.Companion.shared.from(video: $0) } }
                if !saved.isEmpty { adding = saved }
            }
            if let onRemove {
                IconButton(.trash, label: removeLabel) {
                    guard !picked.isEmpty else { return }
                    onRemove(picked)
                    selection.clear()
                }
            }
        }
        .frame(height: 56)
        .padding(.horizontal, 4)
        .background(colors.ground)
        .sheet(isPresented: Binding(get: { !adding.isEmpty }, set: { if !$0 { adding = [] } })) {
            AddManySheet(videos: adding) {
                adding = []
                selection.clear()
            }
        }
    }
}

/// Adds many videos to one of the person's playlists, or to a new one named here, `suggested` when given, such
/// as the album a queue of songs came from. For `songs`, it speaks of songs and says how many went in.
struct AddManySheet: View {
    @EnvironmentObject private var library: LibraryModel
    @Environment(\.colors) private var colors
    let videos: [SavedVideo]
    var songs = false
    var suggested = ""
    let onDone: () -> Void
    @State private var naming = false

    var body: some View {
        let many = songs ? songsText(videos.count) : videosText(videos.count)
        FitScroll {
            VStack(alignment: .leading, spacing: 0) {
                Text("Add \(many) to")
                    .font(TextStyle.heading)
                    .foregroundStyle(colors.text)
                    .padding(.horizontal, 20)
                    .padding(.vertical, 12)
                row(.plus, "New playlist") { naming = true }
                ForEach(library.state.myPlaylists, id: \.id) { playlist in
                    row(.queue, playlist.name) {
                        // Only the videos not in it already, so none is taken out by being added twice.
                        let added = Int(library.store.addToPlaylist(id: playlist.id, videos: videos))
                        if songs { AppToast.shared.say(added == 0 ? "\(playlist.name) has them all already" : "Added \(songsText(added)) to \(playlist.name)") }
                        onDone()
                    }
                }
            }
            .padding(.top, 12)
            .padding(.bottom, 12)
        }
        // Rises only as high as what it holds, as every sheet does.
        .fitsSheet(colors.surface)
        .nameDialog("New playlist", isPresented: $naming, initial: suggested, confirm: "Create") { name in
            _ = library.store.makePlaylist(name: name, videos: videos)
            if songs {
                let named = name.trimmingCharacters(in: .whitespacesAndNewlines)
                AppToast.shared.say("Saved \(songsText(videos.count)) to \(named.isEmpty ? "My playlist" : named)")
            }
            onDone()
        }
    }

    private func row(_ glyph: Glyph, _ title: String, action: @escaping () -> Void) -> some View {
        Button(action: action) {
            HStack(spacing: 16) {
                LineIcon(glyph, size: 20).foregroundStyle(colors.text)
                Text(title).font(Typeface.sans(14, weight: 600)).foregroundStyle(colors.text).lineLimit(1)
                Spacer(minLength: 0)
            }
            .padding(.horizontal, 20)
            .padding(.vertical, 14)
            .contentShape(Rectangle())
        }
        .buttonStyle(.plain)
    }
}
