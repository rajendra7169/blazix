import BlazixCore
import SwiftUI
import UIKit

/// A sound's page and the short videos made with it, page after page. A saved key that no longer
/// opens is looked up again from the short it was found on.
@MainActor
final class SoundModel: ObservableObject {
    @Published private(set) var page: SoundPage?
    @Published private(set) var items: [any Item] = []
    @Published private(set) var loading = true
    @Published private(set) var failed = false
    private var next: String?
    private var started = false
    private let key: String
    private let fromShort: String

    var hasMore: Bool { next != nil }

    init(key: String, fromShort: String) {
        self.key = key
        self.fromShort = fromShort
    }

    func start() async {
        guard !started else { return }
        started = true
        await load()
    }

    func retry() async {
        if items.isEmpty {
            await load()
        } else {
            await loadMore()
        }
    }

    private func load() async {
        loading = true
        failed = false
        defer { loading = false }
        let began = Date()
        var found = (try? await Services.engine.shorts.sound(key: key)) ?? nil
        if found == nil, let again = ((try? await Services.engine.shorts.details(id: fromShort)) ?? nil)?.sound {
            found = (try? await Services.engine.shorts.sound(key: again.pageKey)) ?? nil
        }
        guard let found else {
            failed = true
            noteEmpty("sound", since: began)
            return
        }
        page = found
        items = found.shorts.items
        next = found.shorts.next
    }

    func loadMore() async {
        guard let key = next, !loading else { return }
        loading = true
        defer { loading = false }
        guard let more = (try? await Services.engine.shorts.moreWithSound(next: key)) ?? nil else {
            failed = true
            return
        }
        let known = Set(items.map { $0.key })
        items += more.items.filter { !known.contains($0.key) }
        next = more.next
    }
}

/// A sound of short videos, as the service's app shows it: its picture over a soft wash of itself, its
/// name in full, who made it and how many shorts use it; a preview to listen to, Save, Share and more;
/// then every short made with it, which play one after another from the one tapped.
struct SoundView: View {
    @EnvironmentObject private var playback: PlaybackModel
    @EnvironmentObject private var library: LibraryModel
    @EnvironmentObject private var sheet: PlayerSheetModel
    @Environment(\.colors) private var colors
    @Environment(\.dismiss) private var dismiss
    @Environment(\.open) private var open
    let key: String
    let title: String
    let picture: String?
    let fromShort: String
    @StateObject private var model: SoundModel
    @State private var menu = false

    init(key: String, title: String, picture: String?, fromShort: String) {
        self.key = key
        self.title = title
        self.picture = picture
        self.fromShort = fromShort
        _model = StateObject(wrappedValue: SoundModel(key: key, fromShort: fromShort))
    }

    var body: some View {
        let videos = model.items.compactMap { $0 as? ItemVideo }.map(VideoData.init)
        let ids = videos.map(\.id)
        ScrollView {
            LazyVStack(spacing: 0) {
                head
                LazyVGrid(columns: Array(repeating: GridItem(.flexible(), spacing: 2), count: 3), spacing: 2) {
                    ForEach(videos) { short in
                        ShortTile(video: short, fill: true) {
                            // Only the short videos made with this sound, from the one tapped.
                            open(.shortsOf(start: short.id, ids: Array(ids.drop { $0 != short.id })))
                        }
                        .onAppear {
                            if short.id == ids.last, model.hasMore { Task { await model.loadMore() } }
                        }
                    }
                }
                if model.failed && model.items.isEmpty {
                    VStack(spacing: 12) {
                        Text("This sound's short videos couldn't load.").font(TextStyle.body).foregroundStyle(colors.text)
                        PrimaryButton(label: "Try again") { Task { await model.retry() } }
                    }
                    .padding(24)
                } else if model.loading && model.items.isEmpty {
                    ProgressView().tint(colors.accent).padding(24)
                }
            }
            .padding(.bottom, 24)
        }
        .background(colors.ground)
        .toolbar(.hidden, for: .navigationBar)
        .task { await model.start() }
        // Leaving stops the preview, but never a short video that has already taken the player back:
        // going back to Shorts loads its short before this page is gone.
        .onDisappear { if playback.id == previewId { playback.pause() } }
        .sheet(isPresented: $menu) {
            SoundMenu(title: shownTitle, sourceId: model.page?.sourceId, link: link)
        }
    }

    // MARK: The top

    private var head: some View {
        let saved = library.state.isSoundSaved(key: key)
        return VStack(alignment: .leading, spacing: 0) {
            HStack(spacing: 0) {
                IconButton(.back, label: "Back") { dismiss() }
                Spacer(minLength: 0)
                IconButton(.share, label: "Share") { openShareSheet(for: link) }
                IconButton(.dots, label: "More") { menu = true }
            }
            .padding(.horizontal, 8)
            .padding(.vertical, 4)
            HStack(alignment: .center, spacing: 14) {
                Thumbnail(url: shownPicture.flatMap { URL(string: $0) }, radius: 12)
                    .frame(width: 112, height: 112)
                VStack(alignment: .leading, spacing: 6) {
                    Text(shownTitle).font(TextStyle.title).foregroundStyle(colors.text).lineLimit(3)
                    if let artist = model.page?.artist {
                        HStack(spacing: 6) {
                            if let face = model.page?.artistPicture.flatMap({ URL(string: $0) }) {
                                RemotePicture(url: face, points: 20, placeholder: colors.surface)
                                    .frame(width: 20, height: 20)
                                    .clipShape(Circle())
                            }
                            Text(artist).font(TextStyle.label).foregroundStyle(colors.text).lineLimit(1)
                        }
                    }
                    if let count = model.page?.countText {
                        Text(count).font(TextStyle.caption).foregroundStyle(colors.muted).lineLimit(1)
                    }
                }
                .frame(maxWidth: .infinity, alignment: .leading)
            }
            .padding(.horizontal, 16)
            HStack(spacing: 10) {
                ActionPill(glyph: previewing ? .pause : .play, label: previewing ? "Pause" : "Preview", on: previewing) {
                    if playback.id == previewId {
                        playback.toggle()
                    } else {
                        playback.load(previewId, start: 0, loop: true)
                        playback.setMuted(false)
                    }
                }
                ActionPill(glyph: saved ? .saveFilled : .save, label: saved ? "Saved" : "Save", on: saved) {
                    library.store.toggleSound(sound: SavedSound(key: key, title: shownTitle, artist: model.page?.artist, picture: shownPicture, fromShort: fromShort, at: 0))
                }
            }
            .padding(EdgeInsets(top: 14, leading: 16, bottom: 16, trailing: 16))
        }
        .background {
            // The sound's own picture, blurred and darkened, behind its page's top.
            ZStack {
                RemotePicture(url: shownPicture.flatMap { URL(string: $0) }, points: 200, placeholder: colors.surface)
                    .blur(radius: 36)
                LinearGradient(colors: [Color.black.opacity(0.35), colors.ground], startPoint: .top, endPoint: .bottom)
            }
            .clipped()
        }
    }

    // MARK: What it is

    private var shownTitle: String { model.page?.title ?? title }
    private var shownPicture: String? { model.page?.picture ?? picture }
    /// The preview is the video the sound comes from; a sound made for a short is that short's own.
    private var previewId: String { model.page?.sourceId ?? fromShort }
    private var previewing: Bool { playback.id == previewId && playback.playing }
    private var link: String { "https://youtube.com/source/\(previewId)/shorts" }
}

/// More for a sound: the song it comes from in full, its link, and sharing it.
private struct SoundMenu: View {
    @EnvironmentObject private var sheet: PlayerSheetModel
    @Environment(\.colors) private var colors
    @Environment(\.dismiss) private var dismiss
    let title: String
    let sourceId: String?
    let link: String
    @State private var height: CGFloat = 240

    var body: some View {
        VStack(alignment: .leading, spacing: 0) {
            Text(title).font(TextStyle.title).foregroundStyle(colors.text).lineLimit(2)
                .padding(.horizontal, 20)
                .padding(.vertical, 6)
            if let sourceId {
                row(.music, "Play the full video") {
                    dismiss()
                    let video = SavedVideo(id: sourceId, title: title, channelName: nil, channelId: nil, lengthSeconds: nil, picture: "https://i.ytimg.com/vi/\(sourceId)/hqdefault.jpg", isShort: false, positionSeconds: 0, at: 0)
                    sheet.open(video.toItem().map(VideoData.init) ?? VideoData(id: sourceId, title: title, channel: nil, meta: "", picture: URL(string: "https://i.ytimg.com/vi/\(sourceId)/hqdefault.jpg"), corner: nil, badge: nil))
                }
            }
            row(.link, "Copy link") {
                UIPasteboard.general.string = link
                dismiss()
            }
            row(.share, "Share") {
                dismiss()
                openShareSheet(for: link)
            }
        }
        .padding(.top, 24)
        .padding(.bottom, 12)
        .fixedSize(horizontal: false, vertical: true)
        .background(GeometryReader { box in
            Color.clear
                .onAppear { height = box.size.height }
                .onChange(of: box.size.height) { _, now in height = now }
        })
        .frame(maxWidth: .infinity, maxHeight: .infinity, alignment: .top)
        .background(colors.surface)
        .presentationDetents([.height(height)])
        .presentationBackground(colors.surface)
        .presentationDragIndicator(.visible)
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

/// The sounds the person saved from short videos, newest first, each opening its page.
struct SavedSoundsView: View {
    @EnvironmentObject private var library: LibraryModel
    @Environment(\.colors) private var colors
    @Environment(\.open) private var open

    var body: some View {
        let sounds = library.state.sounds
        VStack(spacing: 0) {
            ScreenHeader("Saved sounds")
            if sounds.isEmpty {
                Text("Sounds you save from short videos show here.")
                    .font(TextStyle.body)
                    .foregroundStyle(colors.muted)
                    .padding(.horizontal, 20)
                    .padding(.vertical, 24)
                    .frame(maxWidth: .infinity, alignment: .leading)
            }
            ScrollView {
                LazyVStack(spacing: 0) {
                    ForEach(sounds, id: \.key) { sound in
                        HStack(spacing: 14) {
                            Button { open(.sound(key: sound.key, title: sound.title, picture: sound.picture, fromShort: sound.fromShort)) } label: {
                                HStack(spacing: 14) {
                                    Thumbnail(url: sound.picture.flatMap { URL(string: $0) }, radius: 8)
                                        .frame(width: 56, height: 56)
                                    VStack(alignment: .leading, spacing: 2) {
                                        Text(sound.title).font(TextStyle.label).foregroundStyle(colors.text).lineLimit(2)
                                            .multilineTextAlignment(.leading)
                                        if let artist = sound.artist {
                                            Text(artist).font(TextStyle.caption).foregroundStyle(colors.muted).lineLimit(1)
                                        }
                                    }
                                    .frame(maxWidth: .infinity, alignment: .leading)
                                }
                                .contentShape(Rectangle())
                            }
                            .buttonStyle(PressStyle(pressed: 0.98))
                            IconButton(.trash, label: "Remove from saved sounds", tint: colors.muted) { library.store.toggleSound(sound: sound) }
                        }
                        .padding(.horizontal, 16)
                        .padding(.vertical, 8)
                    }
                }
                .padding(.bottom, 24)
            }
        }
        .background(colors.ground)
        .toolbar(.hidden, for: .navigationBar)
    }
}
