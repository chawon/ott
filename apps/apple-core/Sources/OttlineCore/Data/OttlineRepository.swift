import Foundation
import Combine
#if canImport(UIKit)
import UIKit
#endif

public enum SyncStatus: String, Sendable {
    case idle = "IDLE"
    case syncing = "SYNCING"
    case failed = "FAILED"
}

public struct SyncState: Equatable, Sendable {
    public var status: SyncStatus
    public var lastSyncedAt: String?
    public var errorMessage: String?

    public init(status: SyncStatus = .idle, lastSyncedAt: String? = nil, errorMessage: String? = nil) {
        self.status = status
        self.lastSyncedAt = lastSyncedAt
        self.errorMessage = errorMessage
    }
}

// MARK: - Reinstall / Device-Change Recovery Prompt (#237)

public enum RecoveryPromptSource: String, Equatable, Sendable {
    /// A cloud recovery key (or transferred settings) was found on a device without a verified session.
    case cloudNewDevice
    /// The server rejected this device (unlinked while the app was away). Sync is halted.
    case authRevoked
}

public enum RecoveryPromptErrorKind: String, Equatable, Sendable {
    case network
    case invalidCode
}

public struct RecoveryPromptState: Equatable, Identifiable, Sendable {
    public var source: RecoveryPromptSource
    public var candidateUserId: String?
    public var pairingCode: String?
    /// True when no local/cloud pairing code exists yet, but a quarantined legacy session can fetch it on confirm.
    public var canResolveCodeOnline: Bool
    public var isBusy: Bool
    public var errorKind: RecoveryPromptErrorKind?

    public var id: String { "\(source.rawValue):\(candidateUserId ?? "-")" }
    public var hasPairingCode: Bool { !(pairingCode ?? "").isEmpty }

    public init(
        source: RecoveryPromptSource,
        candidateUserId: String?,
        pairingCode: String?,
        canResolveCodeOnline: Bool = false,
        isBusy: Bool = false,
        errorKind: RecoveryPromptErrorKind? = nil
    ) {
        self.source = source
        self.candidateUserId = candidateUserId
        self.pairingCode = pairingCode
        self.canResolveCodeOnline = canResolveCodeOnline
        self.isBusy = isBusy
        self.errorKind = errorKind
    }
}

public final class OttlineRepository: ObservableObject, @unchecked Sendable {
    public let db: OttlineDatabase
    public let prefs: AppPreferences
    public let api: OttlineApiClient
    public private(set) var calendarCoordinator: TimelineCalendarCoordinator!

    private let stateLock = NSLock()
    private var _logs: [WatchLog] = []
    private var _logSyncStatuses: [String: String] = [:]
    private var _outboxCount: Int = 0
    private var _bookClassifications: [String: BookClassificationItemDto] = [:]
    private var _syncState: SyncState = SyncState()
    private var _recoveryPrompt: RecoveryPromptState?
    private var _isVaultUnavailable: Bool = false
    private var _shouldShowSingleDeviceRecoveryReminder: Bool = false
    private var singleDeviceCheckDone: Bool = false
    private var pendingChangeNotify: Bool = false

    public var logs: [WatchLog] { stateLock.withLock { _logs } }
    public var logSyncStatuses: [String: String] { stateLock.withLock { _logSyncStatuses } }
    public var outboxCount: Int { stateLock.withLock { _outboxCount } }
    public var bookClassifications: [String: BookClassificationItemDto] { stateLock.withLock { _bookClassifications } }
    public var syncState: SyncState { stateLock.withLock { _syncState } }
    /// One-time recovery confirmation to present (new Apple device, transferred settings, or revoked device).
    public var recoveryPrompt: RecoveryPromptState? { stateLock.withLock { _recoveryPrompt } }
    /// The OS keychain vault cannot be used here (unsigned build, missing entitlement).
    public var isVaultUnavailable: Bool { stateLock.withLock { _isVaultUnavailable } }
    /// This device was unlinked by the server; local records are kept until the user reconnects.
    public var isAuthRevokedPendingReconnect: Bool { !(prefs.snapshot.authRevokedUserId ?? "").isEmpty }
    /// Show the one-time recovery card reminder (single linked device only).
    public var shouldShowSingleDeviceRecoveryReminder: Bool { stateLock.withLock { _shouldShowSingleDeviceRecoveryReminder } }

    private let syncLock = NSLock()
    private var isSyncingFlag = false
    private var pendingSyncRetryFlag = false
    private var syncWaiters: [CheckedContinuation<Bool?, Never>] = []
    var hasPendingSyncRetryForTesting: Bool {
        syncLock.withLock { pendingSyncRetryFlag && !syncWaiters.isEmpty }
    }
    private var appOpenTracked = false
    private var prefsCancellable: AnyCancellable?

    public static let appVersion = Bundle.main.infoDictionary?["CFBundleShortVersionString"] as? String ?? "2.0.0"
    public static let buildNumber = Bundle.main.infoDictionary?["CFBundleVersion"] as? String ?? "25"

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

    private func updateSyncState(_ next: SyncState) {
        let changed: Bool = stateLock.withLock {
            if _syncState == next { return false }
            _syncState = next
            return true
        }
        if changed {
            publishChange()
        }
    }

    public init(db: OttlineDatabase, prefs: AppPreferences, api: OttlineApiClient) {
        self.db = db
        self.prefs = prefs
        self.api = api

        self.prefsCancellable = prefs.objectWillChange.sink { [weak self] _ in
            self?.publishChange()
        }

        // Seamless v1 -> v2 migration on first startup
        LegacyIosMigrator.runMigrationIfNeeded(prefs: prefs, db: db)

        // Same-device reinstall restore, update backfill, and new-device / transferred-settings detection (#237)
        reconcileStartupRecoveryState()

        self.api.onAuthRevoked = { [weak self] in
            self?.handleServerDeviceUnlinked()
        }

        self.calendarCoordinator = TimelineCalendarCoordinator(
            db: db,
            prefs: prefs,
            api: api,
            isAccountProtected: { [weak self] in
                guard let self else { return true }
                return self.isBlockingAnonymousRegistration
            },
            upsertLogsFromServerPage: { [weak self] items in
                self?.upsertLogsFromServerPage(items, notifyCalendar: false)
            }
        )

        reloadFromLocalDb(notifyCalendar: false)
    }

    public func reloadFromLocalDb(notifyCalendar: Bool = true) {
        let activeLogs = db.getActiveLogs()
        let statuses = db.getLogSyncStatuses()
        let count = db.outboxCount()
        let cls = db.getAllBookClassifications()
        stateLock.withLock {
            self._logs = activeLogs
            self._logSyncStatuses = statuses
            self._outboxCount = count
            self._bookClassifications = cls
        }
        publishChange()
        if notifyCalendar {
            calendarCoordinator?.notifyRecordsChanged()
        }
        prefs.updateWidgetSnapshot(from: activeLogs)
        SpotlightIndexManager.shared.syncLogs(activeLogs, locale: prefs.snapshot.locale)
        RecapNotificationManager.shared.refreshEveningReminderIfEnabled(logs: activeLogs, prefs: prefs)
    }

    public func initializeSessionAndSync() {
        Task {
            resolveDeferredVaultIfReadable()
            _ = await drainSharedExtensionQueue()
            if !appOpenTracked {
                appOpenTracked = true
                trackEvent("app_open")
            }
            if !prefs.snapshot.vaultReadDeferred {
                if !(prefs.snapshot.userId ?? "").isEmpty && !(prefs.snapshot.deviceId ?? "").isEmpty {
                    _ = await syncOutbox()
                    await refreshRecoveryHealthIfNeeded()
                } else if db.outboxCount() > 0 && !isBlockingAnonymousRegistration {
                    _ = try? await ensureAuthenticated()
                    _ = await syncOutbox()
                }
            }
        }
    }

    @discardableResult
    public func drainSharedExtensionQueue() async -> Int {
        let entries = prefs.consumeSharedExtensionLogs()
        guard !entries.isEmpty else { return 0 }
        for entry in entries {
            let draft = LogDraft(
                status: entry.status,
                rating: entry.rating,
                note: entry.note,
                spoiler: false,
                ott: entry.ott,
                watchedAt: entry.watchedAt,
                ratingIntent: entry.rating != nil ? .explicit : .preserveExisting
            )
            _ = await saveLogForTitle(
                candidateTitle: entry.title,
                draft: draft,
                existingLogId: entry.id,
                source: "ios_share_extension"
            )
        }
        return entries.count
    }

    public func triggerSyncAsync() {
        Task {
            _ = await syncOutbox()
        }
    }

    // MARK: - 1. Auth & Pairing

    @discardableResult
    public func ensureAuthenticated() async throws -> PreferencesSnapshot {
        resolveDeferredVaultIfReadable()
        let cur = prefs.snapshot
        if cur.vaultReadDeferred {
            throw ApiError(statusCode: 0, code: "recovery_pending", message: "Vault read deferred")
        }
        if let uid = cur.userId, !uid.isEmpty, let did = cur.deviceId, !did.isEmpty {
            return cur
        }
        // Never create an orphan anonymous account while a recovery decision or vault read is pending.
        if isBlockingAnonymousRegistration {
            throw ApiError(statusCode: 0, code: "recovery_pending", message: "Recovery decision pending")
        }
        let resp = try await api.createAnonymousSession(deviceName: Self.deviceDisplayName())
        prefs.saveAuth(
            userId: resp.userId,
            deviceId: resp.deviceId,
            pairingCode: resp.pairingCode,
            nickname: resp.nickname,
            personaKey: resp.personaKey
        )
        return prefs.snapshot
    }

    public struct BrowserHandoffOutcome: Equatable, Sendable {
        public let success: Bool
        public let message: String

        public init(success: Bool, message: String) {
            self.success = success
            self.message = message
        }
    }

    public func pairWithCode(_ code: String) async throws -> PairDeviceResponse {
        resolveDeferredVaultIfReadable()
        if prefs.snapshot.vaultReadDeferred {
            throw ApiError(statusCode: 0, code: "vault_read_deferred", message: "Vault read deferred")
        }
        let pendingRecoveryUserId = Self.nonEmpty(prefs.snapshot.authRevokedUserId)
            ?? Self.nonEmpty(prefs.snapshot.recoveryCandidateUserId)
        if pendingRecoveryUserId == nil,
           (prefs.snapshot.userId ?? "").isEmpty,
           !isBlockingAnonymousRegistration,
           (!db.getActiveLogs().isEmpty || db.outboxCount() > 0) {
            _ = try? await ensureAuthenticated()
        }
        let oldUserId = Self.nonEmpty(prefs.snapshot.userId) ?? pendingRecoveryUserId
        // Push any pending local outbox changes first so server can merge them safely
        if !(prefs.snapshot.userId ?? "").isEmpty && db.outboxCount() > 0 {
            _ = await syncOutbox()
        }
        // A revoked or unverified-recovery device connects with `{ code }` only so accounts are never merged automatically.
        let resp = pendingRecoveryUserId != nil
            ? try await api.pairWithoutMerge(code: code)
            : try await api.pairWithCode(code: code, deviceName: Self.deviceDisplayName())
        prefs.saveAuth(
            userId: resp.userId,
            deviceId: resp.deviceId,
            pairingCode: resp.pairingCode,
            nickname: resp.nickname,
            personaKey: resp.personaKey,
            allowCloudOverwriteForDifferentUser: true
        )
        let sameAccount = oldUserId.map { resp.userId.caseInsensitiveCompare($0) == .orderedSame } ?? false
        if !sameAccount {
            prefs.setLastSyncSince(nil, userId: nil)
            prefs.setOutboxOwnerUserId(nil)
            db.clearAllTables()
            calendarCoordinator?.onAccountCleared(clearedUserId: oldUserId)
            reloadFromLocalDb()
        } else if pendingRecoveryUserId != nil {
            prefs.setLastSyncSince(nil, userId: nil)
            prefs.setPendingFullPull(true)
            prefs.setReconnectSyncPending(true)
            if db.outboxCount() > 0, prefs.snapshot.outboxOwnerUserId == nil {
                prefs.setOutboxOwnerUserId(resp.userId)
            }
        }
        setRecoveryPrompt(nil)

        if let profile = try? await api.getProfile() {
            prefs.saveProfile(nickname: profile.nickname, personaKey: profile.personaKey)
        }

        if sameAccount && pendingRecoveryUserId != nil {
            _ = await syncOutbox()
        } else {
            try? await pullChangesInternal(forceFullPull: true)
        }
        reloadFromLocalDb()

        trackEvent("device_pair", properties: ["mergedLogsCount": String(resp.mergedLogsCount ?? 0)])
        return resp
    }

    public func buildBrowserHandoffStartUrl() -> URL? {
        var root = prefs.snapshot.apiBaseUrl
            .trimmingCharacters(in: .whitespacesAndNewlines)
            .trimmingCharacters(in: CharacterSet(charactersIn: "/"))
        if root.hasSuffix("/api") {
            root = String(root.dropLast(4))
        }
        let lang = prefs.snapshot.locale == "en" ? "en" : "ko"
        let ts = Int64(Date().timeIntervalSince1970 * 1000)
        return URL(string: "\(root)/\(lang)?native_handoff=1&ts=\(ts)")
    }

    @discardableResult
    public func importBrowserHandoff(_ handoff: ParsedBrowserHandoff) async -> BrowserHandoffOutcome {
        let locale = prefs.snapshot.locale

        if handoff.status?.lowercased() == "empty" {
            return BrowserHandoffOutcome(
                success: false,
                message: OttlineStrings.tr(
                    "열린 브라우저에 이전 기록이 없어요. 다른 브라우저로 시도하거나 8자리 연결 코드를 입력해 보세요.",
                    "No previous records were found in that browser. Try your other browser or enter your 8-character connection code.",
                    locale: locale
                )
            )
        }

        func restoreProfileIfEmpty(remote: UserProfileDto? = nil) {
            let currentNick = prefs.snapshot.nickname?.trimmingCharacters(in: .whitespacesAndNewlines)
            let remoteNick = remote?.nickname?.trimmingCharacters(in: .whitespacesAndNewlines)
            let handoffNick = handoff.nickname?.trimmingCharacters(in: .whitespacesAndNewlines)
            let resolvedNick: String? = {
                if let currentNick, !currentNick.isEmpty { return currentNick }
                if let remoteNick, !remoteNick.isEmpty { return remoteNick }
                if let handoffNick, !handoffNick.isEmpty { return handoffNick }
                return nil
            }()
            let resolvedPersona = prefs.snapshot.personaKey ?? remote?.personaKey ?? handoff.personaKey
            if resolvedNick != prefs.snapshot.nickname || resolvedPersona != prefs.snapshot.personaKey {
                prefs.saveProfile(nickname: resolvedNick, personaKey: resolvedPersona)
            }
        }

        if let curUid = prefs.snapshot.userId, !curUid.isEmpty,
           let handoffUid = handoff.userId,
           curUid.caseInsensitiveCompare(handoffUid) == .orderedSame,
           let curDid = prefs.snapshot.deviceId, !curDid.isEmpty {
            if (prefs.snapshot.pairingCode ?? "").isEmpty,
               let code = handoff.pairingCode, !code.isEmpty {
                prefs.saveAuth(
                    userId: curUid,
                    deviceId: curDid,
                    pairingCode: code,
                    nickname: prefs.snapshot.nickname ?? handoff.nickname,
                    personaKey: prefs.snapshot.personaKey ?? handoff.personaKey,
                    allowCloudOverwriteForDifferentUser: true
                )
            }
            restoreProfileIfEmpty()
            _ = await syncOutbox()
            try? await pullChangesInternal(forceFullPull: true)
            reloadFromLocalDb()
            return BrowserHandoffOutcome(
                success: true,
                message: OttlineStrings.tr(
                    "웹 브라우저 기록과 이미 연결되어 있어 최신 상태로 동기화했어요.",
                    "Your browser records are already linked and synced.",
                    locale: locale
                )
            )
        }

        var resolvedCode = handoff.pairingCode?.trimmingCharacters(in: .whitespacesAndNewlines).uppercased()
        var fetchedProfile: UserProfileDto?
        if (resolvedCode == nil || resolvedCode?.isEmpty == true),
           let uid = handoff.userId, let did = handoff.deviceId {
            fetchedProfile = try? await api.getProfile(overrideUserId: uid, overrideDeviceId: did)
            if let codeFromProfile = fetchedProfile?.pairingCode?.trimmingCharacters(in: .whitespacesAndNewlines).uppercased(),
               !codeFromProfile.isEmpty {
                resolvedCode = codeFromProfile
            }
        }

        if let code = resolvedCode, !code.isEmpty {
            let hadLocalLogs = !db.getActiveLogs().isEmpty
            do {
                _ = try await pairWithCode(code)
                restoreProfileIfEmpty(remote: fetchedProfile)
                trackEvent("login_success", properties: ["source": "native_handoff"])
                return BrowserHandoffOutcome(
                    success: true,
                    message: hadLocalLogs
                        ? OttlineStrings.tr(
                            "기존 기록과 현재 기기 기록을 연결했어요.",
                            "Connected and merged your previous records.",
                            locale: locale
                        )
                        : OttlineStrings.tr(
                            "웹 브라우저에서 쓰던 기록을 이어받았어요.",
                            "Connected your previous browser records.",
                            locale: locale
                        )
                )
            } catch {
                if handoff.userId == nil || handoff.deviceId == nil || !db.getActiveLogs().isEmpty {
                    return BrowserHandoffOutcome(
                        success: false,
                        message: OttlineStrings.tr(
                            "브라우저 기록 연결을 마치지 못했어요. 잠시 후 다시 시도하거나 8자리 연결 코드를 입력해 주세요.",
                            "Could not finish linking your browser records. Please try again or enter your 8-character connection code.",
                            locale: locale
                        )
                    )
                }
            }
        }

        if let uid = handoff.userId, let did = handoff.deviceId {
            if !db.getActiveLogs().isEmpty || db.outboxCount() > 0 {
                return BrowserHandoffOutcome(
                    success: false,
                    message: OttlineStrings.tr(
                        "이 기기에 이미 남겨둔 기록이 있어 바로 덮어쓰지 않았어요. 인터넷 연결을 확인하거나 브라우저의 8자리 연결 코드로 이어받아 주세요.",
                        "This device already has local records, so they were kept safe. Check your connection or enter your 8-character code from the browser to merge.",
                        locale: locale
                    )
                )
            }
            let previousUserId = prefs.snapshot.userId
            prefs.setLastSyncSince(nil, userId: nil)
            prefs.setOutboxOwnerUserId(nil)
            db.clearAllTables()
            calendarCoordinator?.onAccountCleared(clearedUserId: previousUserId)
            prefs.saveAuth(
                userId: uid,
                deviceId: did,
                pairingCode: nil,
                nickname: handoff.nickname,
                personaKey: handoff.personaKey,
                allowCloudOverwriteForDifferentUser: true
            )
            setRecoveryPrompt(nil)
            restoreProfileIfEmpty(remote: fetchedProfile)
            try? await pullChangesInternal(forceFullPull: true)
            reloadFromLocalDb()
            trackEvent("login_success", properties: ["source": "native_handoff_direct"])
            return BrowserHandoffOutcome(
                success: true,
                message: OttlineStrings.tr(
                    "웹 브라우저에서 쓰던 기록을 이어받았어요.",
                    "Connected your previous browser records.",
                    locale: locale
                )
            )
        }

        return BrowserHandoffOutcome(
            success: false,
            message: OttlineStrings.tr(
                "열린 브라우저에 이전 기록이 없어요. 다른 브라우저로 시도하거나 8자리 연결 코드를 입력해 보세요.",
                "No previous records were found in that browser. Try your other browser or enter your 8-character connection code.",
                locale: locale
            )
        )
    }

    public func unlinkAllDevices() async throws {
        try await api.unlinkAllDevices()
        resetLocalData()
    }

    /// 401/403 for the active device: halt sync without deleting local records, outbox, or the cloud key.
    private func handleServerDeviceUnlinked() {
        let snap = prefs.snapshot
        guard let uid = snap.userId, !uid.isEmpty else { return }
        if db.outboxCount() > 0, snap.outboxOwnerUserId == nil {
            prefs.setOutboxOwnerUserId(uid)
        }
        prefs.markAuthRevoked(userId: uid, pairingCode: snap.pairingCode)
        calendarCoordinator?.invalidateCheckedMonths()
        surfaceRevokedPromptIfNeeded()
        updateSyncState(SyncState(status: .idle))
        trackEvent("device_recovery_prompt", properties: ["source": RecoveryPromptSource.authRevoked.rawValue])
    }

    // MARK: - 1b. Reinstall & Device-Change Recovery (#237)

    private static func nonEmpty(_ raw: String?) -> String? {
        guard let trimmed = raw?.trimmingCharacters(in: .whitespacesAndNewlines), !trimmed.isEmpty else { return nil }
        return trimmed
    }

    private static func sameId(_ a: String?, _ b: String?) -> Bool {
        guard let a = nonEmpty(a), let b = nonEmpty(b) else { return false }
        return a.caseInsensitiveCompare(b) == .orderedSame
    }

    private func setRecoveryPrompt(_ next: RecoveryPromptState?) {
        let changed: Bool = stateLock.withLock {
            if _recoveryPrompt == next { return false }
            _recoveryPrompt = next
            return true
        }
        if changed { publishChange() }
    }

    private func setVaultUnavailable(_ value: Bool) {
        let changed: Bool = stateLock.withLock {
            if _isVaultUnavailable == value { return false }
            _isVaultUnavailable = value
            return true
        }
        if changed { publishChange() }
    }

    private func setShouldShowSingleDeviceReminder(_ value: Bool) {
        let changed: Bool = stateLock.withLock {
            if _shouldShowSingleDeviceRecoveryReminder == value { return false }
            _shouldShowSingleDeviceRecoveryReminder = value
            return true
        }
        if changed { publishChange() }
    }

    /// True while anonymous registration must not happen (vault unreadable, recovery choice pending, revoked device).
    public var isBlockingAnonymousRegistration: Bool {
        let snap = prefs.snapshot
        return snap.vaultReadDeferred
            || recoveryPrompt != nil
            || Self.nonEmpty(snap.authRevokedUserId) != nil
            || Self.nonEmpty(snap.recoveryCandidateUserId) != nil
    }

    /// Startup decision table (spec §3-3 invariant 2): active install → backfill; same-device reinstall → silent
    /// restore; transferred settings or cloud key on a new device → one-time prompt; revoked device → reconnect prompt.
    /// Startup reconciliation NEVER wipes local SQLite records, history, or outbox.
    func reconcileStartupRecoveryState() {
        let snap = prefs.snapshot
        let activeUid = Self.nonEmpty(snap.userId)
        let activeDid = Self.nonEmpty(snap.deviceId)
        let hasActiveSession = activeUid != nil && activeDid != nil

        let deviceVault = prefs.vault.probeDeviceLocal()
        // The transferred database still belongs to the pending account, even after relaunch.
        // Neither this device's keychain nor legacy iOS credentials may select a different owner.
        if !hasActiveSession, !snap.localResetSuppressed,
           Self.nonEmpty(snap.authRevokedUserId) == nil,
           Self.nonEmpty(snap.recoveryCandidateUserId) != nil {
            if case .temporarilyUnreadable = deviceVault {
                prefs.setVaultReadDeferred(true)
                return
            }
            if case .unavailable = deviceVault { setVaultUnavailable(true) }
            if snap.vaultReadDeferred { prefs.setVaultReadDeferred(false) }
            surfaceCloudPromptIfAvailable()
            return
        }

        switch deviceVault {
        case .unavailable:
            // Unsigned runners / missing entitlement: keep the existing local-only behavior.
            setVaultUnavailable(true)
            if !hasActiveSession {
                surfaceRevokedPromptIfNeeded()
            }

        case .temporarilyUnreadable:
            if hasActiveSession {
                // Keep a verified same-hardware session running; defer unverified containers until the vault is readable.
                if !prefs.isBoundToCurrentHardware {
                    prefs.setVaultReadDeferred(true)
                }
            } else if Self.nonEmpty(snap.authRevokedUserId) != nil {
                surfaceRevokedPromptIfNeeded()
            } else if !snap.localResetSuppressed {
                prefs.setVaultReadDeferred(true)
            }

        case .found(let local):
            if snap.vaultReadDeferred { prefs.setVaultReadDeferred(false) }
            if !hasActiveSession {
                if snap.localResetSuppressed || (snap.vaultDeletePending && prefs.isBoundToCurrentHardware) {
                    prefs.retryPendingVaultOperationsIfNeeded()
                    if snap.localResetSuppressed {
                        _ = prefs.vault.deleteDeviceLocal()
                    }
                    if Self.nonEmpty(snap.authRevokedUserId) != nil {
                        surfaceRevokedPromptIfNeeded()
                    } else if !snap.localResetSuppressed {
                        surfaceCloudPromptIfAvailable()
                    }
                } else if Self.nonEmpty(snap.authRevokedUserId) != nil {
                    surfaceRevokedPromptIfNeeded()
                } else {
                    restoreSameDeviceSession(userId: local.userId, deviceId: local.deviceId, pairingCode: local.pairingCode)
                }
            } else if Self.sameId(local.userId, activeUid) && Self.sameId(local.deviceId, activeDid) {
                prefs.stampCurrentHardwareBindingIfNeeded()
                if snap.vaultDeviceLocalPendingWrite
                    || snap.vaultAccountCloudPendingWrite
                    || !snap.vaultBackfillCompleted
                    || (Self.nonEmpty(snap.pairingCode) != nil && local.pairingCode == nil) {
                    prefs.backfillVaultsFromActiveSession()
                }
            } else if snap.vaultDeviceLocalPendingWrite && prefs.isBoundToCurrentHardware {
                // A previous saveAuth on THIS hardware updated defaults (e.g. reconnect rotated deviceId)
                // while the keychain write transiently failed. Keep session + local DB/history/outbox and retry write.
                prefs.retryPendingVaultOperationsIfNeeded()
            } else if Self.sameId(local.userId, activeUid) {
                // Same account with a differing deviceId on unverified defaults: preserve all local records,
                // history, and outbox, and use this device's authoritative `device_local` session.
                if db.outboxCount() > 0, Self.nonEmpty(snap.outboxOwnerUserId) == nil {
                    prefs.setOutboxOwnerUserId(local.userId)
                }
                restoreSameDeviceSession(
                    userId: local.userId,
                    deviceId: local.deviceId,
                    pairingCode: local.pairingCode ?? Self.nonEmpty(snap.pairingCode)
                )
            } else {
                // Different account arrived without same-hardware evidence: never wipe local records/history/outbox.
                // Quarantine the unverified deviceId and prompt the user once to connect or start fresh.
                let salvagedCode = Self.nonEmpty(snap.pairingCode)
                let hadOutbox = db.outboxCount() > 0
                prefs.quarantineUnverifiedTransferredSession()
                prefs.setRecoveryCandidate(
                    userId: activeUid,
                    pairingCode: salvagedCode,
                    lookupDeviceId: salvagedCode == nil ? activeDid : nil
                )
                if hadOutbox {
                    prefs.setOutboxOwnerUserId(activeUid)
                }
                surfaceCloudPromptIfAvailable()
            }

        case .notFound:
            if snap.vaultReadDeferred { prefs.setVaultReadDeferred(false) }
            if snap.vaultDeletePending { prefs.retryPendingVaultOperationsIfNeeded() }
            if let uid = activeUid, let did = activeDid {
                if snap.vaultDeviceLocalPendingWrite && prefs.isBoundToCurrentHardware {
                    // Initial 2.0.4+ vault write failed transiently on THIS hardware: keep session + data and retry.
                    prefs.retryPendingVaultOperationsIfNeeded()
                } else {
                    let legacy = prefs.vault.probeLegacyIosCredentials(service: prefs.keychainServiceName)
                    if hasSameDeviceUpgradeEvidence(userId: uid, deviceId: did, legacy: legacy) {
                        // Existing iOS/iPadOS install updated to 2.0.4+: backfill the vaults without touching records or IDs.
                        let code = Self.nonEmpty(snap.pairingCode) ?? legacy?.pairingCode
                        prefs.saveAuth(
                            userId: uid,
                            deviceId: did,
                            pairingCode: code,
                            nickname: snap.nickname,
                            personaKey: snap.personaKey
                        )
                    } else {
                        // Same-device identity cannot be proven (transferred backup or pre-2.0.4 Mac container):
                        // preserve all local records, history, and outbox, never reuse old deviceId, and prompt once.
                        let salvagedCode = Self.nonEmpty(snap.pairingCode)
                        let hadOutbox = db.outboxCount() > 0
                        prefs.quarantineUnverifiedTransferredSession()
                        prefs.setRecoveryCandidate(
                            userId: uid,
                            pairingCode: salvagedCode,
                            lookupDeviceId: salvagedCode == nil ? did : nil
                        )
                        if hadOutbox {
                            prefs.setOutboxOwnerUserId(uid)
                        }
                        surfaceCloudPromptIfAvailable()
                    }
                }
            } else {
                #if !os(macOS)
                if !snap.localResetSuppressed,
                   Self.nonEmpty(snap.authRevokedUserId) == nil,
                   let legacy = prefs.vault.probeLegacyIosCredentials(service: prefs.keychainServiceName) {
                    // Pre-2.0.4 `ThisDeviceOnly` keychain items survived a reinstall on this iPhone/iPad.
                    restoreSameDeviceSession(userId: legacy.userId, deviceId: legacy.deviceId, pairingCode: legacy.pairingCode)
                    return
                }
                #endif
                if Self.nonEmpty(snap.authRevokedUserId) != nil {
                    surfaceRevokedPromptIfNeeded()
                } else if !snap.localResetSuppressed {
                    surfaceCloudPromptIfAvailable()
                }
            }
        }
    }

    private func hasSameDeviceUpgradeEvidence(userId: String, deviceId: String, legacy: LegacyIosCredentials?) -> Bool {
        #if os(macOS)
        // Pre-2.0.4 macOS had no ThisDeviceOnly keychain item or hardware binding, and SQLite + UserDefaults
        // travel together during Mac migration. Require one-time confirmation and issue a fresh deviceId.
        return false
        #else
        guard let legacy else { return false }
        return Self.sameId(legacy.userId, userId) && Self.sameId(legacy.deviceId, deviceId)
        #endif
    }

    private func restoreSameDeviceSession(userId: String, deviceId: String, pairingCode: String?) {
        let snap = prefs.snapshot
        prefs.saveAuth(
            userId: userId,
            deviceId: deviceId,
            pairingCode: pairingCode,
            nickname: snap.nickname,
            personaKey: snap.personaKey
        )
        // Rebuild the timeline from the server: full pull with a valid serverTime before incremental sync.
        prefs.setLastSyncSince(nil, userId: nil)
        prefs.setPendingFullPull(true)
        if db.outboxCount() > 0, prefs.snapshot.outboxOwnerUserId == nil {
            prefs.setOutboxOwnerUserId(userId)
        }
        trackEvent("device_recovery_restore", properties: ["source": "same_device_silent"])
    }

    private func surfaceCloudPromptIfAvailable() {
        let snap = prefs.snapshot
        let cloud: AccountCloudVaultPayload? = {
            switch prefs.vault.probeAccountCloud() {
            case .found(let payload):
                return payload
            case .temporarilyUnreadable:
                if Self.nonEmpty(snap.recoveryCandidateUserId) == nil {
                    prefs.setVaultReadDeferred(true)
                }
                return nil
            case .notFound, .unavailable:
                return nil
            }
        }()

        if let candidate = Self.nonEmpty(snap.recoveryCandidateUserId) {
            let cloudCode = cloud.flatMap { Self.sameId($0.userId, candidate) ? Self.nonEmpty($0.pairingCode) : nil }
            let code = cloudCode ?? Self.nonEmpty(snap.recoveryCandidatePairingCode)
            if cloudCode != nil, Self.nonEmpty(snap.recoveryCandidateLookupDeviceId) != nil {
                prefs.setRecoveryCandidate(userId: candidate, pairingCode: code, lookupDeviceId: nil)
            }
            let canResolveOnline = (code == nil) && (Self.nonEmpty(prefs.snapshot.recoveryCandidateLookupDeviceId) != nil)
            setRecoveryPrompt(RecoveryPromptState(
                source: .cloudNewDevice,
                candidateUserId: candidate,
                pairingCode: code,
                canResolveCodeOnline: canResolveOnline
            ))
            return
        }
        guard let cloud, !Self.sameId(snap.dismissedCloudUserId, cloud.userId) else { return }
        setRecoveryPrompt(RecoveryPromptState(source: .cloudNewDevice, candidateUserId: cloud.userId, pairingCode: cloud.pairingCode))
        trackEvent("device_recovery_prompt", properties: ["source": RecoveryPromptSource.cloudNewDevice.rawValue])
    }

    private func surfaceRevokedPromptIfNeeded() {
        let snap = prefs.snapshot
        guard let revoked = Self.nonEmpty(snap.authRevokedUserId) else { return }
        var code = Self.nonEmpty(snap.authRevokedPairingCode)
        if code == nil, case .found(let cloud) = prefs.vault.probeAccountCloud(), Self.sameId(cloud.userId, revoked) {
            code = cloud.pairingCode
        }
        setRecoveryPrompt(RecoveryPromptState(source: .authRevoked, candidateUserId: revoked, pairingCode: code))
    }

    /// Shows the reconnect sheet again from My Space for a revoked device.
    public func reopenAuthRevokedPrompt() {
        surfaceRevokedPromptIfNeeded()
    }

    /// Retries a vault read that failed earlier (e.g. device locked at launch) before syncing.
    func resolveDeferredVaultIfReadable() {
        guard prefs.snapshot.vaultReadDeferred else { return }
        if case .temporarilyUnreadable = prefs.vault.probeDeviceLocal() {
            return
        }
        prefs.setVaultReadDeferred(false)
        reconcileStartupRecoveryState()
    }

    /// 'Continue my timeline': pair with `{ code }` once, then finish push + full pull before reporting success.
    @discardableResult
    public func confirmRecoveryPrompt() async -> Bool {
        guard var prompt = recoveryPrompt, !prompt.isBusy else { return false }
        prompt.isBusy = true
        prompt.errorKind = nil
        setRecoveryPrompt(prompt)

        func fail(_ kind: RecoveryPromptErrorKind) -> Bool {
            var next = prompt
            next.isBusy = false
            next.errorKind = kind
            setRecoveryPrompt(next)
            return false
        }

        let snap = prefs.snapshot
        let alreadyPaired = snap.reconnectSyncPending
            && Self.nonEmpty(snap.userId) != nil
            && Self.nonEmpty(snap.deviceId) != nil
            && (prompt.candidateUserId == nil || Self.sameId(snap.userId, prompt.candidateUserId))

        if !alreadyPaired {
            var resolvedCode = Self.nonEmpty(prompt.pairingCode)
            var resolvedProfile: UserProfileDto?

            // If a legacy pre-2.0.4 install (e.g. browser handoff on Mac) had a valid session without a saved pairing code
            // and no cloud vault entry yet, salvage the account's pairing code once on confirmation, retire the old deviceId,
            // and immediately pair to issue a brand-new deviceId.
            if resolvedCode == nil, let candidate = Self.nonEmpty(prompt.candidateUserId) {
                if case .found(let cloud) = prefs.vault.probeAccountCloud(),
                   Self.sameId(cloud.userId, candidate),
                   let cloudCode = Self.nonEmpty(cloud.pairingCode) {
                    resolvedCode = cloudCode
                    prefs.setRecoveryCandidate(userId: candidate, pairingCode: cloudCode, lookupDeviceId: nil)
                    prompt.pairingCode = cloudCode
                    prompt.canResolveCodeOnline = false
                } else if let lookupDid = Self.nonEmpty(snap.recoveryCandidateLookupDeviceId) {
                    do {
                        let profile = try await api.getProfile(overrideUserId: candidate, overrideDeviceId: lookupDid)
                        guard Self.sameId(profile.userId, candidate),
                              let profileCode = Self.nonEmpty(profile.pairingCode) else {
                            prefs.setRecoveryCandidate(userId: candidate, pairingCode: nil, lookupDeviceId: nil)
                            prompt.canResolveCodeOnline = false
                            return fail(.invalidCode)
                        }
                        resolvedProfile = profile
                        resolvedCode = profileCode
                        prefs.setRecoveryCandidate(userId: candidate, pairingCode: profileCode, lookupDeviceId: nil)
                        prompt.pairingCode = profileCode
                        prompt.canResolveCodeOnline = false
                    } catch let error as ApiError where error.statusCode == 401 || error.statusCode == 403 || error.statusCode == 404 {
                        prefs.setRecoveryCandidate(userId: candidate, pairingCode: nil, lookupDeviceId: nil)
                        prompt.canResolveCodeOnline = false
                        return fail(.invalidCode)
                    } catch {
                        return fail(.network)
                    }
                }
            }

            guard let code = resolvedCode else {
                prompt.canResolveCodeOnline = false
                return fail(.invalidCode)
            }
            do {
                let resp = try await api.pairWithoutMerge(code: code)
                if let candidate = prompt.candidateUserId, !Self.sameId(resp.userId, candidate) {
                    return fail(.invalidCode)
                }
                let outboxOwner = prefs.snapshot.outboxOwnerUserId
                prefs.saveAuth(
                    userId: resp.userId,
                    deviceId: resp.deviceId,
                    pairingCode: resp.pairingCode,
                    nickname: resp.nickname ?? resolvedProfile?.nickname ?? snap.nickname,
                    personaKey: resp.personaKey ?? resolvedProfile?.personaKey ?? snap.personaKey
                )
                prefs.setLastSyncSince(nil, userId: nil)
                prefs.setPendingFullPull(true)
                prefs.setReconnectSyncPending(true)
                if db.outboxCount() > 0, outboxOwner == nil {
                    prefs.setOutboxOwnerUserId(resp.userId)
                }
            } catch let error as ApiError where error.statusCode == 400 || error.statusCode == 404 {
                // The code could not identify an account. Keep the cloud key and every pending edit.
                return fail(.invalidCode)
            } catch {
                return fail(.network)
            }
        }

        var ok = await syncOutbox()
        if !ok, await waitForSyncIdle() {
            ok = !prefs.snapshot.pendingFullPull && !prefs.snapshot.reconnectSyncPending
        }
        let finished = ok
            && !prefs.snapshot.pendingFullPull
            && !prefs.snapshot.reconnectSyncPending
        guard finished else { return fail(.network) }

        setRecoveryPrompt(nil)
        if let profile = try? await api.getProfile() {
            prefs.saveProfile(nickname: profile.nickname, personaKey: profile.personaKey)
        }
        trackEvent("device_recovery_restore", properties: ["source": prompt.source == .authRevoked ? "auth_revoked_reconnect" : "cloud_pair_confirmed"])
        return true
    }

    /// 'Start fresh on this device' keeps the cloud key; a revoked prompt only closes for this session.
    public func startFreshFromRecoveryPrompt() {
        guard let prompt = recoveryPrompt, !prompt.isBusy else { return }
        switch prompt.source {
        case .cloudNewDevice:
            prefs.setDismissedCloudUserId(prompt.candidateUserId)
            if Self.nonEmpty(prefs.snapshot.recoveryCandidateUserId) != nil {
                // Records that arrived with transferred settings belong to the other account.
                db.clearAllTables()
                // Do not silently sign back into a previous device-local account on the next launch.
                prefs.performLocalDeviceReset()
                reloadFromLocalDb()
            }
            setRecoveryPrompt(nil)
            if db.outboxCount() > 0 { triggerSyncAsync() }
        case .authRevoked:
            setRecoveryPrompt(nil)
        }
    }

    /// Closes the prompt so the user can enter a record connection code in My space.
    /// Nothing is deleted: local records, pending edits, and the cloud key stay as they are.
    public func dismissRecoveryPromptForManualLink() {
        guard let prompt = recoveryPrompt, !prompt.isBusy else { return }
        if prompt.source == .cloudNewDevice, Self.nonEmpty(prefs.snapshot.recoveryCandidateUserId) == nil {
            prefs.setDismissedCloudUserId(prompt.candidateUserId)
        }
        setRecoveryPrompt(nil)
    }

    private func waitForSyncIdle(timeoutSeconds: Double = 15) async -> Bool {
        let deadline = Date().addingTimeInterval(timeoutSeconds)
        var waited = false
        while Date() < deadline {
            let busy: Bool = syncLock.withLock { isSyncingFlag }
            if !busy { return waited }
            waited = true
            try? await Task.sleep(nanoseconds: 200_000_000)
        }
        return false
    }

    /// After a successful sync: backfill the connection code from the profile and decide the one-time
    /// recovery card reminder (only when this is the only linked device).
    public func refreshRecoveryHealthIfNeeded() async {
        resolveDeferredVaultIfReadable()
        guard !prefs.snapshot.vaultReadDeferred else { return }
        prefs.retryPendingVaultOperationsIfNeeded()
        let snap = prefs.snapshot
        guard let uid = Self.nonEmpty(snap.userId), let did = Self.nonEmpty(snap.deviceId) else { return }
        if Self.nonEmpty(snap.pairingCode) == nil,
           let profile = try? await api.getProfile(),
           let code = Self.nonEmpty(profile.pairingCode),
           Self.sameId(prefs.snapshot.userId, uid) {
            prefs.saveAuth(userId: uid, deviceId: did, pairingCode: code)
        }

        let shouldCheck: Bool = stateLock.withLock {
            if singleDeviceCheckDone { return false }
            singleDeviceCheckDone = true
            return true
        }
        guard shouldCheck else { return }
        let current = prefs.snapshot
        guard !current.singleDeviceCodeReminderShown,
              Self.nonEmpty(current.pairingCode) != nil,
              !db.getActiveLogs().isEmpty,
              let devices = try? await api.getDevices() else {
            return
        }
        if devices.count > 1 {
            prefs.markSingleDeviceReminderShown()
        } else if devices.count == 1 {
            setShouldShowSingleDeviceReminder(true)
        }
    }

    public func dismissSingleDeviceRecoveryReminder() {
        prefs.markSingleDeviceReminderShown()
        setShouldShowSingleDeviceReminder(false)
    }

    // MARK: - 2. Local-First Recording & Revision History ("낙장불입")

    public func findMatchingLocalTitle(_ candidate: Title) -> Title? {
        if let byId = db.getTitleById(candidate.id) { return byId }
        if let pid = candidate.providerId, !pid.isEmpty,
           let byProv = db.findTitleByProvider(
               provider: candidate.provider.rawValue,
               providerId: pid,
               type: candidate.type.rawValue
           ) {
            return byProv
        }
        if candidate.type == .book,
           let isbn13 = BookshelfBuilder.normalizeBookIsbn13(candidate),
           let byIsbn = db.findBookByIsbn13(isbn13) {
            return byIsbn
        }
        return nil
    }

    @discardableResult
    public func saveLogForTitle(
        candidateTitle: Title,
        draft: LogDraft,
        existingLogId: String? = nil,
        source: String = "quick_record"
    ) async -> WatchLog {
        var resolvedTitle = candidateTitle
        var wasExistingLog = false
        var updatedLog: WatchLog!

        db.inTransaction {
            let matchedLocalTitle = findMatchingLocalTitle(candidateTitle)
            resolvedTitle = {
                if let existing = matchedLocalTitle {
                    return Title(
                        id: existing.id,
                        provider: existing.provider,
                        providerId: existing.providerId ?? candidateTitle.providerId,
                        type: existing.type,
                        name: candidateTitle.name.isEmpty ? existing.name : candidateTitle.name,
                        year: candidateTitle.year ?? existing.year,
                        posterUrl: candidateTitle.posterUrl ?? existing.posterUrl,
                        overview: candidateTitle.overview ?? existing.overview,
                        genres: candidateTitle.genres ?? existing.genres,
                        directors: candidateTitle.directors ?? existing.directors,
                        cast: candidateTitle.cast ?? existing.cast,
                        author: candidateTitle.author ?? existing.author,
                        publisher: candidateTitle.publisher ?? existing.publisher,
                        isbn10: candidateTitle.isbn10 ?? existing.isbn10,
                        isbn13: candidateTitle.isbn13 ?? existing.isbn13,
                        pubdate: candidateTitle.pubdate ?? existing.pubdate
                    )
                }
                return candidateTitle
            }()

            let existingLogRow: (log: WatchLog, updatedAt: String, deletedAt: String?, syncStatus: String)? = {
                if let existingLogId, let found = db.getWatchLogById(existingLogId) {
                    return found
                }
                if let active = db.getActiveLogsByTitleId(resolvedTitle.id).first {
                    return db.getWatchLogById(active.id)
                }
                return nil
            }()

            let logId = existingLogRow?.log.id ?? existingLogId ?? UUID().uuidString.lowercased()
            let existingOutbox = db.getOutboxById("LOG:\(logId)")
            let pendingOutboxPayload: SyncLogPayload? = existingOutbox.flatMap {
                try? JSONDecoder().decode(SyncLogChange.self, from: Data($0.payloadJson.utf8)).payload
            }

            let prevLogMs = existingLogRow.map { RecordDate.parseInstantMillis($0.updatedAt) } ?? 0
            let prevOutboxMs = existingOutbox.map { RecordDate.parseInstantMillis($0.updatedAt) } ?? 0
            let prevMs = max(prevLogMs, prevOutboxMs)
            let targetMs = max(Int64((Date().timeIntervalSince1970 * 1000.0).rounded()), prevMs + 1)
            var now = RecordDate.isoFromEpochMillis(targetMs)
            if RecordDate.parseInstantMillis(now) <= prevMs {
                now = RecordDate.isoFromEpochMillis(prevMs + 2)
            }

            db.upsertTitle(resolvedTitle, updatedAt: now)
            enqueueTitleUpsert(resolvedTitle, updatedAt: now)

            wasExistingLog = (existingLogRow != nil)
            let createdAt = existingLogRow?.log.createdAt ?? now
            let watchedAt = draft.watchedAt.isEmpty ? (existingLogRow?.log.watchedAt ?? now) : draft.watchedAt
            let resolvedRating = Self.resolveRatingUpdate(
                existingRating: existingLogRow?.log.rating,
                isExistingLog: wasExistingLog,
                pendingOutboxPayload: pendingOutboxPayload,
                draftRating: draft.rating,
                intent: draft.ratingIntent
            )

            updatedLog = WatchLog(
                id: logId,
                title: resolvedTitle,
                status: draft.status,
                rating: resolvedRating.localRating,
                note: draft.note,
                spoiler: draft.spoiler,
                ott: draft.ott,
                seasonNumber: draft.seasonNumber,
                episodeNumber: draft.episodeNumber,
                seasonPosterUrl: draft.seasonPosterUrl,
                seasonYear: draft.seasonYear,
                origin: existingLogRow?.log.origin ?? .log,
                createdAt: createdAt,
                watchedAt: watchedAt,
                place: draft.place,
                occasion: draft.occasion,
                updatedAt: now
            )

            db.upsertWatchLog(updatedLog, updatedAt: now, deletedAt: nil, syncStatus: "PENDING")
            if prefs.snapshot.outboxOwnerUserId == nil,
               let owner = Self.nonEmpty(prefs.snapshot.userId) ?? Self.nonEmpty(prefs.snapshot.authRevokedUserId) {
                prefs.setOutboxOwnerUserId(owner)
            }

            let historyItem = WatchLogHistoryItem(
                id: UUID().uuidString.lowercased(),
                logId: logId,
                recordedAt: now,
                status: updatedLog.status,
                rating: updatedLog.rating,
                note: updatedLog.note,
                spoiler: updatedLog.spoiler,
                ott: updatedLog.ott,
                seasonNumber: updatedLog.seasonNumber,
                episodeNumber: updatedLog.episodeNumber,
                seasonPosterUrl: updatedLog.seasonPosterUrl,
                seasonYear: updatedLog.seasonYear,
                origin: updatedLog.origin,
                watchedAt: updatedLog.watchedAt,
                place: updatedLog.place,
                occasion: updatedLog.occasion
            )
            db.insertHistory(historyItem)
            enqueueLogUpsert(
                updatedLog,
                updatedAt: now,
                wireRating: resolvedRating.wireRating,
                wireClearRating: resolvedRating.wireClearRating
            )
        }

        if let platform = draft.ott?.trimmingCharacters(in: .whitespacesAndNewlines), !platform.isEmpty {
            let defaults = PlatformCatalog.allDefaultLabels(isBook: resolvedTitle.type == .book, locale: prefs.snapshot.locale)
            if !defaults.contains(where: { $0.caseInsensitiveCompare(platform) == .orderedSame }) {
                prefs.addCustomPlatform(platform, isBook: resolvedTitle.type == .book)
            }
        }

        let isFirstLog = !wasExistingLog && db.getActiveLogs().count <= 1
        reloadFromLocalDb()

        if resolvedTitle.type == .book {
            Task {
                await ensureBookClassificationsCached(titles: [resolvedTitle])
            }
        }

        if isFirstLog {
            trackEvent(
                "first_log_create",
                properties: [
                    "titleType": resolvedTitle.type.rawValue,
                    "status": draft.status.rawValue,
                    "source": source
                ]
            )
        } else {
            trackEvent(
                wasExistingLog ? "log_update" : "log_create",
                properties: [
                    "titleType": resolvedTitle.type.rawValue,
                    "status": draft.status.rawValue,
                    "source": source
                ]
            )
        }

        triggerSyncAsync()
        return updatedLog
    }

    private enum EffectiveRatingAction {
        case set(Double)
        case clear
        case unchanged
    }

    private static func resolveRatingUpdate(
        existingRating: Double?,
        isExistingLog: Bool,
        pendingOutboxPayload: SyncLogPayload?,
        draftRating: Double?,
        intent: RatingChangeIntent
    ) -> (localRating: Double?, wireRating: Double?, wireClearRating: Bool?) {
        let pendingClear = pendingOutboxPayload?.clearRating == true
        let pendingSet: Double? = {
            guard !pendingClear, let r = pendingOutboxPayload?.rating, RecordFeelings.isValidRating(r) else { return nil }
            return r
        }()
        let validDraftRating: Double? = {
            guard let r = draftRating, RecordFeelings.isValidRating(r) else { return nil }
            return r
        }()

        let localRating: Double?
        let action: EffectiveRatingAction
        switch intent {
        case .preserveExisting:
            localRating = existingRating
            action = .unchanged

        case .explicit:
            if let r = validDraftRating {
                localRating = r
                action = .set(r)
            } else {
                localRating = nil
                action = (isExistingLog || pendingClear || pendingSet != nil) ? .clear : .unchanged
            }

        case .auto:
            if !isExistingLog {
                if let r = validDraftRating {
                    localRating = r
                    action = .set(r)
                } else {
                    localRating = nil
                    action = .unchanged
                }
            } else {
                switch (existingRating, draftRating) {
                case (nil, nil):
                    localRating = nil
                    action = .unchanged
                case (let a?, let b?) where abs(a - b) < 1e-6:
                    localRating = existingRating
                    action = .unchanged
                case (_?, nil):
                    localRating = nil
                    action = .clear
                default:
                    if let r = validDraftRating {
                        localRating = r
                        action = .set(r)
                    } else {
                        localRating = nil
                        action = (existingRating != nil) ? .clear : .unchanged
                    }
                }
            }
        }

        switch action {
        case .set(let r):
            return (localRating, r, nil)
        case .clear:
            return (nil, nil, true)
        case .unchanged:
            if pendingClear {
                return (nil, nil, true)
            }
            if let r = pendingSet {
                return (localRating, r, nil)
            }
            return (localRating, nil, nil)
        }
    }

    private func enqueueTitleUpsert(_ title: Title, updatedAt: String) {
        let change = SyncTitleChange(
            id: title.id,
            op: "UPSERT",
            updatedAt: updatedAt,
            payload: SyncTitlePayload(
                provider: title.provider.rawValue,
                providerId: title.providerId ?? title.id,
                type: title.type.rawValue,
                name: title.name,
                year: title.year,
                posterUrl: title.posterUrl,
                overview: title.overview,
                genres: title.genres,
                directors: title.directors,
                cast: title.cast,
                author: title.author,
                publisher: title.publisher,
                isbn10: title.isbn10,
                isbn13: title.isbn13,
                pubdate: title.pubdate
            )
        )
        if let data = try? JSONEncoder().encode(change),
           let jsonStr = String(data: data, encoding: .utf8) {
            db.enqueueOutbox(
                entityType: "TITLE",
                entityId: title.id,
                op: "UPSERT",
                payloadJson: jsonStr,
                updatedAt: updatedAt
            )
        }
    }

    private func enqueueLogUpsert(
        _ log: WatchLog,
        updatedAt: String,
        wireRating: Double?,
        wireClearRating: Bool?
    ) {
        let change = SyncLogChange(
            id: log.id,
            op: "UPSERT",
            updatedAt: updatedAt,
            payload: SyncLogPayload(
                titleId: log.title.id,
                status: log.status.rawValue,
                rating: wireRating,
                note: log.note,
                spoiler: log.spoiler,
                ott: log.ott,
                seasonNumber: log.seasonNumber,
                episodeNumber: log.episodeNumber,
                seasonPosterUrl: log.seasonPosterUrl,
                seasonYear: log.seasonYear,
                origin: log.origin.rawValue,
                watchedAt: log.watchedAt,
                place: log.place?.rawValue,
                occasion: log.occasion?.rawValue,
                clearRating: wireClearRating
            )
        )
        if let data = try? JSONEncoder().encode(change),
           let jsonStr = String(data: data, encoding: .utf8) {
            db.enqueueOutbox(
                entityType: "LOG",
                entityId: log.id,
                op: "UPSERT",
                payloadJson: jsonStr,
                updatedAt: updatedAt
            )
        }
    }

    // MARK: - 3. Outbox Sync (Push + Pull with Monotonic Revision Check & LWW)

    /// Acquires the exclusive sync loop, or coalesces onto the in-flight run while scheduling one trailing retry.
    /// Returns `nil` when the caller now owns the sync loop, or the resolved sync outcome when coalesced.
    private func acquireSyncLockOrWait() async -> Bool? {
        let acquiredImmediately: Bool = syncLock.withLock {
            if !isSyncingFlag {
                isSyncingFlag = true
                pendingSyncRetryFlag = false
                return true
            }
            return false
        }
        if acquiredImmediately {
            return nil
        }
        return await withCheckedContinuation { continuation in
            let resumeImmediately: Bool = syncLock.withLock {
                if !isSyncingFlag {
                    isSyncingFlag = true
                    pendingSyncRetryFlag = false
                    return true
                }
                pendingSyncRetryFlag = true
                syncWaiters.append(continuation)
                return false
            }
            if resumeImmediately {
                continuation.resume(returning: nil)
            }
        }
    }

    private func finishIterationOrDrainWaiters(result: Bool) -> Bool {
        enum Outcome {
            case retry
            case finished([CheckedContinuation<Bool?, Never>])
        }
        let outcome: Outcome = syncLock.withLock {
            if pendingSyncRetryFlag {
                pendingSyncRetryFlag = false
                return .retry
            }
            isSyncingFlag = false
            let waiters = syncWaiters
            syncWaiters.removeAll()
            return .finished(waiters)
        }
        switch outcome {
        case .retry:
            return true
        case .finished(let waiters):
            for waiter in waiters {
                waiter.resume(returning: result)
            }
            return false
        }
    }

    @discardableResult
    public func syncOutbox() async -> Bool {
        resolveDeferredVaultIfReadable()
        if prefs.snapshot.vaultReadDeferred {
            updateSyncState(SyncState(status: .idle, lastSyncedAt: syncState.lastSyncedAt))
            return false
        }
        prefs.retryPendingVaultOperationsIfNeeded()
        if let coalescedResult = await acquireSyncLockOrWait() {
            return coalescedResult
        }

        var lastSucceeded = true
        repeat {
            resolveDeferredVaultIfReadable()
            prefs.retryPendingVaultOperationsIfNeeded()
            let pending = db.getAllOutbox()
            let snapBeforeSync = prefs.snapshot
            if snapBeforeSync.vaultReadDeferred {
                updateSyncState(SyncState(status: .idle, lastSyncedAt: syncState.lastSyncedAt))
                lastSucceeded = false
                continue
            }
            let hasAuth = !(snapBeforeSync.userId ?? "").isEmpty && !(snapBeforeSync.deviceId ?? "").isEmpty
            if pending.isEmpty && !hasAuth {
                lastSucceeded = true
                continue
            }
            if !hasAuth && isBlockingAnonymousRegistration {
                // Keep edits buffered until the recovery choice / vault read / reconnect is resolved.
                if !pending.isEmpty && Self.nonEmpty(snapBeforeSync.outboxOwnerUserId) == nil,
                   let pendingOwner = Self.nonEmpty(snapBeforeSync.authRevokedUserId) ?? Self.nonEmpty(snapBeforeSync.recoveryCandidateUserId) {
                    prefs.setOutboxOwnerUserId(pendingOwner)
                }
                updateSyncState(SyncState(status: .idle, lastSyncedAt: syncState.lastSyncedAt))
                lastSucceeded = false
                continue
            }

            updateSyncState(SyncState(status: .syncing, lastSyncedAt: syncState.lastSyncedAt))
            var inRecoverySync = false

            do {
                let auth = try await ensureAuthenticated()
                guard let userId = auth.userId, let deviceId = auth.deviceId else {
                    updateSyncState(SyncState(status: .idle))
                    lastSucceeded = false
                    continue
                }

                let snap = prefs.snapshot
                let wasEmptyDbAtSyncStart = db.getActiveLogs().isEmpty
                inRecoverySync = snap.pendingFullPull
                    || snap.reconnectSyncPending
                    || snap.lastSyncUserId != userId
                    || (wasEmptyDbAtSyncStart && Self.nonEmpty(snap.lastSyncSince) == nil)
                // Edits are only ever pushed to the account that owns them.
                let ownsOutbox = snap.outboxOwnerUserId == nil || Self.sameId(snap.outboxOwnerUserId, userId)
                var rejectedLogIds: Set<String> = []

                if !pending.isEmpty && ownsOutbox {
                    let decoder = JSONDecoder()
                    let titleChanges = pending
                        .filter { $0.entityType == "TITLE" }
                        .compactMap { try? decoder.decode(SyncTitleChange.self, from: Data($0.payloadJson.utf8)) }
                    let logChangeRows: [(row: OutboxRow, change: SyncLogChange)] = pending
                        .filter { $0.entityType == "LOG" }
                        .compactMap { row in
                            (try? decoder.decode(SyncLogChange.self, from: Data(row.payloadJson.utf8))).map { (row, $0) }
                        }

                    let pushReq = SyncPushRequest(
                        userId: userId,
                        deviceId: deviceId,
                        changes: SyncPushRequest.SyncChanges(titles: titleChanges, logs: logChangeRows.map(\.change)),
                        clientTime: RecordDate.nowIso()
                    )
                    let pushResp = try await api.syncPush(pushReq)

                    let acceptedSet = Set(pushResp.accepted)
                    rejectedLogIds = Set(pushResp.rejected.map(\.id))
                    // Titles referenced by a rejected log (e.g. `title_missing`) stay queued for the retry.
                    let rejectedTitleIds = Set(
                        logChangeRows.filter { rejectedLogIds.contains($0.row.entityId) }.compactMap { $0.change.payload?.titleId }
                    )

                    // Delete title outbox rows only if their revision matches the snapshot we pushed
                    for row in pending where row.entityType == "TITLE" && !rejectedTitleIds.contains(row.entityId) {
                        _ = db.deleteOutboxIfRevisionMatches(id: row.id, revision: row.revision)
                    }

                    var syncedLogIds: [String] = []
                    for row in pending where row.entityType == "LOG" && acceptedSet.contains(row.entityId) {
                        let deleted = db.deleteOutboxIfRevisionMatches(id: row.id, revision: row.revision)
                        if deleted > 0 {
                            syncedLogIds.append(row.entityId)
                        }
                    }
                    db.markLogsSyncStatus(ids: syncedLogIds, status: "SYNCED")
                    if !rejectedLogIds.isEmpty {
                        db.markLogsSyncStatus(ids: Array(rejectedLogIds), status: "FAILED")
                        let retryAt = RecordDate.nowIso()
                        for titleId in rejectedTitleIds where db.getOutboxById("TITLE:\(titleId)") == nil {
                            if let title = db.getTitleById(titleId) {
                                enqueueTitleUpsert(title, updatedAt: retryAt)
                            }
                        }
                    }
                }

                let remainingOwnedOutbox = ownsOutbox ? db.outboxCount() : 0
                let hasRemainingOutbox = remainingOwnedOutbox > 0 || !rejectedLogIds.isEmpty
                let committedValidTime = try await pullChangesInternal(
                    forceFullPull: inRecoverySync,
                    deferCursorCommit: inRecoverySync && hasRemainingOutbox
                )

                var completed = true
                if inRecoverySync {
                    if !hasRemainingOutbox && committedValidTime {
                        prefs.setPendingFullPull(false)
                        prefs.setReconnectSyncPending(false)
                    } else {
                        // Recovery finishes only after every owned edit is accepted and a full pull
                        // with a valid serverTime is committed. Retry from `since = null` next time.
                        prefs.setPendingFullPull(true)
                        prefs.setLastSyncSince(nil, userId: nil)
                        completed = false
                    }
                }
                if ownsOutbox && db.outboxCount() == 0 && prefs.snapshot.outboxOwnerUserId != nil {
                    prefs.setOutboxOwnerUserId(nil)
                }

                let nowIso = RecordDate.nowIso()
                reloadFromLocalDb()
                updateSyncState(SyncState(status: .idle, lastSyncedAt: nowIso, errorMessage: nil))
                lastSucceeded = completed
            } catch {
                if inRecoverySync {
                    prefs.setPendingFullPull(true)
                    prefs.setLastSyncSince(nil, userId: nil)
                }
                let pendingIds = pending.filter { $0.entityType == "LOG" }.map(\.entityId)
                db.markLogsSyncStatus(ids: pendingIds, status: "FAILED")
                reloadFromLocalDb()
                updateSyncState(SyncState(
                    status: .failed,
                    lastSyncedAt: syncState.lastSyncedAt,
                    errorMessage: error.localizedDescription
                ))
                lastSucceeded = false
            }
        } while finishIterationOrDrainWaiters(result: lastSucceeded)

        return lastSucceeded
    }

    /// Pulls server changes. Only a strictly valid `serverTime` is stored as the cursor; during recovery the
    /// cursor commit can be deferred until pending edits are accepted. Returns whether a valid time was seen.
    @discardableResult
    public func pullChangesInternal(forceFullPull: Bool, deferCursorCommit: Bool = false) async throws -> Bool {
        let userId = prefs.snapshot.userId
        var cursor: String? = forceFullPull ? nil : prefs.snapshot.lastSyncSince
        var sawValidServerTime = false
        var loops = 0
        while loops < 10 {
            loops += 1
            let resp = try await api.syncPull(since: cursor, limit: 250)
            let serverTitles = resp.changes.titles
            let serverLogs = resp.changes.logs

            for titleDto in serverTitles {
                applyServerTitlePull(titleDto)
            }
            for logDto in serverLogs {
                applyServerLogPull(logDto)
            }

            guard RecordDate.isValidServerTimestamp(resp.serverTime) else {
                if forceFullPull {
                    throw ApiError(statusCode: 0, code: "invalid_server_time", message: "Invalid serverTime")
                }
                break
            }
            sawValidServerTime = true
            if !deferCursorCommit {
                prefs.setLastSyncSince(resp.serverTime, userId: userId)
            }
            if serverTitles.count + serverLogs.count < 250 || resp.serverTime == cursor {
                break
            }
            cursor = resp.serverTime
        }
        return sawValidServerTime
    }

    private func applyServerTitlePull(_ dto: SyncPullTitleDto) {
        let updatedAt = dto.updatedAt ?? dto.createdAt ?? RecordDate.nowIso()
        if let deletedAt = dto.deletedAt, !deletedAt.isEmpty {
            if let existing = db.getTitleById(dto.id) {
                db.upsertTitle(existing, updatedAt: updatedAt, deletedAt: deletedAt)
            }
            return
        }
        let provider = dto.provider ?? .local
        let title = Title(
            id: dto.id,
            provider: provider,
            providerId: dto.providerId,
            type: dto.type,
            name: dto.name,
            year: dto.year,
            posterUrl: dto.posterUrl,
            overview: dto.overview,
            genres: dto.genres,
            directors: dto.directors,
            cast: dto.cast,
            author: dto.author,
            publisher: dto.publisher,
            isbn10: dto.isbn10,
            isbn13: dto.isbn13,
            pubdate: dto.pubdate
        )
        db.reconcileCanonicalTitle(title)
        db.upsertTitle(title, updatedAt: updatedAt, deletedAt: nil)
    }

    private func applyServerLogPull(_ dto: SyncPullLogDto) {
        let updatedAt = dto.updatedAt ?? dto.watchedAt ?? dto.createdAt ?? RecordDate.nowIso()
        // Never overwrite a log that has an unpushed local outbox entry newer than server
        if let localOutbox = db.getOutboxById("LOG:\(dto.id)") {
            let localMs = RecordDate.parseInstantMillis(localOutbox.updatedAt)
            let serverMs = RecordDate.parseInstantMillis(updatedAt)
            if localMs > serverMs {
                return
            }
        }

        if let existing = db.getWatchLogById(dto.id) {
            let localMs = RecordDate.parseInstantMillis(existing.updatedAt)
            let serverMs = RecordDate.parseInstantMillis(updatedAt)
            if localMs > serverMs {
                return
            }
        }

        if let deletedAt = dto.deletedAt, !deletedAt.isEmpty {
            if let existing = db.getWatchLogById(dto.id) {
                db.upsertWatchLog(existing.log, updatedAt: updatedAt, deletedAt: deletedAt, syncStatus: "SYNCED")
            }
            return
        }

        let title = db.getTitleById(dto.titleId) ?? Title(id: dto.titleId, name: "Unknown")
        let log = WatchLog(
            id: dto.id,
            title: title,
            status: dto.status,
            rating: dto.rating,
            note: dto.note,
            spoiler: dto.spoiler ?? false,
            ott: dto.ott,
            seasonNumber: dto.seasonNumber,
            episodeNumber: dto.episodeNumber,
            seasonPosterUrl: dto.seasonPosterUrl,
            seasonYear: dto.seasonYear,
            origin: dto.origin ?? .log,
            createdAt: dto.createdAt ?? updatedAt,
            watchedAt: dto.watchedAt ?? updatedAt,
            place: dto.place,
            occasion: dto.occasion,
            updatedAt: updatedAt
        )
        db.upsertWatchLog(log, updatedAt: updatedAt, deletedAt: nil, syncStatus: "SYNCED")
        db.deleteLogsByTitleExcept(titleId: dto.titleId, keepLogId: dto.id)
    }

    // MARK: - 4. Timeline Cursor Pagination Upsert (`GET /api/logs/page`)

    public func upsertLogsFromServerPage(_ items: [WatchLog], notifyCalendar: Bool = true) {
        guard !items.isEmpty else { return }
        var didMutate = false
        db.inTransaction {
            for item in items {
                if db.getOutboxById("LOG:\(item.id)") != nil {
                    continue
                }
                let serverUpdated = item.updatedAt ?? item.watchedAt
                if let existing = db.getWatchLogById(item.id),
                   existing.deletedAt == nil,
                   existing.syncStatus == "SYNCED",
                   existing.updatedAt == serverUpdated,
                   existing.log.title.id == item.title.id,
                   existing.log.title.name == item.title.name,
                   (item.title.posterUrl == nil || existing.log.title.posterUrl == item.title.posterUrl),
                   existing.log.status == item.status,
                   existing.log.rating == item.rating,
                   existing.log.note == item.note,
                   existing.log.spoiler == item.spoiler,
                   existing.log.ott == item.ott,
                   existing.log.seasonNumber == item.seasonNumber,
                   existing.log.episodeNumber == item.episodeNumber,
                   existing.log.seasonPosterUrl == item.seasonPosterUrl,
                   existing.log.seasonYear == item.seasonYear,
                   existing.log.watchedAt == item.watchedAt,
                   existing.log.place == item.place,
                   existing.log.occasion == item.occasion,
                   db.getActiveLogsByTitleId(item.title.id).count <= 1 {
                    continue
                }
                db.reconcileCanonicalTitle(item.title)
                let hasPendingForTitle = db.getActiveLogsByTitleId(item.title.id).contains {
                    db.getOutboxById("LOG:\($0.id)") != nil
                }
                if hasPendingForTitle {
                    continue
                }
                if let existing = db.getWatchLogById(item.id) {
                    let localMs = RecordDate.parseInstantMillis(existing.updatedAt)
                    let serverMs = RecordDate.parseInstantMillis(serverUpdated)
                    if localMs > serverMs {
                        continue
                    }
                }
                db.upsertWatchLog(item, updatedAt: serverUpdated, deletedAt: nil, syncStatus: "SYNCED")
                db.deleteLogsByTitleExcept(titleId: item.title.id, keepLogId: item.id)
                didMutate = true
            }
        }
        if didMutate {
            reloadFromLocalDb(notifyCalendar: notifyCalendar)
        }
    }

    // MARK: - 5. KDC Bookshelf Classification Cache (Korean-only)

    public func ensureBookClassificationsCached(titles: [Title], forceRetryNotFound: Bool = false) async {
        // KDC is a Korean-centric taxonomy; skip network resolution in English locale
        guard prefs.snapshot.locale == "ko" else { return }
        let isbns = Set(titles.filter { $0.type == .book }.compactMap { BookshelfBuilder.normalizeBookIsbn13($0) }).sorted()
        guard !isbns.isEmpty else { return }

        let nowMs = Int64(Date().timeIntervalSince1970 * 1000)
        let classifiedTtlMs: Int64 = 180 * 24 * 3600 * 1000
        let pendingTtlMs: Int64 = 24 * 3600 * 1000

        let cachedRows = db.getBookClassifications(isbns: isbns)
        let cachedMap = Dictionary(uniqueKeysWithValues: cachedRows.map { ($0.isbn13, $0) })

        let toFetch = isbns.filter { isbn in
            guard let row = cachedMap[isbn] else { return true }
            let age = nowMs - row.cachedAtEpochMs
            if row.status.uppercased() == "RESOLVED" {
                return age > classifiedTtlMs
            }
            if row.status.uppercased() == "NOT_FOUND" && forceRetryNotFound {
                return true
            }
            return age > pendingTtlMs
        }
        guard !toFetch.isEmpty else { return }

        for start in stride(from: 0, to: toFetch.count, by: 50) {
            if Task.isCancelled { break }
            let chunk = Array(toFetch[start..<min(start + 50, toFetch.count)])
            if let resolved = try? await api.resolveBookClassifications(isbns: chunk), !resolved.isEmpty {
                db.upsertBookClassifications(resolved, nowMs: nowMs)
                reloadFromLocalDb(notifyCalendar: false)
            }
        }
    }

    // MARK: - 5b. Together Discussions, Reactions & Auto-Log

    public func toggleReactionAndAutoLog(
        discussionId: String,
        title: Title,
        type: DiscussionReactionType
    ) async throws -> DiscussionReactionState {
        _ = try await ensureAuthenticated()
        let state = try await api.toggleDiscussionReaction(discussionId: discussionId, type: type)
        if state.selectedTypes.contains(type) {
            let existingTitle = findMatchingLocalTitle(title)
            let hasLog = existingTitle.map { !db.getActiveLogsByTitleId($0.id).isEmpty } ?? false
            if !hasLog {
                let autoStatus: LogStatus = (type == .done) ? .done : .wishlist
                let draft = LogDraft(
                    status: autoStatus,
                    watchedAt: RecordDate.todayIsoDateTime(),
                    ratingIntent: .preserveExisting
                )
                _ = await saveLogForTitle(
                    candidateTitle: existingTitle ?? title,
                    draft: draft,
                    source: "together_reaction_\(type.rawValue.lowercased())"
                )
            }
        }
        return state
    }

    @discardableResult
    public func shareNoteToTogether(log: WatchLog, noteBody: String) async throws -> DiscussionDto {
        let trimmed = noteBody.trimmingCharacters(in: .whitespacesAndNewlines)
        guard !trimmed.isEmpty else {
            throw ApiError(statusCode: 400, code: "empty_note", message: "Note is empty")
        }
        if db.getOutboxById("LOG:\(log.id)") != nil || db.getOutboxById("TITLE:\(log.title.id)") != nil {
            _ = await syncOutbox()
        }
        let resolvedTitleId = db.getWatchLogById(log.id)?.log.title.id ?? log.title.id
        let discussion = try await api.ensureDiscussion(titleId: resolvedTitleId)
        _ = try await api.createDiscussionComment(
            discussionId: discussion.id,
            payload: CreateCommentRequest(body: trimmed, mentions: [], syncLog: false)
        )
        return discussion
    }

    // MARK: - 6. Local Reset vs Permanent Server Account Deletion

    public func resetLocalData() {
        let oldUid = prefs.snapshot.userId
        db.clearAllTables()
        prefs.performLocalDeviceReset()
        calendarCoordinator?.onAccountCleared(clearedUserId: oldUid)
        setRecoveryPrompt(nil)
        setShouldShowSingleDeviceReminder(false)
        SpotlightIndexManager.shared.clearAll()
        reloadFromLocalDb()
        updateSyncState(SyncState(status: .idle))
    }

    public func deleteServerAccountAndLocalData() async throws {
        let snap = prefs.snapshot
        if snap.vaultReadDeferred {
            throw ApiError(statusCode: 0, code: "unverified_account_state", message: "Account not verified on this device")
        }
        guard let userId = Self.nonEmpty(snap.userId), Self.nonEmpty(snap.deviceId) != nil else {
            // Without a verified account, never clear local records: the server deletion can't be confirmed.
            if snap.vaultReadDeferred
                || Self.nonEmpty(snap.authRevokedUserId) != nil
                || Self.nonEmpty(snap.recoveryCandidateUserId) != nil
                || recoveryPrompt != nil {
                throw ApiError(statusCode: 0, code: "unverified_account_state", message: "Account not verified on this device")
            }
            throw ApiError(statusCode: 0, code: "not_connected", message: "No linked server account")
        }
        try await api.deleteAccount()
        // 2xx confirmed for this account: clear local data and this account's recovery keys only.
        db.clearAllTables()
        prefs.purgeConfirmedDeletedAccount(deletedUserId: userId)
        calendarCoordinator?.onAccountCleared(clearedUserId: userId)
        setRecoveryPrompt(nil)
        setShouldShowSingleDeviceReminder(false)
        SpotlightIndexManager.shared.clearAll()
        reloadFromLocalDb()
        updateSyncState(SyncState(status: .idle))
    }

    public func performServerAccountDeletion(locale: String) async -> ServerAccountDeletionOutcome {
        do {
            try await deleteServerAccountAndLocalData()
            return .deleted(
                message: OttlineStrings.tr(
                    "서버 데이터를 모두 삭제했어요.",
                    "All server data deleted.",
                    locale: locale
                )
            )
        } catch let apiError as ApiError where apiError.code == "not_connected" {
            return .notConnected(
                message: OttlineStrings.tr(
                    "연결된 서버 계정이 없어요. 이 기기의 기록만 비우려면 ‘로컬 데이터 초기화’를 사용해 주세요.",
                    "No server account is linked on this device. Use 'Reset local data' to clear local records.",
                    locale: locale
                )
            )
        } catch let apiError as ApiError where apiError.code == "unverified_account_state" {
            return .failed(
                message: OttlineStrings.tr(
                    "이 기기의 연결을 먼저 확인해야 해요. 기록을 다시 연결한 뒤 삭제해 주세요. 이 기기의 기록은 그대로 보존됐어요.",
                    "Reconnect this device before deleting server data. Your records on this device are still safe.",
                    locale: locale
                )
            )
        } catch {
            return .failed(
                message: OttlineStrings.tr(
                    "서버 데이터를 삭제하지 못했어요. 네트워크 연결을 확인한 뒤 다시 시도해 주세요. 이 기기의 기록과 연결 정보는 그대로 보존됐어요.",
                    "Couldn't delete server data. Check your connection and try again. Your local records and link are still safe.",
                    locale: locale
                )
            )
        }
    }

    // MARK: - 7. Analytics (`platform = "ios_native"`)

    public func trackEvent(_ eventName: String, properties: [String: String] = [:]) {
        let snap = prefs.snapshot
        #if os(macOS)
        let osFamily = "macos"
        let deviceType = "desktop"
        #else
        let osFamily = "ios"
        let deviceType = Self.isTabletDevice() ? "tablet" : "mobile"
        #endif
        var merged: [String: String] = [
            "osFamily": osFamily,
            "deviceType": deviceType,
            "installState": "app_store_testflight",
            "appVersion": Self.appVersion,
            "buildNumber": Self.buildNumber,
            "sessionId": snap.sessionId,
            "installId": snap.analyticsClientId,
            "locale": snap.locale,
            "theme": snap.themeMode.rawValue.lowercased()
        ]
        for (k, v) in properties {
            merged[k] = v
        }
        let payload = AnalyticsSingleEventRequest(
            eventName: eventName,
            platform: "ios_native",
            sessionId: snap.sessionId,
            clientVersion: Self.appVersion,
            occurredAt: RecordDate.nowIso(),
            properties: merged
        )
        let clientId = snap.analyticsClientId
        Task {
            await api.trackAnalyticsEvent(payload, clientId: clientId)
        }
    }

    public func trackTitleSearch(queryLength: Int, resultCount: Int, category: String) {
        trackEvent(
            "title_search",
            properties: [
                "queryLength": String(queryLength),
                "resultCount": String(resultCount),
                "category": category
            ]
        )
    }

    public func trackTitleSelect(_ title: Title, source: String) {
        trackEvent(
            "title_select",
            properties: [
                "titleId": title.id,
                "titleType": title.type.rawValue,
                "provider": title.provider.rawValue,
                "source": source
            ]
        )
    }

    private static func deviceDisplayName() -> String {
        #if os(macOS)
        return "Mac (ottline)"
        #elseif canImport(UIKit)
        return UIDevice.current.userInterfaceIdiom == .pad ? "iPad (ottline)" : "iPhone (ottline)"
        #else
        return "Apple (ottline)"
        #endif
    }

    private static func isTabletDevice() -> Bool {
        #if canImport(UIKit)
        return UIDevice.current.userInterfaceIdiom == .pad
        #else
        return false
        #endif
    }
}
