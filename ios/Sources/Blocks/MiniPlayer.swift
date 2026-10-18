import SwiftUI

/// The video kept playing while the person looks around: a small card floating
/// above the tabs, with the picture, the title, play and pause, and a way to
/// close it. Tapping it opens the video's page again. This is the floating
/// style; the other mini-player styles in Look & Feel are drawn from the same parts.
struct MiniPlayer: View {
    @EnvironmentObject private var playback: PlaybackModel
    @Environment(\.colors) private var colors
    let video: VideoData
    let onOpen: () -> Void

    var body: some View {
        VStack(spacing: 0) {
            HStack(spacing: 0) {
                VideoSurface(player: playback.player, fill: true)
                    .background(Color.black)
                    .frame(width: 64 * 16 / 9, height: 64)
                    .clipped()
                VStack(alignment: .leading, spacing: 2) {
                    Text(playback.title ?? video.title).font(TextStyle.label).foregroundStyle(colors.text).lineLimit(1)
                    if let channel = playback.channelName ?? video.channel {
                        Text(channel).font(TextStyle.caption).foregroundStyle(colors.muted).lineLimit(1)
                    }
                }
                .padding(.horizontal, 12)
                Spacer(minLength: 0)
                Button { playback.toggle() } label: {
                    SwiftUI.Image(systemName: playback.playing ? "pause.fill" : "play.fill")
                        .font(.system(size: 18, weight: .semibold))
                        .foregroundStyle(colors.text)
                        .frame(width: 44, height: 44)
                }
                .accessibilityLabel(playback.playing ? "Pause" : "Play")
                Button {
                    playback.pause()
                    playback.watching = nil
                } label: {
                    SwiftUI.Image(systemName: "xmark")
                        .font(.system(size: 15, weight: .semibold))
                        .foregroundStyle(colors.muted)
                        .frame(width: 44, height: 44)
                }
                .accessibilityLabel("Close")
            }
            .frame(height: 64)
            GeometryReader { geometry in
                ZStack(alignment: .leading) {
                    Rectangle().fill(colors.line)
                    Rectangle().fill(colors.accent)
                        .frame(width: geometry.size.width * (playback.duration > 0 ? min(max(playback.position / playback.duration, 0), 1) : 0))
                }
            }
            .frame(height: 2)
        }
        .background(colors.raised)
        .clipShape(RoundedRectangle(cornerRadius: Corners.card, style: .continuous))
        .contentShape(Rectangle())
        .onTapGesture(perform: onOpen)
        .padding(.horizontal, 8)
        .padding(.vertical, 6)
    }
}
