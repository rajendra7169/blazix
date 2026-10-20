import BlazixCore
import SwiftUI

/// Time watched, as charts, as on Android: one day by the hour, or seven days by the day, each stepped back
/// with the arrows as far as the library keeps (a week of hours, four weeks of days before this one). Over
/// the chart, the total and how it compares; under it, the day's average, the short videos in it, and the
/// busiest hour or day. Every label comes from the shared code, so both apps read the same.
struct TimeWatchedView: View {
    @EnvironmentObject private var library: LibraryModel
    @Environment(\.colors) private var colors
    @State private var byWeek = false
    /// How many days, or weeks, back from today the chart shows.
    @State private var back = 0

    var body: some View {
        let today = localDay()
        let day = today - Int64(byWeek ? back * 7 : back)
        let furthest = byWeek ? Self.weeksBack : Self.hourDaysBack
        VStack(spacing: 10) {
            VStack(alignment: .leading, spacing: 14) {
                DayOrWeek(byWeek: byWeek) { week in
                    byWeek = week
                    back = 0
                }
                HStack(spacing: 0) {
                    StepButton(glyph: .back, label: "Earlier", enabled: back < furthest) { back += 1 }
                    VStack(spacing: 2) {
                        Text(byWeek ? WatchDaysKt.weekTitle(lastDay: day, today: today) : WatchDaysKt.dayTitle(day: day, today: today))
                            .font(TextStyle.title)
                            .foregroundStyle(colors.text)
                        Text(byWeek
                            ? "\(WatchDaysKt.dateText(day: day - 6)) – \(WatchDaysKt.dateText(day: day))"
                            : "\(WatchDaysKt.weekdayName(day: day)) \(WatchDaysKt.dateText(day: day))")
                            .font(TextStyle.caption)
                            .foregroundStyle(colors.muted)
                    }
                    .frame(maxWidth: .infinity)
                    StepButton(glyph: .forward, label: "Later", enabled: back > 0) { back -= 1 }
                }
                if byWeek { week(day, today: today) } else { self.day(day, today: today) }
            }
            .padding(16)
            .frame(maxWidth: .infinity, alignment: .leading)
            .background(colors.surface, in: RoundedRectangle(cornerRadius: Corners.card, style: .continuous))
            tiles(day)
        }
    }

    /// One day, by the hour.
    @ViewBuilder private func day(_ day: Int64, today: Int64) -> some View {
        let state = library.state
        let hours = state.watchedByHour(day: day).map(\.int64Value)
        let total = state.watchedOn(day: day)
        let average = state.dailyAverage(day: today, days: 7)
        let difference = total - average
        TotalView(seconds: total, comparison: average == 0 ? nil
            : abs(difference) < 60 ? Comparison(up: nil, words: "About your daily average")
            : Comparison(up: difference > 0, words: "\(watchedText(abs(difference))) \(difference > 0 ? "over" : "under") your daily average"))
        BarChart(
            values: hours,
            label: { $0 % 6 == 0 ? hourText($0) : nil },
            name: { hourText($0) },
            now: day == today ? localHour() : nil,
            average: nil
        )
        // Days from before hours were counted have a total but no hours to chart.
        if total >= 60 && hours.reduce(0, +) < 60 {
            Text("Hour by hour is counted from this version of the app on.")
                .font(TextStyle.caption)
                .foregroundStyle(colors.muted)
        }
    }

    /// Seven days, by the day.
    @ViewBuilder private func week(_ lastDay: Int64, today: Int64) -> some View {
        let state = library.state
        let days = state.watchedDays(day: lastDay, count: 7).map(\.int64Value)
        let total = days.reduce(0, +)
        let before = state.watchedDays(day: lastDay - 7, count: 7).map(\.int64Value).reduce(0, +)
        let change = WatchDaysKt.changeInPercent(now: total, before: before)?.intValue
        TotalView(seconds: total, comparison: change.map { change in
            abs(change) < 1 ? Comparison(up: nil, words: "The same as the week before")
                : Comparison(up: change > 0, words: "\(abs(change))% \(change > 0 ? "more" : "less") than the week before")
        })
        BarChart(
            values: days,
            label: { WatchDaysKt.weekdayLetter(day: lastDay - 6 + Int64($0)) },
            name: { WatchDaysKt.weekdayName(day: lastDay - 6 + Int64($0)) },
            now: lastDay == today ? days.count - 1 : nil,
            average: state.dailyAverage(day: lastDay, days: 7)
        )
    }

    /// Three small tiles under the chart.
    private func tiles(_ day: Int64) -> some View {
        let state = library.state
        let days = byWeek ? Array((day - 6)...day) : [day]
        let shorts = days.reduce(Int64(0)) { $0 + state.shortsOn(day: $1) }
        let busiest: (glyph: Glyph, value: String, words: String)
        if byWeek {
            let top = days.max { state.watchedOn(day: $0) < state.watchedOn(day: $1) }.flatMap { state.watchedOn(day: $0) > 0 ? $0 : nil }
            busiest = (.calendar, top.map { WatchDaysKt.weekdayName(day: $0) } ?? "—", "Busiest day")
        } else {
            let hours = state.watchedByHour(day: day).map(\.int64Value)
            let top = hours.indices.max { hours[$0] < hours[$1] }.flatMap { hours[$0] > 0 ? $0 : nil }
            busiest = (.later, top.map(hourText) ?? "—", "Busiest hour")
        }
        return HStack(spacing: 10) {
            Tile(glyph: .chart, value: watchedShort(state.dailyAverage(day: day, days: 7)), words: "Daily average")
            Tile(glyph: .shorts, value: watchedShort(shorts), words: "Short videos")
            Tile(glyph: busiest.glyph, value: busiest.value, words: busiest.words)
        }
    }

    /// How far back each chart steps: a week of hours, and four weeks of days before this one.
    private static let hourDaysBack = 7
    private static let weeksBack = 4
}

/// Up (true), down (false) or level (nil), and the words for it.
private struct Comparison {
    let up: Bool?
    let words: String
}

/// The total, large, and under it a small pill saying how it compares.
private struct TotalView: View {
    @Environment(\.colors) private var colors
    let seconds: Int64
    let comparison: Comparison?

    var body: some View {
        VStack(alignment: .leading, spacing: 8) {
            Text(watchedShort(seconds))
                .font(Typeface.display(34, weight: 700))
                .foregroundStyle(colors.text)
            if let comparison {
                let tint = comparison.up == true ? colors.accent : comparison.up == false ? colors.good : colors.muted
                HStack(spacing: 6) {
                    if let up = comparison.up { LineIcon(up ? .up : .down, size: 14).foregroundStyle(tint) }
                    Text(comparison.words).font(Typeface.sans(12, weight: 600)).foregroundStyle(tint)
                }
                .padding(.horizontal, 10)
                .padding(.vertical, 5)
                .background(tint.opacity(0.14), in: Capsule())
            }
        }
    }
}

/// Bars for `values` in seconds, growing in as they change. The bar for `now` (this hour, or today) is full
/// colour, the rest softer; the bar tapped, else now, else the busiest, shows its name and time above it.
/// With an `average`, a dashed line marks it across the bars.
private struct BarChart: View {
    @Environment(\.colors) private var colors
    @Environment(\.appearance) private var appearance
    let values: [Int64]
    let label: (Int) -> String?
    let name: (Int) -> String
    let now: Int?
    let average: Int64?
    @State private var grow: CGFloat = 0
    @State private var tapped: Int?
    @State private var bubbleWidth: CGFloat = 80

    /// Where everything goes in the chart, worked out once for its width.
    private struct Frame {
        let width: CGFloat
        let plot: CGFloat
        let slot: CGFloat
        let chartBottom: CGFloat
        let chartHeight: CGFloat
        let barWidth: CGFloat
        let top: Int64
        let grow: CGFloat

        func center(_ i: Int) -> CGFloat { slot * CGFloat(i) + slot / 2 }
        func y(_ seconds: Int64) -> CGFloat { chartBottom - chartHeight * CGFloat(seconds) / CGFloat(top) * grow }
    }

    var body: some View {
        let top = niceTop(max(values.max() ?? 0, average ?? 0))
        let busiest = values.indices.max { values[$0] < values[$1] }.flatMap { values[$0] > 0 ? $0 : nil }
        let picked = tapped ?? now.flatMap { values.indices.contains($0) && values[$0] > 0 ? $0 : nil } ?? busiest
        GeometryReader { box in
            let frame = layout(width: box.size.width, top: top)
            ZStack(alignment: .topLeading) {
                grid(frame)
                ForEach(values.indices, id: \.self) { i in bar(i, frame, lit: i == now || i == picked) }
                averageLine(frame)
                if let picked { bubble(picked, frame) }
            }
            .frame(width: box.size.width, height: Self.height)
            .contentShape(Rectangle())
            .gesture(SpatialTapGesture().onEnded { tap in
                tapped = min(max(Int(tap.location.x / frame.slot), 0), values.count - 1)
            })
        }
        .frame(height: Self.height)
        // The bars grow in whenever what they show changes.
        .onChange(of: values, initial: true) { _, _ in
            tapped = nil
            grow = 0
            withAnimation(appearance.moving(Motion.enter)) { grow = 1 }
        }
        .accessibilityElement(children: .ignore)
        .accessibilityLabel(picked.map { "\(name($0)), \(watchedShort(values[$0]))" } ?? "Nothing watched")
    }

    private func layout(width: CGFloat, top: Int64) -> Frame {
        let plot = max(width - Self.axis, 1)
        let slot = plot / CGFloat(max(values.count, 1))
        let chartBottom = Self.height - Self.labelRoom
        return Frame(
            width: width, plot: plot, slot: slot, chartBottom: chartBottom, chartHeight: chartBottom - Self.bubbleRoom,
            barWidth: min(slot * (values.count > 12 ? 0.62 : 0.5), 28), top: top, grow: grow
        )
    }

    private var averageSeconds: Int64? { average.flatMap { $0 > 0 ? $0 : nil } }

    /// Lines at nothing, half the top and the top, with their times on the right, unless the average's label is there.
    @ViewBuilder private func grid(_ frame: Frame) -> some View {
        let averageY = averageSeconds.map { frame.y($0) }
        ForEach(0..<3, id: \.self) { step in
            let y = frame.chartBottom - frame.chartHeight * CGFloat(step) / 2
            line(y, frame, color: colors.line, width: 1, dashed: step > 0)
            if step > 0 && (averageY.map { abs($0 - y) > 12 } ?? true) {
                axisLabel(axisText(frame.top * Int64(step) / 2), color: colors.muted)
                    .position(x: frame.width - Self.axis / 2, y: y)
            }
        }
    }

    @ViewBuilder private func bar(_ i: Int, _ frame: Frame, lit: Bool) -> some View {
        let center = frame.center(i)
        if values[i] == 0 {
            // An empty slot keeps a short mark, so the chart reads as a row of days or hours.
            RoundedRectangle(cornerRadius: 1.5)
                .fill(colors.line)
                .frame(width: frame.barWidth, height: 3)
                .position(x: center, y: frame.chartBottom - 1.5)
        } else {
            let height = max(frame.chartBottom - frame.y(values[i]), 3)
            let radius = min(frame.barWidth / 2, 6, height)
            // Rounded on top; the foot of the bar sits square on the line.
            UnevenRoundedRectangle(topLeadingRadius: radius, topTrailingRadius: radius)
                .fill(lit ? colors.accent : colors.accent.opacity(0.38))
                .frame(width: frame.barWidth, height: height)
                .position(x: center, y: frame.chartBottom - height / 2)
        }
        if let words = label(i) {
            axisLabel(words, color: i == now ? colors.text : colors.muted)
                .fixedSize()
                .position(x: center, y: Self.height - 7)
        }
    }

    @ViewBuilder private func averageLine(_ frame: Frame) -> some View {
        if let seconds = averageSeconds {
            let y = frame.y(seconds)
            line(y, frame, color: colors.text.opacity(0.55), width: 1.5, dashed: true)
            axisLabel("avg", color: colors.text.opacity(0.7))
                .position(x: frame.width - Self.axis / 2, y: y)
        }
    }

    private func line(_ y: CGFloat, _ frame: Frame, color: Color, width: CGFloat, dashed: Bool) -> some View {
        AcrossLine(y: y, length: frame.plot)
            .stroke(color, style: StrokeStyle(lineWidth: width, dash: dashed ? [4, 4] : []))
    }

    /// The picked bar's name and time, over it, kept inside the chart.
    private func bubble(_ i: Int, _ frame: Frame) -> some View {
        let left = min(max(frame.center(i) - bubbleWidth / 2, 0), max(frame.plot - bubbleWidth, 0))
        let top = max(frame.y(values[i]) - Self.bubbleHeight - 6, 0)
        return Text("\(name(i)) · \(watchedShort(values[i]))")
            .font(Typeface.sans(11, weight: 600))
            .foregroundStyle(colors.onAccent)
            .lineLimit(1)
            .fixedSize()
            .padding(.horizontal, 8)
            .frame(height: Self.bubbleHeight)
            .background(colors.accent, in: Capsule())
            .background(GeometryReader { bubble in
                Color.clear
                    .onAppear { bubbleWidth = bubble.size.width }
                    .onChange(of: bubble.size.width) { _, width in bubbleWidth = width }
            })
            .position(x: left + bubbleWidth / 2, y: top + Self.bubbleHeight / 2)
    }

    private func axisLabel(_ words: String, color: Color) -> some View {
        Text(words).font(Typeface.sans(10, weight: 500)).foregroundStyle(color).lineLimit(1)
    }

    private static let height: CGFloat = 190
    /// Room at the top for the bubble, at the foot for the labels, and on the right for the times.
    private static let bubbleRoom: CGFloat = 30
    private static let labelRoom: CGFloat = 20
    private static let axis: CGFloat = 34
    private static let bubbleHeight: CGFloat = 22
}

/// A line across the chart at `y`, as long as the bars run.
private struct AcrossLine: Shape {
    let y: CGFloat
    let length: CGFloat

    func path(in rect: CGRect) -> Path {
        var path = Path()
        path.move(to: CGPoint(x: 0, y: y))
        path.addLine(to: CGPoint(x: length, y: y))
        return path
    }
}

/// One of the small tiles under the chart.
private struct Tile: View {
    @Environment(\.colors) private var colors
    let glyph: Glyph
    let value: String
    let words: String

    var body: some View {
        VStack(alignment: .leading, spacing: 6) {
            LineIcon(glyph, size: 16)
                .foregroundStyle(colors.accent)
                .frame(width: 30, height: 30)
                .background(colors.accent.opacity(0.15), in: Circle())
            Text(value).font(TextStyle.title).foregroundStyle(colors.text).lineLimit(1)
            Text(words).font(TextStyle.caption).foregroundStyle(colors.muted).lineLimit(1)
        }
        .padding(12)
        .frame(maxWidth: .infinity, alignment: .leading)
        .background(colors.surface, in: RoundedRectangle(cornerRadius: Corners.card, style: .continuous))
    }
}

/// Day or Week, as two halves of a pill, the chosen one filled.
private struct DayOrWeek: View {
    @Environment(\.colors) private var colors
    let byWeek: Bool
    let onPick: (Bool) -> Void

    var body: some View {
        HStack(spacing: 0) {
            ForEach([false, true], id: \.self) { week in
                let chosen = week == byWeek
                Button { onPick(week) } label: {
                    Text(week ? "Week" : "Day")
                        .font(Typeface.sans(13, weight: 600))
                        .foregroundStyle(chosen ? colors.onAccent : colors.muted)
                        .frame(maxWidth: .infinity)
                        .padding(.vertical, 8)
                        .background(chosen ? colors.accent : Color.clear, in: Capsule())
                        .contentShape(Capsule())
                }
                .buttonStyle(.plain)
                .accessibilityAddTraits(chosen ? .isSelected : [])
            }
        }
        .padding(4)
        .background(colors.raised, in: Capsule())
        .animation(.easeOut(duration: 0.16), value: byWeek)
    }
}

/// An arrow stepping the chart back or forward; faded where there is nothing more.
private struct StepButton: View {
    @Environment(\.colors) private var colors
    let glyph: Glyph
    let label: String
    let enabled: Bool
    let action: () -> Void

    var body: some View {
        Button(action: action) {
            LineIcon(glyph, size: 18)
                .foregroundStyle(colors.text)
                .frame(width: 36, height: 36)
                .background(colors.raised, in: Circle())
        }
        .buttonStyle(PressStyle())
        .disabled(!enabled)
        .opacity(enabled ? 1 : 0.35)
        .accessibilityLabel(label)
    }
}

/// A time for a tile or the total, short: "42 min", "1 h 5 min", or "0 min".
private func watchedShort(_ seconds: Int64) -> String { seconds < 60 ? "0 min" : watchedText(seconds) }

/// A time on the chart's side, as short as it gets: "30m", "1h", "1h30".
private func axisText(_ seconds: Int64) -> String {
    let minutes = seconds / 60
    if minutes < 60 { return "\(minutes)m" }
    if minutes % 60 == 0 { return "\(minutes / 60)h" }
    return "\(minutes / 60)h\(String(format: "%02d", minutes % 60))"
}

/// The top of the chart: the next round time at or above `seconds`, so the side reads in tidy steps.
private func niceTop(_ seconds: Int64) -> Int64 {
    let minutes = chartTops.first { $0 * 60 >= seconds } ?? ((seconds / 3600) + 1) * 60
    return minutes * 60
}

/// Round tops for the chart, in minutes.
private let chartTops: [Int64] = [2, 10, 20, 30, 60, 90, 120, 180, 240, 360, 480, 600, 720, 960, 1200, 1440]
