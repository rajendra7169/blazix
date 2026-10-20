import BlazixCore
import SwiftUI

/// `text` with its times, such as 1:23 or 1:02:03, and its web addresses made
/// into links: a time as a `blazix-time:` link to where it points, in
/// milliseconds, and an address as itself. Tapped, they reach `openURL`, which
/// `followsLinks` handles.
func linked(_ text: String, accent: Color) -> AttributedString {
    let pattern = try? NSRegularExpression(pattern: #"(?<![\w:])(?:\d{1,2}:)?\d{1,2}:\d{2}(?![\w:])|https?://\S+"#)
    let whole = text as NSString
    var result = AttributedString()
    var at = 0
    for match in pattern?.matches(in: text, range: NSRange(location: 0, length: whole.length)) ?? [] {
        result += AttributedString(whole.substring(with: NSRange(location: at, length: match.range.location - at)))
        let found = whole.substring(with: match.range)
        let part = String(found.reversed().drop { ".,)]!?;:".contains($0) }.reversed())
        var piece = AttributedString(part)
        piece.link = timeMs(part).flatMap { URL(string: "blazix-time:\($0)") } ?? URL(string: part)
        piece.foregroundColor = accent
        result += piece
        result += AttributedString(String(found.dropFirst(part.count)))
        at = match.range.location + match.range.length
    }
    result += AttributedString(whole.substring(from: at))
    return result
}

/// Where a time such as 1:23 or 1:02:03 points, in milliseconds, or nil when it isn't one.
func timeMs(_ text: String) -> Int64? {
    let parts = text.split(separator: ":", omittingEmptySubsequences: false)
    guard (2...3).contains(parts.count), parts.allSatisfy({ !$0.isEmpty && $0.count <= 2 && $0.allSatisfy(\.isNumber) }) else { return nil }
    let numbers = parts.compactMap { Int64($0) }
    guard numbers.count == parts.count, numbers.dropFirst().allSatisfy({ $0 < 60 }) else { return nil }
    return numbers.reduce(0) { $0 * 60 + $1 } * 1000
}

extension OpenAction {
    /// Opens what a link to one of the service's own pages points at: a video
    /// plays, from the moment the link names, a short opens in Shorts, and a
    /// playlist or channel as a page. False when it is none of these.
    @discardableResult
    @MainActor
    func link(_ text: String, sheet: PlayerSheetModel) -> Bool {
        guard let link = LinksKt.linkTo(text: text) else { return false }
        if let video = link as? LinkVideo {
            let data = VideoData(video.video)
            if video.video.isShort {
                self(.shorts(data.id))
            } else {
                sheet.startAt = video.startSeconds.map { Double($0.int64Value) }
                self(.watch(data))
            }
        } else if let list = link as? LinkPlaylist {
            self(.playlist(id: list.id, title: nil))
        } else if let channel = link as? LinkChannel {
            self(.channel(id: channel.id, name: nil))
        } else {
            return false
        }
        return true
    }
}

extension View {
    /// Times tapped in the text jump the video there, with `close` putting the sheet
    /// away so it shows; links to the service open here, and any other in the browser.
    func followsLinks(playback: PagePlayer, open: OpenAction, sheet: PlayerSheetModel, close: @escaping () -> Void) -> some View {
        environment(\.openURL, OpenURLAction { url in
            if url.scheme == "blazix-time", let ms = Double(url.absoluteString.dropFirst("blazix-time:".count)) {
                close()
                playback.seek(to: ms / 1000)
                return .handled
            }
            if open.link(url.absoluteString, sheet: sheet) {
                close()
                return .handled
            }
            return .systemAction
        })
    }
}

/// A link another app handed over: through the app's own `blazix://` addresses, which the share sheet's
/// "Open in Blazix" and Shortcuts use, or a link to the service itself. Turned into the words the app's
/// own link reader takes, the same one a link pasted into search goes through.
///
/// - `blazix://open?url=<the link, encoded>`, or `?text=` with words that hold one
/// - `blazix://watch?v=<id>&t=<seconds>`
/// - `blazix://www.youtube.com/watch?v=…`: a link with its scheme swapped
/// - `https://youtube.com/…`, `youtu.be/…`, `m.`, `music.`: watch, shorts, live, embed, playlist,
///   channel, @handle, /c/ and /user/ pages, with `t=`
enum IncomingLink {
    static func text(of url: URL) -> String? {
        guard url.scheme?.lowercased() == "blazix" else { return firstLink(in: url.absoluteString) }
        let query = URLComponents(url: url, resolvingAgainstBaseURL: false)?.queryItems ?? []
        func value(_ name: String) -> String? { query.first { $0.name == name }?.value?.trimmingCharacters(in: .whitespacesAndNewlines) }
        switch url.host?.lowercased() {
        case "open":
            // Everything after url=, so a link put in without encoding keeps its own &t= as well.
            if let query = url.query, let at = query.range(of: "url=") {
                let rest = String(query[at.upperBound...])
                return firstLink(in: rest.removingPercentEncoding ?? rest)
            }
            return value("text").flatMap(firstLink)
        case "watch":
            guard let id = value("v"), !id.isEmpty else { return nil }
            return "https://www.youtube.com/watch?v=\(id)" + (value("t").map { "&t=\($0)" } ?? "")
        default:
            let rest = url.absoluteString.dropFirst("blazix://".count)
            return rest.isEmpty ? nil : "https://" + rest
        }
    }

    /// The first web address in `text`, as Android picks it out of shared words; else the words themselves.
    static func firstLink(in text: String) -> String? {
        let trimmed = text.trimmingCharacters(in: .whitespacesAndNewlines)
        guard !trimmed.isEmpty else { return nil }
        if let found = trimmed.range(of: #"https?://\S+"#, options: .regularExpression) { return String(trimmed[found]) }
        return trimmed
    }
}