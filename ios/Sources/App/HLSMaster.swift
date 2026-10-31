import AVFoundation
import Foundation
import VideoToolbox

/// One way a video comes in its stream of one address: a picture size, its codecs and frame rate, how many
/// bits a second it takes, the sound it goes with, and where its own list of pieces is.
struct HLSVariant: Equatable {
    let uri: URL
    let width: Int
    let height: Int
    let codecs: String
    let frameRate: Double
    let bandwidth: Int
    let audioGroup: String?
    /// The range of light it is made for, as the list names it: SDR, or PQ or HLG for HDR.
    var videoRange = "SDR"

    /// How sharp it is by the picture's shorter side, the way qualities are named.
    var shortSide: Int { min(width, height) }
    var size: CGSize { CGSize(width: width, height: height) }
    var isVP9: Bool { codecs.contains("vp09") || codecs.contains("vp9") }
    /// An HDR picture, made for screens that show more light than ordinary ones.
    var isHDR: Bool { videoRange == "PQ" || videoRange == "HLG" }
    /// Whether this iPhone's hardware decodes its picture: VP9 only on the chips that have it, AV1 not counted on.
    var decodesHere: Bool {
        if isVP9 { return VTIsHardwareDecodeSupported(kCMVideoCodecType_VP9) }
        return !codecs.contains("av01")
    }
    /// The picture's codec, as the stream names it, for the problem report.
    var pictureCodec: String {
        codecs.split(separator: ",").map { $0.trimmingCharacters(in: .whitespaces) }.first { !$0.hasPrefix("mp4a") && !$0.hasPrefix("opus") && !$0.hasPrefix("ac-3") && !$0.hasPrefix("ec-3") }
            .map { String($0.split(separator: ".").first ?? Substring($0)) } ?? "?"
    }
}

/// The stream of one address's master list, as the service's iPhone and visionOS apps get it: its variants,
/// up to 4K and beyond in VP9, where the files the app otherwise plays stop at 1080p in H.264.
enum HLSMaster {
    /// Fetches and reads the master list at `url`; nil when it can't be had.
    static func load(_ url: URL, userAgent: String) async -> (text: String, variants: [HLSVariant])? {
        var request = URLRequest(url: url)
        request.setValue(userAgent, forHTTPHeaderField: "User-Agent")
        // A video waits on this before it starts, and it can do without: never the minute a request is given by default.
        request.timeoutInterval = loadSeconds
        guard let (data, response) = try? await URLSession.shared.data(for: request),
              ((response as? HTTPURLResponse)?.statusCode ?? 200) < 400,
              let text = String(data: data, encoding: .utf8), text.hasPrefix("#EXTM3U") else { return nil }
        return (text, parse(text, base: url))
    }

    private static let loadSeconds: TimeInterval = 6

    /// The variants of a master list, their addresses made whole against `base`.
    static func parse(_ text: String, base: URL) -> [HLSVariant] {
        var found: [HLSVariant] = []
        var pending: [String: String]?
        for raw in text.split(whereSeparator: \.isNewline) {
            let line = raw.trimmingCharacters(in: .whitespaces)
            if line.hasPrefix("#EXT-X-STREAM-INF:") {
                pending = attributes(String(line.dropFirst("#EXT-X-STREAM-INF:".count)))
            } else if let info = pending, !line.isEmpty, !line.hasPrefix("#") {
                pending = nil
                guard let uri = URL(string: line, relativeTo: base)?.absoluteURL,
                      let resolution = info["RESOLUTION"], let x = resolution.firstIndex(of: "x"),
                      let width = Int(resolution[..<x]), let height = Int(resolution[resolution.index(after: x)...]) else { continue }
                found.append(HLSVariant(
                    uri: uri, width: width, height: height, codecs: info["CODECS"] ?? "",
                    frameRate: Double(info["FRAME-RATE"] ?? "") ?? 30, bandwidth: Int(info["BANDWIDTH"] ?? "") ?? 0,
                    audioGroup: info["AUDIO"], videoRange: info["VIDEO-RANGE"] ?? "SDR"
                ))
            }
        }
        return found
    }

    /// Each sharpness the variants come in, by the picture's shorter side, sharpest first.
    static func heights(_ variants: [HLSVariant]) -> [Int] {
        Array(Set(variants.map(\.shortSide))).sorted(by: >)
    }

    /// The variant to play for `height`. With `hdr`, for a screen that shows it and the setting on, the HDR
    /// picture this iPhone decodes, where the height comes in one; otherwise an ordinary picture where there is
    /// one: H.264 where the height comes in it, which every iPhone decodes in its hardware, else the one with
    /// the most detail.
    static func variant(for height: Int, in variants: [HLSVariant], hdr: Bool = false) -> HLSVariant? {
        let tall = variants.filter { $0.shortSide == height }
        if hdr, let best = tall.filter({ $0.isHDR && $0.decodesHere }).max(by: { $0.bandwidth < $1.bandwidth }) { return best }
        let ordinary = tall.filter { !$0.isHDR }
        let pool = ordinary.isEmpty ? tall : ordinary
        return pool.filter { !$0.isVP9 }.max { $0.bandwidth < $1.bandwidth } ?? pool.max { $0.bandwidth < $1.bandwidth }
    }

    /// Whether this iPhone may not keep up with `variant`: VP9 it has no hardware for, or more than 1080p at
    /// more than 30 frames a second on a chip older than the A14.
    static func mayStutter(_ variant: HLSVariant) -> Bool {
        if variant.isVP9 && !VTIsHardwareDecodeSupported(kCMVideoCodecType_VP9) { return true }
        return variant.shortSide > 1080 && variant.frameRate > 30 && !newChip
    }

    /// An A14 or newer: the iPhone 12 and later, whose model ids start at iPhone13.
    private static let newChip: Bool = {
        let model = DeviceAbout.model
        guard model.hasPrefix("iPhone"), let major = Int(model.dropFirst("iPhone".count).split(separator: ",").first ?? "") else { return true }
        return major >= 13
    }()

    /// The master list with only `variant` left, and the sound it goes with, every address made whole, so
    /// the player can't climb or drop to another.
    /// The master list with the variant that best fits `height` first, every address made whole, and with
    /// `dropHDR` its HDR variants left out. The player starts on the first variant a list names, and the
    /// service's lists name a 240p one first, so every video and short video started blurred and took a
    /// while to sharpen; from here it starts at the quality wanted and still steps down if the connection
    /// can't keep up. What goes first is an ordinary H.264 picture, which every iPhone plays at once. Nil
    /// when the list has no variant to put first.
    static func startingAt(_ height: Int, _ text: String, base: URL, dropHDR: Bool) -> String? {
        var head: [String] = []
        var variants: [(info: String, uri: String, attributes: [String: String])] = []
        var pending: String?
        for raw in text.split(whereSeparator: \.isNewline) {
            let line = raw.trimmingCharacters(in: .whitespaces)
            if line.hasPrefix("#EXT-X-STREAM-INF:") {
                pending = line
                continue
            }
            if let info = pending, !line.isEmpty, !line.hasPrefix("#") {
                pending = nil
                let found = attributes(String(info.dropFirst("#EXT-X-STREAM-INF:".count)))
                let range = found["VIDEO-RANGE"] ?? "SDR"
                if dropHDR && range != "SDR" { continue }
                guard let whole = URL(string: line, relativeTo: base)?.absoluteURL.absoluteString else { continue }
                variants.append((info, whole, found))
                continue
            }
            if line.hasPrefix("#EXT-X-I-FRAME-STREAM-INF:") {
                let range = attributes(String(line.dropFirst("#EXT-X-I-FRAME-STREAM-INF:".count)))["VIDEO-RANGE"] ?? "SDR"
                if !dropHDR || range == "SDR" { head.append(wholeURIs(line, base: base)) }
                continue
            }
            if line.hasPrefix("#EXT-X-MEDIA:") {
                head.append(wholeURIs(line, base: base))
                continue
            }
            if !line.isEmpty { head.append(line) }
        }
        func side(_ found: [String: String]) -> Int {
            guard let size = found["RESOLUTION"], let x = size.firstIndex(of: "x"),
                  let wide = Int(size[..<x]), let tall = Int(size[size.index(after: x)...]) else { return 0 }
            return min(wide, tall)
        }
        func plain(_ found: [String: String]) -> Bool {
            let codecs = found["CODECS"] ?? ""
            return (found["VIDEO-RANGE"] ?? "SDR") == "SDR" && codecs.contains("avc1")
        }
        let fitting = variants.indices.filter { plain(variants[$0].attributes) && side(variants[$0].attributes) <= height }
        guard let first = fitting.max(by: { a, b in
            (side(variants[a].attributes), Int(variants[a].attributes["BANDWIDTH"] ?? "") ?? 0)
                < (side(variants[b].attributes), Int(variants[b].attributes["BANDWIDTH"] ?? "") ?? 0)
        }) else { return nil }
        let ordered = [variants[first]] + variants.enumerated().filter { $0.offset != first }.map(\.element)
        return (head + ordered.flatMap { [$0.info, $0.uri] }).joined(separator: "\n") + "\n"
    }

    static func keeping(_ variant: HLSVariant, of text: String, base: URL) -> String {
        var lines: [String] = []
        for raw in text.split(whereSeparator: \.isNewline) {
            let line = raw.trimmingCharacters(in: .whitespaces)
            if line.hasPrefix("#EXT-X-STREAM-INF:") {
                lines.append(line)
                // The address on the next line is put whole, or the variant is left out with it.
                continue
            }
            if line.hasPrefix("#EXT-X-I-FRAME-STREAM-INF:") { continue }
            if line.hasPrefix("#EXT-X-MEDIA:") {
                let info = attributes(String(line.dropFirst("#EXT-X-MEDIA:".count)))
                if info["TYPE"] == "AUDIO", let group = variant.audioGroup, info["GROUP-ID"] != group { continue }
                if info["TYPE"] == "VIDEO" { continue }
                lines.append(wholeURIs(line, base: base))
                continue
            }
            if !line.isEmpty, !line.hasPrefix("#"), let last = lines.last, last.hasPrefix("#EXT-X-STREAM-INF:") {
                let address = URL(string: line, relativeTo: base)?.absoluteURL
                if address == variant.uri {
                    lines.append(variant.uri.absoluteString)
                } else {
                    lines.removeLast()
                }
                continue
            }
            lines.append(line)
        }
        return lines.joined(separator: "\n") + "\n"
    }

    /// A tag's attributes, as NAME=value pairs, quoted values unquoted.
    static func attributes(_ text: String) -> [String: String] {
        var result: [String: String] = [:]
        var key = ""
        var value = ""
        var inKey = true
        var quoted = false
        func finish() {
            if !key.isEmpty { result[key.trimmingCharacters(in: .whitespaces)] = value }
            key = ""
            value = ""
            inKey = true
        }
        for ch in text {
            if inKey {
                if ch == "=" { inKey = false } else if ch != "," { key.append(ch) }
            } else if ch == "\"" {
                quoted.toggle()
            } else if ch == "," && !quoted {
                finish()
            } else {
                value.append(ch)
            }
        }
        finish()
        return result
    }

    /// A tag line with its URI="…" made whole against `base`.
    private static func wholeURIs(_ line: String, base: URL) -> String {
        guard let start = line.range(of: "URI=\"") else { return line }
        guard let end = line[start.upperBound...].firstIndex(of: "\"") else { return line }
        let uri = String(line[start.upperBound..<end])
        guard let whole = URL(string: uri, relativeTo: base)?.absoluteURL.absoluteString else { return line }
        return line.replacingCharacters(in: start.upperBound..<end, with: whole)
    }
}

/// Hands the player a master list with only the variant picked, under an address of the app's own, so the
/// player plays exactly that quality, 4K in VP9 included, where it would otherwise keep to what it judges best.
final class HLSPick: NSObject, AVAssetResourceLoaderDelegate {
    static let scheme = "blazix-hls"
    private let master: Data

    init(master: String) {
        self.master = Data(master.utf8)
    }

    /// The asset to play `variant` of the stream at `url` alone; `pick` must be kept for as long as it plays.
    static func asset(_ variant: HLSVariant, of text: String, url: URL, userAgent: String) -> (AVURLAsset, HLSPick)? {
        asset(master: HLSMaster.keeping(variant, of: text, base: url), named: "\(variant.shortSide)", userAgent: userAgent)
    }

    /// The asset to play the master list `text`, its addresses already whole, under `name`; `pick` must be
    /// kept for as long as it plays.
    static func asset(master text: String, named name: String, userAgent: String) -> (AVURLAsset, HLSPick)? {
        guard let address = URL(string: "\(scheme)://master/\(name).m3u8") else { return nil }
        let pick = HLSPick(master: text)
        let asset = AVURLAsset(url: address, options: [AVURLAssetHTTPUserAgentKey: userAgent])
        asset.resourceLoader.setDelegate(pick, queue: DispatchQueue(label: "com.blazify.video.hls-pick"))
        return (asset, pick)
    }

    /// The lists handed over for items made ahead, kept here while those items may still play: the newest few.
    @MainActor private static var held: [HLSPick] = []

    /// Like `asset(master:named:userAgent:)`, its list kept by this class for an item made ahead of playing,
    /// which has no one else to keep it.
    @MainActor static func heldAsset(master text: String, named name: String, userAgent: String) -> AVURLAsset? {
        guard let (asset, pick) = asset(master: text, named: name, userAgent: userAgent) else { return nil }
        held.append(pick)
        if held.count > 8 { held.removeFirst(held.count - 8) }
        return asset
    }

    func resourceLoader(_ resourceLoader: AVAssetResourceLoader, shouldWaitForLoadingOfRequestedResource loadingRequest: AVAssetResourceLoadingRequest) -> Bool {
        guard loadingRequest.request.url?.scheme == Self.scheme else { return false }
        loadingRequest.contentInformationRequest?.contentType = "public.m3u-playlist"
        loadingRequest.contentInformationRequest?.contentLength = Int64(master.count)
        loadingRequest.contentInformationRequest?.isByteRangeAccessSupported = false
        loadingRequest.dataRequest?.respond(with: master)
        loadingRequest.finishLoading()
        return true
    }
}
