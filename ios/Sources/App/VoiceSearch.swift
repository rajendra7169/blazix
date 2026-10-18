import AVFoundation
import Speech
import SwiftUI

/// Search by voice: listens with Apple's own speech recogniser and hands back
/// what was said. It listens only while asked to, and asks permission first.
@MainActor
final class VoiceSearch: ObservableObject {
    @Published private(set) var listening = false
    @Published private(set) var heard = ""
    private let recogniser = SFSpeechRecognizer()
    private let engine = AVAudioEngine()
    private var request: SFSpeechAudioBufferRecognitionRequest?
    private var task: SFSpeechRecognitionTask?

    func start(onHeard: @escaping (String) -> Void) {
        SFSpeechRecognizer.requestAuthorization { status in
            Task { @MainActor in
                guard status == .authorized else { return }
                AVAudioApplication.requestRecordPermission { allowed in
                    Task { @MainActor in if allowed { self.listen(onHeard) } }
                }
            }
        }
    }

    func stop() {
        engine.stop()
        engine.inputNode.removeTap(onBus: 0)
        request?.endAudio()
        task?.cancel()
        request = nil
        task = nil
        listening = false
        // Back to playing videos.
        try? AVAudioSession.sharedInstance().setCategory(.playback, mode: .moviePlayback)
    }

    private func listen(_ onHeard: @escaping (String) -> Void) {
        guard let recogniser, recogniser.isAvailable else { return }
        try? AVAudioSession.sharedInstance().setCategory(.record, mode: .measurement, options: .duckOthers)
        try? AVAudioSession.sharedInstance().setActive(true, options: .notifyOthersOnDeactivation)
        let request = SFSpeechAudioBufferRecognitionRequest()
        request.shouldReportPartialResults = true
        self.request = request
        let input = engine.inputNode
        input.installTap(onBus: 0, bufferSize: 1024, format: input.outputFormat(forBus: 0)) { buffer, _ in
            request.append(buffer)
        }
        engine.prepare()
        guard (try? engine.start()) != nil else { return stop() }
        heard = ""
        listening = true
        task = recogniser.recognitionTask(with: request) { result, error in
            let words = result?.bestTranscription.formattedString
            let final = result?.isFinal ?? false
            Task { @MainActor in
                if let words { self.heard = words }
                if final || error != nil {
                    let said = self.heard
                    self.stop()
                    if !said.isEmpty { onHeard(said) }
                }
            }
        }
    }
}
