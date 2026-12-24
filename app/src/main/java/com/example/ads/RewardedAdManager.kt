package com.example.ads

import android.app.Activity
import android.content.Context
import android.content.ContextWrapper
import android.util.Log
import com.example.BuildConfig
import com.google.android.gms.ads.AdError
import com.google.android.gms.ads.AdRequest
import com.google.android.gms.ads.FullScreenContentCallback
import com.google.android.gms.ads.LoadAdError
import com.google.android.gms.ads.MobileAds
import com.google.android.gms.ads.rewarded.RewardedAd
import com.google.android.gms.ads.rewarded.RewardedAdLoadCallback
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

sealed interface RewardedAdState {
    data object Idle : RewardedAdState
    data object Loading : RewardedAdState
    data object Ready : RewardedAdState
    data object Showing : RewardedAdState
    data class Error(val code: Int, val message: String) : RewardedAdState
}

/**
 * Wraps Google Mobile Ads (AdMob) RewardedAd loading and playback.
 * Uses BuildConfig.ADMOB_REWARDED_UNIT_ID sourced from .env / AI Studio Secrets.
 * Detects Google's official sample test unit ID automatically so UI discloses TEST vs LIVE mode.
 */
class RewardedAdManager(context: Context) {

    private val appContext = context.applicationContext
    private var rewardedAd: RewardedAd? = null
    private var adShownAtMillis: Long = 0L

    private val _state = MutableStateFlow<RewardedAdState>(RewardedAdState.Idle)
    val state: StateFlow<RewardedAdState> = _state.asStateFlow()

    val adUnitId: String
        get() = BuildConfig.ADMOB_REWARDED_UNIT_ID.ifBlank { TEST_REWARDED_UNIT_ID }

    val adMode: String
        get() = if (adUnitId.startsWith(GOOGLE_TEST_PUBLISHER_PREFIX)) "TEST" else "LIVE"

    fun initialize() {
        try {
            MobileAds.initialize(appContext) {
                loadAd()
            }
        } catch (e: Exception) {
            Log.w(TAG, "MobileAds initialize failed", e)
            _state.value = RewardedAdState.Error(-1, e.localizedMessage ?: "Ad SDK failed to initialize")
        }
    }

    fun loadAd() {
        if (_state.value is RewardedAdState.Loading || _state.value is RewardedAdState.Showing) return
        _state.value = RewardedAdState.Loading

        try {
            val request = AdRequest.Builder().build()
            RewardedAd.load(
                appContext,
                adUnitId,
                request,
                object : RewardedAdLoadCallback() {
                    override fun onAdLoaded(ad: RewardedAd) {
                        rewardedAd = ad
                        _state.value = RewardedAdState.Ready
                    }

                    override fun onAdFailedToLoad(loadAdError: LoadAdError) {
                        rewardedAd = null
                        Log.w(TAG, "Rewarded ad load failed (${loadAdError.code}): ${loadAdError.message}")
                        _state.value = RewardedAdState.Error(
                            code = loadAdError.code,
                            message = loadAdError.message.ifBlank { "No ad available right now. Check connection and retry." },
                        )
                    }
                },
            )
        } catch (e: Exception) {
            Log.w(TAG, "Unexpected ad load failure", e)
            _state.value = RewardedAdState.Error(-1, e.localizedMessage ?: "Unable to request ad")
        }
    }

    fun showAd(
        context: Context,
        onRewardEarned: (durationSeconds: Long, rewardLabel: String, adMode: String) -> Unit,
        onError: (String) -> Unit,
    ) {
        val ad = rewardedAd ?: run {
            onError("Ad is not ready yet. Tap Retry to load a rewarded ad.")
            loadAd()
            return
        }
        val activity = context.findActivity() ?: run {
            onError("Unable to open ad without an active screen.")
            return
        }

        adShownAtMillis = System.currentTimeMillis()
        _state.value = RewardedAdState.Showing

        ad.fullScreenContentCallback = object : FullScreenContentCallback() {
            override fun onAdDismissedFullScreenContent() {
                rewardedAd = null
                _state.value = RewardedAdState.Idle
                loadAd()
            }

            override fun onAdFailedToShowFullScreenContent(adError: AdError) {
                rewardedAd = null
                _state.value = RewardedAdState.Error(adError.code, adError.message)
                onError(adError.message.ifBlank { "Ad failed to display." })
                loadAd()
            }
        }

        ad.show(activity) { rewardItem ->
            val elapsedSec = ((System.currentTimeMillis() - adShownAtMillis) / 1000L).coerceIn(1L, 300L)
            val label = "${rewardItem.amount} ${rewardItem.type}".trim().take(40).ifBlank { "Rewarded video" }
            onRewardEarned(elapsedSec, label, adMode)
        }
    }

    private tailrec fun Context?.findActivity(): Activity? = when (this) {
        is Activity -> this
        is ContextWrapper -> baseContext.findActivity()
        else -> null
    }

    companion object {
        private const val TAG = "RewardedAdManager"
        private const val GOOGLE_TEST_PUBLISHER_PREFIX = "ca-app-pub-3940256099942544/"
        const val TEST_REWARDED_UNIT_ID = "ca-app-pub-3940256099942544/5224354917"
        const val ESTIMATED_AD_REWARD_CENTS = 15L
        const val DAILY_AD_CAP = 20L
    }
}
