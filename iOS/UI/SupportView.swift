// SPDX-License-Identifier: GPL-3.0-only
import SwiftUI
import StoreKit

/// El asa y los surcos comparten el mismo trazo en la franja y en la carta.
private struct CoffeeMark: View {
    @Environment(\.skin) private var skin
    var body: some View {
        Canvas { c, size in
            let d = min(size.width,size.height)
            c.scaleBy(x:d/44,y:d/44)
            var handle = Path()
            handle.move(to:CGPoint(x:30,y:12))
            handle.addLine(to:CGPoint(x:39,y:6))
            c.stroke(handle,with:.color(skin.accent),style:StrokeStyle(lineWidth:6,lineCap:.round))
            let disc = CGRect(x:2,y:4,width:38,height:38)
            c.fill(Path(ellipseIn:disc),with:.color(skin.ink))
            for n in [2.8,5.6,8.4] {
                c.stroke(Path(ellipseIn:disc.insetBy(dx:n,dy:n)),with:.color(skin.paper.opacity(0.52)),lineWidth:0.8)
            }
            c.fill(Path(ellipseIn:disc.insetBy(dx:11,dy:11)),with:.color(skin.accent))
            c.fill(Path(ellipseIn:disc.insetBy(dx:17,dy:17)),with:.color(skin.paper))
        }.aspectRatio(1,contentMode:.fit).accessibilityHidden(true)
    }
}

/// Solo en la cabecera desplazable de Temas. El cierre es un botón independiente.
struct CoffeeBanner: View {
    @EnvironmentObject private var tips: TipStore
    @Environment(\.skin) private var skin
    let open: () -> Void

    var body: some View {
        if !tips.bannerHidden {
            HStack(spacing:0) {
                Button(action:open) {
                    HStack(spacing:10) {
                        CoffeeMark().frame(width:33,height:33)
                        VStack(alignment:.leading,spacing:1) {
                            Text("Café 33 RPM")
                                .font(skin.heading(skin.name == "8 bits" ? 11 : 17))
                                .foregroundStyle(skin.ink)
                            Text("Propinas para Ondia").font(.caption).foregroundStyle(skin.muted)
                        }.fixedSize(horizontal:false,vertical:true)
                        Spacer(minLength:0)
                        Image(systemName:"chevron.right").font(.caption).foregroundStyle(skin.muted)
                    }
                    .padding(.leading,11).padding(.trailing,8).padding(.vertical,5)
                    .frame(maxWidth:.infinity,minHeight:50,alignment:.leading).contentShape(Rectangle())
                }
                .accessibilityLabel("Apoyar a Ondia")
                .accessibilityHint("Ver las propinas o quitar el banner gratis.")
                .accessibilityIdentifier("support.banner")
                Divider().frame(height:23)
                Button { tips.hideBanner() } label: {
                    Image(systemName:"xmark").font(.subheadline.weight(.medium))
                        .frame(width:44,height:48).foregroundStyle(skin.muted).contentShape(Rectangle())
                }
                .accessibilityLabel("Quitar el banner gratis")
                .accessibilityIdentifier("support.dismiss")
            }
            .buttonStyle(.plain)
            .background(skin.accent.opacity(skin.dark ? 0.075 : 0.06),
                        in:RoundedRectangle(cornerRadius:min(13,skin.radius)))
        }
    }
}

struct SupportView: View {
    @EnvironmentObject private var tips: TipStore
    @Environment(\.skin) private var skin
    @Environment(\.dismiss) private var dismiss
    @Environment(\.purchase) private var purchase
    @State private var checkingRequest = false

    var body: some View {
        ScrollView {
            VStack(alignment:.leading,spacing:16) {
                HStack(spacing:14) {
                    CoffeeMark().frame(width:50,height:50)
                    VStack(alignment:.leading,spacing:3) {
                        Text("Café 33 RPM").font(skin.heading(skin.name == "8 bits" ? 17 : 28))
                        Text("Tu propina ayuda a desarrollar Ondia. Todas las funciones siguen siendo gratuitas.")
                            .font(.subheadline).foregroundStyle(skin.muted)
                    }
                }
                if !tips.bannerHidden {
                    Button {
                        tips.hideBanner()
                        dismiss()
                    } label: {
                        Label("Quitar el banner gratis",systemImage:"xmark")
                            .font(.body.weight(.semibold))
                            .frame(maxWidth:.infinity,minHeight:40)
                    }.glassAction().accessibilityIdentifier("support.hide")
                }
                bodyForStatus
            }.padding(.horizontal,20).padding(.vertical,16)
                .foregroundStyle(skin.ink)
                .frame(maxWidth:510,alignment:.leading).frame(maxWidth:.infinity)
        }
        .scrollBounceBehavior(.basedOnSize)
        .ondiaScreen()
        .navigationTitle("Apoyar a Ondia").navigationBarTitleDisplayMode(.inline)
        .task { await tips.open() }
    }

    @ViewBuilder private var bodyForStatus: some View {
        switch tips.status {
        case .thanks:
            Label("Gracias por apoyar a Ondia.",systemImage:"heart.fill")
                .foregroundStyle(skin.accent).font(.headline)
                .accessibilityIdentifier("support.thanks")
            Text("El banner ya está oculto. Disfruta de la música.").font(.subheadline)
        case .pending(let id):
            VStack(alignment:.leading,spacing:10) {
                let amount = tips.pendingPrice.map { " · " + $0 } ?? ""
                Text("Solicitud pendiente\(amount)").font(.headline)
                Text("Puedes cerrar esta pantalla. Si se aprueba la propina, Ondia recibirá la confirmación de Apple.")
                    .font(.subheadline).fixedSize(horizontal:false,vertical:true)
                Button("Ya se resolvió la solicitud") { checkingRequest = true }
                    .glassAction()
                    .alert("¿Has comprobado la solicitud en Apple?",isPresented:$checkingRequest) {
                        Button("Mantener el aviso",role:.cancel) {}
                        Button("Retirar el aviso") { tips.acknowledgeResolvedRequest(id) }
                    } message: {
                        Text("Retirar el aviso no cancela la solicitud. Si sigue pendiente y pides otra propina, podrían cobrarse las dos.")
                    }
            }
        case .unverified:
            notice("Ondia no ha podido verificar la propina. Comprueba el historial de compras de tu cuenta de Apple antes de volver a intentarlo.")
        case .failed:
            notice("No se pudo completar la operación. Puedes comprobar tus compras en el App Store.")
        case .idle, .paying:
            choices
        }
    }

    private func notice(_ message: String) -> some View {
        VStack(alignment:.leading,spacing:10) {
            Text(message).font(.subheadline).fixedSize(horizontal:false,vertical:true)
            Button("Volver a las opciones") { tips.resetMessage() }.glassAction()
        }
    }

    @ViewBuilder private var choices: some View {
        switch tips.catalog {
        case .idle, .loading:
            ProgressView("Consultando el App Store…").frame(maxWidth:.infinity,minHeight:55)
        case .restricted:
            Text("Las compras integradas están desactivadas en este dispositivo.").font(.subheadline)
        case .unavailable:
            VStack(alignment:.leading,spacing:8) {
                Text("Las propinas no están disponibles en el App Store en este momento.").font(.subheadline)
                reload
            }
        case .ready:
            VStack(alignment:.leading,spacing:5) {
                Text("Propina voluntaria · Pago único").font(.subheadline.weight(.semibold))
                ForEach(tips.products,id:\.id) { product in
                    row(product)
                }
                if tips.products.count < TipStore.identifiers.count { reload }
                Text("El App Store te pedirá confirmación. Sin suscripción.").font(.footnote).foregroundStyle(skin.muted)
            }
        }
    }

    private var reload: some View {
        Button("Volver a consultar") { Task { await tips.load() } }.glassAction().disabled(tips.status != .idle)
    }

    private func row(_ product: Product) -> some View {
        let title = product.id == TipStore.identifiers[0] ? "Un café" : "Dos cafés"
        return Button {
            Task { await tips.buy(product, using:purchase) }
        } label: {
            HStack(spacing:12) {
                Text(title).font(.body.weight(.medium)).fixedSize(horizontal:false,vertical:true)
                Spacer(minLength:2)
                if tips.status == .paying(product.id) { ProgressView() }
                Text(product.displayPrice).monospacedDigit().font(.body.bold()).foregroundStyle(skin.accent)
                    .layoutPriority(1)
            }.padding(.horizontal,10).frame(maxWidth:.infinity,minHeight:48).contentShape(Rectangle())
        }
        .glassAction()
        .disabled(tips.status != .idle)
        .accessibilityLabel("Dar una propina de \(product.displayPrice) a Ondia")
        .accessibilityIdentifier(product.id)
    }
}
