package app.ottline.ui

import app.ottline.data.SyncState
import app.ottline.data.SyncStatus
import app.ottline.data.local.BrowserHandoffState
import app.ottline.data.local.PreferencesSnapshot
import app.ottline.domain.RecordDate
import app.ottline.model.LogStatus
import app.ottline.model.WatchLog

internal enum class HomeRecordState(val analyticsValue: String?) {
    LOADING(null),
    EMPTY("empty"),
    SAVED_ONLY("has_records"),
    PERSONAL("has_records")
}

// Room emits active records only. A local save is authoritative even before a push succeeds.
internal fun homeRecordState(
    activeLogs: List<WatchLog>?,
    prefs: PreferencesSnapshot,
    sync: SyncState,
    restoring: Boolean
): HomeRecordState = when {
    activeLogs == null -> HomeRecordState.LOADING
    activeLogs.isNotEmpty() -> if (activeLogs.all { it.status == LogStatus.WISHLIST }) {
        HomeRecordState.SAVED_ONLY
    } else {
        HomeRecordState.PERSONAL
    }
    restoring || sync.status == SyncStatus.SYNCING || prefs.pendingFullPull ||
        prefs.pairedAwaitingFullSync || prefs.pendingSameDeviceRestoreUserId != null ||
        prefs.browserHandoffState == BrowserHandoffState.PENDING -> HomeRecordState.LOADING
    else -> HomeRecordState.EMPTY
}

internal fun recentlySavedTitles(logs: List<WatchLog>): List<WatchLog> =
    logs.sortedByDescending { RecordDate.parseInstantMillis(it.createdAt) }
        .distinctBy { it.title.id }
        .take(4)
