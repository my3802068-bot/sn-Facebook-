package com.example.data

import android.content.Context
import android.os.Build
import androidx.annotation.Keep
import com.example.R
import com.google.firebase.Firebase
import com.google.firebase.Timestamp
import com.google.firebase.auth.FirebaseAuth
import com.google.firebase.auth.auth
import com.google.firebase.firestore.DocumentId
import com.google.firebase.firestore.DocumentSnapshot
import com.google.firebase.firestore.FieldValue
import com.google.firebase.firestore.FirebaseFirestore
import com.google.firebase.firestore.FirebaseFirestoreException
import com.google.firebase.firestore.IgnoreExtraProperties
import com.google.firebase.firestore.ServerTimestamp
import com.google.firebase.firestore.snapshots
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.emitAll
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.tasks.await
import java.security.SecureRandom

const val ADMIN_EMAIL = "sh791969@gmail.com"
const val ADMIN_TELEGRAM_HANDLE = "shakib_Ahmed_007"

@Keep
@IgnoreExtraProperties
data class DeviceKeyLicense(
    @DocumentId val id: String = "",
    val deviceKey: String = "",
    val ownerUid: String = "",
    val ownerEmail: String = "",
    val deviceName: String = "",
    val status: String = "pending",
    val approvedBy: String? = null,
    @ServerTimestamp val createdAt: Timestamp? = null,
    @ServerTimestamp val updatedAt: Timestamp? = null
)

@Keep
@IgnoreExtraProperties
data class SmsHistoryEntry(
    @DocumentId val id: String = "",
    val userId: String = "",
    val numberId: Long = 0L,
    val fullNumber: String = "",
    val range: String = "",
    val country: String = "",
    val serviceName: String = "Facebook",
    val status: String = "pending",
    val otp: String = "",
    val message: String = "",
    @ServerTimestamp val createdAt: Timestamp? = null,
    @ServerTimestamp val updatedAt: Timestamp? = null
)

class EliteFirebaseRepository(
    private val db: FirebaseFirestore,
    private val auth: FirebaseAuth = Firebase.auth
) {
    constructor(context: Context) : this(
        FirebaseFirestore.getInstance(
            context.applicationContext.getString(R.string.firestore_database_id)
        )
    )

    private fun requireUserId(): String {
        return auth.currentUser?.uid
            ?: throw IllegalStateException("User must be signed in with Google before accessing Firestore.")
    }

    fun isCurrentUserAdmin(): Boolean {
        val user = auth.currentUser ?: return false
        return user.email.equals(ADMIN_EMAIL, ignoreCase = true) && user.isEmailVerified
    }

    suspend fun syncAdminRecordIfEligible(): Result<Unit> {
        val user = auth.currentUser ?: return Result.success(Unit)
        if (!user.email.equals(ADMIN_EMAIL, ignoreCase = true) || !user.isEmailVerified) {
            return Result.success(Unit)
        }
        val path = "admins/${user.uid}"
        return try {
            val docRef = db.collection("admins").document(user.uid)
            val snap = docRef.get().await()
            if (!snap.exists()) {
                val payload = mapOf(
                    "email" to (user.email ?: ADMIN_EMAIL),
                    "createdAt" to FieldValue.serverTimestamp()
                )
                docRef.set(payload).await()
            }
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.WRITE, path)
            Result.failure(e)
        }
    }

    suspend fun ensureDeviceKeyRegistered(deviceKey: String, deviceName: String): Result<Unit> {
        val docPath = "device_keys/$deviceKey"
        return try {
            val uid = requireUserId()
            require(deviceKey.matches(Regex("^[a-zA-Z0-9_\\-]{6,64}$"))) {
                "Invalid device key format"
            }
            val userEmail = auth.currentUser?.email.orEmpty().take(160)
            val cleanDeviceName = deviceName.trim().ifBlank { "Android Device" }.take(100)

            val docRef = db.collection("device_keys").document(deviceKey)
            val existingSnap = docRef.get().await()
            if (!existingSnap.exists()) {
                val payload = mapOf<String, Any?>(
                    "deviceKey" to deviceKey,
                    "ownerUid" to uid,
                    "ownerEmail" to userEmail,
                    "deviceName" to cleanDeviceName,
                    "status" to "pending",
                    "createdAt" to FieldValue.serverTimestamp(),
                    "updatedAt" to FieldValue.serverTimestamp()
                ).filterValues { it != null }
                docRef.set(payload).await()
            }
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.CREATE, docPath)
            Result.failure(e)
        }
    }

    fun observeDeviceKey(deviceKey: String): Flow<DeviceKeyLicense?> = flow {
        val uid = requireUserId()
        val path = "device_keys/$deviceKey"
        emitAll(
            db.collection("device_keys").document(deviceKey)
                .snapshots()
                .map { snapshot ->
                    if (!snapshot.exists()) null
                    else snapshot.toObject(
                        DeviceKeyLicense::class.java,
                        DocumentSnapshot.ServerTimestampBehavior.ESTIMATE
                    )
                }
                .catch { error ->
                    val firestoreError = generateSequence(error) { it.cause }
                        .filterIsInstance<FirebaseFirestoreException>()
                        .firstOrNull()
                    if (firestoreError == null && error is CancellationException) throw error
                    val exceptionToLog = firestoreError ?: (error as? Exception)
                    if (exceptionToLog != null && auth.currentUser?.uid == uid) {
                        handleFirestoreError(exceptionToLog, OperationType.GET, path)
                    }
                    throw error
                }
        )
    }

    fun adminObserveAllDeviceKeys(): Flow<List<DeviceKeyLicense>> = flow {
        val uid = requireUserId()
        val path = "device_keys"
        emitAll(
            db.collection("device_keys")
                .snapshots()
                .map { snapshot ->
                    snapshot.toObjects(
                        DeviceKeyLicense::class.java,
                        DocumentSnapshot.ServerTimestampBehavior.ESTIMATE
                    ).sortedWith(
                        compareBy<DeviceKeyLicense> {
                            when (it.status) {
                                "pending" -> 0
                                "approved" -> 1
                                else -> 2
                            }
                        }.thenByDescending { it.updatedAt ?: it.createdAt ?: Timestamp(0, 0) }
                    )
                }
                .catch { error ->
                    val firestoreError = generateSequence(error) { it.cause }
                        .filterIsInstance<FirebaseFirestoreException>()
                        .firstOrNull()
                    if (firestoreError == null && error is CancellationException) throw error
                    val exceptionToLog = firestoreError ?: (error as? Exception)
                    if (exceptionToLog != null && auth.currentUser?.uid == uid) {
                        handleFirestoreError(exceptionToLog, OperationType.LIST, path)
                    }
                    throw error
                }
        )
    }

    suspend fun adminSetDeviceKeyStatus(rawKey: String, newStatus: String): Result<Unit> {
        val deviceKey = rawKey.trim()
        val docPath = "device_keys/$deviceKey"
        return try {
            requireUserId()
            require(isCurrentUserAdmin()) { "Only verified admin can modify device keys" }
            require(deviceKey.matches(Regex("^[a-zA-Z0-9_\\-]{6,64}$"))) {
                "Invalid Device Key format"
            }
            require(newStatus in setOf("pending", "approved", "revoked")) {
                "Invalid status"
            }

            val docRef = db.collection("device_keys").document(deviceKey)
            val snap = docRef.get().await()
            if (!snap.exists()) {
                return Result.failure(
                    IllegalStateException("Device Key '$deviceKey' not found yet. Ask the user to open E lite first so their key registers.")
                )
            }
            val adminIdentity = (auth.currentUser?.email ?: ADMIN_EMAIL).take(160)
            docRef.update(
                mapOf(
                    "status" to newStatus,
                    "approvedBy" to adminIdentity,
                    "updatedAt" to FieldValue.serverTimestamp()
                )
            ).await()
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.UPDATE, docPath)
            Result.failure(e)
        }
    }

    suspend fun saveOrUpdateSmsHistory(entry: SmsHistoryEntry): Result<Unit> {
        val docId = "num_${entry.numberId}"
        var docPath = "users/${auth.currentUser?.uid ?: "unauthenticated"}/sms_history/$docId"
        return try {
            val uid = requireUserId()
            require(entry.numberId >= 0L) { "Invalid numberId" }
            val docRef = db.collection("users").document(uid)
                .collection("sms_history").document(docId)
            docPath = docRef.path

            val safeStatus = if (entry.status in setOf("pending", "success", "cancelled", "expired", "failed")) {
                entry.status
            } else {
                "pending"
            }
            val safeOtp = entry.otp.take(32)
            val safeMsg = entry.message.take(300)

            val snap = docRef.get().await()
            if (snap.exists()) {
                docRef.update(
                    mapOf(
                        "status" to safeStatus,
                        "otp" to safeOtp,
                        "message" to safeMsg,
                        "updatedAt" to FieldValue.serverTimestamp()
                    )
                ).await()
            } else {
                val payload = mapOf(
                    "userId" to uid,
                    "numberId" to entry.numberId,
                    "fullNumber" to entry.fullNumber.ifBlank { "Unknown" }.take(32),
                    "range" to entry.range.ifBlank { "Facebook" }.take(32),
                    "country" to entry.country.take(64),
                    "serviceName" to entry.serviceName.ifBlank { "Facebook" }.take(32),
                    "status" to safeStatus,
                    "otp" to safeOtp,
                    "message" to safeMsg,
                    "createdAt" to FieldValue.serverTimestamp(),
                    "updatedAt" to FieldValue.serverTimestamp()
                )
                docRef.set(payload).await()
            }
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.WRITE, docPath)
            Result.failure(e)
        }
    }

    fun observeUserSmsHistory(userId: String): Flow<List<SmsHistoryEntry>> = flow {
        val uid = requireUserId()
        check(uid == userId) { "Signed-in user mismatch" }
        val path = "users/$userId/sms_history"
        emitAll(
            db.collection("users").document(userId).collection("sms_history")
                .snapshots()
                .map { snapshot ->
                    snapshot.toObjects(
                        SmsHistoryEntry::class.java,
                        DocumentSnapshot.ServerTimestampBehavior.ESTIMATE
                    ).sortedByDescending { it.createdAt ?: Timestamp(0, 0) }
                }
                .catch { error ->
                    val firestoreError = generateSequence(error) { it.cause }
                        .filterIsInstance<FirebaseFirestoreException>()
                        .firstOrNull()
                    if (firestoreError == null && error is CancellationException) throw error
                    val exceptionToLog = firestoreError ?: (error as? Exception)
                    if (exceptionToLog != null && auth.currentUser?.uid == uid) {
                        handleFirestoreError(exceptionToLog, OperationType.LIST, path)
                    }
                    throw error
                }
        )
    }

    companion object {
        private const val PREFS_NAME = "elite_device_license_prefs"
        private const val KEY_DEVICE_LICENSE = "device_license_key_v1"

        private const val KEY_DEVICE_LICENSE_OWNER = "device_license_key_owner_uid"

        fun getOrCreateLocalDeviceKey(context: Context, userId: String = ""): String {
            val prefs = context.applicationContext.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
            val scopedPrefKey = if (userId.isNotBlank()) "${KEY_DEVICE_LICENSE}_${userId.take(16)}" else KEY_DEVICE_LICENSE
            val existingScoped = prefs.getString(scopedPrefKey, null)
            if (!existingScoped.isNullOrBlank() && existingScoped.matches(Regex("^[a-zA-Z0-9_\\-]{6,64}$"))) {
                return existingScoped
            }

            if (userId.isNotBlank()) {
                val legacy = prefs.getString(KEY_DEVICE_LICENSE, null)
                val legacyOwner = prefs.getString(KEY_DEVICE_LICENSE_OWNER, null)
                if (!legacy.isNullOrBlank() &&
                    legacy.matches(Regex("^[a-zA-Z0-9_\\-]{6,64}$")) &&
                    (legacyOwner.isNullOrBlank() || legacyOwner == userId)
                ) {
                    prefs.edit()
                        .putString(scopedPrefKey, legacy)
                        .putString(KEY_DEVICE_LICENSE_OWNER, userId)
                        .apply()
                    return legacy
                }
            }

            val alphabet = "ABCDEFGHJKLMNPQRSTUVWXYZ23456789"
            val rng = SecureRandom()
            fun block(len: Int): String = buildString {
                repeat(len) { append(alphabet[rng.nextInt(alphabet.length)]) }
            }
            val generated = "ELITE-${block(4)}-${block(4)}-${block(4)}"
            prefs.edit().apply {
                putString(scopedPrefKey, generated)
                if (userId.isNotBlank() && prefs.getString(KEY_DEVICE_LICENSE_OWNER, null).isNullOrBlank()) {
                    putString(KEY_DEVICE_LICENSE, generated)
                    putString(KEY_DEVICE_LICENSE_OWNER, userId)
                }
            }.apply()
            return generated
        }

        fun getDeviceModelName(): String {
            val manu = Build.MANUFACTURER.orEmpty().trim()
            val model = Build.MODEL.orEmpty().trim()
            return listOf(manu, model)
                .filter { it.isNotBlank() }
                .distinct()
                .joinToString(" ")
                .ifBlank { "Android Device" }
                .take(100)
        }
    }
}
