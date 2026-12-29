// SPDX-License-Identifier: GPL-3.0-only
import AVFoundation
import Foundation

/// La cola pertenece a la aplicación. La mesa solo posee la pista que suena,
/// la que se desvanece y una reserva que puede sustituirse en cualquier momento.
@MainActor
final class AudioDeck {
    var onProgress: ((Double, Double) -> Void)?
    var onNeedle: ((Double, Bool) -> Void)?
    var scratching: Bool { graph.scratch.hold != nil }
    var onBlend: ((Double?) -> Void)?
    private(set) var blend: Double?
    private func showBlend(_ value: Double?) {
        guard blend != value else { return }
        if let value, let blend, value >= blend && value - blend < 1.0/240 { return }
        blend = value
        onBlend?(value)
    }
    var onTransition: ((String) -> Void)?
    var onEnded: (() -> Void)?
    var onPlaying: ((Bool) -> Void)?
    var onError: ((String) -> Void)?
    var onVoice: ((String?) -> Void)?

    private struct Staged {
        let item: AudioItem
        let file: AVAudioFile
        let cue: AudioCue?
    }

    private var graph = AudioGraph()
    private var first = true
    private var current: AudioChannel { first ? graph.a : graph.b }
    var hasItem: Bool { current.item != nil }
    private var other: AudioChannel { first ? graph.b : graph.a }
    private var settings = Settings()
    private var next: Staged?
    private var planned: RustEngine.Mix?
    private var fading: RustEngine.Mix?
    private var tempoRatio = 1.0
    private var platter: UUID?
    private var launch: VinylLaunch?
    private var vinyl: Double?
    private var baseSpeed: Double { min(1.4, max(0.7, settings.speed)) }
    private var speed: Double { baseSpeed * (vinyl ?? 1) }

    private var opening: AudioCue?
    private var manual: AudioCue?
    private var speaking: AudioCue?
    private var protectingIntro = false
    private var duck = 1.0
    private var playing = false
    private var interrupted = false
    private var observers: [NSObjectProtocol] = []
    private var clock: Task<Void, Never>?
    private var lastProgress = 0.0
    private var lastTick = 0.0
    private var failedStreamAt: Double?

    init() {
        observeAudio()
    }

    deinit {
        clock?.cancel()
        for observer in observers { NotificationCenter.default.removeObserver(observer) }
    }

    func play(_ item: AudioItem, at seconds: Double) {
        do {
            let file = item.url.isFileURL ? try open(item.url) : nil
            guard file != nil || item.url.scheme?.lowercased() == "https" else { throw AudioProblem.unreadable }
            try graph.activate()
            clearQueue()
            current.load(item, file: file, at: seconds)
            current.equalize(settings)
            if seconds <= 0, settings.dj { opening = cue(item.voice) }
            playing = true
            lastProgress = 0
            onProgress?(max(0, seconds), current.duration)
            onPlaying?(true)
            wake()
        } catch { fail(error) }
    }

    /// La vista previa remota cede el reloj a la descarga. Ningún cambio de
    /// índice ni locución adicional al sustituir el origen de la misma pista.
    func replaceStream(_ item: AudioItem) {
        guard current.isStreaming, current.item?.id == item.id, item.url.isFileURL else { return }
        do {
            let file = try open(item.url)
            let position = current.position
            current.load(item, file: file, at: position)
            failedStreamAt = nil
            current.equalize(settings)
            if let hold = graph.scratch.hold {
                graph.prepareScratch(settings, channel: current)
                graph.scratch.prepare(item.url, at: hold.origin, touching: true)
            }
            plan()
            if playing { wake() }
        } catch { onError?(error.localizedDescription) }
    }

    func stage(_ item: AudioItem?) {
        if let voice = next?.cue, voice === speaking { finishVoice() }
        next = nil
        planned = nil
        guard let item else { return }
        do {
            let file = try open(item.url)
            next = Staged(item: item, file: file, cue: settings.dj ? cue(item.voice) : nil)
            plan()
            if playing { wake() }
        } catch { onError?(error.localizedDescription) }
    }

    func pause() {
        interrupted = false
        playing = false
        cancelScratch()
        clock?.cancel()
        clock = nil
        graph.pause()
        onPlaying?(false)
    }

    func resume() {
        guard current.item != nil else { return }
        do {
            try graph.activate()
            interrupted = false
            playing = true
            onPlaying?(true)
            wake()
        } catch { fail(error) }
    }

    func stop() {
        playing = false
        clearQueue()
        graph.stop()
        onPlaying?(false)
    }

    func seek(_ seconds: Double) {
        guard current.item != nil, seconds.isFinite else { return }
        cancelScratch()
        other.clear()
        fading = nil
        showBlend(nil)
        tempoRatio = 1
        cancelSpeech()
        let position = max(0, min(seconds, current.end > 0 ? current.end : seconds))
        current.seek(position)
        onProgress?(position, current.duration)
        plan()
        if playing { wake() }
    }

    func speak(_ item: VoiceItem) {
        cancelScratch()
        cancelSpeech()
        do {
            try graph.activate()
            manual = cue(item)
            wake()
        } catch { onError?(error.localizedDescription) }
    }

    func silence() {
        cancelSpeech()
        if playing { wake() }
        else { graph.pause() }
    }

    func configure(_ value: Settings) {
        let previous = settings
        settings = value
        if previous.speed != value.speed || previous.platterSpeed != value.platterSpeed || value.skin != "Surco" {
            cancelScratch()
            if value.skin != "Surco" { graph.scratch.clear() }
        }
        graph.voice.eq.globalGain = Float(min(18, max(-24, value.djDB)))
        graph.a.equalize(value)
        graph.b.equalize(value)
        if scratching { graph.prepareScratch(value, channel: current) }
        if previous.dj && !value.dj {
            next?.cue?.consume()
            cancelSpeech()
        }
        if previous != value {
            plan()
            if playing { wake() }
        }
    }

    // MARK: - Surco

    func showPlatter(_ owner: UUID, track: String) {
        guard current.item?.id == track, settings.skin == "Surco" else { return }
        if platter != owner { cancelScratch() }
        platter = owner
        warmPlatter()
    }

    func hidePlatter(_ owner: UUID) {
        guard platter == owner else { return }
        platter = nil
        cancelScratch()
        graph.scratch.clear()
        if playing { wake() }
    }

    private func warmPlatter() {
        guard platter != nil, settings.skin == "Surco", playing, current.started, !scratching,
              fading == nil, speaking == nil, let item = current.item, item.url.isFileURL else { return }
        graph.scratch.prepare(item.url, at: current.position)
    }

    func holdPlatter(_ owner: UUID, track: String) -> AudioScratch.Hold? {
        guard owner == platter, settings.skin == "Surco", let item = current.item, item.id == track,
              playing, current.started, !current.finished, current.duration > 0, !scratching,
              fading == nil, speaking == nil, manual == nil, opening == nil else { return nil }
        resetLaunch()
        current.pause()
        let origin = current.position
        tempoRatio = 1
        planned = nil
        graph.prepareScratch(settings, channel: current)
        graph.scratch.prepare(item.url, at: origin, touching: true)
        let held = graph.scratch.begin(at: origin, now: ProcessInfo.processInfo.systemUptime)
        onNeedle?(origin, true)
        guard scratching else { return nil }
        wake()
        return held
    }

    func movePlatter(_ owner: UUID, session: UInt64, to seconds: Double) -> Bool {
        guard owner == platter,
              graph.scratch.move(session: session, to: seconds, now: ProcessInfo.processInfo.systemUptime),
              let point = graph.scratch.hold?.position else { return false }
        onNeedle?(point, true)
        return scratching
    }

    func releasePlatter(_ owner: UUID, session: UInt64, velocity: Double, cancelled: Bool) {
        guard owner == platter, session == graph.scratch.hold?.session else { return }
        finishScratch(velocity: velocity, cancelled: cancelled)
        if playing { wake() }
    }

    private func finishScratch(velocity: Double, cancelled: Bool) {
        guard let held = graph.scratch.end() else { return }
        let target = cancelled ? held.origin : min(held.position, current.end)
        if target != held.origin { current.seek(target) }
        if playing && !cancelled {
            launch = VinylLaunch(base: baseSpeed, velocity: velocity, now: ProcessInfo.processInfo.systemUptime)
            vinyl = launch?.multiplier(at: ProcessInfo.processInfo.systemUptime)
        }
        if launch == nil { plan() }
        lastProgress = 0
        onNeedle?(target, false)
    }

    private func resetLaunch() {
        guard launch != nil else { return }
        launch = nil
        vinyl = nil
        current.setSpeed(speed * tempoRatio, vinyl: nil)
        plan()
    }

    private func cancelScratch() {
        if scratching { finishScratch(velocity: 0, cancelled: true) }
        resetLaunch()
    }

    private func open(_ url: URL) throws -> AVAudioFile {
        guard url.isFileURL else { throw AudioProblem.unreadable }
        let file = try AVAudioFile(forReading: url)
        guard file.length > 0, file.processingFormat.sampleRate > 0 else { throw AudioProblem.unreadable }
        return file
    }

    private func cue(_ item: VoiceItem?) -> AudioCue? {
        item.map { AudioCue($0) { [weak self] message in self?.onError?(message) } }
    }

    private func clearQueue() {
        clock?.cancel()
        clock = nil
        interrupted = false
        failedStreamAt = nil
        graph.scratch.clear()
        launch = nil
        cancelSpeech()
        current.clear()
        other.clear()
        next = nil
        fading = nil
        showBlend(nil)
        planned = nil
        vinyl = nil
        tempoRatio = 1
        duck = 1
    }

    private func fail(_ error: Error) {
        stop()
        onError?(error.localizedDescription)
    }

    // MARK: - Plan de mezcla y locución

    private func plan() {
        planned = nil
        guard settings.mix, let next, let source = current.item?.analysis else { return }
        let target = next.item.analysis
        let length = Double(next.file.length) / next.file.processingFormat.sampleRate
        planned = RustEngine.plan(
            outDuration: current.end, inDuration: target.audibleEnd ?? length, position: current.position,
            rate: speed, seconds: settings.mixSeconds, outBPM: source.bpm,
            outPhase: source.tailOffset ?? source.offset, inBPM: target.bpm,
            inPhase: target.offset, wide: settings.wideMix)
    }

    private func startVoice(_ cue: AudioCue) {
        guard let file = cue.file, !cue.consumed, speaking == nil else { return }
        cue.consume()
        speaking = cue
        graph.voice.schedule(file, at: 0)
        graph.voice.volume(1)
        graph.voice.play()
        onVoice?(cue.source.text)
    }

    private func finishVoice() {
        guard let voice = speaking else { return }
        graph.voice.clear()
        speaking = nil
        if voice === manual { manual = nil }
        protectingIntro = false
        onVoice?(nil)
    }

    private func cancelSpeech() {
        opening?.consume()
        opening = nil
        manual?.consume()
        manual = nil
        finishVoice()
    }

    /// Si no conocemos la entrada vocal, la canción espera. Nunca deducimos
    /// la duración de la voz a partir de un presupuesto de palabras.
    private func canEnter(_ cue: AudioCue?, track: AudioItem, duration: Double, ratio: Double) -> Bool {
        guard let cue else { return true }
        guard cue.consumed else { return false }
        guard speaking === cue else { return true }
        guard settings.overlap, let onset = track.firstVocal else { return false }
        let room = RustEngine.djWindow(intro: onset, duration: duration, rate: speed * ratio)
        return room > 0 && cue.duration - graph.voice.position <= room
    }

    private func advance(from position: Double) {
        let ended = current.finished
        if ended { current.pause() }
        guard let next else {
            if ended {
                stop()
                onEnded?()
            }
            return
        }
        let remaining = (current.end - position) / speed
        let fade = planned.map { ($0.end - $0.start) / speed } ?? 0
        if let voice = next.cue, !voice.consumed {
            // Una marca de letra puede indicar el comienzo de la última línea.
            // Conservamos una guarda adicional antes de entrar sobre la cola.
            let safeTail = current.item?.lastVocal.map { last in
                let margin = current.item?.analysis.lastVocal == last ? 0.5 : 4
                return position > last + margin
            } ?? false
            if ended || (settings.overlap && safeTail && remaining > 0 && remaining <= voice.duration + max(0.7, fade)) {
                startVoice(voice)
            }
        }
        guard ended || (planned != nil && position >= (planned?.start ?? 0)) else { return }
        guard canEnter(next.cue, track: next.item, duration: Double(next.file.length) / next.file.processingFormat.sampleRate,
                       ratio: planned?.ratio ?? 1) else { return }
        if !ended, let mix = planned, position - mix.start > 0.12 {
            // Un DJ más largo o un salto puede haber dejado atrás el primer golpe.
            plan()
            guard let shortened = planned, position >= shortened.start else { return }
        }
        fading = ended ? nil : planned
        if fading == nil { current.clear() }
        first.toggle()
        graph.scratch.clear()
        self.next = nil
        planned = nil
        current.load(next.item, file: next.file, at: 0)
        current.equalize(settings)
        tempoRatio = fading?.ratio ?? 1
        protectingIntro = speaking != nil && speaking === next.cue
        applyMix(elapsed: 0)
        current.play()
        lastProgress = 0
        onTransition?(next.item.id)
    }

    private func applyMix(elapsed: Double) {
        var incoming = 1.0
        if let mix = fading {
            let out = other.position
            if other.finished || out >= mix.end {
                other.clear()
                fading = nil
                showBlend(nil)
            } else {
                let progress = mix.progress(at: out)
                showBlend(progress)
                incoming = sin(progress * .pi / 2)
                other.volume(cos(progress * .pi / 2) * duck)
                other.setSpeed(speed, vinyl: vinyl)
                other.play()
                tempoRatio = mix.correctedRatio(at: out, incomingPosition: current.position,
                                                inBPM: current.item?.analysis.bpm ?? 0)
            }
        } else if abs(tempoRatio - 1) > 0.0005 {
            // Recuperación progresiva tras retirar el plato saliente.
            tempoRatio += (1 - tempoRatio) * min(1, elapsed / 1.4)
        } else { tempoRatio = 1 }
        current.volume(incoming * duck)
        current.setSpeed(speed * tempoRatio, vinyl: vinyl)
    }

    // MARK: - Reloj adaptativo

    private func wake() {
        clock?.cancel()
        lastTick = ProcessInfo.processInfo.systemUptime
        clock = Task { [weak self] in
            while !Task.isCancelled {
                guard let interval = self?.step(), interval > 0 else { return }
                do { try await Task.sleep(nanoseconds: interval) } catch { return }
            }
        }
    }

    private func step() -> UInt64 {
        guard playing || manual != nil else { return 0 }
        let now = ProcessInfo.processInfo.systemUptime
        let elapsed = min(0.3, now - lastTick)
        lastTick = now
        if let held = graph.scratch.hold {
            if now - held.lastTouch < 1.6 {
                onNeedle?(held.position, true)
                return 200_000_000
            }
            // Una cancelación del gesto sin onEnded no deja la mesa frenada.
            cancelScratch()
        }
        if let launch {
            vinyl = launch.multiplier(at: now)
            if vinyl == nil || current.finished { resetLaunch() }
        }
        if speaking != nil {
            if graph.voice.finished { finishVoice() }
            else { graph.voice.play() }
        }
        if let preview = manual, speaking == nil {
            if preview.consumed { manual = nil }
            else { startVoice(preview) }
        }
        guard playing, let item = current.item else {
            if manual != nil { return 40_000_000 }
            graph.pause()
            return 0
        }
        if current.failed {
            // Un servidor sin soporte de rangos puede rechazar AVPlayer pero
            // servir la descarga completa que ya está preparando la cola.
            if failedStreamAt == nil { failedStreamAt = now }
            if now - (failedStreamAt ?? now) < 15 { return 200_000_000 }
            fail(AudioProblem.unreadable)
            return 0
        }
        if let pending = opening {
            startVoice(pending)
            guard canEnter(pending, track: item, duration: current.duration, ratio: 1) else {
                if speaking != nil { duck = 0.22 }
                return 35_000_000
            }
            protectingIntro = speaking === pending
            opening = nil
        }
        if protectingIntro, let onset = item.firstVocal,
           RustEngine.remaining(onset: onset, position: current.position, rate: speed * tempoRatio) <= 0 {
            // Un cambio de velocidad durante la locución puede agotar la ventana.
            current.pause()
            return 25_000_000
        }
        let target = speaking == nil ? 1.0 : 0.22
        duck += (target - duck) * min(1, elapsed / (speaking == nil ? 0.23 : 0.075))
        applyMix(elapsed: elapsed)
        if !current.finished { current.play() }
        if fading == nil && launch == nil { advance(from: current.position) }
        guard playing else { return 0 }
        if now - lastProgress >= (launch == nil ? 0.2 : 0.035) {
            warmPlatter()
            onProgress?(current.position, current.duration)
            lastProgress = now
        }
        if launch != nil { return 20_000_000 }
        if fading != nil || speaking != nil || abs(duck - target) > 0.003 ||
            abs(tempoRatio - 1) > 0.0005 || (planned?.start ?? current.end) - current.position < speed {
            return 16_000_000
        }
        return 200_000_000
    }

    // MARK: - Sesión, interrupciones y cambios de ruta

    private func observeAudio() {
        let center = NotificationCenter.default
        for observer in observers { center.removeObserver(observer) }
        observers.removeAll()
        for channel in [graph.a, graph.b, graph.voice] {
            channel.onFinish = { [weak self] in self?.wake() }
        }
        observers.append(center.addObserver(forName: AVAudioSession.interruptionNotification, object: nil,
                                            queue: .main) { [weak self] note in
            let type = note.userInfo?[AVAudioSessionInterruptionTypeKey] as? UInt
            let flags = note.userInfo?[AVAudioSessionInterruptionOptionKey] as? UInt ?? 0
            Task { @MainActor in
                guard let self else { return }
                if type == AVAudioSession.InterruptionType.began.rawValue {
                    let active = self.playing
                    self.pause()
                    self.interrupted = active
                } else if self.interrupted {
                    self.interrupted = false
                    if AVAudioSession.InterruptionOptions(rawValue: flags).contains(.shouldResume) { self.resume() }
                }
            }
        })
        observers.append(center.addObserver(forName: AVAudioSession.routeChangeNotification, object: nil,
                                            queue: .main) { [weak self] note in
            let reason = note.userInfo?[AVAudioSessionRouteChangeReasonKey] as? UInt
            if reason == AVAudioSession.RouteChangeReason.oldDeviceUnavailable.rawValue {
                Task { @MainActor in self?.pause() }
            }
        })
        observers.append(center.addObserver(forName: .AVAudioEngineConfigurationChange, object: graph.engine,
                                            queue: nil) { [weak self] _ in
            Task { @MainActor in
                guard let self, self.playing, !self.graph.engine.isRunning else { return }
                self.restoreRoute()
            }
        })
        observers.append(center.addObserver(forName: AVAudioSession.mediaServicesWereResetNotification,
                                            object: nil, queue: .main) { [weak self] _ in
            Task { @MainActor in self?.restoreRoute() }
        })
    }

    private func restoreRoute() {
        let position = current.position
        let item = current.item
        let shouldPlay = playing
        let staged = next
        pause()
        cancelSpeech()
        graph = AudioGraph()
        observeAudio()
        configure(settings)
        guard let item else { return }
        do {
            let file = item.url.isFileURL ? try open(item.url) : nil
            current.load(item, file: file, at: position)
            current.equalize(settings)
            next = staged
            fading = nil
            showBlend(nil)
            tempoRatio = 1
            plan()
            if shouldPlay { resume() }
        } catch { fail(error) }
    }
}
