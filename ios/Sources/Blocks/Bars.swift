import SwiftUI
import UIKit

/// An icon that is a button, with room around it for a thumb, as on Android.
struct IconButton: View {
    @Environment(\.colors) private var colors
    let glyph: Glyph
    let label: String
    var tint: Color?
    let action: () -> Void

    init(_ glyph: Glyph, label: String, tint: Color? = nil, action: @escaping () -> Void) {
        self.glyph = glyph
        self.label = label
        self.tint = tint
        self.action = action
    }

    var body: some View {
        Button(action: action) {
            LineIcon(glyph)
                .foregroundStyle(tint ?? colors.text)
                .frame(width: 44, height: 44)
                .contentShape(Circle())
        }
        .buttonStyle(PressStyle(pressed: 0.9))
        .accessibilityLabel(label)
    }
}

/// The top of a screen opened from another, as on Android: a way back, its title, and room for actions.
/// Screens that show it hide the system's own bar; swiping in from the left edge still goes back.
struct ScreenHeader<Actions: View>: View {
    @Environment(\.dismiss) private var dismiss
    @Environment(\.colors) private var colors
    let title: String
    let back: (() -> Void)?
    let actions: Actions

    init(_ title: String, back: (() -> Void)? = nil, @ViewBuilder actions: () -> Actions) {
        self.title = title
        self.back = back
        self.actions = actions()
    }

    var body: some View {
        HStack(spacing: 4) {
            IconButton(.back, label: "Back") {
                if let back { back() } else { dismiss() }
            }
            Text(title)
                .font(TextStyle.title)
                .foregroundStyle(colors.text)
                .lineLimit(1)
                .frame(maxWidth: .infinity, alignment: .leading)
            actions
        }
        .frame(height: 56)
        .padding(.horizontal, 8)
    }
}

extension ScreenHeader where Actions == EmptyView {
    init(_ title: String, back: (() -> Void)? = nil) {
        self.init(title, back: back) { EmptyView() }
    }
}

// With the system's bar hidden for Blazix's own header, a swipe in from the left edge still goes back,
// as it does everywhere else on the iPhone.
extension UINavigationController: UIGestureRecognizerDelegate {
    override open func viewDidLoad() {
        super.viewDidLoad()
        interactivePopGestureRecognizer?.delegate = self
    }

    public func gestureRecognizerShouldBegin(_ gestureRecognizer: UIGestureRecognizer) -> Bool {
        viewControllers.count > 1
    }
}

/// A word that is a button in a screen's header, such as Clear or Edit, in the accent, as on Android.
struct HeaderTextButton: View {
    @Environment(\.colors) private var colors
    let label: String
    let action: () -> Void

    init(_ label: String, action: @escaping () -> Void) {
        self.label = label
        self.action = action
    }

    var body: some View {
        Button(action: action) {
            Text(label)
                .font(TextStyle.label)
                .foregroundStyle(colors.accent)
                .padding(.horizontal, 12)
                .padding(.vertical, 8)
                .contentShape(Capsule())
        }
        .buttonStyle(PressStyle())
    }
}

/// The top of a sheet, as on Android: its title, and a way to close it.
struct SheetHeader: View {
    @Environment(\.dismiss) private var dismiss
    @Environment(\.colors) private var colors
    let title: String

    init(_ title: String) {
        self.title = title
    }

    var body: some View {
        HStack(spacing: 4) {
            Text(title)
                .font(TextStyle.heading)
                .foregroundStyle(colors.text)
                .lineLimit(1)
                .frame(maxWidth: .infinity, alignment: .leading)
            IconButton(.close, label: "Close", tint: colors.muted) { dismiss() }
        }
        .padding(.leading, 20)
        .padding(.trailing, 8)
        .padding(.top, 12)
    }
}

/// The app's spinner, the same as on Android and a computer: a thin ring with a bright round head whose tail fades
/// away behind it. It turns a little faster and slower on each lap, so it reads as moving rather than as a wheel going round.
struct Spinner: View {
    @Environment(\.colors) private var colors
    var size: CGFloat = 40
    var line: CGFloat = 3
    /// Its colour; the accent colour unless given.
    var tint: Color?

    var body: some View {
        let ink = tint ?? colors.accent
        TimelineView(.animation) { context in
            let lap = context.date.timeIntervalSinceReferenceDate.truncatingRemainder(dividingBy: Self.lapSeconds) / Self.lapSeconds
            let turn = lap + Self.sway * sin(2 * .pi * lap)
            ZStack {
                Circle().stroke(ink.opacity(Self.track), lineWidth: line)
                Circle()
                    .trim(from: 0, to: Self.tail)
                    .stroke(
                        AngularGradient(stops: [.init(color: ink.opacity(0), location: 0), .init(color: ink, location: Self.tail)], center: .center, angle: .zero),
                        style: StrokeStyle(lineWidth: line, lineCap: .butt)
                    )
                Circle()
                    .fill(ink)
                    .frame(width: line, height: line)
                    .offset(x: size / 2)
                    .rotationEffect(.degrees(Self.tail * 360))
            }
            .rotationEffect(.degrees(turn * 360))
        }
        .frame(width: size, height: size)
        .accessibilityLabel("Loading")
    }

    /// How long a lap takes, how much of the ring the tail covers, how bright the ring is under it, and how much of a
    /// lap the turn runs ahead and behind steady time.
    private static let lapSeconds = 1.0
    private static let tail: CGFloat = 290.0 / 360.0
    private static let track = 0.14
    private static let sway = 0.045
}

/// The spinner over a video: white on a soft dark circle, so it shows on a bright picture and a black one alike.
struct PictureSpinner: View {
    var size: CGFloat = 40
    var line: CGFloat = 3

    var body: some View {
        Spinner(size: size, line: line, tint: .white)
            .frame(width: size * 1.7, height: size * 1.7)
            .background(Color.black.opacity(0.35), in: Circle())
    }
}

/// The round play button, or while the video loads, the same circle with the spinner turning inside it,
/// so the buttons beside it stay where they are and nothing is drawn over them.
struct PlayOrWait: View {
    let loading: Bool
    let playing: Bool
    var size: CGFloat
    let action: () -> Void

    var body: some View {
        if loading {
            Spinner(size: size * 0.5, line: 3, tint: .white)
                .frame(width: size, height: size)
                .background(Color.black.opacity(0.45), in: Circle())
        } else {
            RoundButton(playing ? .pause : .play, label: playing ? "Pause" : "Play", size: size, action: action)
        }
    }
}

/// A round control on the picture: a white icon on a dark circle.
struct RoundButton: View {
    let glyph: Glyph
    let label: String
    var size: CGFloat = 44
    let action: () -> Void

    init(_ glyph: Glyph, label: String, size: CGFloat = 44, action: @escaping () -> Void) {
        self.glyph = glyph
        self.label = label
        self.size = size
        self.action = action
    }

    var body: some View {
        Button(action: action) {
            LineIcon(glyph, size: size * 0.45)
                .foregroundStyle(.white)
                .frame(width: size, height: size)
                .background(Color.black.opacity(0.45), in: Circle())
                .contentShape(Circle())
        }
        .buttonStyle(.plain)
        .accessibilityLabel(label)
    }
}
