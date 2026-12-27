// SPDX-License-Identifier: GPL-3.0-only
import Foundation

/// La imprenta de Android (press.js) adaptada a un búfer RGBA cuadrado.
/// Nunca se modifica el archivo de la biblioteca ni el canal alfa.
enum ArtworkPrint {
    private static let screen = [0x112f2a, 0x245149, 0x44735a, 0x70985e, 0x9fbd74, 0xc3db95]
    private static let threshold = [0,8,2,10, 12,4,14,6, 3,11,1,9, 15,7,13,5]

    static func resolution(for name: String, thumbnail: Bool) -> Int {
        switch name {
        case "8 bits": return thumbnail ? 36 : 80
        case "Cyberpunk", "Brisa", "Linde": return thumbnail ? 96 : 512
        default: return thumbnail ? 144 : 1024
        }
    }

    private static func byte(_ value: Double) -> UInt8 {
        UInt8(clamping: Int(value.rounded()))
    }

    private static func gray(_ pixels: [UInt8], _ n: Int) -> [Int] {
        var result = [Int](repeating: 0, count: n*n)
        for i in result.indices {
            let j = i*4
            let rg = 72 * Int(pixels[j]) + 148 * Int(pixels[j+1])
            result[i] = (rg + 36 * Int(pixels[j+2])) >> 8
        }
        return result
    }

    private static func levels(_ luma: [Int]) -> (Double, Double) {
        var counts = [Int](repeating: 0, count: 256)
        for v in luma { counts[v] += 1 }
        let limit = max(1, luma.count * 16 / 1000)
        var low = 0, high = 255, total = 0
        while low < 104 && total < limit { total += counts[low]; low += 1 }
        total = 0
        while high > 151 && total < limit { total += counts[high]; high -= 1 }
        let floor = Double(low) * 0.71
        return (floor, 1 / (255 - Double(255-high) * 0.71 - floor))
    }

    private static func lcd(_ p: inout [UInt8], _ n: Int) {
        let v = gray(p, n)
        let (floor, scale) = levels(v)
        for y in 0..<n {
            for x in 0..<n {
                let i = y*n+x, k = i*4
                let h = v[x == 0 ? i : i-1] + v[x+1 == n ? i : i+1]
                let w = v[y == 0 ? i : i-n] + v[y+1 == n ? i : i+n]
                let edge = Double(4*v[i] - h - w) * 0.115
                let value = (Double(v[i]) + edge - floor) * scale
                let offset = Double(threshold[(x & 3) + 4*(y & 3)]) - 7.5
                let tone = Int((5*value + offset*0.044).rounded())
                let color = screen[min(5, max(0, tone))]
                p[k] = UInt8(color >> 16)
                p[k+1] = UInt8((color >> 8) & 255)
                p[k+2] = UInt8(color & 255)
            }
        }
    }

    // Desregistro de la tinta roja y trama oblicua en la impresión grande.
    private static func poster(_ p: inout [UInt8], _ n: Int) {
        let v = gray(p, n)
        let (floor, scale) = levels(v)
        let dx = max(1, n/130), period = max(8, n/38)
        let wave = (0..<period).map { cos(2 * Double.pi * Double($0) / Double(period)) }
        for y in 0..<n {
            if Task.isCancelled { return }
            for x in 0..<n {
                let i = y*n+x, k = i*4, raw = Double(v[i])
                let light = min(1, max(0, raw*0.52/255 + (raw-floor)*scale*0.48))
                let shifted = Double(v[min(n-1,y+1)*n + max(0,x-dx)]) - raw
                let red = min(1, max(0,(shifted-9)/129))
                let shadow = min(1, max(0,(-shifted-12)/148))
                var screen = 0.0
                if n >= 160 {
                    let dot = (wave[(x*2+y)%period] + wave[(2*n+x-2*y)%period])*0.5
                    screen = (min(1,max(0, 0.5+(light-0.5+dot*0.47)*5))-light)*60
                }
                let ink = light*(1-light)*(2*light-1)*167
                let base = 8 + light*232 + ink + screen - shadow*35
                let chroma = 0.75 + 0.17*light
                p[k] = byte(base*1.024 + (Double(p[k])-raw)*chroma + 89*red + 3)
                p[k+1] = byte(base + (Double(p[k+1])-raw)*chroma - 14*red)
                p[k+2] = byte(base*0.965 + (Double(p[k+2])-raw)*chroma - 14*red + 1)
            }
        }
    }

    // El pincel alisa superficies del mismo color sin borrar sus contornos.
    private static func brush(_ input: [UInt8], _ output: inout [UInt8], _ n: Int,
                              step: Int, vertical: Bool) {
        for y in 0..<n {
            if Task.isCancelled { return }
            for x in 0..<n {
                let j = (y*n+x)*4
                let r = Int(input[j]), g = Int(input[j+1]), b = Int(input[j+2])
                var a = r*6, b1 = g*6, c = b*6, sum = 6
                for m in -2...2 where m != 0 {
                    let axis = (vertical ? y : x) + step*m
                    if axis < 0 || axis >= n { continue }
                    let k = j + (vertical ? n : 1)*step*m*4
                    let rr = Int(input[k]), gg = Int(input[k+1]), bb = Int(input[k+2])
                    let distance = abs(rr-r) + abs(gg-g) + abs(bb-b)
                    let weight = (abs(m) == 1 ? 5 : 3) * (170-distance) / 170
                    if weight <= 0 { continue }
                    a += rr*weight
                    b1 += gg*weight
                    c += bb*weight
                    sum += weight
                }
                output[j] = UInt8(a/sum)
                output[j+1] = UInt8(b1/sum)
                output[j+2] = UInt8(c/sum)
            }
        }
    }

    private static func painted(_ p: inout [UInt8], _ n: Int) {
        var layer = p
        for step in (n > 144 ? [1,max(1,n/170)] : [1]) {
            brush(p, &layer, n, step: step, vertical: false)
            brush(layer, &p, n, step: max(1,step-1), vertical: true)
        }
        if Task.isCancelled { return }
        let v = gray(p, n)
        var seed: UInt32 = 7643
        for y in 0..<n {
            if Task.isCancelled { return }
            for x in 0..<n {
                let i = y*n+x, k = i*4
                let h = v[x == 0 ? i : i-1] - v[x+1 == n ? i : i+1]
                let w = v[y == 0 ? i : i-n] - v[y+1 == n ? i : i+n]
                let edge = min(1,max(0,Double(abs(h)+abs(w)-21)/160))
                let ink = edge*0.43
                let raw = Double(v[i]), light = raw/255
                seed = seed &* 1664525 &+ 1013904223
                let grain = n > 144 ? Double(Int32(bitPattern:seed))/2147483648*3.6 : 0
                let shade = ((raw/24).rounded()*24 - raw)*0.61
                let wash = 13 + raw*0.92 + shade + grain + light*(1-light)*25
                let red = wash + (Double(p[k])-raw)*0.99 + 5*light
                let green = wash + (Double(p[k+1])-raw)*0.99 + 6
                let blue = wash + (Double(p[k+2])-raw)*0.97 + 15 - 18*light
                p[k] = byte(red*(1-ink) + ink*19)
                p[k+1] = byte(green*(1-ink) + ink*43)
                p[k+2] = byte(blue*(1-ink) + ink*65)
            }
        }
    }

    // Las facetas de la vidriera se concentran en el perímetro para respetar los rostros.
    private static func panes(_ p: inout [UInt8], _ n: Int) {
        let v = gray(p, n)
        let extent = Double(n)
        let bend = (0..<n).map { i -> Double in
            let t = Double(i)/extent
            return sin(t*17)*0.126 + sin(t*31)*0.04
        }
        for y in 0..<n {
            if Task.isCancelled { return }
            for x in 0..<n {
                let i = y*n+x, k = i*4
                let h = v[x == 0 ? i : i-1] - v[x+1 == n ? i : i+1]
                let w = v[y == 0 ? i : i-n] - v[y+1 == n ? i : i+n]
                let edge = min(1,max(0,Double(abs(h)+abs(w)-26)/155))
                let raw = Double(v[i]), l = raw/255
                let xx = Double(x)/extent - 0.5, yy = Double(y)/extent - 0.5
                let rim = min(1,(xx*xx + yy*yy)*4.7)
                let u = 6.3*xx + 5.4*yy + bend[y], t = 5.8*xx - 6.5*yy + bend[x]
                let a = u - floor(u), b = t - floor(t)
                let seam = min(a, b, 1-a, 1-b)*extent
                let lead = n > 144 ? max(0,1-seam/8.6) : 0
                let glint = n > 144 ? max(0,1-abs(seam-14)/8) : 0
                let ink = 1 - edge*0.38 - rim*(lead*0.43+0.1)
                let gold = glint*rim*22 + 0.27*Double(max(0,h+w-75))*l
                let tone = 16 + l*218 + l*(1-l)*(2*l-1)*83 + (a+b-1)*rim*18
                let chroma = 0.86 + l*(1-l)*0.7
                let low = (1-l)*(1-l), high = l*l*l
                let red = tone + (Double(p[k])-raw)*chroma + 22*low + 23*high + gold
                let green = tone + (Double(p[k+1])-raw)*chroma + 3*low + 7*high + gold*0.77
                let blue = tone + (Double(p[k+2])-raw)*chroma + 25*low - 13*high + gold*0.25
                p[k] = byte(red*ink+27*(1-ink))
                p[k+1] = byte(green*ink+12*(1-ink))
                p[k+2] = byte(blue*ink+39*(1-ink))
            }
        }
    }

    static func render(_ p: inout [UInt8], side n: Int, skin: String) {
        guard n > 0, n <= 1024, p.count == n*n*4 else { return }
        switch skin {
        case "8 bits": lcd(&p,n)
        case "Cyberpunk": poster(&p,n)
        case "Brisa": painted(&p,n)
        case "Linde": panes(&p,n)
        default: break
        }
    }
}
