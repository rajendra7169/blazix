import BlazixCore
import SwiftUI

/// What the microphone in the search field offers, the same as on Android: naming the song playing nearby, or
/// searching by voice. A song that is named can be played at once or searched for.
struct SongSheet: View {
    @Environment(\.colors) private var colors
    @Environment(\.dismiss) private var dismiss
    @Environment(\.open) private var open
    /// Searches for words, as typing them in the field and pressing Search does.
    let search: (String) -> Void
    /// Starts searching by voice, once the sheet has gone.
    let voice: () -> Void

    private enum Stage {
        case choosing, listening, answered(SongAnswer)
    }

    @State private var stage: Stage = .choosing
    /// Each try counts up, so Try again listens afresh.
    @State private var tries = 0
    @State private var finding = false

    var body: some View {
        FitScroll {
            VStack(spacing: 12) {
                switch stage {
                case .choosing: choosing
                case .listening: listening
                case let .answered(answer): answered(answer)
                }
            }
            .padding(20)
        }
        .fitsSheet(colors.surface)
        .task(id: tries) {
            guard tries > 0 else { return }
            stage = .listening
            let answer = await SongListener().listen()
            guard !Task.isCancelled else { return }
            stage = .answered(answer)
        }
    }

    private var choosing: some View {
        VStack(alignment: .leading, spacing: 12) {
            Text("Search with sound").font(TextStyle.heading).foregroundStyle(colors.text)
            choice(.music, "Identify a song", "Name the song playing around you") { tries += 1 }
            choice(.mic, "Search by voice", "Say what you're looking for") {
                dismiss()
                voice()
            }
        }
    }

    /// One of the sheet's two choices: its icon on a soft round patch, what it does, and a line about it.
    private func choice(_ glyph: Glyph, _ title: String, _ help: String, action: @escaping () -> Void) -> some View {
        Button(action: action) {
            HStack(spacing: 14) {
                LineIcon(glyph, size: 22)
                    .foregroundStyle(colors.accent)
                    .frame(width: 44, height: 44)
                    .background(colors.accent.opacity(0.14), in: Circle())
                VStack(alignment: .leading, spacing: 2) {
                    Text(title).font(TextStyle.title).foregroundStyle(colors.text)
                    Text(help).font(TextStyle.caption).foregroundStyle(colors.muted)
                }
                Spacer(minLength: 0)
            }
            .padding(16)
            .background(colors.raised, in: RoundedRectangle(cornerRadius: Corners.card, style: .continuous))
            .contentShape(RoundedRectangle(cornerRadius: Corners.card, style: .continuous))
        }
        .buttonStyle(PressStyle(pressed: 0.98))
    }

    /// Listening: the note in a circle with rings going out from it, as long as the microphone is open.
    private var listening: some View {
        VStack(spacing: 14) {
            ListeningRings()
            Text("Listening…").font(TextStyle.heading).foregroundStyle(colors.text)
            Text("Hold the phone near the music").font(TextStyle.caption).foregroundStyle(colors.muted)
            pill("Cancel") { dismiss() }
        }
        .frame(maxWidth: .infinity)
        .padding(.vertical, 12)
    }

    /// What the listening came to: the song, with Play and Search, or why there is none, with Try again.
    @ViewBuilder private func answered(_ answer: SongAnswer) -> some View {
        if answer.outcome == .found, let song = answer.song {
            VStack(spacing: 12) {
                ZStack {
                    colors.raised
                    LineIcon(.music, size: 48).foregroundStyle(colors.faint)
                    if let picture = song.picture.flatMap(URL.init(string:)) {
                        RemotePicture(url: picture, points: 160)
                    }
                }
                .frame(width: 160, height: 160)
                .clipShape(RoundedRectangle(cornerRadius: 20, style: .continuous))
                Text(song.title).font(TextStyle.heading).foregroundStyle(colors.text).multilineTextAlignment(.center).lineLimit(2)
                if !song.artist.isEmpty {
                    Text(song.artist).font(TextStyle.body).foregroundStyle(colors.muted).lineLimit(1)
                }
                HStack(spacing: 12) {
                    pill("Search") {
                        dismiss()
                        search(song.searchWords)
                    }
                    PrimaryButton(label: finding ? "Finding it…" : "Play") { play(song) }
                }
                .padding(.top, 6)
                pill("Try again", quiet: true) { tries += 1 }
            }
            .frame(maxWidth: .infinity)
            .padding(.vertical, 8)
        } else {
            let (title, help) = Self.words(for: answer.outcome)
            VStack(spacing: 12) {
                LineIcon(.music, size: 40)
                    .foregroundStyle(colors.muted)
                    .frame(width: 96, height: 96)
                    .background(colors.raised, in: Circle())
                Text(title).font(TextStyle.heading).foregroundStyle(colors.text)
                Text(help).font(TextStyle.caption).foregroundStyle(colors.muted).multilineTextAlignment(.center)
                PrimaryButton(label: "Try again") { tries += 1 }
                    .padding(.top, 6)
            }
            .frame(maxWidth: .infinity)
            .padding(.vertical, 8)
        }
    }

    /// The first ordinary video the search finds for the song, played at once; with none, the search itself.
    private func play(_ song: HeardSong) {
        guard !finding else { return }
        finding = true
        Task {
            let page = (try? await Services.engine.search.first(query: song.searchWords, filter: SearchFilter.videos)) ?? nil
            let video = page.flatMap { SongFinderKt.songVideo(results: $0.items) }
            dismiss()
            if let video { open(video) } else { search(song.searchWords) }
        }
    }

    private static func words(for outcome: SongOutcome) -> (String, String) {
        switch outcome {
        case .unheard: ("The microphone is off", "Allow Blazix to use the microphone in the phone's settings, then try again.")
        case .unreachable: ("Couldn't look it up", "Check the connection and try again.")
        default: ("No match", "Couldn't make out the song. Try again closer to the music.")
        }
    }

    /// A lighter pill than the main button, for the second choice: an outline, or no outline when `quiet`.
    private func pill(_ label: String, quiet: Bool = false, action: @escaping () -> Void) -> some View {
        Button(action: action) {
            Text(label)
                .font(TextStyle.label)
                .foregroundStyle(quiet ? colors.muted : colors.text)
                .padding(.horizontal, 18)
                .frame(height: 44)
                .overlay { if !quiet { Capsule().stroke(colors.line, lineWidth: 1) } }
                .contentShape(Capsule())
        }
        .buttonStyle(PressStyle())
    }
}

/// The note in an ember circle, with two rings half a beat apart widening and fading from it; still when motion is off.
private struct ListeningRings: View {
    @Environment(\.colors) private var colors
    @Environment(\.appearance) private var appearance

    var body: some View {
        TimelineView(.animation(paused: appearance.motion == MotionLevel.off)) { time in
            let beat = time.date.timeIntervalSinceReferenceDate.truncatingRemainder(dividingBy: 1.6) / 1.6
            ZStack {
                if appearance.motion != MotionLevel.off {
                    ForEach([beat, (beat + 0.5).truncatingRemainder(dividingBy: 1)], id: \.self) { ring in
                        Circle()
                            .fill(colors.accent.opacity(0.22))
                            .frame(width: 96, height: 96)
                            .scaleEffect(1 + ring * 0.66)
                            .opacity(1 - ring)
                    }
                }
                Circle().fill(colors.accent).frame(width: 96, height: 96)
                LineIcon(.music, size: 44).foregroundStyle(colors.onAccent)
            }
            .frame(width: 160, height: 160)
        }
    }
}
