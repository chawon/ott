package app.ottline.data.local

import android.annotation.SuppressLint
import android.content.Context
import android.os.Build
import android.provider.Settings
import android.util.Base64
import app.ottline.domain.RecordDate
import com.google.android.gms.auth.blockstore.Blockstore
import com.google.android.gms.auth.blockstore.DeleteBytesRequest
import com.google.android.gms.auth.blockstore.RetrieveBytesRequest
import com.google.android.gms.auth.blockstore.StoreBytesData
import com.google.android.gms.common.ConnectionResult
import com.google.android.gms.common.GoogleApiAvailabilityLight
import com.google.android.gms.tasks.Task
import java.security.SecureRandom
import java.util.concurrent.Executor
import javax.crypto.Mac
import javax.crypto.spec.SecretKeySpec
import kotlin.coroutines.resume
import kotlin.coroutines.resumeWithException
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.withTimeout
import kotlinx.serialization.Serializable
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json

/**
 * Abstracts Google Play Services Block Store I/O so recovery invariants can be verified
 * deterministically in unit tests and Play Services errors are isolated on devices without GMS.
 */
interface BlockStoreGateway {
    suspend fun isAvailable(): Boolean
    suspend fun isEndToEndEncryptionAvailable(): Boolean
    suspend fun readAll(): Map<String, ByteArray>
    suspend fun store(key: String, bytes: ByteArray, shouldBackupToCloud: Boolean): Boolean
    suspend fun deleteKeys(keys: List<String>): Boolean
}

interface DeviceIdentityProofProvider {
    val sdkInt: Int
    fun currentAppScopedSsaid(): String?
}

class AndroidDeviceIdentityProofProvider(
    private val context: Context,
    override val sdkInt: Int = Build.VERSION.SDK_INT
) : DeviceIdentityProofProvider {
    @SuppressLint("HardwareIds")
    override fun currentAppScopedSsaid(): String? {
        if (sdkInt < Build.VERSION_CODES.O) return null
        val raw = runCatching {
            Settings.Secure.getString(context.contentResolver, Settings.Secure.ANDROID_ID)
        }.getOrNull()?.trim().orEmpty()
        if (raw.isEmpty() || raw.equals(KNOWN_EMULATOR_FALLBACK_ID, ignoreCase = true)) {
            return null
        }
        return raw
    }

    companion object {
        private const val KNOWN_EMULATOR_FALLBACK_ID = "9774d56d682e549c"
    }
}

class PlayServicesBlockStoreGateway(
    context: Context
) : BlockStoreGateway {
    private val appContext = context.applicationContext
    private val client by lazy { Blockstore.getClient(appContext) }
    private val directExecutor = Executor { it.run() }

    private fun isGmsAvailable(): Boolean = runCatching {
        GoogleApiAvailabilityLight.getInstance().isGooglePlayServicesAvailable(appContext) ==
            ConnectionResult.SUCCESS
    }.getOrDefault(false)

    override suspend fun isAvailable(): Boolean {
        if (!isGmsAvailable()) return false
        return runCatching {
            val req = RetrieveBytesRequest.Builder()
                .setKeys(listOf(AndroidRecoveryVault.KEY_ACCOUNT_LOCAL))
                .build()
            client.retrieveBytes(req).awaitResult()
            true
        }.getOrDefault(false)
    }

    override suspend fun isEndToEndEncryptionAvailable(): Boolean {
        if (!isGmsAvailable()) return false
        return runCatching {
            client.isEndToEndEncryptionAvailable.awaitResult()
        }.getOrDefault(false)
    }

    override suspend fun readAll(): Map<String, ByteArray> {
        if (!isGmsAvailable()) return emptyMap()
        return runCatching {
            val req = RetrieveBytesRequest.Builder()
                .setKeys(
                    listOf(
                        AndroidRecoveryVault.KEY_ACCOUNT_LOCAL,
                        AndroidRecoveryVault.KEY_ACCOUNT_CLOUD
                    )
                )
                .build()
            val response = client.retrieveBytes(req).awaitResult()
            val out = LinkedHashMap<String, ByteArray>()
            for ((key, data) in response.blockstoreDataMap) {
                val bytes = data.bytes
                if (bytes.isNotEmpty()) {
                    out[key] = bytes
                }
            }
            out
        }.getOrDefault(emptyMap())
    }

    override suspend fun store(key: String, bytes: ByteArray, shouldBackupToCloud: Boolean): Boolean {
        if (!isGmsAvailable()) return false
        return runCatching {
            val data = StoreBytesData.Builder()
                .setKey(key)
                .setBytes(bytes)
                .setShouldBackupToCloud(shouldBackupToCloud)
                .build()
            client.storeBytes(data).awaitResult()
            true
        }.getOrDefault(false)
    }

    override suspend fun deleteKeys(keys: List<String>): Boolean {
        if (keys.isEmpty()) return true
        if (!isGmsAvailable()) return false
        return runCatching {
            val req = DeleteBytesRequest.Builder()
                .setKeys(keys)
                .build()
            client.deleteBytes(req).awaitResult()
        }.getOrDefault(false)
    }

    private suspend fun <T> Task<T>.awaitResult(): T = withTimeout(3_000L) {
        suspendCancellableCoroutine { cont ->
            addOnSuccessListener(directExecutor) { result ->
                if (cont.isActive) cont.resume(result)
            }
            addOnFailureListener(directExecutor) { error ->
                if (cont.isActive) cont.resumeWithException(error)
            }
            addOnCanceledListener(directExecutor) {
                if (cont.isActive) cont.cancel()
            }
        }
    }
}

/**
 * Local Block Store payload (`shouldBackupToCloud = false`).
 *
 * CRITICAL INVARIANT (#236): NEVER include `deviceId` here! Even with cloud backup disabled,
 * Android Block Store can still migrate local keys across physical devices via direct D2D transfer.
 * Same-device verification therefore uses an app-scoped SSAID (`API >= 26`) HMAC tag (`ssaidBindingTag`)
 * computed with `restoreSecret`, and a derived `deviceBoundInstallToken` bound server-side.
 */
@Serializable
data class LocalVaultPayload(
    val schemaVersion: Int = 1,
    val userId: String,
    val pairingCode: String,
    val restoreSecret: String,
    val ssaidBindingTag: String? = null,
    val updatedAt: String
)

/**
 * Cloud E2EE Block Store payload (`shouldBackupToCloud = true`, written ONLY when
 * `isEndToEndEncryptionAvailable() == true`).
 *
 * CRITICAL INVARIANT (#236): NEVER include `deviceId` or `restoreSecret` here!
 */
@Serializable
data class CloudVaultPayload(
    val schemaVersion: Int = 1,
    val userId: String,
    val pairingCode: String,
    val updatedAt: String
)

enum class RecoveryCandidateSource {
    D2D_LOCAL,
    CLOUD_BACKUP,
    LEGACY_PRE_26,
    LEGACY_AUTOBACKUP,
    AUTH_REVOKED
}

sealed interface RecoveryInspectionResult {
    data object None : RecoveryInspectionResult

    data class SameDeviceVerified(
        val userId: String,
        val pairingCode: String,
        val deviceBoundToken: String
    ) : RecoveryInspectionResult

    data class ConfirmationRequired(
        val userId: String,
        val pairingCode: String,
        val source: RecoveryCandidateSource
    ) : RecoveryInspectionResult
}

data class VaultWriteOutcome(
    val localStored: Boolean,
    val cloudStored: Boolean,
    val deviceBoundToken: String?,
    val ssaid: String?
)

class AndroidRecoveryVault(
    private val gateway: BlockStoreGateway,
    private val identityProvider: DeviceIdentityProofProvider
) {
    constructor(context: Context) : this(
        gateway = PlayServicesBlockStoreGateway(context),
        identityProvider = AndroidDeviceIdentityProofProvider(context)
    )

    private val json = Json {
        ignoreUnknownKeys = true
        encodeDefaults = true
        explicitNulls = false
    }

    private val secureRandom = SecureRandom()

    suspend fun isAvailable(): Boolean = runCatching { gateway.isAvailable() }.getOrDefault(false)

    fun currentAppScopedSsaid(): String? = identityProvider.currentAppScopedSsaid()

    suspend fun readLocalPayload(): LocalVaultPayload? {
        val raw = gateway.readAll()[KEY_ACCOUNT_LOCAL] ?: return null
        return decodeLocalPayload(raw)
    }

    suspend fun readCloudPayload(): CloudVaultPayload? {
        val raw = gateway.readAll()[KEY_ACCOUNT_CLOUD] ?: return null
        return decodeCloudPayload(raw)
    }

    /**
     * Writes `account_local` (`shouldBackupToCloud = false`) and, ONLY when Play Services reports
     * E2EE availability (`isEndToEndEncryptionAvailable() == true`) and cloud does not belong to a
     * `dismissedCloudUserId`, writes `account_cloud` (`shouldBackupToCloud = true`).
     *
     * Neither payload EVER stores `deviceId`.
     */
    suspend fun saveAccount(
        userId: String,
        pairingCode: String,
        dismissedCloudUserId: String? = null
    ): VaultWriteOutcome {
        val cleanUserId = userId.trim()
        val cleanCode = pairingCode.trim()
        if (cleanUserId.isEmpty() || cleanCode.isEmpty()) {
            return VaultWriteOutcome(
                localStored = false,
                cloudStored = false,
                deviceBoundToken = null,
                ssaid = currentAppScopedSsaid()
            )
        }

        val existingMap = gateway.readAll()
        val existingLocal = existingMap[KEY_ACCOUNT_LOCAL]?.let { decodeLocalPayload(it) }
        val existingCloud = existingMap[KEY_ACCOUNT_CLOUD]?.let { decodeCloudPayload(it) }

        val ssaid = currentAppScopedSsaid()
        val nowIso = RecordDate.nowIso()

        val restoreSecret = if (
            existingLocal != null &&
            existingLocal.userId == cleanUserId &&
            existingLocal.restoreSecret.length >= 32
        ) {
            existingLocal.restoreSecret
        } else {
            generateRestoreSecret()
        }

        val bindingTag = ssaid?.let { computeSsaidBindingTag(restoreSecret, cleanUserId, it) }
        val localPayload = LocalVaultPayload(
            schemaVersion = SCHEMA_VERSION,
            userId = cleanUserId,
            pairingCode = cleanCode,
            restoreSecret = restoreSecret,
            ssaidBindingTag = bindingTag,
            updatedAt = nowIso
        )
        val localBytes = json.encodeToString(localPayload).toByteArray(Charsets.UTF_8)
        val localStored = gateway.store(
            key = KEY_ACCOUNT_LOCAL,
            bytes = localBytes,
            shouldBackupToCloud = false
        )

        var cloudStored = false
        val cloudProtectedByDismissal = !dismissedCloudUserId.isNullOrBlank() &&
            existingCloud?.userId == dismissedCloudUserId &&
            cleanUserId != dismissedCloudUserId

        if (!cloudProtectedByDismissal && gateway.isEndToEndEncryptionAvailable()) {
            val cloudPayload = CloudVaultPayload(
                schemaVersion = SCHEMA_VERSION,
                userId = cleanUserId,
                pairingCode = cleanCode,
                updatedAt = nowIso
            )
            val cloudBytes = json.encodeToString(cloudPayload).toByteArray(Charsets.UTF_8)
            cloudStored = gateway.store(
                key = KEY_ACCOUNT_CLOUD,
                bytes = cloudBytes,
                shouldBackupToCloud = true
            )
        }

        val deviceBoundToken = ssaid?.let { deriveDeviceBoundInstallToken(restoreSecret, cleanUserId, it) }
        return VaultWriteOutcome(
            localStored = localStored,
            cloudStored = cloudStored,
            deviceBoundToken = deviceBoundToken,
            ssaid = ssaid
        )
    }

    /**
     * Inspects Block Store keys on cold start (when local prefs have no valid active session) and
     * strictly classifies same-phone reinstall vs new-device confirmation:
     * - `account_local` with matching `API >= 26` SSAID HMAC -> `SameDeviceVerified`
     * - `account_local` with mismatched SSAID (D2D) or `API < 26` -> `ConfirmationRequired`
     * - `account_cloud` only (not dismissed on this install) -> `ConfirmationRequired`
     */
    suspend fun inspectCandidate(dismissedCloudUserId: String?): RecoveryInspectionResult {
        val all = gateway.readAll()
        val local = all[KEY_ACCOUNT_LOCAL]?.let { decodeLocalPayload(it) }
        if (local != null) {
            val ssaid = currentAppScopedSsaid()
            if (identityProvider.sdkInt >= Build.VERSION_CODES.O &&
                !ssaid.isNullOrBlank() &&
                !local.ssaidBindingTag.isNullOrBlank()
            ) {
                val expectedTag = computeSsaidBindingTag(local.restoreSecret, local.userId, ssaid)
                if (constantTimeEquals(expectedTag, local.ssaidBindingTag)) {
                    val token = deriveDeviceBoundInstallToken(local.restoreSecret, local.userId, ssaid)
                    return RecoveryInspectionResult.SameDeviceVerified(
                        userId = local.userId,
                        pairingCode = local.pairingCode,
                        deviceBoundToken = token
                    )
                }
                return RecoveryInspectionResult.ConfirmationRequired(
                    userId = local.userId,
                    pairingCode = local.pairingCode,
                    source = RecoveryCandidateSource.D2D_LOCAL
                )
            }
            return RecoveryInspectionResult.ConfirmationRequired(
                userId = local.userId,
                pairingCode = local.pairingCode,
                source = RecoveryCandidateSource.LEGACY_PRE_26
            )
        }

        val cloud = all[KEY_ACCOUNT_CLOUD]?.let { decodeCloudPayload(it) }
        if (cloud != null) {
            if (!dismissedCloudUserId.isNullOrBlank() && cloud.userId == dismissedCloudUserId) {
                return RecoveryInspectionResult.None
            }
            return RecoveryInspectionResult.ConfirmationRequired(
                userId = cloud.userId,
                pairingCode = cloud.pairingCode,
                source = RecoveryCandidateSource.CLOUD_BACKUP
            )
        }

        return RecoveryInspectionResult.None
    }

    suspend fun deleteLocalOnly(): Boolean = gateway.deleteKeys(listOf(KEY_ACCOUNT_LOCAL))

    /**
     * Deletes `account_local` unconditionally and deletes `account_cloud` ONLY when its stored
     * `userId` matches `expectedUserId` (used strictly after server `DELETE /api/auth/account` 2xx).
     */
    suspend fun deleteLocalAndMatchingCloud(expectedUserId: String): Boolean {
        val cleanUserId = expectedUserId.trim()
        val keysToDelete = mutableListOf(KEY_ACCOUNT_LOCAL)
        val cloud = readCloudPayload()
        if (cloud != null && cleanUserId.isNotEmpty() && cloud.userId == cleanUserId) {
            keysToDelete.add(KEY_ACCOUNT_CLOUD)
        }
        return gateway.deleteKeys(keysToDelete)
    }

    private fun decodeLocalPayload(bytes: ByteArray): LocalVaultPayload? {
        val parsed = runCatching {
            json.decodeFromString<LocalVaultPayload>(bytes.toString(Charsets.UTF_8))
        }.getOrNull() ?: return null
        if (parsed.userId.isBlank() || parsed.pairingCode.isBlank() || parsed.restoreSecret.isBlank()) {
            return null
        }
        return parsed
    }

    private fun decodeCloudPayload(bytes: ByteArray): CloudVaultPayload? {
        val parsed = runCatching {
            json.decodeFromString<CloudVaultPayload>(bytes.toString(Charsets.UTF_8))
        }.getOrNull() ?: return null
        if (parsed.userId.isBlank() || parsed.pairingCode.isBlank()) {
            return null
        }
        return parsed
    }

    private fun generateRestoreSecret(): String {
        val bytes = ByteArray(32)
        secureRandom.nextBytes(bytes)
        return encodeBase64UrlNoPad(bytes)
    }

    companion object {
        const val SCHEMA_VERSION = 1
        const val KEY_ACCOUNT_LOCAL = "ottline.vault.account_local"
        const val KEY_ACCOUNT_CLOUD = "ottline.vault.account_cloud"

        fun computeSsaidBindingTag(restoreSecret: String, userId: String, ssaid: String): String {
            val raw = hmacSha256(restoreSecret, "ottline-ssaid-v1:$userId:$ssaid")
            return raw.joinToString("") { "%02x".format(it) }
        }

        /**
         * Derives a deterministic 43-character `[A-Za-z0-9_-]` token bound to `(restoreSecret, userId, ssaid)`
         * for `POST /api/android/notification-devices/bind` and `/restore-session`.
         * Never stored directly in Block Store and cannot be reproduced on a different physical phone.
         */
        fun deriveDeviceBoundInstallToken(restoreSecret: String, userId: String, ssaid: String): String {
            val raw = hmacSha256(restoreSecret, "ottline-reinstall-token-v1:$userId:$ssaid")
            return encodeBase64UrlNoPad(raw)
        }

        private fun hmacSha256(secret: String, message: String): ByteArray {
            val mac = Mac.getInstance("HmacSHA256")
            mac.init(SecretKeySpec(secret.toByteArray(Charsets.UTF_8), "HmacSHA256"))
            return mac.doFinal(message.toByteArray(Charsets.UTF_8))
        }

        private fun encodeBase64UrlNoPad(bytes: ByteArray): String =
            Base64.encodeToString(bytes, Base64.URL_SAFE or Base64.NO_WRAP or Base64.NO_PADDING)

        private fun constantTimeEquals(a: String, b: String): Boolean {
            if (a.length != b.length) return false
            var diff = 0
            for (i in a.indices) {
                diff = diff or (a[i].code xor b[i].code)
            }
            return diff == 0
        }
    }
}
