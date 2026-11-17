import AVFoundation
import BlazixCore
import ShazamKit

/// Listens through the microphone for the song playing nearby and names it, as on Android: the iPhone's own
/// ShazamKit makes the fingerprint on the phone, and the engine's song finder names it. The sound itself never
/// leaves the phone. Built after the same maker's Blazify music app.
///
/// It asks after four seconds of sound, again after eight and last after twelve, each time with everything heard
/// so far, so a clear song is named quickly and a hard one still gets the whole twelve seconds.
@MainActor
final class SongListener {
    private let engine = AVAudioEngine()
    /// The sound heard so far, made ready for the fingerprint, filled from the microphone's own thread.
    private let heard = HeardSound()

    /// Listens and names the song, asking first for the microphone when it hasn't been allowed yet.
    func listen() async -> SongAnswer {
        let allowed = await withCheckedContinuation { done in
            AVAudioApplication.requestRecordPermission { done.resume(returning: $0) }
        }
        guard allowed else { return unheard("the microphone isn't allowed") }
        guard start() else { return unheard("the microphone couldn't be opened") }
        defer { stop() }
        var answer = SongAnswer(outcome: .unknown, song: nil)
        for seconds in Self.tries {
            // Waits for that much sound, giving up should the microphone stop sending it.
            var waited = 0.0
            while heard.seconds < Double(seconds), waited < Double(seconds) + 3 {
                try? await Task.sleep(for: .milliseconds(100))
                waited += 0.1
                if Task.isCancelled { return answer }
            }
            let buffers = heard.buffers
            guard !buffers.isEmpty else { return unheard("the microphone gave no sound") }
            let generator = SHSignatureGenerator()
            for buffer in buffers { try? generator.append(buffer, at: nil) }
            let signature = generator.signature()
            let uri = "data:audio/vnd.shazam.sig;base64," + signature.dataRepresentation.base64EncodedString()
            answer = (try? await Services.engine.songs.find(signature: uri, sampleMs: Int64(signature.duration * 1000), timeZone: TimeZone.current.identifier))
                ?? SongAnswer(outcome: .unreachable, song: nil)
            if answer.outcome != .unknown || Task.isCancelled { break }
        }
        Diagnostics.shared.info(area: "songs", text: "identify a song: \(answer.outcome.name.lowercased()) after \(Int(heard.seconds)) s of sound")
        return answer
    }

    /// Opens the microphone, turning what it hears into 44.1 kHz mono sound, the form the fingerprint takes.
    private func start() -> Bool {
        let session = AVAudioSession.sharedInstance()
        guard (try? session.setCategory(.playAndRecord, mode: .default, options: [.mixWithOthers])) != nil,
              (try? session.setActive(true)) != nil else { return false }
        let input = engine.inputNode
        let native = input.outputFormat(forBus: 0)
        guard native.sampleRate > 0,
              let wanted = AVAudioFormat(standardFormatWithSampleRate: 44_100, channels: 1),
              let converter = AVAudioConverter(from: native, to: wanted) else { return false }
        let heard = heard
        input.installTap(onBus: 0, bufferSize: 8192, format: native) { buffer, _ in
            let room = AVAudioFrameCount(Double(buffer.frameLength) * wanted.sampleRate / native.sampleRate) + 1024
            guard let out = AVAudioPCMBuffer(pcmFormat: wanted, frameCapacity: room) else { return }
            var given = false
            var error: NSError?
            _ = converter.convert(to: out, error: &error) { _, status in
                if given {
                    status.pointee = .noDataNow
                    return nil
                }
                given = true
                status.pointee = .haveData
                return buffer
            }
            if error == nil, out.frameLength > 0 { heard.add(out, seconds: Double(out.frameLength) / wanted.sampleRate) }
        }
        engine.prepare()
        guard (try? engine.start()) != nil else {
            input.removeTap(onBus: 0)
            return false
        }
        return true
    }

    private func stop() {
        if engine.isRunning { engine.stop() }
        engine.inputNode.removeTap(onBus: 0)
        // Back to playing videos.
        try? AVAudioSession.sharedInstance().setCategory(.playback, mode: .moviePlayback)
    }

    private func unheard(_ why: String) -> SongAnswer {
        Diagnostics.shared.warn(area: "songs", text: why)
        return SongAnswer(outcome: .unheard, song: nil)
    }

    /// After how many seconds of sound the song finder is asked.
    private static let tries = [4, 8, 12]
}

/// The sound heard so far, added to from the microphone's thread and read from the app's.
private final class HeardSound: @unchecked Sendable {
    private let lock = NSLock()
    private var kept: [AVAudioPCMBuffer] = []
    private var length = 0.0

    var buffers: [AVAudioPCMBuffer] { lock.withLock { kept } }
    var seconds: Double { lock.withLock { length } }

    func add(_ buffer: AVAudioPCMBuffer, seconds: Double) {
        lock.withLock {
            // Twelve seconds is all a fingerprint reads.
            guard length < 13 else { return }
            kept.append(buffer)
            length += seconds
        }
    }
}
