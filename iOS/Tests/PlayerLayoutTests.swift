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
            CGSize(width:1024,height:1260), CGSize(width:360,height:900),
            CGSize(width:320,height:420), CGSize(width:375,height:630),
            CGSize(width:390,height:684), CGSize(width:402,height:732),
            CGSize(width:570,height:325), CGSize(width:1180,height:610)
        ]
        let skins = PlayerLayout.Edition.allCases
        precondition(skins.count == 11)
        var cases = 0
        for skin in skins {
            for size in devices {
                for large in [false,true] {
                    for speaking in [false,true] {
                        let p = PlayerLayout(skin:skin.rawValue,size:size,largeType:large,speaking:speaking)
                        precondition(p.edition == skin && p.play >= 44 && p.dial >= 44)
                        precondition(p.side > 0 && p.side <= p.total)
                        precondition(p.total+p.inset*2 <= size.width)
                        precondition(!large || (!p.split && !p.overlayTitle))
                        precondition(!p.overlayTitle || (p.edition == .prism && !p.split))
                        if p.split && skin != .wheel {
                            precondition(p.total-p.side-24 >= 260)
                        }
                        if skin == .wheel {
                            precondition(p.side <= (p.compact ? 90 : 124))
                            precondition(p.side <= p.total*0.36)
                        }
                        if skin.fullDial {
                            precondition(p.dial >= 88 || (p.split && p.compact))
                        }
                        if !skin.dedicatedControls {
                            for width: CGFloat in [220,244,268,292,320,349,460,510] {
                                let keys = skin.transport(width:width,height:p.play)
                                precondition(keys.width <= width + 0.001)
                                precondition(keys.key >= 44 && keys.center >= 44 && keys.gap >= 0)
                                if skin.fullDial && width >= 292 {
                                    precondition(keys.center == p.play)
                                }
                            }
                        }
                        if size.width == 393 && !speaking && !large && skin == .cover {
                            precondition(p.artHeight >= 290 && p.previewQueue && !p.split)
                        }
                        if skin == .cover {
                            precondition(p.artHeight <= p.side && p.artHeight > 120)
                            precondition(!p.previewQueue || !large)
                            if speaking {
                                let quiet = PlayerLayout(skin:"Ondia",size:size,largeType:large,speaking:false)
                                precondition(quiet.artHeight == p.artHeight && quiet.previewQueue == p.previewQueue)
                            }
                            if p.split {
                                precondition(p.side + 32 + 252 <= p.total)
                                precondition(p.artHeight + 44 + p.gap <= size.height)
                            } else if !large {
                                let row: CGFloat = p.previewQueue ? 56 + p.gap/2 : 0
                                let content = 44 + p.artHeight + 66 + p.dial + p.play + 44 + 4*p.gap + row + 2*p.inset/3
                                precondition(content <= size.height+1 || p.artHeight <= 129)
                            }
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
        precondition(skins.filter(\.fullDial) == [.cover,.platter,.prism,.postcard,.chapter])
        precondition(skins.filter(\.dedicatedControls) == [.arcade,.wheel])
        func gesture(_ x: CGFloat,_ y: CGFloat,_ scrolling: Bool = false,
                     _ cover: Bool = true,_ prediction: CGFloat = 0) -> SleeveGesture {
            SleeveGesture.resolve(CGSize(width:x,height:y),predictedX:prediction,width:350,
                                  scrolling:scrolling,allowQueue:cover)
        }
        precondition(gesture(2,-65) == .showQueue && gesture(1,63) == .minimize)
        precondition(gesture(2,-65,true) == .none && gesture(1,63,true) == .none)
        precondition(gesture(2,-65,false,false) == .none && gesture(2,-20) == .none)
        precondition(gesture(-92,28) == .next && gesture(90,-33,true) == .previous)
        precondition(gesture(-31,5,false,true,-180) == .next && gesture(20,1,false,true,180) == .none)
        precondition(gesture(60,60) == .none && gesture(0,0) == .none)
        print("OK · \(cases) combinaciones de pantalla, diseño, accesibilidad y voz")
    }
}
