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
                    photo.clipShape(Circle()).overlay(Circle().strokeBorder(skin.accent,lineWidth:max(1,d*0.03)))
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
                    photo.clipShape(RoundedRectangle(cornerRadius:d*0.18,style:.continuous))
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
            let request = PrintRequest(track:song.id,url:url,supplied:nil,small:d < 108,skin:skin.name)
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
            case "Linde": wreath
            case "8 bits": lcd
            case "Cyberpunk": poster
            case "Brisa": sky
            default: cover
            }
        }.frame(width:d,height:d).dynamicTypeSize(...DynamicTypeSize.large).accessibilityHidden(true)
    }

    private var pulse: some View {
        let pace = bpm.isFinite && bpm > 0 && bpm < 1000
        let text = pace ? String(Int(bpm.rounded())) : index
        let paper = skin.dark ? skin.accent : skin.paper
        let ink = skin.dark ? skin.paper : skin.accent
        return ZStack(alignment:.bottomLeading) {
            paper
            cover.frame(width:d*0.82,height:d*0.82).clipped()
                .clipShape(PosterEdge()).position(x:d*0.59,y:d*0.41)
            VStack(alignment:.leading,spacing:0) {
                Text(text).font(skin.heading(d*0.40)).lineLimit(1).minimumScaleFactor(0.42)
                    .frame(width:d*0.68,height:d*0.33,alignment:.leading)
                Text(pace ? "BPM" : "PISTA").font(.system(size:d*0.054,weight:.black,design:.monospaced))
                    .tracking(d*0.004)
            }.foregroundStyle(ink).padding(.leading,d*0.035).padding(.bottom,d*0.058)
                .background(paper,in:PosterEdge())
            HStack(spacing:d*0.009) {
                ForEach(0..<36,id:\.self) { i in
                    Rectangle().fill(ink.opacity(Double(i)/36 < progress ? 1 : 0.30))
                        .frame(height:i.isMultiple(of:6) ? d*0.066 : d*0.042)
                }
            }.frame(width:d*0.43,height:d*0.07).position(x:d*0.748,y:d*0.915)
        }.clipped()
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

    private var lcd: some View {
        ZStack {
            Rectangle().fill(Color(ink:0x262039))
            Rectangle().strokeBorder(Color(ink:0x716483),lineWidth:d*0.012)
            Rectangle().strokeBorder(Color(ink:0x0f1221),lineWidth:d*0.01).padding(d*0.012)
            cover.frame(width:d*0.88,height:d*0.88).clipped()
                .overlay(alignment:.top) {
                    Rectangle().fill(Color.black.opacity(0.17)).frame(height:d*0.014)
                }
                .overlay(alignment:.leading) {
                    Rectangle().fill(Color.black.opacity(0.12)).frame(width:d*0.012)
                }
            HStack(spacing:d*0.008) {
                ForEach(0..<24,id:\.self) { i in
                    Rectangle().fill(Color(ink:Double(i)/24 < progress ? 0xff8aa7 : 0x554760))
                }
            }.frame(width:d*0.54,height:d*0.013).position(x:d*0.5,y:d*0.965)
        }
    }

    private var poster: some View {
        let ink = Color(ink:0x11151e), stock = Color(ink:0xe6fc46)
        return ZStack(alignment:.leading) {
            cover.frame(width:d*0.89,height:d).clipped().offset(x:d*0.11)
            Rectangle().fill(stock).frame(width:d*0.115)
            Text(index).font(skin.heading(d*0.08)).lineLimit(1).minimumScaleFactor(0.45)
                .frame(width:d*0.106).foregroundStyle(ink)
                .position(x:d*0.058,y:d*0.14)
            Text((song.album.isEmpty ? song.artist : song.album).uppercased())
                .font(.system(size:d*0.037,weight:.heavy,design:.monospaced)).tracking(d*0.002).lineLimit(1)
                .frame(width:d*0.59).foregroundStyle(ink).rotationEffect(.degrees(-90))
                .position(x:d*0.058,y:d*0.51)
            HStack(spacing:d*0.008) {
                ForEach(0..<3,id:\.self) { _ in
                    Rectangle().fill(ink).frame(width:d*0.017,height:d*0.05)
                        .rotationEffect(.degrees(24))
                }
            }.position(x:d*0.058,y:d*0.9)
        }.frame(width:d,height:d).clipShape(PosterEdge())
    }

    private var sky: some View {
        ZStack {
            cover.frame(width:d,height:d).clipped()
            Canvas { c,s in
                c.scaleBy(x:s.width/400,y:s.height/400)
                for i in 0..<2 {
                    var bank = Path()
                    let y: CGFloat = i == 0 ? 290 : 315
                    bank.move(to:CGPoint(x:0,y:y))
                    bank.addQuadCurve(to:CGPoint(x:49,y:y+27),control:CGPoint(x:26,y:y-3))
                    bank.addQuadCurve(to:CGPoint(x:105,y:y+51),control:CGPoint(x:89,y:y+19))
                    bank.addQuadCurve(to:CGPoint(x:148,y:y+65),control:CGPoint(x:126,y:y+51))
                    bank.addCurve(to:CGPoint(x:302,y:y+44),control1:CGPoint(x:284,y:y+76),control2:CGPoint(x:247,y:y+72))
                    bank.addQuadCurve(to:CGPoint(x:348,y:y+27),control:CGPoint(x:309,y:y+16))
                    bank.addQuadCurve(to:CGPoint(x:400,y:y-2),control:CGPoint(x:372,y:y-12))
                    bank.addLine(to:CGPoint(x:400,y:400))
                    bank.addLine(to:CGPoint(x:0,y:400))
                    bank.closeSubpath()
                    c.fill(bank,with:.color(skin.paper.opacity(i == 0 ? 0.63 : 1)))
                }
                for i in 0..<3 {
                    var bird = Path()
                    let x = 68 + CGFloat(i)*29, y: CGFloat = i == 1 ? 48 : (i == 0 ? 66 : 59)
                    bird.move(to:CGPoint(x:x-10,y:y-3))
                    bird.addQuadCurve(to:CGPoint(x:x,y:y+3),control:CGPoint(x:x-4,y:y-4))
                    bird.addQuadCurve(to:CGPoint(x:x+9,y:y-5),control:CGPoint(x:x+4,y:y-4))
                    c.stroke(bird,with:.color(.white.opacity(0.87)),style:StrokeStyle(lineWidth:2,lineCap:.round))
                }
            }
        }.clipShape(RoundedRectangle(cornerRadius:d*0.055,style:.continuous))
    }

    private var wreath: some View {
        ZStack {
            cover.frame(width:d*0.784,height:d*0.784).clipShape(Circle())
            Canvas { c,s in
                c.scaleBy(x:s.width/400,y:s.height/400)
                c.translateBy(x:200,y:200)
                let ink = GraphicsContext.Shading.color(skin.accent)
                for r in [CGFloat(158),165,179] {
                    c.stroke(Path(ellipseIn:CGRect(x:-r,y:-r,width:r*2,height:r*2)),with:ink,lineWidth:r == 158 ? 1.8 : 0.85)
                }
                for side in [-1,1] {
                    var branch = c
                    branch.scaleBy(x:CGFloat(side),y:1)
                    for i in 0..<19 {
                        var leaf = branch
                        leaf.rotate(by:.degrees(Double(i)*8.4+14))
                        let scale = 0.84+0.18*cos(Double(i)*0.65)
                        leaf.translateBy(x:0,y:179)
                        leaf.scaleBy(x:CGFloat(scale),y:CGFloat(scale))
                        for direction in [-1,1] {
                            var ctx = leaf
                            ctx.scaleBy(x:1,y:CGFloat(direction))
                            var p = Path()
                            p.move(to:.zero)
                            p.addQuadCurve(to:CGPoint(x:-19,y:12),control:CGPoint(x:-15,y:-1))
                            p.addQuadCurve(to:.zero,control:CGPoint(x:-9,y:14))
                            ctx.fill(p,with:ink)
                        }
                    }
                }
                var jewel = Path()
                for i in 0..<16 {
                    let r: CGFloat = i.isMultiple(of:4) ? 18 : (i.isMultiple(of:2) ? 10 : 4)
                    let a = CGFloat(i) * .pi / 8
                    let point = CGPoint(x:r*sin(a),y:-179+r*cos(a))
                    if i == 0 { jewel.move(to:point) } else { jewel.addLine(to:point) }
                }
                jewel.closeSubpath()
                c.fill(jewel,with:ink)
                let a = CGFloat(progress) * 2 * CGFloat.pi
                let p = CGPoint(x:165*sin(a),y:-165*cos(a))
                let bead = Path(ellipseIn:CGRect(x:p.x-5,y:p.y-5,width:10,height:10))
                c.fill(bead,with:ink)
                c.stroke(bead,with:.color(skin.paper),lineWidth:2)
            }
        }
    }
}
