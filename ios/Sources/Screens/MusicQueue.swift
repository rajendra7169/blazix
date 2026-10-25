import BlazixCore
import SwiftUI
import UIKit

/// A word along the bottom of the queue for a moment, such as a song taken out, with `undo` to put it back where there is one.
private struct QueueWord {
    let id = UUID()
    let text: String
    var undo: (() -> Void)? = nil
}

/// What the repeat key says it does, for those who can't see it lit.
func repeatWords(_ mode: RepeatMode) -> String {
    if mode == RepeatMode.all { return "Repeating the queue" }
    if mode == RepeatMode.one { return "Repeating this song" }
    return "Repeat off"
}

/// The music player's queue, as a music app shows it, in Blazix's own look, as on Android: where the songs come
/// from, how many there are and how long they last together, and a lock; then every song, those played above the
/// one playing, which is lit. A tap plays a song, or pauses and plays on the one playing; a swipe to the right
/// plays it next, a swipe to the left takes it out, with a word to put it back; a hold starts picking many, to
/// play, save, like, download or take out together; with the lock open, a song's handle drags it to a new place.
/// Under the queue, the songs like these that play on after it; along the bottom, shuffle, close and repeat.
struct MusicQueueSheet: View {
    @EnvironmentObject private var sheet: PlayerSheetModel
    @EnvironmentObject private var playback: PagePlayer
    @EnvironmentObject private var library: LibraryModel
    @Environment(\.colors) private var colors
    @Environment(\.appearance) private var appearance
    @Environment(\.dismiss) private var dismiss
    /// Hands over what to do once the queue has gone, such as opening an artist, and closes it.
    let leave: (@escaping () -> Void) -> Void

    @StateObject private var selection = Selection()
    @State private var word: QueueWord?
    @State private var menuFor: VideoData?
    @State private var queueMenu = false
    @State private var pickedMenu = false
    /// What to do once a menu over the queue has gone: another sheet, or leaving the queue.
    @State private var afterMenu: (() -> Void)?
    @State private var saving: [VideoData] = []
    @State private var downloading: [VideoData] = []
    /// The song being dragged by its handle, and how far its row sits from its place, in points.
    @State private var dragging: String?
    @State private var dragged: CGFloat = 0
    /// The finger's last move down, so each step adds only what is new.
    @State private var lastTranslation: CGFloat = 0
    /// Where the finger is on the screen, and where the list shows, for scrolling on near its edges.
    @State private var fingerY: CGFloat = 0
    @State private var viewport: CGRect = .zero
    /// Each row's height once laid out, for when a dragged row has covered half of its neighbour.
    @State private var heights: [String: CGFloat] = [:]
    @State private var scroller = ScrollHandle()

    var body: some View {
        let songs = sheet.songList
        VStack(spacing: 0) {
            if selection.active {
                pickedBar(songs)
            } else {
                heading(songs)
            }
            ZStack(alignment: .bottom) {
                rows(songs)
                // Songs fade into the keys along the bottom rather than being cut off.
                LinearGradient(colors: [colors.surface.opacity(0), colors.surface], startPoint: .top, endPoint: .bottom)
                    .frame(height: 24)
                    .allowsHitTesting(false)
                if let word {
                    wordBar(word)
                        .padding(.bottom, 12)
                        .transition(.opacity)
                }
            }
            .frame(maxHeight: .infinity)
            keys
        }
        .padding(.top, 20)
        .background(colors.surface)
        .presentationDetents([.large])
        .presentationBackground(colors.surface)
        .presentationDragIndicator(.visible)
        .task(id: word?.id) {
            guard word != nil else { return }
            try? await Task.sleep(for: .seconds(4))
            if !Task.isCancelled { withAnimation(.easeOut(duration: 0.2)) { word = nil } }
        }
        // A song gone from the queue is no longer picked.
        .onChange(of: sheet.songs.ids) { _, ids in
            let held = Set(ids)
            if selection.ids.contains(where: { !held.contains($0) }) { selection.pick(selection.ids.filter { held.contains($0) }) }
        }
        .sheet(item: $menuFor, onDismiss: runAfterMenu) { song in
            let ids = sheet.songs.ids
            QueueSongMenu(
                song: song,
                index: ids.firstIndex(of: song.id),
                playing: song.id == sheet.video?.id,
                onSaid: say,
                onTakeOut: { at in takeOut(song, at) },
                then: { action in
                    afterMenu = action
                    menuFor = nil
                },
                leave: leave
            )
        }
        .sheet(isPresented: $queueMenu, onDismiss: runAfterMenu) {
            QueueMenuSheet(canClear: songs.count > 1) { action in
                afterMenu = {
                    switch action {
                    case .save: saving = sheet.songList
                    case .download: downloading = sheet.songList
                    case .clear:
                        sheet.clearSongs()
                        say("Cleared the queue")
                    }
                }
                queueMenu = false
            }
        }
        .sheet(isPresented: $pickedMenu, onDismiss: runAfterMenu) {
            let picked = sheet.songList.filter { selection.ids.contains($0.id) }
            PickedMenuSheet(count: picked.count, allLiked: allLiked(picked)) { action in
                afterMenu = { act(action, on: picked) }
                pickedMenu = false
            }
        }
        .sheet(isPresented: Binding(get: { !saving.isEmpty }, set: { if !$0 { saving = [] } })) {
            AddManySheet(videos: saving.compactMap { $0.item.map { SavedVideo.Companion.shared.from(video: $0) } }, songs: true, suggested: sheet.songsTitle ?? "") {
                saving = []
                selection.clear()
            }
        }
        .sheet(isPresented: Binding(get: { !downloading.isEmpty }, set: { if !$0 { downloading = [] } })) {
            let chosen = downloading
            DownloadManySheet(name: chosen.count == sheet.songList.count ? "the queue" : songsText(chosen.count), load: { chosen.compactMap(\.item) }, songs: true)
                .onDisappear { selection.clear() }
        }
    }

    // MARK: Parts

    /// The queue's top: where its songs come from, how many and how long, the lock, and more for the whole queue.
    private func heading(_ songs: [VideoData]) -> some View {
        let length = songs.reduce(Int64(0)) { $0 + ($1.item?.lengthSeconds?.int64Value ?? 0) }
        let locked = sheet.songsLocked
        return HStack(spacing: 8) {
            VStack(alignment: .leading, spacing: 2) {
                Text(sheet.songsTitle ?? "Your queue")
                    .font(TextStyle.heading)
                    .foregroundStyle(colors.text)
                    .lineLimit(1)
                Text(([songsText(songs.count)] + (length > 0 ? [durationText(length)] : [])).joined(separator: " · "))
                    .font(TextStyle.caption)
                    .foregroundStyle(colors.muted)
                    .lineLimit(1)
            }
            .frame(maxWidth: .infinity, alignment: .leading)
            // The lock as a key whose state shows: lit while open, when songs can be dragged and swiped out.
            Button { sheet.songsLocked.toggle() } label: {
                LineIcon(locked ? .lock : .unlock, size: 20)
                    .foregroundStyle(locked ? colors.muted : colors.accent)
                    .frame(width: 40, height: 40)
                    .background(locked ? colors.raised : colors.accent.opacity(0.18), in: Circle())
                    .contentShape(Circle())
            }
            .buttonStyle(PressStyle(pressed: 0.9))
            .accessibilityLabel(locked ? "Unlock the queue, to move and take out songs" : "Lock the queue")
            IconButton(.dotsUpright, label: "More for the queue") { queueMenu = true }
        }
        .padding(.leading, 20)
        .padding(.trailing, 8)
        .padding(.bottom, 8)
    }

    /// In place of the queue's top while songs are picked: how many, all or none, take them out, and more for them.
    private func pickedBar(_ songs: [VideoData]) -> some View {
        let picked = songs.filter { selection.ids.contains($0.id) }
        let all = !songs.isEmpty && picked.count == songs.count
        return HStack(spacing: 0) {
            IconButton(.close, label: "Stop picking") { selection.clear() }
            Text("\(picked.count) picked")
                .font(TextStyle.title)
                .foregroundStyle(colors.text)
                .padding(.leading, 4)
                .frame(maxWidth: .infinity, alignment: .leading)
            IconButton(.check, label: all ? "Pick none" : "Pick all", tint: all ? colors.accent : nil) {
                if all { selection.clear() } else { selection.pick(songs.map(\.id)) }
            }
            IconButton(.trash, label: "Take these out of the queue") {
                sheet.takeOutSongs(picked.map(\.id))
                // The one playing stays, so it may be one fewer than were picked.
                let gone = picked.filter { $0.id != sheet.video?.id }.count
                if gone > 0 { say("Took out \(songsText(gone))") }
                selection.clear()
            }
            IconButton(.dotsUpright, label: "More for these") { pickedMenu = true }
        }
        .frame(height: 48)
        .padding(.horizontal, 8)
        .padding(.bottom, 8)
    }

    private func rows(_ songs: [VideoData]) -> some View {
        let at = Int(sheet.songs.at)
        let held = Set(songs.map(\.id))
        var seen = Set<String>()
        let radio = sheet.upNext.filter { !held.contains($0.id) && seen.insert($0.id).inserted }
        return ScrollViewReader { proxy in
            ScrollView {
                LazyVStack(spacing: 0) {
                    ForEach(Array(songs.enumerated()), id: \.element.id) { index, song in
                        row(song, index: index, playing: index == at)
                    }
                    if !radio.isEmpty {
                        VStack(alignment: .leading, spacing: 2) {
                            Text("Songs like these").font(TextStyle.title).foregroundStyle(colors.text)
                            Text(sheet.songs.repeatMode == RepeatMode.all ? "They wait while the queue repeats" : "They play on once the queue ends")
                                .font(TextStyle.caption)
                                .foregroundStyle(colors.muted)
                        }
                        .frame(maxWidth: .infinity, alignment: .leading)
                        .padding(EdgeInsets(top: 20, leading: 20, bottom: 6, trailing: 20))
                        ForEach(radio) { song in
                            RadioRow(
                                song: song,
                                onPlay: { sheet.open(song) },
                                onNext: {
                                    sheet.playSongsNext([song])
                                    say("\u{201c}\(song.title)\u{201d} plays next")
                                },
                                onAdd: {
                                    sheet.addToQueue(song)
                                    say("Added \u{201c}\(song.title)\u{201d} to the queue")
                                },
                                onMenu: { menuFor = song }
                            )
                        }
                    }
                }
                .padding(.bottom, 32)
                .background(ScrollProbe(handle: scroller))
            }
            // While a row is dragged, the finger moves the row and not the list.
            .scrollDisabled(dragging != nil)
            .background(GeometryReader { box in
                Color.clear
                    .onAppear { viewport = box.frame(in: .global) }
                    .onChange(of: box.frame(in: .global)) { _, now in viewport = now }
            })
            // It opens with the song before the one playing at the top, the one playing just under it.
            .onAppear { scrollNear(at, songs: songs, proxy: proxy) }
            // Shuffled or back in order, the one playing moves, and the list goes to it.
            .onChange(of: sheet.shuffled) { _, _ in
                withAnimation(.easeInOut(duration: 0.3)) { scrollNear(Int(sheet.songs.at), songs: sheet.songList, proxy: proxy) }
            }
        }
        // Held near the top or bottom, the list scrolls on under the dragged song.
        .task(id: dragging) {
            while dragging != nil, !Task.isCancelled {
                let inside = fingerY - viewport.minY
                let step: CGFloat = inside > viewport.height - Self.edge ? Self.step : (inside < Self.edge ? -Self.step : 0)
                if step != 0 {
                    let moved = scroller.scroll(by: step)
                    if moved != 0 {
                        dragged += moved
                        follow()
                    }
                }
                try? await Task.sleep(nanoseconds: 16_000_000)
            }
        }
    }

    private func scrollNear(_ at: Int, songs: [VideoData], proxy: ScrollViewProxy) {
        let top = max(at - 1, 0)
        if songs.indices.contains(top) { proxy.scrollTo(songs[top].id, anchor: .top) }
    }

    private func row(_ song: VideoData, index: Int, playing: Bool) -> some View {
        let lifted = song.id == dragging
        return QueueRow(
            song: song,
            playing: playing,
            sounding: playing && playback.playing,
            picking: selection.active,
            picked: selection.ids.contains(song.id),
            locked: sheet.songsLocked,
            grip: grip(song.id),
            onTap: {
                if selection.active {
                    selection.toggle(song.id)
                } else if playing {
                    playback.toggle()
                } else {
                    sheet.playSongAt(index)
                }
            },
            onHold: { if !selection.active { selection.toggle(song.id) } },
            onMenu: { menuFor = song },
            onPlayNext: {
                guard let at = sheet.songs.ids.firstIndex(of: song.id) else { return }
                sheet.playSongNext(at)
                say("\u{201c}\(song.title)\u{201d} plays next")
            },
            onTakeOut: {
                guard let at = sheet.songs.ids.firstIndex(of: song.id) else { return }
                takeOut(song, at)
            }
        )
        .background(GeometryReader { box in
            Color.clear
                .onAppear { heights[song.id] = box.size.height }
                .onChange(of: box.size.height) { _, now in heights[song.id] = now }
        })
        .offset(y: lifted ? dragged : 0)
        .shadow(color: .black.opacity(lifted ? 0.35 : 0), radius: lifted ? 10 : 0, y: lifted ? 4 : 0)
        .zIndex(lifted ? 1 : 0)
        // The others make room smoothly; the lifted one stays under the finger.
        .animation(lifted ? nil : appearance.moving(Motion.quick), value: index)
        .id(song.id)
    }

    /// The handle's drag: the row lifts and follows the finger, swapping places as it goes.
    private func grip(_ id: String) -> some Gesture {
        DragGesture(minimumDistance: 0, coordinateSpace: .global)
            .onChanged { value in
                if dragging != id {
                    // A touch that hasn't moved yet doesn't lift the row, so a tap on the handle does nothing.
                    guard abs(value.translation.height) > 2 else { return }
                    UIImpactFeedbackGenerator(style: .medium).impactOccurred()
                    dragging = id
                    dragged = 0
                    lastTranslation = 0
                }
                dragged += value.translation.height - lastTranslation
                lastTranslation = value.translation.height
                fingerY = value.location.y
                follow()
            }
            .onEnded { _ in
                withAnimation(appearance.moving(Motion.quick)) {
                    dragging = nil
                    dragged = 0
                }
                lastTranslation = 0
            }
    }

    /// The dragged song swaps places with a neighbour once it has covered half of it.
    private func follow() {
        guard let id = dragging else { return }
        for _ in 0..<40 {
            let ids = sheet.songs.ids
            guard let at = ids.firstIndex(of: id) else { return }
            if at + 1 < ids.count {
                let below = heights[ids[at + 1]] ?? Self.rowGuess
                if dragged > below / 2 {
                    sheet.moveSong(from: at, to: at + 1)
                    dragged -= below
                    continue
                }
            }
            if at > 0 {
                let above = heights[ids[at - 1]] ?? Self.rowGuess
                if dragged < -above / 2 {
                    sheet.moveSong(from: at, to: at - 1)
                    dragged += above
                    continue
                }
            }
            return
        }
    }

    /// The same keys as the player's own row, each lit while what it does is on.
    private var keys: some View {
        let mode = sheet.songs.repeatMode
        return HStack(spacing: 0) {
            Spacer(minLength: 0)
            QueueKey(glyph: .shuffle, label: "Shuffle", lit: sheet.shuffled) { sheet.shuffleUpNext(!sheet.shuffled) }
            Spacer(minLength: 0)
            QueueKey(glyph: .down, label: "Close") { dismiss() }
            Spacer(minLength: 0)
            QueueKey(glyph: mode == RepeatMode.one ? .loopOne : .loop, label: "Repeat", lit: mode != RepeatMode.off, description: repeatWords(mode)) {
                sheet.repeatNext()
                playback.setLooping(sheet.looping)
            }
            Spacer(minLength: 0)
        }
        .padding(.top, 4)
        .padding(.bottom, 8)
    }

    /// For a moment along the bottom of the queue: what was just done, with Undo where it can be put back.
    private func wordBar(_ said: QueueWord) -> some View {
        HStack(spacing: 0) {
            Text(said.text)
                .font(TextStyle.label)
                .foregroundStyle(colors.text)
                .lineLimit(2)
                .padding(.vertical, 8)
                .frame(maxWidth: .infinity, alignment: .leading)
            if let undo = said.undo {
                Button {
                    undo()
                    withAnimation(.easeOut(duration: 0.2)) { word = nil }
                } label: {
                    Text("Undo")
                        .font(TextStyle.label)
                        .foregroundStyle(colors.accent)
                        .padding(.horizontal, 12)
                        .padding(.vertical, 8)
                        .contentShape(Capsule())
                }
                .buttonStyle(PressStyle())
            }
        }
        .padding(.leading, 16)
        .padding(.trailing, 6)
        .padding(.vertical, 6)
        .background(colors.raised, in: RoundedRectangle(cornerRadius: 14, style: .continuous))
        .shadow(color: .black.opacity(0.3), radius: 6, y: 2)
        .padding(.horizontal, 20)
    }

    // MARK: Doing

    private func say(_ text: String, undo: (() -> Void)? = nil) {
        withAnimation(.easeOut(duration: 0.2)) { word = QueueWord(text: text, undo: undo) }
    }

    private func takeOut(_ song: VideoData, _ index: Int) {
        sheet.takeOutSongs([song.id])
        say("Took out \u{201c}\(song.title)\u{201d}") { sheet.putBackSong(song, at: index) }
    }

    private func runAfterMenu() {
        let next = afterMenu
        afterMenu = nil
        next?()
    }

    private func allLiked(_ picked: [VideoData]) -> Bool {
        !picked.isEmpty && picked.allSatisfy { library.state.isLiked(id: $0.id) }
    }

    private func act(_ action: PickedAction, on picked: [VideoData]) {
        switch action {
        case .play, .shuffle:
            sheet.playQueue(picked, shuffle: action == .shuffle, title: "Picked songs")
            selection.clear()
        case .next:
            sheet.playSongsNext(picked)
            say("\(songsText(picked.count)) play next")
            selection.clear()
        case .save:
            saving = picked
        case .like:
            // All liked, it takes them all out of Liked; else it likes those not liked yet.
            let all = allLiked(picked)
            for song in picked where library.state.isLiked(id: song.id) == all {
                if let item = song.item { library.store.toggleLike(video: SavedVideo.Companion.shared.from(video: item)) }
            }
            say(all ? "Took \(songsText(picked.count)) out of Liked" : "Liked \(songsText(picked.count))")
        case .download:
            downloading = picked
        }
    }

    /// How near the top or bottom a dragged song scrolls the list, and how far each step goes, in points.
    private static let edge: CGFloat = 56
    private static let step: CGFloat = 7
    /// A row's height before it has been laid out.
    private static let rowGuess: CGFloat = 64
}

/// An icon with its word under it, as along the bottom of the music player and its queue; lit while what it does is on.
private struct QueueKey: View {
    @Environment(\.colors) private var colors
    let glyph: Glyph
    let label: String
    var lit = false
    var description: String? = nil
    let action: () -> Void

    var body: some View {
        Button(action: action) {
            VStack(spacing: 4) {
                LineIcon(glyph, size: 22)
                Text(label).font(TextStyle.caption)
            }
            .foregroundStyle(lit ? colors.accent : colors.text)
            .padding(.horizontal, 14)
            .padding(.vertical, 6)
            .contentShape(RoundedRectangle(cornerRadius: Corners.small, style: .continuous))
        }
        .buttonStyle(PressStyle())
        .accessibilityLabel(description ?? label)
    }
}

/// One song of the queue: its picture, lit with the playing mark when it is the one playing, its name and artist
/// and length, and its menu, with the handle to drag it while the queue is unlocked, or, while picking, a tick.
/// Swiped to the right it plays next, the one playing excepted; swiped to the left, unlocked, it is taken out.
private struct QueueRow<Grip: Gesture>: View {
    @Environment(\.colors) private var colors
    let song: VideoData
    let playing: Bool
    let sounding: Bool
    let picking: Bool
    let picked: Bool
    let locked: Bool
    let grip: Grip
    let onTap: () -> Void
    let onHold: () -> Void
    let onMenu: () -> Void
    let onPlayNext: () -> Void
    let onTakeOut: () -> Void

    /// How far the row is swiped, and whether the finger moved sideways, once that is known.
    @State private var offset: CGFloat = 0
    @State private var sideways: Bool?
    @State private var width: CGFloat = 1

    var body: some View {
        let canPlayNext = !playing && !picking
        let canTakeOut = !playing && !picking && !locked
        ZStack {
            // What the swipe does shows under the row as it moves: play next from the left, take out from the right.
            if offset != 0 {
                let next = offset > 0
                HStack(spacing: 10) {
                    if !next { Spacer(minLength: 0) }
                    LineIcon(next ? .queue : .trash, size: 20)
                    Text(next ? "Play next" : "Take out").font(TextStyle.label)
                    if next { Spacer(minLength: 0) }
                }
                .foregroundStyle(next ? colors.accent : colors.text)
                .padding(.horizontal, 24)
                .frame(maxWidth: .infinity, maxHeight: .infinity)
                .background(next ? colors.accent.opacity(0.16) : colors.raised)
            }
            content
                .background(colors.surface)
                .offset(x: offset)
        }
        .background(GeometryReader { box in
            Color.clear
                .onAppear { width = max(box.size.width, 1) }
                .onChange(of: box.size.width) { _, now in width = max(now, 1) }
        })
        .simultaneousGesture(
            DragGesture(minimumDistance: 14)
                .onChanged { value in
                    if sideways == nil { sideways = abs(value.translation.width) > abs(value.translation.height) }
                    guard sideways == true else { return }
                    offset = min(max(value.translation.width, canTakeOut ? -width : 0), canPlayNext ? width : 0)
                }
                .onEnded { _ in
                    defer { sideways = nil }
                    guard sideways == true else { return }
                    if offset > width * Self.share && canPlayNext {
                        onPlayNext()
                        withAnimation(.spring(response: 0.3, dampingFraction: 0.86)) { offset = 0 }
                    } else if offset < -width * Self.share && canTakeOut {
                        withAnimation(.easeOut(duration: 0.16)) { offset = -width }
                        DispatchQueue.main.asyncAfter(deadline: .now() + 0.16) {
                            onTakeOut()
                            offset = 0
                        }
                    } else {
                        withAnimation(.spring(response: 0.3, dampingFraction: 0.86)) { offset = 0 }
                    }
                }
        )
    }

    private var content: some View {
        HStack(spacing: 12) {
            ZStack {
                RemotePicture(url: song.picture, points: 48, placeholder: colors.raised)
                if playing {
                    colors.scrim.opacity(0.55)
                    LineIcon(sounding ? .playing : .pause, size: 20).foregroundStyle(colors.accent)
                }
            }
            .frame(width: 48, height: 48)
            .clipShape(RoundedRectangle(cornerRadius: Corners.small, style: .continuous))
            .accessibilityLabel(playing ? (sounding ? "Playing" : "Paused") : "")
            VStack(alignment: .leading, spacing: 2) {
                Text(song.title)
                    .font(TextStyle.label)
                    .foregroundStyle(playing ? colors.accent : colors.text)
                    .lineLimit(1)
                Text(details(song))
                    .font(TextStyle.caption)
                    .foregroundStyle(colors.muted)
                    .lineLimit(1)
            }
            .frame(maxWidth: .infinity, alignment: .leading)
            if picking {
                ZStack {
                    Circle().fill(picked ? colors.accent : Color.clear)
                    Circle().strokeBorder(picked ? colors.accent : colors.muted, lineWidth: 2)
                    if picked { LineIcon(.check, size: 15).foregroundStyle(colors.onAccent) }
                }
                .frame(width: 24, height: 24)
                .padding(.trailing, 12)
                .accessibilityLabel(picked ? "Picked" : "Pick")
            } else {
                IconButton(.dotsUpright, label: "More for this song", tint: colors.muted, action: onMenu)
                if !locked {
                    LineIcon(.grip, size: 20)
                        .foregroundStyle(colors.muted)
                        .frame(width: 36, height: 48)
                        .contentShape(Rectangle())
                        .gesture(grip)
                        .accessibilityLabel("Drag to move")
                }
            }
        }
        .padding(EdgeInsets(top: 6, leading: 20, bottom: 6, trailing: 4))
        .background(playing ? colors.accent.opacity(0.10) : Color.clear)
        .contentShape(Rectangle())
        .onTapGesture(perform: onTap)
        .onLongPressGesture(minimumDuration: 0.45) {
            UIImpactFeedbackGenerator(style: .medium).impactOccurred()
            onHold()
        }
    }

    /// How far across a swipe goes, as a share of the row, before it plays the song next or takes it out.
    private static var share: CGFloat { 0.4 }
}

/// A song's artist and length, where they are known.
private func details(_ song: VideoData) -> String {
    var parts: [String] = []
    if let artist = song.channel, !artist.isEmpty { parts.append(artist) }
    if let length = song.item?.lengthSeconds { parts.append(durationText(length.int64Value)) }
    return parts.joined(separator: " · ")
}

/// A song of the radio after the queue: a tap plays it now, and its keys play it next or put it at the end of the queue.
private struct RadioRow: View {
    @Environment(\.colors) private var colors
    let song: VideoData
    let onPlay: () -> Void
    let onNext: () -> Void
    let onAdd: () -> Void
    let onMenu: () -> Void

    var body: some View {
        HStack(spacing: 12) {
            RemotePicture(url: song.picture, points: 48, placeholder: colors.raised)
                .frame(width: 48, height: 48)
                .clipShape(RoundedRectangle(cornerRadius: Corners.small, style: .continuous))
            VStack(alignment: .leading, spacing: 2) {
                Text(song.title).font(TextStyle.label).foregroundStyle(colors.text).lineLimit(1)
                Text(details(song)).font(TextStyle.caption).foregroundStyle(colors.muted).lineLimit(1)
            }
            .frame(maxWidth: .infinity, alignment: .leading)
            IconButton(.queue, label: "Play next", tint: colors.muted, action: onNext)
            IconButton(.queueAdd, label: "Add to queue", tint: colors.muted, action: onAdd)
        }
        .padding(EdgeInsets(top: 6, leading: 20, bottom: 6, trailing: 4))
        .contentShape(Rectangle())
        .onTapGesture(perform: onPlay)
        .onLongPressGesture(minimumDuration: 0.45, perform: onMenu)
    }
}

/// A row of a menu over the queue: an icon and what it does.
private struct QueueMenuRow: View {
    @Environment(\.colors) private var colors
    let glyph: Glyph
    let title: String
    let action: () -> Void

    init(_ glyph: Glyph, _ title: String, action: @escaping () -> Void) {
        self.glyph = glyph
        self.title = title
        self.action = action
    }

    var body: some View {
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

/// More for one song of the queue, or of the songs like these after it: like it, start its radio, play it next or
/// put it in the queue, save it to a playlist, download it, go to its artist, share it, or take it out.
private struct QueueSongMenu: View {
    private enum Step { case menu, save, download }

    @EnvironmentObject private var sheet: PlayerSheetModel
    @EnvironmentObject private var library: LibraryModel
    @Environment(\.colors) private var colors
    @Environment(\.open) private var open
    let song: VideoData
    /// Where it is in the queue; nil for a song of the radio.
    let index: Int?
    let playing: Bool
    let onSaid: (String, (() -> Void)?) -> Void
    let onTakeOut: (Int) -> Void
    /// Hands over what to do once the menu has gone, and closes it.
    let then: (@escaping () -> Void) -> Void
    /// Hands over what to do once the queue itself has gone, and closes it.
    let leave: (@escaping () -> Void) -> Void
    @State private var step = Step.menu

    var body: some View {
        switch step {
        case .save:
            if let item = song.item { SaveSheet(video: SavedVideo.Companion.shared.from(video: item)) }
        case .download:
            if let item = song.item { DownloadSheet(video: item) }
        case .menu:
            menu
        }
    }

    private var menu: some View {
        let liked = library.state.isLiked(id: song.id)
        return FitScroll {
            VStack(alignment: .leading, spacing: 0) {
                HStack(spacing: 14) {
                    RemotePicture(url: song.picture, points: 52, placeholder: colors.raised)
                        .frame(width: 52, height: 52)
                        .clipShape(RoundedRectangle(cornerRadius: Corners.small, style: .continuous))
                    VStack(alignment: .leading, spacing: 2) {
                        Text(song.title).font(TextStyle.title).foregroundStyle(colors.text).lineLimit(1)
                        if let artist = song.channel {
                            Text(artist).font(TextStyle.caption).foregroundStyle(colors.muted).lineLimit(1)
                        }
                    }
                    .frame(maxWidth: .infinity, alignment: .leading)
                }
                .padding(.horizontal, 20)
                .padding(.vertical, 8)
                QueueMenuRow(liked ? .heartFilled : .heart, liked ? "Take out of Liked" : "Like") {
                    if let item = song.item { library.store.toggleLike(video: SavedVideo.Companion.shared.from(video: item)) }
                    then {}
                }
                QueueMenuRow(.mix, "Start radio") { then { sheet.startRadio(song) } }
                if !playing {
                    QueueMenuRow(.queue, "Play next") {
                        if let index { sheet.playSongNext(index) } else { sheet.playSongsNext([song]) }
                        let title = song.title
                        then { onSaid("\u{201c}\(title)\u{201d} plays next", nil) }
                    }
                }
                if index == nil {
                    QueueMenuRow(.queueAdd, "Add to queue") {
                        sheet.addToQueue(song)
                        let title = song.title
                        then { onSaid("Added \u{201c}\(title)\u{201d} to the queue", nil) }
                    }
                }
                QueueMenuRow(.save, "Save to a playlist") { step = .save }
                QueueMenuRow(.offline, "Download") { step = .download }
                if let artist = song.item?.channelId {
                    QueueMenuRow(.person, "Go to the artist") {
                        let name = song.channel
                        then {
                            leave {
                                sheet.minimize()
                                open(.musicArtist(id: artist, name: name))
                            }
                        }
                    }
                }
                QueueMenuRow(.share, "Share") {
                    let link = "https://music.youtube.com/watch?v=\(song.id)"
                    then { openShareSheet(for: link) }
                }
                if let index, !playing {
                    QueueMenuRow(.trash, "Take out of the queue") { then { onTakeOut(index) } }
                }
            }
            .padding(.top, 20)
            .padding(.bottom, 16)
        }
        // Rises only as high as what it holds, as every sheet does.
        .fitsSheet(colors.surface)
    }
}

/// What the menu for the whole queue does.
private enum QueueAction { case save, download, clear }

/// More for the whole queue: save it to a playlist, download it, or clear it. A hold on a song picks songs from it.
private struct QueueMenuSheet: View {
    @Environment(\.colors) private var colors
    let canClear: Bool
    let pick: (QueueAction) -> Void

    var body: some View {
        VStack(alignment: .leading, spacing: 0) {
            Text("The queue")
                .font(TextStyle.title)
                .foregroundStyle(colors.text)
                .padding(.horizontal, 20)
                .padding(.vertical, 6)
            QueueMenuRow(.save, "Save the queue to a playlist") { pick(.save) }
            QueueMenuRow(.offline, "Download the queue") { pick(.download) }
            if canClear { QueueMenuRow(.trash, "Clear the queue") { pick(.clear) } }
        }
        .padding(.top, 20)
        .padding(.bottom, 12)
        // Rises only as high as what it holds, as every sheet does.
        .fitsSheet(colors.surface)
    }
}

/// What the menu for the songs picked does.
private enum PickedAction { case play, shuffle, next, save, like, download }

/// More for the songs picked: play or shuffle them, play them next, save them, like them, or download them.
private struct PickedMenuSheet: View {
    @Environment(\.colors) private var colors
    let count: Int
    let allLiked: Bool
    let pick: (PickedAction) -> Void

    var body: some View {
        VStack(alignment: .leading, spacing: 0) {
            Text(songsText(count))
                .font(TextStyle.title)
                .foregroundStyle(colors.text)
                .padding(.horizontal, 20)
                .padding(.vertical, 6)
            if count > 0 {
                QueueMenuRow(.play, "Play these") { pick(.play) }
                QueueMenuRow(.shuffle, "Shuffle these") { pick(.shuffle) }
                QueueMenuRow(.queue, "Play next") { pick(.next) }
                QueueMenuRow(.plus, "Save to a playlist") { pick(.save) }
                QueueMenuRow(allLiked ? .heartFilled : .heart, allLiked ? "Take all out of Liked" : "Like all") { pick(.like) }
                QueueMenuRow(.offline, "Download these") { pick(.download) }
            }
        }
        .padding(.top, 20)
        .padding(.bottom, 12)
        // Rises only as high as what it holds, as every sheet does.
        .fitsSheet(colors.surface)
    }
}
