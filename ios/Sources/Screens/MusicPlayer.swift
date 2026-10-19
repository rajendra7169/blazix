import AVKit
import BlazixCore
import SwiftUI

/// A song in the player, laid out as a music player: its square picture, its name with a
/// heart, its artists, a bold seek bar, then shuffle, previous, play, next and repeat, and
/// under them the queue, the words and the sleep timer. The words show in place of the
/// picture, lighting up in time when they are timed. It lies over the song's video, which
/// plays on underneath for the sound, the mini player and picture in picture.
struct MusicPlayerPage<Pull: Gesture>: View {
    @EnvironmentObject private var sheet: PlayerSheetModel
    @EnvironmentObject private var playback: PlaybackModel
    @EnvironmentObject private var library: LibraryModel
    @Environment(\.colors) private var colors
    @Environment(\.open) private var open
    let video: VideoData
    /// How tall the status bar is, which the page's top keeps clear of.
    let top: CGFloat
    /// The pull that puts the player away, the same as on a video.
    let pull: Pull
    /// The player's settings, where the sleep timer is.
    let onSettings: () -> Void

    @State private var words = false
    @State private var lyrics: Lyrics?
    @State private var queueOpen = false
    @State private var menuOpen = false
    @State private var sleeping = false
    /// What to do once the song's menu has gone: share it, open the artist, or the player's settings.
    @State private var afterMenu: (() -> Void)?

    var body: some View {
        let showWords = words && lyrics != nil
        VStack(spacing: 0) {
            topRow
                .padding(.top, 4)
                .contentShape(Rectangle())
                .gesture(pull)
            // The picture, or the words in its place.
            GeometryReader { box in
                let side = min(box.size.width, box.size.height)
                ZStack {
                    if showWords, let lyrics {
                        LyricsView(lyrics: lyrics, positionMs: Int64(position * 1000), durationMs: Int64(duration * 1000)) { ms in playback.seek(to: Double(ms) / 1000) }
                            .transition(.opacity)
                    } else {
                        // Decoded at one size whatever the room, so a first pass with no room yet can't leave it blurred.
                        RemotePicture(url: video.picture, points: 360, placeholder: colors.surface)
                            .frame(width: side, height: side)
                            .clipShape(RoundedRectangle(cornerRadius: 20, style: .continuous))
                            .shadow(color: Color.black.opacity(0.35), radius: 18, y: 8)
                            .onTapGesture { if lyrics != nil { words = true } }
                            .transition(.opacity)
                    }
                }
                .frame(width: box.size.width, height: box.size.height)
                .animates(.easeInOut(duration: 0.25), value: showWords)
            }
            .padding(.vertical, 20)
            .contentShape(Rectangle())
            // The words scroll under the finger; the picture pulls the player away.
            .gesture(pull, including: showWords ? .subviews : .all)
            controls
                .contentShape(Rectangle())
                .gesture(pull)
        }
        .padding(.top, top)
        .padding(.horizontal, 24)
        .frame(maxWidth: .infinity, maxHeight: .infinity)
        // Solid first, so the video playing underneath never shows through the warm top.
        .background {
            ZStack {
                colors.ground
                LinearGradient(colors: [colors.accent.opacity(0.32), colors.ground, colors.ground], startPoint: .top, endPoint: .bottom)
            }
            .ignoresSafeArea()
        }
        .onChange(of: video.id) { _, _ in words = false }
        .task(id: video.id) {
            lyrics = nil
            let item = video.item
            let found = (try? await Services.engine.music.lyrics(
                videoId: video.id,
                title: video.title,
                artist: video.channel ?? "",
                album: item?.publishedText,
                seconds: item?.lengthSeconds
            )) ?? nil
            if !Task.isCancelled { lyrics = found }
        }
        .sheet(isPresented: $queueOpen) { UpNextSheet() }
        .sheet(isPresented: $sleeping) { SleepTimerSheet() }
        // What the menu asks for happens once it has gone, so a share sheet or another screen isn't put away with it.
        .sheet(isPresented: $menuOpen, onDismiss: {
            let next = afterMenu
            afterMenu = nil
            next?()
        }) {
            MusicMenuSheet(video: video, onSettings: onSettings) { action in
                afterMenu = action
                menuOpen = false
            }
        }
    }

    // MARK: Parts

    /// Down to the mini player, what is playing, and the song's menu.
    private var topRow: some View {
        HStack(spacing: 0) {
            PageButton(glyph: .down, label: "Minimise") { sheet.minimize() }
            VStack(spacing: 0) {
                Text("PLAYING")
                    .font(TextStyle.caption)
                    .tracking(1.5)
                    .foregroundStyle(colors.muted)
                Text(video.item?.publishedText ?? "Music")
                    .font(TextStyle.label)
                    .foregroundStyle(colors.text)
                    .lineLimit(1)
            }
            .frame(maxWidth: .infinity)
            PageButton(glyph: .dots, label: "More") { menuOpen = true }
        }
    }

    /// The name and the heart, the seek bar and the times, the transport, and the row under it.
    private var controls: some View {
        let liked = library.state.isLiked(id: video.id)
        return VStack(spacing: 0) {
            HStack(spacing: 0) {
                VStack(alignment: .leading, spacing: 2) {
                    Text(video.title)
                        .font(Typeface.display(22))
                        .foregroundStyle(colors.text)
                        .lineLimit(1)
                    Text(video.channel ?? "")
                        .font(TextStyle.body)
                        .foregroundStyle(colors.text.opacity(0.7))
                        .lineLimit(1)
                        .onTapGesture {
                            guard let artist = video.item?.channelId else { return }
                            sheet.minimize()
                            open(.musicArtist(id: artist, name: video.channel))
                        }
                }
                .frame(maxWidth: .infinity, alignment: .leading)
                PageButton(glyph: liked ? .heartFilled : .heart, label: liked ? "Liked" : "Like", tint: liked ? colors.accent : colors.text) {
                    if let item = video.item {
                        library.store.toggleLike(video: SavedVideo.Companion.shared.from(video: item))
                    }
                }
            }
            Spacer().frame(height: 10)
            SeekBar(position: position, duration: duration, playing: playing, style: SeekBarStyle.bold, onPage: true) { seconds in
                playback.seek(to: seconds)
            }
            HStack(spacing: 0) {
                Text(durationText(Int64(position))).font(TextStyle.caption).foregroundStyle(colors.muted)
                Spacer(minLength: 0)
                Text(duration > 0 ? durationText(Int64(duration)) : "").font(TextStyle.caption).foregroundStyle(colors.muted)
            }
            Spacer().frame(height: 14)
            HStack(spacing: 0) {
                PageButton(glyph: .shuffle, label: sheet.shuffled ? "Shuffle off" : "Shuffle", tint: sheet.shuffled ? colors.accent : colors.text) {
                    sheet.shuffleUpNext(!sheet.shuffled)
                }
                Spacer(minLength: 0)
                PageButton(glyph: .previous, label: "Previous", size: 30) {
                    // Partway in, it starts the song again; at its start it goes back to the one before.
                    if playback.position > 3 || !sheet.hasPrevious { playback.seek(to: 0) } else { sheet.previous() }
                }
                Spacer(minLength: 0)
                Button { playback.toggle() } label: {
                    LineIcon(playing ? .pause : .play, size: 32)
                        .foregroundStyle(colors.onAccent)
                        .frame(width: 72, height: 72)
                        .background(colors.accent, in: Circle())
                        .contentShape(Circle())
                }
                .buttonStyle(PressStyle(pressed: 0.94))
                .accessibilityLabel(playing ? "Pause" : "Play")
                Spacer(minLength: 0)
                PageButton(glyph: .next, label: "Next", size: 30) { sheet.advance() }
                Spacer(minLength: 0)
                PageButton(glyph: .loop, label: sheet.looping ? "Repeat off" : "Repeat this song", tint: sheet.looping ? colors.accent : colors.text) {
                    sheet.looping.toggle()
                    playback.setLooping(sheet.looping)
                }
            }
            Spacer().frame(height: 18)
            // The same four keys as Blazify's player: what plays next, sending the sound elsewhere,
            // the sleep timer, and the words.
            HStack(spacing: 0) {
                Spacer(minLength: 0)
                LabelButton(glyph: .queue, label: "Up next") { queueOpen = true }
                Spacer(minLength: 0)
                CastLabelButton()
                Spacer(minLength: 0)
                LabelButton(glyph: .moon, label: sheet.sleep.atEnd ? "End of song" : sheet.sleep.minutes.map { "\($0) min" } ?? "Sleep") { sleeping = true }
                Spacer(minLength: 0)
                LabelButton(glyph: .lyrics, label: lyrics == nil ? "No lyrics" : (words ? "Picture" : "Lyrics"), enabled: lyrics != nil) { words.toggle() }
                Spacer(minLength: 0)
            }
            .padding(.bottom, 12)
        }
    }

    // MARK: Where the song is

    /// True while this song is the one the player has.
    private var mine: Bool { playback.id == video.id }
    private var position: Double { mine ? playback.position : 0 }
    private var duration: Double { mine ? playback.duration : 0 }
    private var playing: Bool { mine && playback.playing }
}

/// A round icon button on the music player, with room around it for a thumb.
private struct PageButton: View {
    @Environment(\.colors) private var colors
    let glyph: Glyph
    let label: String
    var size: CGFloat = 24
    var tint: Color? = nil
    let action: () -> Void

    var body: some View {
        Button(action: action) {
            LineIcon(glyph, size: size)
                .foregroundStyle(tint ?? colors.text)
                .frame(width: 48, height: 48)
                .contentShape(Circle())
        }
        .buttonStyle(PressStyle(pressed: 0.9))
        .accessibilityLabel(label)
    }
}

/// An icon with its word under it, for the row under the transport; faint when it can't be used.
private struct LabelButton: View {
    @Environment(\.colors) private var colors
    let glyph: Glyph
    let label: String
    var enabled = true
    let action: () -> Void

    var body: some View {
        let ink = enabled ? colors.text : colors.faint
        Button(action: action) {
            VStack(spacing: 4) {
                LineIcon(glyph, size: 22)
                Text(label).font(TextStyle.caption)
            }
            .foregroundStyle(ink)
            .padding(.horizontal, 14)
            .padding(.vertical, 6)
            .contentShape(RoundedRectangle(cornerRadius: Corners.small, style: .continuous))
        }
        .buttonStyle(PressStyle())
        .disabled(!enabled)
    }
}

/// Cast, with its word under it: the system's own choice of where the sound plays, such as AirPlay
/// speakers and TVs. The system's picker lies over the label, unseen, and takes the tap.
private struct CastLabelButton: View {
    @Environment(\.colors) private var colors

    var body: some View {
        VStack(spacing: 4) {
            LineIcon(.cast, size: 22)
            Text("Cast").font(TextStyle.caption)
        }
        .foregroundStyle(colors.text)
        .padding(.horizontal, 14)
        .padding(.vertical, 6)
        .overlay { RoutePicker() }
        .accessibilityElement(children: .ignore)
        .accessibilityLabel("Cast")
        .accessibilityAddTraits(.isButton)
    }
}

/// The system's AirPlay picker with its own icon hidden, to lie over a label of the app's.
private struct RoutePicker: UIViewRepresentable {
    func makeUIView(context: Context) -> AVRoutePickerView {
        let picker = AVRoutePickerView()
        picker.tintColor = .clear
        picker.activeTintColor = .clear
        return picker
    }

    func updateUIView(_ view: AVRoutePickerView, context: Context) {}
}

/// Lines light up a moment early, so the eye is there as the word is sung.
private let leadMs: Int64 = 300

/// The words of the song. Timed lines light up as they are sung and keep the one being
/// sung in view; a tap on a line jumps the song there. Words with no times are spread over
/// the song and follow it by estimate; with no length to spread them over, they scroll as they are.
private struct LyricsView: View {
    @Environment(\.colors) private var colors
    let lyrics: Lyrics
    /// Where the song is, in milliseconds.
    let positionMs: Int64
    /// How long the song is, in milliseconds; 0 when not known.
    let durationMs: Int64
    let onSeek: (Int64) -> Void

    var body: some View {
        // Words with no times follow the song too: their lines are spread over it, from just after
        // the start to just before the end, so they light up and scroll along by themselves.
        let lines = lyrics.synced ? lyrics.lines.map { TimedLine(atMs: $0.atMs, text: $0.text) } : spreadOver(lyrics.text ?? "", durationMs)
        if !lines.isEmpty && (lyrics.synced || durationMs > 0) {
            timed(lines)
        } else {
            ScrollView(showsIndicators: false) {
                VStack(alignment: .leading, spacing: 0) {
                    Text(lyrics.text ?? "")
                        .font(Typeface.sans(17))
                        .lineSpacing(9)
                        .foregroundStyle(colors.text)
                    if let from = lyrics.source {
                        Text(from).font(TextStyle.caption).foregroundStyle(colors.muted).padding(.top, 16)
                    }
                }
                .frame(maxWidth: .infinity, alignment: .leading)
                .padding(.vertical, 24)
            }
        }
    }

    private func timed(_ lines: [TimedLine]) -> some View {
        let now = lines.lastIndex { $0.atMs <= positionMs + leadMs } ?? 0
        return ScrollViewReader { reader in
            ScrollView(showsIndicators: false) {
                VStack(alignment: .leading, spacing: 14) {
                    ForEach(Array(lines.enumerated()), id: \.offset) { index, line in
                        let sung = index == now
                        Button { onSeek(line.atMs) } label: {
                            Text(line.text.trimmingCharacters(in: .whitespacesAndNewlines).isEmpty ? "♪" : line.text)
                                .font(Typeface.display(22, weight: sung ? 700 : 500))
                                .foregroundStyle(sung ? colors.text : colors.text.opacity(index < now ? 0.35 : 0.5))
                                .multilineTextAlignment(.leading)
                                .frame(maxWidth: .infinity, alignment: .leading)
                                .padding(.vertical, 2)
                                .contentShape(Rectangle())
                        }
                        .buttonStyle(.plain)
                        .id(index)
                    }
                    if let from = lyrics.source {
                        Text(lyrics.synced ? "Words from \(from)" : "Words from \(from), following the song by estimate")
                            .font(TextStyle.caption)
                            .foregroundStyle(colors.muted)
                            .padding(.top, 16)
                    }
                }
                .padding(.vertical, 24)
            }
            // The line being sung stays in view, two lines down from the top.
            .onChange(of: now) { _, line in
                withAnimation(.easeInOut(duration: 0.3)) { reader.scrollTo(max(line - 2, 0), anchor: .top) }
            }
            .onAppear {
                DispatchQueue.main.async { reader.scrollTo(max(now - 2, 0), anchor: .top) }
            }
        }
    }
}

/// One line of a song's words and when it is sung, in milliseconds.
private struct TimedLine {
    let atMs: Int64
    let text: String
}

/// Untimed `text` as lines spread evenly over a song of `durationMs`, from a little after its start to
/// a little before its end, blank lines taking no time; empty when the length isn't known.
private func spreadOver(_ text: String, _ durationMs: Int64) -> [TimedLine] {
    var lines = text.split(omittingEmptySubsequences: false, whereSeparator: { $0.isNewline }).map { $0.trimmingCharacters(in: .whitespaces) }
    while lines.first?.isEmpty == true { lines.removeFirst() }
    while lines.last?.isEmpty == true { lines.removeLast() }
    let sung = lines.filter { !$0.isEmpty }.count
    guard durationMs > 0, sung > 0 else { return [] }
    let step = Double(durationMs) * (spreadTo - spreadFrom) / Double(sung)
    var at = Double(durationMs) * spreadFrom
    return lines.map { line in
        defer { if !line.isEmpty { at += step } }
        return TimedLine(atMs: Int64(at), text: line)
    }
}

/// Where untimed words start and end, as shares of the song: most songs open and close with music.
private let spreadFrom = 0.06
private let spreadTo = 0.94

/// What plays next: the songs asked for, then the radio; a tap plays one now.
private struct UpNextSheet: View {
    @EnvironmentObject private var sheet: PlayerSheetModel
    @Environment(\.colors) private var colors
    @Environment(\.dismiss) private var dismiss

    var body: some View {
        VStack(alignment: .leading, spacing: 0) {
            Text("Up next")
                .font(TextStyle.heading)
                .foregroundStyle(colors.text)
                .padding(.horizontal, 20)
                .padding(.vertical, 4)
            Text(sheet.queue.isEmpty ? "Songs like this one, without end" : "\(sheet.queue.count) asked for, then songs like these")
                .font(TextStyle.caption)
                .foregroundStyle(colors.muted)
                .padding(.horizontal, 20)
            ScrollView {
                LazyVStack(spacing: 8) {
                    ForEach(coming) { video in
                        Button {
                            sheet.open(video)
                            dismiss()
                        } label: {
                            HStack(spacing: 12) {
                                RemotePicture(url: video.picture, points: 48, placeholder: colors.raised)
                                    .frame(width: 48, height: 48)
                                    .clipShape(RoundedRectangle(cornerRadius: Corners.small, style: .continuous))
                                VStack(alignment: .leading, spacing: 0) {
                                    Text(video.title).font(TextStyle.label).foregroundStyle(colors.text).lineLimit(1)
                                    Text(video.channel ?? "").font(TextStyle.caption).foregroundStyle(colors.muted).lineLimit(1)
                                }
                                .frame(maxWidth: .infinity, alignment: .leading)
                                if let length = video.item?.lengthSeconds {
                                    Text(durationText(length.int64Value)).font(TextStyle.caption).foregroundStyle(colors.muted)
                                }
                            }
                            .padding(.vertical, 4)
                            .multilineTextAlignment(.leading)
                            .contentShape(Rectangle())
                        }
                        .buttonStyle(PressStyle(pressed: 0.98))
                    }
                }
                .padding(EdgeInsets(top: 12, leading: 20, bottom: 32, trailing: 20))
            }
        }
        .padding(.top, 24)
        .frame(maxWidth: .infinity, alignment: .leading)
        .background(colors.surface)
        .presentationDetents([.medium, .large])
        .presentationBackground(colors.surface)
        .presentationDragIndicator(.visible)
    }

    /// The songs asked for, then the radio, each once.
    private var coming: [VideoData] {
        var seen = Set<String>()
        return (sheet.queue + sheet.upNext).filter { seen.insert($0.id).inserted }
    }
}
