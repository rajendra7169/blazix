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
        FitScroll {
            VStack(alignment: .leading, spacing: 0) {
                Text("Save to").font(TextStyle.heading).foregroundStyle(colors.text).padding(.horizontal, 20).padding(.vertical, 12)
                row(.later, "Watch later", detail: nil, on: library.state.isInWatchLater(id: video.id)) {
                    library.store.toggleWatchLater(video: video)
                }
                ForEach(library.state.myPlaylists, id: \.id) { playlist in
                    row(.save, playlist.name, detail: videosText(playlist.videos.count), on: playlist.has(videoId: video.id)) {
                        library.store.toggleInPlaylist(id: playlist.id, video: video)
                    }
                }
                Button {
                    name = ""
                    naming = true
                } label: {
                    HStack(spacing: 16) {
                        Text("+")
                            .font(TextStyle.heading)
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
        // Rises only as high as what it holds, as every sheet does.
        .fitsSheet(colors.surface)
        .nameDialog("New playlist", isPresented: $naming, initial: "", confirm: "Create") { name in
            _ = library.store.createPlaylist(name: name, first: video)
        }
    }

    private func row(_ glyph: Glyph, _ title: String, detail: String?, on: Bool, action: @escaping () -> Void) -> some View {
        Button(action: action) {
            HStack(spacing: 16) {
                LineIcon(glyph, size: 18)
                    .foregroundStyle(colors.accent)
                    .frame(width: 36, height: 36)
                    .background(colors.raised, in: Circle())
                VStack(alignment: .leading, spacing: 2) {
                    Text(title).font(TextStyle.title).foregroundStyle(colors.text).lineLimit(1)
                    if let detail { Text(detail).font(TextStyle.caption).foregroundStyle(colors.muted) }
                }
                Spacer()
                ZStack {
                    Circle().fill(on ? colors.accent : colors.raised)
                    if on { LineIcon(.check, size: 16).foregroundStyle(colors.onAccent) }
                }
                .frame(width: 24, height: 24)
                .accessibilityLabel(on ? "Saved here" : "Not saved here")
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

// MARK: Sheets that fit what they hold

/// The tallest a sheet that fits its content rises: most of the screen, leaving the top in view.
@MainActor var sheetCap: CGFloat { UIScreen.main.bounds.height * 0.9 }

extension View {
    /// A bottom sheet that rises only as high as its content, as the item menu does, on `background`;
    /// content taller than most of the screen scrolls inside it, in a `FitScroll`.
    func fitsSheet(_ background: Color) -> some View {
        modifier(FitSheet(background: background))
    }
}

private struct FitSheet: ViewModifier {
    let background: Color
    /// How tall the content is, once measured; until then the sheet opens at half the screen.
    @State private var height: CGFloat?

    func body(content: Content) -> some View {
        content
            .fixedSize(horizontal: false, vertical: true)
            .background(GeometryReader { box in
                Color.clear
                    .onAppear { height = box.size.height }
                    .onChange(of: box.size.height) { _, now in height = now }
            })
            .frame(maxWidth: .infinity, maxHeight: .infinity, alignment: .top)
            .background(background)
            .presentationDetents(height.map { [.height(min(max($0, 120), sheetCap))] } ?? [.medium])
            .presentationBackground(background)
            .presentationDragIndicator(.visible)
    }
}

/// The scrolling part of a sheet that fits its content: as tall as what it holds, up to most of the
/// screen with room left for what stands above it, scrolling beyond that.
struct FitScroll<Content: View>: View {
    @ViewBuilder let content: () -> Content
    @State private var height: CGFloat = 0

    init(@ViewBuilder content: @escaping () -> Content) {
        self.content = content
    }

    var body: some View {
        ScrollView {
            content()
                .background(GeometryReader { box in
                    Color.clear
                        .onAppear { height = box.size.height }
                        .onChange(of: box.size.height) { _, now in height = now }
                })
        }
        .frame(height: height > 0 ? min(height, sheetCap - fitScrollRoomAbove) : nil)
        .scrollBounceBehavior(.basedOnSize)
    }
}

/// Room kept for a sheet's heading and buttons outside its scrolling part.
private let fitScrollRoomAbove: CGFloat = 120
