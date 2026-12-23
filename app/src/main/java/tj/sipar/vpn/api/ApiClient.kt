package tj.sipar.vpn.api

import org.json.JSONObject
import java.net.HttpURLConnection
import java.net.URL
import java.security.MessageDigest
import java.security.SecureRandom
import java.security.cert.CertificateException
import java.security.cert.X509Certificate
import javax.net.ssl.HttpsURLConnection
import javax.net.ssl.SSLContext
import javax.net.ssl.SSLSocketFactory
import javax.net.ssl.X509TrustManager

data class RemoteServer(
    val id: String,          // "3" = node 3 direct, "3-r1" = node 3 through relay 1
    val name: String,
    val country: String,
    val tier: String,
    val locked: Boolean,
    val link: String?,
)

/** A message from the admin panel; the button is optional (both text and link, or neither). */
data class Announcement(
    val id: Long, val title: String, val body: String, val buttonText: String, val buttonUrl: String,
    /** Also sent to the phone's notifications (checked every few hours). */
    val push: Boolean = false,
)

/** The newest app version; versions below [minCode] must update. */
data class AppUpdate(val code: Int, val name: String, val url: String, val notes: String, val minCode: Int) {
    fun isNewerThan(current: Int) = code > current
    fun isRequiredFor(current: Int) = current < minCode
}

/** A Premium plan: [discount] in % against the shortest plan, [best] = the biggest saving. */
data class Plan(
    val days: Int, val price: Long, val perMonth: Long, val discount: Int, val best: Boolean,
    /** Price in Telegram Stars when bought through the bot. */
    val stars: Int = 0,
)

/** This user's invite code; [canEnter]: they may still enter a friend's code themselves. */
data class Referral(
    val code: String,
    val invited: Int,
    val days: Int,
    val canEnter: Boolean,
    val shareUrl: String,
)

data class Account(
    val userId: Long,
    val plan: String,
    val premiumUntil: Long,
    val servers: List<RemoteServer>,
    val buyUrl: String,
    val supportUrl: String,
    /** Premium comes only from the welcome trial a new phone gets. */
    val trial: Boolean = false,
    /** Google account the user signed in with, "" if none. */
    val email: String = "",
    /** The backend accepts Google sign-in. */
    val googleEnabled: Boolean = false,
    /** Premium plans set in the admin panel, shortest first; empty = just the buy button. */
    val plans: List<Plan> = emptyList(),
    val currency: String = "₽",
    /** Messages from the admin panel for this user, newest first. */
    val announcements: List<Announcement> = emptyList(),
    /** Latest app version announced in the admin panel; null = none. */
    val update: AppUpdate? = null,
    /** Invite a friend; null when the backend has invites off. */
    val referral: Referral? = null,
    /** Only on a /v1/redeem answer: a friend's code was accepted, worth this many days. Not stored. */
    val redeemedReferralDays: Int = 0,
    /** [buyUrl] is the Stars bot: payment is automatic, the app adds the chosen plan to the link. */
    val buyBot: Boolean = false,
) {
    val isPremium: Boolean get() = plan == "premium"

    fun toJson(): String = JSONObject()
        .put("user_id", userId).put("plan", plan).put("premium_until", premiumUntil)
        .put("buy_url", buyUrl).put("buy_bot", buyBot).put("support_url", supportUrl).put("trial", trial)
        .put("email", email).put("google_enabled", googleEnabled)
        .put("currency", currency)
        .put("announcements", org.json.JSONArray(announcements.map {
            JSONObject().put("id", it.id).put("title", it.title).put("body", it.body)
                .put("button_text", it.buttonText).put("button_url", it.buttonUrl).put("push", it.push)
        }))
        .put("update", update?.let {
            JSONObject().put("code", it.code).put("name", it.name).put("url", it.url)
                .put("notes", it.notes).put("min_code", it.minCode)
        } ?: JSONObject.NULL)
        .put("plans", org.json.JSONArray(plans.map {
            JSONObject().put("days", it.days).put("price", it.price).put("per_month", it.perMonth)
                .put("discount", it.discount).put("best", it.best).put("stars", it.stars)
        }))
        .put("referral", referral?.let {
            JSONObject().put("code", it.code).put("invited", it.invited).put("days", it.days)
                .put("can_enter", it.canEnter).put("share_url", it.shareUrl)
        } ?: JSONObject.NULL)
        .put("servers", org.json.JSONArray(servers.map {
            JSONObject().put("id", it.id).put("name", it.name).put("country", it.country)
                .put("tier", it.tier).put("locked", it.locked).put("link", it.link ?: JSONObject.NULL)
        }))
        .toString()

    companion object {
        fun fromJson(json: String): Account = parse(JSONObject(json))

        fun parse(o: JSONObject): Account {
            val arr = o.optJSONArray("servers") ?: org.json.JSONArray()
            return Account(
                userId = o.optLong("user_id"),
                plan = o.optString("plan", "free"),
                premiumUntil = o.optLong("premium_until"),
                trial = o.optBoolean("trial"),
                email = o.optString("email"),
                googleEnabled = o.optBoolean("google_enabled"),
                plans = o.optJSONArray("plans")?.let { arr ->
                    (0 until arr.length()).map { i ->
                        val p = arr.getJSONObject(i)
                        Plan(p.optInt("days"), p.optLong("price"), p.optLong("per_month"), p.optInt("discount"), p.optBoolean("best"), p.optInt("stars"))
                    }.filter { it.days > 0 }
                }.orEmpty(),
                currency = o.optString("currency", "₽").ifBlank { "₽" },
                announcements = o.optJSONArray("announcements")?.let { arr ->
                    (0 until arr.length()).map { i ->
                        val a = arr.getJSONObject(i)
                        Announcement(a.optLong("id"), a.optString("title"), a.optString("body"), a.optString("button_text"), a.optString("button_url"), a.optBoolean("push"))
                    }.filter { it.id > 0 && it.title.isNotBlank() }
                }.orEmpty(),
                update = o.optJSONObject("update")?.let {
                    AppUpdate(it.optInt("code"), it.optString("name"), it.optString("url"), it.optString("notes"), it.optInt("min_code"))
                }?.takeIf { it.code > 0 && it.url.isNotBlank() },
                referral = o.optJSONObject("referral")?.let {
                    Referral(
                        code = it.optString("code"), invited = it.optInt("invited"), days = it.optInt("days"),
                        canEnter = it.optBoolean("can_enter"), shareUrl = it.optString("share_url"),
                    )
                }?.takeIf { it.code.isNotBlank() },
                redeemedReferralDays = o.optJSONObject("redeemed")
                    ?.takeIf { it.optString("kind") == "referral" }?.optInt("days") ?: 0,
                servers = (0 until arr.length()).map { i ->
                    val s = arr.getJSONObject(i)
                    RemoteServer(
                        id = s.get("id").toString(),
                        name = s.optString("name"),
                        country = s.optString("country"),
                        tier = s.optString("tier", "free"),
                        locked = s.optBoolean("locked"),
                        link = if (s.isNull("link")) null else s.optString("link"),
                    )
                },
                buyUrl = o.optString("buy_url"),
                supportUrl = o.optString("support_url"),
                buyBot = o.optBoolean("buy_bot"),
            )
        }
    }
}

class ApiException(val status: Int, message: String) : Exception(message)

/**
 * Minimal HTTPS client for the Sipar backend. When [pin] is set, only the
 * backend's own (self-signed) certificate is accepted: its SHA-256 must match.
 */
class ApiClient(private val baseUrl: String, private val pin: String) {

    private val pinnedFactory: SSLSocketFactory? by lazy {
        if (pin.isBlank()) return@lazy null
        val tm = object : X509TrustManager {
            override fun checkClientTrusted(chain: Array<out X509Certificate>?, authType: String?) =
                throw CertificateException("not a server")

            override fun checkServerTrusted(chain: Array<out X509Certificate>?, authType: String?) {
                val leaf = chain?.firstOrNull() ?: throw CertificateException("empty chain")
                val got = java.util.Base64.getEncoder()
                    .encodeToString(MessageDigest.getInstance("SHA-256").digest(leaf.encoded))
                if (got != pin) throw CertificateException("certificate pin mismatch")
            }

            override fun getAcceptedIssuers(): Array<X509Certificate> = emptyArray()
        }
        SSLContext.getInstance("TLS").apply { init(null, arrayOf(tm), SecureRandom()) }.socketFactory
    }

    fun register(deviceId: String): String =
        request("POST", "/v1/register", null, JSONObject().put("device_id", deviceId)).getString("token")

    fun account(token: String): Account = Account.parse(request("GET", "/v1/account", token, null))

    fun redeem(token: String, code: String): Account =
        Account.parse(request("POST", "/v1/redeem", token, JSONObject().put("code", code)))

    /** Returns a new token when this phone switched to the Google account's existing account. */
    fun google(token: String, idToken: String): String? {
        val o = request("POST", "/v1/google", token, JSONObject().put("id_token", idToken))
        return if (o.isNull("token")) null else o.getString("token")
    }

    private fun request(method: String, path: String, token: String?, body: JSONObject?): JSONObject {
        val conn = URL(baseUrl + path).openConnection() as HttpURLConnection
        if (conn is HttpsURLConnection) {
            pinnedFactory?.let { f ->
                conn.sslSocketFactory = f
                conn.hostnameVerifier = javax.net.ssl.HostnameVerifier { _, _ -> true } // pin is checked instead
            }
        }
        try {
            conn.requestMethod = method
            conn.connectTimeout = 15_000
            conn.readTimeout = 20_000
            conn.setRequestProperty("Accept", "application/json")
            token?.let { conn.setRequestProperty("Authorization", "Bearer $it") }
            if (body != null) {
                conn.doOutput = true
                conn.setRequestProperty("Content-Type", "application/json")
                conn.outputStream.use { it.write(body.toString().toByteArray()) }
            }
            val code = conn.responseCode
            val text = (if (code in 200..299) conn.inputStream else conn.errorStream)
                ?.bufferedReader()?.use { it.readText() }.orEmpty()
            if (code !in 200..299) {
                val detail = runCatching { JSONObject(text).optString("detail") }.getOrNull().orEmpty()
                throw ApiException(code, detail.ifBlank { "HTTP $code" })
            }
            return JSONObject(text)
        } finally {
            conn.disconnect()
        }
    }
}
