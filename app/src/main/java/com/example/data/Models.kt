package com.example.data

import androidx.annotation.Keep
import com.google.firebase.Timestamp
import com.google.firebase.firestore.DocumentId
import com.google.firebase.firestore.IgnoreExtraProperties
import com.google.firebase.firestore.ServerTimestamp
import java.util.Locale

sealed interface UiState<out T> {
    data object Loading : UiState<Nothing>
    data class Success<T>(val data: T) : UiState<T>
    data class Error(val message: String) : UiState<Nothing>
}

enum class TaskCategory(val displayName: String, val badgeCode: String) {
    SURVEY("Survey", "SURVEY"),
    DATA_TAG("Data Tag", "DATA_TAG"),
    COPY_CHECK("Copy Check", "COPY_CHECK"),
    APP_QA("App QA", "APP_QA");

    companion object {
        fun fromRaw(raw: String): TaskCategory =
            entries.firstOrNull { it.name == raw || it.badgeCode == raw } ?: SURVEY
    }
}

enum class SubmissionStatus(val label: String) {
    PENDING_REVIEW("Pending Review"),
    APPROVED("Approved"),
    REJECTED("Rejected");

    companion object {
        fun fromRaw(raw: String): SubmissionStatus =
            entries.firstOrNull { it.name == raw } ?: PENDING_REVIEW
    }
}

enum class PayoutStatus(val label: String) {
    AWAITING_BACKEND("Awaiting Backend"),
    PROCESSING("Processing"),
    PAID("Paid"),
    CANCELLED("Cancelled");

    companion object {
        fun fromRaw(raw: String): PayoutStatus =
            entries.firstOrNull { it.name == raw } ?: AWAITING_BACKEND
    }
}

enum class SupportedCurrency(val code: String, val symbol: String) {
    USD("USD", "$"),
    EUR("EUR", "€"),
    GBP("GBP", "£"),
    CAD("CAD", "C$");

    companion object {
        fun fromRaw(raw: String): SupportedCurrency =
            entries.firstOrNull { it.code == raw || it.name == raw } ?: USD
    }
}

@Keep
@IgnoreExtraProperties
data class UserProfile(
    @DocumentId val id: String = "",
    val userId: String = "",
    val displayName: String = "",
    val email: String = "",
    val paypalEmail: String = "",
    val payoutCurrency: String = "USD",
    val payoutBackendUrl: String = "",
    val availableCents: Long = 0L,
    val approvedCents: Long = 0L,
    @ServerTimestamp val createdAt: Timestamp? = null,
    @ServerTimestamp val updatedAt: Timestamp? = null,
)

@Keep
@IgnoreExtraProperties
data class TaskSubmission(
    @DocumentId val id: String = "",
    val userId: String = "",
    val taskId: String = "",
    val taskTitle: String = "",
    val category: String = "SURVEY",
    val rewardCents: Long = 0L,
    val summaryNote: String = "",
    val qualityScore: Long = 0L,
    val status: String = "PENDING_REVIEW",
    @ServerTimestamp val createdAt: Timestamp? = null,
    @ServerTimestamp val updatedAt: Timestamp? = null,
)

@Keep
@IgnoreExtraProperties
data class PayoutRequest(
    @DocumentId val id: String = "",
    val userId: String = "",
    val paypalEmail: String = "",
    val amountCents: Long = 0L,
    val currency: String = "USD",
    val note: String = "",
    val sourceMode: String = "PENDING_QUEUE",
    val status: String = "AWAITING_BACKEND",
    val batchReference: String = "",
    @ServerTimestamp val createdAt: Timestamp? = null,
    @ServerTimestamp val updatedAt: Timestamp? = null,
)

enum class AdWatchStatus(val label: String) {
    PENDING_SSV("Pending SSV"),
    VERIFIED("Verified"),
    REJECTED("Rejected");

    companion object {
        fun fromRaw(raw: String): AdWatchStatus =
            entries.firstOrNull { it.name == raw } ?: PENDING_SSV
    }
}

@Keep
@IgnoreExtraProperties
data class AdWatchEvent(
    @DocumentId val id: String = "",
    val userId: String = "",
    val adUnitType: String = "REWARDED_VIDEO",
    val adNetwork: String = "ADMOB",
    val adMode: String = "TEST",
    val rewardCents: Long = 0L,
    val durationSeconds: Long = 0L,
    val rewardLabel: String = "",
    val status: String = "PENDING_SSV",
    @ServerTimestamp val createdAt: Timestamp? = null,
)

@Keep
@IgnoreExtraProperties
data class UsageSummary(
    @DocumentId val id: String = "",
    val userId: String = "",
    val guestDeviceId: String = "",
    val totalSessions: Long = 0L,
    val totalUsageSeconds: Long = 0L,
    val totalAdsWatched: Long = 0L,
    val totalAdSeconds: Long = 0L,
    val totalTasksSubmitted: Long = 0L,
    val dailyAdsWatched: Long = 0L,
    val streakDays: Long = 1L,
    val lastActiveDate: String = "",
    @ServerTimestamp val updatedAt: Timestamp? = null,
)

data class EarningsSummary(
    val availableCents: Long = 0L,
    val approvedCents: Long = 0L,
    val pendingReviewCents: Long = 0L,
    val pendingAdCents: Long = 0L,
    val queuedPayoutCents: Long = 0L,
    val pendingTaskCount: Int = 0,
    val totalTaskCount: Int = 0,
    val totalAdsWatched: Long = 0L,
    val dailyAdsWatched: Long = 0L,
    val totalUsageSeconds: Long = 0L,
    val totalSessions: Long = 0L,
    val streakDays: Long = 1L,
) {
    val minimumPayoutCents: Long = 500L
    val combinedPendingCents: Long
        get() = pendingReviewCents + pendingAdCents
    val progressTowardMin: Float
        get() = ((availableCents + combinedPendingCents).toFloat() / minimumPayoutCents.toFloat())
            .coerceIn(0f, 1f)
    val remainingForMinCents: Long
        get() = (minimumPayoutCents - (availableCents + combinedPendingCents)).coerceAtLeast(0L)
}

data class TaskQuestion(
    val prompt: String,
    val options: List<String>,
)

data class MicroTaskTemplate(
    val id: String,
    val title: String,
    val sponsorName: String,
    val description: String,
    val category: TaskCategory,
    val rewardCents: Long,
    val estimatedMinutes: Int,
    val verificationNote: String,
    val questions: List<TaskQuestion>,
    val proofPrompt: String,
)

fun formatCents(cents: Long, currencyCode: String = "USD"): String {
    val symbol = SupportedCurrency.fromRaw(currencyCode).symbol
    val absolute = kotlin.math.abs(cents)
    val dollars = absolute / 100
    val remainder = absolute % 100
    val prefix = if (cents < 0) "-$symbol" else symbol
    return String.format(Locale.US, "%s%d.%02d", prefix, dollars, remainder)
}

object TaskCatalog {
    val allTasks: List<MicroTaskTemplate> = listOf(
        MicroTaskTemplate(
            id = "survey_checkout_ux",
            title = "Checkout Flow Usability Check",
            sponsorName = "Northstar Retail Labs",
            description = "Evaluate clarity of shipping fees, guest checkout, and payment confirmation in a mobile cart flow.",
            category = TaskCategory.SURVEY,
            rewardCents = 125L,
            estimatedMinutes = 3,
            verificationNote = "Reviewed against completeness & response consistency.",
            questions = listOf(
                TaskQuestion(
                    prompt = "Which checkout step most often causes cart abandonment on mobile?",
                    options = listOf("Forced account creation", "Unexpected shipping fee", "Slow payment redirect", "Unclear return policy"),
                ),
                TaskQuestion(
                    prompt = "How should total fees be displayed before tapping Pay?",
                    options = listOf("Inline itemized receipt", "Expandable summary bar", "Single bold total", "Email preview only"),
                ),
            ),
            proofPrompt = "Write one concise suggestion to make mobile checkout feel more trustworthy.",
        ),
        MicroTaskTemplate(
            id = "data_tag_receipts",
            title = "Classify Merchant Categories",
            sponsorName = "LedgerSort Research",
            description = "Label sample merchant descriptions accurately to improve automated expense categorization models.",
            category = TaskCategory.DATA_TAG,
            rewardCents = 90L,
            estimatedMinutes = 2,
            verificationNote = "Checked against consensus benchmark labels.",
            questions = listOf(
                TaskQuestion(
                    prompt = "Label: 'CLOUDHOST PRO *ANNUAL' belongs to which expense category?",
                    options = listOf("Software & Hosting", "Travel & Transit", "Office Supplies", "Food & Dining"),
                ),
                TaskQuestion(
                    prompt = "Label: 'METRO RAIL PASS 30-DAY' belongs to which category?",
                    options = listOf("Travel & Transit", "Utilities", "Entertainment", "Retail"),
                ),
            ),
            proofPrompt = "Briefly explain how you distinguish recurring SaaS charges from one-time retail purchases.",
        ),
        MicroTaskTemplate(
            id = "copy_check_onboarding",
            title = "Proofread Welcome Microcopy",
            sponsorName = "BrightLine Studio",
            description = "Spot tone mismatches, unclear action verbs, and accessibility phrasing issues in onboarding cards.",
            category = TaskCategory.COPY_CHECK,
            rewardCents = 110L,
            estimatedMinutes = 3,
            verificationNote = "Editorial team verifies clarity and brevity.",
            questions = listOf(
                TaskQuestion(
                    prompt = "Which CTA label is clearest for a payout destination form?",
                    options = listOf("Save PayPal email", "Submit now!", "Do it", "Click here"),
                ),
                TaskQuestion(
                    prompt = "Which error message helps a user recover fastest?",
                    options = listOf("Enter a valid email like name@example.com", "Error 422", "Invalid input!", "Try again later"),
                ),
            ),
            proofPrompt = "Rewrite: 'Your request failed because something went wrong.' into a helpful one-line message.",
        ),
        MicroTaskTemplate(
            id = "app_qa_dark_mode",
            title = "Accessibility Contrast Audit",
            sponsorName = "Kestrel QA Collective",
            description = "Review mobile UI contrast, touch target sizing, and screen-reader labels for dark-mode readiness.",
            category = TaskCategory.APP_QA,
            rewardCents = 175L,
            estimatedMinutes = 4,
            verificationNote = "QA lead checks WCAG alignment notes.",
            questions = listOf(
                TaskQuestion(
                    prompt = "What is the minimum recommended Android interactive touch target size?",
                    options = listOf("48dp x 48dp", "32dp x 32dp", "24dp x 24dp", "16dp x 16dp"),
                ),
                TaskQuestion(
                    prompt = "Which combination has stronger dark-mode readability?",
                    options = listOf("Off-white ink on deep slate", "Pure gray on dark gray", "Neon blue on black", "Light green on yellow"),
                ),
            ),
            proofPrompt = "Describe one mobile screen accessibility issue you notice most often and how to fix it.",
        ),
        MicroTaskTemplate(
            id = "survey_notification_prefs",
            title = "Notification Timing Pulse",
            sponsorName = "Harbor Signal",
            description = "Share preferences on payout alerts, daily task reminders, and quiet-hour controls.",
            category = TaskCategory.SURVEY,
            rewardCents = 75L,
            estimatedMinutes = 2,
            verificationNote = "Auto-checked for non-duplicate reasoning.",
            questions = listOf(
                TaskQuestion(
                    prompt = "Which alert warrants an immediate push notification?",
                    options = listOf("Payout status updated", "Weekly blog post", "Marketing badge", "New font theme"),
                ),
                TaskQuestion(
                    prompt = "How often do you prefer available task digest alerts?",
                    options = listOf("Once daily", "Hourly", "Only on Mondays", "Never"),
                ),
            ),
            proofPrompt = "Add a quick note on what makes a financial status alert feel reassuring.",
        ),
        MicroTaskTemplate(
            id = "data_tag_sentiment",
            title = "Product Review Tone Tagging",
            sponsorName = "Cairn Analytics",
            description = "Identify sentiment polarity and main feature topic from anonymized customer support excerpts.",
            category = TaskCategory.DATA_TAG,
            rewardCents = 150L,
            estimatedMinutes = 3,
            verificationNote = "Verified against QA holdout sample.",
            questions = listOf(
                TaskQuestion(
                    prompt = "Tone of: 'Exports work quickly, though CSV headers need clearer names.'",
                    options = listOf("Mixed constructive", "Strictly negative", "Spam", "Off-topic"),
                ),
                TaskQuestion(
                    prompt = "Primary topic of the excerpt above:",
                    options = listOf("Export formatting", "Pricing", "Login speed", "Customer billing"),
                ),
            ),
            proofPrompt = "Summarize why separating praise from actionable friction helps product teams.",
        ),
    )
}
