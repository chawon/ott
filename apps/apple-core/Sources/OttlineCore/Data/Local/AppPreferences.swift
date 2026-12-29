import Foundation
import Combine
import CryptoKit
import Security
#if os(macOS)
import IOKit
#elseif canImport(UIKit)
import UIKit
#endif
#if canImport(WidgetKit)
import WidgetKit
#endif

public enum ThemeMode: String, Codable, CaseIterable, Sendable {
    case system = "SYSTEM"
    case light = "LIGHT"
    case dark = "DARK"
}

public struct PreferencesSnapshot: Equatable, Sendable {
    public var userId: String?
    public var deviceId: String?
    public var pairingCode: String?
    public var nickname: String?
    public var personaKey: PersonaKey?
    public var locale: String
    public var themeMode: ThemeMode
    public var apiBaseUrl: String
    public var analyticsClientId: String
    public var sessionId: String
    public var lastSyncSince: String?
    public var lastSyncUserId: String?
    public var customVideoPlatforms: [String]
    public var customBookPlatforms: [String]
    public var singleDeviceCodeReminderShown: Bool
    public var recapNotificationsEnabled: Bool
    public var eveningReminderEnabled: Bool
    public var eveningReminderHour: Int
    public var eveningReminderMinute: Int
    public var macosMenuBarEnabled: Bool
    public var homeSelectedMonth: String
    public var legacyMigrationCompleted: Bool

    // MARK: Reinstall / device-change recovery state (#237)
    /// Set by 'Reset local data' so the same install never silently restores the session again.
    public var localResetSuppressed: Bool
    /// Cloud account the user chose 'Start fresh' for on this install.
    public var dismissedCloudUserId: String?
    /// A `since = null` full pull with a valid `serverTime` must complete before incremental sync resumes.
    public var pendingFullPull: Bool
    /// A recovery/reconnect pair already issued a deviceId; finish push + full pull before reporting success.
    public var reconnectSyncPending: Bool
    /// The device vault could not be read; block anonymous registration and vault writes until readable.
    public var vaultReadDeferred: Bool
    /// The vault has been written at least once by 2.0.4+ on this install.
    public var vaultBackfillCompleted: Bool
    /// The server rejected this device (401/403); sync is halted until the user reconnects.
    public var authRevokedUserId: String?
    public var authRevokedPairingCode: String?
    /// Account that owns the pending outbox edits; edits are only pushed to this account.
    public var outboxOwnerUserId: String?
    /// Account found in transferred (unverified) settings; offered once via the new-device prompt.
    public var recoveryCandidateUserId: String?
    public var recoveryCandidatePairingCode: String?
    /// Legacy deviceId quarantined when no pairingCode existed locally; used solely for one-shot profile lookup on user confirm.
    public var recoveryCandidateLookupDeviceId: String?
    /// A `device_local` keychain write failed on this device and must be retried without wiping local data.
    public var vaultDeviceLocalPendingWrite: Bool
    /// An `account_cloud` keychain write failed or was deferred and must be retried when writable.
    public var vaultAccountCloudPendingWrite: Bool
    public var vaultAllowCloudOverwritePending: Bool
    /// A `device_local` keychain deletion failed transiently and must be retried before trusting stale vault state.
    public var vaultDeletePending: Bool
    /// Local SHA-256 digest of this device's hardware UUID (`IOPlatformUUID` / `identifierForVendor`), never sent on the wire.
    public var boundHardwareId: String?

    public var isProfileComplete: Bool {
        let trimmed = nickname?.trimmingCharacters(in: .whitespacesAndNewlines) ?? ""
        return !trimmed.isEmpty && personaKey != nil
    }

    public init(
        userId: String? = nil,
        deviceId: String? = nil,
        pairingCode: String? = nil,
        nickname: String? = nil,
        personaKey: PersonaKey? = nil,
        locale: String = "ko",
        themeMode: ThemeMode = .system,
        apiBaseUrl: String = "https://ottline.app",
        analyticsClientId: String = UUID().uuidString.lowercased(),
        sessionId: String = UUID().uuidString.lowercased(),
        lastSyncSince: String? = nil,
        lastSyncUserId: String? = nil,
        customVideoPlatforms: [String] = [],
        customBookPlatforms: [String] = [],
        singleDeviceCodeReminderShown: Bool = false,
        recapNotificationsEnabled: Bool = false,
        eveningReminderEnabled: Bool = false,
        eveningReminderHour: Int = 22,
        eveningReminderMinute: Int = 0,
        macosMenuBarEnabled: Bool = true,
        homeSelectedMonth: String = RecordDate.monthKey(nil),
        legacyMigrationCompleted: Bool = false,
        localResetSuppressed: Bool = false,
        dismissedCloudUserId: String? = nil,
        pendingFullPull: Bool = false,
        reconnectSyncPending: Bool = false,
        vaultReadDeferred: Bool = false,
        vaultBackfillCompleted: Bool = false,
        authRevokedUserId: String? = nil,
        authRevokedPairingCode: String? = nil,
        outboxOwnerUserId: String? = nil,
        recoveryCandidateUserId: String? = nil,
        recoveryCandidatePairingCode: String? = nil,
        recoveryCandidateLookupDeviceId: String? = nil,
        vaultDeviceLocalPendingWrite: Bool = false,
        vaultAccountCloudPendingWrite: Bool = false,
        vaultAllowCloudOverwritePending: Bool = false,
        vaultDeletePending: Bool = false,
        boundHardwareId: String? = nil
    ) {
        self.userId = userId
        self.deviceId = deviceId
        self.pairingCode = pairingCode
        self.nickname = nickname
        self.personaKey = personaKey
        self.locale = locale
        self.themeMode = themeMode
        self.apiBaseUrl = apiBaseUrl
        self.analyticsClientId = analyticsClientId
        self.sessionId = sessionId
        self.lastSyncSince = lastSyncSince
        self.lastSyncUserId = lastSyncUserId
        self.customVideoPlatforms = customVideoPlatforms
        self.customBookPlatforms = customBookPlatforms
        self.singleDeviceCodeReminderShown = singleDeviceCodeReminderShown
        self.recapNotificationsEnabled = recapNotificationsEnabled
        self.eveningReminderEnabled = eveningReminderEnabled
        self.eveningReminderHour = eveningReminderHour
        self.eveningReminderMinute = eveningReminderMinute
        self.macosMenuBarEnabled = macosMenuBarEnabled
        self.homeSelectedMonth = homeSelectedMonth
        self.legacyMigrationCompleted = legacyMigrationCompleted
        self.localResetSuppressed = localResetSuppressed
        self.dismissedCloudUserId = dismissedCloudUserId
        self.pendingFullPull = pendingFullPull
        self.reconnectSyncPending = reconnectSyncPending
        self.vaultReadDeferred = vaultReadDeferred
        self.vaultBackfillCompleted = vaultBackfillCompleted
        self.authRevokedUserId = authRevokedUserId
        self.authRevokedPairingCode = authRevokedPairingCode
        self.outboxOwnerUserId = outboxOwnerUserId
        self.recoveryCandidateUserId = recoveryCandidateUserId
        self.recoveryCandidatePairingCode = recoveryCandidatePairingCode
        self.recoveryCandidateLookupDeviceId = recoveryCandidateLookupDeviceId
        self.vaultDeviceLocalPendingWrite = vaultDeviceLocalPendingWrite
        self.vaultAccountCloudPendingWrite = vaultAccountCloudPendingWrite
        self.vaultAllowCloudOverwritePending = vaultAllowCloudOverwritePending
        self.vaultDeletePending = vaultDeletePending
        self.boundHardwareId = boundHardwareId
    }
}

// Shared Widget Snapshot stored in App Group UserDefaults (`group.app.ottline`)
public struct SharedWidgetSnapshot: Codable, Equatable, Sendable {
    public struct ContinueItem: Codable, Equatable, Sendable {
        public var titleId: String
        public var titleName: String
        public var isBook: Bool
        public var isInProgress: Bool
        public var statusBadge: String
        public var metaText: String
        public var noteSnippet: String

        public init(
            titleId: String,
            titleName: String,
            isBook: Bool,
            isInProgress: Bool,
            statusBadge: String = "",
            metaText: String,
            noteSnippet: String
        ) {
            self.titleId = titleId
            self.titleName = titleName
            self.isBook = isBook
            self.isInProgress = isInProgress
            self.statusBadge = statusBadge
            self.metaText = metaText
            self.noteSnippet = noteSnippet
        }

        public init(from decoder: Decoder) throws {
            let c = try decoder.container(keyedBy: CodingKeys.self)
            self.titleId = try c.decode(String.self, forKey: .titleId)
            self.titleName = try c.decode(String.self, forKey: .titleName)
            self.isBook = try c.decode(Bool.self, forKey: .isBook)
            self.isInProgress = try c.decode(Bool.self, forKey: .isInProgress)
            self.statusBadge = try c.decodeIfPresent(String.self, forKey: .statusBadge) ?? ""
            self.metaText = try c.decode(String.self, forKey: .metaText)
            self.noteSnippet = try c.decode(String.self, forKey: .noteSnippet)
        }
    }

    public struct RecentItem: Codable, Equatable, Sendable {
        public var titleId: String
        public var titleName: String
        public var statusLabel: String

        public init(titleId: String, titleName: String, statusLabel: String) {
            self.titleId = titleId
            self.titleName = titleName
            self.statusLabel = statusLabel
        }
    }

    public var isEnglish: Bool
    public var monthBadge: String
    public var inProgressCount: Int
    public var thisMonthDoneCount: Int
    public var totalLogCount: Int
    public var continueItem: ContinueItem?
    public var recentItems: [RecentItem]

    public init(
        isEnglish: Bool = false,
        monthBadge: String = "타임라인",
        inProgressCount: Int = 0,
        thisMonthDoneCount: Int = 0,
        totalLogCount: Int = 0,
        continueItem: ContinueItem? = nil,
        recentItems: [RecentItem] = []
    ) {
        self.isEnglish = isEnglish
        self.monthBadge = monthBadge
        self.inProgressCount = inProgressCount
        self.thisMonthDoneCount = thisMonthDoneCount
        self.totalLogCount = totalLogCount
        self.continueItem = continueItem
        self.recentItems = recentItems
    }

    public init(from decoder: Decoder) throws {
        let c = try decoder.container(keyedBy: CodingKeys.self)
        self.isEnglish = try c.decodeIfPresent(Bool.self, forKey: .isEnglish) ?? false
        self.monthBadge = try c.decodeIfPresent(String.self, forKey: .monthBadge) ?? "타임라인"
        self.inProgressCount = try c.decodeIfPresent(Int.self, forKey: .inProgressCount) ?? 0
        self.thisMonthDoneCount = try c.decodeIfPresent(Int.self, forKey: .thisMonthDoneCount) ?? 0
        self.totalLogCount = try c.decodeIfPresent(Int.self, forKey: .totalLogCount) ?? 0
        self.continueItem = try c.decodeIfPresent(ContinueItem.self, forKey: .continueItem)
        self.recentItems = try c.decodeIfPresent([RecentItem].self, forKey: .recentItems) ?? []
    }
}

public final class AppPreferences: ObservableObject {
    public static let productionApiBaseUrl = "https://ottline.app"
    public static let appGroupId = "group.app.ottline"
    public static let macAppGroupId = "3Z9ULN66D4.group.app.ottline"
    public static let widgetSnapshotKey = "ottline.widget.snapshot.v2"
    public static let sharedExtensionQueueKey = "ottline.v2.pending_shared_logs"
    public static let sharedExtensionPendingUrlKey = "ottline.v2.pending_shared_url"

    public static let productionKeychainService = "app.ottline.v2.auth"

    private enum RecoveryKey {
        static let localResetSuppressed = "ottline.v2.local_reset_suppressed"
        static let dismissedCloudUserId = "ottline.v2.dismissed_cloud_user_id"
        static let pendingFullPull = "ottline.v2.sync_force_full_pull"
        static let reconnectSyncPending = "ottline.v2.reconnect_sync_pending"
        static let vaultReadDeferred = "ottline.v2.vault_read_deferred"
        static let vaultBackfillCompleted = "ottline.v2.vault_backfill_completed_v1"
        static let authRevokedUserId = "ottline.v2.auth_revoked_user_id"
        static let authRevokedPairingCode = "ottline.v2.auth_revoked_pairing_code"
        static let outboxOwnerUserId = "ottline.v2.outbox_owner_user_id"
        static let recoveryCandidateUserId = "ottline.v2.recovery_candidate_user_id"
        static let recoveryCandidatePairingCode = "ottline.v2.recovery_candidate_pairing_code"
        static let recoveryCandidateLookupDeviceId = "ottline.v2.recovery_candidate_lookup_device_id"
        static let vaultDeviceLocalPendingWrite = "ottline.v2.vault_device_local_pending_v1"
        static let vaultAccountCloudPendingWrite = "ottline.v2.vault_account_cloud_pending_v1"
        static let vaultAllowCloudOverwritePending = "ottline.v2.vault_cloud_overwrite_pending_v1"
        static let vaultDeletePending = "ottline.v2.vault_delete_pending_v1"
        static let boundHardwareId = "ottline.v2.bound_hardware_id_v1"
    }

    private let defaults: UserDefaults
    internal var userDefaultsForCore: UserDefaults { defaults }
    private let groupDefaults: UserDefaults?
    private let keychainService: String
    /// Two-tier recovery vault (`device_local` + `account_cloud`).
    public let vault: RecoveryVaultStore
    private let hardwareIdProvider: @Sendable () -> String?
    public var keychainServiceName: String { keychainService }
    public let sessionId: String = UUID().uuidString.lowercased()

    private static let cachedSystemHardwareBindingId: String? = {
        func digest(_ raw: String) -> String {
            let hash = SHA256.hash(data: Data("ottline.hw.v1:\(raw)".utf8))
            return hash.map { String(format: "%02x", $0) }.joined()
        }
        #if os(macOS)
        let service = IOServiceGetMatchingService(kIOMainPortDefault, IOServiceMatching("IOPlatformExpertDevice"))
        guard service != 0 else { return nil }
        defer { IOObjectRelease(service) }
        guard let raw = IORegistryEntryCreateCFProperty(
            service,
            kIOPlatformUUIDKey as CFString,
            kCFAllocatorDefault,
            0
        )?.takeRetainedValue() as? String else {
            return nil
        }
        let trimmed = raw.trimmingCharacters(in: .whitespacesAndNewlines)
        return trimmed.isEmpty ? nil : digest(trimmed)
        #elseif canImport(UIKit)
        guard let raw = UIDevice.current.identifierForVendor?.uuidString.trimmingCharacters(in: .whitespacesAndNewlines),
              !raw.isEmpty else {
            return nil
        }
        return digest(raw)
        #else
        return nil
        #endif
    }()

    public var currentHardwareBindingId: String? {
        Self.nonEmpty(hardwareIdProvider())
    }

    public var isBoundToCurrentHardware: Bool {
        guard let bound = Self.nonEmpty(snapshot.boundHardwareId),
              let current = currentHardwareBindingId else {
            return false
        }
        return bound == current
    }

    public func stampCurrentHardwareBindingIfNeeded() {
        guard let current = currentHardwareBindingId else { return }
        if snapshot.boundHardwareId != current {
            defaults.set(current, forKey: RecoveryKey.boundHardwareId)
            reload()
        }
    }

    private let stateLock = NSLock()
    private var _snapshot: PreferencesSnapshot
    private var _activationDismissedInSession: Bool = false
    private var pendingChangeNotify: Bool = false

    public var snapshot: PreferencesSnapshot {
        stateLock.withLock { _snapshot }
    }

    public var activationDismissedInSession: Bool {
        stateLock.withLock { _activationDismissedInSession }
    }

    private func publishChange() {
        let shouldSchedule: Bool = stateLock.withLock {
            if pendingChangeNotify { return false }
            pendingChangeNotify = true
            return true
        }
        guard shouldSchedule else { return }
        DispatchQueue.main.async { [weak self] in
            guard let self else { return }
            self.stateLock.withLock { self.pendingChangeNotify = false }
            self.objectWillChange.send()
        }
    }

    public static var defaultGroupDefaults: UserDefaults? {
        #if os(macOS)
        return UserDefaults(suiteName: AppPreferences.macAppGroupId)
        #else
        return UserDefaults(suiteName: AppPreferences.appGroupId)
        #endif
    }

    public init(
        defaults: UserDefaults = .standard,
        groupDefaults: UserDefaults? = AppPreferences.defaultGroupDefaults,
        keychainService: String = AppPreferences.productionKeychainService,
        vault: RecoveryVaultStore? = nil,
        hardwareIdProvider: (@Sendable () -> String?)? = nil
    ) {
        self.defaults = defaults
        self.groupDefaults = groupDefaults
        self.keychainService = keychainService
        // Custom keychain services are test sandboxes: never touch the host keychain vault unless injected.
        self.vault = vault ?? (keychainService == Self.productionKeychainService
            ? SystemKeychainVaultStore()
            : InMemoryRecoveryVaultStore(isAvailable: false))
        self.hardwareIdProvider = hardwareIdProvider ?? { AppPreferences.cachedSystemHardwareBindingId }
        let initial = Self.loadSnapshot(
            defaults: defaults,
            groupDefaults: groupDefaults,
            keychainService: keychainService,
            sessionId: sessionId
        )
        self._snapshot = initial
        groupDefaults?.set(initial.locale, forKey: "ottline.v2.locale")
        if let uid = initial.userId, !uid.isEmpty {
            groupDefaults?.set(uid, forKey: "ottline.v2.user_id")
        }
        if let did = initial.deviceId, !did.isEmpty {
            groupDefaults?.set(did, forKey: "ottline.v2.device_id")
        }
    }

    private static func loadSnapshot(
        defaults: UserDefaults,
        groupDefaults: UserDefaults?,
        keychainService: String,
        sessionId: String
    ) -> PreferencesSnapshot {
        // Keychain vaults are reconciled by OttlineRepository (same-device evidence vs transferred defaults).
        let userId = defaults.string(forKey: "ottline.v2.user_id")
            ?? groupDefaults?.string(forKey: "ottline.v2.user_id")
        let deviceId = defaults.string(forKey: "ottline.v2.device_id")
            ?? groupDefaults?.string(forKey: "ottline.v2.device_id")
        let pairingCode = defaults.string(forKey: "ottline.v2.pairing_code")

        var clientId = readKeychain(service: keychainService, key: "analytics_client_id")
            ?? defaults.string(forKey: "ottline.v2.analytics_client_id")
            ?? ""
        if clientId.isEmpty {
            clientId = UUID().uuidString.lowercased()
            defaults.set(clientId, forKey: "ottline.v2.analytics_client_id")
            writeKeychain(service: keychainService, key: "analytics_client_id", value: clientId)
        }

        let sysLang = Locale.preferredLanguages.first?.lowercased() ?? "ko"
        let defaultLocale = sysLang.hasPrefix("ko") ? "ko" : "en"
        let locale = defaults.string(forKey: "ottline.v2.locale")
            ?? groupDefaults?.string(forKey: "ottline.v2.locale")
            ?? defaultLocale
        let themeRaw = defaults.string(forKey: "ottline.v2.theme_mode") ?? ThemeMode.system.rawValue
        let themeMode = ThemeMode(rawValue: themeRaw) ?? .system

        #if DEBUG
        let apiBase = defaults.string(forKey: "ottline.v2.api_base_url")
            .flatMap { $0.isEmpty ? nil : $0 } ?? productionApiBaseUrl
        #else
        let apiBase = productionApiBaseUrl
        #endif

        let videoPlatforms = defaults.stringArray(forKey: "ottline.v2.custom_video_platforms") ?? []
        let bookPlatforms = defaults.stringArray(forKey: "ottline.v2.custom_book_platforms") ?? []

        let eveningHour = defaults.object(forKey: "ottline.v2.evening_reminder_hour") as? Int ?? 22
        let eveningMinute = defaults.object(forKey: "ottline.v2.evening_reminder_minute") as? Int ?? 0
        let macosMenuBar = defaults.object(forKey: "ottline.v2.macos_menubar_enabled") as? Bool ?? true

        return PreferencesSnapshot(
            userId: userId,
            deviceId: deviceId,
            pairingCode: pairingCode,
            nickname: defaults.string(forKey: "ottline.v2.nickname"),
            personaKey: PersonaKey.fromWire(defaults.string(forKey: "ottline.v2.persona_key")),
            locale: locale,
            themeMode: themeMode,
            apiBaseUrl: apiBase,
            analyticsClientId: clientId,
            sessionId: sessionId,
            lastSyncSince: defaults.string(forKey: "ottline.v2.last_sync_since"),
            lastSyncUserId: defaults.string(forKey: "ottline.v2.last_sync_user_id"),
            customVideoPlatforms: videoPlatforms,
            customBookPlatforms: bookPlatforms,
            singleDeviceCodeReminderShown: defaults.bool(forKey: "ottline.v2.single_device_reminder_shown"),
            recapNotificationsEnabled: defaults.bool(forKey: "ottline.v2.recap_notifications_enabled"),
            eveningReminderEnabled: defaults.bool(forKey: "ottline.v2.evening_reminder_enabled"),
            eveningReminderHour: min(max(eveningHour, 0), 23),
            eveningReminderMinute: min(max(eveningMinute, 0), 59),
            macosMenuBarEnabled: macosMenuBar,
            homeSelectedMonth: defaults.string(forKey: "ottline.v2.home_selected_month") ?? RecordDate.monthKey(nil),
            legacyMigrationCompleted: defaults.bool(forKey: "ottline.v2.legacy_migration_completed"),
            localResetSuppressed: defaults.bool(forKey: RecoveryKey.localResetSuppressed),
            dismissedCloudUserId: nonEmpty(defaults.string(forKey: RecoveryKey.dismissedCloudUserId)),
            pendingFullPull: defaults.bool(forKey: RecoveryKey.pendingFullPull),
            reconnectSyncPending: defaults.bool(forKey: RecoveryKey.reconnectSyncPending),
            vaultReadDeferred: defaults.bool(forKey: RecoveryKey.vaultReadDeferred),
            vaultBackfillCompleted: defaults.bool(forKey: RecoveryKey.vaultBackfillCompleted),
            authRevokedUserId: nonEmpty(defaults.string(forKey: RecoveryKey.authRevokedUserId)),
            authRevokedPairingCode: nonEmpty(defaults.string(forKey: RecoveryKey.authRevokedPairingCode)),
            outboxOwnerUserId: nonEmpty(defaults.string(forKey: RecoveryKey.outboxOwnerUserId)),
            recoveryCandidateUserId: nonEmpty(defaults.string(forKey: RecoveryKey.recoveryCandidateUserId)),
            recoveryCandidatePairingCode: nonEmpty(defaults.string(forKey: RecoveryKey.recoveryCandidatePairingCode)),
            recoveryCandidateLookupDeviceId: nonEmpty(defaults.string(forKey: RecoveryKey.recoveryCandidateLookupDeviceId)),
            vaultDeviceLocalPendingWrite: defaults.bool(forKey: RecoveryKey.vaultDeviceLocalPendingWrite),
            vaultAccountCloudPendingWrite: defaults.bool(forKey: RecoveryKey.vaultAccountCloudPendingWrite),
            vaultAllowCloudOverwritePending: defaults.bool(forKey: RecoveryKey.vaultAllowCloudOverwritePending),
            vaultDeletePending: defaults.bool(forKey: RecoveryKey.vaultDeletePending),
            boundHardwareId: nonEmpty(defaults.string(forKey: RecoveryKey.boundHardwareId))
        )
    }

    private static func nonEmpty(_ raw: String?) -> String? {
        guard let trimmed = raw?.trimmingCharacters(in: .whitespacesAndNewlines), !trimmed.isEmpty else { return nil }
        return trimmed
    }

    private func reload() {
        let next = Self.loadSnapshot(
            defaults: defaults,
            groupDefaults: groupDefaults,
            keychainService: keychainService,
            sessionId: sessionId
        )
        let changed: Bool = stateLock.withLock {
            if _snapshot == next { return false }
            _snapshot = next
            return true
        }
        if changed {
            publishChange()
        }
    }

    /// Activates a verified session and mirrors it into the recovery vaults.
    /// - Parameter allowCloudOverwriteForDifferentUser: only explicit user pairing may replace another
    ///   account's `account_cloud` key (a fresh anonymous account never overwrites it).
    public func saveAuth(
        userId: String,
        deviceId: String,
        pairingCode: String?,
        nickname: String? = nil,
        personaKey: PersonaKey? = nil,
        allowCloudOverwriteForDifferentUser: Bool = false
    ) {
        // Mark pending vault sync and bind this hardware BEFORE updating session defaults,
        // so a transient keychain write failure or mid-write crash never loses local data on relaunch.
        defaults.set(true, forKey: RecoveryKey.vaultDeviceLocalPendingWrite)
        defaults.set(false, forKey: RecoveryKey.vaultDeletePending)
        if let hw = currentHardwareBindingId {
            defaults.set(hw, forKey: RecoveryKey.boundHardwareId)
        }

        defaults.set(userId, forKey: "ottline.v2.user_id")
        defaults.set(deviceId, forKey: "ottline.v2.device_id")
        groupDefaults?.set(userId, forKey: "ottline.v2.user_id")
        groupDefaults?.set(deviceId, forKey: "ottline.v2.device_id")

        let trimmedCode = pairingCode?.trimmingCharacters(in: .whitespacesAndNewlines)
        let resolvedCode: String? = (trimmedCode?.isEmpty == false)
            ? trimmedCode
            : Self.nonEmpty(defaults.string(forKey: "ottline.v2.pairing_code"))
        if let code = trimmedCode, !code.isEmpty {
            defaults.set(code, forKey: "ottline.v2.pairing_code")
        }
        if let nick = nickname {
            defaults.set(nick, forKey: "ottline.v2.nickname")
        }
        if let pk = personaKey {
            defaults.set(pk.rawValue, forKey: "ottline.v2.persona_key")
        }
        defaults.set(false, forKey: RecoveryKey.localResetSuppressed)
        defaults.set(false, forKey: RecoveryKey.vaultReadDeferred)
        defaults.removeObject(forKey: RecoveryKey.authRevokedUserId)
        defaults.removeObject(forKey: RecoveryKey.authRevokedPairingCode)
        defaults.removeObject(forKey: RecoveryKey.recoveryCandidateUserId)
        defaults.removeObject(forKey: RecoveryKey.recoveryCandidatePairingCode)
        defaults.removeObject(forKey: RecoveryKey.recoveryCandidateLookupDeviceId)

        writeVaults(
            userId: userId,
            deviceId: deviceId,
            pairingCode: resolvedCode,
            allowCloudOverwriteForDifferentUser: allowCloudOverwriteForDifferentUser
        )
        reload()
    }

    private func writeVaults(userId: String, deviceId: String, pairingCode: String?, allowCloudOverwriteForDifferentUser: Bool) {
        let localWritten = vault.writeDeviceLocal(
            DeviceLocalVaultPayload(userId: userId, deviceId: deviceId, pairingCode: pairingCode)
        )
        vault.writeLegacyIosCredentials(service: keychainService, userId: userId, deviceId: deviceId, pairingCode: pairingCode)
        if localWritten {
            defaults.set(false, forKey: RecoveryKey.vaultDeviceLocalPendingWrite)
            defaults.set(true, forKey: RecoveryKey.vaultBackfillCompleted)
        } else if case .unavailable = vault.probeDeviceLocal() {
            // Unsigned test runner or missing entitlement: vault is unavailable rather than transiently failing.
            defaults.set(false, forKey: RecoveryKey.vaultDeviceLocalPendingWrite)
        } else {
            defaults.set(true, forKey: RecoveryKey.vaultDeviceLocalPendingWrite)
        }

        guard let code = pairingCode, !code.isEmpty else {
            defaults.set(false, forKey: RecoveryKey.vaultAccountCloudPendingWrite)
            defaults.set(false, forKey: RecoveryKey.vaultAllowCloudOverwritePending)
            return
        }
        switch vault.probeAccountCloud() {
        case .notFound:
            if vault.writeAccountCloud(AccountCloudVaultPayload(userId: userId, pairingCode: code)) {
                defaults.set(false, forKey: RecoveryKey.vaultAccountCloudPendingWrite)
                defaults.set(false, forKey: RecoveryKey.vaultAllowCloudOverwritePending)
            } else if case .unavailable = vault.probeAccountCloud() {
                defaults.set(false, forKey: RecoveryKey.vaultAccountCloudPendingWrite)
                defaults.set(false, forKey: RecoveryKey.vaultAllowCloudOverwritePending)
            } else {
                defaults.set(true, forKey: RecoveryKey.vaultAccountCloudPendingWrite)
                defaults.set(allowCloudOverwriteForDifferentUser, forKey: RecoveryKey.vaultAllowCloudOverwritePending)
            }
        case .found(let existing):
            if existing.userId.caseInsensitiveCompare(userId) == .orderedSame || allowCloudOverwriteForDifferentUser {
                if vault.writeAccountCloud(AccountCloudVaultPayload(userId: userId, pairingCode: code)) {
                    defaults.set(false, forKey: RecoveryKey.vaultAccountCloudPendingWrite)
                    defaults.set(false, forKey: RecoveryKey.vaultAllowCloudOverwritePending)
                } else {
                    defaults.set(true, forKey: RecoveryKey.vaultAccountCloudPendingWrite)
                    defaults.set(allowCloudOverwriteForDifferentUser, forKey: RecoveryKey.vaultAllowCloudOverwritePending)
                }
            } else {
                defaults.set(false, forKey: RecoveryKey.vaultAccountCloudPendingWrite)
                defaults.set(false, forKey: RecoveryKey.vaultAllowCloudOverwritePending)
            }
        case .temporarilyUnreadable:
            defaults.set(true, forKey: RecoveryKey.vaultAccountCloudPendingWrite)
            defaults.set(allowCloudOverwriteForDifferentUser, forKey: RecoveryKey.vaultAllowCloudOverwritePending)
        case .unavailable:
            defaults.set(false, forKey: RecoveryKey.vaultAccountCloudPendingWrite)
            defaults.set(false, forKey: RecoveryKey.vaultAllowCloudOverwritePending)
        }
    }

    public func saveProfile(nickname: String?, personaKey: PersonaKey?) {
        let trimmed = nickname?.trimmingCharacters(in: .whitespacesAndNewlines)
        if let trimmed, !trimmed.isEmpty {
            defaults.set(trimmed, forKey: "ottline.v2.nickname")
        } else {
            defaults.removeObject(forKey: "ottline.v2.nickname")
        }
        if let personaKey {
            defaults.set(personaKey.rawValue, forKey: "ottline.v2.persona_key")
        } else {
            defaults.removeObject(forKey: "ottline.v2.persona_key")
        }
        reload()
    }

    private func deleteDeviceLocalTrackingFailure() {
        defaults.set(false, forKey: RecoveryKey.vaultDeviceLocalPendingWrite)
        defaults.set(false, forKey: RecoveryKey.vaultAccountCloudPendingWrite)
        defaults.set(false, forKey: RecoveryKey.vaultAllowCloudOverwritePending)
        let deleted = vault.deleteDeviceLocal()
        vault.deleteLegacyIosCredentials(service: keychainService)
        if deleted {
            defaults.set(false, forKey: RecoveryKey.vaultDeletePending)
            defaults.removeObject(forKey: RecoveryKey.boundHardwareId)
        } else if case .unavailable = vault.probeDeviceLocal() {
            defaults.set(false, forKey: RecoveryKey.vaultDeletePending)
            defaults.removeObject(forKey: RecoveryKey.boundHardwareId)
        } else {
            defaults.set(true, forKey: RecoveryKey.vaultDeletePending)
            if let hw = currentHardwareBindingId {
                defaults.set(hw, forKey: RecoveryKey.boundHardwareId)
            }
        }
    }

    /// Clears the active session (defaults + this-device vault). `account_cloud` is preserved.
    public func clearAccountSession() {
        removeSessionKeys(includeProfile: true)
        clearRecoveryProgressKeys()
        deleteDeviceLocalTrackingFailure()
        finishSessionReset()
    }

    /// 'Reset local data': clears this device only and suppresses silent restore on this install.
    /// The cloud key used by the user's other Apple devices is never touched.
    public func performLocalDeviceReset() {
        removeSessionKeys(includeProfile: true)
        clearRecoveryProgressKeys()
        deleteDeviceLocalTrackingFailure()
        defaults.set(true, forKey: RecoveryKey.localResetSuppressed)
        finishSessionReset()
    }

    /// Called only after `DELETE /api/auth/account` returned 2xx for `deletedUserId`.
    public func purgeConfirmedDeletedAccount(deletedUserId: String) {
        removeSessionKeys(includeProfile: true)
        clearRecoveryProgressKeys()
        deleteDeviceLocalTrackingFailure()
        if case .found(let cloud) = vault.probeAccountCloud(),
           cloud.userId.caseInsensitiveCompare(deletedUserId) == .orderedSame {
            _ = vault.deleteAccountCloud()
        }
        defaults.set(false, forKey: RecoveryKey.localResetSuppressed)
        defaults.removeObject(forKey: RecoveryKey.dismissedCloudUserId)
        finishSessionReset()
    }

    /// Session values that arrived via backup/device transfer without same-device evidence.
    /// They are dropped without touching any vault or setting the reset suppression flag.
    public func quarantineUnverifiedTransferredSession() {
        removeSessionKeys(includeProfile: true)
        defaults.removeObject(forKey: RecoveryKey.pendingFullPull)
        defaults.removeObject(forKey: RecoveryKey.reconnectSyncPending)
        defaults.removeObject(forKey: RecoveryKey.outboxOwnerUserId)
        defaults.removeObject(forKey: RecoveryKey.vaultBackfillCompleted)
        defaults.removeObject(forKey: RecoveryKey.vaultDeviceLocalPendingWrite)
        defaults.removeObject(forKey: RecoveryKey.vaultAccountCloudPendingWrite)
        defaults.removeObject(forKey: RecoveryKey.vaultAllowCloudOverwritePending)
        defaults.removeObject(forKey: RecoveryKey.vaultDeletePending)
        defaults.removeObject(forKey: RecoveryKey.boundHardwareId)
        finishSessionReset()
    }

    /// The server rejected this device. Stop using its credentials, keep local records/outbox and the cloud key.
    public func markAuthRevoked(userId: String?, pairingCode: String?) {
        defaults.removeObject(forKey: "ottline.v2.user_id")
        defaults.removeObject(forKey: "ottline.v2.device_id")
        defaults.removeObject(forKey: "ottline.v2.pairing_code")
        groupDefaults?.removeObject(forKey: "ottline.v2.user_id")
        groupDefaults?.removeObject(forKey: "ottline.v2.device_id")
        defaults.removeObject(forKey: "ottline.v2.last_sync_since")
        defaults.removeObject(forKey: "ottline.v2.last_sync_user_id")
        deleteDeviceLocalTrackingFailure()
        defaults.removeObject(forKey: RecoveryKey.reconnectSyncPending)
        if let uid = Self.nonEmpty(userId) {
            defaults.set(uid, forKey: RecoveryKey.authRevokedUserId)
        }
        if let code = Self.nonEmpty(pairingCode) {
            defaults.set(code, forKey: RecoveryKey.authRevokedPairingCode)
        }
        reload()
    }

    public func setPendingFullPull(_ value: Bool) {
        defaults.set(value, forKey: RecoveryKey.pendingFullPull)
        reload()
    }

    public func setReconnectSyncPending(_ value: Bool) {
        defaults.set(value, forKey: RecoveryKey.reconnectSyncPending)
        reload()
    }

    public func setVaultReadDeferred(_ value: Bool) {
        defaults.set(value, forKey: RecoveryKey.vaultReadDeferred)
        reload()
    }

    public func setDismissedCloudUserId(_ userId: String?) {
        if let uid = Self.nonEmpty(userId) {
            defaults.set(uid, forKey: RecoveryKey.dismissedCloudUserId)
        } else {
            defaults.removeObject(forKey: RecoveryKey.dismissedCloudUserId)
        }
        reload()
    }

    public func setOutboxOwnerUserId(_ userId: String?) {
        if let uid = Self.nonEmpty(userId) {
            defaults.set(uid, forKey: RecoveryKey.outboxOwnerUserId)
        } else {
            defaults.removeObject(forKey: RecoveryKey.outboxOwnerUserId)
        }
        reload()
    }

    public func setVaultBackfillCompleted(_ value: Bool) {
        defaults.set(value, forKey: RecoveryKey.vaultBackfillCompleted)
        reload()
    }

    public func setRecoveryCandidate(userId: String?, pairingCode: String?, lookupDeviceId: String? = nil) {
        let resolvedUserId = Self.nonEmpty(userId)
        let resolvedCode = resolvedUserId != nil ? Self.nonEmpty(pairingCode) : nil
        let resolvedLookupDeviceId = (resolvedUserId != nil && resolvedCode == nil) ? Self.nonEmpty(lookupDeviceId) : nil
        if let uid = resolvedUserId {
            defaults.set(uid, forKey: RecoveryKey.recoveryCandidateUserId)
        } else {
            defaults.removeObject(forKey: RecoveryKey.recoveryCandidateUserId)
        }
        if let code = resolvedCode {
            defaults.set(code, forKey: RecoveryKey.recoveryCandidatePairingCode)
        } else {
            defaults.removeObject(forKey: RecoveryKey.recoveryCandidatePairingCode)
        }
        if let did = resolvedLookupDeviceId {
            defaults.set(did, forKey: RecoveryKey.recoveryCandidateLookupDeviceId)
        } else {
            defaults.removeObject(forKey: RecoveryKey.recoveryCandidateLookupDeviceId)
        }
        reload()
    }

    /// Mirrors the active session into the vaults (update backfill) without changing defaults.
    public func backfillVaultsFromActiveSession() {
        let snap = snapshot
        guard !snap.vaultReadDeferred,
              let uid = snap.userId, !uid.isEmpty,
              let did = snap.deviceId, !did.isEmpty else { return }
        if let hw = currentHardwareBindingId {
            defaults.set(hw, forKey: RecoveryKey.boundHardwareId)
        }
        writeVaults(
            userId: uid,
            deviceId: did,
            pairingCode: Self.nonEmpty(snap.pairingCode),
            allowCloudOverwriteForDifferentUser: snap.vaultAllowCloudOverwritePending
        )
        reload()
    }

    /// Retries any keychain write or delete that transiently failed earlier on this device.
    public func retryPendingVaultOperationsIfNeeded() {
        let snap = snapshot
        // Never write or delete vaults while vault reads are deferred or for settings not verified on this hardware.
        guard !snap.vaultReadDeferred, isBoundToCurrentHardware else { return }

        if snap.vaultDeletePending {
            let deleted = vault.deleteDeviceLocal()
            let unavailable: Bool = {
                if case .unavailable = vault.probeDeviceLocal() { return true }
                return false
            }()
            if deleted || unavailable {
                defaults.set(false, forKey: RecoveryKey.vaultDeletePending)
                let noActive = Self.nonEmpty(snap.userId) == nil || Self.nonEmpty(snap.deviceId) == nil
                if noActive {
                    defaults.removeObject(forKey: RecoveryKey.boundHardwareId)
                }
                reload()
            }
        }
        let refreshed = snapshot
        guard !refreshed.vaultReadDeferred,
              isBoundToCurrentHardware,
              let uid = Self.nonEmpty(refreshed.userId),
              let did = Self.nonEmpty(refreshed.deviceId) else { return }
        if refreshed.vaultDeviceLocalPendingWrite || refreshed.vaultAccountCloudPendingWrite {
            writeVaults(
                userId: uid,
                deviceId: did,
                pairingCode: Self.nonEmpty(refreshed.pairingCode),
                allowCloudOverwriteForDifferentUser: refreshed.vaultAllowCloudOverwritePending
            )
            reload()
        }
    }

    private func removeSessionKeys(includeProfile: Bool) {
        defaults.removeObject(forKey: "ottline.v2.user_id")
        defaults.removeObject(forKey: "ottline.v2.device_id")
        defaults.removeObject(forKey: "ottline.v2.pairing_code")
        groupDefaults?.removeObject(forKey: "ottline.v2.user_id")
        groupDefaults?.removeObject(forKey: "ottline.v2.device_id")
        if includeProfile {
            defaults.removeObject(forKey: "ottline.v2.nickname")
            defaults.removeObject(forKey: "ottline.v2.persona_key")
        }
        defaults.removeObject(forKey: "ottline.v2.last_sync_since")
        defaults.removeObject(forKey: "ottline.v2.last_sync_user_id")
        defaults.set(false, forKey: "ottline.v2.single_device_reminder_shown")
        defaults.removeObject(forKey: Self.pendingRecommendationRequestsKey)
    }

    private func clearRecoveryProgressKeys() {
        defaults.removeObject(forKey: RecoveryKey.pendingFullPull)
        defaults.removeObject(forKey: RecoveryKey.reconnectSyncPending)
        defaults.removeObject(forKey: RecoveryKey.vaultReadDeferred)
        defaults.removeObject(forKey: RecoveryKey.authRevokedUserId)
        defaults.removeObject(forKey: RecoveryKey.authRevokedPairingCode)
        defaults.removeObject(forKey: RecoveryKey.outboxOwnerUserId)
        defaults.removeObject(forKey: RecoveryKey.recoveryCandidateUserId)
        defaults.removeObject(forKey: RecoveryKey.recoveryCandidatePairingCode)
        defaults.removeObject(forKey: RecoveryKey.recoveryCandidateLookupDeviceId)
    }

    private func finishSessionReset() {
        let dismissedChanged: Bool = stateLock.withLock {
            let prev = _activationDismissedInSession
            _activationDismissedInSession = false
            return prev != false
        }
        reload()
        if dismissedChanged {
            publishChange()
        }
    }

    public func dismissActivationForSession() {
        let changed: Bool = stateLock.withLock {
            if _activationDismissedInSession { return false }
            _activationDismissedInSession = true
            return true
        }
        if changed {
            publishChange()
        }
    }

    public func setLocale(_ locale: String) {
        let normalized = locale == "en" ? "en" : "ko"
        defaults.set(normalized, forKey: "ottline.v2.locale")
        groupDefaults?.set(normalized, forKey: "ottline.v2.locale")
        reload()
    }

    public func setThemeMode(_ mode: ThemeMode) {
        defaults.set(mode.rawValue, forKey: "ottline.v2.theme_mode")
        reload()
    }

    public func setApiBaseUrl(_ url: String) {
        let cleaned = url.trimmingCharacters(in: .whitespacesAndNewlines)
            .trimmingCharacters(in: CharacterSet(charactersIn: "/"))
        defaults.set(cleaned.isEmpty ? Self.productionApiBaseUrl : cleaned, forKey: "ottline.v2.api_base_url")
        reload()
    }

    public func setLastSyncSince(_ since: String?, userId: String? = nil) {
        if let since, !since.isEmpty {
            defaults.set(since, forKey: "ottline.v2.last_sync_since")
        } else {
            defaults.removeObject(forKey: "ottline.v2.last_sync_since")
        }
        if let userId, !userId.isEmpty {
            defaults.set(userId, forKey: "ottline.v2.last_sync_user_id")
        } else if since == nil {
            defaults.removeObject(forKey: "ottline.v2.last_sync_user_id")
        }
        reload()
    }

    public func setAnalyticsClientId(_ id: String) {
        guard !id.isEmpty else { return }
        defaults.set(id, forKey: "ottline.v2.analytics_client_id")
        Self.writeKeychain(service: keychainService, key: "analytics_client_id", value: id)
        reload()
    }

    public func addCustomPlatform(_ platform: String, isBook: Bool) {
        let trimmed = platform.trimmingCharacters(in: .whitespacesAndNewlines)
        guard !trimmed.isEmpty else { return }
        let key = isBook ? "ottline.v2.custom_book_platforms" : "ottline.v2.custom_video_platforms"
        var current = defaults.stringArray(forKey: key) ?? []
        if !current.contains(where: { $0.caseInsensitiveCompare(trimmed) == .orderedSame }) {
            current.insert(trimmed, at: 0)
            defaults.set(Array(current.prefix(12)), forKey: key)
            reload()
        }
    }

    public func markSingleDeviceReminderShown() {
        defaults.set(true, forKey: "ottline.v2.single_device_reminder_shown")
        reload()
    }

    public func setRecapNotificationsEnabled(_ enabled: Bool) {
        defaults.set(enabled, forKey: "ottline.v2.recap_notifications_enabled")
        reload()
    }

    public func setEveningReminder(enabled: Bool, hour: Int? = nil, minute: Int? = nil) {
        defaults.set(enabled, forKey: "ottline.v2.evening_reminder_enabled")
        if let hour {
            defaults.set(min(max(hour, 0), 23), forKey: "ottline.v2.evening_reminder_hour")
        }
        if let minute {
            defaults.set(min(max(minute, 0), 59), forKey: "ottline.v2.evening_reminder_minute")
        }
        reload()
    }

    public func setMacosMenuBarEnabled(_ enabled: Bool) {
        if snapshot.macosMenuBarEnabled == enabled {
            return
        }
        defaults.set(enabled, forKey: "ottline.v2.macos_menubar_enabled")
        reload()
    }

    // MARK: - Share Extension App Group Queue & URL Handoff

    public func enqueueSharedExtensionLog(_ entry: SharedExtensionLogEntry) {
        let store = groupDefaults ?? defaults
        var items: [SharedExtensionLogEntry] = []
        if let existingData = store.data(forKey: Self.sharedExtensionQueueKey),
           let decoded = try? JSONDecoder().decode([SharedExtensionLogEntry].self, from: existingData) {
            items = decoded
        }
        items.removeAll { $0.id == entry.id }
        items.append(entry)
        if let encoded = try? JSONEncoder().encode(items) {
            store.set(encoded, forKey: Self.sharedExtensionQueueKey)
        }
    }

    public func consumeSharedExtensionLogs() -> [SharedExtensionLogEntry] {
        let store = groupDefaults ?? defaults
        guard let existingData = store.data(forKey: Self.sharedExtensionQueueKey),
              let decoded = try? JSONDecoder().decode([SharedExtensionLogEntry].self, from: existingData) else {
            return []
        }
        store.removeObject(forKey: Self.sharedExtensionQueueKey)
        return decoded
    }

    public func setSharedExtensionPendingUrl(_ urlString: String?) {
        let store = groupDefaults ?? defaults
        if let urlString, !urlString.isEmpty {
            store.set(urlString, forKey: Self.sharedExtensionPendingUrlKey)
        } else {
            store.removeObject(forKey: Self.sharedExtensionPendingUrlKey)
        }
    }

    public func consumeSharedExtensionPendingUrl() -> URL? {
        let store = groupDefaults ?? defaults
        guard let raw = store.string(forKey: Self.sharedExtensionPendingUrlKey),
              !raw.isEmpty else {
            return nil
        }
        store.removeObject(forKey: Self.sharedExtensionPendingUrlKey)
        return URL(string: raw)
    }

    public func setHomeSelectedMonth(_ monthKey: String) {
        defaults.set(monthKey, forKey: "ottline.v2.home_selected_month")
        reload()
    }

    public func markLegacyMigrationCompleted() {
        defaults.set(true, forKey: "ottline.v2.legacy_migration_completed")
        reload()
    }

    public func dismissedNextWatchSignatures() -> Set<String> {
        Set(defaults.stringArray(forKey: "ottline.v2.dismissed_next_watch") ?? [])
    }

    public func dismissNextWatchRecommendation(signature: String) {
        var set = dismissedNextWatchSignatures()
        set.insert(signature)
        defaults.set(Array(set), forKey: "ottline.v2.dismissed_next_watch")
    }

    public func isRecapNoticeDismissed(key: String) -> Bool {
        defaults.bool(forKey: "ottline.v2.recapNotice.dismissed.\(key)")
    }

    public func setRecapNoticeDismissed(key: String, dismissed: Bool = true) {
        defaults.set(dismissed, forKey: "ottline.v2.recapNotice.dismissed.\(key)")
        reload()
    }

    // MARK: - Durable Pending Recommendation Request IDs (per account & locale)

    private static let pendingRecommendationRequestsKey = "ottline.v2.pending_recommendation_requests"

    private static func recommendationScopeKey(userId: String, locale: String) -> String {
        let trimmedUser = userId.trimmingCharacters(in: .whitespacesAndNewlines).lowercased()
        let normalizedLocale = locale.trimmingCharacters(in: .whitespacesAndNewlines).lowercased().hasPrefix("ko") ? "ko" : "en"
        return "\(trimmedUser)|\(normalizedLocale)"
    }

    public func pendingRecommendationRequestId(userId: String, locale: String) -> String? {
        let trimmedUser = userId.trimmingCharacters(in: .whitespacesAndNewlines)
        guard !trimmedUser.isEmpty else { return nil }
        let map = defaults.dictionary(forKey: Self.pendingRecommendationRequestsKey) as? [String: String] ?? [:]
        let key = Self.recommendationScopeKey(userId: trimmedUser, locale: locale)
        let raw = map[key]?.trimmingCharacters(in: .whitespacesAndNewlines)
        return (raw?.isEmpty == false) ? raw : nil
    }

    public func setPendingRecommendationRequestId(_ requestId: String?, userId: String, locale: String) {
        let trimmedUser = userId.trimmingCharacters(in: .whitespacesAndNewlines)
        guard !trimmedUser.isEmpty else { return }
        var map = defaults.dictionary(forKey: Self.pendingRecommendationRequestsKey) as? [String: String] ?? [:]
        let key = Self.recommendationScopeKey(userId: trimmedUser, locale: locale)
        if let trimmed = requestId?.trimmingCharacters(in: .whitespacesAndNewlines), !trimmed.isEmpty {
            map[key] = trimmed
        } else {
            map.removeValue(forKey: key)
        }
        defaults.set(map, forKey: Self.pendingRecommendationRequestsKey)
    }

    public func clearPendingRecommendationRequests() {
        defaults.removeObject(forKey: Self.pendingRecommendationRequestsKey)
    }

    // MARK: - Widget Snapshot Sync

    public func updateWidgetSnapshot(from logs: [WatchLog]) {
        let isEn = snapshot.locale == "en"
        let currentMonthKey = RecordDate.monthKey(nil)
        let thisMonthCount = logs.filter {
            $0.status == .done &&
            RecordDate.monthKey($0.watchedAt.isEmpty ? $0.createdAt : $0.watchedAt) == currentMonthKey
        }.count

        let monthPart = RecordDate.formatMonthShortPart(currentMonthKey, locale: snapshot.locale)
        let monthBadge: String = {
            if thisMonthCount > 0 {
                return isEn ? "\(monthPart) · \(thisMonthCount)" : "\(monthPart) · \(thisMonthCount)편"
            }
            return isEn ? "Timeline" : "타임라인"
        }()

        let inProgressCount = logs.filter { $0.status == .inProgress }.count
        let heroLog = logs.first(where: { $0.status == .inProgress }) ?? logs.first
        let continueItem: SharedWidgetSnapshot.ContinueItem? = heroLog.map { log in
            let isBook = log.title.type == .book
            let isInProgress = log.status == .inProgress
            let statusBadge: String = {
                switch log.status {
                case .inProgress: return isEn ? (isBook ? "Reading" : "Watching") : (isBook ? "읽는 중" : "보는 중")
                case .wishlist: return isEn ? "Saved" : (isBook ? "읽고 싶어요" : "보고 싶어요")
                case .done: return isEn ? (isBook ? "Read" : "Watched") : (isBook ? "읽었어요" : "봤어요")
                }
            }()
            var metaParts: [String] = []
            if let ott = log.ott?.trimmingCharacters(in: .whitespacesAndNewlines), !ott.isEmpty {
                metaParts.append(ott)
            }
            if isBook, let author = log.title.author?.trimmingCharacters(in: .whitespacesAndNewlines), !author.isEmpty {
                metaParts.append(author)
            } else if let s = log.seasonNumber {
                metaParts.append(isEn ? "S\(s)" : "시즌 \(s)")
            }
            if metaParts.isEmpty, let y = log.title.year {
                metaParts.append(String(y))
            }
            let rawNote = log.spoiler ? "" : (log.note?.trimmingCharacters(in: .whitespacesAndNewlines) ?? "")
            let noteSnippet: String = {
                if !rawNote.isEmpty { return rawNote.replacingOccurrences(of: "\n", with: " ") }
                if isInProgress {
                    return isEn ? "Tap to update status or leave a quick note" : "탭해서 감상 상태를 바꾸거나 메모를 이어 남겨보세요"
                }
                return isEn ? "Tap to revisit or refine this memory" : "탭해서 남긴 기록을 돌아보거나 다듬어보세요"
            }()

            return SharedWidgetSnapshot.ContinueItem(
                titleId: log.title.id,
                titleName: log.title.name,
                isBook: isBook,
                isInProgress: isInProgress,
                statusBadge: statusBadge,
                metaText: metaParts.joined(separator: " · "),
                noteSnippet: noteSnippet
            )
        }

        let recentItems: [SharedWidgetSnapshot.RecentItem] = logs
            .filter { $0.id != heroLog?.id }
            .prefix(2)
            .map { log in
                let isBook = log.title.type == .book
                let statusLabel: String = {
                    switch log.status {
                    case .inProgress: return isEn ? (isBook ? "Reading" : "Watching") : (isBook ? "읽는 중" : "보는 중")
                    case .wishlist: return isEn ? "Saved" : (isBook ? "읽고 싶어요" : "보고 싶어요")
                    case .done: return isEn ? (isBook ? "Read" : "Watched") : (isBook ? "읽었어요" : "봤어요")
                    }
                }()
                return SharedWidgetSnapshot.RecentItem(
                    titleId: log.title.id,
                    titleName: log.title.name,
                    statusLabel: statusLabel
                )
            }

        let widgetSnap = SharedWidgetSnapshot(
            isEnglish: isEn,
            monthBadge: monthBadge,
            inProgressCount: inProgressCount,
            thisMonthDoneCount: thisMonthCount,
            totalLogCount: logs.count,
            continueItem: continueItem,
            recentItems: recentItems
        )
        if let encoded = try? JSONEncoder().encode(widgetSnap) {
            groupDefaults?.set(encoded, forKey: Self.widgetSnapshotKey)
            defaults.set(encoded, forKey: Self.widgetSnapshotKey)
        }
        #if canImport(WidgetKit)
        WidgetCenter.shared.reloadAllTimelines()
        #endif
    }

    // MARK: - Keychain Helpers

    private static func readKeychain(service: String, key: String) -> String? {
        #if os(macOS)
        return nil
        #else
        let query: [String: Any] = [
            kSecClass as String: kSecClassGenericPassword,
            kSecAttrService as String: service,
            kSecAttrAccount as String: key,
            kSecReturnData as String: true,
            kSecMatchLimit as String: kSecMatchLimitOne
        ]
        var result: AnyObject?
        let status = SecItemCopyMatching(query as CFDictionary, &result)
        guard status == errSecSuccess, let data = result as? Data else { return nil }
        return String(data: data, encoding: .utf8)
        #endif
    }

    private static func writeKeychain(service: String, key: String, value: String) {
        #if os(macOS)
        return
        #else
        guard let data = value.data(using: .utf8) else { return }
        let query: [String: Any] = [
            kSecClass as String: kSecClassGenericPassword,
            kSecAttrService as String: service,
            kSecAttrAccount as String: key
        ]
        SecItemDelete(query as CFDictionary)
        var addQuery = query
        addQuery[kSecValueData as String] = data
        addQuery[kSecAttrAccessible as String] = kSecAttrAccessibleAfterFirstUnlockThisDeviceOnly
        SecItemAdd(addQuery as CFDictionary, nil)
        #endif
    }

    private static func deleteKeychain(service: String, key: String) {
        #if os(macOS)
        return
        #else
        let query: [String: Any] = [
            kSecClass as String: kSecClassGenericPassword,
            kSecAttrService as String: service,
            kSecAttrAccount as String: key
        ]
        SecItemDelete(query as CFDictionary)
        #endif
    }
}
