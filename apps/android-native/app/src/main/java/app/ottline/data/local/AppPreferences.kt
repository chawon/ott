package app.ottline.data.local

import android.app.LocaleManager
import android.content.Context
import android.content.SharedPreferences
import android.os.Build
import android.os.LocaleList
import app.ottline.BuildConfig
import app.ottline.QuickLogWidgetProvider
import app.ottline.model.PersonaKey
import app.ottline.model.UserProfile
import app.ottline.ui.layout.AdaptiveLayoutMetrics
import java.util.Locale
import java.util.UUID
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json

enum class ThemeMode {
    SYSTEM,
    LIGHT,
    DARK
}

data class PreferencesSnapshot(
    val userId: String?,
    val deviceId: String?,
    val pairingCode: String?,
    val lastSyncAt: String?,
    val nickname: String?,
    val personaKey: PersonaKey?,
    val themeMode: ThemeMode,
    val locale: String,
    val customVideoPlatforms: List<String>,
    val customBookPlatforms: List<String>,
    val singleDeviceCodeReminderShown: Boolean,
    val twaMigrationBannerDismissed: Boolean,
    val twaAutoHandoffAttempted: Boolean = false,
    val twaBrowserHandoffCompleted: Boolean,
    val legacyBrowserHandoffUnverified: Boolean = false,
    val browserHandoffState: BrowserHandoffState = BrowserHandoffState.IDLE,
    val browserHandoffPendingSinceMillis: Long = 0L,
    val dismissedRecommendations: Set<String>,
    val dismissedRecapNotices: Set<String> = emptySet(),
    val nativeLogSavesCount: Int = 0,
    val lastInAppReviewPromptAtMillis: Long = 0L,
    val installReferrerChecked: Boolean = false,
    val installReferrerRaw: String? = null,
    val boundDeviceSsaid: String? = null,
    val pendingFullPull: Boolean = false,
    val pendingSameDeviceRestoreUserId: String? = null,
    val pendingSameDevicePairingCode: String? = null,
    val pendingSameDeviceToken: String? = null,
    val pendingConfirmationUserId: String? = null,
    val pendingConfirmationPairingCode: String? = null,
    val pendingConfirmationSource: String? = null,
    val pairedAwaitingFullSync: Boolean = false,
    val localResetSuppressed: Boolean = false,
    val dismissedCloudUserId: String? = null,
    val authRevokedReconnectPending: Boolean = false,
    val revokedUserId: String? = null,
    val boundVaultTokenSignature: String? = null,
    val apiBaseUrl: String
) {
    val userProfile: UserProfile?
        get() = userId?.let {
            UserProfile(
                userId = it,
                nickname = nickname,
                personaKey = personaKey
            )
        }
}

class AppPreferences(context: Context) {
    private val appContext: Context = context.applicationContext
    private val prefs: SharedPreferences =
        appContext.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
    private val json = Json { ignoreUnknownKeys = true }

    private val _state = MutableStateFlow(readSnapshot())
    val state: StateFlow<PreferencesSnapshot> = _state.asStateFlow()

    val current: PreferencesSnapshot
        get() = _state.value

    val isTabletDevice: Boolean
        get() = AdaptiveLayoutMetrics.isTabletDevice(
            appContext.resources.configuration.smallestScreenWidthDp
        )

    val analyticsClientId: String
        get() {
            val existing = prefs.getString(KEY_ANALYTICS_CLIENT_ID, null)
            if (!existing.isNullOrBlank()) return existing
            val created = UUID.randomUUID().toString()
            prefs.edit().putString(KEY_ANALYTICS_CLIENT_ID, created).apply()
            return created
        }

    private fun readSnapshot(): PreferencesSnapshot {
        val defaultLang = if (Locale.getDefault().language.startsWith("en", ignoreCase = true)) "en" else "ko"
        val storedTheme = prefs.getString(KEY_THEME_MODE, ThemeMode.LIGHT.name)
        val themeMode = runCatching { ThemeMode.valueOf(storedTheme ?: ThemeMode.LIGHT.name) }
            .getOrDefault(ThemeMode.LIGHT)

        val videoCustom = prefs.getString(KEY_CUSTOM_VIDEO_PLATFORMS, null)
            ?.let { runCatching { json.decodeFromString<List<String>>(it) }.getOrNull() }
            ?: emptyList()
        val bookCustom = prefs.getString(KEY_CUSTOM_BOOK_PLATFORMS, null)
            ?.let { runCatching { json.decodeFromString<List<String>>(it) }.getOrNull() }
            ?: emptyList()
        val dismissedRecs = prefs.getStringSet(KEY_DISMISSED_RECOMMENDATIONS, emptySet())?.toSet() ?: emptySet()
        val dismissedRecapNotices = prefs.getStringSet(KEY_DISMISSED_RECAP_NOTICES, emptySet())?.toSet() ?: emptySet()

        val baseUrl = if (BuildConfig.ALLOW_SERVER_SWITCHER) {
            prefs.getString(KEY_DEBUG_API_BASE_URL, null)
                ?.trim()
                ?.trimEnd('/')
                ?.takeIf { it.isNotEmpty() }
                ?: BuildConfig.DEFAULT_API_BASE_URL.trimEnd('/')
        } else {
            BuildConfig.DEFAULT_API_BASE_URL.trimEnd('/')
        }

        val storedUserId = prefs.getString(KEY_USER_ID, null)?.takeIf { it.isNotBlank() }
        val legacyCompleted = prefs.getBoolean(KEY_TWA_BROWSER_HANDOFF_COMPLETED, false)
        val verifiedCompleted = prefs.getBoolean(KEY_TWA_BROWSER_HANDOFF_VERIFIED, false)
        val autoAttempted = if (prefs.contains(KEY_TWA_AUTO_HANDOFF_ATTEMPTED)) {
            prefs.getBoolean(KEY_TWA_AUTO_HANDOFF_ATTEMPTED, false)
        } else {
            // Legacy <=2.0.5 wrote KEY_TWA_BROWSER_HANDOFF_COMPLETED before launching Chrome.
            // Use it ONLY to suppress automatic relaunch loops, never as proof of completion.
            legacyCompleted
        }
        val storedHandoffState = prefs.getString(KEY_BROWSER_HANDOFF_STATE, null)
            ?.let { raw -> runCatching { BrowserHandoffState.valueOf(raw) }.getOrNull() }
            ?: if (verifiedCompleted) BrowserHandoffState.COMPLETED else BrowserHandoffState.IDLE

        return PreferencesSnapshot(
            userId = storedUserId,
            deviceId = prefs.getString(KEY_DEVICE_ID, null)?.takeIf { it.isNotBlank() },
            pairingCode = prefs.getString(KEY_PAIRING_CODE, null)?.takeIf { it.isNotBlank() },
            lastSyncAt = prefs.getString(KEY_LAST_SYNC_AT, null)?.takeIf { it.isNotBlank() },
            nickname = prefs.getString(KEY_NICKNAME, null),
            personaKey = PersonaKey.fromWire(prefs.getString(KEY_PERSONA_KEY, null)),
            themeMode = themeMode,
            locale = prefs.getString(KEY_LOCALE, defaultLang) ?: defaultLang,
            customVideoPlatforms = videoCustom,
            customBookPlatforms = bookCustom,
            singleDeviceCodeReminderShown = prefs.getBoolean(KEY_SINGLE_DEVICE_REMINDER_SHOWN, false),
            twaMigrationBannerDismissed = prefs.getBoolean(KEY_TWA_MIGRATION_DISMISSED, false),
            twaAutoHandoffAttempted = autoAttempted,
            twaBrowserHandoffCompleted = verifiedCompleted,
            legacyBrowserHandoffUnverified = legacyCompleted && !verifiedCompleted,
            browserHandoffState = storedHandoffState,
            browserHandoffPendingSinceMillis = prefs.getLong(KEY_BROWSER_HANDOFF_PENDING_SINCE, 0L),
            dismissedRecommendations = dismissedRecs,
            dismissedRecapNotices = dismissedRecapNotices,
            nativeLogSavesCount = prefs.getInt(KEY_NATIVE_LOG_SAVES_COUNT, 0),
            lastInAppReviewPromptAtMillis = prefs.getLong(KEY_LAST_IN_APP_REVIEW_PROMPT_AT, 0L),
            installReferrerChecked = prefs.getBoolean(KEY_INSTALL_REFERRER_CHECKED, false),
            installReferrerRaw = prefs.getString(KEY_INSTALL_REFERRER_RAW, null)?.takeIf { it.isNotBlank() },
            boundDeviceSsaid = prefs.getString(KEY_BOUND_DEVICE_SSAID, null)?.takeIf { it.isNotBlank() },
            pendingFullPull = prefs.getBoolean(KEY_PENDING_FULL_PULL, false),
            pendingSameDeviceRestoreUserId = prefs.getString(KEY_PENDING_SAME_DEVICE_USER_ID, null)?.takeIf { it.isNotBlank() },
            pendingSameDevicePairingCode = prefs.getString(KEY_PENDING_SAME_DEVICE_PAIRING_CODE, null)?.takeIf { it.isNotBlank() },
            pendingSameDeviceToken = prefs.getString(KEY_PENDING_SAME_DEVICE_TOKEN, null)?.takeIf { it.isNotBlank() },
            pendingConfirmationUserId = prefs.getString(KEY_PENDING_CONFIRMATION_USER_ID, null)?.takeIf { it.isNotBlank() },
            pendingConfirmationPairingCode = prefs.getString(KEY_PENDING_CONFIRMATION_PAIRING_CODE, null)?.takeIf { it.isNotBlank() },
            pendingConfirmationSource = prefs.getString(KEY_PENDING_CONFIRMATION_SOURCE, null)?.takeIf { it.isNotBlank() },
            pairedAwaitingFullSync = prefs.getBoolean(KEY_PAIRED_AWAITING_FULL_SYNC, false),
            localResetSuppressed = prefs.getBoolean(KEY_LOCAL_RESET_SUPPRESSED, false),
            dismissedCloudUserId = prefs.getString(KEY_DISMISSED_CLOUD_USER_ID, null)?.takeIf { it.isNotBlank() },
            authRevokedReconnectPending = prefs.getBoolean(KEY_AUTH_REVOKED_RECONNECT_PENDING, false),
            revokedUserId = prefs.getString(KEY_REVOKED_USER_ID, null)?.takeIf { it.isNotBlank() },
            boundVaultTokenSignature = prefs.getString(KEY_BOUND_VAULT_TOKEN_SIGNATURE, null)?.takeIf { it.isNotBlank() },
            apiBaseUrl = baseUrl
        )
    }

    private fun refresh() {
        _state.value = readSnapshot()
    }

    fun saveAuth(userId: String, deviceId: String, pairingCode: String?) {
        prefs.edit().apply {
            putString(KEY_USER_ID, userId)
            putString(KEY_DEVICE_ID, deviceId)
            if (!pairingCode.isNullOrBlank()) {
                putString(KEY_PAIRING_CODE, pairingCode)
            }
            putBoolean(KEY_AUTH_REVOKED_RECONNECT_PENDING, false)
            remove(KEY_REVOKED_USER_ID)
            putBoolean(KEY_LOCAL_RESET_SUPPRESSED, false)
        }.apply()
        refresh()
    }

    fun clearRevokedDeviceOnly() {
        val currentUser = current.userId
        prefs.edit().apply {
            remove(KEY_DEVICE_ID)
            remove(KEY_BOUND_VAULT_TOKEN_SIGNATURE)
            putBoolean(KEY_AUTH_REVOKED_RECONNECT_PENDING, true)
            if (!currentUser.isNullOrBlank()) {
                putString(KEY_REVOKED_USER_ID, currentUser)
            }
        }.apply()
        refresh()
    }

    fun clearAuthAndSyncState(legacyOwner: String? = null, legacyCode: String? = null) {
        val edit = prefs.edit()
            .remove(KEY_USER_ID)
            .remove(KEY_DEVICE_ID)
            .remove(KEY_PAIRING_CODE)
            .remove(KEY_LAST_SYNC_AT)
            .remove(KEY_NICKNAME)
            .remove(KEY_PERSONA_KEY)
            .remove(KEY_SINGLE_DEVICE_REMINDER_SHOWN)
            .remove(KEY_DISMISSED_RECOMMENDATIONS)
            .remove(KEY_DISMISSED_RECAP_NOTICES)
            .remove(KEY_BOUND_DEVICE_SSAID)
            .remove(KEY_PENDING_FULL_PULL)
            .remove(KEY_PENDING_SAME_DEVICE_USER_ID)
            .remove(KEY_PENDING_SAME_DEVICE_PAIRING_CODE)
            .remove(KEY_PENDING_SAME_DEVICE_TOKEN)
            .remove(KEY_PENDING_CONFIRMATION_USER_ID)
            .remove(KEY_PENDING_CONFIRMATION_PAIRING_CODE)
            .remove(KEY_PENDING_CONFIRMATION_SOURCE)
            .remove(KEY_PAIRED_AWAITING_FULL_SYNC)
            .remove(KEY_AUTH_REVOKED_RECONNECT_PENDING)
            .remove(KEY_REVOKED_USER_ID)
            .remove(KEY_BOUND_VAULT_TOKEN_SIGNATURE)
        // Record the pending owner atomically with removing the transferred device session.
        if (!legacyOwner.isNullOrBlank()) {
            edit.putString(KEY_PENDING_CONFIRMATION_USER_ID, legacyOwner)
                .putString(KEY_PENDING_CONFIRMATION_PAIRING_CODE, legacyCode)
                .putString(KEY_PENDING_CONFIRMATION_SOURCE, RecoveryCandidateSource.LEGACY_AUTOBACKUP.name)
                .remove(KEY_LOCAL_RESET_SUPPRESSED)
        }
        edit.apply()
        refresh()
    }

    fun setBoundDeviceSsaid(ssaid: String?) {
        prefs.edit().apply {
            val cleaned = ssaid?.trim()?.takeIf { it.isNotEmpty() }
            if (cleaned == null) remove(KEY_BOUND_DEVICE_SSAID) else putString(KEY_BOUND_DEVICE_SSAID, cleaned)
        }.apply()
        refresh()
    }

    fun setPendingFullPull(pending: Boolean) {
        prefs.edit().putBoolean(KEY_PENDING_FULL_PULL, pending).apply()
        refresh()
    }

    fun setPendingSameDeviceRestore(userId: String?, pairingCode: String?, token: String?) {
        prefs.edit().apply {
            val cleanUid = userId?.trim()?.takeIf { it.isNotEmpty() }
            val cleanCode = pairingCode?.trim()?.takeIf { it.isNotEmpty() }
            val cleanToken = token?.trim()?.takeIf { it.isNotEmpty() }
            if (cleanUid == null || cleanCode == null || cleanToken == null) {
                remove(KEY_PENDING_SAME_DEVICE_USER_ID)
                remove(KEY_PENDING_SAME_DEVICE_PAIRING_CODE)
                remove(KEY_PENDING_SAME_DEVICE_TOKEN)
            } else {
                putString(KEY_PENDING_SAME_DEVICE_USER_ID, cleanUid)
                putString(KEY_PENDING_SAME_DEVICE_PAIRING_CODE, cleanCode)
                putString(KEY_PENDING_SAME_DEVICE_TOKEN, cleanToken)
            }
        }.apply()
        refresh()
    }

    fun setPendingRecoveryConfirmation(userId: String?, pairingCode: String?, source: String?) {
        prefs.edit().apply {
            val cleanUid = userId?.trim()?.takeIf { it.isNotEmpty() }
            if (cleanUid == null) {
                remove(KEY_PENDING_CONFIRMATION_USER_ID)
                remove(KEY_PENDING_CONFIRMATION_PAIRING_CODE)
                remove(KEY_PENDING_CONFIRMATION_SOURCE)
            } else {
                putString(KEY_PENDING_CONFIRMATION_USER_ID, cleanUid)
                val cleanCode = pairingCode?.trim()?.takeIf { it.isNotEmpty() }
                if (cleanCode == null) remove(KEY_PENDING_CONFIRMATION_PAIRING_CODE) else putString(KEY_PENDING_CONFIRMATION_PAIRING_CODE, cleanCode)
                val cleanSource = source?.trim()?.takeIf { it.isNotEmpty() }
                if (cleanSource == null) remove(KEY_PENDING_CONFIRMATION_SOURCE) else putString(KEY_PENDING_CONFIRMATION_SOURCE, cleanSource)
            }
        }.apply()
        refresh()
    }

    fun clearPendingRecoveryConfirmation() {
        prefs.edit()
            .remove(KEY_PENDING_CONFIRMATION_USER_ID)
            .remove(KEY_PENDING_CONFIRMATION_PAIRING_CODE)
            .remove(KEY_PENDING_CONFIRMATION_SOURCE)
            .apply()
        refresh()
    }

    fun setPairedAwaitingFullSync(awaiting: Boolean) {
        prefs.edit().putBoolean(KEY_PAIRED_AWAITING_FULL_SYNC, awaiting).apply()
        refresh()
    }

    fun setLocalResetSuppressed(suppressed: Boolean) {
        prefs.edit().putBoolean(KEY_LOCAL_RESET_SUPPRESSED, suppressed).apply()
        refresh()
    }

    fun setDismissedCloudUserId(userId: String?) {
        prefs.edit().apply {
            val cleaned = userId?.trim()?.takeIf { it.isNotEmpty() }
            if (cleaned == null) remove(KEY_DISMISSED_CLOUD_USER_ID) else putString(KEY_DISMISSED_CLOUD_USER_ID, cleaned)
        }.apply()
        refresh()
    }

    fun setBoundVaultTokenSignature(signature: String?) {
        prefs.edit().apply {
            val cleaned = signature?.trim()?.takeIf { it.isNotEmpty() }
            if (cleaned == null) remove(KEY_BOUND_VAULT_TOKEN_SIGNATURE) else putString(KEY_BOUND_VAULT_TOKEN_SIGNATURE, cleaned)
        }.apply()
        refresh()
    }

    fun setLastSyncAt(iso: String?) {
        prefs.edit().apply {
            if (iso == null) remove(KEY_LAST_SYNC_AT) else putString(KEY_LAST_SYNC_AT, iso)
        }.apply()
        refresh()
    }

    fun saveProfile(nickname: String?, personaKey: PersonaKey?, pairingCode: String? = null) {
        prefs.edit().apply {
            putString(KEY_NICKNAME, nickname?.trim())
            putString(KEY_PERSONA_KEY, personaKey?.wireValue)
            if (!pairingCode.isNullOrBlank()) {
                putString(KEY_PAIRING_CODE, pairingCode.trim())
            }
        }.apply()
        refresh()
    }

    fun setThemeMode(mode: ThemeMode) {
        prefs.edit().putString(KEY_THEME_MODE, mode.name).apply()
        refresh()
    }

    fun setLocale(locale: String) {
        val normalized = if (locale == "en") "en" else "ko"
        prefs.edit().putString(KEY_LOCALE, normalized).apply()
        refresh()
        applySystemAppLocale(appContext, normalized)
        runCatching { QuickLogWidgetProvider.updateAllWidgets(appContext) }
    }

    fun addCustomPlatform(isBook: Boolean, platform: String) {
        val trimmed = platform.trim()
        if (trimmed.isEmpty()) return
        val currentList = if (isBook) current.customBookPlatforms else current.customVideoPlatforms
        if (currentList.any { it.equals(trimmed, ignoreCase = true) }) return
        val updated = (currentList + trimmed).takeLast(20)
        val key = if (isBook) KEY_CUSTOM_BOOK_PLATFORMS else KEY_CUSTOM_VIDEO_PLATFORMS
        prefs.edit().putString(key, json.encodeToString(updated)).apply()
        refresh()
    }

    fun markSingleDeviceReminderShown() {
        prefs.edit().putBoolean(KEY_SINGLE_DEVICE_REMINDER_SHOWN, true).apply()
        refresh()
    }

    fun dismissTwaMigrationBanner() {
        prefs.edit().putBoolean(KEY_TWA_MIGRATION_DISMISSED, true).apply()
        refresh()
    }

    /**
     * Suppresses repeated automatic browser launches on future app starts without falsely
     * claiming that record transfer succeeded.
     */
    fun markAutoHandoffAttempted() {
        prefs.edit().putBoolean(KEY_TWA_AUTO_HANDOFF_ATTEMPTED, true).apply()
        refresh()
    }

    fun markBrowserHandoffPending(nowMillis: Long = System.currentTimeMillis()) {
        prefs.edit()
            .putString(KEY_BROWSER_HANDOFF_STATE, BrowserHandoffState.PENDING.name)
            .putLong(KEY_BROWSER_HANDOFF_PENDING_SINCE, nowMillis)
            .apply()
        refresh()
    }

    fun markBrowserHandoffIncompleteReturn() {
        if (current.browserHandoffState != BrowserHandoffState.PENDING) return
        prefs.edit()
            .putString(KEY_BROWSER_HANDOFF_STATE, BrowserHandoffState.INCOMPLETE_RETURN.name)
            .remove(KEY_BROWSER_HANDOFF_PENDING_SINCE)
            .apply()
        refresh()
    }

    fun markBrowserHandoffLaunchFailed() {
        prefs.edit()
            .putString(KEY_BROWSER_HANDOFF_STATE, BrowserHandoffState.LAUNCH_FAILED.name)
            .remove(KEY_BROWSER_HANDOFF_PENDING_SINCE)
            .apply()
        refresh()
    }

    fun markBrowserHandoffEmptySession() {
        prefs.edit()
            .putString(KEY_BROWSER_HANDOFF_STATE, BrowserHandoffState.EMPTY_SESSION.name)
            .remove(KEY_BROWSER_HANDOFF_PENDING_SINCE)
            .apply()
        refresh()
    }

    fun markBrowserHandoffFailed() {
        prefs.edit()
            .putString(KEY_BROWSER_HANDOFF_STATE, BrowserHandoffState.FAILED.name)
            .remove(KEY_BROWSER_HANDOFF_PENDING_SINCE)
            .apply()
        refresh()
    }

    /**
     * Records confirmed handoff completion (server-verified `ok` callback + sync/merge success,
     * or non-empty install-token restore).
     */
    fun markTwaBrowserHandoffCompleted() {
        prefs.edit()
            .putBoolean(KEY_TWA_BROWSER_HANDOFF_VERIFIED, true)
            .putBoolean(KEY_TWA_BROWSER_HANDOFF_COMPLETED, true)
            .putBoolean(KEY_TWA_AUTO_HANDOFF_ATTEMPTED, true)
            .putString(KEY_BROWSER_HANDOFF_STATE, BrowserHandoffState.COMPLETED.name)
            .remove(KEY_BROWSER_HANDOFF_PENDING_SINCE)
            .apply()
        refresh()
    }

    fun addDismissedRecommendation(titleName: String) {
        val next = current.dismissedRecommendations + titleName
        prefs.edit().putStringSet(KEY_DISMISSED_RECOMMENDATIONS, next).apply()
        refresh()
    }

    fun isRecapNoticeDismissed(key: String): Boolean =
        key in current.dismissedRecapNotices

    fun setRecapNoticeDismissed(key: String) {
        val trimmed = key.trim()
        if (trimmed.isEmpty()) return
        val next = current.dismissedRecapNotices + trimmed
        prefs.edit().putStringSet(KEY_DISMISSED_RECAP_NOTICES, next).apply()
        refresh()
    }

    fun incrementNativeLogSavesCount(): Int {
        val next = current.nativeLogSavesCount + 1
        prefs.edit().putInt(KEY_NATIVE_LOG_SAVES_COUNT, next).apply()
        refresh()
        return next
    }

    fun markInAppReviewPrompted(nowMillis: Long = System.currentTimeMillis()) {
        prefs.edit().putLong(KEY_LAST_IN_APP_REVIEW_PROMPT_AT, nowMillis).apply()
        refresh()
    }

    fun markInstallReferrerChecked(rawReferrer: String?) {
        prefs.edit().apply {
            putBoolean(KEY_INSTALL_REFERRER_CHECKED, true)
            val cleaned = rawReferrer?.trim()?.takeIf { it.isNotEmpty() }
            if (cleaned != null) {
                putString(KEY_INSTALL_REFERRER_RAW, cleaned)
            }
        }.apply()
        refresh()
    }

    fun setDebugApiBaseUrl(url: String) {
        if (!BuildConfig.ALLOW_SERVER_SWITCHER) return
        val sanitized = url.trim().trimEnd('/')
        if (sanitized.isEmpty()) return
        prefs.edit().putString(KEY_DEBUG_API_BASE_URL, sanitized).apply()
        refresh()
    }

    companion object {
        private const val PREFS_NAME = "ottline.native_prefs"
        private const val KEY_USER_ID = "watchlog.userId"
        private const val KEY_DEVICE_ID = "watchlog.deviceId"
        private const val KEY_PAIRING_CODE = "watchlog.pairingCode"
        private const val KEY_LAST_SYNC_AT = "watchlog.lastSyncAt"
        private const val KEY_ANALYTICS_CLIENT_ID = "watchlog.analyticsClientId"
        private const val KEY_NICKNAME = "watchlog.nickname"
        private const val KEY_PERSONA_KEY = "watchlog.personaKey"
        private const val KEY_THEME_MODE = "watchlog.themeMode"
        private const val KEY_LOCALE = "watchlog.locale"
        private const val KEY_CUSTOM_VIDEO_PLATFORMS = "watchlog.customVideoPlatforms"
        private const val KEY_CUSTOM_BOOK_PLATFORMS = "watchlog.customBookPlatforms"
        private const val KEY_SINGLE_DEVICE_REMINDER_SHOWN = "watchlog.singleDeviceCodeReminderShown"
        private const val KEY_TWA_MIGRATION_DISMISSED = "watchlog.twaMigrationDismissed"
        private const val KEY_TWA_AUTO_HANDOFF_ATTEMPTED = "watchlog.twaAutoHandoffAttempted"
        private const val KEY_TWA_BROWSER_HANDOFF_COMPLETED = "watchlog.twaBrowserHandoffCompleted"
        private const val KEY_TWA_BROWSER_HANDOFF_VERIFIED = "watchlog.twaBrowserHandoffVerified"
        private const val KEY_BROWSER_HANDOFF_STATE = "watchlog.twaBrowserHandoffState"
        private const val KEY_BROWSER_HANDOFF_PENDING_SINCE = "watchlog.twaBrowserHandoffPendingSince"
        private const val KEY_DISMISSED_RECOMMENDATIONS = "watchlog.dismissedRecommendations"
        private const val KEY_DISMISSED_RECAP_NOTICES = "watchlog.dismissedRecapNotices"
        private const val KEY_NATIVE_LOG_SAVES_COUNT = "watchlog.nativeLogSavesCount"
        private const val KEY_LAST_IN_APP_REVIEW_PROMPT_AT = "watchlog.lastInAppReviewPromptAt"
        private const val KEY_INSTALL_REFERRER_CHECKED = "watchlog.installReferrerChecked"
        private const val KEY_INSTALL_REFERRER_RAW = "watchlog.installReferrerRaw"
        private const val KEY_BOUND_DEVICE_SSAID = "watchlog.boundDeviceSsaid"
        private const val KEY_PENDING_FULL_PULL = "watchlog.pendingFullPull"
        private const val KEY_PENDING_SAME_DEVICE_USER_ID = "watchlog.pendingSameDeviceRestoreUserId"
        private const val KEY_PENDING_SAME_DEVICE_PAIRING_CODE = "watchlog.pendingSameDevicePairingCode"
        private const val KEY_PENDING_SAME_DEVICE_TOKEN = "watchlog.pendingSameDeviceToken"
        private const val KEY_PENDING_CONFIRMATION_USER_ID = "watchlog.pendingConfirmationUserId"
        private const val KEY_PENDING_CONFIRMATION_PAIRING_CODE = "watchlog.pendingConfirmationPairingCode"
        private const val KEY_PENDING_CONFIRMATION_SOURCE = "watchlog.pendingConfirmationSource"
        private const val KEY_PAIRED_AWAITING_FULL_SYNC = "watchlog.pairedAwaitingFullSync"
        private const val KEY_LOCAL_RESET_SUPPRESSED = "watchlog.localResetSuppressed"
        private const val KEY_DISMISSED_CLOUD_USER_ID = "watchlog.dismissedCloudUserId"
        private const val KEY_AUTH_REVOKED_RECONNECT_PENDING = "watchlog.authRevokedReconnectPending"
        private const val KEY_REVOKED_USER_ID = "watchlog.revokedUserId"
        private const val KEY_BOUND_VAULT_TOKEN_SIGNATURE = "watchlog.boundVaultTokenSignature"
        private const val KEY_DEBUG_API_BASE_URL = "watchlog.debugApiBaseUrl"

        val DEBUG_SERVER_PRESETS = listOf(
            "WSL Local Proxy (172.24.75.199:3000)" to "http://172.24.75.199:3000",
            "WSL Preview Tunnel (ngrok)" to "https://unmellow-dimple-untouchably.ngrok-free.dev",
            "Android Emulator Host (10.0.2.2:8080)" to "http://10.0.2.2:8080",
            "ADB Reverse Localhost (127.0.0.1:8080)" to "http://127.0.0.1:8080",
            "Production (ottline.app)" to "https://ottline.app"
        )

        fun applySystemAppLocale(context: Context, locale: String) {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                runCatching {
                    val lm = context.getSystemService(LocaleManager::class.java)
                    val target = LocaleList.forLanguageTags(locale)
                    if (lm != null && lm.applicationLocales != target) {
                        lm.applicationLocales = target
                    }
                }
            }
        }
    }
}
