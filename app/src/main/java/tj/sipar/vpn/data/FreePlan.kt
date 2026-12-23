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

    suspend fun isFree(context: Context): Boolean {
        val repo = AccountRepository(context)
        if (!repo.enabled) return false
        return repo.account.first()?.isPremium != true
    }

    /** For callers that must answer at once (a tile tap); a small local read. */
    fun isFreeNow(context: Context): Boolean = runBlocking { isFree(context) }
}
