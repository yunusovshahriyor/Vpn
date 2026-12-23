package tj.sipar.vpn.api

import android.annotation.SuppressLint
import android.content.Context
import android.provider.Settings
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.withContext
import tj.sipar.vpn.BuildConfig
import java.util.UUID

private val Context.accountStore by preferencesDataStore(name = "account")

/** Talks to the backend and caches the account so the app starts instantly and offline. */
class AccountRepository(private val context: Context) {
    private object Keys {
        val token = stringPreferencesKey("token")
        val device = stringPreferencesKey("device_id")
        val cached = stringPreferencesKey("account_json")
    }

    val enabled: Boolean get() = BuildConfig.API_URL.isNotBlank()

    private val api by lazy { ApiClient(BuildConfig.API_URL, BuildConfig.API_PIN) }

    val account: Flow<Account?> = context.accountStore.data.map { p ->
        p[Keys.cached]?.let { runCatching { Account.fromJson(it) }.getOrNull() }
    }

    /** ANDROID_ID survives reinstalls, so a reinstalled phone keeps its premium. */
    @SuppressLint("HardwareIds")
    private suspend fun deviceId(): String {
        context.accountStore.data.first()[Keys.device]?.let { return it }
        val androidId = Settings.Secure.getString(context.contentResolver, Settings.Secure.ANDROID_ID)
        val id = if (!androidId.isNullOrBlank() && androidId != "9774d56d682e549c") "a-$androidId"
        else "r-" + UUID.randomUUID().toString()
        context.accountStore.edit { it[Keys.device] = id }
        return id
    }

    private suspend fun token(forceNew: Boolean = false): String {
        if (!forceNew) context.accountStore.data.first()[Keys.token]?.let { return it }
        val t = api.register(deviceId())
        context.accountStore.edit { it[Keys.token] = t }
        return t
    }

    private suspend fun <T> withToken(call: (String) -> T): T = withContext(Dispatchers.IO) {
        try {
            call(token())
        } catch (e: ApiException) {
            if (e.status != 401) throw e
            call(token(forceNew = true)) // token lost or revoked: register again
        }
    }

    private suspend fun save(a: Account) {
        context.accountStore.edit { it[Keys.cached] = a.toJson() }
        // Reminders follow the end date: set again on every refresh, so buying more time moves them.
        tj.sipar.vpn.notify.PremiumReminder.rememberTrial(context, a)
        tj.sipar.vpn.notify.PremiumReminder.schedule(context, a)
        tj.sipar.vpn.notify.NewsCheck.ensureScheduled(context)
    }

    suspend fun refresh(): Account = withToken { api.account(it) }.also { save(it) }

    suspend fun redeem(code: String): Account = withToken { api.redeem(it, code) }.also { save(it) }

    suspend fun signInWithGoogle(idToken: String): Account {
        val newToken = withToken { api.google(it, idToken) }
        if (newToken != null) context.accountStore.edit { it[Keys.token] = newToken }
        return refresh()
    }
}
