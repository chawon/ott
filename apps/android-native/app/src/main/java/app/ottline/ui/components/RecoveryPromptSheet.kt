package app.ottline.ui.components

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Key
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import app.ottline.data.RecoveryPromptError
import app.ottline.data.RecoveryPromptUiState
import app.ottline.data.local.RecoveryCandidateSource
import app.ottline.ui.i18n.tr
import app.ottline.ui.theme.LocalOttlinePalette

@Composable
fun RecoveryPromptSheet(
    state: RecoveryPromptUiState,
    onConfirmRestore: () -> Unit,
    onStartFresh: () -> Unit,
    onOpenManualLink: () -> Unit
) {
    val palette = LocalOttlinePalette.current
    val isRevoked = state.source == RecoveryCandidateSource.AUTH_REVOKED
    val awaitingSyncRetry = state.pairedAwaitingFullSync
    val canDismissSecondary = isRevoked || awaitingSyncRetry
    val needsManualCode = !awaitingSyncRetry && (
        state.pairingCode.isNullOrBlank() ||
            state.errorType == RecoveryPromptError.INVALID_CODE ||
            state.errorType == RecoveryPromptError.USER_MISMATCH
        )

    Dialog(
        onDismissRequest = {
            if (!state.busy && canDismissSecondary) {
                onStartFresh()
            }
        },
        properties = DialogProperties(
            dismissOnBackPress = !state.busy && canDismissSecondary,
            dismissOnClickOutside = false
        )
    ) {
        Surface(
            shape = RoundedCornerShape(14.dp),
            color = palette.card,
            border = BorderStroke(1.dp, palette.border),
            modifier = Modifier.fillMaxWidth()
        ) {
            Column(
                verticalArrangement = Arrangement.spacedBy(12.dp),
                modifier = Modifier.padding(20.dp)
            ) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Icon(
                        imageVector = Icons.Outlined.Key,
                        contentDescription = null,
                        tint = palette.brandNavy,
                        modifier = Modifier.size(20.dp)
                    )
                    Spacer(Modifier.width(8.dp))
                    Text(
                        text = if (isRevoked) {
                            tr("이 기기의 연결이 해제되었어요", "This device was disconnected")
                        } else {
                            tr("이전에 남긴 기록을 찾았어요", "We found your previous records")
                        },
                        style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.Bold),
                        color = palette.ink
                    )
                }

                Text(
                    text = if (isRevoked) {
                        tr(
                            "이 기기에 남아 있는 기록과 미동기화 기록은 그대로 보관 중이에요. 다시 연결하면 이어서 동기화할 수 있어요.",
                            "Your records on this device are still safe. Reconnect this device to resume syncing."
                        )
                    } else if (state.source == RecoveryCandidateSource.LEGACY_AUTOBACKUP && !awaitingSyncRetry) {
                        tr(
                            "이전 기록을 이어서 볼까요? 새로 시작하면 이 기기에 복원된 기록과 아직 동기화되지 않은 수정 내용이 지워져요.",
                            "Continue your previous timeline? Starting fresh removes restored records and unsynced edits from this device."
                        )
                    } else {
                        tr(
                            "이 기기에 연결해서 이어서 볼까요? 새로 시작하면 빈 타임라인으로 시작해요.",
                            "Connect this device to keep going where you left off, or start fresh with an empty timeline."
                        )
                    },
                    style = MaterialTheme.typography.bodyMedium,
                    color = palette.mutedInk
                )

                val errorCopy = when (state.errorType) {
                    RecoveryPromptError.NETWORK_OR_SERVER -> if (awaitingSyncRetry) {
                        tr(
                            "기기 연결은 마쳤지만 전체 기록 동기화가 아직 끝나지 않았어요. 연결 상태를 확인한 뒤 다시 시도해 주세요.",
                            "This device is linked, but syncing your records didn't finish yet. Check your connection and try again."
                        )
                    } else {
                        tr(
                            "인터넷 연결을 확인한 뒤 다시 시도해 주세요.",
                            "Check your internet connection and try again."
                        )
                    }
                    RecoveryPromptError.INVALID_CODE,
                    RecoveryPromptError.USER_MISMATCH -> tr(
                        "저장된 연결 정보가 더 이상 유효하지 않아요. 이 기기의 기록은 유지되며, 연결 코드를 직접 입력해 이어받을 수 있어요.",
                        "The saved connection info is no longer valid. Your local records are safe, and you can link manually with your connection code."
                    )
                    null -> null
                }

                if (errorCopy != null) {
                    Surface(
                        shape = RoundedCornerShape(8.dp),
                        color = palette.paperStrong,
                        border = BorderStroke(1.dp, palette.border),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Text(
                            text = errorCopy,
                            style = MaterialTheme.typography.bodySmall,
                            color = palette.ink,
                            modifier = Modifier.padding(12.dp)
                        )
                    }
                }

                Column(
                    verticalArrangement = Arrangement.spacedBy(8.dp),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    if (needsManualCode) {
                        Button(
                            onClick = onOpenManualLink,
                            enabled = !state.busy,
                            shape = RoundedCornerShape(8.dp),
                            colors = ButtonDefaults.buttonColors(
                                containerColor = palette.brandOrange,
                                contentColor = palette.onBrandOrange
                            ),
                            modifier = Modifier
                                .fillMaxWidth()
                                .heightIn(min = 48.dp)
                        ) {
                            Text(
                                text = tr("연결 코드 직접 입력", "Enter connection code"),
                                fontWeight = FontWeight.SemiBold
                            )
                        }
                    } else {
                        Button(
                            onClick = onConfirmRestore,
                            enabled = !state.busy,
                            shape = RoundedCornerShape(8.dp),
                            colors = ButtonDefaults.buttonColors(
                                containerColor = palette.brandOrange,
                                contentColor = palette.onBrandOrange
                            ),
                            modifier = Modifier
                                .fillMaxWidth()
                                .heightIn(min = 48.dp)
                        ) {
                            if (state.busy) {
                                CircularProgressIndicator(
                                    color = palette.onBrandOrange,
                                    strokeWidth = 2.dp,
                                    modifier = Modifier.size(18.dp)
                                )
                                Spacer(Modifier.width(8.dp))
                            }
                            Text(
                                text = when {
                                    awaitingSyncRetry -> tr("동기화 다시 시도", "Retry sync")
                                    isRevoked -> tr("다시 연결하기", "Reconnect device")
                                    else -> tr("기록 이어받기", "Restore records")
                                },
                                fontWeight = FontWeight.SemiBold
                            )
                        }
                    }

                    if (awaitingSyncRetry) {
                        TextButton(
                            onClick = onStartFresh,
                            enabled = !state.busy,
                            modifier = Modifier
                                .fillMaxWidth()
                                .heightIn(min = 48.dp)
                        ) {
                            Text(
                                text = tr("나중에 동기화", "Sync later"),
                                color = palette.mutedInk
                            )
                        }
                    } else if (isRevoked) {
                        TextButton(
                            onClick = onStartFresh,
                            enabled = !state.busy,
                            modifier = Modifier
                                .fillMaxWidth()
                                .heightIn(min = 48.dp)
                        ) {
                            Text(
                                text = tr("나중에 하기", "Not now"),
                                color = palette.mutedInk
                            )
                        }
                    } else {
                        OutlinedButton(
                            onClick = onStartFresh,
                            enabled = !state.busy,
                            shape = RoundedCornerShape(8.dp),
                            modifier = Modifier
                                .fillMaxWidth()
                                .heightIn(min = 48.dp)
                        ) {
                            Text(
                                text = tr("새로 시작하기", "Start fresh"),
                                color = palette.ink
                            )
                        }
                    }
                }
            }
        }
    }
}
