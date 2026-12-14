import BlazixCore
import SwiftUI

/// Downloads kept inside the app, from the shared downloader, with live progress.
@MainActor
final class DownloadsModel: ObservableObject {
    let downloads: Downloads
    private var watching: KotlinAutoCloseable?
    private var watchingProgress: KotlinAutoCloseable?

    @Published private(set) var items: [DownloadItem] = []
    /// Bytes so far for downloads under way, by video id.
    @Published private(set) var live: [String: Int64] = [:]

    init() {
        downloads = Services.downloads
        items = downloads.current
        watching = downloads.watch { [weak self] next in
            Task { @MainActor in self?.items = next }
        }
        watchingProgress = downloads.watchProgress { [weak self] next in
            var copy: [String: Int64] = [:]
            for (key, value) in next { copy[key] = value.int64Value }
            Task { @MainActor in
                guard let self, self.showsDifferently(copy) else { return }
                self.live = copy
            }
        }
    }

    /// Whether `next` changes what a download shows: one started or ended, a whole percent more, or, with its size
    /// not known, another megabyte. The bytes came four times a second for each download, and every screen following
    /// the downloads, the open video's page and short videos among them, was drawn again each time.
    private func showsDifferently(_ next: [String: Int64]) -> Bool {
        guard next.count == live.count else { return true }
        for (id, bytes) in next {
            guard let before = live[id] else { return true }
            let total = item(id)?.bytesTotal ?? 0
            if total > 0 {
                if before * 100 / total != bytes * 100 / total { return true }
            } else if abs(bytes - before) >= Self.unsizedStep {
                return true
            }
        }
        return false
    }

    private static let unsizedStep: Int64 = 1_000_000

    deinit {
        watching?.close()
        watchingProgress?.close()
    }

    func item(_ id: String) -> DownloadItem? { items.first { $0.id == id } }

    /// What the Download button says for a video, and whether it is lit.
    func label(_ id: String) -> (String, Bool) {
        guard let item = item(id) else { return ("Download", false) }
        let done = live[id] ?? item.bytesDone
        let percent = item.bytesTotal > 0 ? min(Int(Double(done) / Double(item.bytesTotal) * 100), 99) : 0
        switch item.state {
        case DownloadState.done: return ("Downloaded", true)
        case DownloadState.downloading: return ("\(percent)%", true)
        case DownloadState.queued: return ("Waiting", true)
        case DownloadState.paused: return ("Paused", true)
        default: return ("Try again", false)
        }
    }
}

/// 1536 as "1 KB", 734003200 as "700 MB".
func sizeText(_ bytes: Int64) -> String {
    if bytes >= 1 << 30 { return String(format: "%.1f GB", Double(bytes) / Double(1 << 30)) }
    if bytes >= 1 << 20 { return "\(bytes >> 20) MB" }
    if bytes >= 1 << 10 { return "\(bytes >> 10) KB" }
    return "\(bytes) B"
}

/// A video's caption lines in `language`: those kept with its download first, so they show with no
/// connection, then the service's.
@MainActor
func captionLines(id: String, language: String) async -> [CaptionLine] {
    if let kept = Services.downloads.keptLinesFor(id: id, language: language), !kept.isEmpty { return kept }
    return ((try? await Services.engine.captions.linesFor(id: id, language: language)) ?? nil) ?? []
}

/// A video's caption tracks: the service's, or with no connection, those kept with its download.
@MainActor
func captionTracks(id: String) async -> [CaptionTrack] {
    let found = (try? await Services.engine.captions.tracks(id: id)) ?? []
    return found.isEmpty ? Services.downloads.keptCaptionTracks(id: id) : found
}
