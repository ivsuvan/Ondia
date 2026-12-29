// SPDX-License-Identifier: GPL-3.0-only
import AVFoundation
import AudioToolbox
import Foundation

/// La mesa conserva las mismas conexiones al alternar archivos de distintas
/// frecuencias. scheduleSegment convierte el archivo al formato de cada canal.
@MainActor
final class AudioGraph {
    let engine = AVAudioEngine()
    let a = AudioChannel()
    let b = AudioChannel()
    let voice = AudioChannel()
    let scratch = AudioScratch()
    private let scratchEQ = AVAudioUnitEQ(numberOfBands: 5)

    init() {
        let bus = AVAudioMixerNode()
        let limiter = AVAudioUnitEffect(audioComponentDescription: AudioComponentDescription(
            componentType: kAudioUnitType_Effect, componentSubType: kAudioUnitSubType_PeakLimiter,
            componentManufacturer: kAudioUnitManufacturer_Apple, componentFlags: 0, componentFlagsMask: 0))
        let format = AVAudioFormat(standardFormatWithSampleRate: 48_000, channels: 2)!
        engine.attach(bus)
        engine.attach(limiter)
        engine.connect(bus, to: limiter, format: format)
        engine.connect(limiter, to: engine.mainMixerNode, format: format)
        // La aguja ya produce el cambio de tono. Evita la latencia de
        // TimePitch pero conserva EQ, ganancia, limitador y salida común.
        let mono = AVAudioFormat(standardFormatWithSampleRate: 48_000, channels: 1)!
        let source = vinylNode(format: mono, render: scratch.render)
        engine.attach(source)
        engine.attach(scratchEQ)
        engine.connect(scratchEQ, to: bus, format: mono)
        engine.connect(source, to: scratchEQ, format: mono)
        for channel in [a, b, voice] {
            engine.attach(channel.player)
            engine.attach(channel.eq)
            engine.connect(channel.eq, to: bus, format: format)
            if channel === voice {
                engine.connect(channel.player, to: channel.eq, format: format)
            } else {
                engine.attach(channel.pitch)
                engine.connect(channel.pitch, to: channel.eq, format: format)
                engine.connect(channel.player, to: channel.pitch, format: format)
            }
        }
        for band in voice.eq.bands { band.bypass = true }
    }

    func prepareScratch(_ settings: Settings, channel: AudioChannel) {
        channel.equalize(settings, using: scratchEQ)
    }

    func activate() throws {
        if engine.isRunning { return }
        let session = AVAudioSession.sharedInstance()
        try session.setCategory(.playback, mode: .default, policy: .longFormAudio, options: [])
        try session.setActive(true)
        try engine.start()
    }

    func pause() {
        for channel in [a, b, voice] { channel.pause() }
        engine.pause()
    }

    func stop() {
        scratch.clear()
        for channel in [a, b, voice] { channel.clear() }
        engine.stop()
        try? AVAudioSession.sharedInstance().setActive(false, options: .notifyOthersOnDeactivation)
    }
}

/// Una pista local o la primera vista previa de un servidor HTTPS. El mismo
/// reloj de archivo gobierna posiciones de interfaz, fase y disparos del DJ.
@MainActor
final class AudioChannel {
    let player = AVAudioPlayerNode()
    let pitch = AVAudioUnitTimePitch()
    let eq = AVAudioUnitEQ(numberOfBands: 5)
    private var file: AVAudioFile?
    private var stream: AVPlayer?
    private var streamObservers: [NSObjectProtocol] = []
    private var streamFailed = false
    private var pendingSeek: Double?
    private var seekID = 0
    private var generation = 0
    private var offset = 0.0
    private var lastKnown = 0.0
    private var lastRate: Float = 1
    private var ended = false
    private(set) var started = false
    private(set) var item: AudioItem?
    var onFinish: (() -> Void)?

    var isStreaming: Bool { stream != nil }
    var failed: Bool { streamFailed || stream?.currentItem?.status == .failed }
    var duration: Double {
        if let file { return Double(file.length) / file.processingFormat.sampleRate }
        if let seconds = stream?.currentItem?.duration.seconds, seconds.isFinite, seconds > 0 { return seconds }
        return max(0, item?.analysis.duration ?? 0)
    }
    var end: Double {
        if let t = item?.analysis.audibleEnd, t > 0, t < duration { return t }
        return duration
    }
    var position: Double {
        if let pendingSeek { return pendingSeek }
        if ended { return duration }
        if let stream {
            let time = stream.currentTime().seconds
            if time.isFinite { lastKnown = max(0, time) }
        } else if started, let now = player.lastRenderTime,
                  let time = player.playerTime(forNodeTime: now), time.sampleRate > 0 {
            lastKnown = offset + max(0, Double(time.sampleTime) / time.sampleRate)
        }
        return duration > 0 ? min(duration, lastKnown) : lastKnown
    }
    var finished: Bool { ended || (end > 0 && position >= end) }

    func load(_ track: AudioItem, file: AVAudioFile?, at seconds: Double) {
        clear()
        item = track
        if let file {
            schedule(file, at: seconds)
        } else {
            let asset = AVPlayerItem(url: track.url)
            let remote = AVPlayer(playerItem: asset)
            remote.allowsExternalPlayback = false
            stream = remote
            let token = generation
            streamObservers = [.AVPlayerItemDidPlayToEndTime, .AVPlayerItemFailedToPlayToEndTime].map {
                (name: Notification.Name) in
                NotificationCenter.default.addObserver(forName: name, object: asset, queue: .main) { [weak self] _ in
                    Task { @MainActor in
                        guard let self, self.generation == token, self.pendingSeek == nil else { return }
                        if name == .AVPlayerItemFailedToPlayToEndTime { self.streamFailed = true }
                        else { self.finish(token) }
                    }
                }
            }
            if seconds > 0 { seek(seconds) }
        }
    }

    func schedule(_ audio: AVAudioFile, at seconds: Double) {
        file = audio
        generation &+= 1
        let token = generation
        player.stop()
        if pitch.engine != nil { pitch.reset() }
        ended = false
        started = false
        let rate = audio.processingFormat.sampleRate
        let point = max(0, min(seconds.isFinite ? seconds : 0, duration))
        let frame = min(max(0, audio.length - 1), AVAudioFramePosition(point * rate))
        lastKnown = Double(frame) / rate
        offset = lastKnown
        // AVAudioFrameCount es UInt32. En sesiones muy largas se programan
        // segmentos consecutivos sin perder el final de una grabación.
        var start = frame
        while start < audio.length {
            let count = AVAudioFrameCount(min(audio.length - start, Int64(UInt32.max)))
            let isLast = start + Int64(count) == audio.length
            player.scheduleSegment(audio, startingFrame: start, frameCount: count, at: nil,
                                   completionCallbackType: .dataPlayedBack) { [weak self] _ in
                guard isLast else { return }
                Task { @MainActor in self?.finish(token) }
            }
            start += Int64(count)
        }
    }

    private func finish(_ token: Int) {
        guard token == generation, !ended, started else { return }
        ended = true
        onFinish?()
    }

    func seek(_ seconds: Double) {
        if let stream {
            ended = false
            seekID &+= 1
            let token = seekID
            pendingSeek = max(0, seconds)
            stream.seek(to: CMTime(seconds: max(0, seconds), preferredTimescale: 600),
                        toleranceBefore: .zero, toleranceAfter: .zero) { [weak self] _ in
                Task { @MainActor in
                    guard let self, self.seekID == token else { return }
                    self.pendingSeek = nil
                }
            }
        } else if let file {
            schedule(file, at: seconds)
        }
    }

    func play() {
        guard !started, !ended else { return }
        if let stream {
            stream.playImmediately(atRate: lastRate)
        } else if file != nil, player.engine?.isRunning == true {
            player.play()
        } else { return }
        started = true
    }

    func pause() {
        guard started else { return }
        _ = position
        if let stream { stream.pause() }
        else { player.pause() }
        started = false
    }

    func setSpeed(_ rate: Double, vinyl: Double?) {
        let value = Float(min(3, max(0.1, rate)))
        let cents = Float(1_200 * log2(vinyl ?? 1))
        if pitch.pitch != cents { pitch.pitch = cents }
        if pitch.rate != value { pitch.rate = value }
        if stream != nil, started, value != lastRate { stream?.rate = value }
        lastRate = value
    }

    func equalize(_ settings: Settings, using target: AVAudioUnitEQ? = nil) {
        let eq = target ?? self.eq
        let frequencies: [Float] = [60, 230, 910, 3_600, 12_000]
        for (index, band) in eq.bands.enumerated() {
            let db = index < settings.eq.count ? settings.eq[index] : 0
            band.filterType = .parametric
            band.frequency = frequencies[index]
            band.bandwidth = 1.6
            band.gain = Float(max(-12, min(12, db)))
            band.bypass = abs(db) < 0.05
        }
        let gain = settings.normalize ? (item?.analysis.gainDB ?? 0) : 0
        eq.globalGain = Float(min(9, max(-12, gain)))
    }

    func volume(_ linear: Double) {
        let value = Float(max(0, min(1, linear)))
        if let stream {
            stream.volume = min(1, value * pow(10, eq.globalGain / 20))
        } else {
            player.volume = value
        }
    }

    func clear() {
        generation &+= 1
        for observer in streamObservers { NotificationCenter.default.removeObserver(observer) }
        streamObservers.removeAll()
        streamFailed = false
        seekID &+= 1
        pendingSeek = nil
        stream?.pause()
        stream = nil
        player.stop()
        item = nil
        file = nil
        started = false
        ended = false
        lastKnown = 0
    }

    deinit {
        for observer in streamObservers { NotificationCenter.default.removeObserver(observer) }
    }
}
