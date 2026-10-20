import BlazixCore
import SwiftUI

/// On-the-go mode, as the service's paid plan has it: for listening while walking, running or doing something
/// else, with buttons big enough to hit without looking. Only the sound plays, to save data and battery; the
/// video's picture stays faintly behind the title, so it's clear what is playing. Over everything, the tabs
/// too, with nothing passing through; the cross, or a swipe in from the left edge, leaves it.
struct OnTheGoView: View {
    @EnvironmentObject private var playback: PagePlayer
    /// Where the video is, ticking as it plays, for the bar and the time.
    @ObservedObject private var clock = PlaybackClock.shared
    @Environment(\.colors) private var colors
    let video: VideoData
    let onPrevious: (() -> Void)?
    let onNext: (() -> Void)?
    let onClose: () -> Void
    /// Where the bar is held while dragged, from 0 to 1.
    @State private var dragged: Double?

    var body: some View {
        let mine = playback.id == video.id
        let duration = mine ? playback.duration : 0
        let position = mine ? playback.position : 0
        // The whole screen is this, so the room for the status bar and the home bar is kept by hand.
        let insets = windowInsets()
        ZStack {
            colors.ground
            // The wide picture, which has no black bands above and below it as the taller sizes do.
            // In an overlay, so filling the screen never widens what is laid out over it.
            Color.clear
                .overlay { RemotePicture(url: URL(string: "https://i.ytimg.com/vi/\(video.id)/mqdefault.jpg"), points: 430) }
                .clipped()
                .opacity(0.22)
            LinearGradient(colors: [.clear, colors.ground.opacity(0.92), colors.ground], startPoint: .top, endPoint: .bottom)
            VStack(alignment: .leading, spacing: 0) {
                HStack {
                    Text("On the go").font(TextStyle.label).foregroundStyle(colors.accent)
                    Spacer(minLength: 0)
                    IconButton(.close, label: "Leave on-the-go mode", action: onClose)
                }
                Spacer(minLength: 0)
                Text(video.title)
                    .font(Typeface.display(28))
                    .lineSpacing(1)
                    .foregroundStyle(colors.text)
                    .lineLimit(3)
                if let channel = video.channel {
                    Text(channel)
                        .font(Typeface.sans(18))
                        .foregroundStyle(colors.muted)
                        .lineLimit(1)
                        .padding(.top, 6)
                }
                if duration > 0 && !(mine && playback.live) {
                    Slider(
                        value: Binding(get: { dragged ?? min(max(position / duration, 0), 1) }, set: { dragged = $0 }),
                        in: 0...1,
                        onEditingChanged: { editing in
                            // Let go, the video goes where the bar was left.
                            guard !editing, let held = dragged else { return }
                            playback.seek(to: held * duration)
                            dragged = nil
                        }
                    )
                    .tint(colors.accent)
                    .accessibilityLabel("Where the video is")
                    .padding(.top, 28)
                    HStack {
                        Text(durationText(Int64((dragged.map { $0 * duration }) ?? position)))
                        Spacer(minLength: 0)
                        Text(durationText(Int64(duration)))
                    }
                    .font(TextStyle.label)
                    .foregroundStyle(colors.muted)
                }
                HStack {
                    Spacer(minLength: 0)
                    jump("−10", label: "Back 10 seconds") { playback.seek(to: max(position - Self.jumpSeconds, 0)) }
                    Spacer(minLength: 0)
                    Button { playback.toggle() } label: {
                        ZStack {
                            Circle().fill(colors.accent)
                            if !mine || playback.loading {
                                ProgressView().tint(colors.onAccent).scaleEffect(1.8).frame(width: 52, height: 52)
                            } else {
                                LineIcon(playback.playing ? .pause : .play, size: 56).foregroundStyle(colors.onAccent)
                            }
                        }
                        .frame(width: Self.playSize, height: Self.playSize)
                    }
                    .buttonStyle(PressStyle(pressed: 0.94))
                    .accessibilityLabel(playback.playing ? "Pause" : "Play")
                    Spacer(minLength: 0)
                    jump("+10", label: "Forward 10 seconds") {
                        let ahead = position + Self.jumpSeconds
                        playback.seek(to: duration > 0 ? min(ahead, duration) : ahead)
                    }
                    Spacer(minLength: 0)
                }
                .padding(.top, 28)
                HStack(spacing: 12) {
                    wide(.previous, "Previous", onPrevious)
                    wide(.next, "Next", onNext)
                }
                .padding(.top, 24)
                Spacer(minLength: 0)
                Text("Sound only, to save data and battery")
                    .font(TextStyle.caption)
                    .foregroundStyle(colors.muted)
                    .frame(maxWidth: .infinity)
                    .multilineTextAlignment(.center)
            }
            .padding(.horizontal, 24)
            .padding(.top, insets.top + 12)
            .padding(.bottom, insets.bottom + 12)
        }
        .ignoresSafeArea()
        // Nothing passes through to what is underneath.
        .contentShape(Rectangle())
        .onTapGesture {}
        // A swipe in from the left edge leaves, as going back does elsewhere.
        .simultaneousGesture(DragGesture(minimumDistance: 20).onEnded { drag in
            if drag.startLocation.x < Self.edge && drag.translation.width > Self.leaveDistance && abs(drag.translation.height) < drag.translation.width {
                onClose()
            }
        })
    }

    /// A big round button that jumps by ten seconds.
    private func jump(_ words: String, label: String, action: @escaping () -> Void) -> some View {
        Button(action: action) {
            Text(words)
                .font(Typeface.sans(22, weight: 700))
                .foregroundStyle(colors.text)
                .frame(width: Self.jumpSize, height: Self.jumpSize)
                .background(colors.raised, in: Circle())
        }
        .buttonStyle(PressStyle(pressed: 0.94))
        .accessibilityLabel(label)
    }

    /// Half the width, for Previous and Next; faint when there is nowhere to go.
    private func wide(_ glyph: Glyph, _ title: String, _ action: (() -> Void)?) -> some View {
        let on = action != nil
        return Button { action?() } label: {
            HStack(spacing: 10) {
                LineIcon(glyph, size: 26)
                Text(title).font(Typeface.sans(18, weight: 600))
            }
            .foregroundStyle(colors.text.opacity(on ? 1 : 0.4))
            .frame(maxWidth: .infinity)
            .frame(height: 64)
            .background(colors.raised.opacity(on ? 1 : 0.4), in: Capsule())
        }
        .buttonStyle(PressStyle(pressed: 0.97))
        .disabled(!on)
        .accessibilityLabel(title)
    }

    private static let jumpSeconds: Double = 10
    private static let jumpSize: CGFloat = 80
    private static let playSize: CGFloat = 120
    /// How near the left edge a swipe starts, and how far it goes, to leave.
    private static let edge: CGFloat = 24
    private static let leaveDistance: CGFloat = 80
}
