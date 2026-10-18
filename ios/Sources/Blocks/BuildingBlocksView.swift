import SwiftUI

/// Every building block on one screen, for checking how they look and move on
/// a real device. A developer screen, reached from Library while the app is
/// being built. The pictures are from Creative Commons films by the Blender
/// Foundation, the same as on Android.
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
                VideoCard(video: Self.videos[0], why: "you finish most of their films").riseIn(2)
                ScrollView(.horizontal, showsIndicators: false) {
                    HStack(spacing: 8) {
                        ForEach(chips, id: \.self) { label in
                            Chip(label: label, selected: label == chip) { chip = label }
                        }
                    }
                }
                .riseIn(3)
                VideoRow(video: Self.videos[1]).riseIn(4)
                VideoRow(video: Self.videos[2]).riseIn(5)
                ChannelRow(name: "Open Film Studio", detail: "@openfilms · 577K subscribers", picture: nil) {
                    PrimaryButton(label: "Subscribe") {}
                }
                .riseIn(6)
                PlaylistRow(
                    title: "Open films, oldest first",
                    detail: "Open Film Studio · Playlist",
                    picture: Self.picture("eRsGyueVLvQ"),
                    size: "17 videos"
                )
                .riseIn(6)
                SectionHeader(title: "Continue").riseIn(6)
                Thumbnail(url: Self.picture("WhWc3b3KhnY"), corner: "14 min left", progress: 0.62)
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
        .background(colors.ground)
    }

    private static func picture(_ id: String) -> URL? { URL(string: "https://i.ytimg.com/vi/\(id)/hqdefault.jpg") }

    private static let videos = [
        VideoData(id: "aqz-KE-bpKQ", title: "A big rabbit, a sunny meadow and three troublemakers", channel: "Blender Foundation",
                  meta: "Blender Foundation · Creative Commons · open film", picture: picture("aqz-KE-bpKQ"), corner: "10:35", badge: "4K"),
        VideoData(id: "WhWc3b3KhnY", title: "A shepherd girl and her dog chase spring", channel: "Blender Studio",
                  meta: "Creative Commons · open film", picture: picture("WhWc3b3KhnY"), corner: "7:45", badge: nil),
        VideoData(id: "eRsGyueVLvQ", title: "A lonely girl searches for her dragon", channel: "Blender Foundation",
                  meta: "Creative Commons · open film", picture: picture("eRsGyueVLvQ"), corner: "14:48", badge: nil),
    ]
}
