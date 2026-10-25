import BlazixCore
import SwiftUI

/// The sleep timer as the music player shows it: a big readout of the time chosen, a slider and
/// quick chips, End of song, a count of songs to stop after, and Cancel and Start; while a timer
/// runs, the time or the songs left counting down, with End and Reset.
struct SleepTimerSheet: View {
    @EnvironmentObject private var sheet: PlayerSheetModel
    @Environment(\.colors) private var colors
    @Environment(\.dismiss) private var dismiss
    @State private var minutes: Double = 30
    @State private var songs = 1
    /// What Start sets: the minutes, or, once the count of songs is touched, that many songs.
    @State private var bySongs = false

    var body: some View {
        let running = sheet.sleep != .off
        VStack(spacing: 0) {
            HStack(spacing: 12) {
                LineIcon(.moon, size: 28).foregroundStyle(colors.accent)
                Text("Stop the music after").font(TextStyle.heading).foregroundStyle(colors.text)
                Spacer(minLength: 0)
            }
            .padding(.bottom, 16)
            if !running {
                let chosen = Int(minutes.rounded())
                readout(bySongs ? songsText(songs) : Self.clockText(chosen * 60))
                MinutesSlider(minutes: $minutes).padding(.top, 8)
                HStack(spacing: 8) {
                    ForEach([15, 30, 45, 60], id: \.self) { each in
                        let picked = !bySongs && chosen == each
                        Button {
                            minutes = Double(each)
                            bySongs = false
                        } label: {
                            Text("\(each)m")
                                .font(Typeface.sans(13, weight: 700))
                                .foregroundStyle(picked ? colors.onAccent : colors.text)
                                .padding(.horizontal, 18)
                                .padding(.vertical, 10)
                                .background(picked ? colors.accent : colors.raised, in: RoundedRectangle(cornerRadius: 18, style: .continuous))
                        }
                        .buttonStyle(PressStyle())
                    }
                }
                .padding(.top, 8)
                // End of song on the left; on the right, how many songs to stop after, one more or one fewer a tap.
                HStack(spacing: 10) {
                    pill("End of song", filled: false) {
                        sheet.startSleep(SleepTimer(minutes: nil, atEnd: true))
                        dismiss()
                    }
                    songCount
                }
                .padding(.top, 12)
                HStack(spacing: 12) {
                    pill("CANCEL", filled: false) { dismiss() }
                    pill("START", filled: true) {
                        sheet.startSleep(bySongs ? SleepTimer(minutes: nil, songs: songs) : SleepTimer(minutes: chosen))
                        dismiss()
                    }
                }
                .padding(.top, 14)
            } else {
                // The time left, counting down each second.
                TimelineView(.periodic(from: Date(), by: 1)) { _ in
                    readout(sheet.sleep.atEnd ? "End of song" : sheet.sleep.songs.map(songsText) ?? Self.clockText(Int(sheet.sleepLeft() ?? 0)))
                }
                HStack(spacing: 12) {
                    pill("END", filled: false) {
                        sheet.startSleep(.off)
                        dismiss()
                    }
                    // Reset stops the running timer and goes back to choosing.
                    pill("RESET", filled: true) { sheet.startSleep(.off) }
                }
                .padding(.top, 24)
            }
        }
        .padding(EdgeInsets(top: 24, leading: 20, bottom: 24, trailing: 20))
        .frame(maxWidth: .infinity, maxHeight: .infinity, alignment: .top)
        // Rises only as high as what it holds, as every sheet does.
        .fitsSheet(colors.surface)
        .onAppear { if let set = sheet.sleep.minutes { minutes = Double(set) } }
        // The slider moved, the minutes are what Start sets again.
        .onChange(of: minutes) { _, _ in bySongs = false }
    }

    /// How many songs to stop after, in an outlined pill with a minus and a plus, filled faintly while it is what Start sets.
    private var songCount: some View {
        let shape = RoundedRectangle(cornerRadius: 28, style: .continuous)
        return HStack(spacing: 0) {
            stepKey(.minus, label: "One song fewer") { songs = max(songs - 1, 1) }
            Button { bySongs = true } label: {
                Text(songsText(songs))
                    .font(Typeface.sans(13, weight: 700))
                    .foregroundStyle(colors.accent)
                    .lineLimit(1)
                    .minimumScaleFactor(0.8)
                    .frame(maxWidth: .infinity, maxHeight: .infinity)
                    .contentShape(Rectangle())
            }
            .buttonStyle(PressStyle())
            stepKey(.plus, label: "One song more") { songs = min(songs + 1, Self.mostSongs) }
        }
        .padding(.horizontal, 2)
        .frame(maxWidth: .infinity)
        .frame(height: 46)
        .background(bySongs ? colors.accent.opacity(0.15) : Color.clear, in: shape)
        .overlay(shape.strokeBorder(colors.accent, lineWidth: 2))
    }

    private func stepKey(_ glyph: Glyph, label: String, action: @escaping () -> Void) -> some View {
        Button {
            action()
            bySongs = true
        } label: {
            LineIcon(glyph, size: 18)
                .foregroundStyle(colors.accent)
                .frame(width: 40, height: 40)
                .contentShape(Circle())
        }
        .buttonStyle(PressStyle(pressed: 0.9))
        .accessibilityLabel(label)
    }

    /// The most songs the sleep timer counts.
    private static let mostSongs = 50

    private func readout(_ text: String) -> some View {
        Text(text)
            .font(Typeface.display(34, weight: 700))
            .tracking(2)
            .foregroundStyle(colors.text)
            .monospacedDigit()
    }

    /// A rounded button the height of a thumb: filled in the accent, or outlined in it.
    private func pill(_ label: String, filled: Bool, action: @escaping () -> Void) -> some View {
        Button(action: action) {
            Text(label)
                .font(Typeface.sans(13, weight: 700))
                .foregroundStyle(filled ? colors.onAccent : colors.text)
                .frame(maxWidth: .infinity)
                .frame(height: 46)
                .background {
                    let shape = RoundedRectangle(cornerRadius: 28, style: .continuous)
                    if filled { shape.fill(colors.accent) } else { shape.strokeBorder(colors.accent, lineWidth: 2) }
                }
                .contentShape(RoundedRectangle(cornerRadius: 28, style: .continuous))
        }
        .buttonStyle(PressStyle())
    }

    /// 1800 seconds as "00:30:00".
    private static func clockText(_ seconds: Int) -> String {
        let all = max(seconds, 0)
        return String(format: "%02d:%02d:%02d", all / 3600, (all % 3600) / 60, all % 60)
    }
}

/// The minutes for the sleep timer, from 5 to 120 in steps of 5: the part chosen in the accent,
/// the rest in the raised colour.
private struct MinutesSlider: View {
    @Environment(\.colors) private var colors
    @Binding var minutes: Double
    private let lowest: Double = 5
    private let highest: Double = 120
    private let step: Double = 5

    var body: some View {
        GeometryReader { box in
            let thumb: CGFloat = 22
            let width = box.size.width
            let share = (minutes - lowest) / (highest - lowest)
            let x = (width - thumb) * share
            ZStack(alignment: .leading) {
                Capsule().fill(colors.raised).frame(height: 6)
                Capsule().fill(colors.accent).frame(width: x + thumb / 2, height: 6)
                Circle().fill(colors.accent).frame(width: thumb, height: thumb).offset(x: x)
            }
            .frame(width: width, height: box.size.height)
            .contentShape(Rectangle())
            .gesture(DragGesture(minimumDistance: 0).onChanged { drag in
                let share = min(max((drag.location.x - thumb / 2) / max(width - thumb, 1), 0), 1)
                minutes = ((lowest + share * (highest - lowest)) / step).rounded() * step
            })
        }
        .frame(height: 36)
        .accessibilityElement()
        .accessibilityLabel("Minutes")
        .accessibilityValue("\(Int(minutes)) minutes")
        .accessibilityAdjustableAction { direction in
            switch direction {
            case .increment: minutes = min(minutes + step, highest)
            case .decrement: minutes = max(minutes - step, lowest)
            default: break
            }
        }
    }
}

/// The song's own menu, from the player's three dots: keep it in a playlist, download it, go to the
/// artist, share it, change the speed, and every other player setting.
struct MusicMenuSheet: View {
    /// Where the video is, ticking as it plays, for what this shows of the time.
    @ObservedObject private var clock = PlaybackClock.shared
    private enum Step { case menu, save, download }

    @EnvironmentObject private var playback: PagePlayer
    @EnvironmentObject private var sheet: PlayerSheetModel
    @Environment(\.colors) private var colors
    @Environment(\.open) private var open
    let video: VideoData
    /// The player's settings, for every other setting.
    let onSettings: () -> Void
    /// Hands over what to do once the menu has gone, and closes it.
    let then: (@escaping () -> Void) -> Void
    @State private var step = Step.menu

    var body: some View {
        switch step {
        case .save:
            if let item = whole { SaveSheet(video: SavedVideo.Companion.shared.from(video: item)) }
        case .download:
            if let item = whole { DownloadSheet(video: item) }
        case .menu:
            menu
        }
    }

    /// The engine's item for the song, or one made from what is shown, so Save and Download are always there.
    private var whole: ItemVideo? {
        video.item ?? SavedVideo(id: video.id, title: video.title, channelName: video.channel, channelId: nil, lengthSeconds: nil, picture: video.picture?.absoluteString, isShort: false, positionSeconds: 0, at: 0).toItem()
    }

    private var menu: some View {
        return FitScroll {
            VStack(alignment: .leading, spacing: 0) {
                HStack(spacing: 14) {
                    Thumbnail(url: video.picture, radius: Corners.small).frame(width: 56, height: 56)
                    VStack(alignment: .leading, spacing: 2) {
                        Text(video.title).font(TextStyle.title).foregroundStyle(colors.text).lineLimit(1)
                        if let artist = video.channel {
                            Text(artist).font(TextStyle.caption).foregroundStyle(colors.muted).lineLimit(1)
                        }
                    }
                    .frame(maxWidth: .infinity, alignment: .leading)
                }
                .padding(.horizontal, 20)
                .padding(.vertical, 8)
                row(.save, "Save to a playlist") { step = .save }
                row(.offline, "Download") { step = .download }
                if let artist = video.item?.channelId {
                    row(.person, "Go to the artist") {
                        let name = video.channel
                        then {
                            sheet.minimize()
                            open(.musicArtist(id: artist, name: name))
                        }
                    }
                }
                row(.share, "Share") {
                    let link = "https://music.youtube.com/watch?v=\(video.id)"
                    then { openShareSheet(for: link) }
                }
                // The speed, picked here at once.
                HStack(spacing: 16) {
                    LineIcon(.speed, size: 22).foregroundStyle(colors.text)
                    Text("Speed").font(TextStyle.body).foregroundStyle(colors.text)
                    Spacer(minLength: 0)
                }
                .padding(.horizontal, 20)
                .padding(.vertical, 12)
                HStack(spacing: 8) {
                    ForEach([Float(0.75), 1, 1.25, 1.5], id: \.self) { speed in
                        let picked = playback.speed == speed
                        Button { playback.setSpeed(speed) } label: {
                            Text(speedText(speed))
                                .font(TextStyle.label)
                                .foregroundStyle(picked ? colors.onAccent : colors.text)
                                .padding(.horizontal, 14)
                                .padding(.vertical, 8)
                                .background(picked ? colors.accent : colors.raised, in: Capsule())
                        }
                        .buttonStyle(PressStyle())
                    }
                }
                .padding(.leading, 58)
                .padding(.trailing, 20)
                .padding(.bottom, 8)
                row(.settings, "More settings", help: "Quality, captions, stats and more") { then(onSettings) }
                if playback.duration > 0 {
                    Text("\(durationText(Int64(playback.position))) of \(durationText(Int64(playback.duration)))")
                        .font(TextStyle.caption)
                        .foregroundStyle(colors.muted)
                        .padding(.horizontal, 20)
                        .padding(.vertical, 8)
                }
            }
            .padding(.top, 20)
            .padding(.bottom, 16)
        }
        // Rises only as high as what it holds, as every sheet does.
        .fitsSheet(colors.surface)
    }

    private func row(_ glyph: Glyph, _ title: String, help: String? = nil, action: @escaping () -> Void) -> some View {
        Button(action: action) {
            HStack(spacing: 16) {
                LineIcon(glyph, size: 22).foregroundStyle(colors.text)
                VStack(alignment: .leading, spacing: 2) {
                    Text(title).font(TextStyle.body).foregroundStyle(colors.text)
                    if let help { Text(help).font(TextStyle.caption).foregroundStyle(colors.muted) }
                }
                Spacer(minLength: 0)
            }
            .padding(.horizontal, 20)
            .padding(.vertical, 14)
            .contentShape(Rectangle())
        }
        .buttonStyle(.plain)
    }
}
