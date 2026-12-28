// SPDX-License-Identifier: GPL-3.0-only
public protocol ObservableObject: AnyObject {}
@propertyWrapper public struct Published<Value> {
    public var wrappedValue: Value
    public var projectedValue: Publisher { Publisher() }
    public struct Publisher {}
    public init(wrappedValue: Value) { self.wrappedValue = wrappedValue }
    public init(initialValue: Value) { self.wrappedValue = initialValue }
}
