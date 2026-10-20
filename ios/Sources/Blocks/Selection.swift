import BlazixCore
import SwiftUI

/// Videos picked together in a list, to act on at once, as on Android: a hold on a video starts picking;
/// while any are picked, a tap picks or lets go instead of opening. In History, Liked videos, Watch later,
/// the person's own playlists and Offline.
@MainActor
final class Selection: ObservableObject {
    @Published private(set) var ids: [String] = []

    var active: Bool { !ids.isEmpty }

    func toggle(_ id: String) {
        if let index = ids.firstIndex(of: id) { ids.remove(at: index) } else { ids.append(id) }
    }

    func pick(_ all: [String]) { ids = all }

    func clear() { ids = [] }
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
    @EnvironmentObject private var sheet: PlayerSheetModel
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
                if all { selection.clear() } else { selection.pick(videos.map(\.id)) }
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

/// Adds many videos to one of the person's playlists, or to a new one named here.
struct AddManySheet: View {
    @EnvironmentObject private var library: LibraryModel
    @Environment(\.colors) private var colors
    let videos: [SavedVideo]
    let onDone: () -> Void
    @State private var naming = false

    var body: some View {
        FitScroll {
            VStack(alignment: .leading, spacing: 0) {
                Text("Add \(videosText(videos.count)) to")
                    .font(TextStyle.heading)
                    .foregroundStyle(colors.text)
                    .padding(.horizontal, 20)
                    .padding(.vertical, 12)
                row(.plus, "New playlist") { naming = true }
                ForEach(library.state.myPlaylists, id: \.id) { playlist in
                    row(.queue, playlist.name) {
                        // Only the videos not in it already, so none is taken out by being added twice.
                        for video in videos where !playlist.has(videoId: video.id) {
                            library.store.toggleInPlaylist(id: playlist.id, video: video)
                        }
                        onDone()
                    }
                }
            }
            .padding(.top, 12)
            .padding(.bottom, 12)
        }
        // Rises only as high as what it holds, as every sheet does.
        .fitsSheet(colors.surface)
        .nameDialog("New playlist", isPresented: $naming, initial: "", confirm: "Create") { name in
            let id = library.store.createPlaylist(name: name, first: nil)
            for video in videos { library.store.toggleInPlaylist(id: id, video: video) }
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
