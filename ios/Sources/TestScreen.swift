import AVKit
import BlazixCore
import SwiftUI

/// The phase-1 test screen: paste a link, see which door answered, watch it play.
struct TestScreen: View {
    @Environment(\.colors) private var colors
    @State private var link = ""
    @State private var report = "Paste a video link or id."
    @State private var busy = false
    @State private var testPlayer = TestPlayer()

    private let engine = Engine()

    // AVPlayer decodes H.264 video and AAC audio everywhere; the other
    // codecs the service offers come as WebM, which it cannot open.
    private let wish = PlaybackWish(
        maxHeight: nil,
        videoCodecs: [VideoCodec.h264],
        audioCodecs: [AudioCodec.aac],
        allowHdr: false,
        preferDrc: false,
        audioTrackId: nil,
        originalAudio: true,
        decodeLimits: [:]
    )

    var body: some View {
        ScrollView {
            VStack(alignment: .leading, spacing: 12) {
                HStack(alignment: .lastTextBaseline, spacing: 2) {
                    Text("blazix").font(TextStyle.display).foregroundStyle(colors.text)
                    Circle().fill(colors.accent).frame(width: 8, height: 8)
                }
                Text("Engine test screen").font(TextStyle.caption).foregroundStyle(colors.muted)
                VideoPlayer(player: testPlayer.player)
                    .aspectRatio(16 / 9, contentMode: .fit)
                    .background(Color.black)

                HStack {
                    TextField("Video link or id", text: $link)
                        .textFieldStyle(.roundedBorder)
                        .textInputAutocapitalization(.never)
                        .autocorrectionDisabled()
                        .submitLabel(.go)
                        .onSubmit(play)
                    Button("Play", action: play)
                        .buttonStyle(.borderedProminent)
                        .disabled(busy)
                }

                Text(report)
                    .font(.system(.footnote, design: .monospaced))
                    .foregroundStyle(colors.text)
                    .frame(maxWidth: .infinity, alignment: .leading)
            }
            .padding()
        }
        // The way back, as on every screen opened from another; the title is the big one below.
        .safeAreaInset(edge: .top, spacing: 0) { ScreenHeader("").background(colors.ground) }
        .background(colors.ground)
        .tint(colors.accent)
    }

    private func play() {
        guard !busy else { return }
        busy = true
        report = "Asking…"
        Task { @MainActor in
            defer { busy = false }
            do {
                let resolution = try await engine.resolve(link: link, wish: wish, audioOnly: false)
                report = Self.describe(resolution)
                if let playable = resolution as? ResolutionPlayable {
                    try await testPlayer.play(playable)
                }
            } catch {
                report = "Failed: \(error.localizedDescription)"
            }
        }
    }

    private static func describe(_ resolution: (any Resolution)?) -> String {
        guard let resolution else { return "That isn't a video link." }
        var lines: [String] = []

        if let playable = resolution as? ResolutionPlayable {
            lines.append("Playing \"\(playable.info.title)\" through the \(playable.door.key) door")
            if !playable.wholeFile {
                lines.append("Warning: these links stop partway, so playback will end early.")
            }
        } else if let refused = resolution as? ResolutionRefused {
            lines.append("Refused: \(refused.reason)")
        } else {
            lines.append("No door worked.")
        }
        for attempt in resolution.attempts {
            lines.append("  \(attempt.door): \(attempt.outcome)")
        }
        return lines.joined(separator: "\n")
    }
}
