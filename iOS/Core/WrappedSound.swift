// SPDX-License-Identifier: GPL-3.0-only
import Foundation
import Observation

/// Todos los candidatos proceden del periodo de la tarjeta. Un tema que desapareció
/// de la biblioteca no se sustituye por una maqueta ni por otra canción del catálogo.
enum WrappedClips {
    static let duration: TimeInterval = 8
    static let fade: TimeInterval = 0.42
    private static let offsets = [0.19, 0.36, 0.51, 0.63, 0.76]
    static var count: Int { offsets.count }

    static func start(length: TimeInterval, page: Int, elapsed: TimeInterval) -> TimeInterval {
        guard length.isFinite, length > 0, offsets.indices.contains(page) else { return 0 }
        let progress = elapsed.isFinite ? min(duration, max(0,elapsed)) : 0
        if length <= duration { return progress.truncatingRemainder(dividingBy:length) }
        return min(240,max(0,length-duration-1)) * offsets[page] + progress
    }

    static func choices(_ summary: ListeningSummary, available: Set<String>) -> [[String]] {
        struct Score {
            var seconds = 0.0
            var times = 0
        }
        let artist = summary.artists.first?.id
        let genre = summary.genres.first?.id
        func ranked(byTime: Bool = false, matching: (Listen) -> Bool) -> [String] {
            var scores = [String:Score]()
            for listen in summary.history where available.contains(listen.track) && matching(listen) {
                scores[listen.track,default:Score()].seconds += listen.seconds
                scores[listen.track,default:Score()].times += 1
            }
            return scores.keys.sorted { a,b in
                guard let x = scores[a], let y = scores[b] else { return a < b }
                if byTime && x.seconds != y.seconds { return x.seconds > y.seconds }
                if x.times != y.times { return x.times > y.times }
                if x.seconds != y.seconds { return x.seconds > y.seconds }
                return a < b
            }.prefix(8).map { $0 }
        }
        let hit = summary.songs.prefix(1).map(\.id).filter(available.contains)
        let finale = summary.songs.prefix(5).map(\.id).filter(available.contains)
        let choices = [
            ranked(byTime:true) { _ in true },
            hit,
            ranked { $0.artist == artist },
            ranked { $0.genre == genre },
            finale
        ]
        // Igual que en Android, reservar el número uno, después artista, género
        // y lista final. Entre las combinaciones posibles minimizar repeticiones.
        var pick = Array(repeating:"",count:count)
        var best = pick
        var cost = Int.max
        let order = [1,2,3,4,0]
        func visit(_ depth: Int) {
            if depth == order.count {
                var repeated = 0, consecutive = 0, leader = 0, nearby = 0
                for i in 1..<count where !pick[i].isEmpty {
                    guard let prior = pick[..<i].lastIndex(of:pick[i]) else { continue }
                    repeated += 1
                    if i-prior == 1 { consecutive += 1 }
                    if pick[i] == pick[1] { leader += 1 }
                    if i-prior == 2 { nearby += 1 }
                }
                let value = ((repeated*count+consecutive)*count+leader)*count+nearby
                if value < cost { cost = value; best = pick }
                return
            }
            let i = order[depth]
            for id in choices[i].isEmpty ? [""] : choices[i] {
                pick[i] = id
                visit(depth+1)
                if cost == 0 { break }
            }
        }
        visit(0)
        return choices.indices.map { i in
            func priority(_ id: String) -> Int {
                if id == best[i] { return 0 }
                if id == best[1] { return 3 }
                return best.contains(id) ? 2 : 1
            }
            return choices[i].sorted { priority($0) < priority($1) }
        }
    }
}

/// La mesa principal conserva la cola, su mezcla y la posición. Solo se puede
/// reanudar la misma sesión que Wrapped dejó en pausa y mientras siga vigente.
struct WrappedQueue: Equatable {
    let ids: [String]
    let index: Int
    let current: String
    let second: Double
    let sleepUntil: Date?

    func canResume(_ current: Self?, now: Date = Date()) -> Bool {
        guard self == current, ids.indices.contains(index), ids[index] == self.current else { return false }
        return sleepUntil.map { now < $0 } ?? true
    }
}

@MainActor protocol WrappedOutput: AnyObject {
    var queue: WrappedQueue? { get }
    var busy: Bool { get }
    func pauseQueue() -> WrappedQueue?
    func resumeQueue()
    func play(id: String, page: Int, elapsed: TimeInterval) async -> String?
    func fadeOut()
    func stop(keepSession: Bool)
}

/// Una sola tarea es dueña tanto del reloj como del fragmento. Los cambios de
/// tarjeta y las interrupciones cancelan también la búsqueda de archivos en curso.
@MainActor @Observable final class WrappedSound {
    private(set) var page = 0
    private(set) var elapsed: TimeInterval = 0
    private(set) var paused = false
    private(set) var muted = false
    private(set) var credit = ""
    var manual = false
    var ended: Bool { elapsed >= WrappedClips.duration }

    @ObservationIgnored private var task: Task<Void,Never>?
    @ObservationIgnored private var output: (any WrappedOutput)?
    @ObservationIgnored private var restore: WrappedQueue?
    @ObservationIgnored private var choices: [[String]] = []
    @ObservationIgnored private var origin: TimeInterval?
    @ObservationIgnored private let clock: () -> TimeInterval

    init(clock: @escaping () -> TimeInterval = { ProcessInfo.processInfo.systemUptime }) {
        self.clock = clock
    }

    func open(summary: ListeningSummary, ids: Set<String>, output: any WrappedOutput) {
        guard self.output == nil else { return }
        self.output = output
        choices = WrappedClips.choices(summary,available:ids)
        restore = output.pauseQueue()
        muted = output.busy
        run()
    }

    func close(active: Bool) {
        guard let output else { return }
        halt()
        self.output = nil
        let old = restore
        restore = nil
        if active, !output.busy, old?.canResume(output.queue) == true {
            output.resumeQueue()
        }
    }

    func interrupt() {
        restore = nil
        pause()
    }

    func pause() {
        halt()
        paused = true
        credit = "Historia en pausa"
    }

    func togglePause() {
        if paused {
            if ended {
                if !manual { page = 0 }
                elapsed = 0
            }
            paused = false
            run()
        } else { pause() }
    }

    func toggleMute() {
        halt()
        muted.toggle()
        if !paused { run() }
    }

    func move(_ step: Int) {
        guard choices.indices.contains(page+step) else { return }
        halt(keepSession:!paused && !muted)
        if ended { paused = false }
        elapsed = 0
        page += step
        if !paused { run() }
    }

    private func halt(keepSession: Bool = false) {
        task?.cancel()
        task = nil
        if let origin { elapsed = min(WrappedClips.duration,max(0,clock()-origin)) }
        origin = nil
        output?.stop(keepSession:keepSession)
    }

    private func run() {
        guard let output, !paused, choices.indices.contains(page) else { return }
        if output.busy { restore = nil; muted = true }
        credit = muted ? (output.busy ? "Sigue sonando tu sesión" : "Sin sonido") : "Cargando fragmento…"
        let ids = muted ? [] : choices[page]
        let current = page
        let offset = elapsed
        task = Task { [weak self] in
            var playing = false
            for id in ids {
                guard !Task.isCancelled else { return }
                let title = await output.play(id:id,page:current,elapsed:offset)
                guard !Task.isCancelled else { return }
                if let title { self?.credit = title; playing = true; break }
            }
            guard !Task.isCancelled else { return }
            if !playing {
                output.stop(keepSession:false)
                if self?.muted == false { self?.credit = "Fragmento no disponible" }
            }
            self?.begin(at:offset)
            var fading = false
            while !Task.isCancelled {
                do { try await Task.sleep(nanoseconds:50_000_000) } catch { return }
                guard let self, !Task.isCancelled, let origin = self.origin else { return }
                if !self.muted && output.busy { self.interrupt(); return }
                if let end = self.restore?.sleepUntil, Date() >= end { self.interrupt(); return }
                self.elapsed = min(WrappedClips.duration,max(0,self.clock()-origin))
                if self.ended {
                    if self.manual || current+1 == self.choices.count { self.pause() }
                    else { self.move(1) }
                    return
                }
                if playing && !fading && self.elapsed >= WrappedClips.duration-WrappedClips.fade {
                    fading = true
                    output.fadeOut()
                }
            }
        }
    }

    private func begin(at offset: TimeInterval) { origin = clock()-offset }
}
