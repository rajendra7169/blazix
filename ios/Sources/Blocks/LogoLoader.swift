import BlazixCore
import SwiftUI

/// The app's loading mark, the same as on Android and a computer: the outline of the Blazix flame and play mark, drawn
/// as a faint line with a bright stretch running round it. The stretch grows and shrinks as it goes, so it reads as the
/// shape being drawn and let go again rather than as a dot going round. With motion reduced or off the whole outline
/// only breathes, brighter and fainter.
///
/// `size` is the width of the mark, which is a little wider than tall: about 20 points beside words or in a row, 40 for
/// a page, and 52 for a large wait such as a picture being cast.
struct LogoLoader: View {
    @Environment(\.colors) private var colors
    @Environment(\.appearance) private var appearance
    var size: CGFloat = 40
    /// Its colour; the accent colour unless given.
    var tint: Color?
    /// The colour of the outline under the running stretch; a faint shade of the tint unless given.
    var track: Color?

    var body: some View {
        let ink = tint ?? colors.accent
        let under = track ?? ink.opacity(Self.trackShade)
        let line = min(max(size * Self.lineShare, Self.minLine), Self.maxLine)
        let still = appearance.motion != MotionLevel.full
        // Thirty frames a second are smooth enough for a mark this small, and half the work of a fast screen's sixty
        // or more while something loads; it needs no more than that to read as running round.
        TimelineView(.animation(minimumInterval: Self.frameSeconds)) { context in
            let seconds = context.date.timeIntervalSinceReferenceDate
            if still {
                let breath = seconds.truncatingRemainder(dividingBy: Self.pulseSeconds) / Self.pulseSeconds
                let glow = 0.5 - 0.5 * cos(2 * .pi * breath)
                LogoOutline()
                    .stroke(ink.opacity(Self.pulseLow + (1 - Self.pulseLow) * glow), style: Self.style(line, round: false))
            } else {
                // Two laps to a cycle: the head runs a little ahead and behind steady time, and the stretch behind it
                // is longest halfway through, so the end of the cycle meets its start without a jump.
                let time = CGFloat(seconds.truncatingRemainder(dividingBy: Self.cycleSeconds) / Self.cycleSeconds)
                let laps = 2 * time + Self.sway * sin(4 * .pi * time)
                let reach = Self.shortest + (Self.longest - Self.shortest) * (0.5 - 0.5 * cos(2 * .pi * time))
                ZStack {
                    LogoOutline().stroke(under, style: Self.style(line, round: false))
                    // Laid over each other, each shorter and ending at the head, so the stretch brightens towards the
                    // head without a seam between its parts; the last, shortest one is drawn whole with a round end.
                    ForEach(0..<Self.layers, id: \.self) { layer in
                        let back = reach * CGFloat(Self.layers - layer) / CGFloat(Self.layers)
                        OutlineStretch(from: laps - back, to: laps, ink: ink.opacity(Self.layerShade), style: Self.style(line, round: false))
                    }
                    OutlineStretch(from: laps - reach / CGFloat(Self.layers), to: laps, ink: ink, style: Self.style(line, round: true))
                }
            }
        }
        .padding(line / 2)
        .frame(width: size, height: size)
        .accessibilityLabel("Loading")
    }

    private static func style(_ line: CGFloat, round: Bool) -> StrokeStyle {
        StrokeStyle(lineWidth: line, lineCap: round ? .round : .butt, lineJoin: .round)
    }

    /// How long two laps take, and how long one breath takes when the mark only breathes.
    private static let cycleSeconds = 3.2
    /// The shortest time between two of its frames.
    private static let frameSeconds: Double = 1.0 / 30
    private static let pulseSeconds = 1.6
    /// How faint the breathing outline gets, and how faint the outline under the running stretch is.
    private static let pulseLow = 0.3
    private static let trackShade = 0.22
    /// How much of the way round the stretch reaches at its shortest and longest, how many layers it is drawn in and
    /// how strong each one is, and how far ahead and behind steady time it runs.
    private static let shortest: CGFloat = 0.18
    private static let longest: CGFloat = 0.5
    private static let layers = 8
    private static let layerShade = 0.3
    private static let sway: CGFloat = 0.03
    /// The line's width as a part of the mark's width, and the thinnest and thickest it gets.
    private static let lineShare: CGFloat = 0.065
    private static let minLine: CGFloat = 1.5
    private static let maxLine: CGFloat = 3.5
}

/// The stretch of the outline from `from` to `to`, as parts of the way round from the tip of the play mark; it may
/// start before 0 or end after 1, and is then taken round past the start.
private struct OutlineStretch: View {
    let from: CGFloat
    let to: CGFloat
    let ink: Color
    let style: StrokeStyle

    var body: some View {
        let start = from - floor(from)
        let end = start + (to - from)
        ZStack {
            LogoOutline().trim(from: start, to: min(end, 1)).stroke(ink, style: style)
            if end > 1 {
                LogoOutline().trim(from: 0, to: end - 1).stroke(ink, style: style)
            }
        }
    }
}

/// The loading mark over a video: the accent colour round a faint white outline, on a soft dark circle, so it shows
/// on a bright picture and a black one alike.
struct PictureLoader: View {
    var size: CGFloat = 40

    var body: some View {
        LogoLoader(size: size, track: Color.white.opacity(0.3))
            .frame(width: size * 1.7, height: size * 1.7)
            .background(Color.black.opacity(0.35), in: Circle())
    }
}

/// The mark at the foot of a list while more of it is on its way.
struct MoreLoader: View {
    var body: some View {
        LogoLoader(size: 28)
            .frame(maxWidth: .infinity)
            .padding(.vertical, 12)
    }
}

/// The outer outline of the Blazix mark, traced from the app icon: from the tip of the play mark round the bottom,
/// along each tongue of the flame and back over the top. Fitted, centred, into the largest square the frame holds.
struct LogoOutline: Shape {
    func path(in rect: CGRect) -> Path {
        let side = min(rect.width, rect.height)
        let left = rect.midX - side / 2
        let top = rect.midY - side / 2
        let points = Self.points
        var path = Path()
        path.move(to: CGPoint(x: left + points[0] * side, y: top + points[1] * side))
        var at = 2
        while at + 1 < points.count {
            path.addLine(to: CGPoint(x: left + points[at] * side, y: top + points[at + 1] * side))
            at += 2
        }
        path.closeSubpath()
        return path
    }

    /// Pairs of numbers on a 1000-wide square, the mark centred in it; the same numbers as on Android.
    private static let points: [CGFloat] = (
        "1000 554 996 584 987 611 979 626 968 640 959 651 947 660 904 690 793 763 737 799 663 844 643 854 618 862 596 "
            + "865 568 865 546 862 516 851 491 837 466 816 439 782 409 730 382 689 365 668 342 647 321 633 297 621 268 610 "
            + "240 603 242 601 284 596 314 598 338 602 358 607 399 622 400 621 398 617 380 598 353 577 334 566 311 557 287 "
            + "550 261 546 231 546 133 557 93 557 58 553 39 548 18 542 0 534 31 531 46 528 71 520 109 503 159 475 193 462 "
            + "212 456 233 452 247 451 271 451 306 456 343 467 380 484 440 518 469 530 505 539 524 542 530 541 532 534 527 "
            + "517 520 499 510 482 495 460 477 439 460 425 425 402 390 386 350 377 318 373 261 368 215 360 192 353 165 342 "
            + "142 329 135 323 137 321 164 321 172 320 208 312 247 296 294 271 316 261 346 252 377 246 402 246 427 250 441 "
            + "254 474 267 503 281 522 293 526 293 526 289 514 264 496 238 484 223 469 208 456 197 419 174 394 163 368 155 "
            + "341 149 369 142 394 138 424 135 455 135 505 141 534 149 563 161 582 170 606 183 665 225 778 314 954 457 970 "
            + "473 987 501 996 527"
    ).split(separator: " ").map { CGFloat(Double($0) ?? 0) / 1000 }
}
