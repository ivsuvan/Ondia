// SPDX-License-Identifier: GPL-3.0-only
// swiftc -O UI/ArtworkPrint.swift Tests/ArtworkPrintTests.swift -o /tmp/ondia-print && /tmp/ondia-print
import Foundation

@main
struct ArtworkPrintTests {
    private static let lcd: Set<Int> = [0x151333,0x282057,0x474191,0x6666bc,0xc6b6ff,0xfef5dc,0x9e91b4,
        0x7d2c68,0xbf3866,0xf6596b,0xff85a8,0xffc7b1,0x904537,0xe37542,0xffad48,
        0xffdd66,0x12507b,0x248aba,0x66daf6,0x205d60,0x1ba287,0x71edc6,0x89ae54,0xc4e676]

    static func main() {
        let filters = ["8 bits","Brisa","Cyberpunk","Linde"]
        for small in [true,false] {
            for skin in filters + ["Ondia"] {
                let n = ArtworkPrint.resolution(for:skin,thumbnail:small)
                precondition(n > 0 && n <= 1024)
                var sample = [UInt8](repeating:255,count:n*n*4)
                for i in 0..<(n*n) {
                    sample[i*4] = UInt8((i*3)%256)
                    sample[i*4+1] = UInt8((i*11)%256)
                    sample[i*4+2] = UInt8((i*19)%256)
                    sample[i*4+3] = UInt8(i%256)
                }
                let original = sample
                var check = sample
                ArtworkPrint.render(&sample,side:n,skin:skin)
                ArtworkPrint.render(&check,side:n,skin:skin)
                precondition(sample == check)
                precondition((original == sample) == (skin == "Ondia"))
                var colors = Set<Int>()
                for j in stride(from:0,to:sample.count,by:4) {
                    precondition(sample[j+3] == original[j+3])
                    if skin == "8 bits" {
                        let color = (Int(sample[j]) << 16) | (Int(sample[j+1]) << 8) | Int(sample[j+2])
                        colors.insert(color)
                    }
                }
                if skin == "8 bits" { precondition(colors.isSubset(of:lcd) && colors.count >= 12) }
            }
        }
        for skin in filters {
            var invalid = [UInt8](repeating:234,count:27)
            let original = invalid
            for n in [Int.max, -1, 0, 3] {
                ArtworkPrint.render(&invalid,side:n,skin:skin)
                precondition(invalid == original)
            }
            for level in [UInt8(0),255] {
                var pixel: [UInt8] = [level,level,level,241]
                ArtworkPrint.render(&pixel,side:1,skin:skin)
                precondition(pixel.count == 4 && pixel.last == 241)
            }
        }
        print("OK · Impresión de portadas y miniaturas, 24 tintas, transparencia y entradas dañadas")
    }
}
