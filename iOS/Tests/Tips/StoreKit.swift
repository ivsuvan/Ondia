// SPDX-License-Identifier: GPL-3.0-only
import Foundation

// Test-only adapter for Linux. No Apple account, no network and no payment methods.
public enum AppStore {
    public static var canMakePayments: Bool { StoreSandbox.shared.with { $0.canPay } }
}

public enum VerificationResult<SignedType: Sendable>: Sendable {
    public enum VerificationError: Error, Sendable { case invalidSignature }
    case verified(SignedType)
    case unverified(SignedType, VerificationError)
}

public enum StoreKitError: Error, Sendable {
    case unknown
    case userCancelled
    case notAvailableInStorefront
}

public struct Product: Sendable, Identifiable, Hashable {
    public let id: String
    public let type: ProductType
    public let displayPrice: String
    public let price: Decimal
    public let displayName: String
    public struct ProductType: Hashable, Sendable {
        private var token: String
        public static let consumable = Self(token:"Consumable")
        public static let nonConsumable = Self(token:"NonConsumable")
        public static let autoRenewable = Self(token:"AutoRenewable")
        public static let nonRenewable = Self(token:"NonRenewable")
    }
    public enum PurchaseResult: Sendable {
        case success(VerificationResult<Transaction>)
        case pending
        case userCancelled
    }
    public struct PurchaseOption: Hashable, Sendable {}
    public init(_ id: String, _ price: Decimal, _ displayPrice: String, _ type: ProductType = .consumable, name: String = "") {
        self.id = id
        self.price = price
        self.displayPrice = displayPrice
        self.type = type
        displayName = name
    }
    public static func products<Identifiers>(for identifiers: Identifiers) async throws -> [Product]
        where Identifiers: Collection, Identifiers.Element == String {
        let ids = Set(identifiers)
        let (delay,result) = StoreSandbox.shared.with { state in
            state.requests.append(ids)
            return (state.catalogDelay,state.catalog)
        }
        if delay > 0 { try await Task.sleep(nanoseconds:delay) }
        return try result.get().filter { ids.contains($0.id) }
    }
}

@MainActor @preconcurrency public struct PurchaseAction {
    public init() {}
    public func callAsFunction(_ product: Product, options: Set<Product.PurchaseOption> = []) async throws -> Product.PurchaseResult {
        let (delay, result) = StoreSandbox.shared.with { state in
            state.purchases.append(product.id)
            return (state.purchaseDelay,state.purchase)
        }
        if delay > 0 { try await Task.sleep(nanoseconds:delay) }
        return try result.get()
    }
}

public struct Transaction: Sendable, Identifiable {
    public let id: UInt64
    public let productID: String
    public let revocationDate: Date?
    public let productType: Product.ProductType
    public init(_ id: UInt64, _ productID: String, revoked: Bool = false, type: Product.ProductType = .consumable) {
        self.id = id
        self.productID = productID
        revocationDate = revoked ? Date() : nil
        productType = type
    }
    public typealias Transactions = AsyncStream<VerificationResult<Self>>
    public static var unfinished: Transactions {
        let snapshot = StoreSandbox.shared.with { state in
            state.replays += 1
            return state.unfinished
        }
        return Transactions { continuation in
            for event in snapshot { continuation.yield(event) }
            continuation.finish()
        }
    }
    public static var updates: Transactions { StoreSandbox.shared.transactions.stream() }
    public func finish() async {
        let delay = StoreSandbox.shared.with { $0.finishDelay }
        if delay > 0 { try? await Task.sleep(nanoseconds:delay) }
        StoreSandbox.shared.with { state in
            state.finished.append(id)
            state.unfinished.removeAll { event in
                switch event {
                case .verified(let tx), .unverified(let tx,_): return tx.id == id
                }
            }
        }
    }
}

public struct Storefront: Sendable, Identifiable {
    public let id: String
    public let countryCode: String
    public init(_ country: String) { id = country; countryCode = country }
    public typealias Storefronts = AsyncStream<Self>
    public static var updates: Storefronts { StoreSandbox.shared.storefronts.stream() }
}

public final class Feed<Element: Sendable>: @unchecked Sendable {
    private let lock = NSLock()
    private var listeners = [UUID:AsyncStream<Element>.Continuation]()
    public var count: Int {
        lock.lock(); defer { lock.unlock() }
        return listeners.count
    }
    func stream() -> AsyncStream<Element> {
        let token = UUID()
        return AsyncStream { continuation in
            continuation.onTermination = { @Sendable [weak self] _ in
                guard let self else { return }
                self.lock.lock(); defer { self.lock.unlock() }
                self.listeners.removeValue(forKey:token)
            }
            lock.lock(); defer { lock.unlock() }
            listeners[token] = continuation
        }
    }
    public func send(_ value: Element) {
        lock.lock()
        let current = Array(listeners.values)
        lock.unlock()
        for listener in current { listener.yield(value) }
    }
}

public final class StoreSandbox: @unchecked Sendable {
    public static let shared = StoreSandbox()
    private let lock = NSLock()
    private var state = State()
    public let transactions = Feed<VerificationResult<Transaction>>()
    public let storefronts = Feed<Storefront>()
    public struct State {
        public var canPay = true
        public var catalogDelay: UInt64 = 0
        public var purchaseDelay: UInt64 = 0
        public var finishDelay: UInt64 = 0
        public var requests = [Set<String>]()
        public var catalog: Result<[Product],StoreKitError> = .success([])
        public var purchases = [String]()
        public var purchase: Result<Product.PurchaseResult,StoreKitError> = .success(.userCancelled)
        public var unfinished = [VerificationResult<Transaction>]()
        public var replays = 0
        public var finished = [UInt64]()
    }
    public func with<T>(_ change: (inout State) -> T) -> T {
        lock.lock()
        defer { lock.unlock() }
        return change(&state)
    }
    public func reset() { with { $0 = State() } }
    public var snapshot: State { with { $0 } }
}
