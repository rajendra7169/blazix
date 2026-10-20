import SwiftUI

/// The slowest and fastest a video plays, and the smallest step between speeds, as on Android.
let minSpeed: Float = 0.25
let maxSpeed: Float = 10
let speedStep: Float = 0.05

/// The speeds most used, a tap away.
let speedChips: [Float] = [1, 1.25, 1.5, 2, 3, 4, 6, 8, 10]

/// `speed` on the nearest step, between the slowest and fastest.
func roundSpeed(_ speed: Float) -> Float {
    let stepped = (speed / speedStep).rounded() * speedStep
    return (min(maxSpeed, max(minSpeed, stepped)) * 100).rounded() / 100
}

/// 1 as "1.00×", 1.5 as "1.50×", 10 as "10.0×": the large readout.
func speedReadout(_ speed: Float) -> String {
    let hundredths = Int((speed * 100).rounded())
    if hundredths >= 1000 { return "\(hundredths / 100).\((hundredths % 100) / 10)×" }
    return "\(hundredths / 100)." + String(format: "%02d", hundredths % 100) + "×"
}

/// 1 as "1×", 1.5 as "1.5×", 1.25 as "1.25×": as short as the speed allows.
func speedShort(_ speed: Float) -> String {
    let hundredths = Int((speed * 100).rounded())
    let whole = hundredths / 100
    let part = hundredths % 100
    if part == 0 { return "\(whole)×" }
    if part % 10 == 0 { return "\(whole).\(part / 10)×" }
    return "\(whole)." + String(format: "%02d", part) + "×"
}

/// Speed as the service's app sets it, as on Android: the speed large in the middle with a step slower
/// and faster either side, a slider from a quarter to ten times, and the speeds most used as chips. The
/// slider gives its first part to the speeds up to 2×, where a small difference matters, and the rest to
/// the fast ones.
struct SpeedControl: View {
    @Environment(\.colors) private var colors
    let speed: Float
    let onSpeed: (Float) -> Void

    var body: some View {
        VStack(spacing: 10) {
            HStack(spacing: 16) {
                IconButton(.minus, label: "Slower") { if speed > minSpeed { onSpeed(roundSpeed(speed - speedStep)) } }
                Text(speedReadout(speed))
                    .font(Typeface.sans(34, weight: 700))
                    .foregroundStyle(colors.text)
                    .frame(minWidth: 132)
                IconButton(.plus, label: "Faster") { if speed < maxSpeed { onSpeed(roundSpeed(speed + speedStep)) } }
            }
            Slider(value: Binding(get: { Double(Self.sliderAt(speed)) }, set: { onSpeed(roundSpeed(Self.speedAt(Float($0)))) }), in: 0...1)
                .tint(colors.accent)
            ScrollView(.horizontal, showsIndicators: false) {
                HStack(spacing: 8) {
                    ForEach(speedChips, id: \.self) { chip in
                        Chip(label: speedShort(chip), selected: roundSpeed(speed) == chip) { onSpeed(chip) }
                    }
                }
            }
        }
        .padding(.horizontal, 16)
        .padding(.vertical, 6)
    }

    /// Where on the slider `speed` sits: its first 60% runs to 2×, the rest to 10×.
    private static func sliderAt(_ speed: Float) -> Float {
        speed <= slowEnd
            ? (speed - minSpeed) / (slowEnd - minSpeed) * slowShare
            : slowShare + (speed - slowEnd) / (maxSpeed - slowEnd) * (1 - slowShare)
    }

    /// The speed at `position` on the slider, from 0 to 1.
    private static func speedAt(_ position: Float) -> Float {
        position <= slowShare
            ? minSpeed + position / slowShare * (slowEnd - minSpeed)
            : slowEnd + (position - slowShare) / (1 - slowShare) * (maxSpeed - slowEnd)
    }

    private static let slowEnd: Float = 2
    private static let slowShare: Float = 0.6
}
