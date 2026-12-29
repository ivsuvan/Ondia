// SPDX-License-Identifier: GPL-3.0-only
import Foundation

extension WebStation {
    var displayName: String {
        let clean = name.trimmingCharacters(in:.whitespacesAndNewlines)
        return clean.isEmpty ? (url?.host ?? "Emisora") : clean
    }
}

/// Los números del dial corresponden a emisoras locales. Se ordenan por
/// nombre para que mover la última escucha al principio del historial
/// nunca intercambie las teclas «Anterior» y «Siguiente».
struct StationTuning {
    let history: [WebStation]
    let channels: [WebStation]
    private let positions: [String:Int]
    let selected: Int?

    init(stations: [WebStation], current: WebStation?) {
        var seen = Set<String>()
        history = stations.filter { $0.url != nil && seen.insert($0.id).inserted }
        var entries = history
        // Es posible quitar de Recientes una emisión que sigue sonando.
        if var current, current.url != nil, !seen.contains(current.id) {
            current.favorite = false
            entries.append(current)
        }
        channels = entries.map { (item:$0,key:$0.displayName) }.sorted {
            let comparison = $0.key.localizedStandardCompare($1.key)
            return comparison == .orderedSame ? $0.item.id < $1.item.id : comparison == .orderedAscending
        }.map(\.item)
        let indices = Dictionary(uniqueKeysWithValues:channels.enumerated().map { ($0.element.id, $0.offset) })
        positions = indices
        selected = current.flatMap { indices[$0.id] }
    }

    static func label(_ index: Int) -> String { String(format:"%02d",index+1) }
    func index(of station: WebStation) -> Int? { positions[station.id] }

    func neighbor(_ offset: Int) -> WebStation? {
        guard let selected, offset == -1 || offset == 1, channels.indices.contains(selected + offset) else { return nil }
        return channels[selected + offset]
    }

    /// Al arrastrar se mantienen fijas las marcas. La ventana se centra
    /// de nuevo al soltar, una vez que ha cambiado la emisora activa.
    func visible(width: CGFloat) -> Range<Int> {
        guard width.isFinite, width > 0, let selected else { return 0..<0 }
        let count = min(channels.count, max(1, Int(min(5, width / 48))))
        let start = min(channels.count - count, max(0, selected - count/2))
        return start..<start+count
    }

    func target(at x: CGFloat, width: CGFloat, translation: CGSize) -> Int? {
        let range = visible(width:width)
        guard range.count > 1, x.isFinite, translation.width.isFinite, translation.height.isFinite else { return nil }
        // Un desplazamiento vertical de la página nunca sintoniza otra emisión.
        if abs(translation.height) > 6 && abs(translation.height) >= abs(translation.width) { return nil }
        let fraction = min(1,max(0,x / width))
        return range.lowerBound + min(range.count - 1, Int(fraction * CGFloat(range.count)))
    }
}
