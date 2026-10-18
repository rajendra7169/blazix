import SwiftUI

/// Rises into place the first time it appears: a short fade and a 14-point
/// lift. Items in a list pass their index, so they arrive one after another.
private struct RiseIn: ViewModifier {
    let index: Int
    @State private var shown = false

    func body(content: Content) -> some View {
        content
            .opacity(shown ? 1 : 0)
            .offset(y: shown ? 0 : 14)
            .onAppear {
                withAnimation(Motion.enter.delay(Double(min(index, 6)) * Motion.stagger)) { shown = true }
            }
    }
}

extension View {
    func riseIn(_ index: Int = 0) -> some View { modifier(RiseIn(index: index)) }
}

/// Buttons shrink a little while pressed, so every tap feels answered.
struct PressStyle: ButtonStyle {
    var pressed: CGFloat = 0.96

    func makeBody(configuration: Configuration) -> some View {
        configuration.label
            .scaleEffect(configuration.isPressed ? pressed : 1)
            .animation(Motion.quick, value: configuration.isPressed)
    }
}

/// The gentle moving sheen shown while something loads.
struct Shimmer: View {
    @State private var phase: CGFloat = -1

    var body: some View {
        GeometryReader { geometry in
            LinearGradient(
                colors: [Palette.surface, Palette.raised, Palette.surface],
                startPoint: .leading,
                endPoint: .trailing
            )
            .frame(width: geometry.size.width * 0.8)
            .offset(x: phase * geometry.size.width * 1.6)
        }
        .background(Palette.surface)
        .clipped()
        .onAppear {
            withAnimation(.linear(duration: 1.4).repeatForever(autoreverses: false)) { phase = 1 }
        }
    }
}
