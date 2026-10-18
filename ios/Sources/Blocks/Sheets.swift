import BlazixCore
import SwiftUI

/// Where to keep a video: Watch later, any of the person's playlists, or a new
/// one. Each row is a switch, so a video can be in several at once.
struct SaveSheet: View {
    @EnvironmentObject private var library: LibraryModel
    @Environment(\.colors) private var colors
    let video: SavedVideo
    @State private var naming = false
    @State private var name = ""

    var body: some View {
        ScrollView {
            VStack(alignment: .leading, spacing: 0) {
                Text("Save to").font(TextStyle.heading).foregroundStyle(colors.text).padding(.horizontal, 20).padding(.vertical, 12)
                row("clock", "Watch later", detail: nil, on: library.state.isInWatchLater(id: video.id)) {
                    library.store.toggleWatchLater(video: video)
                }
                ForEach(library.state.myPlaylists, id: \.id) { playlist in
                    row("bookmark", playlist.name, detail: videosText(playlist.videos.count), on: playlist.has(videoId: video.id)) {
                        library.store.toggleInPlaylist(id: playlist.id, video: video)
                    }
                }
                Button {
                    name = ""
                    naming = true
                } label: {
                    HStack(spacing: 16) {
                        SwiftUI.Image(systemName: "plus")
                            .font(.system(size: 16, weight: .bold))
                            .foregroundStyle(colors.onAccent)
                            .frame(width: 36, height: 36)
                            .background(colors.accent, in: Circle())
                        Text("New playlist").font(TextStyle.title).foregroundStyle(colors.text)
                        Spacer()
                    }
                    .padding(.horizontal, 20)
                    .padding(.vertical, 14)
                    .contentShape(Rectangle())
                }
                .buttonStyle(.plain)
            }
        }
        .background(colors.surface)
        .presentationDetents([.medium, .large])
        .presentationBackground(colors.surface)
        .alert("New playlist", isPresented: $naming) {
            TextField("Name", text: $name)
            Button("Create") { _ = library.store.createPlaylist(name: name, first: video) }
            Button("Cancel", role: .cancel) {}
        }
    }

    private func row(_ symbol: String, _ title: String, detail: String?, on: Bool, action: @escaping () -> Void) -> some View {
        Button(action: action) {
            HStack(spacing: 16) {
                SwiftUI.Image(systemName: symbol)
                    .foregroundStyle(colors.accent)
                    .frame(width: 36, height: 36)
                    .background(colors.raised, in: Circle())
                VStack(alignment: .leading, spacing: 2) {
                    Text(title).font(TextStyle.title).foregroundStyle(colors.text).lineLimit(1)
                    if let detail { Text(detail).font(TextStyle.caption).foregroundStyle(colors.muted) }
                }
                Spacer()
                SwiftUI.Image(systemName: on ? "checkmark.circle.fill" : "circle")
                    .font(.system(size: 22))
                    .foregroundStyle(on ? colors.accent : colors.faint)
            }
            .padding(.horizontal, 20)
            .padding(.vertical, 12)
            .contentShape(Rectangle())
        }
        .buttonStyle(.plain)
    }
}

/// "1 video", "12 videos".
func videosText(_ count: Int) -> String { count == 1 ? "1 video" : "\(count) videos" }
