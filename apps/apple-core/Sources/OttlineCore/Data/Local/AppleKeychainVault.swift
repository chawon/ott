import Foundation
import Security

// MARK: - Reinstall & Device-Change Recovery Vault (#237)
//
// Two physically separated Data Protection Keychain items:
// - `device_local`  (this device only, never synced/backed up) → silent same-device reinstall restore.
// - `account_cloud` (iCloud Keychain synchronizable, NO deviceId) → one-time confirm on a new Apple device,
//   then `POST /api/auth/pair` issues a brand-new deviceId.
// See docs/changes/native-reinstall-and-device-recovery-2026-12-05.md §3-2.

public struct DeviceLocalVaultPayload: Codable, Equatable, Sendable {
    public var schemaVersion: Int
    public var userId: String
    public var deviceId: String
    public var pairingCode: String?
    public var updatedAt: String

    public init(
        schemaVersion: Int = 1,
        userId: String,
        deviceId: String,
        pairingCode: String?,
        updatedAt: String = RecordDate.nowIso()
    ) {
        self.schemaVersion = schemaVersion
        self.userId = userId
        self.deviceId = deviceId
        self.pairingCode = pairingCode
        self.updatedAt = updatedAt
    }
}

/// Cloud-synchronizable account recovery payload. Must never carry a `deviceId`.
public struct AccountCloudVaultPayload: Codable, Equatable, Sendable {
    public var schemaVersion: Int
    public var userId: String
    public var pairingCode: String
    public var updatedAt: String

    public init(
        schemaVersion: Int = 1,
        userId: String,
        pairingCode: String,
        updatedAt: String = RecordDate.nowIso()
    ) {
        self.schemaVersion = schemaVersion
        self.userId = userId
        self.pairingCode = pairingCode
        self.updatedAt = updatedAt
    }
}

public struct LegacyIosCredentials: Equatable, Sendable {
    public var userId: String
    public var deviceId: String
    public var pairingCode: String?

    public init(userId: String, deviceId: String, pairingCode: String?) {
        self.userId = userId
        self.deviceId = deviceId
        self.pairingCode = pairingCode
    }
}

public enum VaultProbeResult<T: Equatable & Sendable>: Equatable, Sendable {
    case found(T)
    /// The item definitely does not exist (`errSecItemNotFound`).
    case notFound
    /// The keychain cannot be used in this environment (unsigned test runner, missing entitlement).
    case unavailable
    /// The item may exist but could not be read right now (locked device, transient error, corrupt JSON).
    case temporarilyUnreadable(Int32)

    public var value: T? {
        if case .found(let v) = self { return v }
        return nil
    }
}

public protocol RecoveryVaultStore: AnyObject, Sendable {
    func probeDeviceLocal() -> VaultProbeResult<DeviceLocalVaultPayload>
    @discardableResult func writeDeviceLocal(_ payload: DeviceLocalVaultPayload) -> Bool
    @discardableResult func deleteDeviceLocal() -> Bool

    func probeAccountCloud() -> VaultProbeResult<AccountCloudVaultPayload>
    @discardableResult func writeAccountCloud(_ payload: AccountCloudVaultPayload) -> Bool
    @discardableResult func deleteAccountCloud() -> Bool

    /// Pre-2.0.4 iOS `ThisDeviceOnly` items (`user_id`, `device_id`, `pairing_code`). Always nil on macOS.
    func probeLegacyIosCredentials(service: String) -> LegacyIosCredentials?
    func writeLegacyIosCredentials(service: String, userId: String, deviceId: String, pairingCode: String?)
    func deleteLegacyIosCredentials(service: String)
}

enum VaultStatusClassifier {
    static func classify<T>(_ status: OSStatus) -> VaultProbeResult<T> {
        switch status {
        case errSecItemNotFound:
            return .notFound
        case errSecMissingEntitlement, errSecNotAvailable, errSecNoSuchKeychain:
            return .unavailable
        default:
            return .temporarilyUnreadable(status)
        }
    }
}

// MARK: - System Data Protection Keychain (iOS · iPadOS · macOS)

public final class SystemKeychainVaultStore: RecoveryVaultStore, @unchecked Sendable {
    public static let deviceLocalService = "app.ottline.auth"
    public static let deviceLocalAccount = "vault.device_local"
    public static let accountCloudService = "app.ottline.auth.cloud"
    public static let accountCloudAccount = "vault.account_cloud"

    private let lock = NSLock()

    public init() {}

    private func baseQuery(service: String, account: String, synchronizable: Bool) -> [String: Any] {
        [
            kSecClass as String: kSecClassGenericPassword,
            kSecAttrService as String: service,
            kSecAttrAccount as String: account,
            kSecAttrSynchronizable as String: synchronizable ? kCFBooleanTrue as Any : kCFBooleanFalse as Any,
            // Data Protection Keychain on macOS avoids legacy login-keychain password prompts.
            kSecUseDataProtectionKeychain as String: true
        ]
    }

    private func read<T: Decodable & Equatable & Sendable>(
        _ type: T.Type,
        service: String,
        account: String,
        synchronizable: Bool
    ) -> VaultProbeResult<T> {
        lock.lock()
        defer { lock.unlock() }
        var query = baseQuery(service: service, account: account, synchronizable: synchronizable)
        query[kSecReturnData as String] = true
        query[kSecMatchLimit as String] = kSecMatchLimitOne
        var result: AnyObject?
        let status = SecItemCopyMatching(query as CFDictionary, &result)
        guard status == errSecSuccess else {
            return VaultStatusClassifier.classify(status)
        }
        guard let data = result as? Data,
              let decoded = try? JSONDecoder().decode(T.self, from: data) else {
            return .temporarilyUnreadable(errSecDecode)
        }
        return .found(decoded)
    }

    private func write<T: Encodable>(
        _ payload: T,
        service: String,
        account: String,
        synchronizable: Bool,
        accessible: CFString
    ) -> Bool {
        guard let data = try? JSONEncoder().encode(payload) else { return false }
        lock.lock()
        defer { lock.unlock() }
        let query = baseQuery(service: service, account: account, synchronizable: synchronizable)
        let attributes: [String: Any] = [
            kSecValueData as String: data,
            kSecAttrAccessible as String: accessible
        ]
        let updateStatus = SecItemUpdate(query as CFDictionary, attributes as CFDictionary)
        if updateStatus == errSecSuccess { return true }
        guard updateStatus == errSecItemNotFound else { return false }
        var addQuery = query
        for (k, v) in attributes { addQuery[k] = v }
        return SecItemAdd(addQuery as CFDictionary, nil) == errSecSuccess
    }

    private func delete(service: String, account: String, synchronizable: Bool) -> Bool {
        lock.lock()
        defer { lock.unlock() }
        let query = baseQuery(service: service, account: account, synchronizable: synchronizable)
        let status = SecItemDelete(query as CFDictionary)
        return status == errSecSuccess || status == errSecItemNotFound
    }

    public func probeDeviceLocal() -> VaultProbeResult<DeviceLocalVaultPayload> {
        read(DeviceLocalVaultPayload.self, service: Self.deviceLocalService, account: Self.deviceLocalAccount, synchronizable: false)
    }

    @discardableResult
    public func writeDeviceLocal(_ payload: DeviceLocalVaultPayload) -> Bool {
        write(
            payload,
            service: Self.deviceLocalService,
            account: Self.deviceLocalAccount,
            synchronizable: false,
            accessible: kSecAttrAccessibleAfterFirstUnlockThisDeviceOnly
        )
    }

    @discardableResult
    public func deleteDeviceLocal() -> Bool {
        delete(service: Self.deviceLocalService, account: Self.deviceLocalAccount, synchronizable: false)
    }

    public func probeAccountCloud() -> VaultProbeResult<AccountCloudVaultPayload> {
        read(AccountCloudVaultPayload.self, service: Self.accountCloudService, account: Self.accountCloudAccount, synchronizable: true)
    }

    @discardableResult
    public func writeAccountCloud(_ payload: AccountCloudVaultPayload) -> Bool {
        write(
            payload,
            service: Self.accountCloudService,
            account: Self.accountCloudAccount,
            synchronizable: true,
            accessible: kSecAttrAccessibleAfterFirstUnlock
        )
    }

    @discardableResult
    public func deleteAccountCloud() -> Bool {
        delete(service: Self.accountCloudService, account: Self.accountCloudAccount, synchronizable: true)
    }

    // MARK: Legacy pre-2.0.4 iOS keychain items (iOS/iPadOS only)

    #if !os(macOS)
    private func legacyQuery(service: String, key: String) -> [String: Any] {
        [
            kSecClass as String: kSecClassGenericPassword,
            kSecAttrService as String: service,
            kSecAttrAccount as String: key
        ]
    }

    private func readLegacy(service: String, key: String) -> String? {
        var query = legacyQuery(service: service, key: key)
        query[kSecReturnData as String] = true
        query[kSecMatchLimit as String] = kSecMatchLimitOne
        var result: AnyObject?
        let status = SecItemCopyMatching(query as CFDictionary, &result)
        guard status == errSecSuccess, let data = result as? Data else { return nil }
        let value = String(data: data, encoding: .utf8)?.trimmingCharacters(in: .whitespacesAndNewlines)
        return (value?.isEmpty == false) ? value : nil
    }

    private func writeLegacy(service: String, key: String, value: String) {
        guard let data = value.data(using: .utf8) else { return }
        let query = legacyQuery(service: service, key: key)
        SecItemDelete(query as CFDictionary)
        var addQuery = query
        addQuery[kSecValueData as String] = data
        addQuery[kSecAttrAccessible as String] = kSecAttrAccessibleAfterFirstUnlockThisDeviceOnly
        SecItemAdd(addQuery as CFDictionary, nil)
    }
    #endif

    public func probeLegacyIosCredentials(service: String) -> LegacyIosCredentials? {
        #if os(macOS)
        return nil
        #else
        lock.lock()
        defer { lock.unlock() }
        guard let uid = readLegacy(service: service, key: "user_id"),
              let did = readLegacy(service: service, key: "device_id") else {
            return nil
        }
        return LegacyIosCredentials(userId: uid, deviceId: did, pairingCode: readLegacy(service: service, key: "pairing_code"))
        #endif
    }

    public func writeLegacyIosCredentials(service: String, userId: String, deviceId: String, pairingCode: String?) {
        #if !os(macOS)
        lock.lock()
        defer { lock.unlock() }
        writeLegacy(service: service, key: "user_id", value: userId)
        writeLegacy(service: service, key: "device_id", value: deviceId)
        if let code = pairingCode, !code.isEmpty {
            writeLegacy(service: service, key: "pairing_code", value: code)
        }
        #endif
    }

    public func deleteLegacyIosCredentials(service: String) {
        #if !os(macOS)
        lock.lock()
        defer { lock.unlock() }
        for key in ["user_id", "device_id", "pairing_code"] {
            SecItemDelete(legacyQuery(service: service, key: key) as CFDictionary)
        }
        #endif
    }
}

// MARK: - In-Memory Vault (tests, share extension, unsupported environments)

public final class InMemoryRecoveryVaultStore: RecoveryVaultStore, @unchecked Sendable {
    private let lock = NSLock()
    private var _deviceLocal: DeviceLocalVaultPayload?
    private var _accountCloud: AccountCloudVaultPayload?
    private var _legacy: LegacyIosCredentials?
    private var _isAvailable: Bool
    private var _cloudSyncEnabled: Bool
    private var _deviceLocalOverride: VaultProbeResult<DeviceLocalVaultPayload>?
    private var _accountCloudOverride: VaultProbeResult<AccountCloudVaultPayload>?
    private var _deviceLocalWriteCount = 0
    private var _accountCloudWriteCount = 0
    private var _simulateDeviceLocalWriteFailure = false
    private var _simulateAccountCloudWriteFailure = false
    private var _simulateDeleteFailure = false

    public init(
        isAvailable: Bool = true,
        cloudSyncEnabled: Bool = true,
        deviceLocal: DeviceLocalVaultPayload? = nil,
        accountCloud: AccountCloudVaultPayload? = nil,
        legacyIosPayload: LegacyIosCredentials? = nil
    ) {
        self._isAvailable = isAvailable
        self._cloudSyncEnabled = cloudSyncEnabled
        self._deviceLocal = deviceLocal
        self._accountCloud = accountCloud
        self._legacy = legacyIosPayload
    }

    public var isAvailable: Bool {
        get { lock.withLock { _isAvailable } }
        set { lock.withLock { _isAvailable = newValue } }
    }

    public var cloudSyncEnabled: Bool {
        get { lock.withLock { _cloudSyncEnabled } }
        set { lock.withLock { _cloudSyncEnabled = newValue } }
    }

    /// Forces the next probes to return a specific result (e.g. `.temporarilyUnreadable`). `nil` restores normal behavior.
    public var deviceLocalOverride: VaultProbeResult<DeviceLocalVaultPayload>? {
        get { lock.withLock { _deviceLocalOverride } }
        set { lock.withLock { _deviceLocalOverride = newValue } }
    }

    public var accountCloudOverride: VaultProbeResult<AccountCloudVaultPayload>? {
        get { lock.withLock { _accountCloudOverride } }
        set { lock.withLock { _accountCloudOverride = newValue } }
    }

    public var storedDeviceLocal: DeviceLocalVaultPayload? {
        get { lock.withLock { _deviceLocal } }
        set { lock.withLock { _deviceLocal = newValue } }
    }

    public var storedAccountCloud: AccountCloudVaultPayload? {
        get { lock.withLock { _accountCloud } }
        set { lock.withLock { _accountCloud = newValue } }
    }

    public var legacyIosPayload: LegacyIosCredentials? {
        get { lock.withLock { _legacy } }
        set { lock.withLock { _legacy = newValue } }
    }

    public var deviceLocalWriteCount: Int { lock.withLock { _deviceLocalWriteCount } }
    public var accountCloudWriteCount: Int { lock.withLock { _accountCloudWriteCount } }

    public var simulateDeviceLocalWriteFailure: Bool {
        get { lock.withLock { _simulateDeviceLocalWriteFailure } }
        set { lock.withLock { _simulateDeviceLocalWriteFailure = newValue } }
    }

    public var simulateAccountCloudWriteFailure: Bool {
        get { lock.withLock { _simulateAccountCloudWriteFailure } }
        set { lock.withLock { _simulateAccountCloudWriteFailure = newValue } }
    }

    public var simulateDeleteFailure: Bool {
        get { lock.withLock { _simulateDeleteFailure } }
        set { lock.withLock { _simulateDeleteFailure = newValue } }
    }

    public func probeDeviceLocal() -> VaultProbeResult<DeviceLocalVaultPayload> {
        lock.withLock {
            if let o = _deviceLocalOverride { return o }
            guard _isAvailable else { return .unavailable }
            return _deviceLocal.map { .found($0) } ?? .notFound
        }
    }

    @discardableResult
    public func writeDeviceLocal(_ payload: DeviceLocalVaultPayload) -> Bool {
        lock.withLock {
            guard _isAvailable, !_simulateDeviceLocalWriteFailure else { return false }
            _deviceLocal = payload
            _deviceLocalWriteCount += 1
            return true
        }
    }

    @discardableResult
    public func deleteDeviceLocal() -> Bool {
        lock.withLock {
            guard _isAvailable else { return false }
            guard !_simulateDeleteFailure else { return false }
            _deviceLocal = nil
            return true
        }
    }

    public func probeAccountCloud() -> VaultProbeResult<AccountCloudVaultPayload> {
        lock.withLock {
            if let o = _accountCloudOverride { return o }
            guard _isAvailable, _cloudSyncEnabled else { return _isAvailable ? .notFound : .unavailable }
            return _accountCloud.map { .found($0) } ?? .notFound
        }
    }

    @discardableResult
    public func writeAccountCloud(_ payload: AccountCloudVaultPayload) -> Bool {
        lock.withLock {
            guard _isAvailable, _cloudSyncEnabled, !_simulateAccountCloudWriteFailure else { return false }
            _accountCloud = payload
            _accountCloudWriteCount += 1
            return true
        }
    }

    @discardableResult
    public func deleteAccountCloud() -> Bool {
        lock.withLock {
            guard _isAvailable else { return false }
            guard !_simulateDeleteFailure else { return false }
            _accountCloud = nil
            return true
        }
    }

    public func probeLegacyIosCredentials(service: String) -> LegacyIosCredentials? {
        lock.withLock { _isAvailable ? _legacy : nil }
    }

    public func writeLegacyIosCredentials(service: String, userId: String, deviceId: String, pairingCode: String?) {
        lock.withLock {
            guard _isAvailable else { return }
            _legacy = LegacyIosCredentials(userId: userId, deviceId: deviceId, pairingCode: pairingCode)
        }
    }

    public func deleteLegacyIosCredentials(service: String) {
        lock.withLock { if _isAvailable { _legacy = nil } }
    }
}
