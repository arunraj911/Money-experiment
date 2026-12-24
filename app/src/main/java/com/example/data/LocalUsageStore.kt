package com.example.data

import android.content.Context
import android.content.SharedPreferences
import com.google.firebase.Timestamp
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import org.json.JSONArray
import org.json.JSONObject
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.UUID

data class LocalBackupSnapshot(
    val guestDeviceId: String = "",
    val totalSessions: Long = 0L,
    val totalUsageSeconds: Long = 0L,
    val totalAdsWatched: Long = 0L,
    val totalAdSeconds: Long = 0L,
    val totalTasksSubmitted: Long = 0L,
    val dailyAdsWatched: Long = 0L,
    val streakDays: Long = 1L,
    val lastActiveDate: String = "",
    val lastSyncedAtMillis: Long = 0L,
    val localSubmissions: List<TaskSubmission> = emptyList(),
    val localAdEvents: List<AdWatchEvent> = emptyList(),
    val unsyncedSubmissionIds: Set<String> = emptySet(),
    val unsyncedAdEventIds: Set<String> = emptySet(),
)

/**
 * Persistent local storage backing guest usage without mandatory sign-in.
 * Tracks watch counts, usage duration, streaks, tasks, and ad events, then
 * backs them up to Cloud Firestore automatically once the user signs in.
 */
class LocalUsageStore(context: Context) {

    private val prefs: SharedPreferences =
        context.applicationContext.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)

    private val _snapshot = MutableStateFlow(loadSnapshot())
    val snapshot: StateFlow<LocalBackupSnapshot> = _snapshot.asStateFlow()

    fun recordAppSession() {
        val today = todayIso()
        val lastDate = prefs.getString(KEY_LAST_ACTIVE_DATE, "").orEmpty()
        var streak = prefs.getLong(KEY_STREAK_DAYS, 0L)
        var dailyAds = prefs.getLong(KEY_DAILY_ADS, 0L)

        if (lastDate != today) {
            streak = when {
                lastDate.isEmpty() -> 1L
                isYesterday(lastDate, today) -> (streak.coerceAtLeast(1L) + 1L)
                else -> 1L
            }
            dailyAds = 0L
        } else if (streak == 0L) {
            streak = 1L
        }

        val sessions = prefs.getLong(KEY_TOTAL_SESSIONS, 0L) + 1L
        val deviceId = ensureDeviceId()
        prefs.edit()
            .putString(KEY_DEVICE_ID, deviceId)
            .putLong(KEY_TOTAL_SESSIONS, sessions)
            .putLong(KEY_STREAK_DAYS, streak)
            .putLong(KEY_DAILY_ADS, dailyAds)
            .putString(KEY_LAST_ACTIVE_DATE, today)
            .apply()
        refresh()
    }

    fun addUsageSeconds(seconds: Long) {
        if (seconds <= 0L) return
        val updated = (prefs.getLong(KEY_TOTAL_USAGE_SECONDS, 0L) + seconds).coerceAtMost(100_000_000L)
        prefs.edit().putLong(KEY_TOTAL_USAGE_SECONDS, updated).apply()
        refresh()
    }

    fun recordLocalSubmission(
        submissionId: String,
        userId: String,
        task: MicroTaskTemplate,
        summaryNote: String,
        qualityScore: Long,
        synced: Boolean,
    ) {
        val nowMillis = System.currentTimeMillis()
        val list = readSubmissionsArray()
        val obj = JSONObject().apply {
            put("id", submissionId)
            put("userId", userId)
            put("taskId", task.id)
            put("taskTitle", task.title)
            put("category", task.category.badgeCode)
            put("rewardCents", task.rewardCents)
            put("summaryNote", summaryNote)
            put("qualityScore", qualityScore)
            put("status", SubmissionStatus.PENDING_REVIEW.name)
            put("createdAtMillis", nowMillis)
        }
        list.put(obj)
        val totalTasks = prefs.getLong(KEY_TOTAL_TASKS, 0L) + 1L
        val unsynced = readStringSet(KEY_UNSYNCED_SUBMISSIONS).toMutableSet()
        if (!synced) unsynced.add(submissionId)

        prefs.edit()
            .putString(KEY_SUBMISSIONS_JSON, list.toString())
            .putLong(KEY_TOTAL_TASKS, totalTasks)
            .putStringSet(KEY_UNSYNCED_SUBMISSIONS, unsynced)
            .apply()
        refresh()
    }

    fun removeLocalSubmission(submissionId: String) {
        val oldArr = readSubmissionsArray()
        val newArr = JSONArray()
        for (i in 0 until oldArr.length()) {
            val item = oldArr.optJSONObject(i) ?: continue
            if (item.optString("id") != submissionId) newArr.put(item)
        }
        val unsynced = readStringSet(KEY_UNSYNCED_SUBMISSIONS).toMutableSet()
        unsynced.remove(submissionId)
        prefs.edit()
            .putString(KEY_SUBMISSIONS_JSON, newArr.toString())
            .putStringSet(KEY_UNSYNCED_SUBMISSIONS, unsynced)
            .apply()
        refresh()
    }

    fun recordLocalAdWatch(
        eventId: String,
        userId: String,
        adMode: String,
        rewardCents: Long,
        durationSeconds: Long,
        rewardLabel: String,
        synced: Boolean,
    ) {
        val today = todayIso()
        val lastDate = prefs.getString(KEY_LAST_ACTIVE_DATE, "").orEmpty()
        val dailyAds = if (lastDate == today) prefs.getLong(KEY_DAILY_ADS, 0L) + 1L else 1L
        val totalAds = prefs.getLong(KEY_TOTAL_ADS, 0L) + 1L
        val totalAdSeconds = prefs.getLong(KEY_TOTAL_AD_SECONDS, 0L) + durationSeconds.coerceAtLeast(0L)

        val arr = readAdEventsArray()
        arr.put(
            JSONObject().apply {
                put("id", eventId)
                put("userId", userId)
                put("adUnitType", "REWARDED_VIDEO")
                put("adNetwork", "ADMOB")
                put("adMode", adMode)
                put("rewardCents", rewardCents)
                put("durationSeconds", durationSeconds)
                put("rewardLabel", rewardLabel)
                put("status", AdWatchStatus.PENDING_SSV.name)
                put("createdAtMillis", System.currentTimeMillis())
            }
        )
        val unsynced = readStringSet(KEY_UNSYNCED_ADS).toMutableSet()
        if (!synced) unsynced.add(eventId)

        prefs.edit()
            .putString(KEY_AD_EVENTS_JSON, arr.toString())
            .putLong(KEY_TOTAL_ADS, totalAds)
            .putLong(KEY_DAILY_ADS, dailyAds)
            .putLong(KEY_TOTAL_AD_SECONDS, totalAdSeconds)
            .putString(KEY_LAST_ACTIVE_DATE, today)
            .putStringSet(KEY_UNSYNCED_ADS, unsynced)
            .apply()
        refresh()
    }

    fun markSubmissionsSynced(ids: Collection<String>) {
        if (ids.isEmpty()) return
        val unsynced = readStringSet(KEY_UNSYNCED_SUBMISSIONS).toMutableSet()
        unsynced.removeAll(ids.toSet())
        prefs.edit()
            .putStringSet(KEY_UNSYNCED_SUBMISSIONS, unsynced)
            .putLong(KEY_LAST_SYNCED_MILLIS, System.currentTimeMillis())
            .apply()
        refresh()
    }

    fun markAdEventsSynced(ids: Collection<String>) {
        if (ids.isEmpty()) return
        val unsynced = readStringSet(KEY_UNSYNCED_ADS).toMutableSet()
        unsynced.removeAll(ids.toSet())
        prefs.edit()
            .putStringSet(KEY_UNSYNCED_ADS, unsynced)
            .putLong(KEY_LAST_SYNCED_MILLIS, System.currentTimeMillis())
            .apply()
        refresh()
    }

    fun mergeRemoteSummary(remote: UsageSummary) {
        val mergedSessions = maxOf(prefs.getLong(KEY_TOTAL_SESSIONS, 0L), remote.totalSessions)
        val mergedUsage = maxOf(prefs.getLong(KEY_TOTAL_USAGE_SECONDS, 0L), remote.totalUsageSeconds)
        val mergedAds = maxOf(prefs.getLong(KEY_TOTAL_ADS, 0L), remote.totalAdsWatched)
        val mergedAdSec = maxOf(prefs.getLong(KEY_TOTAL_AD_SECONDS, 0L), remote.totalAdSeconds)
        val mergedTasks = maxOf(prefs.getLong(KEY_TOTAL_TASKS, 0L), remote.totalTasksSubmitted)
        val mergedStreak = maxOf(prefs.getLong(KEY_STREAK_DAYS, 1L), remote.streakDays)
        val today = todayIso()
        val mergedDailyAds = if (remote.lastActiveDate == today) {
            maxOf(prefs.getLong(KEY_DAILY_ADS, 0L), remote.dailyAdsWatched)
        } else {
            prefs.getLong(KEY_DAILY_ADS, 0L)
        }

        prefs.edit()
            .putLong(KEY_TOTAL_SESSIONS, mergedSessions)
            .putLong(KEY_TOTAL_USAGE_SECONDS, mergedUsage)
            .putLong(KEY_TOTAL_ADS, mergedAds)
            .putLong(KEY_TOTAL_AD_SECONDS, mergedAdSec)
            .putLong(KEY_TOTAL_TASKS, mergedTasks)
            .putLong(KEY_STREAK_DAYS, mergedStreak)
            .putLong(KEY_DAILY_ADS, mergedDailyAds)
            .putLong(KEY_LAST_SYNCED_MILLIS, System.currentTimeMillis())
            .apply()
        refresh()
    }

    fun markBackupTimestamp() {
        prefs.edit().putLong(KEY_LAST_SYNCED_MILLIS, System.currentTimeMillis()).apply()
        refresh()
    }

    private fun ensureDeviceId(): String {
        val existing = prefs.getString(KEY_DEVICE_ID, "").orEmpty()
        if (existing.isNotBlank()) return existing
        val generated = "dev_${UUID.randomUUID().toString().replace("-", "").take(16)}"
        prefs.edit().putString(KEY_DEVICE_ID, generated).apply()
        return generated
    }

    private fun loadSnapshot(): LocalBackupSnapshot {
        val today = todayIso()
        val lastDate = prefs.getString(KEY_LAST_ACTIVE_DATE, "").orEmpty().ifBlank { today }
        val dailyAds = if (lastDate == today) prefs.getLong(KEY_DAILY_ADS, 0L) else 0L
        return LocalBackupSnapshot(
            guestDeviceId = ensureDeviceId(),
            totalSessions = prefs.getLong(KEY_TOTAL_SESSIONS, 0L),
            totalUsageSeconds = prefs.getLong(KEY_TOTAL_USAGE_SECONDS, 0L),
            totalAdsWatched = prefs.getLong(KEY_TOTAL_ADS, 0L),
            totalAdSeconds = prefs.getLong(KEY_TOTAL_AD_SECONDS, 0L),
            totalTasksSubmitted = prefs.getLong(KEY_TOTAL_TASKS, 0L),
            dailyAdsWatched = dailyAds,
            streakDays = prefs.getLong(KEY_STREAK_DAYS, 1L).coerceAtLeast(1L),
            lastActiveDate = lastDate,
            lastSyncedAtMillis = prefs.getLong(KEY_LAST_SYNCED_MILLIS, 0L),
            localSubmissions = parseSubmissions(),
            localAdEvents = parseAdEvents(),
            unsyncedSubmissionIds = readStringSet(KEY_UNSYNCED_SUBMISSIONS),
            unsyncedAdEventIds = readStringSet(KEY_UNSYNCED_ADS),
        )
    }

    private fun refresh() {
        _snapshot.value = loadSnapshot()
    }

    private fun readStringSet(key: String): Set<String> =
        prefs.getStringSet(key, emptySet())?.toSet().orEmpty()

    private fun readSubmissionsArray(): JSONArray = try {
        JSONArray(prefs.getString(KEY_SUBMISSIONS_JSON, "[]") ?: "[]")
    } catch (_: Exception) {
        JSONArray()
    }

    private fun readAdEventsArray(): JSONArray = try {
        JSONArray(prefs.getString(KEY_AD_EVENTS_JSON, "[]") ?: "[]")
    } catch (_: Exception) {
        JSONArray()
    }

    private fun parseSubmissions(): List<TaskSubmission> {
        val arr = readSubmissionsArray()
        return buildList {
            for (i in 0 until arr.length()) {
                val obj = arr.optJSONObject(i) ?: continue
                val millis = obj.optLong("createdAtMillis", System.currentTimeMillis())
                add(
                    TaskSubmission(
                        id = obj.optString("id"),
                        userId = obj.optString("userId"),
                        taskId = obj.optString("taskId"),
                        taskTitle = obj.optString("taskTitle"),
                        category = obj.optString("category", "SURVEY"),
                        rewardCents = obj.optLong("rewardCents", 0L),
                        summaryNote = obj.optString("summaryNote"),
                        qualityScore = obj.optLong("qualityScore", 0L),
                        status = obj.optString("status", SubmissionStatus.PENDING_REVIEW.name),
                        createdAt = Timestamp(millis / 1000L, ((millis % 1000L) * 1_000_000L).toInt()),
                    )
                )
            }
        }.sortedByDescending { it.createdAt ?: Timestamp(0, 0) }
    }

    private fun parseAdEvents(): List<AdWatchEvent> {
        val arr = readAdEventsArray()
        return buildList {
            for (i in 0 until arr.length()) {
                val obj = arr.optJSONObject(i) ?: continue
                val millis = obj.optLong("createdAtMillis", System.currentTimeMillis())
                add(
                    AdWatchEvent(
                        id = obj.optString("id"),
                        userId = obj.optString("userId"),
                        adUnitType = obj.optString("adUnitType", "REWARDED_VIDEO"),
                        adNetwork = obj.optString("adNetwork", "ADMOB"),
                        adMode = obj.optString("adMode", "TEST"),
                        rewardCents = obj.optLong("rewardCents", 15L),
                        durationSeconds = obj.optLong("durationSeconds", 30L),
                        rewardLabel = obj.optString("rewardLabel", "Rewarded video"),
                        status = obj.optString("status", AdWatchStatus.PENDING_SSV.name),
                        createdAt = Timestamp(millis / 1000L, ((millis % 1000L) * 1_000_000L).toInt()),
                    )
                )
            }
        }.sortedByDescending { it.createdAt ?: Timestamp(0, 0) }
    }

    private fun todayIso(): String =
        SimpleDateFormat("yyyy-MM-dd", Locale.US).format(Date())

    private fun isYesterday(previousIso: String, todayIso: String): Boolean {
        return try {
            val fmt = SimpleDateFormat("yyyy-MM-dd", Locale.US)
            val prev = fmt.parse(previousIso)?.time ?: return false
            val curr = fmt.parse(todayIso)?.time ?: return false
            val diffDays = (curr - prev) / 86_400_000L
            diffDays == 1L
        } catch (_: Exception) {
            false
        }
    }

    private companion object {
        const val PREFS_NAME = "taskpulse_local_store"
        const val KEY_DEVICE_ID = "guest_device_id"
        const val KEY_TOTAL_SESSIONS = "total_sessions"
        const val KEY_TOTAL_USAGE_SECONDS = "total_usage_seconds"
        const val KEY_TOTAL_ADS = "total_ads_watched"
        const val KEY_DAILY_ADS = "daily_ads_watched"
        const val KEY_TOTAL_AD_SECONDS = "total_ad_seconds"
        const val KEY_TOTAL_TASKS = "total_tasks_submitted"
        const val KEY_STREAK_DAYS = "streak_days"
        const val KEY_LAST_ACTIVE_DATE = "last_active_date"
        const val KEY_LAST_SYNCED_MILLIS = "last_synced_millis"
        const val KEY_SUBMISSIONS_JSON = "submissions_json"
        const val KEY_AD_EVENTS_JSON = "ad_events_json"
        const val KEY_UNSYNCED_SUBMISSIONS = "unsynced_submissions"
        const val KEY_UNSYNCED_ADS = "unsynced_ads"
    }
}
