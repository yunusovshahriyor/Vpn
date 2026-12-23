package tj.sipar.vpn.ads

import android.content.Context
import android.util.Log
import android.view.View
import androidx.activity.ComponentActivity
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.draw.clip
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.unit.dp
import tj.sipar.vpn.R
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.viewinterop.AndroidView
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.lifecycleScope
import com.yandex.mobile.ads.banner.BannerAdEventListener
import com.yandex.mobile.ads.banner.BannerAdSize
import com.yandex.mobile.ads.banner.BannerAdView
import com.yandex.mobile.ads.common.AdError
import com.yandex.mobile.ads.common.AdRequest
import com.yandex.mobile.ads.common.AdRequestError
import com.yandex.mobile.ads.common.ImpressionData
import com.yandex.mobile.ads.common.YandexAds
import com.yandex.mobile.ads.interstitial.InterstitialAd
import com.yandex.mobile.ads.interstitial.InterstitialAdEventListener
import com.yandex.mobile.ads.interstitial.InterstitialAdLoadResult
import com.yandex.mobile.ads.interstitial.InterstitialAdLoader
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.withTimeoutOrNull
import tj.sipar.vpn.BuildConfig
import tj.sipar.vpn.api.AccountRepository
import kotlin.coroutines.resume

/**
 * Yandex ads for free users: a full-screen interstitial when the app is opened and a
 * banner on the home screen. Ad unit IDs come from the build (sipar.yandexInterstitial,
 * sipar.yandexBanner); without them there are no ads.
 */
object Ads {
    private const val TAG = "Ads"
    private const val LOAD_TIMEOUT_MS = 6_000L
    /** The user is waiting on a button: give the rewarded ad a little longer. */
    private const val REWARDED_TIMEOUT_MS = 10_000L

    private val initLock = Mutex()
    private var initialized = false

    private suspend fun init(context: Context) = initLock.withLock {
        if (initialized) return@withLock
        YandexAds.setLocationTracking(false)
        suspendCancellableCoroutine { cont ->
            YandexAds.initialize(context.applicationContext) { if (cont.isActive) cont.resume(Unit) }
        }
        initialized = true
    }

    /** At most one interstitial in this long, counted from the last one shown. */
    private const val MIN_GAP_MS = 5 * 60 * 1000L
    private var entryPending = true      // the process just started: that is an entry too
    private var loading = false
    private var lastShownAt = 0L         // SystemClock.elapsedRealtime()

    /** The app went to the background (not a rotation or language change). Call from onStop. */
    fun onAppLeft(activity: ComponentActivity) {
        // An ad of ours covering the app is not the user leaving it.
        if (!activity.isChangingConfigurations && !adShowing) entryPending = true
    }

    /** One of our full-screen ads is up (it stops the activity underneath). */
    private var adShowing = false

    val rewardedEnabled: Boolean get() = BuildConfig.YANDEX_REWARDED.isNotBlank()

    enum class RewardResult { REWARDED, NOT_REWARDED, UNAVAILABLE }

    /**
     * Rewarded ad, started by the user ("+1 hour for an ad"). Returns once it is closed;
     * [RewardResult.REWARDED] only when Yandex reports the reward (the ad was watched through).
     */
    suspend fun showRewarded(activity: ComponentActivity): RewardResult {
        val unit = BuildConfig.YANDEX_REWARDED
        if (unit.isBlank()) return RewardResult.UNAVAILABLE
        val ad = withTimeoutOrNull(REWARDED_TIMEOUT_MS) {
            init(activity)
            val request = AdRequest.Builder(unit).build()
            when (val r = com.yandex.mobile.ads.rewarded.RewardedAdLoader(activity.applicationContext).loadAd(request)) {
                is com.yandex.mobile.ads.rewarded.RewardedAdLoadResult.Success -> r.ad
                is com.yandex.mobile.ads.rewarded.RewardedAdLoadResult.Failure -> {
                    Log.w(TAG, "rewarded: ${r.error.code} ${r.error.description}"); null
                }
                else -> null
            }
        } ?: return RewardResult.UNAVAILABLE
        if (!activity.lifecycle.currentState.isAtLeast(Lifecycle.State.RESUMED)) return RewardResult.UNAVAILABLE
        return kotlinx.coroutines.suspendCancellableCoroutine { cont ->
            var rewarded = false
            fun finish(r: RewardResult) {
                adShowing = false
                if (cont.isActive) cont.resumeWith(Result.success(r))
            }
            ad.setAdEventListener(object : com.yandex.mobile.ads.rewarded.RewardedAdEventListener {
                override fun onAdShown() {}
                override fun onAdFailedToShow(adError: AdError) {
                    Log.w(TAG, "rewarded: ${adError.description}")
                    finish(RewardResult.UNAVAILABLE)
                }
                override fun onAdDismissed() { finish(if (rewarded) RewardResult.REWARDED else RewardResult.NOT_REWARDED) }
                override fun onAdClicked() {}
                override fun onAdImpression(impressionData: ImpressionData?) {}
                override fun onRewarded(reward: com.yandex.mobile.ads.rewarded.Reward) { rewarded = true }
            })
            adShowing = true
            ad.show(activity)
        }
    }

    /**
     * Interstitial each time the user comes into the app (call from onStart), at most once per
     * [MIN_GAP_MS], and only if it loads within [LOAD_TIMEOUT_MS]: an ad popping up later, in the
     * middle of using the app, is worse than none. Premium users, the trial and the very first
     * start (no account yet) get none.
     */
    fun onAppEntry(activity: ComponentActivity) {
        val unit = BuildConfig.YANDEX_INTERSTITIAL
        if (unit.isBlank() || !entryPending || loading) return
        entryPending = false
        if (lastShownAt != 0L && android.os.SystemClock.elapsedRealtime() - lastShownAt < MIN_GAP_MS) return
        loading = true
        activity.lifecycleScope.launch {
            try { showInterstitial(activity, unit) } finally { loading = false }
        }
    }

    private suspend fun showInterstitial(activity: ComponentActivity, unit: String) {
        val account = AccountRepository(activity).account.first()
        if (account == null || account.isPremium) return
        val ad = withTimeoutOrNull(LOAD_TIMEOUT_MS) {
            init(activity)
            loadInterstitial(activity, unit)
        } ?: return
        if (!activity.lifecycle.currentState.isAtLeast(Lifecycle.State.RESUMED)) return
        ad.setAdEventListener(object : InterstitialAdEventListener {
            override fun onAdShown() { lastShownAt = android.os.SystemClock.elapsedRealtime() }
            override fun onAdFailedToShow(adError: AdError) {
                adShowing = false
                Log.w(TAG, "interstitial: ${adError.description}")
            }
            override fun onAdDismissed() { adShowing = false }
            override fun onAdClicked() {}
            override fun onAdImpression(impressionData: ImpressionData?) {}
        })
        adShowing = true
        ad.show(activity)
    }

    private suspend fun loadInterstitial(context: Context, unit: String): InterstitialAd? {
        val request = AdRequest.Builder(unit).build()
        return when (val r = InterstitialAdLoader(context.applicationContext).loadAd(request)) {
            is InterstitialAdLoadResult.Success -> r.ad
            is InterstitialAdLoadResult.Failure -> { Log.w(TAG, "interstitial: ${r.error.code} ${r.error.description}"); null }
            else -> null
        }
    }

    val bannerEnabled: Boolean get() = BuildConfig.YANDEX_BANNER.isNotBlank()

    /**
     * Inline banner as wide as its slot, at most [maxHeightDp] tall. Takes no room until an ad
     * loads; then [onClose] (if given) gets an X above it.
     */
    @Composable
    fun Banner(maxHeightDp: Int, modifier: Modifier = Modifier, onClose: (() -> Unit)? = null) {
        if (!bannerEnabled) return
        val context = LocalContext.current
        var loaded by remember { mutableStateOf(false) }
        BannerFrame(showClose = loaded, onClose = onClose, modifier = modifier) {
        BoxWithConstraints(Modifier.fillMaxWidth()) {
            val widthDp = maxWidth.value.toInt()
            val view = remember(widthDp) {
                BannerAdView(context).apply {
                    setAdSize(BannerAdSize.inline(context, widthDp, maxHeightDp))
                    visibility = View.GONE
                    setBannerAdEventListener(object : BannerAdEventListener {
                        override fun onAdLoaded() { visibility = View.VISIBLE; loaded = true }
                        override fun onAdFailedToLoad(error: AdRequestError) {
                            Log.w(TAG, "banner: ${error.code} ${error.description}")
                            visibility = View.GONE; loaded = false
                        }
                        override fun onAdClicked() {}
                        override fun onImpression(impressionData: ImpressionData?) {}
                    })
                }
            }
            LaunchedEffect(view) {
                init(context)
                view.loadAd(AdRequest.Builder(BuildConfig.YANDEX_BANNER).build())
            }
            DisposableEffect(view) { onDispose { view.destroy() } }
            AndroidView(factory = { view }, modifier = Modifier.fillMaxWidth())
        }
        }
    }

    /**
     * The X sits above the ad, never on it: ad networks forbid covering an ad with the
     * app's own controls (it causes accidental clicks).
     */
    @Composable
    fun BannerFrame(
        showClose: Boolean,
        onClose: (() -> Unit)?,
        modifier: Modifier = Modifier,
        content: @Composable () -> Unit,
    ) {
        Column(modifier.fillMaxWidth()) {
            if (showClose && onClose != null) {
                Box(
                    Modifier.align(Alignment.End).padding(bottom = 4.dp).size(28.dp).clip(CircleShape)
                        .background(MaterialTheme.colorScheme.surfaceContainerHigh)
                        .clickable(onClickLabel = stringResource(R.string.remove_ads), role = Role.Button, onClick = onClose),
                    contentAlignment = Alignment.Center,
                ) {
                    Icon(
                        Icons.Rounded.Close, stringResource(R.string.remove_ads),
                        tint = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.size(18.dp),
                    )
                }
            }
            content()
        }
    }
}
