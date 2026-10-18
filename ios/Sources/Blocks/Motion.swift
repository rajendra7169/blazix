import BlazixCore
import SwiftUI

/// Rises into place the first time it appears: a short fade and a 14-point
/// lift. Items in a list pass their index, so they arrive one after another.
/// Reduced motion keeps only the fade; motion off shows it at once.
private struct RiseIn: ViewModifier {
    @Environment(\.appearance) private var appearance
    let index: Int
    @State private var shown = false

    func body(content: Content) -> some View {
        let level = appearance.motion
        content
            .opacity(shown || level == MotionLevel.off ? 1 : 0)
            .offset(y: shown || level != MotionLevel.full ? 0 : 14)
            .onAppear {
                if level == MotionLevel.off { shown = true; return }
                withAnimation(Motion.enter.delay(Double(min(index, 6)) * Motion.stagger)) { shown = true }
            }
    }
}

extension View {
    func riseIn(_ index: Int = 0) -> some View { modifier(RiseIn(index: index)) }

    /// Animates changes to `value`, unless motion is off.
    func animates<Value: Equatable>(_ animation: Animation, value: Value) -> some View {
        modifier(Animates(animation: animation, value: value))
    }
}

extension Appearance {
    /// The animation to use, or none when motion is off.
    func moving(_ animation: Animation) -> Animation? {
        motion == MotionLevel.off ? nil : animation
    }
}

private struct Animates<Value: Equatable>: ViewModifier {
    @Environment(\.appearance) private var appearance
    let animation: Animation
    let value: Value

    func body(content: Content) -> some View {
        content.animation(appearance.moving(animation), value: value)
    }
}

/// Buttons shrink a little while pressed, so every tap feels answered. Only
/// with full motion; otherwise they simply respond.
struct PressStyle: ButtonStyle {
    var pressed: CGFloat = 0.96

    func makeBody(configuration: Configuration) -> some View {
        Pressable(label: configuration.label, isPressed: configuration.isPressed, pressed: pressed)
    }
}

/// A style cannot read the environment itself, so it hands over to this view.
private struct Pressable<Label: View>: View {
    @Environment(\.appearance) private var appearance
    let label: Label
    let isPressed: Bool
    let pressed: CGFloat

    var body: some View {
        let moves = appearance.motion == MotionLevel.full
        label
            .scaleEffect(isPressed && moves ? pressed : 1)
            .animation(moves ? Motion.quick : nil, value: isPressed)
    }
}

/// The gentle moving sheen shown while something loads. It holds still when
/// motion is off.
struct Shimmer: View {
    @Environment(\.colors) private var colors
    @Environment(\.appearance) private var appearance
    @State private var phase: CGFloat = -1

    var body: some View {
        GeometryReader { geometry in
            LinearGradient(
                colors: [colors.surface, colors.raised, colors.surface],
                startPoint: .leading,
                endPoint: .trailing
            )
            .frame(width: geometry.size.width * 0.8)
            .offset(x: phase * geometry.size.width * 1.6)
        }
        .background(colors.surface)
        .clipped()
        .onAppear {
            guard appearance.motion != MotionLevel.off else { return }
            withAnimation(.linear(duration: 1.4).repeatForever(autoreverses: false)) { phase = 1 }
        }
    }
}

/// A thin line with a short bright stretch running along it, while something loads.
/// It holds still when motion is off.
struct RunningLine: View {
    @Environment(\.colors) private var colors
    @Environment(\.appearance) private var appearance
    @State private var phase: CGFloat = 0

    var body: some View {
        GeometryReader { geometry in
            ZStack(alignment: .leading) {
                Rectangle().fill(Color.white.opacity(0.2))
                Capsule()
                    .fill(colors.accent)
                    .frame(width: geometry.size.width * 0.3)
                    .offset(x: phase * geometry.size.width * 1.3 - geometry.size.width * 0.3)
            }
        }
        .frame(height: 2)
        .clipped()
        .onAppear {
            guard appearance.motion != MotionLevel.off else { return }
            withAnimation(.linear(duration: 1.1).repeatForever(autoreverses: false)) { phase = 1 }
        }
    }
}
