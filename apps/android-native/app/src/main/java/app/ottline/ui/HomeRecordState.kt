package app.ottline.ui

import app.ottline.data.SyncState
import app.ottline.data.SyncStatus
import app.ottline.data.local.BrowserHandoffState
import app.ottline.data.local.PreferencesSnapshot
import app.ottline.domain.RecordDate
import app.ottline.model.DiscussionListItem
import app.ottline.model.LogStatus
import app.ottline.model.WatchLog

const val HOME_TOGETHER_PREVIEW_LIMIT = 4
const val HOME_WISHLIST_PREVIEW_LIMIT = 4
const val HOME_ACTIVATION_VIDEO_LIMIT = 6

enum class HomeDisplayState {
    LOADING_OR_RESTORING,
    CONFIRMED_EMPTY,
    WISHLIST_ONLY,
    PERSONAL_TIMELINE
}

/**
 * Resolves the Home screen display mode while guarding against showing onboarding
 * or Home Together previews during indeterminate initial load, cold-start recovery,
 * browser handoff, or active empty sync pulls.
 */
fun resolveHomeDisplayState(
    logs: List<WatchLog>,
    localLogsLoaded: Boolean,
    coldStartCheckCompleted: Boolean,
    prefsSnapshot: PreferencesSnapshot,
    syncState: SyncState,
    hasActiveRecoveryPrompt: Boolean,
    browserHandoffInProgress: Boolean
): HomeDisplayState {
    if (logs.isNotEmpty()) {
        val hasActiveProgressOrDone = logs.any {
            it.status == LogStatus.DONE || it.status == LogStatus.IN_PROGRESS
        }
        return if (hasActiveProgressOrDone) {
            HomeDisplayState.PERSONAL_TIMELINE
        } else {
            HomeDisplayState.WISHLIST_ONLY
        }
    }

    val indeterminate = !localLogsLoaded ||
        !coldStartCheckCompleted ||
        hasActiveRecoveryPrompt ||
        browserHandoffInProgress ||
        prefsSnapshot.browserHandoffState == BrowserHandoffState.PENDING ||
        prefsSnapshot.pendingFullPull ||
        prefsSnapshot.pairedAwaitingFullSync ||
        !prefsSnapshot.pendingSameDeviceRestoreUserId.isNullOrBlank() ||
        !prefsSnapshot.pendingConfirmationUserId.isNullOrBlank() ||
        !prefsSnapshot.pendingConfirmationPairingCode.isNullOrBlank() ||
        prefsSnapshot.authRevokedReconnectPending ||
        syncState.status == SyncStatus.SYNCING

    return if (indeterminate) {
        HomeDisplayState.LOADING_OR_RESTORING
    } else {
        HomeDisplayState.CONFIRMED_EMPTY
    }
}

/**
 * Maps [HomeDisplayState] to the non-PII `recordState` property for `together_open`,
 * returning null while loading/restoring so indeterminate users are not misclassified.
 */
fun resolveTogetherRecordState(displayState: HomeDisplayState): String? = when (displayState) {
    HomeDisplayState.LOADING_OR_RESTORING -> null
    HomeDisplayState.CONFIRMED_EMPTY -> "empty"
    HomeDisplayState.WISHLIST_ONLY,
    HomeDisplayState.PERSONAL_TIMELINE -> "has_records"
}

/**
 * Selects up to [limit] most recently saved wishlist logs (by `createdAt` descending,
 * matching Web) for the Home `아껴둔 이야기` / `Saved for later` preview card.
 */
fun selectHomeWishlistLogs(
    logs: List<WatchLog>,
    limit: Int = HOME_WISHLIST_PREVIEW_LIMIT
): List<WatchLog> {
    if (limit <= 0) return emptyList()
    return logs.asSequence()
        .filter { it.status == LogStatus.WISHLIST }
        .sortedWith(
            compareByDescending<WatchLog> { log ->
                val rawTime = log.createdAt.takeIf { it.isNotBlank() }
                    ?: log.watchedAt.ifBlank { log.updatedAt.orEmpty() }
                RecordDate.parseInstantMillis(rawTime)
            }.thenBy { it.id }
        )
        .take(limit)
        .toList()
}

/**
 * Formats reaction/comment counts for the confirmed-empty Home Together preview
 * without including discussion body text.
 */
fun formatHomeDiscussionActivity(item: DiscussionListItem, locale: String): String {
    val summary = item.reactionSummary
    val totalReactions = (summary?.done ?: 0).coerceAtLeast(0) +
        (summary?.curious ?: 0).coerceAtLeast(0) +
        (summary?.save ?: 0).coerceAtLeast(0)
    val comments = item.commentCount.coerceAtLeast(0)

    return if (locale == "en") {
        val reactionsLabel = if (totalReactions == 1) "1 reaction" else "$totalReactions reactions"
        val commentsLabel = if (comments == 1) "1 comment" else "$comments comments"
        when {
            totalReactions > 0 && comments > 0 -> "$reactionsLabel · $commentsLabel"
            totalReactions > 0 -> reactionsLabel
            else -> commentsLabel
        }
    } else {
        when {
            totalReactions > 0 && comments > 0 -> "반응 $totalReactions · 댓글 $comments"
            totalReactions > 0 -> "반응 ${totalReactions}개"
            else -> "댓글 ${comments}개"
        }
    }
}
