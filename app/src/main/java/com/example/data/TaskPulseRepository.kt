package com.example.data

import android.content.Context
import com.example.R
import com.google.firebase.Firebase
import com.google.firebase.auth.FirebaseAuth
import com.google.firebase.auth.auth
import com.google.firebase.firestore.DocumentSnapshot
import com.google.firebase.firestore.FieldValue
import com.google.firebase.firestore.FirebaseFirestore
import com.google.firebase.firestore.FirebaseFirestoreException
import com.google.firebase.firestore.Query
import com.google.firebase.firestore.snapshots
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.emitAll
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.tasks.await
import java.util.UUID

class TaskPulseRepository(
    private val db: FirebaseFirestore,
    private val auth: FirebaseAuth = Firebase.auth,
) {
    constructor(context: Context) : this(
        FirebaseFirestore.getInstance(
            context.applicationContext.getString(R.string.firestore_database_id)
        )
    )

    private fun requireUserId(): String =
        auth.currentUser?.uid?.takeIf { it.isNotBlank() }
            ?: throw IllegalStateException("User must be signed in with Google before accessing Firestore.")

    private fun assertOwner(expectedUserId: String) {
        val currentUid = requireUserId()
        check(currentUid == expectedUserId) { "Signed-in account changed; refusing cross-user operation." }
    }

    fun observeProfile(userId: String): Flow<UserProfile?> = flow {
        val path = "users/$userId"
        emitAll(
            db.collection("users").document(userId)
                .snapshots()
                .map { snapshot ->
                    if (snapshot.exists()) {
                        snapshot.toObject(
                            UserProfile::class.java,
                            DocumentSnapshot.ServerTimestampBehavior.ESTIMATE,
                        )
                    } else {
                        null
                    }
                }
                .catch { error ->
                    logStreamErrorIfActive(error, userId, OperationType.GET, path)
                    throw error
                }
        )
    }

    fun observeSubmissions(userId: String): Flow<List<TaskSubmission>> = flow {
        val path = "users/$userId/submissions"
        emitAll(
            db.collection("users").document(userId).collection("submissions")
                .orderBy("createdAt", Query.Direction.DESCENDING)
                .snapshots()
                .map { snapshot ->
                    snapshot.toObjects(
                        TaskSubmission::class.java,
                        DocumentSnapshot.ServerTimestampBehavior.ESTIMATE,
                    )
                }
                .catch { error ->
                    logStreamErrorIfActive(error, userId, OperationType.LIST, path)
                    throw error
                }
        )
    }

    fun observePayouts(userId: String): Flow<List<PayoutRequest>> = flow {
        val path = "users/$userId/payouts"
        emitAll(
            db.collection("users").document(userId).collection("payouts")
                .orderBy("createdAt", Query.Direction.DESCENDING)
                .snapshots()
                .map { snapshot ->
                    snapshot.toObjects(
                        PayoutRequest::class.java,
                        DocumentSnapshot.ServerTimestampBehavior.ESTIMATE,
                    )
                }
                .catch { error ->
                    logStreamErrorIfActive(error, userId, OperationType.LIST, path)
                    throw error
                }
        )
    }

    suspend fun ensureProfile(userId: String): Result<Unit> {
        val docPath = "users/$userId"
        return try {
            assertOwner(userId)
            val docRef = db.collection("users").document(userId)
            val snapshot = docRef.get().await()
            if (!snapshot.exists()) {
                val user = auth.currentUser
                val safeDisplayName = (user?.displayName?.takeIf { it.isNotBlank() }
                    ?: user?.email?.substringBefore("@")
                    ?: "TaskPulse Member")
                    .trim()
                    .take(60)
                    .ifBlank { "TaskPulse Member" }
                val safeEmail = (user?.email ?: "").trim().take(120)

                val payload = mapOf(
                    "userId" to userId,
                    "displayName" to safeDisplayName,
                    "email" to safeEmail,
                    "paypalEmail" to "",
                    "payoutCurrency" to "USD",
                    "payoutBackendUrl" to "",
                    "availableCents" to 0L,
                    "approvedCents" to 0L,
                    "createdAt" to FieldValue.serverTimestamp(),
                    "updatedAt" to FieldValue.serverTimestamp(),
                )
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

    suspend fun updatePayoutSettings(
        userId: String,
        displayName: String,
        paypalEmail: String,
        payoutCurrency: String,
        payoutBackendUrl: String,
    ): Result<Unit> {
        val docPath = "users/$userId"
        return try {
            assertOwner(userId)
            val cleanName = displayName.trim()
            val cleanPaypal = paypalEmail.trim()
            val cleanCurrency = SupportedCurrency.fromRaw(payoutCurrency).code
            val cleanUrl = payoutBackendUrl.trim().trimEnd('/')

            require(cleanName.length in 1..60) { "Display name must be between 1 and 60 characters." }
            require(cleanPaypal.isEmpty() || isValidEmail(cleanPaypal)) {
                "Enter a valid PayPal email address."
            }
            require(cleanUrl.isEmpty() || isValidHttpsUrl(cleanUrl)) {
                "Backend URL must start with https:// and contain no spaces."
            }

            val updates = mapOf(
                "displayName" to cleanName,
                "paypalEmail" to cleanPaypal,
                "payoutCurrency" to cleanCurrency,
                "payoutBackendUrl" to cleanUrl,
                "updatedAt" to FieldValue.serverTimestamp(),
            )
            db.collection("users").document(userId).update(updates).await()
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.UPDATE, docPath)
            Result.failure(e)
        }
    }

    suspend fun submitTaskProof(
        userId: String,
        task: MicroTaskTemplate,
        summaryNote: String,
        qualityScore: Int,
    ): Result<String> {
        val cleanNote = summaryNote.trim()
        val docId = "sub_${UUID.randomUUID().toString().replace("-", "").take(20)}"
        val docPath = "users/$userId/submissions/$docId"
        return try {
            assertOwner(userId)
            require(cleanNote.length in 8..500) {
                "Please write a brief response (8 to 500 characters) before submitting."
            }
            require(task.rewardCents in 10L..500L) { "Task reward is outside allowed bounds." }
            val clampedScore = qualityScore.coerceIn(0, 100).toLong()

            val payload = mapOf(
                "userId" to userId,
                "taskId" to task.id.take(64),
                "taskTitle" to task.title.take(100),
                "category" to task.category.badgeCode,
                "rewardCents" to task.rewardCents,
                "summaryNote" to cleanNote,
                "qualityScore" to clampedScore,
                "status" to SubmissionStatus.PENDING_REVIEW.name,
                "createdAt" to FieldValue.serverTimestamp(),
                "updatedAt" to FieldValue.serverTimestamp(),
            )
            db.collection("users").document(userId)
                .collection("submissions").document(docId)
                .set(payload)
                .await()
            Result.success(docId)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.CREATE, docPath)
            Result.failure(e)
        }
    }

    suspend fun withdrawPendingSubmission(
        userId: String,
        submissionId: String,
    ): Result<Unit> {
        val docPath = "users/$userId/submissions/$submissionId"
        return try {
            assertOwner(userId)
            require(submissionId.isNotBlank()) { "Submission ID is required." }
            db.collection("users").document(userId)
                .collection("submissions").document(submissionId)
                .delete()
                .await()
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.DELETE, docPath)
            Result.failure(e)
        }
    }

    suspend fun createPayoutRequest(
        userId: String,
        paypalEmail: String,
        amountCents: Long,
        currency: String,
        note: String,
    ): Result<String> {
        val cleanEmail = paypalEmail.trim()
        val cleanNote = note.trim().take(160)
        val cleanCurrency = SupportedCurrency.fromRaw(currency).code
        val batchRef = "TP_${UUID.randomUUID().toString().replace("-", "").take(12).uppercase()}"
        val docId = "pay_${UUID.randomUUID().toString().replace("-", "").take(20)}"
        val docPath = "users/$userId/payouts/$docId"
        return try {
            assertOwner(userId)
            require(isValidEmail(cleanEmail)) { "Enter a valid PayPal email address." }
            require(amountCents in 500L..50000L) {
                "Payout requests must be between $5.00 and $500.00."
            }

            val payload = mapOf(
                "userId" to userId,
                "paypalEmail" to cleanEmail,
                "amountCents" to amountCents,
                "currency" to cleanCurrency,
                "note" to cleanNote,
                "sourceMode" to "PENDING_QUEUE",
                "status" to PayoutStatus.AWAITING_BACKEND.name,
                "batchReference" to batchRef,
                "createdAt" to FieldValue.serverTimestamp(),
                "updatedAt" to FieldValue.serverTimestamp(),
            )
            db.collection("users").document(userId)
                .collection("payouts").document(docId)
                .set(payload)
                .await()
            Result.success(batchRef)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.CREATE, docPath)
            Result.failure(e)
        }
    }

    fun observeAdEvents(userId: String): Flow<List<AdWatchEvent>> = flow {
        val path = "users/$userId/ad_events"
        emitAll(
            db.collection("users").document(userId).collection("ad_events")
                .orderBy("createdAt", Query.Direction.DESCENDING)
                .snapshots()
                .map { snapshot ->
                    snapshot.toObjects(
                        AdWatchEvent::class.java,
                        DocumentSnapshot.ServerTimestampBehavior.ESTIMATE,
                    )
                }
                .catch { error ->
                    logStreamErrorIfActive(error, userId, OperationType.LIST, path)
                    throw error
                }
        )
    }

    fun observeUsageSummary(userId: String): Flow<UsageSummary?> = flow {
        val path = "users/$userId/analytics/summary"
        emitAll(
            db.collection("users").document(userId).collection("analytics").document("summary")
                .snapshots()
                .map { snapshot ->
                    if (snapshot.exists()) {
                        snapshot.toObject(
                            UsageSummary::class.java,
                            DocumentSnapshot.ServerTimestampBehavior.ESTIMATE,
                        )
                    } else {
                        null
                    }
                }
                .catch { error ->
                    logStreamErrorIfActive(error, userId, OperationType.GET, path)
                    throw error
                }
        )
    }

    suspend fun submitTaskProofWithId(
        userId: String,
        docId: String,
        taskId: String,
        taskTitle: String,
        categoryCode: String,
        rewardCents: Long,
        summaryNote: String,
        qualityScore: Long,
    ): Result<String> {
        val cleanNote = summaryNote.trim()
        val docPath = "users/$userId/submissions/$docId"
        return try {
            assertOwner(userId)
            require(docId.isNotBlank() && docId.length <= 128) { "Invalid submission ID." }
            require(cleanNote.length in 1..500) {
                "Please write a brief response (up to 500 characters) before submitting."
            }
            require(rewardCents in 10L..500L) { "Task reward is outside allowed bounds." }

            val payload = mapOf(
                "userId" to userId,
                "taskId" to taskId.take(64),
                "taskTitle" to taskTitle.take(100),
                "category" to categoryCode,
                "rewardCents" to rewardCents,
                "summaryNote" to cleanNote,
                "qualityScore" to qualityScore.coerceIn(0L, 100L),
                "status" to SubmissionStatus.PENDING_REVIEW.name,
                "createdAt" to FieldValue.serverTimestamp(),
                "updatedAt" to FieldValue.serverTimestamp(),
            )
            db.collection("users").document(userId)
                .collection("submissions").document(docId)
                .set(payload)
                .await()
            Result.success(docId)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.CREATE, docPath)
            Result.failure(e)
        }
    }

    suspend fun recordAdWatchEvent(
        userId: String,
        eventId: String,
        adMode: String,
        rewardCents: Long,
        durationSeconds: Long,
        rewardLabel: String,
    ): Result<String> {
        val docPath = "users/$userId/ad_events/$eventId"
        return try {
            assertOwner(userId)
            require(eventId.isNotBlank() && eventId.length <= 128) { "Invalid ad event ID." }
            val safeMode = if (adMode == "LIVE") "LIVE" else "TEST"
            val safeLabel = rewardLabel.trim().take(40).ifBlank { "Rewarded video" }

            val payload = mapOf(
                "userId" to userId,
                "adUnitType" to "REWARDED_VIDEO",
                "adNetwork" to "ADMOB",
                "adMode" to safeMode,
                "rewardCents" to rewardCents.coerceIn(1L, 100L),
                "durationSeconds" to durationSeconds.coerceIn(0L, 300L),
                "rewardLabel" to safeLabel,
                "status" to AdWatchStatus.PENDING_SSV.name,
                "createdAt" to FieldValue.serverTimestamp(),
            )
            db.collection("users").document(userId)
                .collection("ad_events").document(eventId)
                .set(payload)
                .await()
            Result.success(eventId)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.CREATE, docPath)
            Result.failure(e)
        }
    }

    suspend fun syncUsageSummary(
        userId: String,
        local: LocalBackupSnapshot,
    ): Result<Unit> {
        val docPath = "users/$userId/analytics/summary"
        return try {
            assertOwner(userId)
            val docRef = db.collection("users").document(userId)
                .collection("analytics").document("summary")
            val existingSnap = docRef.get().await()
            val remote = if (existingSnap.exists()) {
                existingSnap.toObject(UsageSummary::class.java)
            } else {
                null
            }

            val mergedSessions = maxOf(local.totalSessions, remote?.totalSessions ?: 0L)
                .coerceIn(0L, 1_000_000L)
            val mergedUsage = maxOf(local.totalUsageSeconds, remote?.totalUsageSeconds ?: 0L)
                .coerceIn(0L, 100_000_000L)
            val mergedAds = maxOf(local.totalAdsWatched, remote?.totalAdsWatched ?: 0L)
                .coerceIn(0L, 1_000_000L)
            val mergedAdSec = maxOf(local.totalAdSeconds, remote?.totalAdSeconds ?: 0L)
                .coerceIn(0L, 100_000_000L)
            val mergedTasks = maxOf(local.totalTasksSubmitted, remote?.totalTasksSubmitted ?: 0L)
                .coerceIn(0L, 1_000_000L)
            val mergedStreak = maxOf(local.streakDays, remote?.streakDays ?: 1L)
                .coerceIn(0L, 10_000L)
            val mergedDailyAds = if (remote?.lastActiveDate == local.lastActiveDate) {
                maxOf(local.dailyAdsWatched, remote.dailyAdsWatched)
            } else {
                local.dailyAdsWatched
            }.coerceIn(0L, 500L)

            val payload = mapOf(
                "userId" to userId,
                "guestDeviceId" to local.guestDeviceId.take(64).ifBlank { "dev_unknown" },
                "totalSessions" to mergedSessions,
                "totalUsageSeconds" to mergedUsage,
                "totalAdsWatched" to mergedAds,
                "totalAdSeconds" to mergedAdSec,
                "totalTasksSubmitted" to mergedTasks,
                "dailyAdsWatched" to mergedDailyAds,
                "streakDays" to mergedStreak,
                "lastActiveDate" to local.lastActiveDate.take(16).ifBlank { "2026-01-01" },
                "updatedAt" to FieldValue.serverTimestamp(),
            )
            if (existingSnap.exists()) {
                docRef.update(
                    payload.filterKeys { it != "userId" }
                ).await()
            } else {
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

    suspend fun cancelPayoutRequest(
        userId: String,
        payoutId: String,
    ): Result<Unit> {
        val docPath = "users/$userId/payouts/$payoutId"
        return try {
            assertOwner(userId)
            require(payoutId.isNotBlank()) { "Payout ID is required." }
            db.collection("users").document(userId)
                .collection("payouts").document(payoutId)
                .update(
                    mapOf(
                        "status" to PayoutStatus.CANCELLED.name,
                        "updatedAt" to FieldValue.serverTimestamp(),
                    )
                )
                .await()
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.UPDATE, docPath)
            Result.failure(e)
        }
    }

    private fun logStreamErrorIfActive(
        error: Throwable,
        userId: String,
        operationType: OperationType,
        path: String,
    ) {
        val firestoreError = generateSequence(error) { it.cause }
            .filterIsInstance<FirebaseFirestoreException>()
            .firstOrNull()
        if (firestoreError == null && error is CancellationException) throw error
        val exceptionToLog = firestoreError ?: (error as? Exception)
        if (exceptionToLog != null && auth.currentUser?.uid == userId) {
            handleFirestoreError(exceptionToLog, operationType, path)
        }
    }

    companion object {
        private val EMAIL_REGEX = Regex("^[^@\\s]+@[^@\\s]+\\.[^@\\s]+$")
        private val HTTPS_URL_REGEX = Regex("^https://[a-zA-Z0-9._:/\\-]+$")

        fun isValidEmail(email: String): Boolean =
            email.length in 5..120 && EMAIL_REGEX.matches(email)

        fun isValidHttpsUrl(url: String): Boolean =
            url.length <= 240 && HTTPS_URL_REGEX.matches(url)
    }
}
