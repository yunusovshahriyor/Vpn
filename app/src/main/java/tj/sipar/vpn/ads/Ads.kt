package tj.sipar.vpn.ads

import android.content.Context
import android.util.Log
import android.view.View
import androidx.activity.ComponentActivity
import androidx.compose.foundation.layout.BoxWithConstraints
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

    /**
     * Interstitial on a cold start. Shown at most once per launch, and only if it loads within
     * [LOAD_TIMEOUT_MS]: an ad popping up later, in the middle of using the app, is worse than none.
     * Premium users, the trial and the very first start (no account yet) get none.
     */
    fun interstitialOnLaunch(activity: ComponentActivity) {
        val unit = BuildConfig.YANDEX_INTERSTITIAL
        if (unit.isBlank()) return
        activity.lifecycleScope.launch {
            val account = AccountRepository(activity).account.first()
            if (account == null || account.isPremium) return@launch
            val ad = withTimeoutOrNull(LOAD_TIMEOUT_MS) {
                init(activity)
                loadInterstitial(activity, unit)
            } ?: return@launch
            if (!activity.lifecycle.currentState.isAtLeast(Lifecycle.State.RESUMED)) return@launch
            ad.setAdEventListener(object : InterstitialAdEventListener {
                override fun onAdShown() {}
                override fun onAdFailedToShow(adError: AdError) { Log.w(TAG, "interstitial: ${adError.description}") }
                override fun onAdDismissed() {}
                override fun onAdClicked() {}
                override fun onAdImpression(impressionData: ImpressionData?) {}
            })
            ad.show(activity)
        }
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

    /** Inline banner as wide as its slot, at most [maxHeightDp] tall. Takes no room until an ad loads. */
    @Composable
    fun Banner(maxHeightDp: Int, modifier: Modifier = Modifier) {
        if (!bannerEnabled) return
        val context = LocalContext.current
        BoxWithConstraints(modifier.fillMaxWidth()) {
            val widthDp = maxWidth.value.toInt()
            val view = remember(widthDp) {
                BannerAdView(context).apply {
                    setAdSize(BannerAdSize.inline(context, widthDp, maxHeightDp))
                    visibility = View.GONE
                    setBannerAdEventListener(object : BannerAdEventListener {
                        override fun onAdLoaded() { visibility = View.VISIBLE }
                        override fun onAdFailedToLoad(error: AdRequestError) {
                            Log.w(TAG, "banner: ${error.code} ${error.description}")
                            visibility = View.GONE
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
