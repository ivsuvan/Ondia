import Foundation

struct Line: Identifiable, Equatable {
    let id: Int
    let time: Double?
    let text: String
    static func parse(_ raw: String) -> [Line] {
        var offset = 0.0, sync: [(Double,String)] = [], plain: [String] = []
        for part in raw.split(whereSeparator: \.isNewline) {
            var tail = part[...]
            var stamps: [Double] = []
            while tail.first == "[", let end = tail.firstIndex(of: "]") {
                let tag = tail[tail.index(after: tail.startIndex)..<end]
                tail = tail[tail.index(after: end)...]
                let pair = tag.split(separator: ":")
                if pair.count == 2, let n = Double(pair[1]), n.isFinite {
                    if pair[0].lowercased() == "offset" { offset = n/1000 }
                    else if let m = Double(pair[0]), m.isFinite, (0..<60).contains(n), (0...1440).contains(m) {
                        stamps.append(m*60+n)
                    }
                }
            }
            let text = tail.trimmingCharacters(in: .whitespacesAndNewlines)
            guard !text.isEmpty else { continue }
            plain.append(text)
            for stamp in stamps { sync.append((stamp,text)) }
        }
        if sync.isEmpty { return plain.enumerated().map { Line(id:$0.offset,time:nil,text:$0.element) } }
        return sync.sorted { $0.0 < $1.0 }.enumerated().map {
            Line(id:$0.offset,time:max(0,$0.element.0-offset),text:$0.element.1)
        }
    }
}

enum Program {
    // Mantenemos un bloque estilístico y alternamos los intérpretes dentro de él.
    static func session(_ tracks: [Track], measures: [String: Analysis]) -> [Track] {
        guard tracks.count > 1 else { return tracks }
        let bins = Dictionary(grouping: tracks.shuffled()) { t in
            t.genre.isEmpty ? "tempo\(Int((measures[t.id]?.bpm ?? 100)/20))" : t.genre.lowercased()
        }
        var buckets = bins.values.map { $0.sorted { (measures[$0.id]?.bpm ?? 100) < (measures[$1.id]?.bpm ?? 100) } }.shuffled()
        var result: [Track] = []
        while !buckets.isEmpty {
            var group = buckets.removeLast()
            for _ in 0..<min(group.count, Int.random(in: 3...5)) {
                let i = group.indices.suffix(8).last { group[$0].artist != result.last?.artist } ?? group.count-1
                result.append(group.remove(at: i))
            }
            if !group.isEmpty { buckets.insert(group, at: 0) }
        }
        return result
    }

    static func cues(_ tracks: [Track], interval: Int) -> Set<Int> {
        var marks = Set<Int>(), due = 0
        for i in tracks.indices {
            let change = i > 0 && !tracks[i].genre.isEmpty && tracks[i].genre != tracks[i-1].genre
            if i >= due || (interval == 0 && change && due-i <= 2 && !marks.contains(i-1)) {
                marks.insert(i)
                due = i + (interval > 0 ? interval : interval == 0 ? Int.random(in: 3...5) : Int.random(in: 1...7))
            }
        }
        return marks
    }

    static func travel(_ tracks: [Track], hours: Int, settings: Settings,
                       measures: [String: Analysis]) throws -> ([Track],Double) {
        let target = Double(hours) * 3600
        guard (1...24).contains(hours), !tracks.isEmpty else { throw Notice("Añade música para preparar el viaje.") }
        var sequence: [Track] = [], seconds = 0.0
        let pool = session(tracks, measures: measures)
        for t in pool {
            let duration = measures[t.id]?.duration ?? t.duration
            guard duration > 0 && duration.isFinite else { continue }
            let overlap = settings.mix && !sequence.isEmpty ? min(duration/2,settings.mixSeconds) : 0
            seconds += max(0, duration/settings.speed - overlap)
            sequence.append(t)
            if seconds >= target { break }
        }
        guard seconds >= target else { throw Notice("Solo hay \(seconds.clock) de música con duración conocida. Añade temas o elige menos horas.") }
        return (sequence,seconds)
    }
}
