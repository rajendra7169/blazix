import Foundation

/// Sample items for the developer gallery and the Look & Feel previews, so a
/// preview shows real pictures without asking the service. The pictures are
/// from Creative Commons films by the Blender Foundation, the same as on Android.
enum Samples {
    static func picture(_ id: String) -> URL? { URL(string: "https://i.ytimg.com/vi/\(id)/hqdefault.jpg") }

    static let videos = [
        VideoData(id: "aqz-KE-bpKQ", title: "A big rabbit, a sunny meadow and three troublemakers", channel: "Blender Foundation",
                  meta: "Creative Commons · open film", picture: picture("aqz-KE-bpKQ"), corner: "10:35", badge: "4K"),
        VideoData(id: "WhWc3b3KhnY", title: "A shepherd girl and her dog chase spring", channel: "Blender Studio",
                  meta: "Creative Commons · open film", picture: picture("WhWc3b3KhnY"), corner: "7:45", badge: nil),
        VideoData(id: "eRsGyueVLvQ", title: "A lonely girl searches for her dragon", channel: "Blender Foundation",
                  meta: "Creative Commons · open film", picture: picture("eRsGyueVLvQ"), corner: "14:48", badge: nil),
    ]
}
