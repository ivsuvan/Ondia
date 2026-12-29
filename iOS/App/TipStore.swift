// SPDX-License-Identifier: GPL-3.0-only
import Combine
import Foundation
import StoreKit
#if canImport(SwiftUI)
import SwiftUI
#endif

/// La decisión de cerrar el banner es local e independiente del historial de compras.
@MainActor final class TipStore: ObservableObject {
    static let shared = TipStore()
    static let identifiers = ["es.ivsu.ondia.tip.one", "es.ivsu.ondia.tip.two"]
    private static let hiddenKey = "ondia.support.banner.hidden"
    private static let pendingKey = "ondia.support.pending"
    enum Catalog: Equatable { case idle, loading, ready, unavailable, restricted }
    enum Status: Equatable { case idle, paying(String), pending(String), thanks, failed, unverified }

    @Published private(set) var bannerHidden: Bool
    @Published private(set) var products: [Product] = []
    @Published private(set) var catalog: Catalog = .idle
    @Published private(set) var status: Status = .idle
    private(set) var pendingPrice: String?
    private let defaults: UserDefaults
    private var observer: Task<Void, Never>?
    private var loadID = UUID()
    private var delivered = Set<UInt64>()
    private var purchaseInFlight = false

    init(defaults: UserDefaults = .standard) {
        self.defaults = defaults
        bannerHidden = defaults.bool(forKey: Self.hiddenKey)
        if let value = defaults.dictionary(forKey: Self.pendingKey),
           let id = value["id"] as? String, Self.identifiers.contains(id) {
            pendingPrice = value["price"] as? String
            status = .pending(id)
        }
    }

    func hideBanner() {
        guard !bannerHidden else { return }
        defaults.set(true, forKey: Self.hiddenKey)
        bannerHidden = true
    }

    /// Una sola escucha por proceso, incluso si hay dos ventanas de iPad abiertas.
    /// No hay sondeos, ni se solicita el catálogo hasta que alguien entra en la pantalla.
    func listen() {
        guard observer == nil else { return }
        observer = Task { [weak self] in
            for await result in StoreKit.Transaction.updates {
                guard let self, !Task.isCancelled else { break }
                await self.receive(result)
            }
        }
        Task { [weak self] in
            for await result in StoreKit.Transaction.unfinished {
                guard let self, !Task.isCancelled else { break }
                await self.receive(result)
            }
        }
    }

    func open() async {
        if !purchaseInFlight && (status == .thanks || status == .failed) { status = .idle }
        await load()
    }

    func load() async {
        guard !purchaseInFlight else { return }
        let request = UUID()
        loadID = request
        products = []
        guard AppStore.canMakePayments else { catalog = .restricted; return }
        catalog = .loading
        do {
            let response = try await Product.products(for: Self.identifiers)
            guard request == loadID else { return }
            products = Self.identifiers.compactMap { id in
                response.first { $0.id == id && $0.type == .consumable && $0.price > 0 }
            }
            catalog = products.isEmpty ? .unavailable : .ready
        } catch {
            if request == loadID { catalog = .unavailable }
        }
    }

    func buy(_ product: Product, using purchase: PurchaseAction) async {
        guard !purchaseInFlight, status == .idle, catalog == .ready,
              let current = products.first(where: { $0.id == product.id }),
              current.displayPrice == product.displayPrice, current.price == product.price else { return }
        guard AppStore.canMakePayments else { products = []; catalog = .restricted; return }
        purchaseInFlight = true
        status = .paying(current.id)
        defer { purchaseInFlight = false }
        do {
            switch try await purchase(current) {
            case .success(let result):
                await receive(result, expected: current.id)
            case .userCancelled:
                if case .paying = status { status = .idle }
            case .pending:
                if case .paying = status {
                    defaults.set(["id":current.id,"price":current.displayPrice], forKey:Self.pendingKey)
                    pendingPrice = current.displayPrice
                    status = .pending(current.id)
                }
            @unknown default:
                if case .paying = status { status = .failed }
            }
        } catch {
            if case .paying = status { status = .failed }
        }
    }

    /// La aprobación familiar puede llegar con la pantalla cerrada o al siguiente inicio.
    private func receive(_ result: VerificationResult<StoreKit.Transaction>, expected: String? = nil) async {
        guard case .verified(let transaction) = result else {
            if expected != nil && status != .thanks { status = .unverified }
            return
        }
        let id = transaction.productID
        guard Self.identifiers.contains(id), transaction.productType == .consumable,
              expected == nil || id == expected else {
            if expected != nil && status != .thanks { status = .unverified }
            return
        }
        guard transaction.revocationDate == nil else {
            if expected != nil { status = .failed }
            await transaction.finish()
            return
        }
        guard delivered.insert(transaction.id).inserted else {
            if expected != nil { status = .thanks }
            return
        }
        if status == .pending(id) { forgetPendingNotice() }
        hideBanner()
        // Una transacción anterior puede resolverse mientras se consulta otra propina.
        // Siempre se reconoce la entrega, sin ocultar una autorización distinta.
        switch status {
        case .paying(let active), .pending(let active):
            if active == id { status = .thanks }
        default:
            status = .thanks
        }
        await transaction.finish()
    }

    func resetMessage() {
        guard !purchaseInFlight else { return }
        guard status == .unverified || status == .failed else { return }
        status = .idle
    }

    private func forgetPendingNotice() {
        defaults.removeObject(forKey:Self.pendingKey)
        pendingPrice = nil
    }

    // Apple no envía una transacción si la familia rechaza la solicitud.
    // Esta acción solo retira el aviso local, nunca compra ni cancela en Apple.
    func acknowledgeResolvedRequest(_ id: String) {
        guard !purchaseInFlight, status == .pending(id) else { return }
        forgetPendingNotice()
        status = .idle
    }
}
