// SPDX-License-Identifier: GPL-3.0-only
import UIKit
import ImageIO
import SwiftUI

private struct PrintRequest: Hashable {
    let track: String
    let url: URL?
    let supplied: ObjectIdentifier?
    let small: Bool
    let skin: String

    var filter: String {
        switch skin {
        case "8 bits","Brisa","Cyberpunk","Linde": return skin
        default: return "color"
        }
    }
}

/// Una única cola de trabajo para portadas y miniaturas. La imagen de origen
/// se decodifica al tamaño necesario, incluso cuando viene de una cámara.
private actor PrintShop {
    static let shared = PrintShop()
    private let covers = NSCache<NSString,UIImage>()
    private let thumbs = NSCache<NSString,UIImage>()

    init() {
        covers.countLimit = 6
        covers.totalCostLimit = 24 * 1024 * 1024
        thumbs.countLimit = 64
        thumbs.totalCostLimit = 6 * 1024 * 1024
    }

    private func decode(_ url: URL, side: Int) -> CGImage? {
        guard url.isFileURL, let src = CGImageSourceCreateWithURL(url as CFURL,nil) else { return nil }
        let options: [CFString:Any] = [
            kCGImageSourceCreateThumbnailFromImageAlways: true,
            kCGImageSourceCreateThumbnailWithTransform: true,
            kCGImageSourceShouldCacheImmediately: true,
            kCGImageSourceThumbnailMaxPixelSize: side
        ]
        return CGImageSourceCreateThumbnailAtIndex(src,0,options as CFDictionary)
    }

    func image(_ request: PrintRequest, supplied: UIImage?) -> UIImage? {
        guard !Task.isCancelled else { return nil }
        let n = ArtworkPrint.resolution(for:request.skin,thumbnail:request.small)
        let cache = request.small ? thumbs : covers
        var sourceID = "empty/" + request.track
        if let file = request.url {
            let modified = try? file.resourceValues(forKeys:[.contentModificationDateKey]).contentModificationDate
            sourceID = file.path + "/" + String(modified?.timeIntervalSince1970 ?? 0)
        } else if let supplied = request.supplied { sourceID = "list/\(supplied)/" + request.track }
        let key = "\(request.filter)/\(n)/\(sourceID)" as NSString
        if let hit = cache.object(forKey:key) { return hit }
        let original = supplied?.cgImage ?? request.url.flatMap { decode($0,side:n) }
        guard !Task.isCancelled else { return nil }
        let rgb = CGColorSpaceCreateDeviceRGB()
        let info = CGBitmapInfo.byteOrder32Big.rawValue | CGImageAlphaInfo.premultipliedLast.rawValue
        var pixels = [UInt8](repeating:0,count:n*n*4)
        let drawn = pixels.withUnsafeMutableBytes { raw -> Bool in
            guard let c = CGContext(data:raw.baseAddress,width:n,height:n,bitsPerComponent:8,
                                    bytesPerRow:n*4,space:rgb,bitmapInfo:info) else { return false }
            let side = CGFloat(n)
            c.scaleBy(x:side,y:side)
            if let original {
                c.setFillColor(red:0.09,green:0.1,blue:0.14,alpha:1)
                c.fill(CGRect(x:0,y:0,width:1,height:1))
                let scale = CGFloat(min(original.width,original.height))
                let w = CGFloat(original.width)/scale, h = CGFloat(original.height)/scale
                c.interpolationQuality = .high
                c.draw(original,in:CGRect(x:(1-w)/2,y:(1-h)/2,width:w,height:h))
            } else {
                drawLandscape(c,track:request.track)
            }
            return true
        }
        guard drawn, !Task.isCancelled else { return supplied }
        ArtworkPrint.render(&pixels,side:n,skin:request.skin)
        guard !Task.isCancelled, let provider = CGDataProvider(data:Data(pixels) as CFData),
              let result = CGImage(width:n,height:n,bitsPerComponent:8,bitsPerPixel:32,bytesPerRow:n*4,
                                   space:rgb,bitmapInfo:CGBitmapInfo(rawValue:info),provider:provider,
                                   decode:nil,shouldInterpolate:request.skin != "8 bits",intent:.defaultIntent)
        else { return supplied }
        let image = UIImage(cgImage:result)
        if original != nil || (request.url == nil && supplied == nil) {
            cache.setObject(image,forKey:key,cost:n*n*4)
        }
        return image
    }

    // Las pistas sin carátula reciben un paisaje estable. Se imprime con
    // el mismo tratamiento que una fotografía al cambiar de diseño.
    private func drawLandscape(_ c: CGContext, track: String) {
        var seed = track.utf8.reduce(UInt32(19957)) { ($0 &* 33) ^ UInt32($1) }
        func rand() -> CGFloat {
            seed = seed &* 1664525 &+ 1013904223
            return CGFloat(seed)/4294967296
        }
        let palettes = [
            [0x385278,0xf5c49e,0xd78d70,0xb85b51,0x6a364a,0x352340,0x201c2b],
            [0x145e6c,0xadd7bd,0x69ac9e,0x428c87,0x2d6872,0x1d4058,0x152634],
            [0x874c5c,0xffdb90,0xe68c47,0xad5052,0x722f42,0x43213d,0x291e34],
            [0x252948,0xefafcc,0xa37eaa,0x735f96,0x533968,0x322c53,0x171831]
        ]
        let p = palettes[Int(rand()*CGFloat(palettes.count))]
        func color(_ n: Int) -> CGColor {
            CGColor(red:CGFloat((n >> 16) & 255)/255,green:CGFloat((n >> 8) & 255)/255,blue:CGFloat(n & 255)/255,alpha:1)
        }
        if let sky = CGGradient(colorsSpace:CGColorSpaceCreateDeviceRGB(),colors:[color(p[0]),color(p[1])] as CFArray,locations:nil) {
            c.drawLinearGradient(sky,start:CGPoint(x:0.48,y:1),end:CGPoint(x:0.55,y:0.43),
                                 options:[.drawsBeforeStartLocation,.drawsAfterEndLocation])
        }
        let radius = 0.1 + rand()*0.13
        c.setFillColor(color(0xffedb4))
        c.fillEllipse(in:CGRect(x:0.23 + rand()*0.54-radius,y:0.55+rand()*0.18-radius,width:2*radius,height:2*radius))
        for layer in 0..<5 {
            c.beginPath()
            c.move(to:.zero)
            let phase = rand()*6.28
            for i in 0...80 {
                let x = CGFloat(i)/80
                let base = 0.54 - CGFloat(layer)*0.093 + sin(x*5+phase)*0.076
                let y = base + sin(x*13+2*phase)*0.035 + rand()*0.019
                c.addLine(to:CGPoint(x:x,y:y))
            }
            c.addLine(to:CGPoint(x:1,y:0))
            c.closePath()
            c.setFillColor(color(p[layer+2]))
            c.fillPath()
        }
    }
}

private struct PrintedImage: View {
    let request: PrintRequest
    var image: UIImage?
    @Environment(\.skin) private var skin
    @State private var completed: PrintRequest?
    @State private var print: UIImage?

    var body: some View {
        ZStack {
            if let picture = completed == request ? print : image {
                Image(uiImage:picture).resizable()
                    .interpolation(request.skin == "8 bits" ? .none : .high)
                    .aspectRatio(contentMode:.fill)
            } else {
                skin.accent.opacity(0.10)
                Image(systemName:"music.note").imageScale(.large).foregroundStyle(skin.accent)
            }
        }
        .task(id:request) {
            let rendered = await PrintShop.shared.image(request,supplied:image)
            guard !Task.isCancelled else { return }
            print = rendered
            completed = request
        }
        .onDisappear {
            // Una pila diferida puede conservar el estado de cada fila al
            // recorrer la biblioteca. Solo la caché debe retener las copias.
            print = nil
            completed = nil
        }
        .accessibilityHidden(true)
    }
}

/// Miniaturas de biblioteca, selector y reproductor compacto.
struct Sleeve: View {
    @Environment(\.skin) private var skin
    let song: Track
    let image: UIImage?
    var url: URL? = nil
    var jacket = false

    var body: some View {
        GeometryReader { g in
            let d = min(g.size.width,g.size.height)
            let request = PrintRequest(track:song.id,url:url,supplied:image.map { ObjectIdentifier($0) },
                                       small:d < 108,skin:skin.name)
            let photo = PrintedImage(request:request,image:image).frame(width:d,height:d).clipped()
            Group {
                switch skin.name {
                case "Surco" where !jacket:
                    ZStack {
                        Circle().fill(Color(ink:0x131313))
                        Circle().stroke(Color.white.opacity(0.22),lineWidth:max(1,d*0.02)).padding(d*0.07)
                        photo.scaleEffect(0.68).clipShape(Circle().inset(by:d*0.16))
                        Circle().fill(.black).frame(width:d*0.08)
                    }
                case "Linde":
                    photo.clipShape(ChapterArch()).overlay(ChapterArch().stroke(skin.accent,lineWidth:max(1,d*0.03)))
                case "Cyberpunk":
                    photo.clipShape(PosterEdge()).overlay(alignment:.leading) {
                        Rectangle().fill(Color(ink:0xdaff37)).frame(width:d*0.075)
                    }
                case "8 bits":
                    photo.overlay(Rectangle().strokeBorder(Color(ink:0x142a27),lineWidth:max(1,d*0.06)))
                case "Cinta":
                    photo.overlay(alignment:.bottom) {
                        VStack(spacing:0) {
                            Color(ink:0xf5dbb2)
                            Color(ink:0xc3331d)
                            Color(ink:0x147368)
                        }.frame(height:d*0.18)
                    }
                case "Brisa":
                    photo.overlay(Rectangle().strokeBorder(Color(ink:0xfffae7),lineWidth:max(2,d*0.06))).scaleEffect(0.92).rotationEffect(.degrees(-5))
                case "Winamp":
                    photo.overlay(Rectangle().strokeBorder(Color(ink:0x343451),lineWidth:max(1,d*0.04)))
                default: photo
                }
            }.frame(width:d,height:d).position(x:g.size.width/2,y:g.size.height/2)
        }.aspectRatio(1,contentMode:.fit).accessibilityHidden(true)
    }
}

struct Art: View {
    @EnvironmentObject private var r: Radio
    @Environment(\.skin) private var skin
    @MainActor private static let still = ClockReadout()
    let song: Track
    let url: URL?
    var interactive = true

    var body: some View {
        GeometryReader { g in
            let d = min(g.size.width,g.size.height)
            let active = interactive && r.current?.id == song.id
            let request = PrintRequest(track:song.id,url:url,supplied:nil,small:d < 108 || skin.name == "Cinta",skin:skin.name)
            let photo = PrintedImage(request:request)
            let index = active ? r.db.index : (r.db.queue.firstIndex(of:song.id) ?? 0)
            let bpm = r.db.measures[song.id]?.bpm ?? 0
            let clock = active ? r.meter : Self.still
            Group {
                switch skin.name {
                case "Surco":
                    GroovedRecord(clock:clock,track:song.id,live:active,diameter:d,cover:photo)
                case "Cinta":
                    TapeEdition(clock:clock,live:active,diameter:d,number:index+1,title:song.album.isEmpty ? song.title : song.album,cover:photo)
                case "Ondia":
                    photo.frame(width:d,height:d).clipShape(RoundedRectangle(cornerRadius:min(d*0.06,skin.radius),style:.continuous))
                        .overlay(RoundedRectangle(cornerRadius:min(d*0.06,skin.radius),style:.continuous).strokeBorder(.primary.opacity(0.09),lineWidth:0.5))
                default:
                    PosterEdition(clock:clock,live:active,d:d,song:song,number:index+1,bpm:bpm,cover:photo)
                }
            }
            .frame(width:d,height:d)
            .position(x:g.size.width/2,y:g.size.height/2)
        }.aspectRatio(1,contentMode:.fit)
    }
}

private struct PosterEdge: Shape {
    func path(in r: CGRect) -> Path {
        var p = Path()
        let cut = r.width*0.10
        p.addLines([CGPoint(x:0,y:cut),CGPoint(x:cut,y:0),CGPoint(x:r.width,y:0),CGPoint(x:r.width,y:r.height-cut),
                    CGPoint(x:r.width-cut,y:r.height),CGPoint(x:0,y:r.height)])
        p.closeSubpath()
        return p
    }
}

private struct PosterEdition: View {
    @Environment(\.skin) private var skin
    @ObservedObject var clock: ClockReadout
    let live: Bool
    let d: CGFloat
    let song: Track
    let number: Int
    let bpm: Double
    let cover: PrintedImage
    var elapsed: Double { live ? clock.second : 0 }
    var progress: Double { clock.duration > 0 ? min(1,max(0,elapsed/clock.duration)) : 0 }
    var index: String { String(format:"%02d",number) }

    var body: some View {
        Group {
            switch skin.name {
            case "Pulso": pulse
            case "Prisma": prism
            case "Winamp": amp
            case "Linde","8 bits","Cyberpunk","Brisa":
                EditionFace(side:d,progress:progress,cover:cover)
            default: cover
            }
        }.frame(width:d,height:d).dynamicTypeSize(...DynamicTypeSize.large).accessibilityHidden(true)
    }

    // La columna de tempo queda fuera de la fotografía. Si no se conoce
    // el BPM, el mismo espacio muestra el índice real dentro de la cola.
    private var pulse: some View {
        let pace = bpm.isFinite && bpm >= 1 && bpm < 1000
        let text = pace ? String(Int(bpm.rounded())) : index
        let paper = Color(ink:0xff8358)
        let ink = Color(ink:0x10130e)
        return VStack(spacing:d*0.024) {
            HStack(spacing:d*0.025) {
                Text("ONDIA / FM")
                Rectangle().frame(minWidth:d*0.08).frame(height:max(1,d*0.005))
                if !song.genre.isEmpty {
                    Text(song.genre.localizedUppercase).lineLimit(1)
                }
            }.font(.custom(skin.displayFace,fixedSize:d*0.047))
                .frame(height:d*0.066)
            HStack(spacing:d*0.033) {
                cover.frame(width:d*0.645,height:d*0.705).clipped()
                VStack(alignment:.trailing,spacing:0) {
                    Text(text).font(.custom(skin.displayFace,fixedSize:d*0.23))
                        .monospacedDigit().lineLimit(1).minimumScaleFactor(0.35)
                        .frame(maxWidth:.infinity,alignment:.trailing)
                    Text(pace ? "BPM" : "PISTA")
                        .font(.custom(skin.displayFace,fixedSize:d*0.045)).tracking(d*0.003)
                    Spacer(minLength:d*0.02)
                    Canvas { ctx, size in
                        let step = size.width/3
                        for i in -4...4 {
                            let x = CGFloat(i)*step
                            var line = Path()
                            line.move(to:CGPoint(x:x,y:0))
                            line.addLine(to:CGPoint(x:x+size.width,y:size.height))
                            ctx.stroke(line,with:.color(ink),lineWidth:step*0.55)
                        }
                    }.frame(height:d*0.33).clipped()
                }
            }.frame(height:d*0.705)
            Canvas { ctx,size in
                let beat = size.width/24
                for i in 0..<24 {
                    let h = size.height * (i.isMultiple(of:4) ? 0.63 : 0.42)
                    let tick = CGRect(x:CGFloat(i)*beat,y:0,width:max(1,beat*0.13),height:h)
                    ctx.fill(Path(tick),with:.color(ink))
                }
                let bar = CGRect(x:0,y:size.height*0.74,width:CGFloat(progress)*size.width,height:size.height*0.26)
                ctx.fill(Path(bar),with:.color(ink))
            }.frame(height:d*0.105)
        }
        .padding(.horizontal,d*0.036)
        .frame(width:d,height:d).foregroundStyle(ink).background(paper).clipped()
    }

    private var prism: some View {
        ZStack {
            cover.frame(width:d,height:d).clipped()
            ForEach(0..<3,id:\.self) { i in
                let fraction = CGFloat(i)
                cover.frame(width:d,height:d).clipped()
                    .scaleEffect(1.05+fraction*0.06)
                    .saturation(1.1+Double(i)*0.16)
                    .mask {
                        Rectangle().frame(width:d*0.048,height:d*1.6)
                            .rotationEffect(.degrees(29))
                            .offset(x:d*(0.24+fraction*0.07))
                    }
            }
            Rectangle().strokeBorder(Color.white.opacity(0.38),lineWidth:0.7)
        }.frame(width:d,height:d).clipped()
    }

    private var amp: some View {
        let display = elapsed.clock
        return ZStack {
            Color(ink:0x292a41)
            Rectangle().strokeBorder(Color(ink:0x090a17),lineWidth:d*0.012)
            Rectangle().strokeBorder(Color(ink:0x9698b0),lineWidth:d*0.005).padding(d*0.008)
            VStack(spacing:d*0.018) {
                HStack(spacing:d*0.02) {
                    Text("ONDIA").font(skin.heading(d*0.046))
                    Rectangle().fill(Color(ink:0xd9ab55)).frame(height:d*0.009)
                    Text(index).font(.system(size:d*0.04,weight:.bold,design:.monospaced))
                }.foregroundStyle(.white)
                cover.frame(width:d*0.79,height:d*0.79).clipped()
                    .overlay(Rectangle().strokeBorder(.black,lineWidth:d*0.008))
                HStack(spacing:d*0.035) {
                    Text(display).font(.system(size:d*0.055,weight:.bold,design:.monospaced))
                    HStack(spacing:d*0.004) {
                        ForEach(0..<40,id:\.self) { i in
                            Rectangle().fill(Color(ink:Double(i)/40 < progress ? 0x88fa50 : 0x25351f))
                        }
                    }.frame(height:d*0.032)
                }.foregroundStyle(Color(ink:0x88fa50)).padding(.horizontal,d*0.016)
                    .background(Color(ink:0x070b0b))
            }.padding(.horizontal,d*0.033)
        }
    }

 }

/// El fondo reutiliza la miniatura ya procesada. Se desenfoca a 96 puntos
/// antes de ampliarla para evitar renderizar un filtro a pantalla completa.
struct PlayerBackdrop: View {
    @Environment(\.skin) private var skin
    @Environment(\.accessibilityReduceTransparency) private var solid
    @Environment(\.accessibilityReduceMotion) private var reduce
    @Environment(\.colorSchemeContrast) private var contrast
    let song: Track
    let url: URL?

    @State private var light: (key:PrintRequest, image:UIImage)?

    var body: some View {
        let key = PrintRequest(track:song.id,url:url,supplied:nil,small:true,skin:skin.name)
        StationPaper().overlay {
            if url != nil && !solid && contrast != .increased && ["Ondia","Prisma","Pulso","Brisa"].contains(skin.name) {
                GeometryReader { area in
                    let size = area.size
                    if let light, light.key == key {
                        Image(uiImage:light.image).resizable()
                            .frame(width:96,height:96)
                            .saturation(1.38).blur(radius:12,opaque:true)
                            .drawingGroup(opaque:true)
                            .scaleEffect(max(size.height,size.width)/80)
                            .position(x:size.width*0.5,y:size.height*0.36)
                            .id(light.key).transition(.opacity)
                    }
                }
                // El relevo empieza cuando existe una miniatura para el tema.
                // Si se pulsa «Siguiente» dos veces se descarta la primera petición.
                .task(id:key) {
                    let picture = await PrintShop.shared.image(key,supplied:nil)
                    guard !Task.isCancelled else { return }
                    light = picture.map { (key:key,image:$0) }
                }
                .animation(reduce ? nil : .easeInOut(duration:0.6),value:light?.key)
                .clipped()
                .mask {
                    LinearGradient(stops:[
                        .init(color:.black.opacity(0.21),location:0),
                        .init(color:.black.opacity(skin.dark ? 0.49 : 0.37),location:0.32),
                        .init(color:.black.opacity(0.09),location:0.65),
                        .init(color:.clear,location:0.87)
                    ],startPoint:.top,endPoint:.bottom)
                }
            }
        }.accessibilityHidden(true).allowsHitTesting(false)
    }
}
