package app.ottline.data

import android.content.Context
import android.content.pm.PackageManager
import android.net.ConnectivityManager
import android.net.NetworkCapabilities
import android.os.Build
import app.ottline.BuildConfig
import app.ottline.QuickLogWidgetProvider
import app.ottline.RevisitReminderApiClient
import app.ottline.RevisitReminderNotifier
import app.ottline.RevisitReminderScheduler
import app.ottline.data.local.AndroidRecoveryVault
import app.ottline.data.local.AppPreferences
import app.ottline.data.local.BookClassificationEntity
import app.ottline.data.local.OttlineDatabase
import app.ottline.data.local.OutboxEntity
import app.ottline.data.local.RecommendationStore
import app.ottline.data.local.RecoveryCandidateSource
import app.ottline.data.local.RecoveryInspectionResult
import app.ottline.data.local.TitleEntity
import app.ottline.data.local.WatchLogEntity
import app.ottline.data.local.WatchLogHistoryEntity
import app.ottline.data.remote.ApiException
import app.ottline.data.remote.OttlineApiClient
import app.ottline.domain.BookshelfBuilder
import app.ottline.domain.RecordDate
import app.ottline.model.BookClassification
import app.ottline.model.LogDraft
import app.ottline.model.LogStatus
import app.ottline.model.PersonaKey
import app.ottline.model.Provider
import app.ottline.model.RatingChangeIntent
import app.ottline.model.SyncChangesPayload
import app.ottline.model.SyncLogChange
import app.ottline.model.SyncLogUpsertPayload
import app.ottline.model.SyncPushRequest
import app.ottline.model.SyncTitleChange
import app.ottline.model.SyncTitleUpsertPayload
import app.ottline.model.Title
import app.ottline.model.TitleType
import app.ottline.model.TrackAnalyticsEventRequest
import app.ottline.model.UpdateUserProfileRequest
import app.ottline.model.UserProfile
import app.ottline.model.WatchLog
import app.ottline.model.WatchLogHistory
import java.io.IOException
import java.time.Instant
import java.time.OffsetDateTime
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.util.UUID
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.atomic.AtomicBoolean
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineExceptionHandler
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancelChildren
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.joinAll
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonPrimitive

enum class SyncStatus {
    IDLE,
    SYNCING,
    OFFLINE,
    FAILED
}

enum class SyncFailureReason {
    AUTH,
    REQUEST,
    REJECTED
}

data class SyncState(
    val status: SyncStatus = SyncStatus.IDLE,
    val failure: SyncFailureReason? = null
)

enum class RecoveryPromptError {
    NETWORK_OR_SERVER,
    INVALID_CODE,
    USER_MISMATCH
}

class UnverifiedAccountDeletionException(
    message: String = "Account connection could not be verified"
) : IOException(message)

data class RecoveryPromptUiState(
    val userId: String,
    val pairingCode: String?,
    val source: RecoveryCandidateSource,
    val busy: Boolean = false,
    val pairedAwaitingFullSync: Boolean = false,
    val errorType: RecoveryPromptError? = null
)

enum class ColdStartRecoveryOutcome {
    NONE,
    ALREADY_AUTHENTICATED,
    RESTORED_SAME_DEVICE,
    PENDING_OFFLINE_RESTORE,
    PROMPT_SHOWN
}

class OttlineRepository(
    private val appContext: Context,
    val db: OttlineDatabase,
    val prefs: AppPreferences,
    val api: OttlineApiClient,
    private val scheduleBackgroundSync: (() -> Unit)? = null,
    val recoveryVault: AndroidRecoveryVault = AndroidRecoveryVault(appContext),
    private val packageTimestampsProvider: () -> Pair<Long, Long>? = { readPackageTimestamps(appContext) }
) {
    private val repoScope = CoroutineScope(
        SupervisorJob() + Dispatchers.IO + CoroutineExceptionHandler { _, _ -> }
    )
    private val json = Json {
        ignoreUnknownKeys = true
        encodeDefaults = true
        explicitNulls = false
        coerceInputValues = true
    }

    private val saveMutex = Mutex()
    private val syncMutex = Mutex()
    private val recoveryMutex = Mutex()
    @Volatile
    private var syncRequestedAgain = false
    private val sessionId: String = UUID.randomUUID().toString()
    private val appOpenedThisSession = AtomicBoolean(false)
    private val initialDedupChecked = AtomicBoolean(false)
    private val coldStartInspected = AtomicBoolean(false)
    private val inFlightAnalyticsJobs = ConcurrentHashMap.newKeySet<Job>()

    private val _syncState = MutableStateFlow(SyncState())
    val syncState: StateFlow<SyncState> = _syncState.asStateFlow()

    private val _recoveryPromptState = MutableStateFlow<RecoveryPromptUiState?>(null)
    val recoveryPromptState: StateFlow<RecoveryPromptUiState?> = _recoveryPromptState.asStateFlow()

    private val _vaultAvailable = MutableStateFlow<Boolean?>(null)
    val vaultAvailable: StateFlow<Boolean?> = _vaultAvailable.asStateFlow()

    val outboxCountFlow: Flow<Int> = db.outboxDao().observeCount()

    val activeLogsFlow: Flow<List<WatchLog>> = combine(
        db.watchLogDao().observeActiveLogs(),
        db.titleDao().observeAll()
    ) { logEntities, titleEntities ->
        val titleMap = titleEntities.associate { it.id to it.toModel() }
        logEntities.map { entity ->
            val title = titleMap[entity.titleId] ?: Title(
                id = entity.titleId,
                type = TitleType.MOVIE,
                name = "Unknown"
            )
            entity.toModel(title)
        }
    }

    val bookClassificationsFlow: Flow<List<BookClassification>> =
        db.bookClassificationDao().observeAll().combine(MutableStateFlow(Unit)) { list, _ ->
            list.map { it.toModel() }
        }

    val recommendationStore: RecommendationStore = RecommendationStore(appContext)

    val recommendations: RecommendationCoordinator = RecommendationCoordinator(
        store = recommendationStore,
        prefs = prefs,
        api = api,
        isNetworkOnline = { isNetworkOnline() },
        trackEvent = { eventName, props -> trackEvent(eventName, props) }
    )

    val calendar: TimelineCalendarCoordinator = TimelineCalendarCoordinator(
        appContext = appContext,
        db = db,
        prefs = prefs,
        api = api,
        repoScope = repoScope,
        sessionId = sessionId,
        isNetworkOnline = { isNetworkOnline() },
        isAccountProtected = { isAwaitingRecoveryChoice() || prefs.current.authRevokedReconnectPending },
        upsertLogsFromServerPage = { logs -> upsertLogsFromServerPage(logs) }
    )

    init {
        api.onAuthRevoked = {
            repoScope.launch {
                handleAuthRevoked()
            }
        }
    }

    /**
     * Non-destructive 401 handler (#236): stops auto-reauth, clears only revoked `deviceId` and
     * `account_local`, and PRESERVES Room logs, `outbox`, and `account_cloud` while prompting
     * explicit user reconnect.
     */
    internal suspend fun handleAuthRevoked() {
        recoveryMutex.withLock {
            val prevUserId = prefs.current.userId
            val prevCode = prefs.current.pairingCode
            runCatching { recoveryVault.deleteLocalOnly() }
            prefs.clearRevokedDeviceOnly()
            prefs.setPairedAwaitingFullSync(false)
            _syncState.value = SyncState(SyncStatus.FAILED, SyncFailureReason.AUTH)
            if (!prevUserId.isNullOrBlank()) {
                _recoveryPromptState.value = RecoveryPromptUiState(
                    userId = prevUserId,
                    pairingCode = prevCode,
                    source = RecoveryCandidateSource.AUTH_REVOKED
                )
            }
        }
    }

    /**
     * Quarantines legacy `<= 2.0.8` Auto Backup state that arrived on a brand-new install
     * (`lastUpdateTime ≈ firstInstallTime` with no `boundDeviceSsaid`) BEFORE any network request
     * can reuse the old device's `deviceId`.
     */
    // Call during Application initialization before publishing this repository, or under recoveryMutex.
    internal fun quarantineRestoredBackupAtStartup(): Boolean {
        val snap = prefs.current
        if (snap.userId.isNullOrBlank() || snap.deviceId.isNullOrBlank() || !snap.boundDeviceSsaid.isNullOrBlank()) {
            return false
        }
        val timestamps = packageTimestampsProvider()
        val isFreshInstallWithRestoredData = timestamps != null &&
            timestamps.first > 0L &&
            kotlin.math.abs(timestamps.second - timestamps.first) <= LEGACY_FRESH_INSTALL_WINDOW_MS
        if (!isFreshInstallWithRestoredData) {
            prefs.setBoundDeviceSsaid(recoveryVault.currentAppScopedSsaid() ?: "upgraded-device")
            return false
        }

        val legacyUserId = snap.userId
        val legacyPairingCode = snap.pairingCode
        // Quarantine unverified backup strictly locally: NEVER touch `account_cloud` and NEVER send
        // server requests using unverified restored `deviceId` / `installToken`.
        prefs.clearAuthAndSyncState(legacyOwner = legacyUserId, legacyCode = legacyPairingCode)
        _recoveryPromptState.value = RecoveryPromptUiState(
            userId = legacyUserId,
            pairingCode = legacyPairingCode,
            source = RecoveryCandidateSource.LEGACY_AUTOBACKUP
        )
        return true
    }

    /**
     * Backfills Block Store `account_local` (+ E2EE `account_cloud` when available) and binds the
     * deterministic device-bound install token for active sessions without ever storing `deviceId`
     * in Block Store.
     */
    suspend fun backfillVaultIfNeeded() {
        val snap = prefs.current
        val userId = snap.userId?.takeIf { it.isNotBlank() } ?: return
        val deviceId = snap.deviceId?.takeIf { it.isNotBlank() } ?: return
        if (snap.authRevokedReconnectPending) return

        var code = snap.pairingCode?.takeIf { it.isNotBlank() }
        if (code == null && isNetworkOnline()) {
            val profile = runCatching { api.getProfile() }.getOrNull()
            if (profile != null && !profile.pairingCode.isNullOrBlank()) {
                prefs.saveProfile(profile.nickname, profile.personaKey, profile.pairingCode)
                code = profile.pairingCode.trim()
            }
        }
        if (code.isNullOrBlank()) return

        val outcome = recoveryVault.saveAccount(
            userId = userId,
            pairingCode = code,
            dismissedCloudUserId = prefs.current.dismissedCloudUserId
        )
        val nextBoundSsaid = outcome.ssaid ?: prefs.current.boundDeviceSsaid ?: "bound-pre26"
        if (prefs.current.boundDeviceSsaid != nextBoundSsaid) {
            prefs.setBoundDeviceSsaid(nextBoundSsaid)
        }

        val token = outcome.deviceBoundToken
        if (!token.isNullOrBlank() && isNetworkOnline()) {
            val sig = "$userId|$deviceId|${token.take(12)}"
            if (prefs.current.boundVaultTokenSignature != sig) {
                val bindRes = RevisitReminderApiClient.bindDeviceWithToken(
                    context = appContext,
                    installToken = token,
                    userId = userId,
                    deviceId = deviceId
                )
                if (bindRes.isSuccess) {
                    prefs.setBoundVaultTokenSignature(sig)
                }
            }
        }
    }

    private fun setConfirmationPromptLocked(
        userId: String,
        pairingCode: String?,
        source: RecoveryCandidateSource
    ) {
        prefs.setPendingRecoveryConfirmation(
            userId = userId,
            pairingCode = pairingCode,
            source = source.name
        )
        _recoveryPromptState.value = RecoveryPromptUiState(
            userId = userId,
            pairingCode = pairingCode,
            source = source
        )
    }

    private fun parseConfirmationSource(raw: String?): RecoveryCandidateSource =
        raw?.let { runCatching { RecoveryCandidateSource.valueOf(it) }.getOrNull() }
            ?: RecoveryCandidateSource.D2D_LOCAL

    private fun isAwaitingRecoveryChoice(): Boolean {
        val snap = prefs.current
        if (snap.pairedAwaitingFullSync) return false
        val prompt = _recoveryPromptState.value
        if (prompt != null && prompt.source != RecoveryCandidateSource.AUTH_REVOKED && !prompt.pairedAwaitingFullSync) {
            return true
        }
        return !snap.pendingConfirmationUserId.isNullOrBlank() ||
            !snap.pendingConfirmationPairingCode.isNullOrBlank()
    }

    private suspend fun ensureColdStartInspectedBeforeAuth() {
        if (coldStartInspected.get()) return
        val snap = prefs.current
        if (!snap.userId.isNullOrBlank() && !snap.deviceId.isNullOrBlank()) {
            coldStartInspected.set(true)
            return
        }
        recoveryMutex.withLock {
            if (!coldStartInspected.get()) {
                inspectAndPrepareColdStartLocked()
            }
        }
    }

    private suspend fun inspectAndPrepareColdStartLocked(): Pair<ColdStartRecoveryOutcome, Boolean> {
        _vaultAvailable.value = runCatching { recoveryVault.isAvailable() }.getOrDefault(false)
        try {
            if (quarantineRestoredBackupAtStartup()) {
                return if (_recoveryPromptState.value != null) {
                    ColdStartRecoveryOutcome.PROMPT_SHOWN to false
                } else {
                    ColdStartRecoveryOutcome.NONE to false
                }
            }

            val snap = prefs.current
            if (snap.authRevokedReconnectPending) {
                val uid = snap.revokedUserId ?: snap.userId.orEmpty()
                if (uid.isNotBlank()) {
                    _recoveryPromptState.value = RecoveryPromptUiState(
                        userId = uid,
                        pairingCode = snap.pairingCode,
                        source = RecoveryCandidateSource.AUTH_REVOKED
                    )
                    return ColdStartRecoveryOutcome.PROMPT_SHOWN to false
                }
                return ColdStartRecoveryOutcome.NONE to false
            }

            if (!snap.pendingSameDeviceRestoreUserId.isNullOrBlank()) {
                val res = if (isNetworkOnline()) {
                    resolvePendingSameDeviceRestoreLocked()
                } else {
                    ColdStartRecoveryOutcome.PENDING_OFFLINE_RESTORE
                }
                val needsFullPull = res == ColdStartRecoveryOutcome.RESTORED_SAME_DEVICE
                return res to needsFullPull
            }

            if (!snap.userId.isNullOrBlank() && !snap.deviceId.isNullOrBlank()) {
                runCatching { backfillVaultIfNeeded() }
                if (snap.pairedAwaitingFullSync && snap.pendingFullPull) {
                    return if (isNetworkOnline()) {
                        ColdStartRecoveryOutcome.ALREADY_AUTHENTICATED to true
                    } else {
                        _recoveryPromptState.value = RecoveryPromptUiState(
                            userId = snap.userId,
                            pairingCode = snap.pairingCode,
                            source = parseConfirmationSource(snap.pendingConfirmationSource),
                            pairedAwaitingFullSync = true,
                            errorType = RecoveryPromptError.NETWORK_OR_SERVER
                        )
                        scheduleBackgroundSync?.invoke()
                        ColdStartRecoveryOutcome.PROMPT_SHOWN to false
                    }
                }
                val needsFullPull = prefs.current.pendingFullPull && isNetworkOnline()
                return ColdStartRecoveryOutcome.ALREADY_AUTHENTICATED to needsFullPull
            }

            if (snap.localResetSuppressed) {
                return ColdStartRecoveryOutcome.NONE to false
            }

            if (!snap.pendingConfirmationUserId.isNullOrBlank() ||
                !snap.pendingConfirmationPairingCode.isNullOrBlank()
            ) {
                _recoveryPromptState.value = RecoveryPromptUiState(
                    userId = snap.pendingConfirmationUserId.orEmpty(),
                    pairingCode = snap.pendingConfirmationPairingCode,
                    source = parseConfirmationSource(snap.pendingConfirmationSource)
                )
                return ColdStartRecoveryOutcome.PROMPT_SHOWN to false
            }

            return when (val inspected = recoveryVault.inspectCandidate(dismissedCloudUserId = snap.dismissedCloudUserId)) {
                RecoveryInspectionResult.None -> ColdStartRecoveryOutcome.NONE to false

                is RecoveryInspectionResult.SameDeviceVerified -> {
                    if (!isNetworkOnline()) {
                        prefs.setPendingSameDeviceRestore(
                            userId = inspected.userId,
                            pairingCode = inspected.pairingCode,
                            token = inspected.deviceBoundToken
                        )
                        prefs.setPendingFullPull(true)
                        scheduleBackgroundSync?.invoke()
                        ColdStartRecoveryOutcome.PENDING_OFFLINE_RESTORE to false
                    } else {
                        val res = attemptSameDeviceRestoreOnlineLocked(
                            expectedUserId = inspected.userId,
                            pairingCode = inspected.pairingCode,
                            deviceBoundToken = inspected.deviceBoundToken
                        )
                        res to (res == ColdStartRecoveryOutcome.RESTORED_SAME_DEVICE)
                    }
                }

                is RecoveryInspectionResult.ConfirmationRequired -> {
                    setConfirmationPromptLocked(
                        userId = inspected.userId,
                        pairingCode = inspected.pairingCode,
                        source = inspected.source
                    )
                    ColdStartRecoveryOutcome.PROMPT_SHOWN to false
                }
            }
        } finally {
            coldStartInspected.set(true)
        }
    }

    /**
     * Runs once on cold start BEFORE automatic browser handoff:
     * 1. Quarantines any legacy `<= 2.0.8` Auto Backup arrival on a fresh install.
     * 2. Surfaces reconnect UI if a previous `401` revoked this device.
     * 3. Resolves pending offline same-device reinstall restore when online.
     * 4. Backfills vault for already-authenticated active sessions.
     * 5. Inspects Block Store (`account_local` / `account_cloud`):
     *    - Verified same-phone reinstall (`API >= 26` SSAID HMAC) -> restores silently via
     *      `/notification-devices/restore-session` (or falls back to 1-time confirmation if
     *      `found=false`/revoked; or queues offline restore without calling `/register`).
     *    - New device (D2D / Cloud / `API < 26`) -> shows 1-time confirmation sheet without
     *      reusing old `deviceId` or calling `/pair` before user confirmation.
     */
    suspend fun runColdStartRecovery(): ColdStartRecoveryOutcome {
        val (outcome, needsFullPullAfterLock) = recoveryMutex.withLock {
            inspectAndPrepareColdStartLocked()
        }
        if (needsFullPullAfterLock) {
            val fullPullOk = syncForHandoffFullPull()
            if (!fullPullOk) {
                if (outcome == ColdStartRecoveryOutcome.RESTORED_SAME_DEVICE) {
                    scheduleBackgroundSync?.invoke()
                    return ColdStartRecoveryOutcome.PENDING_OFFLINE_RESTORE
                }
                val after = prefs.current
                if (after.pairedAwaitingFullSync && !after.userId.isNullOrBlank() && !after.authRevokedReconnectPending) {
                    recoveryMutex.withLock {
                        _recoveryPromptState.value = RecoveryPromptUiState(
                            userId = after.userId,
                            pairingCode = after.pairingCode,
                            source = parseConfirmationSource(after.pendingConfirmationSource),
                            pairedAwaitingFullSync = true,
                            errorType = RecoveryPromptError.NETWORK_OR_SERVER
                        )
                    }
                    scheduleBackgroundSync?.invoke()
                    return ColdStartRecoveryOutcome.PROMPT_SHOWN
                }
            }
        }
        return outcome
    }

    private suspend fun resolvePendingSameDeviceRestoreLocked(): ColdStartRecoveryOutcome {
        val snap = prefs.current
        val uid = snap.pendingSameDeviceRestoreUserId ?: return ColdStartRecoveryOutcome.NONE
        val code = snap.pendingSameDevicePairingCode ?: return ColdStartRecoveryOutcome.NONE
        val token = snap.pendingSameDeviceToken ?: return ColdStartRecoveryOutcome.NONE
        if (!isNetworkOnline()) {
            return ColdStartRecoveryOutcome.PENDING_OFFLINE_RESTORE
        }
        return attemptSameDeviceRestoreOnlineLocked(
            expectedUserId = uid,
            pairingCode = code,
            deviceBoundToken = token
        )
    }

    private suspend fun attemptSameDeviceRestoreOnlineLocked(
        expectedUserId: String,
        pairingCode: String,
        deviceBoundToken: String
    ): ColdStartRecoveryOutcome {
        val restoreResult = RevisitReminderApiClient.restoreSessionWithToken(appContext, deviceBoundToken)
        if (restoreResult.isFailure) {
            prefs.setPendingSameDeviceRestore(expectedUserId, pairingCode, deviceBoundToken)
            prefs.setPendingFullPull(true)
            scheduleBackgroundSync?.invoke()
            return ColdStartRecoveryOutcome.PENDING_OFFLINE_RESTORE
        }

        val restored = restoreResult.getOrThrow()
        if (!restored.found || restored.userId != expectedUserId || restored.deviceId.isNullOrBlank()) {
            // Unlinked while uninstalled or token not previously bound -> never auto-pair silently;
            // ask user once via ConfirmationRequired.
            prefs.setPendingSameDeviceRestore(null, null, null)
            setConfirmationPromptLocked(
                userId = expectedUserId,
                pairingCode = pairingCode,
                source = RecoveryCandidateSource.D2D_LOCAL
            )
            return ColdStartRecoveryOutcome.PROMPT_SHOWN
        }

        val verifiedProfile = runCatching {
            api.getProfileForCredentials(restored.userId, restored.deviceId)
        }
        if (verifiedProfile.isFailure) {
            val err = verifiedProfile.exceptionOrNull()
            if (err is ApiException && (err.statusCode == 401 || err.statusCode == 404)) {
                prefs.setPendingSameDeviceRestore(null, null, null)
                setConfirmationPromptLocked(
                    userId = expectedUserId,
                    pairingCode = pairingCode,
                    source = RecoveryCandidateSource.D2D_LOCAL
                )
                return ColdStartRecoveryOutcome.PROMPT_SHOWN
            }
            prefs.setPendingSameDeviceRestore(expectedUserId, pairingCode, deviceBoundToken)
            prefs.setPendingFullPull(true)
            scheduleBackgroundSync?.invoke()
            return ColdStartRecoveryOutcome.PENDING_OFFLINE_RESTORE
        }

        val profile = verifiedProfile.getOrThrow()
        val resolvedCode = restored.pairingCode?.takeIf { it.isNotBlank() }
            ?: profile.pairingCode?.takeIf { it.isNotBlank() }
            ?: pairingCode
        prefs.setPendingSameDeviceRestore(null, null, null)
        prefs.clearPendingRecoveryConfirmation()
        prefs.setPairedAwaitingFullSync(false)
        prefs.setPendingFullPull(true)
        prefs.setLastSyncAt(null)
        prefs.setDismissedCloudUserId(null)
        prefs.saveAuth(restored.userId, restored.deviceId, resolvedCode)
        prefs.saveProfile(
            nickname = profile.nickname ?: restored.nickname,
            personaKey = profile.personaKey ?: PersonaKey.fromWire(restored.personaKey),
            pairingCode = resolvedCode
        )
        runCatching { backfillVaultIfNeeded() }
        return ColdStartRecoveryOutcome.RESTORED_SAME_DEVICE
    }

    /**
     * Explicit user confirmation on the 1-time recovery sheet ("기록 이어받기").
     * ALWAYS calls `POST /api/auth/pair` with `oldUserId = null` so a new `deviceId` is issued
     * without unintended server merge, verifies `paired.userId == candidate.userId`, pushes any
     * owned pre-prompt local `outbox`, and runs a full pull (`since = null` + valid `serverTime`).
     * Reuses the issued `(userId, deviceId)` on retry if pairing already succeeded while full sync failed.
     */
    suspend fun confirmAccountRecovery(): Boolean {
        val promptSnapshot = recoveryMutex.withLock {
            val prompt = _recoveryPromptState.value ?: return@withLock null
            val snap = prefs.current
            val alreadyPairedSameUser = snap.pairedAwaitingFullSync &&
                !snap.authRevokedReconnectPending &&
                !snap.userId.isNullOrBlank() &&
                !snap.deviceId.isNullOrBlank() &&
                (prompt.userId.isBlank() || snap.userId == prompt.userId)

            if (alreadyPairedSameUser) {
                prefs.setPendingFullPull(true)
                val nextPrompt = prompt.copy(
                    busy = true,
                    pairedAwaitingFullSync = true,
                    errorType = null
                )
                _recoveryPromptState.value = nextPrompt
                return@withLock nextPrompt
            }

            val code = prompt.pairingCode?.trim()?.takeIf { it.isNotEmpty() }
            if (code == null) {
                _recoveryPromptState.value = prompt.copy(busy = false, errorType = RecoveryPromptError.INVALID_CODE)
                return@withLock null
            }

            _recoveryPromptState.value = prompt.copy(busy = true, errorType = null)

            val paired = try {
                api.pair(code = code, oldUserId = null)
            } catch (e: ApiException) {
                if (e.statusCode == 400 || e.statusCode == 404) {
                    // Delete invalid local candidate ONLY; preserve `account_cloud` and local `outbox`/logs!
                    runCatching { recoveryVault.deleteLocalOnly() }
                    _recoveryPromptState.value = prompt.copy(busy = false, errorType = RecoveryPromptError.INVALID_CODE)
                } else {
                    _recoveryPromptState.value = prompt.copy(busy = false, errorType = RecoveryPromptError.NETWORK_OR_SERVER)
                }
                return@withLock null
            } catch (_: Exception) {
                _recoveryPromptState.value = prompt.copy(busy = false, errorType = RecoveryPromptError.NETWORK_OR_SERVER)
                return@withLock null
            }

            if (prompt.userId.isNotBlank() && paired.userId != prompt.userId) {
                _recoveryPromptState.value = prompt.copy(busy = false, errorType = RecoveryPromptError.USER_MISMATCH)
                return@withLock null
            }

            val finalCode = paired.pairingCode?.takeIf { it.isNotBlank() } ?: code
            prefs.setPendingSameDeviceRestore(null, null, null)
            prefs.setPendingFullPull(true)
            prefs.setLastSyncAt(null)
            prefs.setPairedAwaitingFullSync(true)
            prefs.setDismissedCloudUserId(null)
            prefs.saveAuth(paired.userId, paired.deviceId, finalCode)
            runCatching {
                val profile = api.getProfile()
                prefs.saveProfile(profile.nickname, profile.personaKey, profile.pairingCode ?: finalCode)
            }
            runCatching { backfillVaultIfNeeded() }
            repoScope.launch {
                runCatching {
                    RevisitReminderScheduler.bindDeviceIfAuthenticated(
                        context = appContext,
                        force = true,
                        explicitUserId = paired.userId,
                        explicitDeviceId = paired.deviceId
                    )
                }
            }
            trackEvent("login_success", mapOf("method" to "device_recovery"))
            val pairedPrompt = prompt.copy(
                userId = paired.userId,
                pairingCode = finalCode,
                busy = true,
                pairedAwaitingFullSync = true,
                errorType = null
            )
            _recoveryPromptState.value = pairedPrompt
            pairedPrompt
        } ?: return false

        val fullSyncOk = syncForHandoffFullPull()
        return recoveryMutex.withLock {
            if (fullSyncOk) {
                prefs.setPairedAwaitingFullSync(false)
                prefs.clearPendingRecoveryConfirmation()
                _recoveryPromptState.value = null
                true
            } else {
                scheduleBackgroundSync?.invoke()
                val after = prefs.current
                if (!after.authRevokedReconnectPending) {
                    _recoveryPromptState.value = (_recoveryPromptState.value ?: promptSnapshot).copy(
                        busy = false,
                        pairedAwaitingFullSync = true,
                        errorType = RecoveryPromptError.NETWORK_OR_SERVER
                    )
                }
                false
            }
        }
    }

    // Opening the manual code form is not consent to reset the transferred database.
    suspend fun openManualRecoveryLink() {
        recoveryMutex.withLock {
            if (_recoveryPromptState.value?.busy == false) {
                _recoveryPromptState.value = null
            }
        }
    }

    // Only the explicit Start fresh option discards records from a transferred legacy backup.
    // Other prompts can hold new local edits, which must remain available to sync.
    suspend fun dismissAccountRecoveryPrompt() {
        var shouldTriggerFreshSync = false
        recoveryMutex.withLock {
            val prompt = _recoveryPromptState.value ?: return@withLock
            if (prompt.busy) return@withLock
            if (prompt.pairedAwaitingFullSync || prefs.current.pairedAwaitingFullSync) {
                _recoveryPromptState.value = null
                scheduleBackgroundSync?.invoke()
                return@withLock
            }
            val legacyBackup = prefs.current.pendingConfirmationSource == RecoveryCandidateSource.LEGACY_AUTOBACKUP.name
            if (legacyBackup && prompt.source != RecoveryCandidateSource.LEGACY_AUTOBACKUP) return@withLock
            runCatching { recoveryVault.deleteLocalOnly() }
            val dismissedUid = prompt.userId.takeIf { it.isNotBlank() }
                ?: prefs.current.pendingConfirmationUserId
            if (!dismissedUid.isNullOrBlank()) {
                prefs.setDismissedCloudUserId(dismissedUid)
            }
            if (legacyBackup) {
                resetLocalDataInternal(notifyServerOnDisconnect = false)
                prefs.setLocalResetSuppressed(true)
                _recoveryPromptState.value = null
                return@withLock
            }
            prefs.clearPendingRecoveryConfirmation()
            prefs.setPairedAwaitingFullSync(false)
            prefs.setPendingSameDeviceRestore(null, null, null)
            _recoveryPromptState.value = null
            shouldTriggerFreshSync = saveMutex.withLock { db.outboxDao().getAll().isNotEmpty() }
        }
        if (shouldTriggerFreshSync && isNetworkOnline()) {
            triggerSyncAsync()
        }
    }

    fun reopenAuthRevokedPromptIfNeeded() {
        val snap = prefs.current
        if (snap.authRevokedReconnectPending) {
            val uid = snap.revokedUserId ?: snap.userId.orEmpty()
            if (uid.isNotBlank()) {
                _recoveryPromptState.value = RecoveryPromptUiState(
                    userId = uid,
                    pairingCode = snap.pairingCode,
                    source = RecoveryCandidateSource.AUTH_REVOKED
                )
            }
        }
    }

    suspend fun refreshVaultAvailability(): Boolean {
        val available = runCatching { recoveryVault.isAvailable() }.getOrDefault(false)
        _vaultAvailable.value = available
        return available
    }

    private fun refreshWidgetsSafe() {
        runCatching { QuickLogWidgetProvider.updateAllWidgets(appContext) }
    }

    fun isNetworkOnline(): Boolean {
        val cm = appContext.getSystemService(Context.CONNECTIVITY_SERVICE) as? ConnectivityManager
            ?: return true
        val network = cm.activeNetwork ?: return false
        val caps = cm.getNetworkCapabilities(network) ?: return false
        return caps.hasCapability(NetworkCapabilities.NET_CAPABILITY_INTERNET)
    }

    /**
     * Ensures anonymous auth exists ONLY when explicitly needed (first log save, pairing, feedback, reactions).
     * Never called automatically on first cold launch, and NEVER creates an orphan account while a
     * same-device reinstall restore, new-device recovery choice, or revoked-device reconnect is pending.
     */
    suspend fun ensureAuthenticated(): Pair<String, String> {
        if (prefs.current.userId.isNullOrBlank()) {
            ensureColdStartInspectedBeforeAuth()
        }
        val snap = prefs.current
        if (!snap.userId.isNullOrBlank() && !snap.deviceId.isNullOrBlank() && !snap.authRevokedReconnectPending) {
            return snap.userId to snap.deviceId
        }
        if (snap.authRevokedReconnectPending) {
            throw ApiException(401, "Device disconnected; reconnect required")
        }
        if (!snap.pendingSameDeviceRestoreUserId.isNullOrBlank()) {
            if (isNetworkOnline()) {
                recoveryMutex.withLock {
                    resolvePendingSameDeviceRestoreLocked()
                }
            }
            val after = prefs.current
            if (!after.userId.isNullOrBlank() && !after.deviceId.isNullOrBlank() && !after.authRevokedReconnectPending) {
                return after.userId to after.deviceId
            }
            throw IOException("Pending same-device restore unresolved")
        }
        if (isAwaitingRecoveryChoice()) {
            throw IOException("Awaiting user recovery confirmation")
        }
        val registered = api.register()
        prefs.saveAuth(registered.userId, registered.deviceId, registered.pairingCode)
        repoScope.launch {
            runCatching { backfillVaultIfNeeded() }
            runCatching {
                RevisitReminderScheduler.bindDeviceIfAuthenticated(
                    context = appContext,
                    force = true,
                    explicitUserId = registered.userId,
                    explicitDeviceId = registered.deviceId
                )
            }
        }
        return registered.userId to registered.deviceId
    }

    private suspend fun findAllMatchingLocalTitlesLocked(
        candidate: Title,
        extraTitleId: String? = null
    ): List<Title> {
        val all = db.titleDao().getAll().map { it.toModel() }
        val targetIsbn = if (candidate.type == TitleType.BOOK) {
            BookshelfBuilder.normalizeBookIsbn13(candidate)
        } else {
            null
        }
        return all.filter { t ->
            t.id == candidate.id ||
                (extraTitleId != null && t.id == extraTitleId) ||
                (candidate.provider != null &&
                    candidate.provider != Provider.LOCAL &&
                    !candidate.providerId.isNullOrBlank() &&
                    t.provider == candidate.provider &&
                    t.providerId == candidate.providerId) ||
                (candidate.type == TitleType.BOOK &&
                    t.type == TitleType.BOOK &&
                    !targetIsbn.isNullOrBlank() &&
                    BookshelfBuilder.normalizeBookIsbn13(t) == targetIsbn)
        }
    }

    /**
     * Resolves an existing local title by ID, `provider+providerId`, or normalized `isbn13` for books,
     * preferring the canonical row that already holds an active synced watch log.
     */
    suspend fun findMatchingLocalTitle(candidate: Title): Title? {
        val matches = findAllMatchingLocalTitlesLocked(candidate)
        if (matches.isEmpty()) return null
        if (matches.size == 1) return matches.first()
        for (m in matches) {
            val active = db.watchLogDao().getActiveByTitleId(m.id)
            if (active.any { it.syncStatus == "synced" }) return m
        }
        for (m in matches) {
            if (db.watchLogDao().getActiveByTitleId(m.id).isNotEmpty()) return m
        }
        return matches.firstOrNull { it.id == candidate.id } ?: matches.firstOrNull()
    }

    private data class LocalSaveOutcome(
        val effectiveTitle: Title,
        val matchedTitleIds: Set<String>,
        val logModel: WatchLog,
        val isNewLog: Boolean,
        val isFirstEverActiveLog: Boolean
    )

    /**
     * Local-first save (create or update) for a title's watch/read log + Outbox enqueue + async sync.
     * Protected by `saveMutex` and monotonic `OutboxEntity.revision` so rapid edits while a sync push
     * is in flight can never drop the newer revision (F01).
     */
    suspend fun saveLogForTitle(
        rawTitle: Title,
        draft: LogDraft,
        awaitSync: Boolean = false,
        existingLogId: String? = null
    ): WatchLog {
        val outcome = saveMutex.withLock {
            val now = RecordDate.nowIso()
            val hadActiveLogsBefore = db.watchLogDao().getActiveLogs().isNotEmpty()
            val explicitLog = existingLogId?.takeIf { it.isNotBlank() }
                ?.let { db.watchLogDao().getById(it) }
                ?.takeIf { it.deletedAt == null }
            val matchingTitles = findAllMatchingLocalTitlesLocked(rawTitle, explicitLog?.titleId)
            val matchedTitle = explicitLog?.let { l ->
                matchingTitles.firstOrNull { it.id == l.titleId }
                    ?: db.titleDao().getById(l.titleId)?.toModel()
            } ?: matchingTitles.firstOrNull { m ->
                db.watchLogDao().getActiveByTitleId(m.id).any { it.syncStatus == "synced" }
            } ?: matchingTitles.firstOrNull { m ->
                db.watchLogDao().getActiveByTitleId(m.id).isNotEmpty()
            } ?: matchingTitles.firstOrNull { it.id == rawTitle.id }
                ?: matchingTitles.firstOrNull()

            val keepMatchedExternalProvider = matchedTitle?.provider != null &&
                matchedTitle.provider != Provider.LOCAL &&
                (rawTitle.provider == null || rawTitle.provider == Provider.LOCAL)
            val effectiveProvider = if (keepMatchedExternalProvider) {
                matchedTitle?.provider
            } else {
                rawTitle.provider ?: matchedTitle?.provider
            }
            val effectiveProviderId = if (keepMatchedExternalProvider) {
                matchedTitle?.providerId
            } else {
                rawTitle.providerId ?: matchedTitle?.providerId
            }

            val effectiveTitle = (matchedTitle ?: rawTitle).copy(
                name = rawTitle.name.ifBlank { matchedTitle?.name.orEmpty() },
                posterUrl = rawTitle.posterUrl ?: matchedTitle?.posterUrl,
                year = rawTitle.year ?: matchedTitle?.year,
                genres = rawTitle.genres ?: matchedTitle?.genres,
                directors = rawTitle.directors ?: matchedTitle?.directors,
                cast = rawTitle.cast ?: matchedTitle?.cast,
                overview = rawTitle.overview ?: matchedTitle?.overview,
                author = rawTitle.author ?: matchedTitle?.author,
                publisher = rawTitle.publisher ?: matchedTitle?.publisher,
                isbn10 = rawTitle.isbn10 ?: matchedTitle?.isbn10,
                isbn13 = rawTitle.isbn13 ?: matchedTitle?.isbn13,
                pubdate = rawTitle.pubdate ?: matchedTitle?.pubdate,
                provider = effectiveProvider,
                providerId = effectiveProviderId,
                updatedAt = now
            )
            db.titleDao().upsert(TitleEntity.fromModel(effectiveTitle))

            for (dupTitle in matchingTitles) {
                if (dupTitle.id != effectiveTitle.id) {
                    db.watchLogDao().remapTitleId(oldTitleId = dupTitle.id, newTitleId = effectiveTitle.id)
                    remapOutboxTitleIdLocked(oldTitleId = dupTitle.id, newTitleId = effectiveTitle.id)
                    db.titleDao().deleteById(dupTitle.id)
                }
            }

            val activeForEffective = db.watchLogDao().getActiveByTitleId(effectiveTitle.id)
            val existingLog = explicitLog?.let { exp ->
                activeForEffective.firstOrNull { it.id == exp.id } ?: exp.copy(titleId = effectiveTitle.id)
            } ?: activeForEffective.firstOrNull { it.syncStatus == "synced" }
                ?: activeForEffective.firstOrNull()
            val logId = existingLog?.id ?: UUID.randomUUID().toString()
            val pendingForTarget = db.outboxDao().getByTargetLogId(logId)
            val pendingForAnyMatching = pendingForTarget ?: activeForEffective.firstNotNullOfOrNull { dup ->
                db.outboxDao().getByTargetLogId(dup.id)
            }
            for (dupLog in activeForEffective) {
                if (dupLog.id != logId) {
                    db.watchLogHistoryDao().remapLogId(oldLogId = dupLog.id, newLogId = logId)
                    db.outboxDao().deleteByTargetLogId(dupLog.id)
                    db.watchLogDao().deleteById(dupLog.id)
                }
            }
            val pendingChange = pendingForAnyMatching?.let {
                runCatching { json.decodeFromString<SyncLogChange>(it.logChangeJson) }.getOrNull()
            }
            val pendingPayload = pendingChange?.payload
            val effectiveNow = nextMonotonicIsoTimestamp(now, existingLog?.updatedAt, pendingChange?.updatedAt)
            val createdAt = existingLog?.createdAt ?: effectiveNow
            val watchedAt = RecordDate.resolveWatchedAt(
                selectedDate = RecordDate.recordDateInput(draft.watchedAt),
                previousIso = existingLog?.watchedAt ?: draft.watchedAt
            )

            if (!draft.ott.isNullOrBlank()) {
                prefs.addCustomPlatform(effectiveTitle.type == TitleType.BOOK, draft.ott)
            }

            val resolvedRatingIntent = when {
                draft.ratingIntent == RatingChangeIntent.SET && draft.rating != null -> RatingChangeIntent.SET
                draft.ratingIntent == RatingChangeIntent.CLEAR -> RatingChangeIntent.CLEAR
                else -> RatingChangeIntent.UNCHANGED
            }
            val effectiveLocalRating: Double? = when (resolvedRatingIntent) {
                RatingChangeIntent.SET -> draft.rating
                RatingChangeIntent.CLEAR -> null
                RatingChangeIntent.UNCHANGED -> existingLog?.rating
            }
            val outboundRating: Double?
            val outboundClearRating: Boolean?
            when (resolvedRatingIntent) {
                RatingChangeIntent.SET -> {
                    outboundRating = draft.rating
                    outboundClearRating = null
                }
                RatingChangeIntent.CLEAR -> {
                    outboundRating = null
                    outboundClearRating = true
                }
                RatingChangeIntent.UNCHANGED -> {
                    when {
                        pendingPayload?.clearRating == true -> {
                            outboundRating = null
                            outboundClearRating = true
                        }
                        pendingPayload?.rating != null -> {
                            outboundRating = pendingPayload.rating
                            outboundClearRating = null
                        }
                        else -> {
                            outboundRating = null
                            outboundClearRating = null
                        }
                    }
                }
            }

            val logModel = WatchLog(
                id = logId,
                title = effectiveTitle,
                status = draft.status,
                rating = effectiveLocalRating,
                note = draft.note?.trim()?.takeIf { it.isNotEmpty() },
                spoiler = draft.spoiler,
                ott = draft.ott?.trim()?.takeIf { it.isNotEmpty() },
                seasonNumber = draft.seasonNumber,
                episodeNumber = draft.episodeNumber,
                seasonPosterUrl = draft.seasonPosterUrl,
                seasonYear = draft.seasonYear,
                origin = draft.origin,
                syncStatus = "pending",
                updatedAt = effectiveNow,
                deletedAt = null,
                watchedAt = watchedAt,
                place = draft.place,
                occasion = draft.occasion,
                createdAt = createdAt
            )

            db.watchLogDao().upsert(WatchLogEntity.fromModel(logModel))
            db.watchLogHistoryDao().upsert(
                WatchLogHistoryEntity.fromModel(
                    WatchLogHistory(
                        id = "${LOCAL_HISTORY_ID_PREFIX}${UUID.randomUUID()}",
                        logId = logId,
                        recordedAt = effectiveNow,
                        status = logModel.status,
                        rating = effectiveLocalRating,
                        note = logModel.note,
                        spoiler = logModel.spoiler,
                        ott = logModel.ott,
                        seasonNumber = logModel.seasonNumber,
                        episodeNumber = logModel.episodeNumber,
                        seasonPosterUrl = logModel.seasonPosterUrl,
                        seasonYear = logModel.seasonYear,
                        origin = logModel.origin,
                        watchedAt = logModel.watchedAt,
                        place = logModel.place,
                        occasion = logModel.occasion
                    )
                )
            )

            val logChange = SyncLogChange(
                id = logId,
                op = "upsert",
                updatedAt = effectiveNow,
                payload = SyncLogUpsertPayload(
                    titleId = effectiveTitle.id,
                    status = logModel.status,
                    rating = outboundRating,
                    clearRating = outboundClearRating,
                    note = logModel.note,
                    ott = logModel.ott,
                    seasonNumber = logModel.seasonNumber,
                    episodeNumber = logModel.episodeNumber,
                    seasonPosterUrl = logModel.seasonPosterUrl,
                    seasonYear = logModel.seasonYear,
                    origin = logModel.origin ?: "LOG",
                    spoiler = logModel.spoiler,
                    watchedAt = logModel.watchedAt,
                    place = logModel.place,
                    occasion = logModel.occasion
                )
            )
            val titleChange = SyncTitleChange(
                id = effectiveTitle.id,
                op = "upsert",
                updatedAt = effectiveNow,
                payload = SyncTitleUpsertPayload(
                    type = effectiveTitle.type,
                    name = effectiveTitle.name,
                    year = effectiveTitle.year,
                    genres = effectiveTitle.genres,
                    directors = effectiveTitle.directors,
                    cast = effectiveTitle.cast,
                    overview = effectiveTitle.overview,
                    posterUrl = effectiveTitle.posterUrl,
                    author = effectiveTitle.author,
                    publisher = effectiveTitle.publisher,
                    isbn10 = effectiveTitle.isbn10,
                    isbn13 = effectiveTitle.isbn13,
                    pubdate = effectiveTitle.pubdate,
                    provider = effectiveTitle.provider,
                    providerId = effectiveTitle.providerId
                )
            )

            val pendingForLog = db.outboxDao().getByTargetLogId(logId)
            val outboxId = pendingForLog?.id ?: UUID.randomUUID().toString()
            val outboxType = pendingForLog?.type ?: if (existingLog == null) "create_log" else "update_log"
            val nextRevision = (pendingForLog?.revision ?: 0L) + 1L

            db.outboxDao().upsert(
                OutboxEntity(
                    id = outboxId,
                    type = outboxType,
                    targetLogId = logId,
                    logChangeJson = json.encodeToString(logChange),
                    titleChangeJson = json.encodeToString(titleChange),
                    createdAt = pendingForLog?.createdAt ?: effectiveNow,
                    lastError = null,
                    revision = nextRevision
                )
            )

            LocalSaveOutcome(
                effectiveTitle = effectiveTitle,
                matchedTitleIds = (matchingTitles.map { it.id } + listOf(rawTitle.id, effectiveTitle.id)).toSet(),
                logModel = logModel,
                isNewLog = existingLog == null,
                isFirstEverActiveLog = existingLog == null && !hadActiveLogsBefore
            )
        }

        if (outcome.logModel.status != LogStatus.IN_PROGRESS) {
            RevisitReminderNotifier.dismissIfActiveSeriesTargetMatches(appContext, outcome.matchedTitleIds)
        }
        calendar.notifyRecordsChanged()
        refreshWidgetsSafe()
        prefs.incrementNativeLogSavesCount()

        if (outcome.isNewLog) {
            val eventProps = mapOf(
                "contentType" to outcome.effectiveTitle.type.wireValue,
                "status" to outcome.logModel.status.name,
                "hasNote" to (outcome.logModel.note != null),
                "hasPlace" to (outcome.logModel.place != null),
                "hasOccasion" to (outcome.logModel.occasion != null),
                "origin" to (outcome.logModel.origin ?: "LOG")
            )
            if (outcome.isFirstEverActiveLog) {
                trackEvent("first_log_create", eventProps)
            }
            trackEvent("log_create", eventProps)
        }

        if (outcome.effectiveTitle.type == TitleType.BOOK) {
            repoScope.launch {
                ensureBookClassificationsCached(listOf(outcome.effectiveTitle))
            }
        }

        return if (awaitSync) {
            syncOutbox()
            getCanonicalLogAfterSync(outcome.effectiveTitle, outcome.logModel.id) ?: outcome.logModel
        } else {
            triggerSyncAsync()
            outcome.logModel
        }
    }

    private fun parseIsoInstantOrNull(iso: String?): Instant? {
        if (iso.isNullOrBlank()) return null
        runCatching { return OffsetDateTime.parse(iso).toInstant() }
        runCatching { return Instant.parse(iso) }
        return null
    }

    private fun nextMonotonicIsoTimestamp(nowIso: String, vararg previousIsos: String?): String {
        val nowInstant = parseIsoInstantOrNull(nowIso) ?: Instant.now()
        val maxPrev = previousIsos.mapNotNull { parseIsoInstantOrNull(it) }.maxOrNull() ?: return nowIso
        val minNext = maxPrev.plusMillis(1)
        if (nowInstant.isAfter(minNext)) return nowIso
        return OffsetDateTime.ofInstant(minNext, ZoneId.systemDefault())
            .format(DateTimeFormatter.ISO_OFFSET_DATE_TIME)
    }

    private suspend fun getCanonicalLogAfterSync(originalTitle: Title, fallbackLogId: String): WatchLog? {
        val canonicalTitle = findMatchingLocalTitle(originalTitle) ?: originalTitle
        val logEntity = db.watchLogDao().getActiveByTitleId(canonicalTitle.id).firstOrNull()
            ?: db.watchLogDao().getById(fallbackLogId)
            ?: return null
        val title = db.titleDao().getById(logEntity.titleId)?.toModel() ?: canonicalTitle
        return logEntity.toModel(title)
    }

    fun triggerSyncAsync() {
        repoScope.launch {
            runCatching { syncOutbox() }
                .onFailure { err ->
                    if (err is CancellationException) throw err
                    _syncState.value = SyncState(SyncStatus.FAILED, SyncFailureReason.REQUEST)
                }
        }
    }

    /**
     * Mutex-guarded Outbox push + pull + canonical ID remapping (faithful port of `sync.ts` with F01 + F02 protection).
     */
    suspend fun syncOutbox(): SyncState {
        syncRequestedAgain = true
        if (syncMutex.isLocked) {
            return syncMutex.withLock { _syncState.value }
        }
        return syncMutex.withLock {
            var latestState = _syncState.value
            while (syncRequestedAgain) {
                syncRequestedAgain = false
                latestState = runSingleSyncCycle()
                _syncState.value = latestState
            }
            latestState
        }
    }

    /**
     * Runs a dedicated full sync (`since = null`) strictly serialized under `syncMutex` so an
     * overlapping incremental sync response can never refill `lastSyncAt` before handoff pulls,
     * pull failures are never masked by an empty outbox, and completion requires a valid
     * `serverTime` checkpoint to be received and persisted by this full pull.
     */
    private suspend fun syncForHandoffFullPull(): Boolean = withContext(Dispatchers.IO) {
        val wasPendingBeforeLock = prefs.current.pendingFullPull
        syncMutex.withLock {
            val alreadyCompletedByConcurrentFullPull = wasPendingBeforeLock &&
                !prefs.current.userId.isNullOrBlank() &&
                !prefs.current.pendingFullPull &&
                normalizeValidServerTime(prefs.current.lastSyncAt) != null &&
                saveMutex.withLock { db.outboxDao().getAll().isEmpty() }
            if (alreadyCompletedByConcurrentFullPull) {
                while (syncRequestedAgain) {
                    syncRequestedAgain = false
                    _syncState.value = runSingleSyncCycle()
                }
                return@withLock true
            }
            syncRequestedAgain = false
            prefs.setLastSyncAt(null)
            val handoffResult = runSingleSyncCycle(
                forceFullPull = true,
                failOnPullError = true,
                requireValidServerTime = true
            )
            _syncState.value = handoffResult
            val handoffSucceeded = handoffResult.status == SyncStatus.IDLE &&
                !prefs.current.pendingFullPull &&
                normalizeValidServerTime(prefs.current.lastSyncAt) != null &&
                saveMutex.withLock { db.outboxDao().getAll().isEmpty() }
            while (syncRequestedAgain) {
                syncRequestedAgain = false
                _syncState.value = runSingleSyncCycle()
            }
            handoffSucceeded
        }
    }

    private fun normalizeValidServerTime(raw: String?): String? {
        val cleaned = raw?.trim()?.takeIf { it.isNotEmpty() } ?: return null
        val isIsoTimestamp = runCatching { Instant.parse(cleaned) }.isSuccess ||
            runCatching { OffsetDateTime.parse(cleaned) }.isSuccess
        return if (isIsoTimestamp) cleaned else null
    }

    private suspend fun runSingleSyncCycle(
        forceFullPull: Boolean = false,
        failOnPullError: Boolean = false,
        requireValidServerTime: Boolean = false
    ): SyncState {
        if (prefs.current.userId.isNullOrBlank()) {
            ensureColdStartInspectedBeforeAuth()
        }
        if (isAwaitingRecoveryChoice()) {
            return SyncState(SyncStatus.IDLE, null)
        }
        if (initialDedupChecked.compareAndSet(false, true)) {
            deduplicateLocalRecordsIfNeeded()
        }
        val items = saveMutex.withLock { db.outboxDao().getAll() }
        val snap = prefs.current
        val hasStoredUser = !snap.userId.isNullOrBlank()
        val hasPendingRestore = !snap.pendingSameDeviceRestoreUserId.isNullOrBlank()
        val hasPendingFullPull = snap.pendingFullPull
        if (items.isEmpty() && !hasStoredUser && !hasPendingRestore && !hasPendingFullPull) {
            return SyncState(SyncStatus.IDLE, null)
        }

        if (snap.authRevokedReconnectPending) {
            return SyncState(SyncStatus.FAILED, SyncFailureReason.AUTH)
        }

        if (!isNetworkOnline()) {
            if (items.isNotEmpty() || hasPendingRestore || hasPendingFullPull) {
                scheduleBackgroundSync?.invoke()
            }
            return SyncState(SyncStatus.OFFLINE, null)
        }

        _syncState.value = SyncState(SyncStatus.SYNCING, null)

        val (userId, deviceId) = try {
            ensureAuthenticated()
        } catch (e: ApiException) {
            if (e.statusCode == 401) {
                return SyncState(SyncStatus.FAILED, SyncFailureReason.AUTH)
            }
            if (items.isNotEmpty() || hasPendingRestore || hasPendingFullPull) scheduleBackgroundSync?.invoke()
            return SyncState(SyncStatus.FAILED, SyncFailureReason.AUTH)
        } catch (_: Exception) {
            if (items.isNotEmpty() || hasPendingRestore || hasPendingFullPull) scheduleBackgroundSync?.invoke()
            return SyncState(SyncStatus.FAILED, SyncFailureReason.AUTH)
        }

        var pushFailure: SyncFailureReason? = null
        for (item in items) {
            val sentRevision = item.revision
            try {
                val logChange = json.decodeFromString<SyncLogChange>(item.logChangeJson)
                val titleChange = item.titleChangeJson?.let { json.decodeFromString<SyncTitleChange>(it) }
                val res = api.pushSync(
                    SyncPushRequest(
                        userId = userId,
                        deviceId = deviceId,
                        clientTime = RecordDate.nowIso(),
                        changes = SyncChangesPayload(
                            logs = listOf(logChange),
                            titles = listOfNotNull(titleChange)
                        )
                    )
                )
                val rejectedIds = res.rejected.map { it.id }.toSet()
                if (logChange.id in rejectedIds) {
                    saveMutex.withLock {
                        val currentItem = db.outboxDao().getAll().firstOrNull { it.id == item.id }
                        if (currentItem != null && currentItem.revision == sentRevision) {
                            db.outboxDao().updateError(item.id, "Sync rejected")
                            db.watchLogDao().updateSyncStatus(currentItem.targetLogId, "failed")
                        } else {
                            syncRequestedAgain = true
                        }
                    }
                    if (!syncRequestedAgain) {
                        pushFailure = SyncFailureReason.REJECTED
                        break
                    }
                    continue
                }

                val revisionMatched = saveMutex.withLock {
                    val currentItem = db.outboxDao().getAll().firstOrNull { it.id == item.id }
                    val targetIdAfterPush = currentItem?.targetLogId ?: item.targetLogId
                    val deleted = db.outboxDao().deleteIfRevisionMatches(item.id, sentRevision)
                    if (deleted > 0) {
                        db.watchLogDao().updateSyncStatus(targetIdAfterPush, "synced")
                        true
                    } else {
                        false
                    }
                }
                if (!revisionMatched) {
                    // User saved a newer revision while pushSync was in flight; re-run loop immediately!
                    syncRequestedAgain = true
                }
            } catch (e: Exception) {
                saveMutex.withLock {
                    val currentItem = db.outboxDao().getAll().firstOrNull { it.id == item.id }
                    if (currentItem != null && currentItem.revision == sentRevision) {
                        db.outboxDao().updateError(item.id, e.message ?: "Sync failed")
                        db.watchLogDao().updateSyncStatus(currentItem.targetLogId, "failed")
                    } else {
                        syncRequestedAgain = true
                    }
                }
                pushFailure = if (e is ApiException && e.statusCode == 401) {
                    SyncFailureReason.AUTH
                } else {
                    SyncFailureReason.REQUEST
                }
                scheduleBackgroundSync?.invoke()
                break
            }
        }

        val effectiveForceFull = forceFullPull || prefs.current.pendingFullPull
        val effectiveRequireValidServerTime = requireValidServerTime || prefs.current.pendingFullPull
        if (pushFailure == null || !effectiveForceFull) {
            try {
                pullChangesInternal(
                    forceFull = effectiveForceFull,
                    requireValidServerTime = effectiveRequireValidServerTime
                )
            } catch (e: Exception) {
                if (e is CancellationException) throw e
                android.util.Log.w(
                    "OttlineSync",
                    "pullChangesInternal failed (${e::class.java.simpleName}): ${e.message?.take(180)}"
                )
                if (pushFailure == null && (failOnPullError || items.isNotEmpty() || prefs.current.pendingFullPull)) {
                    pushFailure = SyncFailureReason.REQUEST
                }
            }
        }

        if (pushFailure == null &&
            prefs.current.pairedAwaitingFullSync &&
            !prefs.current.pendingFullPull &&
            normalizeValidServerTime(prefs.current.lastSyncAt) != null &&
            saveMutex.withLock { db.outboxDao().getAll().isEmpty() }
        ) {
            prefs.setPairedAwaitingFullSync(false)
            prefs.clearPendingRecoveryConfirmation()
            _recoveryPromptState.value = null
        }

        runCatching {
            RevisitReminderNotifier.reconcileActiveSeriesNotificationWithLocalDb(appContext, db)
        }
        refreshWidgetsSafe()

        return if (pushFailure != null) {
            SyncState(SyncStatus.FAILED, pushFailure)
        } else {
            SyncState(SyncStatus.IDLE, null)
        }
    }

    private suspend fun remapOutboxTitleIdLocked(oldTitleId: String, newTitleId: String) {
        if (oldTitleId == newTitleId) return
        val allOutbox = db.outboxDao().getAll()
        for (entry in allOutbox) {
            val logChange = runCatching { json.decodeFromString<SyncLogChange>(entry.logChangeJson) }.getOrNull() ?: continue
            val titleChange = entry.titleChangeJson?.let {
                runCatching { json.decodeFromString<SyncTitleChange>(it) }.getOrNull()
            }
            val needsLogUpdate = logChange.payload?.titleId == oldTitleId
            val needsTitleUpdate = titleChange?.id == oldTitleId
            if (!needsLogUpdate && !needsTitleUpdate) continue

            val nextLogChange = if (needsLogUpdate) {
                logChange.copy(payload = logChange.payload?.copy(titleId = newTitleId))
            } else {
                logChange
            }
            val nextTitleChange = if (needsTitleUpdate) {
                titleChange.copy(id = newTitleId)
            } else {
                titleChange
            }
            db.outboxDao().remapIds(
                id = entry.id,
                newLogId = entry.targetLogId,
                logJson = json.encodeToString(nextLogChange),
                titleJson = nextTitleChange?.let { json.encodeToString(it) }
            )
        }
    }

    private suspend fun remapOutboxLogAndTitleIdLocked(
        oldLogId: String,
        newLogId: String,
        newTitleId: String
    ) {
        val entry = db.outboxDao().getByTargetLogId(oldLogId) ?: return
        val logChange = runCatching { json.decodeFromString<SyncLogChange>(entry.logChangeJson) }.getOrNull() ?: return
        val titleChange = entry.titleChangeJson?.let {
            runCatching { json.decodeFromString<SyncTitleChange>(it) }.getOrNull()
        }
        val nextLogChange = logChange.copy(
            id = newLogId,
            payload = logChange.payload?.copy(titleId = newTitleId)
        )
        val nextTitleChange = titleChange?.copy(id = newTitleId)
        db.outboxDao().remapIds(
            id = entry.id,
            newLogId = newLogId,
            logJson = json.encodeToString(nextLogChange),
            titleJson = nextTitleChange?.let { json.encodeToString(it) }
        )
    }

    private class LocalTitleIndex(initial: List<Title>) {
        private val byId = LinkedHashMap<String, Title>(initial.size * 2 + 16)
        private val idsByProviderKey = HashMap<String, LinkedHashSet<String>>()
        private val idsByIsbn13 = HashMap<String, LinkedHashSet<String>>()

        init {
            for (title in initial) {
                put(title)
            }
        }

        private fun providerKey(title: Title): String? {
            val provider = title.provider ?: return null
            if (provider == Provider.LOCAL) return null
            val providerId = title.providerId?.takeIf { it.isNotBlank() } ?: return null
            return "${provider.name}|$providerId"
        }

        private fun bookIsbnKey(title: Title): String? {
            if (title.type != TitleType.BOOK) return null
            return BookshelfBuilder.normalizeBookIsbn13(title)?.takeIf { it.isNotBlank() }
        }

        fun getById(id: String): Title? = byId[id]

        fun put(title: Title) {
            remove(title.id)
            byId[title.id] = title
            providerKey(title)?.let { key ->
                idsByProviderKey.getOrPut(key) { LinkedHashSet() }.add(title.id)
            }
            bookIsbnKey(title)?.let { isbn ->
                idsByIsbn13.getOrPut(isbn) { LinkedHashSet() }.add(title.id)
            }
        }

        fun remove(id: String) {
            val prev = byId.remove(id) ?: return
            providerKey(prev)?.let { key ->
                idsByProviderKey[key]?.remove(id)
            }
            bookIsbnKey(prev)?.let { isbn ->
                idsByIsbn13[isbn]?.remove(id)
            }
        }

        fun findMatches(candidate: Title): List<Title> {
            val matchedIds = LinkedHashSet<String>()
            if (byId.containsKey(candidate.id)) {
                matchedIds.add(candidate.id)
            }
            providerKey(candidate)?.let { key ->
                idsByProviderKey[key]?.let { matchedIds.addAll(it) }
            }
            bookIsbnKey(candidate)?.let { isbn ->
                idsByIsbn13[isbn]?.let { matchedIds.addAll(it) }
            }
            return matchedIds.mapNotNull { byId[it] }
        }
    }

    private suspend fun pullChangesInternal(
        forceFull: Boolean = false,
        requireValidServerTime: Boolean = false
    ) = withContext(Dispatchers.IO) {
        val since = if (forceFull) null else prefs.current.lastSyncAt
        val pull = api.pullSync(since)
        val validServerTime = normalizeValidServerTime(pull.serverTime)
        if (requireValidServerTime && validServerTime == null) {
            throw IllegalStateException("Sync pull response missing valid serverTime")
        }

        val pulledTitleIds = pull.changes.titles.mapTo(HashSet()) { it.id }
        val candidateMissingIds = pull.changes.logs
            .filter { it.deletedAt.isNullOrBlank() && it.titleId.isNotBlank() && it.titleId !in pulledTitleIds }
            .map { it.titleId }
            .distinct()
        val missingTitleIds = if (candidateMissingIds.isEmpty()) {
            emptyList()
        } else {
            val existingTitleIds = db.titleDao().getAll().mapTo(HashSet()) { it.id }
            candidateMissingIds.filter { it !in existingTitleIds }
        }
        val fetchedMissingTitles = mutableMapOf<String, Title>()
        for (tid in missingTitleIds) {
            runCatching { api.getTitle(tid) }.getOrNull()?.let { fetchedMissingTitles[tid] = it }
        }

        saveMutex.withLock {
            val localTitleIndex = LocalTitleIndex(db.titleDao().getAll().map { it.toModel() })
            val pulledTitles = LinkedHashMap<String, Title>(pull.changes.titles.size + fetchedMissingTitles.size)
            val titlesToUpsert = ArrayList<TitleEntity>(pull.changes.titles.size + fetchedMissingTitles.size)

            for (serverTitle in pull.changes.titles + fetchedMissingTitles.values) {
                if (pulledTitles.containsKey(serverTitle.id)) continue
                pulledTitles[serverTitle.id] = serverTitle
                val localMatches = localTitleIndex.findMatches(serverTitle)
                for (existingLocal in localMatches) {
                    if (existingLocal.id != serverTitle.id) {
                        db.watchLogDao().remapTitleId(oldTitleId = existingLocal.id, newTitleId = serverTitle.id)
                        remapOutboxTitleIdLocked(oldTitleId = existingLocal.id, newTitleId = serverTitle.id)
                        db.titleDao().deleteById(existingLocal.id)
                        localTitleIndex.remove(existingLocal.id)
                    }
                }
                localTitleIndex.put(serverTitle)
                titlesToUpsert.add(TitleEntity.fromModel(serverTitle))
            }
            if (titlesToUpsert.isNotEmpty()) {
                db.titleDao().upsertAll(titlesToUpsert)
            }

            for (serverLog in pull.changes.logs) {
                val preRemapById = db.watchLogDao().getById(serverLog.id)
                if (preRemapById != null && preRemapById.titleId != serverLog.titleId) {
                    val oldTitleId = preRemapById.titleId
                    val oldTitleEntity = db.titleDao().getById(oldTitleId)
                    if (pulledTitles[serverLog.titleId] == null &&
                        localTitleIndex.getById(serverLog.titleId) == null &&
                        oldTitleEntity != null
                    ) {
                        val copied = oldTitleEntity.copy(id = serverLog.titleId)
                        db.titleDao().upsert(copied)
                        val copiedModel = copied.toModel()
                        pulledTitles[serverLog.titleId] = copiedModel
                        localTitleIndex.put(copiedModel)
                    }
                    db.watchLogDao().remapTitleId(oldTitleId = oldTitleId, newTitleId = serverLog.titleId)
                    remapOutboxTitleIdLocked(oldTitleId = oldTitleId, newTitleId = serverLog.titleId)
                    db.titleDao().deleteById(oldTitleId)
                    localTitleIndex.remove(oldTitleId)
                }

                val localById = db.watchLogDao().getById(serverLog.id)
                val previousLocalForTitle = db.watchLogDao().getActiveByTitleId(serverLog.titleId)
                val primaryLocal = localById ?: previousLocalForTitle.firstOrNull()
                val pendingOutbox = primaryLocal?.let { db.outboxDao().getByTargetLogId(it.id) }
                    ?: db.outboxDao().getByTargetLogId(serverLog.id)
                val hasUnsyncedLocal = primaryLocal != null && (
                    primaryLocal.syncStatus == "pending" ||
                        primaryLocal.syncStatus == "failed" ||
                        pendingOutbox != null
                )

                if (!serverLog.deletedAt.isNullOrBlank()) {
                    if (!hasUnsyncedLocal) {
                        db.watchLogDao().markDeleted(
                            id = serverLog.id,
                            deletedAt = serverLog.deletedAt,
                            updatedAt = serverLog.updatedAt ?: serverLog.deletedAt,
                            syncStatus = "synced"
                        )
                    }
                    continue
                }

                val resolvedTitle = pulledTitles[serverLog.titleId]
                    ?: localTitleIndex.getById(serverLog.titleId)
                    ?: db.titleDao().getById(serverLog.titleId)?.toModel()
                    ?: Title(id = serverLog.titleId, type = TitleType.MOVIE, name = "Unknown")

                for (prev in previousLocalForTitle) {
                    if (prev.id != serverLog.id) {
                        db.watchLogHistoryDao().remapLogId(oldLogId = prev.id, newLogId = serverLog.id)
                        remapOutboxLogAndTitleIdLocked(
                            oldLogId = prev.id,
                            newLogId = serverLog.id,
                            newTitleId = serverLog.titleId
                        )
                    }
                }
                db.watchLogDao().deleteByTitleExcept(titleId = serverLog.titleId, keepLogId = serverLog.id)

                if (hasUnsyncedLocal) {
                    val preservedLocalModel = primaryLocal.toModel(resolvedTitle).copy(
                        id = serverLog.id,
                        title = resolvedTitle,
                        syncStatus = if (primaryLocal.syncStatus == "failed") "failed" else "pending"
                    )
                    db.watchLogDao().upsert(WatchLogEntity.fromModel(preservedLocalModel))
                } else {
                    val merged = WatchLog(
                        id = serverLog.id,
                        title = resolvedTitle,
                        status = serverLog.status,
                        rating = serverLog.rating,
                        note = serverLog.note,
                        spoiler = serverLog.spoiler,
                        ott = serverLog.ott,
                        seasonNumber = serverLog.seasonNumber,
                        episodeNumber = serverLog.episodeNumber,
                        seasonPosterUrl = serverLog.seasonPosterUrl,
                        seasonYear = serverLog.seasonYear,
                        origin = serverLog.origin ?: "LOG",
                        syncStatus = "synced",
                        updatedAt = serverLog.updatedAt ?: serverLog.createdAt,
                        deletedAt = null,
                        watchedAt = serverLog.watchedAt,
                        place = serverLog.place,
                        occasion = serverLog.occasion,
                        createdAt = serverLog.createdAt
                    )
                    db.watchLogDao().upsert(WatchLogEntity.fromModel(merged))
                }
            }
        }

        if (validServerTime != null) {
            prefs.setLastSyncAt(validServerTime)
            if (forceFull) {
                prefs.setPendingFullPull(false)
            }
        }
        if (pull.changes.logs.isNotEmpty() || pull.changes.titles.isNotEmpty()) {
            calendar.notifyRecordsChanged()
        }
    }

    /**
     * Safely caches paginated or remote logs into Room WITHOUT overwriting local pending/failed
     * edits or newer local timestamps (F02), while consolidating duplicate local title/log IDs.
     */
    suspend fun upsertLogsFromServerPage(logs: List<WatchLog>) {
        if (logs.isEmpty()) return
        saveMutex.withLock {
            for (incoming in logs) {
                val existingById = db.watchLogDao().getById(incoming.id)
                val localMatches = findAllMatchingLocalTitlesLocked(incoming.title, existingById?.titleId)
                val candidateLogs = buildList {
                    if (existingById != null) add(existingById)
                    for (m in localMatches) {
                        addAll(db.watchLogDao().getActiveByTitleId(m.id))
                    }
                }.distinctBy { it.id }

                val hasUnsyncedLocal = candidateLogs.any { local ->
                    local.syncStatus == "pending" ||
                        local.syncStatus == "failed" ||
                        db.outboxDao().getByTargetLogId(local.id) != null ||
                        local.deletedAt != null
                }
                if (hasUnsyncedLocal) {
                    continue
                }

                db.titleDao().upsert(TitleEntity.fromModel(incoming.title))
                for (dupTitle in localMatches) {
                    if (dupTitle.id != incoming.title.id) {
                        db.watchLogDao().remapTitleId(oldTitleId = dupTitle.id, newTitleId = incoming.title.id)
                        remapOutboxTitleIdLocked(oldTitleId = dupTitle.id, newTitleId = incoming.title.id)
                        db.titleDao().deleteById(dupTitle.id)
                    }
                }

                val activeForTitle = db.watchLogDao().getActiveByTitleId(incoming.title.id)
                val primaryExisting = db.watchLogDao().getById(incoming.id) ?: activeForTitle.firstOrNull()
                if (primaryExisting != null) {
                    val localUpdatedMs = RecordDate.parseInstantMillis(primaryExisting.updatedAt)
                    val incomingUpdatedMs = RecordDate.parseInstantMillis(incoming.updatedAt ?: incoming.createdAt)
                    val isLocalNewer = localUpdatedMs > 0L && incomingUpdatedMs > 0L && localUpdatedMs > incomingUpdatedMs
                    if (isLocalNewer) {
                        if (activeForTitle.size > 1) {
                            db.watchLogDao().deleteByTitleExcept(incoming.title.id, primaryExisting.id)
                        }
                        continue
                    }
                }

                for (prev in activeForTitle) {
                    if (prev.id != incoming.id) {
                        db.watchLogHistoryDao().remapLogId(oldLogId = prev.id, newLogId = incoming.id)
                        db.outboxDao().deleteByTargetLogId(prev.id)
                    }
                }
                db.watchLogDao().deleteByTitleExcept(titleId = incoming.title.id, keepLogId = incoming.id)

                db.watchLogDao().upsert(
                    WatchLogEntity.fromModel(
                        incoming.copy(syncStatus = "synced")
                    )
                )
            }
        }
        refreshWidgetsSafe()
    }

    /**
     * Reads local revision history for [logId] sorted strictly by actual epoch instant descending
     * so mixed timezone offsets (e.g. local `+09:00` vs server `Z`) never misorder entries.
     */
    suspend fun getLocalHistoryForLog(logId: String, limit: Int = 50): List<WatchLogHistory> {
        return db.watchLogHistoryDao()
            .getAllByLogId(logId)
            .map { it.toModel() }
            .sortedByDescending { RecordDate.parseInstantMillis(it.recordedAt) }
            .take(limit)
    }

    /**
     * Fetches authoritative server revision history and reconciles Room `watch_log_history` for
     * [logId] without duplicating client-generated local snapshots alongside server-generated UUIDs.
     *
     * - When cleanly synced both before and after the remote fetch (with no concurrent local edit),
     *   atomically replaces Room history for [logId] with server history (also self-healing legacy
     *   `<= 2.0.6` unprefixed duplicate UUID rows).
     * - When an in-flight `syncOutbox()` finishes pushing while the first fetch was running,
     *   performs one immediate re-fetch so a stale pre-push response can never drop or duplicate
     *   the newly committed revision (even under client/server clock skew).
     * - When offline/failed/pending local edits remain unpushed, replaces older already-synced rows
     *   with server history while preserving genuinely unpushed local snapshots on top.
     */
    suspend fun reconcileRemoteHistoryForLog(
        logId: String,
        limit: Int = 50,
        remoteLogId: String = logId
    ): List<WatchLogHistory> {
        data class SyncSnapshot(
            val effectiveLogId: String,
            val titleId: String?,
            val hadUnsynced: Boolean,
            val unpushedSinceIso: String?,
            val updatedAt: String?
        )

        suspend fun captureSnapshotLocked(targetId: String, fallbackTitleId: String?): SyncSnapshot {
            val resolvedId = db.watchLogDao().getById(targetId)?.id
                ?: fallbackTitleId?.let { db.watchLogDao().getActiveByTitleId(it).firstOrNull()?.id }
                ?: targetId
            val logEntity = db.watchLogDao().getById(resolvedId)
            val outboxEntity = db.outboxDao().getByTargetLogId(resolvedId)
            val unsynced = outboxEntity != null || (logEntity != null && logEntity.syncStatus != "synced")
            val sinceIso = outboxEntity?.createdAt
                ?: logEntity?.takeIf { it.syncStatus != "synced" }?.updatedAt
            return SyncSnapshot(
                effectiveLogId = resolvedId,
                titleId = logEntity?.titleId ?: fallbackTitleId,
                hadUnsynced = unsynced,
                unpushedSinceIso = sinceIso,
                updatedAt = logEntity?.updatedAt
            )
        }

        val before = saveMutex.withLock { captureSnapshotLocked(logId, null) }
        var remoteHist = api.getLogHistory(remoteLogId, limit)

        var effectiveHadUnsyncedBefore = before.hadUnsynced
        var effectiveUpdatedAtBefore = before.updatedAt
        var effectiveUnpushedSinceBefore = before.unpushedSinceIso

        if (before.hadUnsynced) {
            val mid = saveMutex.withLock { captureSnapshotLocked(logId, before.titleId) }
            if (!mid.hadUnsynced) {
                val refreshed = runCatching {
                    val fetchId = if (remoteLogId == logId) mid.effectiveLogId else remoteLogId
                    api.getLogHistory(fetchId, limit)
                }.onFailure { err ->
                    if (err is CancellationException) throw err
                }.getOrNull()
                if (refreshed != null) {
                    remoteHist = refreshed
                    effectiveHadUnsyncedBefore = false
                    effectiveUpdatedAtBefore = mid.updatedAt
                    effectiveUnpushedSinceBefore = null
                }
            }
        }

        return saveMutex.withLock {
            val after = captureSnapshotLocked(logId, before.titleId)
            val effectiveLogId = after.effectiveLogId
            val sortedRemote = remoteHist
                .distinctBy { it.id }
                .map { it.copy(logId = effectiveLogId) }
                .sortedByDescending { RecordDate.parseInstantMillis(it.recordedAt) }

            val canReplaceAuthoritatively = !effectiveHadUnsyncedBefore &&
                !after.hadUnsynced &&
                after.updatedAt == effectiveUpdatedAtBefore

            if (canReplaceAuthoritatively) {
                db.watchLogHistoryDao().replaceAllForLog(
                    logId = effectiveLogId,
                    entities = sortedRemote.map { WatchLogHistoryEntity.fromModel(it) }
                )
                return@withLock sortedRemote.take(limit)
            }

            val cutoffMs = listOfNotNull(
                effectiveUnpushedSinceBefore,
                after.unpushedSinceIso
            ).map { RecordDate.parseInstantMillis(it) }
                .filter { it > 0L }
                .minOrNull() ?: 0L

            val remoteIds = sortedRemote.map { it.id }.toSet()
            val remoteLatest = sortedRemote.firstOrNull()
            val remoteLatestMs = remoteLatest?.let { RecordDate.parseInstantMillis(it.recordedAt) } ?: 0L
            val existingLocal = db.watchLogHistoryDao()
                .getAllByLogId(effectiveLogId)
                .map { it.toModel() }

            val unpushedLocal = existingLocal.filter { local ->
                if (local.id in remoteIds) return@filter false
                val localMs = RecordDate.parseInstantMillis(local.recordedAt)
                val isUnpushedCandidate = if (cutoffMs > 0L) {
                    localMs >= cutoffMs
                } else {
                    local.id.startsWith(LOCAL_HISTORY_ID_PREFIX)
                }
                if (!isUnpushedCandidate) return@filter false

                val alreadyCommittedInRemote = remoteLatest != null &&
                    hasSameRevisionSnapshot(local, remoteLatest) &&
                    (!after.hadUnsynced || (cutoffMs > 0L && remoteLatestMs >= cutoffMs - 5_000L))
                !alreadyCommittedInRemote
            }

            val merged = (unpushedLocal + sortedRemote)
                .distinctBy { it.id }
                .sortedByDescending { RecordDate.parseInstantMillis(it.recordedAt) }

            db.watchLogHistoryDao().replaceAllForLog(
                logId = effectiveLogId,
                entities = merged.map { WatchLogHistoryEntity.fromModel(it.copy(logId = effectiveLogId)) }
            )
            merged.take(limit)
        }
    }

    internal fun hasSameRevisionSnapshot(a: WatchLogHistory, b: WatchLogHistory): Boolean {
        val aWatchedMs = RecordDate.parseInstantMillis(a.watchedAt)
        val bWatchedMs = RecordDate.parseInstantMillis(b.watchedAt)
        val sameWatchedAt = if (aWatchedMs > 0L && bWatchedMs > 0L) {
            aWatchedMs == bWatchedMs
        } else {
            a.watchedAt == b.watchedAt
        }
        return a.status == b.status &&
            a.rating == b.rating &&
            a.note?.trim()?.ifEmpty { null } == b.note?.trim()?.ifEmpty { null } &&
            a.spoiler == b.spoiler &&
            a.ott?.trim()?.ifEmpty { null } == b.ott?.trim()?.ifEmpty { null } &&
            a.seasonNumber == b.seasonNumber &&
            a.episodeNumber == b.episodeNumber &&
            a.seasonPosterUrl == b.seasonPosterUrl &&
            a.seasonYear == b.seasonYear &&
            (a.origin ?: "LOG") == (b.origin ?: "LOG") &&
            sameWatchedAt &&
            a.place == b.place &&
            a.occasion == b.occasion
    }

    /**
     * One-time / startup self-healing pass for devices that accumulated duplicate local Title or WatchLog
     * rows during earlier 2-step QuickRecord flows. Returns true if any duplicates were consolidated.
     */
    suspend fun deduplicateLocalRecordsIfNeeded(): Boolean {
        initialDedupChecked.set(true)
        val cleaned = saveMutex.withLock {
            var modified = false

            // 1. Consolidate duplicate Title rows sharing external identity (provider+providerId or book ISBN-13)
            val allTitles = db.titleDao().getAll()
            if (allTitles.size > 1) {
                val parent = IntArray(allTitles.size) { it }
                fun find(x: Int): Int {
                    var r = x
                    while (parent[r] != r) r = parent[r]
                    var curr = x
                    while (curr != r) {
                        val next = parent[curr]
                        parent[curr] = r
                        curr = next
                    }
                    return r
                }
                fun union(a: Int, b: Int) {
                    val ra = find(a)
                    val rb = find(b)
                    if (ra != rb) parent[rb] = ra
                }

                val byProvider = LinkedHashMap<String, MutableList<Int>>()
                val byBookIsbn = LinkedHashMap<String, MutableList<Int>>()
                for (i in allTitles.indices) {
                    val t = allTitles[i]
                    val prov = t.provider?.trim()
                    val provId = t.providerId?.trim()
                    if (!prov.isNullOrEmpty() && !prov.equals("LOCAL", ignoreCase = true) && !provId.isNullOrEmpty()) {
                        byProvider.getOrPut("${prov.uppercase()}:$provId") { mutableListOf() }.add(i)
                    }
                    if (t.type.equals("book", ignoreCase = true)) {
                        val isbn = BookshelfBuilder.normalizeBookIsbn13(t.toModel())
                        if (!isbn.isNullOrBlank()) {
                            byBookIsbn.getOrPut(isbn) { mutableListOf() }.add(i)
                        }
                    }
                }
                for (indices in byProvider.values) {
                    for (k in 1 until indices.size) union(indices[0], indices[k])
                }
                for (indices in byBookIsbn.values) {
                    for (k in 1 until indices.size) union(indices[0], indices[k])
                }

                val components = LinkedHashMap<Int, MutableList<TitleEntity>>()
                for (i in allTitles.indices) {
                    components.getOrPut(find(i)) { mutableListOf() }.add(allTitles[i])
                }

                val activeLogsByTitle = db.watchLogDao().getActiveLogs().groupBy { it.titleId }
                for (group in components.values) {
                    if (group.size <= 1) continue
                    val winner = group.sortedWith(
                        compareBy<TitleEntity>(
                            { t ->
                                val logs = activeLogsByTitle[t.id].orEmpty()
                                if (logs.any { it.syncStatus == "synced" }) 0 else if (logs.isNotEmpty()) 1 else 2
                            },
                            { t ->
                                activeLogsByTitle[t.id].orEmpty()
                                    .minOfOrNull { RecordDate.parseInstantMillis(it.createdAt) }
                                    ?: Long.MAX_VALUE
                            }
                        )
                    ).first()

                    var mergedWinner = winner
                    for (other in group) {
                        if (other.id == winner.id) continue
                        mergedWinner = mergedWinner.copy(
                            year = mergedWinner.year ?: other.year,
                            genresJson = mergedWinner.genresJson ?: other.genresJson,
                            directorsJson = mergedWinner.directorsJson ?: other.directorsJson,
                            castJson = mergedWinner.castJson ?: other.castJson,
                            overview = mergedWinner.overview?.takeIf { it.isNotBlank() } ?: other.overview,
                            posterUrl = mergedWinner.posterUrl?.takeIf { it.isNotBlank() } ?: other.posterUrl,
                            author = mergedWinner.author?.takeIf { it.isNotBlank() } ?: other.author,
                            publisher = mergedWinner.publisher?.takeIf { it.isNotBlank() } ?: other.publisher,
                            isbn10 = mergedWinner.isbn10?.takeIf { it.isNotBlank() } ?: other.isbn10,
                            isbn13 = mergedWinner.isbn13?.takeIf { it.isNotBlank() } ?: other.isbn13,
                            pubdate = mergedWinner.pubdate?.takeIf { it.isNotBlank() } ?: other.pubdate
                        )
                    }
                    db.titleDao().upsert(mergedWinner)
                    for (loser in group) {
                        if (loser.id != mergedWinner.id) {
                            db.watchLogDao().remapTitleId(oldTitleId = loser.id, newTitleId = mergedWinner.id)
                            remapOutboxTitleIdLocked(oldTitleId = loser.id, newTitleId = mergedWinner.id)
                            db.titleDao().deleteById(loser.id)
                        }
                    }
                    modified = true
                }
            }

            // 2. Consolidate duplicate active WatchLog rows pointing to the same titleId
            val logsByTitle = db.watchLogDao().getActiveLogs().groupBy { it.titleId }
            for ((titleId, logsForTitle) in logsByTitle) {
                if (logsForTitle.size <= 1) continue

                val latestContent = logsForTitle.maxWithOrNull(
                    compareBy<WatchLogEntity> { RecordDate.parseInstantMillis(it.updatedAt) }
                        .thenBy { RecordDate.parseInstantMillis(it.createdAt) }
                ) ?: logsForTitle.first()

                val winnerIdentity = logsForTitle.firstOrNull { db.outboxDao().getByTargetLogId(it.id) != null }
                    ?: logsForTitle.minWithOrNull(
                        compareBy<WatchLogEntity> { RecordDate.parseInstantMillis(it.createdAt) }
                            .thenBy { it.id }
                    )
                    ?: latestContent

                val hasAnyOutbox = logsForTitle.any { db.outboxDao().getByTargetLogId(it.id) != null }
                val mergedSyncStatus = if (hasAnyOutbox || logsForTitle.any { it.syncStatus == "pending" }) {
                    "pending"
                } else {
                    winnerIdentity.syncStatus
                }
                val merged = latestContent.copy(
                    id = winnerIdentity.id,
                    titleId = titleId,
                    createdAt = winnerIdentity.createdAt,
                    syncStatus = mergedSyncStatus
                )
                db.watchLogDao().upsert(merged)

                for (loser in logsForTitle) {
                    if (loser.id == winnerIdentity.id) continue
                    db.watchLogHistoryDao().remapLogId(oldLogId = loser.id, newLogId = winnerIdentity.id)
                    if (db.outboxDao().getByTargetLogId(winnerIdentity.id) == null &&
                        db.outboxDao().getByTargetLogId(loser.id) != null
                    ) {
                        remapOutboxLogAndTitleIdLocked(
                            oldLogId = loser.id,
                            newLogId = winnerIdentity.id,
                            newTitleId = titleId
                        )
                    } else {
                        db.outboxDao().deleteByTargetLogId(loser.id)
                    }
                    db.watchLogDao().deleteById(loser.id)
                }
                modified = true
            }

            modified
        }

        if (cleaned) {
            prefs.setLastSyncAt(null)
            refreshWidgetsSafe()
        }
        return cleaned
    }

    suspend fun pairWithCode(code: String, skipFinalSync: Boolean = false): AuthPairResult {
        val snapBefore = prefs.current
        val oldUserId = if (snapBefore.authRevokedReconnectPending) null else snapBefore.userId
        if (!oldUserId.isNullOrBlank() && !snapBefore.deviceId.isNullOrBlank()) {
            runCatching { syncOutbox() }
        }
        val res = api.pair(code = code.trim(), oldUserId = oldUserId)
        if (snapBefore.pendingConfirmationSource == RecoveryCandidateSource.LEGACY_AUTOBACKUP.name &&
            snapBefore.pendingConfirmationUserId != res.userId
        ) {
            throw IOException(
                if (snapBefore.locale == "en") "Use the connection code for your previous timeline."
                else "이전 타임라인의 기록 연결 코드를 입력해 주세요."
            )
        }
        prefs.setLastSyncAt(null)
        prefs.setPendingFullPull(true)
        prefs.setPendingSameDeviceRestore(null, null, null)
        prefs.clearPendingRecoveryConfirmation()
        prefs.setPairedAwaitingFullSync(false)
        prefs.setDismissedCloudUserId(null)
        prefs.saveAuth(res.userId, res.deviceId, res.pairingCode)
        calendar.invalidateCheckedMonths()
        _recoveryPromptState.value = null
        repoScope.launch {
            runCatching { backfillVaultIfNeeded() }
            runCatching {
                RevisitReminderScheduler.bindDeviceIfAuthenticated(
                    context = appContext,
                    force = true,
                    explicitUserId = res.userId,
                    explicitDeviceId = res.deviceId
                )
            }
        }
        trackEvent("login_success", mapOf("method" to "pairing_code"))
        runCatching {
            val profile = api.getProfile()
            prefs.saveProfile(profile.nickname, profile.personaKey, profile.pairingCode)
        }
        if (!skipFinalSync) {
            syncOutbox()
        }
        return AuthPairResult(res.userId, res.pairingCode)
    }

    data class AuthPairResult(val userId: String, val pairingCode: String?)

    enum class HandoffOutcome {
        CONNECTED,
        EMPTY_SESSION,
        INVALID_CALLBACK,
        SERVER_ERROR,
        MERGE_FAILED
    }

    private enum class HandoffSwitchDecision {
        SWITCHED_OR_SAME,
        NEEDS_MERGE,
        STORAGE_ERROR
    }

    suspend fun completeTwaHandoff(
        status: String,
        userId: String?,
        deviceId: String?,
        pairingCode: String?,
        nickname: String?,
        personaKey: PersonaKey?,
        markBrowserHandoffDone: Boolean = true
    ): Boolean = completeTwaHandoffWithOutcome(
        status = status,
        userId = userId,
        deviceId = deviceId,
        pairingCode = pairingCode,
        nickname = nickname,
        personaKey = personaKey,
        markBrowserHandoffDone = markBrowserHandoffDone
    ) == HandoffOutcome.CONNECTED

    suspend fun completeTwaHandoffWithOutcome(
        status: String,
        userId: String?,
        deviceId: String?,
        pairingCode: String?,
        nickname: String?,
        personaKey: PersonaKey?,
        markBrowserHandoffDone: Boolean = true
    ): HandoffOutcome {
        if (prefs.current.pendingConfirmationSource == RecoveryCandidateSource.LEGACY_AUTOBACKUP.name) {
            return HandoffOutcome.MERGE_FAILED
        }
        val normalizedStatus = status.trim().lowercase()
        val cleanUserId = userId?.trim()?.takeIf { it.isNotEmpty() }
        val cleanDeviceId = deviceId?.trim()?.takeIf { it.isNotEmpty() }
        val cleanCode = pairingCode?.trim()?.takeIf { it.isNotEmpty() }

        if (normalizedStatus == "empty") {
            if (markBrowserHandoffDone) {
                prefs.markAutoHandoffAttempted()
                prefs.markBrowserHandoffEmptySession()
            }
            return HandoffOutcome.EMPTY_SESSION
        }

        if (normalizedStatus != "ok" || cleanUserId == null || cleanDeviceId == null) {
            if (markBrowserHandoffDone) {
                prefs.markAutoHandoffAttempted()
                prefs.markBrowserHandoffFailed()
            }
            return HandoffOutcome.INVALID_CALLBACK
        }

        // 1. Verify the callback credentials with the server BEFORE mutating prefs or Room.
        val verifiedProfile = runCatching {
            api.getProfileForCredentials(cleanUserId, cleanDeviceId)
        }.getOrElse {
            if (markBrowserHandoffDone) {
                prefs.markAutoHandoffAttempted()
                prefs.markBrowserHandoffFailed()
            }
            return HandoffOutcome.SERVER_ERROR
        }

        val resolvedCode = cleanCode ?: verifiedProfile.pairingCode?.trim()?.takeIf { it.isNotEmpty() }
        val resolvedNickname = verifiedProfile.nickname?.takeIf { it.isNotBlank() } ?: nickname
        val resolvedPersona = verifiedProfile.personaKey ?: personaKey

        // 2. Under saveMutex + Room transaction, positively verify all local tables are readable
        //    and empty before clearing on a cross-account switch (prevents read-error wipes and
        //    TOCTOU races with concurrent local saves).
        val switchDecision = saveMutex.withLock {
            val currentUserId = prefs.current.userId
            if (!currentUserId.isNullOrBlank() && currentUserId != cleanUserId) {
                val clearResult = runCatching {
                    db.watchLogDao().clearLocalTablesOnlyIfEmpty()
                }
                when {
                    clearResult.isFailure -> HandoffSwitchDecision.STORAGE_ERROR
                    clearResult.getOrThrow() -> {
                        prefs.setPendingFullPull(true)
                        prefs.setLastSyncAt(null)
                        prefs.saveAuth(cleanUserId, cleanDeviceId, resolvedCode)
                        if (!resolvedNickname.isNullOrBlank() || resolvedPersona != null) {
                            prefs.saveProfile(
                                nickname = resolvedNickname ?: prefs.current.nickname,
                                personaKey = resolvedPersona ?: prefs.current.personaKey,
                                pairingCode = resolvedCode
                            )
                        }
                        HandoffSwitchDecision.SWITCHED_OR_SAME
                    }
                    else -> HandoffSwitchDecision.NEEDS_MERGE
                }
            } else {
                prefs.setPendingFullPull(true)
                prefs.setLastSyncAt(null)
                prefs.saveAuth(cleanUserId, cleanDeviceId, resolvedCode)
                if (!resolvedNickname.isNullOrBlank() || resolvedPersona != null) {
                    prefs.saveProfile(
                        nickname = resolvedNickname ?: prefs.current.nickname,
                        personaKey = resolvedPersona ?: prefs.current.personaKey,
                        pairingCode = resolvedCode
                    )
                }
                HandoffSwitchDecision.SWITCHED_OR_SAME
            }
        }

        when (switchDecision) {
            HandoffSwitchDecision.STORAGE_ERROR -> {
                if (markBrowserHandoffDone) {
                    prefs.markAutoHandoffAttempted()
                    prefs.markBrowserHandoffFailed()
                }
                return HandoffOutcome.MERGE_FAILED
            }

            HandoffSwitchDecision.NEEDS_MERGE -> {
                if (resolvedCode.isNullOrBlank()) {
                    if (markBrowserHandoffDone) {
                        prefs.markAutoHandoffAttempted()
                        prefs.markBrowserHandoffFailed()
                    }
                    return HandoffOutcome.MERGE_FAILED
                }
                val paired = runCatching { pairWithCode(resolvedCode, skipFinalSync = true) }.getOrNull()
                if (paired == null) {
                    // Do NOT overwrite current auth or drop local logs/history/outbox when merge fails.
                    if (markBrowserHandoffDone) {
                        prefs.markAutoHandoffAttempted()
                        prefs.markBrowserHandoffFailed()
                    }
                    return HandoffOutcome.MERGE_FAILED
                }
                val mergeSyncVerified = syncForHandoffFullPull()
                if (!mergeSyncVerified) {
                    if (markBrowserHandoffDone) {
                        prefs.markAutoHandoffAttempted()
                        prefs.markBrowserHandoffFailed()
                    }
                    return HandoffOutcome.SERVER_ERROR
                }
                prefs.dismissTwaMigrationBanner()
                if (markBrowserHandoffDone) {
                    prefs.markTwaBrowserHandoffCompleted()
                }
                return HandoffOutcome.CONNECTED
            }

            HandoffSwitchDecision.SWITCHED_OR_SAME -> {
                repoScope.launch {
                    runCatching {
                        RevisitReminderScheduler.bindDeviceIfAuthenticated(
                            context = appContext,
                            force = true,
                            explicitUserId = cleanUserId,
                            explicitDeviceId = cleanDeviceId
                        )
                    }
                }

                val syncVerified = syncForHandoffFullPull()
                if (!syncVerified) {
                    if (markBrowserHandoffDone) {
                        prefs.markAutoHandoffAttempted()
                        prefs.markBrowserHandoffFailed()
                    }
                    return HandoffOutcome.SERVER_ERROR
                }

                prefs.dismissTwaMigrationBanner()
                if (markBrowserHandoffDone) {
                    prefs.markTwaBrowserHandoffCompleted()
                }
                repoScope.launch { runCatching { backfillVaultIfNeeded() } }
                trackEvent("login_success", mapOf("method" to "twa_handoff"))
                return HandoffOutcome.CONNECTED
            }
        }
    }

    suspend fun tryRestoreFromTwaInstallToken(): Boolean {
        val restored = RevisitReminderApiClient.restoreSession(appContext) ?: return false
        if (!restored.found || restored.userId.isNullOrBlank() || restored.deviceId.isNullOrBlank()) {
            return false
        }
        val ok = completeTwaHandoff(
            status = "ok",
            userId = restored.userId,
            deviceId = restored.deviceId,
            pairingCode = restored.pairingCode,
            nickname = restored.nickname,
            personaKey = PersonaKey.fromWire(restored.personaKey),
            markBrowserHandoffDone = false
        )
        if (!ok) return false
        val syncedLogs = runCatching { db.watchLogDao().getActiveLogs() }.getOrDefault(emptyList())
        if (syncedLogs.isNotEmpty()) {
            prefs.markTwaBrowserHandoffCompleted()
            return true
        }
        return false
    }

    suspend fun refreshProfile(): UserProfile? {
        if (prefs.current.userId.isNullOrBlank()) return null
        return runCatching {
            val profile = api.getProfile()
            prefs.saveProfile(profile.nickname, profile.personaKey, profile.pairingCode)
            profile
        }.getOrNull()
    }

    suspend fun saveUserProfile(nickname: String, personaKey: PersonaKey): UserProfile {
        ensureAuthenticated()
        val updated = api.updateProfile(UpdateUserProfileRequest(nickname.trim(), personaKey))
        prefs.saveProfile(updated.nickname, updated.personaKey)
        return updated
    }

    suspend fun ensureBookClassificationsCached(titles: List<Title>) {
        if (prefs.current.locale != "ko") return
        val isbns = titles
            .filter { it.type == TitleType.BOOK }
            .mapNotNull { BookshelfBuilder.normalizeBookIsbn13(it) }
            .distinct()
        if (isbns.isEmpty()) return

        val cached = db.bookClassificationDao().getByIsbns(isbns).map { it.isbn13 }.toSet()
        val missing = isbns.filterNot { it in cached }
        if (missing.isEmpty()) return

        for (chunk in missing.chunked(30)) {
            runCatching {
                val resp = api.resolveBookClassifications(chunk)
                if (resp.items.isNotEmpty()) {
                    db.bookClassificationDao().upsertAll(resp.items.map { BookClassificationEntity.fromModel(it) })
                }
            }
        }
    }

    suspend fun resetLocalData() {
        recoveryMutex.withLock {
            runCatching { recoveryVault.deleteLocalOnly() }
            resetLocalDataInternal()
            prefs.setLocalResetSuppressed(true)
            _recoveryPromptState.value = null
        }
    }

    private suspend fun resetLocalDataInternal(notifyServerOnDisconnect: Boolean = true) {
        val previousUserId = prefs.current.userId
        recommendations.onAccountCleared(previousUserId)
        calendar.onAccountCleared(previousUserId)
        runCatching { RevisitReminderNotifier.cancelActiveNotification(appContext) }
        if (notifyServerOnDisconnect) {
            runCatching { RevisitReminderScheduler.onAccountDisconnected(appContext) }
        }
        saveMutex.withLock {
            db.outboxDao().clearAll()
            db.watchLogHistoryDao().clearAll()
            db.watchLogDao().clearAll()
            db.titleDao().clearAll()
            db.bookClassificationDao().clearAll()
        }
        prefs.clearAuthAndSyncState()
        _syncState.value = SyncState(SyncStatus.IDLE, null)
        refreshWidgetsSafe()
    }

    suspend fun deleteServerAccountAndLocalData() {
        if (!prefs.current.pendingSameDeviceRestoreUserId.isNullOrBlank() && isNetworkOnline()) {
            recoveryMutex.withLock {
                resolvePendingSameDeviceRestoreLocked()
            }
        }
        val snap = prefs.current
        val activeUid = snap.userId?.takeIf { it.isNotBlank() }
        val activeDid = snap.deviceId?.takeIf { it.isNotBlank() }
        if (activeUid == null || activeDid == null || snap.authRevokedReconnectPending || !isNetworkOnline()) {
            throw UnverifiedAccountDeletionException()
        }
        // Strict #236 invariant: ONLY a confirmed 2xx from DELETE /api/auth/account with verified
        // active credentials may wipe local DB, account_local, and matching account_cloud.
        api.deleteAccount(userIdOverride = activeUid, deviceIdOverride = activeDid)
        recoveryMutex.withLock {
            runCatching { recoveryVault.deleteLocalAndMatchingCloud(activeUid) }
            resetLocalDataInternal(notifyServerOnDisconnect = false)
            _recoveryPromptState.value = null
        }
    }

    fun trackAppOpenOnce(
        entrySource: String = "launcher",
        extraAttribution: Map<String, Any?> = emptyMap()
    ) {
        if (appOpenedThisSession.compareAndSet(false, true)) {
            val props = buildMap<String, Any?> {
                put("source", entrySource)
                put("entrySource", entrySource)
                put("locale", prefs.current.locale)
                putAll(extraAttribution)
            }
            trackEvent("app_open", props)
        }
    }

    fun trackTitleSearch(queryLength: Int, resultCount: Int, category: String) {
        trackEvent(
            "title_search",
            mapOf(
                "queryLength" to queryLength,
                "resultCount" to resultCount,
                "category" to category
            )
        )
    }

    fun trackTitleSelect(title: Title, source: String) {
        trackEvent(
            "title_select",
            mapOf(
                "titleId" to title.id,
                "contentType" to title.type.wireValue,
                "provider" to (title.provider?.name ?: "LOCAL"),
                "source" to source
            )
        )
    }

    fun trackEvent(eventName: String, extraProps: Map<String, Any?> = emptyMap()) {
        val job = repoScope.launch {
            val isTablet = runCatching {
                appContext.resources.configuration.smallestScreenWidthDp >= 600
            }.getOrDefault(false)
            val props = mutableMapOf<String, JsonElement>(
                "osFamily" to JsonPrimitive("android"),
                "deviceType" to JsonPrimitive(if (isTablet) "tablet" else "mobile"),
                "installState" to JsonPrimitive("twa"),
                "androidRuntime" to JsonPrimitive("native"),
                "androidAppVersion" to JsonPrimitive(BuildConfig.VERSION_NAME),
                "androidAppVersionCode" to JsonPrimitive(BuildConfig.VERSION_CODE)
            )
            for ((k, v) in extraProps) {
                when (v) {
                    is String -> props[k] = JsonPrimitive(v)
                    is Number -> props[k] = JsonPrimitive(v)
                    is Boolean -> props[k] = JsonPrimitive(v)
                }
            }
            // Platform MUST match DB constraint ^(web|pwa|twa|ios_native)$
            api.trackAnalyticsEvent(
                TrackAnalyticsEventRequest(
                    eventName = eventName,
                    sessionId = sessionId,
                    platform = "twa",
                    clientVersion = BuildConfig.VERSION_NAME,
                    locale = prefs.current.locale,
                    occurredAt = RecordDate.nowIso(),
                    properties = props
                )
            )
        }
        inFlightAnalyticsJobs.add(job)
        job.invokeOnCompletion { inFlightAnalyticsJobs.remove(job) }
    }

    suspend fun awaitAnalyticsIdleForTest() {
        val snapshot = inFlightAnalyticsJobs.toList()
        if (snapshot.isNotEmpty()) {
            snapshot.joinAll()
        }
        calendar.awaitFlushIdleForTest()
        repoScope.coroutineContext.cancelChildren()
    }

    companion object {
        const val LOCAL_HISTORY_ID_PREFIX = "local:"
        private const val LEGACY_FRESH_INSTALL_WINDOW_MS = 2_000L

        internal fun readPackageTimestamps(context: Context): Pair<Long, Long>? = runCatching {
            val pm = context.packageManager
            val info = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                pm.getPackageInfo(context.packageName, PackageManager.PackageInfoFlags.of(0))
            } else {
                @Suppress("DEPRECATION")
                pm.getPackageInfo(context.packageName, 0)
            }
            info.firstInstallTime to info.lastUpdateTime
        }.getOrNull()
    }
}
