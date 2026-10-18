import SwiftUI

/// Every building block on one screen, for checking how they look and move on
/// a real device. A developer screen, reached from Library while the app is
/// being built.
struct BuildingBlocksView: View {
    @Environment(\.colors) private var colors
    @State private var chip = "All"
    @State private var smooth = true
    @State private var silence = false

    private let chips = ["All", "Videos", "Channels", "Under 4 min", "This week", "4K"]

    var body: some View {
        ScrollView {
            VStack(alignment: .leading, spacing: 20) {
                Text("Building blocks").font(TextStyle.display).foregroundStyle(colors.text).riseIn(0)
                SectionHeader(title: "Picked for you", action: "See all").riseIn(1)
                VideoCard(video: Samples.videos[0], why: "you finish most of their films").riseIn(2)
                ScrollView(.horizontal, showsIndicators: false) {
                    HStack(spacing: 8) {
                        ForEach(chips, id: \.self) { label in
                            Chip(label: label, selected: label == chip) { chip = label }
                        }
                    }
                }
                .riseIn(3)
                VideoRow(video: Samples.videos[1]).riseIn(4)
                VideoRow(video: Samples.videos[2]).riseIn(5)
                ChannelRow(name: "Open Film Studio", detail: "@openfilms · 577K subscribers", picture: nil) {
                    PrimaryButton(label: "Subscribe") {}
                }
                .riseIn(6)
                PlaylistRow(
                    title: "Open films, oldest first",
                    detail: "Open Film Studio · Playlist",
                    picture: Samples.picture("eRsGyueVLvQ"),
                    size: "17 videos"
                )
                .riseIn(6)
                SectionHeader(title: "Continue").riseIn(6)
                Thumbnail(url: Samples.picture("WhWc3b3KhnY"), corner: "14 min left", progress: 0.62)
                    .aspectRatio(16 / 9, contentMode: .fit)
                    .riseIn(6)
                VStack(spacing: 0) {
                    ToggleRow(title: "Smooth first", help: "Only pick what this phone plays without stutter", isOn: $smooth)
                    ToggleRow(title: "Skip silence", help: "Jump over quiet gaps", isOn: $silence)
                }
                .background(colors.surface, in: RoundedRectangle(cornerRadius: Corners.card, style: .continuous))
                .riseIn(6)
            }
            .padding(20)
        }
        // The way back, as on every screen opened from another; the title is the big one below.
        .safeAreaInset(edge: .top, spacing: 0) { ScreenHeader("").background(colors.ground) }
        .background(colors.ground)
    }
}
