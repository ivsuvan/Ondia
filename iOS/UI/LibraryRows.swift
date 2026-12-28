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

struct SongActions: View {
    @EnvironmentObject private var r: Radio
    let song: Track
    var browse: ((MusicGroupID) -> Void)? = nil

    var body: some View {
        let saved = r.db.favorites.contains(song.id)
        Button(saved ? "Quitar de favoritos" : "Añadir a favoritos",systemImage:saved ? "heart.slash" : "heart") {
            r.favorite(song)
        }
        Button("Editar etiquetas",systemImage:"tag") { r.tagging = song }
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

    var body: some View {
        HStack(spacing:0) {
            Button(action:play) {
                LibraryTrackLabel(t:t,position:number,active:r.current?.id == t.id,
                                  loved:r.db.favorites.contains(t.id),hasCue:false)
            }
            .buttonStyle(.plain)
            .accessibilityLabel("\(t.title), \(t.artist)")
            .accessibilityValue(r.current?.id == t.id ? "Tema actual" : t.duration.clock)
            .accessibilityHint("Reproducir")
            if editing?.wrappedValue.isEditing != true {
                SongOptions(song:t,browse:browse).foregroundStyle(skin.name == "Winamp" || (skin.name == "iPod Classic" && r.current?.id == t.id) ? Color(ink:0xd9dcec) : skin.muted)
            }
        }
        .listRowBackground(rowBackground)
        .listRowSeparator(skin.name == "Winamp" || skin.name == "Cinta" ? .hidden : .visible)
        .listRowSeparatorTint(skin.ink.opacity(0.15))
        .listRowInsets(EdgeInsets(top:skin.name == "Winamp" ? 0 : 6,leading:16,bottom:skin.name == "Winamp" ? 0 : 6,trailing:6))
    }

    private var rowBackground: Color {
        if skin.name == "Winamp" {
            return r.current?.id == t.id ? Color(ink:0x263e85) : Color(ink:0x101217)
        }
        if skin.name == "iPod Classic" {
            return r.current?.id == t.id ? Color(ink:0x0757bb) : skin.panel
        }
        if skin.name == "Cyberpunk" && r.current?.id == t.id { return skin.panel }
        if skin.name == "8 bits" && r.current?.id == t.id { return skin.accent.opacity(0.10) }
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
                    } else {
                        Marquee(label:skin.name == "Pulso" ? t.title.uppercased() : t.title)
                            .font(titleFont).foregroundStyle(primary)
                        HStack(spacing:4) {
                            if loved { Image(systemName:"heart.fill").font(.caption2).foregroundStyle(skin.accent).accessibilityLabel("Favorito") }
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
                        if r.current?.id == song.id {
                            Image(systemName:"waveform")
                                .font(.subheadline.bold()).padding(8)
                                .foregroundStyle(.white).background(.black.opacity(0.78),in:Circle()).padding(6)
                        }
                    }
            }
            .accessibilityLabel("Reproducir \(song.title), de \(song.artist)")
            .contextMenu { SongActions(song:song,browse:browse) }
            HStack(spacing:0) {
                VStack(alignment:.leading,spacing:1) {
                    Marquee(label:song.title).font(skin.heading(16)).foregroundStyle(skin.ink)
                    Marquee(label:song.artist).font(.footnote).foregroundStyle(skin.muted)
                }
                SongOptions(song:song,browse:browse).foregroundStyle(skin.ink)
            }
        }.buttonStyle(.plain)
    }
}
