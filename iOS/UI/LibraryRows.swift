// SPDX-License-Identifier: GPL-3.0-only
import SwiftUI

private extension Skin {
    var numbered: Bool { ["Pulso","Cinta","Cyberpunk","8 bits","Winamp"].contains(name) }
    var compactType: Bool { ["Cinta","8 bits","Winamp"].contains(name) }
    var trackHeight: CGFloat {
        switch name {
        case "Surco": return 57
        case "Cinta","8 bits": return 39
        case "Cyberpunk","Brisa","Linde": return 51
        case "Ondia": return 54
        default: return 46
        }
    }
}

struct CatalogCover: View {
    @EnvironmentObject private var r: Radio
    @Environment(\.skin) private var skin
    let song: Track
    var round = false
    @State private var coverURL: URL?

    var body: some View {
        let inset = skin.name == "Surco" && !round
        ZStack(alignment:.leading) {
            if inset {
                Circle().fill(AngularGradient(colors:[.black,Color(white:0.31),.black,Color(white:0.17),.black],center:.center))
                    .overlay { Circle().strokeBorder(.white.opacity(0.20)) }
                    .aspectRatio(1,contentMode:.fit).frame(maxWidth:.infinity,alignment:.trailing)
            }
            if round {
                Sleeve(song:song,image:nil,url:coverURL).clipShape(Circle())
            } else {
                Sleeve(song:song,image:nil,url:coverURL,jacket:inset)
                    .clipShape(RoundedRectangle(cornerRadius:inset ? 2 : min(skin.radius,12)))
            }
        }
        .aspectRatio(inset ? 1.18 : 1,contentMode:.fit)
        .accessibilityHidden(true)
        .task(id:song) {
            coverURL = nil
            let online = r.trip == nil && r.travelProgress == nil
            guard let url = await r.cover(song,online:online), !Task.isCancelled else { return }
            coverURL = url
        }
    }
}

// Solo se resuelven las últimas visitas. Una copia puede contener referencias que
// aún no se han vuelto a enlazar con archivos de este dispositivo.
struct ReturnShelf: View {
    @EnvironmentObject private var r: Radio
    @Environment(\.skin) private var skin
    @Environment(\.horizontalSizeClass) private var width
    @Environment(\.dynamicTypeSize) private var type
    let tracks: [Track]
    let browse: (MusicGroupID) -> Void
    @Binding var page: Page

    private var recent: [Track] {
        guard let log = r.db.listens else { return [] }
        var seen = Set<String>()
        let ids = log.suffix(80).reversed().compactMap { item in
            item.seconds > 0 && seen.insert(item.track).inserted ? item.track : nil
        }
        return Array(r.tracks(ids).prefix(10))
    }

    private var side: CGFloat {
        if width == .regular || type >= .xxLarge { return 172 }
        return skin.name == "Pulso" ? 114 : 138
    }

    var body: some View {
        let played = recent
        let history = played.count >= 3
        let songs = history ? played : Array(tracks.suffix(10).reversed())
        VStack(alignment:.leading,spacing:9) {
            Text(history ? "Vuelve a escuchar" : "Últimas incorporaciones")
                .font(skin.heading(skin.name == "Pulso" ? 27 : 21)).foregroundStyle(skin.ink)
                .accessibilityAddTraits(.isHeader)
            ScrollView(.horizontal,showsIndicators:false) {
                LazyHStack(alignment:.top,spacing:14) {
                    ForEach(songs) { song in
                        Button {
                            r.play(songs,from:song,shuffle:false)
                            page = .playing
                        } label: {
                            VStack(alignment:.leading,spacing:7) {
                                CatalogCover(song:song,round:skin.name == "Pulso")
                                    .frame(width:side,height:side)
                                    .overlay(alignment:.bottomTrailing) {
                                        Image(systemName:r.displayed?.id == song.id ? "waveform" : "play.fill")
                                            .font(.subheadline.weight(.semibold))
                                            .frame(width:32,height:32).foregroundStyle(.white)
                                            .background(.black.opacity(0.74),in:Circle()).padding(8)
                                    }
                                VStack(alignment:.leading,spacing:2) {
                                    Text(song.title).font(.subheadline.weight(.semibold)).foregroundStyle(skin.ink)
                                    Text(song.artist).font(.footnote).foregroundStyle(skin.muted)
                                }.lineLimit(1)
                            }.frame(width:side,alignment:.leading).contentShape(Rectangle())
                        }.buttonStyle(.plain)
                            .contextMenu { SongActions(song:song,browse:browse) }
                            .accessibilityLabel("Reproducir \(song.title), de \(song.artist)")
                            .accessibilityHint("Seguir con esta selección")
                    }
                }.scrollTargetLayout()
            }.scrollTargetBehavior(.viewAligned)
        }
    }
}

struct SongActions: View {
    @EnvironmentObject private var r: Radio
    let song: Track
    var browse: ((MusicGroupID) -> Void)? = nil
    var editTags: ((Track) -> Void)? = nil

    var body: some View {
        let saved = r.db.favorites.contains(song.id)
        Button(saved ? "Quitar de favoritos" : "Añadir a favoritos",systemImage:saved ? "heart.slash" : "heart") {
            r.favorite(song)
        }
        Button("Editar etiquetas",systemImage:"tag") {
            if let editTags { editTags(song) }
            else { r.tagging = song }
        }
        if r.trip == nil && r.current != nil {
            Button("Reproducir después",systemImage:"text.insert") { r.playNext(song) }
            Button("Al final de la cola",systemImage:"text.append") {
                let upcoming = r.db.queue.dropFirst(r.db.index + 1).filter { $0 != song.id }
                r.requeue(upcoming + [song.id])
            }
        }
        if !r.db.shelves.isEmpty {
            Menu {
                ForEach(r.db.shelves) { list in
                    Button(list.name) {
                        if let i = r.db.shelves.firstIndex(where:{ $0.id == list.id }), !r.db.shelves[i].ids.contains(song.id) {
                            r.db.shelves[i].ids.append(song.id)
                            r.persist()
                        }
                    }.disabled(list.ids.contains(song.id))
                }
            } label: { Label("Añadir a una lista",systemImage:"music.note.list") }
        }
        if let browse {
            Section {
                if !song.album.isEmpty {
                    Button("Ver álbum",systemImage:"square.stack") { browse(MusicGroupID(.albums,song)) }
                }
                if !song.artist.isEmpty {
                    Button("Ver artista",systemImage:"person") { browse(MusicGroupID(.artists,song)) }
                }
                if !song.genre.isEmpty {
                    Button("Más de este estilo",systemImage:"guitars") { browse(MusicGroupID(.styles,song)) }
                }
            }
        }
        if let analysis = r.db.measures[song.id] {
            let gain = String(format:"%+.1f dB",analysis.gainDB)
            let tempo = analysis.bpm > 0 ? String(format:"%.0f BPM · ",analysis.bpm) : ""
            Text(tempo + gain)
        }
    }
}

private struct SongOptions: View {
    let song: Track
    let browse: ((MusicGroupID) -> Void)?
    var body: some View {
        Menu { SongActions(song:song,browse:browse) } label: {
            Image(systemName:"ellipsis").font(.body.weight(.medium))
                .frame(width:44,height:44).contentShape(Rectangle())
        }
        .accessibilityLabel("Opciones de \(song.title)")
    }
}

struct SongRow: View {
    @EnvironmentObject private var r: Radio
    @Environment(\.skin) private var skin
    @Environment(\.editMode) private var editing
    let t: Track
    var number: Int? = nil
    var browse: ((MusicGroupID) -> Void)? = nil
    let play: () -> Void
    private var active: Bool { r.station == nil && r.current?.id == t.id }
    private var loved: Bool { r.db.favorites.contains(t.id) }
    private var details: String {
        var parts = [String]()
        if active { parts.append(r.playing ? "En el aire" : "Tema actual") }
        if loved { parts.append("Favorito") }
        if t.duration > 0 { parts.append(t.duration.clock) }
        return parts.joined(separator:", ")
    }

    var body: some View {
        HStack(spacing:0) {
            Button(action:play) {
                LibraryTrackLabel(t:t,position:number,active:active,loved:loved,hasCue:false)
            }
            .buttonStyle(.plain)
            .accessibilityLabel("\(t.title), \(t.artist)")
            .accessibilityValue(details)
            .accessibilityHint("Reproducir")
            if editing?.wrappedValue.isEditing != true {
                SongOptions(song:t,browse:browse).foregroundStyle(skin.name == "Winamp" || (skin.name == "iPod Classic" && active) ? Color(ink:0xd9dcec) : skin.muted)
            }
        }
        .listRowBackground(rowBackground)
        .listRowSeparator(["Winamp","Cinta","Ondia","Brisa"].contains(skin.name) ? .hidden : .visible)
        .listRowSeparatorTint(skin.ink.opacity(0.15))
        .listRowInsets(EdgeInsets(top:skin.name == "Winamp" ? 0 : 6,leading:16,bottom:skin.name == "Winamp" ? 0 : 6,trailing:6))
    }

    private var rowBackground: Color {
        if skin.name == "Winamp" {
            return active ? Color(ink:0x263e85) : Color(ink:0x101217)
        }
        if skin.name == "iPod Classic" {
            return active ? Color(ink:0x0757bb) : skin.panel
        }
        if skin.name == "Cyberpunk" && active { return skin.panel }
        if skin.name == "8 bits" && active { return skin.accent.opacity(0.10) }
        return .clear
    }
}

struct LibraryTrackLabel: View {
    @Environment(\.skin) private var skin
    @Environment(\.dynamicTypeSize) private var type
    @Environment(\.editMode) private var editing
    let t: Track
    let position: Int?
    let active: Bool
    let loved: Bool
    let hasCue: Bool

    private var small: Bool { type.isAccessibilitySize || editing?.wrappedValue.isEditing == true }
    private var primary: Color {
        if skin.name == "iPod Classic" && active { return .white }
        if skin.name == "Winamp" { return active ? .white : Color(ink:0xabf874) }
        return active ? skin.accent : skin.ink
    }
    private var secondary: Color { (skin.name == "iPod Classic" && active) ? .white : skin.name == "Winamp" ? Color(ink:0xd9dcec) : skin.muted }

    var body: some View {
        HStack(spacing:skin.compactType ? 7 : 11) {
            if let position, skin.numbered && !small {
                Text(String(format:"%02d",position))
                    .font(skin.name == "Pulso" ? skin.heading(26) : .caption.monospaced())
                    .lineLimit(1).minimumScaleFactor(0.65)
                    .frame(maxWidth:skin.name == "Pulso" ? 45 : 34,alignment:.leading)
                    .foregroundStyle(active ? primary : secondary)
                    .accessibilityHidden(true)
            }
            if skin.name != "Winamp" && skin.name != "Pulso" && !small { thumbnail }
            if skin.name == "Winamp" && !small {
                Marquee(label:t.artist + " · " + t.title).font(.subheadline.monospaced()).foregroundStyle(primary)
            } else {
                VStack(alignment:.leading,spacing:skin.name == "Surco" ? 5 : 2) {
                    if small {
                        Text(t.title).font(.headline).multilineTextAlignment(.leading).foregroundStyle(primary)
                        Text(t.artist).font(.subheadline).multilineTextAlignment(.leading).foregroundStyle(secondary)
                        if active || loved || hasCue {
                            HStack {
                                if active { Image(systemName:"waveform").accessibilityLabel("Tema actual") }
                                if loved { Image(systemName:"heart.fill").accessibilityLabel("Favorito") }
                                if hasCue { Image(systemName:"mic.fill").accessibilityLabel("Incluye DJ") }
                            }.font(.caption).foregroundStyle(primary)
                        }
                    } else {
                        Marquee(label:skin.name == "Pulso" ? t.title.uppercased() : t.title)
                            .font(titleFont).foregroundStyle(primary)
                        HStack(spacing:4) {
                            if loved { Image(systemName:"heart.fill").font(.caption2).foregroundStyle(active ? primary : skin.accent).accessibilityLabel("Favorito") }
                            if hasCue { Image(systemName:"mic.fill").font(.caption).foregroundStyle(skin.accent).accessibilityLabel("Incluye DJ") }
                            Marquee(label:t.artist).foregroundStyle(secondary)
                        }.font(.subheadline)
                    }
                }.frame(maxWidth:.infinity,alignment:.leading)
            }
            if !small {
                if active {
                    Image(systemName:"waveform").foregroundStyle(primary).accessibilityLabel("Tema actual")
                } else if t.duration > 0 {
                    Text(t.duration.clock).font(.caption.monospacedDigit()).foregroundStyle(secondary).lineLimit(1)
                }
                if skin.name == "Pulso" { thumbnail }
            }
        }
        .frame(maxWidth:.infinity,minHeight:44,alignment:.leading)
        .contentShape(Rectangle())
        .overlay(alignment:.bottom) {
            if skin.name == "Cinta" {
                Rectangle().fill(skin.ink.opacity(0.22)).frame(height:1).offset(y:5)
            }
        }
    }

    private var titleFont: Font {
        switch skin.name {
        case "Surco","Linde","Brisa": return skin.heading(18)
        case "Pulso","Cyberpunk": return skin.heading(20)
        case "8 bits": return skin.heading(15)
        case "Cinta": return .subheadline.monospaced().weight(.medium)
        default: return .headline
        }
    }

    @ViewBuilder private var thumbnail: some View {
        if skin.name == "Linde" || skin.name == "Pulso" {
            Thumb(t:t,size:skin.trackHeight).clipShape(Circle())
                .overlay(Circle().strokeBorder(skin.accent.opacity(0.6)))
        } else {
            Thumb(t:t,size:skin.trackHeight)
        }
    }
}

struct CoverTrack: View {
    @EnvironmentObject private var r: Radio
    @Environment(\.skin) private var skin
    let song: Track
    let browse: (MusicGroupID) -> Void
    let play: () -> Void

    var body: some View {
        VStack(alignment:.leading,spacing:6) {
            Button(action:play) {
                CatalogCover(song:song)
                    .overlay(alignment:.topTrailing) {
                        if r.displayed?.id == song.id {
                            Image(systemName:"waveform")
                                .font(.subheadline.bold()).padding(8)
                                .foregroundStyle(.white).background(.black.opacity(0.78),in:Circle()).padding(6)
                        }
                    }
            }
            .accessibilityLabel("Reproducir \(song.title), de \(song.artist)")
            .contextMenu { SongActions(song:song,browse:browse) }
            HStack(alignment:.top,spacing:0) {
                VStack(alignment:.leading,spacing:1) {
                    Text(song.title).font(skin.heading(skin.name == "8 bits" ? 13 : 16))
                        .foregroundStyle(r.displayed?.id == song.id ? skin.accent : skin.ink)
                        .lineLimit(2)
                    Text(song.artist).font(.footnote).foregroundStyle(skin.muted).lineLimit(1)
                }.frame(maxWidth:.infinity,alignment:.leading).fixedSize(horizontal:false,vertical:true)
                    .accessibilityHidden(true)
                SongOptions(song:song,browse:browse).foregroundStyle(skin.ink)
            }
        }.buttonStyle(.plain)
    }
}
