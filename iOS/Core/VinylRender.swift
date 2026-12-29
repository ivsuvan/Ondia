// SPDX-License-Identifier: GPL-3.0-only

/// El decodificador entrega memoria inicializada en exclusiva. Después de
/// publicar el clip nadie modifica sus muestras ni comparte el AVAudioFile.
final class VinylPCM: @unchecked Sendable {
    let samples: UnsafePointer<Float>
    let count: Int
    let rate: Int
    let start: Double

    init(taking buffer: UnsafeMutablePointer<Float>, count: Int, rate: Int, start: Double) {
        samples = UnsafePointer(buffer)
        self.count = count
        self.rate = rate
        self.start = start
    }

    deinit {
        let p = UnsafeMutablePointer(mutating: samples)
        p.deinitialize(count: count)
        p.deallocate()
    }
}

/// Un productor (mesa) y un consumidor (AVAudioSourceNode). Los tres huecos
/// permiten escribir sin tocar el anunciado ni el que está leyendo el motor.
/// El nodo retiene este buzón. El callback solo copia escalares y punteros,
/// nunca toma posesión de un clip ni espera a que el productor lo publique.
final class VinylRender: @unchecked Sendable {
    private struct Command {
        var session: UInt64 = 0
        var origin = 0.0
        var target = 0.0
        var pcm: UnsafePointer<Float>?
        var count = 0
        var rate = 0
        var start = 0.0
    }

    private let published = UnsafeMutablePointer<UInt64>.allocate(capacity: 1)
    private let reading = UnsafeMutablePointer<UInt64>.allocate(capacity: 1)
    private let slots = UnsafeMutablePointer<Command>.allocate(capacity: 3)
    private let needle = UnsafeMutablePointer<OndiaNeedle>.allocate(capacity: 1)
    private let lastSession = UnsafeMutablePointer<UInt64>.allocate(capacity: 1)

    @MainActor private var revision: UInt64 = 0
    @MainActor private var owners: [VinylPCM?] = [nil, nil, nil]

    init() {
        published.initialize(to: 0)
        reading.initialize(to: 0)
        slots.initialize(repeating: Command(), count: 3)
        needle.initialize(to: OndiaNeedle())
        lastSession.initialize(to: 0)
    }

    deinit {
        published.deallocate()
        reading.deallocate()
        slots.deallocate()
        needle.deallocate()
        lastSession.deallocate()
    }

    @MainActor func publish(session: UInt64, origin: Double, target: Double, clip: VinylPCM?) {
        let current = ondia_atomic_load(published) & 3
        let reserved = ondia_atomic_load(reading) & 3
        var slot: UInt64 = 1
        while slot == current || slot == reserved { slot += 1 }
        let index = Int(slot) - 1
        owners[index] = clip
        slots[index] = Command(session: session, origin: origin * 1_000, target: target * 1_000,
                               pcm: clip?.samples, count: clip?.count ?? 0, rate: clip?.rate ?? 0,
                               start: (clip?.start ?? 0) * 1_000)
        revision &+= 4
        ondia_atomic_store(published, revision | slot)
    }

    @MainActor func silence() {
        ondia_atomic_store(published, 0)
        let reserved = Int(ondia_atomic_load(reading) & 3) - 1
        for i in owners.indices where i != reserved { owners[i] = nil }
    }

    /// Sin bucles de espera. Si la publicación cambia al adquirir un hueco,
    /// ese bloque es silencio y se leerá la revisión nueva en el siguiente.
    func render(into output: UnsafeMutablePointer<Float>, frames: Int) -> Bool {
        let token = ondia_atomic_load(published)
        guard token != 0, frames > 0, frames <= 16_384 else {
            if frames > 0 { output.update(repeating: 0, count: frames) }
            return false
        }
        ondia_atomic_store(reading, token)
        defer { ondia_atomic_store(reading, 0) }
        guard token == ondia_atomic_load(published) else {
            output.update(repeating: 0, count: frames)
            return false
        }
        let c = slots[Int(token & 3) - 1]
        if lastSession.pointee != c.session {
            lastSession.pointee = c.session
            needle.pointee = OndiaNeedle(cursorMS: c.origin, speed: 0, amplitude: 0)
        }
        let ok = ondia_ios_scratch(needle, c.pcm, c.count, c.rate, c.start, c.target, 1, output, frames)
        return ok && c.pcm != nil
    }
}
