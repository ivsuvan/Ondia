// SPDX-License-Identifier: GPL-3.0-only
import Foundation

enum MusicSection: String, CaseIterable, Sendable {
    case songs = "Temas", albums = "Álbumes", artists = "Artistas", styles = "Estilos"
    case favorites = "Favoritos", lists = "Listas", trips = "Viajes"

    var grouped: Bool { self == .albums || self == .artists || self == .styles }
    var catalog: Bool { self != .lists && self != .trips }
}

enum MusicOrder: String, CaseIterable, Sendable {
    case original = "Orden de la biblioteca", title = "Título", artist = "Artista", album = "Álbum"
    case short = "Menor duración", long = "Mayor duración"

    func sorted(_ tracks: [Track]) -> [Track] {
        switch self {
        case .original: return tracks
        case .title, .artist, .album:
            let field: KeyPath<Track, String> = self == .title ? \.title : (self == .artist ? \.artist : \.album)
            return tracks.sorted { $0[keyPath:field].localizedStandardCompare($1[keyPath:field]) == .orderedAscending }
        case .short, .long:
            return tracks.sorted {
                if $0.duration <= 0 { return false }
                if $1.duration <= 0 { return true }
                return self == .short ? $0.duration < $1.duration : $0.duration > $1.duration
            }
        }
    }
}

enum MusicOrigin: String, CaseIterable, Sendable {
    case all = "Todas las fuentes", local = "Archivos", server = "Servidor", demo = "Maquetas"

    func matches(_ t: Track) -> Bool {
        switch self {
        case .all: return true
        case .local: return t.source == "local"
        case .server: return t.source == "ondia" || t.source == "subsonic"
        case .demo: return t.source == "demo"
        }
    }
}

enum MusicLayout: String, CaseIterable {
    case theme = "Según el diseño", rows = "Lista", covers = "Portadas"
}

private func labels(_ t: Track) -> String {
    [t.title, t.artist, t.album, t.genre].joined(separator: " ")
}

struct MusicSearch: Sendable {
    private let words: [String]
    init(_ text: String) {
        words = text.split(whereSeparator: { $0.isWhitespace }).map(String.init)
    }
    func matches(_ text: String) -> Bool {
        words.allSatisfy { text.localizedStandardContains($0) }
    }
    func matches(_ song: Track) -> Bool {
        words.isEmpty || matches(labels(song))
    }
}

func themeCount(_ count: Int) -> String { count == 1 ? "1 tema" : "\(count) temas" }

// Un álbum homónimo de dos artistas conserva dos entradas y dos colas distintas.
struct MusicGroupID: Hashable, Sendable {
    let section: MusicSection
    let name: String
    let artist: String

    init(_ section: MusicSection, _ t: Track) {
        self.section = section
        let text = section == .albums ? t.album : (section == .artists ? t.artist : t.genre)
        name = text.trimmingCharacters(in:.whitespacesAndNewlines).lowercased()
        artist = section == .albums ? t.artist.trimmingCharacters(in:.whitespacesAndNewlines).lowercased() : ""
    }
}

struct MusicGroup: Identifiable, Sendable {
    let id: MusicGroupID
    let title: String
    let subtitle: String
    let representative: Track

    init(id: MusicGroupID, tracks: [Track], first: Track) {
        self.id = id
        representative = first
        let count = themeCount(tracks.count)
        switch id.section {
        case .albums:
            title = id.name.isEmpty ? "Sin álbum" : first.album
            subtitle = first.artist.isEmpty ? count : first.artist + " · " + count
        case .artists:
            title = id.name.isEmpty ? "Artista desconocido" : first.artist
            subtitle = count
        default:
            title = id.name.isEmpty ? "Sin clasificar" : first.genre
            subtitle = count
        }
    }
}

struct LibrarySelection: Equatable, Sendable {
    let tracks: [Track]
    let favorites: Set<String>
    let section: MusicSection
    let origin: MusicOrigin
    let order: MusicOrder
    let query: String
    var tags: [String:[String]] = [:]

    // El filtro y la ordenación trabajan con la misma instantánea hasta su publicación.
    func calculate() async -> MusicMatches? {
        guard section.catalog else { return MusicMatches() }
        let search = MusicSearch(query)
        var hits = [Track]()
        for t in tracks {
            if Task.isCancelled { return nil }
            if section == .favorites && !favorites.contains(t.id) { continue }
            if origin.matches(t) && (search.matches(t) || (tags[t.id].map { search.matches(labels(t) + " " + $0.joined(separator:" ")) } == true)) { hits.append(t) }
        }
        guard !Task.isCancelled else { return nil }
        if section.grouped {
            let folders = Dictionary(grouping:hits) { MusicGroupID(section, $0) }
            let groups = folders.compactMap { id, entries -> MusicGroup? in
                guard let first = entries.first else { return nil }
                return MusicGroup(id:id, tracks:entries, first:first)
            }.sorted {
                let byTitle = $0.title.localizedStandardCompare($1.title)
                return byTitle == .orderedSame ? $0.id.artist < $1.id.artist : byTitle == .orderedAscending
            }
            return MusicMatches(songs:hits, groups:groups)
        }
        return MusicMatches(songs:order.sorted(hits))
    }
}

struct MusicMatches: Sendable {
    var songs: [Track] = []
    var groups: [MusicGroup] = []
}
