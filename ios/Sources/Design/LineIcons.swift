import SwiftUI

/// Blazix's own line icons, the very paths the Android app draws (ui/icons/BlazixIcons.kt), on a
/// 24-unit grid with a 2-unit round stroke, so both apps look the same. Made from that file; keep
/// the two in step.
struct Glyph: Hashable {
    /// Drawn as a line.
    let stroke: String?
    /// Filled in, such as the triangle of Play.
    let fill: String?

    static let home = Glyph(stroke: "M4 11l8-7 8 7v9a1 1 0 0 1-1 1h-4v-6h-6v6H5a1 1 0 0 1-1-1z", fill: nil)
    static let shorts = Glyph(stroke: "M9 2.5h6a3 3 0 0 1 3 3v13a3 3 0 0 1-3 3H9a3 3 0 0 1-3-3v-13a3 3 0 0 1 3-3z", fill: "M10.5 9.5l4 2.5-4 2.5z")
    static let explore = Glyph(stroke: "M12 3a9 9 0 1 0 0 18 9 9 0 0 0 0-18zM15.5 8.5l-2 5-5 2 2-5z", fill: nil)
    static let offline = Glyph(stroke: "M12 4v11M7 10l5 5 5-5M5 20h14", fill: nil)
    static let library = Glyph(stroke: "M5 4h4a1 1 0 0 1 1 1v14a1 1 0 0 1-1 1H5a1 1 0 0 1-1-1V5a1 1 0 0 1 1-1zM15 4h4a1 1 0 0 1 1 1v14a1 1 0 0 1-1 1h-4a1 1 0 0 1-1-1V5a1 1 0 0 1 1-1z", fill: nil)
    static let search = Glyph(stroke: "M11 4a7 7 0 1 0 0 14 7 7 0 0 0 0-14zM20 20l-3.5-3.5", fill: nil)
    static let back = Glyph(stroke: "M15 5l-7 7 7 7", fill: nil)
    static let pause = Glyph(stroke: nil, fill: "M7 5h3v14H7zM14 5h3v14h-3z")
    static let play = Glyph(stroke: nil, fill: "M8 5l11 7-11 7z")
    static let close = Glyph(stroke: "M6 6l12 12M18 6L6 18", fill: nil)
    static let down = Glyph(stroke: "M6 9l6 6 6-6", fill: nil)
    static let up = Glyph(stroke: "M6 15l6-6 6 6", fill: nil)
    static let next = Glyph(stroke: "M6 5l9 7-9 7zM18 5v14", fill: nil)
    static let previous = Glyph(stroke: "M18 5l-9 7 9 7zM6 5v14", fill: nil)
    static let fullscreen = Glyph(stroke: "M4 9V4h5M15 4h5v5M20 15v5h-5M9 20H4v-5", fill: nil)
    static let exitFullscreen = Glyph(stroke: "M9 4v5H4M20 9h-5V4M15 20v-5h5M4 15h5v5", fill: nil)
    static let captions = Glyph(stroke: "M4 6h16a1 1 0 0 1 1 1v10a1 1 0 0 1-1 1H4a1 1 0 0 1-1-1V7a1 1 0 0 1 1-1zM10 10.5a2 2 0 1 0 0 3M17 10.5a2 2 0 1 0 0 3", fill: nil)
    static let thumbUp = Glyph(stroke: "M7 11v9H4v-9zM7 11l4-7a2 2 0 0 1 2.7 1.8L13 10h5.5a2 2 0 0 1 2 2.3l-1.2 6A2 2 0 0 1 17.3 20H7", fill: nil)
    static let thumbUpFilled = Glyph(stroke: nil, fill: "M7 11v9H4v-9zM7 11l4-7a2 2 0 0 1 2.7 1.8L13 10h5.5a2 2 0 0 1 2 2.3l-1.2 6A2 2 0 0 1 17.3 20H7z")
    static let thumbDown = Glyph(stroke: "M17 13V4h3v9zM17 13l-4 7a2 2 0 0 1-2.7-1.8L11 14H5.5a2 2 0 0 1-2-2.3l1.2-6A2 2 0 0 1 6.7 4H17", fill: nil)
    static let thumbDownFilled = Glyph(stroke: nil, fill: "M17 13V4h3v9zM17 13l-4 7a2 2 0 0 1-2.7-1.8L11 14H5.5a2 2 0 0 1-2-2.3l1.2-6A2 2 0 0 1 6.7 4H17z")
    static let share = Glyph(stroke: "M14 5l6 6-6 6M20 11H10a6 6 0 0 0-6 6v2", fill: nil)
    static let comment = Glyph(stroke: "M5 5h14a1 1 0 0 1 1 1v10a1 1 0 0 1-1 1H9l-4 3v-3a1 1 0 0 1-1-1V6a1 1 0 0 1 1-1z", fill: nil)
    static let settings = Glyph(stroke: "M10.37 5.19L10.51 2.62A9.5 9.5 0 0 1 13.49 2.62L13.63 5.19A7 7 0 0 1 15.66 6.03L17.58 4.31A9.5 9.5 0 0 1 19.69 6.42L17.97 8.34A7 7 0 0 1 18.81 10.37L21.38 10.51A9.5 9.5 0 0 1 21.38 13.49L18.81 13.63A7 7 0 0 1 17.97 15.66L19.69 17.58A9.5 9.5 0 0 1 17.58 19.69L15.66 17.97A7 7 0 0 1 13.63 18.81L13.49 21.38A9.5 9.5 0 0 1 10.51 21.38L10.37 18.81A7 7 0 0 1 8.34 17.97L6.42 19.69A9.5 9.5 0 0 1 4.31 17.58L6.03 15.66A7 7 0 0 1 5.19 13.63L2.62 13.49A9.5 9.5 0 0 1 2.62 10.51L5.19 10.37A7 7 0 0 1 6.03 8.34L4.31 6.42A9.5 9.5 0 0 1 6.42 4.31L8.34 6.03A7 7 0 0 1 10.37 5.19ZM12 9a3 3 0 1 0 0 6 3 3 0 0 0 0-6z", fill: nil)
    static let tune = Glyph(stroke: "M4 7h9M17 7h3M15 5v4M4 17h3M11 17h9M9 15v4", fill: nil)
    static let mic = Glyph(stroke: "M12 3a3 3 0 0 1 3 3v6a3 3 0 0 1-6 0V6a3 3 0 0 1 3-3zM5.5 11a6.5 6.5 0 0 0 13 0M12 17.5V21", fill: nil)
    static let person = Glyph(stroke: "M12 12a4 4 0 1 0 0-8 4 4 0 0 0 0 8zM4.5 20.5a7.5 7.5 0 0 1 15 0", fill: nil)
    static let heart = Glyph(stroke: "M12 20s-7.5-4.6-7.5-10.2A4.2 4.2 0 0 1 12 7.3a4.2 4.2 0 0 1 7.5 2.5C19.5 15.4 12 20 12 20z", fill: nil)
    static let heartFilled = Glyph(stroke: nil, fill: "M12 20s-7.5-4.6-7.5-10.2A4.2 4.2 0 0 1 12 7.3a4.2 4.2 0 0 1 7.5 2.5C19.5 15.4 12 20 12 20z")
    static let later = Glyph(stroke: "M12 3a9 9 0 1 0 0 18 9 9 0 0 0 0-18zM12 7.5V12l3 2", fill: nil)
    static let save = Glyph(stroke: "M6.5 4h11v16.5L12 16.8l-5.5 3.7z", fill: nil)
    static let saveFilled = Glyph(stroke: nil, fill: "M6.5 4h11v16.5L12 16.8l-5.5 3.7z")
    static let history = Glyph(stroke: "M3.5 12a8.5 8.5 0 1 0 2.5-6M3.5 4v4h4M12 8v4.2l2.8 1.8", fill: nil)
    static let check = Glyph(stroke: "M5 12.5l4.5 4.5L19 7.5", fill: nil)
    static let forward = Glyph(stroke: "M9 5l7 7-7 7", fill: nil)
    static let palette = Glyph(stroke: "M12 3.5a8.5 8.5 0 0 0 0 17c1 0 1.6-.7 1.6-1.5 0-1.1-.9-1.5-.9-2.4 0-.9.8-1.6 1.7-1.6h2.1a4 4 0 0 0 4-4c0-4.3-3.8-7.5-8.5-7.5z", fill: "M7.6 11.2a1.2 1.2 0 1 0 0 .1zM10 7.6a1.2 1.2 0 1 0 0 .1zM14.4 7.6a1.2 1.2 0 1 0 0 .1z")
    static let wrench = Glyph(stroke: "M14.5 6.5a4 4 0 0 0 5 5l-8 8a2.1 2.1 0 0 1-3-3l8-8a4 4 0 0 0-2-2z", fill: nil)
    static let link = Glyph(stroke: "M10 14a4.5 4.5 0 0 0 6.36 0l3.18-3.18a4.5 4.5 0 0 0-6.36-6.36l-1.1 1.1M14 10a4.5 4.5 0 0 0-6.36 0l-3.18 3.18a4.5 4.5 0 0 0 6.36 6.36l1.1-1.1", fill: nil)
    static let globe = Glyph(stroke: "M12 3a9 9 0 1 0 0 18 9 9 0 0 0 0-18zM3 12h18M12 3a13.5 13.5 0 0 1 0 18M12 3a13.5 13.5 0 0 0 0 18", fill: nil)
    static let calendar = Glyph(stroke: "M5 5h14a1 1 0 0 1 1 1v13a1 1 0 0 1-1 1H5a1 1 0 0 1-1-1V6a1 1 0 0 1 1-1zM4 10h16M8 3v4M16 3v4", fill: nil)
    static let chart = Glyph(stroke: "M4 20h16M6 16l4-5 3 3 5-7", fill: nil)
    static let bell = Glyph(stroke: "M6 17v-6a6 6 0 0 1 12 0v6l1.5 2h-15zM10 21h4", fill: nil)
    static let place = Glyph(stroke: "M12 21s-6.5-6-6.5-11a6.5 6.5 0 0 1 13 0c0 5-6.5 11-6.5 11zM12 8a2 2 0 1 0 0 4 2 2 0 0 0 0-4z", fill: nil)
    static let dot = Glyph(stroke: nil, fill: "M12 3a9 9 0 1 0 0 18 9 9 0 0 0 0-18z")
    static let more = Glyph(stroke: "M9 6l6 6-6 6", fill: nil)
    static let volume = Glyph(stroke: "M4 9.5h3.5L12 5.5v13l-4.5-4H4zM15.5 9.5a3.5 3.5 0 0 1 0 5M18 7a7 7 0 0 1 0 10", fill: nil)
    static let volumeOff = Glyph(stroke: "M4 9.5h3.5L12 5.5v13l-4.5-4H4zM16 9.5l5 5M21 9.5l-5 5", fill: nil)
    static let speed = Glyph(stroke: "M5 18a8.5 8.5 0 1 1 14 0M12 14l3.5-5", fill: nil)
    static let timer = Glyph(stroke: "M12 21a7.5 7.5 0 1 0 0-15 7.5 7.5 0 0 0 0 15zM12 10v3.5l2 1.5M9.5 3h5M18.5 6.5l1.5-1.5", fill: nil)
    static let eye = Glyph(stroke: "M2.5 12s3.5-6.5 9.5-6.5 9.5 6.5 9.5 6.5-3.5 6.5-9.5 6.5S2.5 12 2.5 12zM12 9a3 3 0 1 0 0 6 3 3 0 0 0 0-6z", fill: nil)
    static let eyeOff = Glyph(stroke: "M2.5 12s3.5-6.5 9.5-6.5 9.5 6.5 9.5 6.5-3.5 6.5-9.5 6.5S2.5 12 2.5 12zM12 9a3 3 0 1 0 0 6 3 3 0 0 0 0-6zM4 4l16 16", fill: nil)
    static let unlock = Glyph(stroke: "M6 11h12a1 1 0 0 1 1 1v8a1 1 0 0 1-1 1H6a1 1 0 0 1-1-1v-8a1 1 0 0 1 1-1zM8 11V7.5a4 4 0 0 1 7.7-1.5", fill: nil)
    static let lock = Glyph(stroke: "M6 11h12a1 1 0 0 1 1 1v8a1 1 0 0 1-1 1H6a1 1 0 0 1-1-1v-8a1 1 0 0 1 1-1zM8 11V7.5a4 4 0 0 1 8 0V11", fill: nil)
    static let block = Glyph(stroke: "M12 3a9 9 0 1 0 0 18 9 9 0 0 0 0-18zM5.6 5.6l12.8 12.8", fill: nil)
    static let trash = Glyph(stroke: "M4 7h16M9.5 7V4.5h5V7M6.5 7l.9 12.1a1 1 0 0 0 1 .9h7.2a1 1 0 0 0 1-.9L17.5 7M10 11v5M14 11v5", fill: nil)
    static let signal = Glyph(stroke: "M5 20v-2M10 20v-6M15 20V10M20 20V5", fill: nil)
    static let wifi = Glyph(stroke: "M2.5 9.5a14 14 0 0 1 19 0M5.5 13a9.5 9.5 0 0 1 13 0M8.5 16.5a5 5 0 0 1 7 0M12 20h.01", fill: nil)
    static let skip = Glyph(stroke: "M4 6.5l7.5 5.5-7.5 5.5zM12.5 6.5l7.5 5.5-7.5 5.5z", fill: nil)
    static let quality = Glyph(stroke: "M4 6h16a1 1 0 0 1 1 1v10a1 1 0 0 1-1 1H4a1 1 0 0 1-1-1V7a1 1 0 0 1 1-1zM7 9.5v5M10.5 9.5v5M7 12h3.5M13.5 9.5v5H15a2.5 2.5 0 0 0 0-5z", fill: nil)
    static let pin = Glyph(stroke: "M9 3h6M10 3v6l-3 4h10l-3-4V3M12 13v8", fill: nil)
    static let pictureInPicture = Glyph(stroke: "M4 5h16a1 1 0 0 1 1 1v12a1 1 0 0 1-1 1H4a1 1 0 0 1-1-1V6a1 1 0 0 1 1-1zM12.5 12h5v4h-5z", fill: nil)
    static let moon = Glyph(stroke: "M20 14.5A8.5 8.5 0 0 1 9.5 4a8.5 8.5 0 1 0 10.5 10.5z", fill: nil)
    static let music = Glyph(stroke: "M9 18V5.5l10-2V16M9 18a2.5 2.5 0 1 1-5 0 2.5 2.5 0 0 1 5 0zM19 16a2.5 2.5 0 1 1-5 0 2.5 2.5 0 0 1 5 0z", fill: nil)
    static let grid = Glyph(stroke: "M4 4h6.5v6.5H4zM13.5 4H20v6.5h-6.5zM4 13.5h6.5V20H4zM13.5 13.5H20V20h-6.5z", fill: nil)
    static let rows = Glyph(stroke: "M9 6h11M9 12h11M9 18h11M4.5 6h.01M4.5 12h.01M4.5 18h.01", fill: nil)
    static let sun = Glyph(stroke: "M12 8a4 4 0 1 0 0 8 4 4 0 0 0 0-8zM12 2.5V4M12 20v1.5M5.3 5.3l1 1M17.7 17.7l1 1M2.5 12H4M20 12h1.5M5.3 18.7l1-1M17.7 6.3l1-1", fill: nil)
    static let info = Glyph(stroke: "M12 3a9 9 0 1 0 0 18 9 9 0 0 0 0-18zM12 11v5M12 7.6h.01", fill: nil)
    static let importFile = Glyph(stroke: "M12 3.5v11M7.5 10l4.5 4.5 4.5-4.5M4 15.5V19a1 1 0 0 0 1 1h14a1 1 0 0 0 1-1v-3.5", fill: nil)
    static let exportFile = Glyph(stroke: "M12 14.5v-11M7.5 8L12 3.5 16.5 8M4 15.5V19a1 1 0 0 0 1 1h14a1 1 0 0 0 1-1v-3.5", fill: nil)
    static let queue = Glyph(stroke: "M4 6h13M4 11h13M4 16h7M15 14.5l5 3-5 3z", fill: nil)
    static let queueAdd = Glyph(stroke: "M4 6h13M4 11h13M4 16h7M17 13.5v7M13.5 17h7", fill: nil)
    static let shuffle = Glyph(stroke: "M16 3.5h4.5V8M4 20L20.5 3.5M20.5 16v4.5H16M14.5 14.5l6 6M4 4l5 5", fill: nil)
    static let loop = Glyph(stroke: "M17 2.5L20.5 6 17 9.5M3.5 11V9a3 3 0 0 1 3-3h14M7 21.5L3.5 18 7 14.5M20.5 13v2a3 3 0 0 1-3 3h-14", fill: nil)
    static let loopOne = Glyph(stroke: "M17 2.5L20.5 6 17 9.5M3.5 11V9a3 3 0 0 1 3-3h14M7 21.5L3.5 18 7 14.5M20.5 13v2a3 3 0 0 1-3 3h-14M11 10.5l1.5-1.5v6", fill: nil)
    static let album = Glyph(stroke: "M12 3a9 9 0 1 0 0 18 9 9 0 0 0 0-18zM12 9.5a2.5 2.5 0 1 0 0 5 2.5 2.5 0 0 0 0-5z", fill: nil)
    static let lyrics = Glyph(stroke: "M4 6h16M4 11h16M4 16h10", fill: nil)
    static let textSize = Glyph(stroke: "M5 7V5h14v2M12 5v14M9 19h6", fill: nil)
    static let sparkle = Glyph(stroke: "M12 3l1.8 5.2L19 10l-5.2 1.8L12 17l-1.8-5.2L5 10l5.2-1.8zM18.5 15.5l.7 2 2 .7-2 .7-.7 2-.7-2-2-.7 2-.7z", fill: nil)
    static let equalizer = Glyph(stroke: "M6 4v5M6 13v7M4 11h4M12 4v9M12 17v3M10 15h4M18 4v3M18 11v9M16 9h4", fill: nil)
    static let touch = Glyph(stroke: "M9 11V5a1.5 1.5 0 0 1 3 0v6M12 10.5a1.5 1.5 0 0 1 3 0V12M15 11.5a1.5 1.5 0 0 1 3 0v3a6.5 6.5 0 0 1-6.5 6.5H11a6 6 0 0 1-4.9-2.5l-1.6-3a1.5 1.5 0 0 1 2.4-1.8L9 16", fill: nil)
    static let cast = Glyph(stroke: "M3 16a5 5 0 0 1 5 5M3 12a9 9 0 0 1 9 9M3 8V6a1 1 0 0 1 1-1h16a1 1 0 0 1 1 1v12a1 1 0 0 1-1 1h-5M3.5 20.5h.01", fill: nil)
    static let tv = Glyph(stroke: "M3 6a1 1 0 0 1 1-1h16a1 1 0 0 1 1 1v11a1 1 0 0 1-1 1H4a1 1 0 0 1-1-1zM8 21h8", fill: nil)
    static let speaker = Glyph(stroke: "M6 4a2 2 0 0 1 2-2h8a2 2 0 0 1 2 2v16a2 2 0 0 1-2 2H8a2 2 0 0 1-2-2zM9 14a3 3 0 1 0 6 0a3 3 0 1 0-6 0M12 6.5h.01", fill: nil)
    static let star = Glyph(stroke: "M12 3.5l2.6 5.3 5.9.9-4.3 4.1 1 5.8L12 16.8l-5.2 2.8 1-5.8-4.3-4.1 5.9-.9z", fill: nil)
    static let starFilled = Glyph(stroke: nil, fill: "M12 3.5l2.6 5.3 5.9.9-4.3 4.1 1 5.8L12 16.8l-5.2 2.8 1-5.8-4.3-4.1 5.9-.9z")
    static let shield = Glyph(stroke: "M12 3l7.5 3v5.5c0 4.5-3.2 8.3-7.5 9.5-4.3-1.2-7.5-5-7.5-9.5V6z", fill: nil)
    static let bolt = Glyph(stroke: "M13 3L5 13.5h6L10 21l8-10.5h-6z", fill: nil)
    static let refresh = Glyph(stroke: "M20 11.5A8 8 0 0 0 6.3 6.3L4 8.5M4 4v4.5h4.5M4 12.5a8 8 0 0 0 13.7 5.2L20 15.5M20 20v-4.5h-4.5", fill: nil)
    static let plus = Glyph(stroke: "M12 5v14M5 12h14", fill: nil)
    static let minus = Glyph(stroke: "M5 12h14", fill: nil)
    static let edit = Glyph(stroke: "M15.5 4.5l4 4L9 19l-5 1 1-5z", fill: nil)
    static let dots = Glyph(stroke: "M5 12h.01M12 12h.01M19 12h.01", fill: nil)
    static let dotsUpright = Glyph(stroke: "M12 5h.01M12 12h.01M12 19h.01", fill: nil)
    static let grip = Glyph(stroke: "M5 9.5h14M5 14.5h14", fill: nil)
    static let playing = Glyph(stroke: "M6 18V12M10 18V7M14 18V10M18 18V14", fill: nil)
    static let mix = Glyph(stroke: "M12 12h.01M8.5 8.5a5 5 0 0 0 0 7M15.5 8.5a5 5 0 0 1 0 7M5.6 5.6a9 9 0 0 0 0 12.8M18.4 5.6a9 9 0 0 1 0 12.8", fill: nil)
}

/// A line icon in the colour of its surroundings, `size` points square.
struct LineIcon: View {
    let glyph: Glyph
    var size: CGFloat = 24

    init(_ glyph: Glyph, size: CGFloat = 24) {
        self.glyph = glyph
        self.size = size
    }

    var body: some View {
        ZStack {
            if let stroke = glyph.stroke {
                GlyphShape(data: stroke).stroke(style: StrokeStyle(lineWidth: 2 * size / 24, lineCap: .round, lineJoin: .round))
            }
            if let fill = glyph.fill {
                GlyphShape(data: fill).fill(style: FillStyle(eoFill: false))
            }
        }
        .frame(width: size, height: size)
        .accessibilityHidden(true)
    }
}

/// One icon path, scaled from its 24-unit grid to the space it is given.
struct GlyphShape: Shape {
    let data: String

    func path(in rect: CGRect) -> Path {
        let scale = min(rect.width, rect.height) / 24
        return SVGPath.read(data).applying(CGAffineTransform(scaleX: scale, y: scale).translatedBy(x: rect.minX / scale, y: rect.minY / scale))
    }
}

/// Reads the path data the icons are written in: M L H V C S Q T A Z, absolute and relative.
/// An icon is a few dozen characters, read in a moment, so nothing is kept.
enum SVGPath {
    static func read(_ data: String) -> Path { parse(data) }

    private enum Token { case command(Character), number(Double) }

    private static func tokens(_ data: String) -> [Token] {
        var out: [Token] = []
        var number = ""
        func flush() {
            if !number.isEmpty, let value = Double(number) { out.append(.number(value)) }
            number = ""
        }
        for ch in data {
            if ch.isLetter && ch != "e" && ch != "E" {
                flush()
                out.append(.command(ch))
            } else if ch == "-" {
                // A minus starts a new number, unless it belongs to an exponent.
                if let last = number.last, last == "e" || last == "E" { number.append(ch) } else { flush(); number.append(ch) }
            } else if ch == "." {
                if number.contains(".") && !number.contains("e") && !number.contains("E") { flush() }
                number.append(ch)
            } else if ch.isNumber || ch == "e" || ch == "E" {
                number.append(ch)
            } else {
                flush()
            }
        }
        flush()
        return out
    }

    private static func parse(_ data: String) -> Path {
        var path = Path()
        let list = tokens(data)
        var index = 0
        var command: Character = "M"
        var current = CGPoint.zero
        var start = CGPoint.zero
        var lastCubic: CGPoint?
        var lastQuad: CGPoint?

        func number() -> Double? {
            guard index < list.count, case .number(let value) = list[index] else { return nil }
            index += 1
            return value
        }

        while index < list.count {
            if case .command(let ch) = list[index] {
                command = ch
                index += 1
                if ch == "Z" || ch == "z" {
                    path.closeSubpath()
                    current = start
                    lastCubic = nil
                    lastQuad = nil
                    continue
                }
            }
            let relative = command.isLowercase
            let base = relative ? current : .zero
            func point(_ x: Double, _ y: Double) -> CGPoint { CGPoint(x: base.x + x, y: base.y + y) }
            switch command.uppercased() {
            case "M":
                guard let x = number(), let y = number() else { return path }
                current = point(x, y)
                start = current
                path.move(to: current)
                // Further pairs after a move are lines.
                command = relative ? "l" : "L"
                lastCubic = nil
                lastQuad = nil
            case "L":
                guard let x = number(), let y = number() else { return path }
                current = point(x, y)
                path.addLine(to: current)
                lastCubic = nil
                lastQuad = nil
            case "H":
                guard let x = number() else { return path }
                current = CGPoint(x: relative ? current.x + x : x, y: current.y)
                path.addLine(to: current)
                lastCubic = nil
                lastQuad = nil
            case "V":
                guard let y = number() else { return path }
                current = CGPoint(x: current.x, y: relative ? current.y + y : y)
                path.addLine(to: current)
                lastCubic = nil
                lastQuad = nil
            case "C":
                guard let x1 = number(), let y1 = number(), let x2 = number(), let y2 = number(), let x = number(), let y = number() else { return path }
                let c1 = point(x1, y1), c2 = point(x2, y2)
                current = point(x, y)
                path.addCurve(to: current, control1: c1, control2: c2)
                lastCubic = c2
                lastQuad = nil
            case "S":
                guard let x2 = number(), let y2 = number(), let x = number(), let y = number() else { return path }
                let c1 = lastCubic.map { CGPoint(x: 2 * current.x - $0.x, y: 2 * current.y - $0.y) } ?? current
                let c2 = point(x2, y2)
                current = point(x, y)
                path.addCurve(to: current, control1: c1, control2: c2)
                lastCubic = c2
                lastQuad = nil
            case "Q":
                guard let x1 = number(), let y1 = number(), let x = number(), let y = number() else { return path }
                let c = point(x1, y1)
                current = point(x, y)
                path.addQuadCurve(to: current, control: c)
                lastQuad = c
                lastCubic = nil
            case "T":
                guard let x = number(), let y = number() else { return path }
                let c = lastQuad.map { CGPoint(x: 2 * current.x - $0.x, y: 2 * current.y - $0.y) } ?? current
                current = point(x, y)
                path.addQuadCurve(to: current, control: c)
                lastQuad = c
                lastCubic = nil
            case "A":
                guard let rx = number(), let ry = number(), let angle = number(), let large = number(), let sweep = number(),
                      let x = number(), let y = number() else { return path }
                let end = point(x, y)
                arc(&path, from: current, to: end, rx: rx, ry: ry, angle: angle, large: large != 0, sweep: sweep != 0)
                current = end
                lastCubic = nil
                lastQuad = nil
            default:
                // Something unknown: skip it.
                index += 1
            }
        }
        return path
    }

    /// An elliptical arc, as the SVG specification defines it, drawn as Bézier curves.
    private static func arc(_ path: inout Path, from p0: CGPoint, to p1: CGPoint, rx givenRx: Double, ry givenRy: Double, angle: Double, large: Bool, sweep: Bool) {
        if p0 == p1 { return }
        var rx = abs(givenRx), ry = abs(givenRy)
        if rx == 0 || ry == 0 {
            path.addLine(to: p1)
            return
        }
        let phi = angle * .pi / 180
        let cosPhi = cos(phi), sinPhi = sin(phi)
        let dx2 = (p0.x - p1.x) / 2, dy2 = (p0.y - p1.y) / 2
        let x1p = cosPhi * dx2 + sinPhi * dy2
        let y1p = -sinPhi * dx2 + cosPhi * dy2
        let lambda = (x1p * x1p) / (rx * rx) + (y1p * y1p) / (ry * ry)
        if lambda > 1 {
            rx *= lambda.squareRoot()
            ry *= lambda.squareRoot()
        }
        let numerator = rx * rx * ry * ry - rx * rx * y1p * y1p - ry * ry * x1p * x1p
        let denominator = rx * rx * y1p * y1p + ry * ry * x1p * x1p
        var coefficient = denominator == 0 ? 0 : max(0, numerator / denominator).squareRoot()
        if large == sweep { coefficient = -coefficient }
        let cxp = coefficient * (rx * y1p / ry)
        let cyp = coefficient * -(ry * x1p / rx)
        let cx = cosPhi * cxp - sinPhi * cyp + (p0.x + p1.x) / 2
        let cy = sinPhi * cxp + cosPhi * cyp + (p0.y + p1.y) / 2

        func angleBetween(_ ux: Double, _ uy: Double, _ vx: Double, _ vy: Double) -> Double {
            let dot = ux * vx + uy * vy
            let length = (ux * ux + uy * uy).squareRoot() * (vx * vx + vy * vy).squareRoot()
            var value = acos(max(-1, min(1, dot / length)))
            if ux * vy - uy * vx < 0 { value = -value }
            return value
        }

        let startAngle = angleBetween(1, 0, (x1p - cxp) / rx, (y1p - cyp) / ry)
        var sweepAngle = angleBetween((x1p - cxp) / rx, (y1p - cyp) / ry, (-x1p - cxp) / rx, (-y1p - cyp) / ry)
        if !sweep && sweepAngle > 0 { sweepAngle -= 2 * .pi } else if sweep && sweepAngle < 0 { sweepAngle += 2 * .pi }
        let segments = max(1, Int((abs(sweepAngle) / (.pi / 2)).rounded(.up)))
        let delta = sweepAngle / Double(segments)
        let t = 4.0 / 3.0 * tan(delta / 4)

        func onEllipse(_ x: Double, _ y: Double) -> CGPoint {
            CGPoint(x: cx + rx * x * cosPhi - ry * y * sinPhi, y: cy + rx * x * sinPhi + ry * y * cosPhi)
        }

        var theta = startAngle
        for _ in 0..<segments {
            let next = theta + delta
            let control1 = onEllipse(cos(theta) - t * sin(theta), sin(theta) + t * cos(theta))
            let control2 = onEllipse(cos(next) + t * sin(next), sin(next) - t * cos(next))
            path.addCurve(to: onEllipse(cos(next), sin(next)), control1: control1, control2: control2)
            theta = next
        }
    }
}
