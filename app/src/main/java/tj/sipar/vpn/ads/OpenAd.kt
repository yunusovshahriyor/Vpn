package tj.sipar.vpn.ads

import android.util.Log
import androidx.activity.ComponentActivity
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.lifecycleScope
import com.yandex.mobile.ads.appopenad.AppOpenAd
import com.yandex.mobile.ads.appopenad.AppOpenAdEventListener
import com.yandex.mobile.ads.appopenad.AppOpenAdLoadResult
import com.yandex.mobile.ads.appopenad.AppOpenAdLoader
import com.yandex.mobile.ads.common.AdError
import com.yandex.mobile.ads.common.AdRequest
import com.yandex.mobile.ads.common.ImpressionData
import com.yandex.mobile.ads.common.YandexAds
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.withTimeoutOrNull
import tj.sipar.vpn.BuildConfig
import tj.sipar.vpn.api.AccountRepository
import kotlin.coroutines.resume

/**
 * Full-screen Yandex ad when the app is opened, for free users only.
 *
 * Shown at most once per launch, and only if it loads within [LOAD_TIMEOUT_MS]:
 * an ad popping up later, in the middle of using the app, would be worse than none.
 * Premium users, the trial and the very first start (no account yet) get no ad.
 */
object OpenAd {
    private const val TAG = "OpenAd"
    private const val LOAD_TIMEOUT_MS = 6_000L

    val enabled: Boolean get() = BuildConfig.YANDEX_AD_UNIT.isNotBlank()

    private var initialized = false

    fun showOnLaunch(activity: ComponentActivity) {
        if (!enabled) return
        activity.lifecycleScope.launch {
            val account = AccountRepository(activity).account.first()
            if (account == null || account.isPremium) return@launch
            val ad = withTimeoutOrNull(LOAD_TIMEOUT_MS) {
                init(activity)
                load(activity)
            } ?: return@launch
            if (!activity.lifecycle.currentState.isAtLeast(Lifecycle.State.RESUMED)) return@launch
            ad.setAdEventListener(object : AppOpenAdEventListener {
                override fun onAdShown() {}
                override fun onAdFailedToShow(adError: AdError) { Log.w(TAG, "show failed: ${adError.description}") }
                override fun onAdDismissed() {}
                override fun onAdClicked() {}
                override fun onAdImpression(impressionData: ImpressionData?) {}
            })
            ad.show(activity)
        }
    }

    private suspend fun init(activity: ComponentActivity) {
        if (initialized) return
        YandexAds.setLocationTracking(false)
        suspendCancellableCoroutine { cont ->
            YandexAds.initialize(activity.applicationContext) { if (cont.isActive) cont.resume(Unit) }
        }
        initialized = true
    }

    private suspend fun load(activity: ComponentActivity): AppOpenAd? {
        val request = AdRequest.Builder(BuildConfig.YANDEX_AD_UNIT).build()
        return when (val r = AppOpenAdLoader(activity.applicationContext).loadAd(request)) {
            is AppOpenAdLoadResult.Success -> r.ad
            is AppOpenAdLoadResult.Failure -> { Log.w(TAG, "load failed: ${r.error.code} ${r.error.description}"); null }
            else -> null
        }
    }
}
