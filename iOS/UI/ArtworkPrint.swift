// SPDX-License-Identifier: GPL-3.0-only
import Foundation

/// La imprenta de Android (press.js) adaptada a un búfer RGBA cuadrado.
/// Nunca se modifica el archivo de la biblioteca ni el canal alfa.
enum ArtworkPrint {
    private static let screen = [0x151333,0x282057,0x474191,0x6666bc,0xc6b6ff,0xfef5dc,0x9e91b4,
        0x7d2c68,0xbf3866,0xf6596b,0xff85a8,0xffc7b1,0x904537,0xe37542,0xffad48,
        0xffdd66,0x12507b,0x248aba,0x66daf6,0x205d60,0x1ba287,0x71edc6,0x89ae54,0xc4e676]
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

    private static func arcade(_ p: inout [UInt8], _ n: Int) {
        for y in 0..<n {
            for x in 0..<n {
                let k = 4*(y*n+x)
                let offset = threshold[(x & 3) + 4*(y & 3)]*2 - 15
                let r = Int(p[k])+offset, g = Int(p[k+1])+offset, b = Int(p[k+2])+offset
                var score = Int.max, color = 0
                for c in screen {
                    let a = r-(c >> 16), d = g-((c >> 8) & 255), z = b-(c & 255)
                    let v = a*a*2+d*d*3+z*z
                    if v < score { score = v; color = c }
                }
                p[k] = UInt8(color >> 16)
                p[k+1] = UInt8((color >> 8) & 255)
                p[k+2] = UInt8(color & 255)
            }
        }
    }

    private static func engrave(_ p: inout [UInt8], _ n: Int, cyber: Bool) {
        let v = gray(p,n)
        let (floor,scale) = levels(v)
        let dx = max(1,n/128)
        for y in 0..<n {
            for x in 0..<n {
                let i = y*n+x, k = 4*i
                let l = min(1.0,max(0.0,(Double(v[i])-floor)*scale))
                if cyber {
                    let edge = Double(max(0,v[x >= dx ? i-dx : i]-v[i]))
                    let shade = n>144 && y%5 == 0 ? 0.73 : 1.0
                    p[k] = byte((9+l*l*l*217+edge*0.94)*shade)
                    p[k+1] = byte((14+l*270)*shade)
                    p[k+2] = byte((16+l*323-l*l*l*174)*shade)
                } else {
                    let edge = abs(v[x>0 ? i-1 : i]-v[i])+abs(v[y>0 ? i-n : i]-v[i])
                    let ink = n>144 && ((x+y)%7 == 0 || (l<0.47 && (n+x-y)%6 == 1)) ? 0.16 : 0
                    let tone = max(0,l-ink*(1-l*l)-min(1,max(0,Double(edge-22)/220)))
                    p[k] = byte(10+241*tone+Double(Int(p[k])-v[i])*0.27)
                    p[k+1] = byte(35+195*tone+Double(Int(p[k+1])-v[i])*0.27)
                    p[k+2] = byte(35+117*tone+Double(Int(p[k+2])-v[i])*0.27)
                }
            }
        }
    }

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
    static func render(_ p: inout [UInt8], side n: Int, skin: String) {
        guard n > 0, n <= 1024, p.count == n*n*4 else { return }
        switch skin {
        case "8 bits": arcade(&p,n)
        case "Cyberpunk": engrave(&p,n,cyber:true)
        case "Brisa": painted(&p,n)
        case "Linde": engrave(&p,n,cyber:false)
        default: break
        }
    }
}
