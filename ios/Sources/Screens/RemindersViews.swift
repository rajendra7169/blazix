import BlazixCore
import SwiftUI

/// A premiere or a live broadcast still to come, on its page, as on Android: when it starts, counting
/// down to it, and Remind me, which asks for a notification at the start. Once it is time, Watch tries it again.
struct UpcomingCard: View {
    @Environment(\.colors) private var colors
    @ObservedObject private var reminders = RemindersModel.shared
    let upcoming: Upcoming
    let onWatch: () -> Void

    var body: some View {
        TimelineView(.periodic(from: .now, by: 1)) { context in
            let now = Int64(context.date.timeIntervalSince1970)
            let left = upcoming.startsAtSeconds - now
            let set = reminders.isSet(upcoming.videoId)
            VStack(alignment: .leading, spacing: 12) {
                HStack(spacing: 12) {
                    LineIcon(.calendar, size: 20)
                        .foregroundStyle(colors.accent)
                        .frame(width: 40, height: 40)
                        .background(colors.accent.opacity(0.16), in: Circle())
                    VStack(alignment: .leading, spacing: 2) {
                        Text(upcoming.startLine(nowSeconds: now, offsetMinutes: utcOffsetMinutes(at: upcoming.startsAtSeconds), twelveHour: twelveHourClock))
                            .font(TextStyle.title)
                            .foregroundStyle(colors.text)
                        Text(left > 0 ? "Starts \(UpcomingKt.countdownText(secondsLeft: left))" : "Starting now")
                            .font(TextStyle.caption)
                            .foregroundStyle(colors.muted)
                    }
                    Spacer(minLength: 0)
                }
                if left > 0 {
                    ReminderButton(glyph: set ? .check : .bell, label: set ? "Reminder set" : "Remind me", set: set) {
                        if set { reminders.remove(upcoming.videoId) } else { reminders.set(upcoming) }
                    }
                } else {
                    ReminderButton(glyph: .play, label: "Watch", set: false, action: onWatch)
                }
            }
            .padding(14)
            .frame(maxWidth: .infinity, alignment: .leading)
            .background(colors.surface, in: RoundedRectangle(cornerRadius: Corners.card, style: .continuous))
        }
    }
}

/// Remind me as a warm pill with a bell; once set, Reminder set, quieter, a tap taking it away.
private struct ReminderButton: View {
    @Environment(\.colors) private var colors
    let glyph: Glyph
    let label: String
    let set: Bool
    let action: () -> Void

    var body: some View {
        let ink = set ? colors.accent : colors.onAccent
        Button(action: action) {
            HStack(spacing: 8) {
                LineIcon(glyph, size: 18).foregroundStyle(ink)
                Text(label).font(TextStyle.label).foregroundStyle(ink)
            }
            .frame(maxWidth: .infinity)
            .frame(height: 42)
            .background(set ? colors.accent.opacity(0.16) : colors.accent, in: Capsule())
        }
        .buttonStyle(PressStyle())
    }
}

/// Reminders: the premieres and live broadcasts the person asked to be told about, soonest first, each
/// with when it starts and a countdown; a tap opens it, the cross takes the reminder away.
struct RemindersView: View {
    @ObservedObject private var reminders = RemindersModel.shared
    @Environment(\.colors) private var colors
    @Environment(\.open) private var open

    var body: some View {
        VStack(spacing: 0) {
            ScreenHeader("Reminders")
            TimelineView(.periodic(from: .now, by: 1)) { context in
                let now = Int64(context.date.timeIntervalSince1970)
                // Those started over an hour ago are gone from the list; they are let go of when the next is set.
                let shown = reminders.reminders.filter { $0.startsAtSeconds >= now - Self.shownAfterStart }
                if shown.isEmpty {
                    EmptyStateView(
                        glyph: .bell,
                        title: "No reminders",
                        help: "Open a premiere or a live broadcast still to come and tap Remind me, to be told the moment it starts."
                    )
                    .frame(maxHeight: .infinity, alignment: .top)
                } else {
                    ScrollView {
                        LazyVStack(alignment: .leading, spacing: 14) {
                            ForEach(shown, id: \.videoId) { reminder in row(reminder, now: now) }
                        }
                        .padding(.horizontal, 20)
                        .padding(.vertical, 12)
                    }
                }
            }
        }
        .background(colors.ground)
    }

    private func row(_ reminder: Reminder, now: Int64) -> some View {
        let left = reminder.startsAtSeconds - now
        let start = UpcomingKt.startText(startsAtSeconds: reminder.startsAtSeconds, nowSeconds: now, offsetMinutes: utcOffsetMinutes(at: reminder.startsAtSeconds), twelveHour: twelveHourClock)
        return HStack(alignment: .center, spacing: 12) {
            Button { play(reminder) } label: {
                HStack(alignment: .center, spacing: 12) {
                    Thumbnail(url: reminder.picture.flatMap { URL(string: $0) }, corner: left > 0 ? "UPCOMING" : "LIVE", radius: Corners.small)
                        .frame(width: 132, height: 74)
                    VStack(alignment: .leading, spacing: 3) {
                        Text(reminder.title).font(TextStyle.title).foregroundStyle(colors.text).lineLimit(2)
                        if let channel = reminder.channelName {
                            Text(channel).font(TextStyle.caption).foregroundStyle(colors.muted).lineLimit(1)
                        }
                        Text("\(reminder.premiere ? "Premieres" : "Live") \(start) · \(left > 0 ? UpcomingKt.countdownText(secondsLeft: left) : "now")")
                            .font(TextStyle.caption)
                            .foregroundStyle(colors.accent)
                            .lineLimit(2)
                    }
                    .multilineTextAlignment(.leading)
                    .frame(maxWidth: .infinity, alignment: .leading)
                }
                .contentShape(Rectangle())
            }
            .buttonStyle(PressStyle(pressed: 0.98))
            IconButton(.close, label: "Take this reminder away") { reminders.remove(reminder.videoId) }
        }
    }

    /// Opens the reminder's video, whose page says when it starts, or plays it once it has.
    private func play(_ reminder: Reminder) {
        let saved = SavedVideo(id: reminder.videoId, title: reminder.title, channelName: reminder.channelName, channelId: reminder.channelId, lengthSeconds: nil, picture: reminder.picture, isShort: false, positionSeconds: 0, at: 0)
        open(.watch(saved.toItem().map(VideoData.init) ?? VideoData(id: reminder.videoId, title: reminder.title, channel: reminder.channelName, meta: "", picture: reminder.picture.flatMap { URL(string: $0) }, corner: nil, badge: nil)))
    }

    /// Reminders stay in the list for an hour after their start.
    private static let shownAfterStart: Int64 = 60 * 60
}

/// Library's row for the reminders, with how many are still to come.
struct RemindersRow: View {
    @ObservedObject private var reminders = RemindersModel.shared
    let action: () -> Void

    var body: some View {
        let now = Int64(Date().timeIntervalSince1970)
        let coming = reminders.reminders.filter { $0.startsAtSeconds > now }.count
        PlaceRow(
            glyph: .bell,
            title: "Reminders",
            detail: coming == 0 ? "Premieres and lives you asked to be told about" : coming == 1 ? "1 coming up" : "\(coming) coming up",
            action: action
        )
    }
}
