// SPDX-License-Identifier: GPL-3.0-only
import Foundation
import Combine
import StoreKit

@main @MainActor
struct AdapterTests {
    private static let store = StoreSandbox.shared
    private static let action = PurchaseAction()
    private static let a = Product("es.ivsu.ondia.tip.one",1,"1,00 €")
    private static let b = Product("es.ivsu.ondia.tip.two",2,"2,00 €")
    private static let bad = Product("unknown",3,"3,00 €")
    private static var checks = 0

    static func check(_ condition: Bool, _ why: String, _ line: UInt = #line) {
        checks += 1
        guard condition else { fatalError("Línea \(line) · \(why)") }
    }
    static func wait(_ why: String, until: () -> Bool) async {
        for _ in 0..<600 {
            if until() { checks += 1; return }
            try? await Task.sleep(nanoseconds:1_000_000)
        }
        fatalError("Sin respuesta · \(why)")
    }

    static func main() async throws {
        let suite = "ondia-storekit-double-" + UUID().uuidString
        let defaults = UserDefaults(suiteName:suite)!
        defer { defaults.removePersistentDomain(forName:suite) }

        let file = try Data(contentsOf:URL(fileURLWithPath:CommandLine.arguments[1]))
        let fixture = try JSONSerialization.jsonObject(with:file) as! [String:Any]
        let products = fixture["products"] as! [[String:Any]]
        check(products.compactMap { $0["productID"] as? String } == TipStore.identifiers, "Ids del catálogo local")
        check(products.allSatisfy { ($0["type"] as? String) == "Consumable" }, "Tipo del catálogo local")
        check(products.allSatisfy { entry in
            guard let variants = entry["localizations"] as? [[String:String]],
                  let es = variants.first(where: { $0["locale"] == "es_ES" }),
                  let title = es["displayName"], let description = es["description"] else { return false }
            return (1...30).contains(title.count) && (1...55).contains(description.count)
        }, "Nombre y descripción de las propinas para la tienda española")
        check(products.compactMap { $0["displayPrice"] as? String }.compactMap { Decimal(string:$0,locale:Locale(identifier:"en_US_POSIX")) } == [a.price,b.price], "Precios del catálogo local")
        let manual = TipStore(defaults:defaults)
        check(!manual.bannerHidden && manual.products.isEmpty && manual.status == .idle && manual.catalog == .idle,"Sin carga al inicio")
        manual.hideBanner(); manual.hideBanner()
        check(manual.bannerHidden && TipStore(defaults:defaults).bannerHidden,"Ocultar se conserva al relanzar")
        check(store.snapshot.purchases.isEmpty && store.snapshot.requests.isEmpty,"No hay pago al ocultar")
        defaults.removePersistentDomain(forName:suite)

        let tip = TipStore(defaults:defaults)
        await tip.buy(a,using:action)
        check(store.snapshot.purchases.isEmpty,"No comprar sin catálogo")
        store.with { $0.canPay = false }
        await tip.open()
        check(tip.catalog == .restricted && tip.products.isEmpty && store.snapshot.requests.isEmpty,"Pagos restringidos")
        store.with { $0.canPay = true; $0.catalog = .failure(.unknown) }
        await tip.load()
        check(tip.catalog == .unavailable && tip.products.isEmpty,"Error de red")
        store.with { $0.catalog = .success([]) }
        await tip.load()
        check(tip.catalog == .unavailable,"Sin ofertas")
        store.with { $0.catalog = .success([bad,Product(a.id,0,"0 €"),Product(b.id,2,b.displayPrice,.nonConsumable)]) }
        await tip.load()
        check(tip.catalog == .unavailable && tip.products.isEmpty,"Ignorar no consumibles, gratuitos y ajenos")
        store.with { $0.catalog = .success([b,b]) }
        await tip.load()
        check(tip.catalog == .ready && tip.products == [b],"Catálogo parcial y repetido")
        store.with { $0.catalog = .success([a]); $0.catalogDelay = 60_000_000 }
        let count = store.snapshot.requests.count
        let stale = Task { await tip.load() }
        await wait("Petición antigua") { store.snapshot.requests.count == count + 1 }
        check(tip.catalog == .loading && tip.products.isEmpty,"No se conserva un precio desactualizado al recargar")
        store.with { $0.catalog = .success([b,a]); $0.catalogDelay = 0 }
        await tip.load()
        await stale.value
        check(tip.catalog == .ready && tip.products == [a,b],"Orden estable y la última consulta prevalece")
        check(store.snapshot.requests.allSatisfy { $0 == Set([a.id,b.id]) },"Solo ids propios")
        await tip.buy(bad,using:action)
        await tip.buy(Product(a.id,2,a.displayPrice),using:action)
        await tip.buy(Product(b.id,2,"2.00 USD"),using:action)
        check(store.snapshot.purchases.isEmpty,"Sin compras de ids o precios no vigentes")
        store.with { $0.canPay = false }
        await tip.buy(a,using:action)
        check(tip.catalog == .restricted && tip.products.isEmpty && store.snapshot.purchases.isEmpty,"Control parental cambiado durante la pantalla")
        store.with { $0.canPay = true }
        await tip.load()

        store.with { $0.purchase = .success(.userCancelled); $0.purchaseDelay = 55_000_000 }
        let attempt = Task { await tip.buy(a,using:action) }
        await wait("Pago pendiente") { store.snapshot.purchases.count == 1 }
        check(tip.status == .paying(a.id),"Identificar el pago en curso")
        await tip.buy(a,using:action)
        await tip.buy(b,using:action)
        tip.resetMessage()
        let countLoad = store.snapshot.requests.count
        await tip.open()
        check(store.snapshot.purchases == [a.id] && store.snapshot.requests.count == countLoad && tip.status == .paying(a.id),"Bloquear doble toque y recarga mientras se paga")
        await attempt.value
        check(tip.status == .idle && !tip.bannerHidden,"Cancelación sin cambios")
        store.with { $0.purchase = .failure(.unknown); $0.purchaseDelay = 0 }
        await tip.buy(a,using:action)
        check(tip.status == .failed && !tip.bannerHidden,"Fallo de compra sin ocultar")
        await tip.open()
        check(tip.status == .idle,"Relanzar tras error")
        let rejects: [VerificationResult<Transaction>] = [
            .unverified(Transaction(10,a.id),.invalidSignature),.verified(Transaction(11,bad.id)),
            .verified(Transaction(12,b.id)),.verified(Transaction(13,a.id,type:.nonConsumable))
        ]
        for rejection in rejects {
            store.with { $0.purchase = .success(.success(rejection)) }
            await tip.buy(a,using:action)
            check(tip.status == .unverified && !tip.bannerHidden && store.snapshot.finished.isEmpty,"Sin entrega al recibir un pago inválido")
            tip.resetMessage()
        }
        store.with { $0.purchase = .success(.success(.verified(Transaction(14,a.id,revoked:true)))) }
        await tip.buy(a,using:action)
        check(tip.status == .failed && !tip.bannerHidden && store.snapshot.finished == [14],"No agradecer pagos revocados")
        await tip.open()
        store.with { $0.purchase = .success(.success(.verified(Transaction(15,b.id)))) }
        await tip.buy(b,using:action)
        check(tip.status == .thanks && tip.bannerHidden && store.snapshot.finished == [14,15],"Propina verificada y finalizada")
        check(TipStore(defaults:defaults).bannerHidden,"Persistir el cierre de banner al comprar")
        await tip.open()
        store.with { $0.purchase = .success(.success(.verified(Transaction(16,b.id)))) }
        await tip.buy(b,using:action)
        check(tip.status == .thanks && store.snapshot.finished == [14,15,16],"Consumible repetible con transacción distinta")
        defaults.removePersistentDomain(forName:suite)

        store.reset()
        let waiting = TipStore(defaults:defaults)
        store.with {
            $0.unfinished = [.unverified(Transaction(50,a.id),.invalidSignature),.verified(Transaction(51,bad.id)),.verified(Transaction(52,a.id,type:.autoRenewable)),.verified(Transaction(53,b.id,revoked:true))]
            $0.catalog = .success([a,b])
            $0.purchase = .success(.pending)
        }
        waiting.listen()
        waiting.listen()
        await wait("Observador único y pendientes") { store.transactions.count == 1 && store.snapshot.finished == [53] }
        check(store.snapshot.replays == 1 && !waiting.bannerHidden && waiting.status == .idle && store.snapshot.requests.isEmpty,"No pedir catálogo desde el observador")
        await waiting.open()
        await waiting.buy(a,using:action)
        check(waiting.status == .pending(a.id) && !waiting.bannerHidden,"Aprobación familiar sin entrega")
        waiting.resetMessage()
        waiting.acknowledgeResolvedRequest(b.id)
        check(waiting.status == .pending(a.id) && waiting.pendingPrice == a.displayPrice,"Un cierre genérico no elimina la solicitud familiar")
        let relaunch = TipStore(defaults:defaults)
        await relaunch.open()
        await relaunch.buy(b,using:action)
        check(relaunch.status == .pending(a.id) && relaunch.pendingPrice == a.displayPrice,"Conservar el aviso y el importe tras reiniciar")
        await waiting.buy(b,using:action)
        check(store.snapshot.purchases == [a.id],"Evitar duplicar mientras espera")
        store.transactions.send(.unverified(Transaction(54,a.id),.invalidSignature))
        store.transactions.send(.verified(Transaction(55,bad.id)))
        store.transactions.send(.verified(Transaction(56,a.id,type:.nonConsumable)))
        store.transactions.send(.verified(Transaction(57,a.id,revoked:true)))
        await wait("Rechazar operaciones ajenas") { store.snapshot.finished == [53,57] }
        check(!waiting.bannerHidden && waiting.status == .pending(a.id),"Operaciones inválidas no resuelven la pendiente")
        store.transactions.send(.verified(Transaction(58,a.id)))
        store.transactions.send(.verified(Transaction(58,a.id)))
        store.transactions.send(.verified(Transaction(59,b.id)))
        await wait("Aprobación asíncrona y repetición deduplicada") { store.snapshot.finished == [53,57,58,59] }
        check(waiting.bannerHidden && waiting.status == .thanks,"Aprobación posterior")
        check(TipStore(defaults:defaults).status == .idle && waiting.pendingPrice == nil,"La aprobación elimina el aviso persistido")
        waiting.acknowledgeResolvedRequest(a.id)
        check(waiting.status == .thanks,"Una confirmación tardía no borra el agradecimiento")
        await waiting.open()
        store.with { $0.purchase = .success(.success(.verified(Transaction(60,b.id)))); $0.purchaseDelay = 50_000_000 }
        let simultaneous = Task { await waiting.buy(b,using:action) }
        await wait("Pago y actualización simultáneos") { waiting.status == .paying(b.id) }
        store.transactions.send(.verified(Transaction(60,b.id)))
        await simultaneous.value
        check(store.snapshot.finished.filter { $0 == 60 }.count == 1 && waiting.status == .thanks,"Finalizar una sola vez cuando compra y actualizaciones coinciden")
        await waiting.open()
        store.with { $0.purchase = .success(.pending) }
        let secondAttempt = Task { await waiting.buy(a,using:action) }
        await wait("Comprar mientras llega una aprobación de otro importe") { waiting.status == .paying(a.id) }
        store.transactions.send(.verified(Transaction(62,b.id)))
        await secondAttempt.value
        await wait("Abono anterior finalizado") { store.snapshot.finished.last == 62 }
        check(waiting.status == .pending(a.id),"La otra propina no oculta un pago pendiente")
        store.transactions.send(.verified(Transaction(63,b.id)))
        await wait("Propina aprobada por separado") { store.snapshot.finished.last == 63 }
        check(waiting.status == .pending(a.id),"Se conserva la espera después de la compra")
        check(TipStore(defaults:defaults).status == .pending(a.id),"Otro importe no elimina el aviso persistido")
        store.transactions.send(.verified(Transaction(64,a.id)))
        await wait("Llega la aprobación esperada") { waiting.status == .thanks && store.snapshot.finished.last == 64 }
        defaults.removePersistentDomain(forName:suite)

        let reopened = TipStore(defaults:defaults)
        store.with { $0.unfinished = [.verified(Transaction(61,a.id)),.verified(Transaction(61,a.id))] }
        reopened.listen()
        await wait("Recuperar tras cierre") { store.snapshot.finished.last == 61 }
        check(reopened.bannerHidden && reopened.status == .thanks && store.snapshot.finished.filter { $0 == 61 }.count == 1,"Recuperación sin apertura manual ni duplicados")
        defaults.removePersistentDomain(forName:suite)
        let declined = TipStore(defaults:defaults)
        await declined.open()
        await declined.buy(b,using:action)
        check(declined.status == .pending(b.id),"Solicitud antes de la denegación")
        let prior = store.snapshot.purchases
        declined.hideBanner()
        check(TipStore(defaults:defaults).status == .pending(b.id) && declined.bannerHidden,"La opción gratis sigue disponible durante la espera")
        declined.acknowledgeResolvedRequest(b.id)
        check(declined.status == .idle && TipStore(defaults:defaults).status == .idle && store.snapshot.purchases == prior,"Retirar el aviso expresamente tras denegación sin iniciar otra compra")
        print("OK · \(checks) comprobaciones sobre TipStore, catálogo local, compra, autorización tardía y recuperación")
    }
}
