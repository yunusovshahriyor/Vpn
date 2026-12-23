package tj.sipar.vpn.data

import android.content.Context
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import tj.sipar.vpn.api.AccountRepository

/**
 * What a free user (not Premium, not in the trial) gives up:
 *  - a connection to our servers ends after [SESSION_MS] (they come back, see an ad, reconnect);
 *  - the Quick Settings tile only opens the app.
 * Keys the user added themselves are never limited, and nothing is limited without a backend.
 */
object FreePlan {
    const val SESSION_MS = 60 * 60 * 1000L
    /** Each rewarded ad adds this much to a running free session. */
    const val BONUS_MS = 60 * 60 * 1000L
    /** A free session never ends further away than this: extensions stop at the cap. */
    const val MAX_AHEAD_MS = 3 * 60 * 60 * 1000L
    /** Warn this long before the cut, while there is still time to watch an ad. */
    const val WARN_MS = 5 * 60 * 1000L

    /** The rewarded button is offered while one more bonus still fits under the cap. */
    fun canExtend(endsAt: Long, now: Long = System.currentTimeMillis()): Boolean =
        endsAt - now + BONUS_MS <= MAX_AHEAD_MS

    suspend fun isFree(context: Context): Boolean {
        val repo = AccountRepository(context)
        if (!repo.enabled) return false
        return repo.account.first()?.isPremium != true
    }

    /**
     * The link is one of our servers (from the account), not a key the user pasted. The service
     * gets only the link, and Server.fromLink cannot tell the two apart.
     */
    suspend fun isOurServer(context: Context, link: String): Boolean {
        val repo = AccountRepository(context)
        if (!repo.enabled) return false
        val l = link.trim()
        return repo.account.first()?.servers.orEmpty().any { it.link?.trim() == l }
    }

    /** For callers that must answer at once (a tile tap); a small local read. */
    fun isFreeNow(context: Context): Boolean = runBlocking { isFree(context) }
}
