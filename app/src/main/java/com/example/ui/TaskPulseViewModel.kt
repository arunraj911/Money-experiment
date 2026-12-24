package com.example.ui

import android.util.Log
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.example.ads.RewardedAdManager
import com.example.ads.RewardedAdState
import com.example.data.AdWatchEvent
import com.example.data.EarningsSummary
import com.example.data.LocalBackupSnapshot
import com.example.data.LocalUsageStore
import com.example.data.MicroTaskTemplate
import com.example.data.PayoutRequest
import com.example.data.PayoutStatus
import com.example.data.SubmissionStatus
import com.example.data.TaskCatalog
import com.example.data.TaskCategory
import com.example.data.TaskPulseRepository
import com.example.data.TaskSubmission
import com.example.data.UiState
import com.example.data.UsageSummary
import com.example.data.UserProfile
import com.google.firebase.firestore.FirebaseFirestoreException
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import java.util.UUID

class TaskPulseViewModel(
    private val repository: TaskPulseRepository,
    private val localStore: LocalUsageStore,
    val adManager: RewardedAdManager,
    val currentUserId: String?,
) : ViewModel() {

    val isSignedIn: Boolean = !currentUserId.isNullOrBlank()

    private val _selectedCategory = MutableStateFlow<TaskCategory?>(null)
    val selectedCategory: StateFlow<TaskCategory?> = _selectedCategory.asStateFlow()

    private val _searchQuery = MutableStateFlow("")
    val searchQuery: StateFlow<String> = _searchQuery.asStateFlow()

    private val _isBusy = MutableStateFlow(false)
    val isBusy: StateFlow<Boolean> = _isBusy.asStateFlow()

    private val _isSyncing = MutableStateFlow(false)
    val isSyncing: StateFlow<Boolean> = _isSyncing.asStateFlow()

    private val _events = MutableSharedFlow<String>(extraBufferCapacity = 6)
    val events: SharedFlow<String> = _events.asSharedFlow()

    val localSnapshot: StateFlow<LocalBackupSnapshot> = localStore.snapshot
    val adState: StateFlow<RewardedAdState> = adManager.state

    val profileState: StateFlow<UiState<UserProfile?>> = if (isSignedIn) {
        repository.observeProfile(currentUserId!!)
            .map<UserProfile?, UiState<UserProfile?>> { UiState.Success(it) }
            .catch { error -> emit(unwrapFirestoreError(error, "Failed to load profile")) }
            .stateIn(
                scope = viewModelScope,
                started = SharingStarted.WhileSubscribed(STOP_TIMEOUT_MILLIS),
                initialValue = UiState.Loading,
            )
    } else {
        MutableStateFlow(UiState.Success(null))
    }

    val submissionsState: StateFlow<UiState<List<TaskSubmission>>> = if (isSignedIn) {
        repository.observeSubmissions(currentUserId!!)
            .map<List<TaskSubmission>, UiState<List<TaskSubmission>>> { UiState.Success(it) }
            .catch { error -> emit(unwrapFirestoreError(error, "Failed to load task submissions")) }
            .stateIn(
                scope = viewModelScope,
                started = SharingStarted.WhileSubscribed(STOP_TIMEOUT_MILLIS),
                initialValue = UiState.Loading,
            )
    } else {
        localSnapshot
            .map<LocalBackupSnapshot, UiState<List<TaskSubmission>>> { UiState.Success(it.localSubmissions) }
            .stateIn(
                scope = viewModelScope,
                started = SharingStarted.WhileSubscribed(STOP_TIMEOUT_MILLIS),
                initialValue = UiState.Success(localStore.snapshot.value.localSubmissions),
            )
    }

    val payoutsState: StateFlow<UiState<List<PayoutRequest>>> = if (isSignedIn) {
        repository.observePayouts(currentUserId!!)
            .map<List<PayoutRequest>, UiState<List<PayoutRequest>>> { UiState.Success(it) }
            .catch { error -> emit(unwrapFirestoreError(error, "Failed to load payout requests")) }
            .stateIn(
                scope = viewModelScope,
                started = SharingStarted.WhileSubscribed(STOP_TIMEOUT_MILLIS),
                initialValue = UiState.Loading,
            )
    } else {
        MutableStateFlow(UiState.Success(emptyList()))
    }

    val adEventsState: StateFlow<UiState<List<AdWatchEvent>>> = if (isSignedIn) {
        repository.observeAdEvents(currentUserId!!)
            .map<List<AdWatchEvent>, UiState<List<AdWatchEvent>>> { UiState.Success(it) }
            .catch { error -> emit(unwrapFirestoreError(error, "Failed to load ad watch history")) }
            .stateIn(
                scope = viewModelScope,
                started = SharingStarted.WhileSubscribed(STOP_TIMEOUT_MILLIS),
                initialValue = UiState.Loading,
            )
    } else {
        localSnapshot
            .map<LocalBackupSnapshot, UiState<List<AdWatchEvent>>> { UiState.Success(it.localAdEvents) }
            .stateIn(
                scope = viewModelScope,
                started = SharingStarted.WhileSubscribed(STOP_TIMEOUT_MILLIS),
                initialValue = UiState.Success(localStore.snapshot.value.localAdEvents),
            )
    }

    private val remoteSummaryFlow = if (isSignedIn) {
        repository.observeUsageSummary(currentUserId!!)
            .catch { error ->
                val firestoreError = generateSequence(error) { it.cause }
                    .filterIsInstance<FirebaseFirestoreException>()
                    .firstOrNull()
                if (firestoreError == null && error is CancellationException) throw error
                Log.w(TAG, "Usage summary stream unavailable", firestoreError ?: error)
                emit(null)
            }
    } else {
        flowOf(null)
    }

    val remoteUsageSummary: StateFlow<UsageSummary?> = remoteSummaryFlow
        .stateIn(
            scope = viewModelScope,
            started = SharingStarted.WhileSubscribed(STOP_TIMEOUT_MILLIS),
            initialValue = null,
        )

    val filteredTasks: StateFlow<List<MicroTaskTemplate>> = combine(
        _selectedCategory,
        _searchQuery,
    ) { category, query ->
        val normalized = query.trim().lowercase()
        TaskCatalog.allTasks.filter { task ->
            val categoryMatch = category == null || task.category == category
            val queryMatch = normalized.isEmpty() ||
                task.title.lowercase().contains(normalized) ||
                task.description.lowercase().contains(normalized) ||
                task.sponsorName.lowercase().contains(normalized)
            categoryMatch && queryMatch
        }
    }.stateIn(
        scope = viewModelScope,
        started = SharingStarted.WhileSubscribed(STOP_TIMEOUT_MILLIS),
        initialValue = TaskCatalog.allTasks,
    )

    val earningsSummary: StateFlow<EarningsSummary> = combine(
        profileState,
        submissionsState,
        payoutsState,
        adEventsState,
        localSnapshot,
    ) { profileUi, submissionsUi, payoutsUi, adEventsUi, local ->
        val profile = (profileUi as? UiState.Success)?.data
        val submissions = (submissionsUi as? UiState.Success)?.data.orEmpty()
        val payouts = (payoutsUi as? UiState.Success)?.data.orEmpty()
        val adEvents = (adEventsUi as? UiState.Success)?.data.orEmpty()

        val pendingSubmissions = submissions.filter {
            SubmissionStatus.fromRaw(it.status) == SubmissionStatus.PENDING_REVIEW
        }
        val queuedPayouts = payouts.filter {
            PayoutStatus.fromRaw(it.status) == PayoutStatus.AWAITING_BACKEND ||
                PayoutStatus.fromRaw(it.status) == PayoutStatus.PROCESSING
        }
        val adCount = maxOf(local.totalAdsWatched, adEvents.size.toLong())
        val pendingAdCents = adEvents.sumOf { it.rewardCents }

        EarningsSummary(
            availableCents = profile?.availableCents ?: 0L,
            approvedCents = profile?.approvedCents ?: 0L,
            pendingReviewCents = pendingSubmissions.sumOf { it.rewardCents },
            pendingAdCents = pendingAdCents,
            queuedPayoutCents = queuedPayouts.sumOf { it.amountCents },
            pendingTaskCount = pendingSubmissions.size,
            totalTaskCount = submissions.size,
            totalAdsWatched = adCount,
            dailyAdsWatched = local.dailyAdsWatched,
            totalUsageSeconds = local.totalUsageSeconds,
            totalSessions = local.totalSessions,
            streakDays = local.streakDays,
        )
    }.stateIn(
        scope = viewModelScope,
        started = SharingStarted.WhileSubscribed(STOP_TIMEOUT_MILLIS),
        initialValue = EarningsSummary(),
    )

    init {
        localStore.recordAppSession()
        adManager.initialize()

        // Track foreground usage duration every 15 seconds for accurate usage statistics
        viewModelScope.launch {
            while (true) {
                delay(15_000L)
                localStore.addUsageSeconds(15L)
            }
        }

        if (isSignedIn) {
            val uid = currentUserId!!
            viewModelScope.launch {
                repository.ensureProfile(uid).onFailure { error ->
                    Log.w(TAG, "Profile bootstrap failed", error)
                    _events.tryEmit(error.message ?: "Unable to initialize your account profile.")
                }
                backupLocalDataNow(silent = true)
            }
        }
    }

    fun selectCategory(category: TaskCategory?) {
        _selectedCategory.value = category
    }

    fun updateSearchQuery(query: String) {
        _searchQuery.value = query
    }

    fun submitTaskProof(
        task: MicroTaskTemplate,
        answers: List<String>,
        writtenProof: String,
        onComplete: (Boolean) -> Unit,
    ) {
        val cleanProof = writtenProof.trim()
        if (answers.size < task.questions.size || answers.any { it.isBlank() }) {
            _events.tryEmit("Answer every verification question before submitting.")
            onComplete(false)
            return
        }
        if (cleanProof.length < 8) {
            _events.tryEmit("Add a brief proof note (at least 8 characters).")
            onComplete(false)
            return
        }

        val summary = buildString {
            answers.forEachIndexed { idx, answer ->
                append("Q${idx + 1}: $answer | ")
            }
            append("Note: $cleanProof")
        }.take(500)
        val qualityScore = (80 + (cleanProof.length / 6).coerceAtMost(20)).coerceIn(80, 100).toLong()
        val submissionId = "sub_${UUID.randomUUID().toString().replace("-", "").take(20)}"

        viewModelScope.launch {
            _isBusy.value = true
            val uid = currentUserId
            if (!uid.isNullOrBlank()) {
                val result = repository.submitTaskProofWithId(
                    userId = uid,
                    docId = submissionId,
                    taskId = task.id,
                    taskTitle = task.title,
                    categoryCode = task.category.badgeCode,
                    rewardCents = task.rewardCents,
                    summaryNote = summary,
                    qualityScore = qualityScore,
                )
                _isBusy.value = false
                result.fold(
                    onSuccess = {
                        localStore.recordLocalSubmission(submissionId, uid, task, summary, qualityScore, synced = true)
                        repository.syncUsageSummary(uid, localStore.snapshot.value)
                        _events.tryEmit("Task submitted & backed up to Pending Review.")
                        onComplete(true)
                    },
                    onFailure = { err ->
                        _events.tryEmit(err.message ?: "Failed to submit task proof.")
                        onComplete(false)
                    },
                )
            } else {
                localStore.recordLocalSubmission(submissionId, "guest", task, summary, qualityScore, synced = false)
                _isBusy.value = false
                _events.tryEmit("Saved locally. Sign in anytime to back up & withdraw.")
                onComplete(true)
            }
        }
    }

    fun recordCompletedAdWatch(
        durationSeconds: Long,
        rewardLabel: String,
        adMode: String,
    ) {
        val eventId = "ad_${UUID.randomUUID().toString().replace("-", "").take(20)}"
        val rewardCents = RewardedAdManager.ESTIMATED_AD_REWARD_CENTS

        viewModelScope.launch {
            val uid = currentUserId
            if (!uid.isNullOrBlank()) {
                val result = repository.recordAdWatchEvent(
                    userId = uid,
                    eventId = eventId,
                    adMode = adMode,
                    rewardCents = rewardCents,
                    durationSeconds = durationSeconds,
                    rewardLabel = rewardLabel,
                )
                result.fold(
                    onSuccess = {
                        localStore.recordLocalAdWatch(eventId, uid, adMode, rewardCents, durationSeconds, rewardLabel, synced = true)
                        repository.syncUsageSummary(uid, localStore.snapshot.value)
                        _events.tryEmit("Ad view logged (+${String.format("%.2f", rewardCents / 100.0)} pending SSV).")
                    },
                    onFailure = { err ->
                        localStore.recordLocalAdWatch(eventId, uid, adMode, rewardCents, durationSeconds, rewardLabel, synced = false)
                        _events.tryEmit(err.message ?: "Saved locally; cloud backup will retry.")
                    },
                )
            } else {
                localStore.recordLocalAdWatch(eventId, "guest", adMode, rewardCents, durationSeconds, rewardLabel, synced = false)
                _events.tryEmit("Ad watched! Count saved locally — sign in to back up & withdraw.")
            }
        }
    }

    fun showEventMessage(message: String) {
        _events.tryEmit(message)
    }

    fun backupLocalDataNow(silent: Boolean = false) {
        val uid = currentUserId ?: run {
            if (!silent) _events.tryEmit("Sign in with Google to back up your usage stats.")
            return
        }
        viewModelScope.launch {
            _isSyncing.value = true
            val snap = localStore.snapshot.value

            val syncedSubIds = mutableListOf<String>()
            snap.localSubmissions
                .filter { it.id in snap.unsyncedSubmissionIds }
                .forEach { sub ->
                    val res = repository.submitTaskProofWithId(
                        userId = uid,
                        docId = sub.id,
                        taskId = sub.taskId,
                        taskTitle = sub.taskTitle,
                        categoryCode = sub.category,
                        rewardCents = sub.rewardCents,
                        summaryNote = sub.summaryNote,
                        qualityScore = sub.qualityScore,
                    )
                    if (res.isSuccess) syncedSubIds.add(sub.id)
                }
            localStore.markSubmissionsSynced(syncedSubIds)

            val syncedAdIds = mutableListOf<String>()
            snap.localAdEvents
                .filter { it.id in snap.unsyncedAdEventIds }
                .forEach { ad ->
                    val res = repository.recordAdWatchEvent(
                        userId = uid,
                        eventId = ad.id,
                        adMode = ad.adMode,
                        rewardCents = ad.rewardCents,
                        durationSeconds = ad.durationSeconds,
                        rewardLabel = ad.rewardLabel,
                    )
                    if (res.isSuccess) syncedAdIds.add(ad.id)
                }
            localStore.markAdEventsSynced(syncedAdIds)

            val summaryResult = repository.syncUsageSummary(uid, localStore.snapshot.value)
            summaryResult.onSuccess {
                remoteUsageSummary.value?.let { localStore.mergeRemoteSummary(it) }
                localStore.markBackupTimestamp()
            }

            _isSyncing.value = false
            if (!silent) {
                if (summaryResult.isSuccess) {
                    val migrated = syncedSubIds.size + syncedAdIds.size
                    val msg = if (migrated > 0) {
                        "Backed up $migrated records and usage stats."
                    } else {
                        "All usage stats are backed up to the cloud."
                    }
                    _events.tryEmit(msg)
                } else {
                    _events.tryEmit("Backup failed. Please check connection and retry.")
                }
            }
        }
    }

    fun withdrawSubmission(submissionId: String) {
        viewModelScope.launch {
            _isBusy.value = true
            val uid = currentUserId
            if (!uid.isNullOrBlank()) {
                val result = repository.withdrawPendingSubmission(uid, submissionId)
                _isBusy.value = false
                result.fold(
                    onSuccess = {
                        localStore.removeLocalSubmission(submissionId)
                        _events.tryEmit("Pending submission withdrawn.")
                    },
                    onFailure = { err -> _events.tryEmit(err.message ?: "Could not withdraw submission.") },
                )
            } else {
                localStore.removeLocalSubmission(submissionId)
                _isBusy.value = false
                _events.tryEmit("Pending submission removed.")
            }
        }
    }

    fun savePayoutSettings(
        displayName: String,
        paypalEmail: String,
        currency: String,
        backendUrl: String,
        onDone: (Boolean) -> Unit = {},
    ) {
        val uid = currentUserId ?: run {
            _events.tryEmit("Sign in with Google to save cloud payout settings.")
            onDone(false)
            return
        }
        viewModelScope.launch {
            _isBusy.value = true
            val result = repository.updatePayoutSettings(
                userId = uid,
                displayName = displayName,
                paypalEmail = paypalEmail,
                payoutCurrency = currency,
                payoutBackendUrl = backendUrl,
            )
            _isBusy.value = false
            result.fold(
                onSuccess = {
                    _events.tryEmit("Payout settings saved.")
                    onDone(true)
                },
                onFailure = { err ->
                    _events.tryEmit(err.message ?: "Could not save payout settings.")
                    onDone(false)
                },
            )
        }
    }

    fun queuePayPalPayout(
        paypalEmail: String,
        amountText: String,
        currency: String,
        note: String,
        onComplete: (Boolean) -> Unit,
    ) {
        val uid = currentUserId ?: run {
            _events.tryEmit("Sign in with Google to withdraw via PayPal.")
            onComplete(false)
            return
        }
        val cleanEmail = paypalEmail.trim()
        if (!TaskPulseRepository.isValidEmail(cleanEmail)) {
            _events.tryEmit("Enter a valid PayPal email address.")
            onComplete(false)
            return
        }
        val parsedAmount = amountText.trim().replace(",", ".").toDoubleOrNull()
        val amountCents = if (parsedAmount != null) Math.round(parsedAmount * 100.0) else -1L
        if (amountCents < 500L || amountCents > 50000L) {
            _events.tryEmit("Enter an amount between 5.00 and 500.00.")
            onComplete(false)
            return
        }

        viewModelScope.launch {
            _isBusy.value = true
            val result = repository.createPayoutRequest(
                userId = uid,
                paypalEmail = cleanEmail,
                amountCents = amountCents,
                currency = currency,
                note = note,
            )
            _isBusy.value = false
            result.fold(
                onSuccess = { batchRef ->
                    _events.tryEmit("Payout request $batchRef queued (Awaiting Backend).")
                    onComplete(true)
                },
                onFailure = { err ->
                    _events.tryEmit(err.message ?: "Failed to queue payout request.")
                    onComplete(false)
                },
            )
        }
    }

    fun cancelPayout(payoutId: String) {
        val uid = currentUserId ?: return
        viewModelScope.launch {
            _isBusy.value = true
            val result = repository.cancelPayoutRequest(uid, payoutId)
            _isBusy.value = false
            result.fold(
                onSuccess = { _events.tryEmit("Payout request cancelled.") },
                onFailure = { err -> _events.tryEmit(err.message ?: "Could not cancel payout request.") },
            )
        }
    }

    private fun unwrapFirestoreError(error: Throwable, fallback: String): UiState.Error {
        val firestoreError = generateSequence(error) { it.cause }
            .filterIsInstance<FirebaseFirestoreException>()
            .firstOrNull()
        if (firestoreError == null && error is CancellationException) throw error
        val rootError = firestoreError ?: error
        Log.w(TAG, fallback, rootError)
        return UiState.Error(rootError.message ?: fallback)
    }

    private companion object {
        const val TAG = "TaskPulseVM"
        const val STOP_TIMEOUT_MILLIS = 5000L
    }
}
