// SPDX-License-Identifier: GPL-3.0-only
import Foundation

@main struct PlayerLayoutTests {
    static func main() {
        let devices: [CGSize] = [
            CGSize(width:320,height:470), CGSize(width:375,height:598),
            CGSize(width:393,height:702), CGSize(width:430,height:787),
            CGSize(width:568,height:236), CGSize(width:628,height:253),
            CGSize(width:756,height:304), CGSize(width:744,height:985),
            CGSize(width:834,height:1112), CGSize(width:1194,height:740),
            CGSize(width:1024,height:1260), CGSize(width:360,height:900)
        ]
        let skins = PlayerLayout.Edition.allCases
        precondition(skins.count == 11)
        var cases = 0
        for skin in skins {
            for size in devices {
                for large in [false,true] {
                    for speaking in [false,true] {
                        let p = PlayerLayout(skin:skin.rawValue,size:size,largeType:large,speaking:speaking)
                        precondition(p.edition == skin && p.play >= 44)
                        precondition(p.side > 0 && p.side <= p.total)
                        precondition(p.total+p.inset*2 <= size.width)
                        precondition(!large || (!p.split && !p.overlayTitle))
                        precondition(!p.overlayTitle || (p.edition == .prism && !p.split))
                        if p.split && skin != .wheel {
                            precondition(p.total-p.side-24 >= 260)
                        }
                        if skin == .wheel {
                            precondition(p.side == (p.compact ? 82 : 102))
                        }
                        if size.width == 393 && !speaking && !large && skin == .cover {
                            precondition(p.side > 320 && !p.split)
                        }
                        if speaking {
                            let silent = PlayerLayout(skin:skin.rawValue,size:size,largeType:large,speaking:false)
                            precondition(p.side <= silent.side)
                        }
                        cases += 1
                    }
                }
            }
        }
        let unknown = PlayerLayout(skin:"Otro",size:devices[0],largeType:false,speaking:false)
        precondition(unknown.edition == .cover)
        print("OK · \(cases) combinaciones de pantalla, diseño, accesibilidad y voz")
    }
}
