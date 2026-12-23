package tj.sipar.vpn.ui.premium

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Bolt
import androidx.compose.material.icons.rounded.Block
import androidx.compose.material.icons.rounded.Apps
import androidx.compose.material.icons.rounded.PowerSettingsNew
import androidx.compose.material.icons.rounded.CardGiftcard
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.ContentCopy
import androidx.compose.material.icons.rounded.Share
import androidx.compose.material.icons.rounded.Public
import androidx.compose.material.icons.rounded.SupportAgent
import androidx.compose.material.icons.rounded.Timer
import androidx.compose.material.icons.rounded.ToggleOn
import androidx.compose.material.icons.rounded.AccountCircle
import androidx.compose.material.icons.rounded.WorkspacePremium
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.launch
import tj.sipar.vpn.R
import tj.sipar.vpn.RedeemResult
import tj.sipar.vpn.api.Account
import tj.sipar.vpn.ui.theme.Amber
import tj.sipar.vpn.ui.theme.LocalStatusColors
import java.text.DateFormat
import java.util.Date

@Composable
fun PremiumScreen(
    account: Account?,
    onBuy: (String) -> Unit,
    onRedeem: suspend (String) -> RedeemResult,
    modifier: Modifier = Modifier,
    /** Optional Google sign-in; null hides it. Returns null when the user closed Google's sheet. */
    onGoogleSignIn: (suspend () -> RedeemResult?)? = null,
) {
    val premium = account?.isPremium == true
    val trial = premium && account?.trial == true
    val hasPremiumServers = account?.servers.orEmpty().any { it.tier == "premium" }
    var code by rememberSaveable { mutableStateOf("") }
    var busy by rememberSaveable { mutableStateOf(false) }
    var message by rememberSaveable { mutableStateOf<String?>(null) }
    var success by rememberSaveable { mutableStateOf(false) }
    val scope = rememberCoroutineScope()
    val status = LocalStatusColors.current
    val okText = stringResource(R.string.code_activated)
    val res = androidx.compose.ui.platform.LocalContext.current.resources

    Column(
        modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(horizontal = 20.dp, vertical = 12.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Spacer(Modifier.height(12.dp))
        Box(
            Modifier.size(76.dp).clip(RoundedCornerShape(24.dp))
                .background(Brush.linearGradient(listOf(Amber, MaterialTheme.colorScheme.secondary))),
            contentAlignment = Alignment.Center,
        ) { Icon(Icons.Rounded.WorkspacePremium, null, tint = MaterialTheme.colorScheme.onPrimary, modifier = Modifier.size(42.dp)) }
        Spacer(Modifier.height(16.dp))
        Text(
            stringResource(if (trial) R.string.trial_active else if (premium) R.string.premium_active else R.string.premium_title),
            style = MaterialTheme.typography.headlineMedium, textAlign = TextAlign.Center,
        )
        Spacer(Modifier.height(6.dp))
        val until = account?.premiumUntil?.takeIf { premium }
        if (until != null) {
            Text(
                stringResource(if (trial) R.string.trial_until else R.string.premium_until, DateFormat.getDateInstance(DateFormat.LONG).format(Date(until * 1000))),
                style = MaterialTheme.typography.bodyLarge, color = status.protected,
            )
        } else {
            Text(
                stringResource(if (hasPremiumServers) R.string.premium_subtitle_ads_locations else R.string.premium_subtitle_ads),
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant, textAlign = TextAlign.Center,
            )
        }

        Spacer(Modifier.height(20.dp))
        Surface(shape = MaterialTheme.shapes.large, color = MaterialTheme.colorScheme.surfaceContainer, contentColor = MaterialTheme.colorScheme.onSurface) {
            Column(Modifier.fillMaxWidth().padding(16.dp), verticalArrangement = Arrangement.spacedBy(14.dp)) {
                // Benefits follow what the backend really offers: ads are always the difference,
                // extra locations only once there are premium servers.
                Benefit(Icons.Rounded.Block, stringResource(R.string.benefit_ads))
                Benefit(Icons.Rounded.Timer, stringResource(R.string.benefit_no_limit))
                Benefit(Icons.Rounded.ToggleOn, stringResource(R.string.benefit_quick_tile))
                Benefit(Icons.Rounded.Apps, stringResource(R.string.benefit_split))
                Benefit(Icons.Rounded.PowerSettingsNew, stringResource(R.string.benefit_auto))
                if (hasPremiumServers) {
                    Benefit(Icons.Rounded.Public, stringResource(R.string.benefit_locations))
                    Benefit(Icons.Rounded.Bolt, stringResource(R.string.benefit_speed))
                }
                Benefit(Icons.Rounded.SupportAgent, stringResource(R.string.benefit_support))
            }
        }

        Spacer(Modifier.height(20.dp))
        val buyUrl = account?.buyUrl.orEmpty()
        if (buyUrl.isNotBlank()) {
            val plans = account?.plans.orEmpty()
            var chosenDays by rememberSaveable(plans) {
                mutableStateOf((plans.firstOrNull { it.best } ?: plans.firstOrNull())?.days ?: 0)
            }
            val chosen = plans.firstOrNull { it.days == chosenDays }
            val currency = account?.currency ?: "₽"
            val context = androidx.compose.ui.platform.LocalContext.current
            val clipboard = androidx.compose.ui.platform.LocalClipboardManager.current
            if (plans.isNotEmpty()) {
                Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    plans.forEach { p -> PlanCard(p, currency, selected = p.days == chosenDays) { chosenDays = p.days } }
                }
                Spacer(Modifier.height(16.dp))
            }
            val extend = premium && !trial
            Button(
                onClick = {
                    // The Stars bot: it knows the account from the link, and "_d<days>" makes it send
                    // the invoice for the chosen plan at once. Premium turns on by itself after paying.
                    if (account?.buyBot == true) {
                        onBuy(if (chosen != null) buyUrl + "_d" + chosen.days else buyUrl)
                        return@Button
                    }
                    // Payment by hand: the user pastes this into the chat, and the admin sees which
                    // plan and which account (#ID) to grant.
                    if (chosen != null && account != null) {
                        val msg = res.getString(
                            R.string.buy_message, planName(res, chosen.days), money(chosen.price, currency), account.userId,
                        )
                        clipboard.setText(androidx.compose.ui.text.AnnotatedString(msg))
                        android.widget.Toast.makeText(context, res.getString(R.string.buy_message_copied), android.widget.Toast.LENGTH_LONG).show()
                    }
                    onBuy(buyUrl)
                },
                modifier = Modifier.fillMaxWidth().height(54.dp), shape = MaterialTheme.shapes.medium,
            ) {
                Text(
                    when {
                        chosen != null && account?.buyBot == true && chosen.stars > 0 ->
                            stringResource(if (extend) R.string.extend_for_stars else R.string.buy_for_stars, chosen.stars)
                        chosen != null -> stringResource(if (extend) R.string.extend_for else R.string.buy_for, money(chosen.price, currency))
                        else -> stringResource(if (extend) R.string.extend_premium else R.string.buy_premium)
                    },
                    style = MaterialTheme.typography.titleMedium,
                )
            }
            if (account?.buyBot == true) {
                Spacer(Modifier.height(8.dp))
                Text(
                    stringResource(if (account.supportUrl.isNotBlank()) R.string.stars_hint_card else R.string.stars_hint),
                    style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant,
                    textAlign = androidx.compose.ui.text.style.TextAlign.Center, modifier = Modifier.fillMaxWidth(),
                )
            }
            Spacer(Modifier.height(20.dp))
        }

        account?.referral?.let { ref ->
            InviteCard(ref)
            Spacer(Modifier.height(20.dp))
        }

        Text(stringResource(R.string.have_code), style = MaterialTheme.typography.titleMedium, modifier = Modifier.fillMaxWidth())
        Spacer(Modifier.height(8.dp))
        OutlinedTextField(
            value = code,
            onValueChange = { code = it.uppercase().take(24); message = null },
            modifier = Modifier.fillMaxWidth(),
            placeholder = { Text("SIPAR-XXXX-XXXX-XXXX / ABC123") },
            singleLine = true,
            shape = MaterialTheme.shapes.medium,
            keyboardOptions = KeyboardOptions(capitalization = KeyboardCapitalization.Characters),
        )
        Spacer(Modifier.height(10.dp))
        OutlinedButton(
            onClick = {
                busy = true
                scope.launch {
                    when (val r = onRedeem(code)) {
                        RedeemResult.Success -> { success = true; message = okText; code = "" }
                        is RedeemResult.Invited -> {
                            success = true; code = ""
                            message = res.getQuantityString(R.plurals.invited_ok, r.days, r.days)
                        }
                        is RedeemResult.Error -> { success = false; message = redeemError(res, r.message) }
                    }
                    busy = false
                }
            },
            enabled = !busy && code.count { it.isLetterOrDigit() } >= 6,
            modifier = Modifier.fillMaxWidth().height(50.dp),
            shape = MaterialTheme.shapes.medium,
        ) {
            if (busy) CircularProgressIndicator(Modifier.size(18.dp), strokeWidth = 2.dp)
            else Text(stringResource(R.string.activate))
        }
        message?.let {
            Spacer(Modifier.height(8.dp))
            Text(it, color = if (success) status.protected else MaterialTheme.colorScheme.error, style = MaterialTheme.typography.bodyMedium)
        }
        if (account != null && onGoogleSignIn != null) {
            Spacer(Modifier.height(24.dp))
            if (account.email.isNotBlank()) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Icon(Icons.Rounded.AccountCircle, null, tint = status.protected, modifier = Modifier.size(18.dp))
                    Spacer(Modifier.width(6.dp))
                    Text(
                        stringResource(R.string.google_signed_in, account.email),
                        style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            } else {
                var gBusy by rememberSaveable { mutableStateOf(false) }
                var gError by rememberSaveable { mutableStateOf<String?>(null) }
                OutlinedButton(
                    onClick = {
                        gBusy = true; gError = null
                        scope.launch {
                            gError = (onGoogleSignIn() as? RedeemResult.Error)?.message
                            gBusy = false
                        }
                    },
                    enabled = !gBusy,
                    modifier = Modifier.fillMaxWidth().height(50.dp),
                    shape = MaterialTheme.shapes.medium,
                ) {
                    if (gBusy) CircularProgressIndicator(Modifier.size(18.dp), strokeWidth = 2.dp)
                    else {
                        Icon(Icons.Rounded.AccountCircle, null, modifier = Modifier.size(20.dp))
                        Spacer(Modifier.width(8.dp))
                        Text(stringResource(R.string.google_sign_in))
                    }
                }
                Spacer(Modifier.height(6.dp))
                Text(
                    gError ?: stringResource(R.string.google_sign_in_desc),
                    style = MaterialTheme.typography.bodySmall, textAlign = TextAlign.Center,
                    color = if (gError != null) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        }
        if (account != null) {
            Spacer(Modifier.height(24.dp))
            Text(
                stringResource(R.string.your_id, account.userId),
                style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
        Spacer(Modifier.height(24.dp))
    }
}

@Composable
private fun Benefit(icon: ImageVector, text: String) {
    Row(verticalAlignment = Alignment.CenterVertically) {
        Icon(icon, null, tint = Amber, modifier = Modifier.size(22.dp))
        Spacer(Modifier.width(12.dp))
        Text(text, style = MaterialTheme.typography.bodyLarge, modifier = Modifier.weight(1f))
        Icon(Icons.Rounded.CheckCircle, null, tint = LocalStatusColors.current.protected, modifier = Modifier.size(18.dp))
    }
}

/** The backend answers a refused invite code with a short key; show it in the user's language. */
private fun redeemError(res: android.content.res.Resources, message: String): String = when (message) {
    "ref_used" -> res.getString(R.string.ref_used)
    "ref_too_late" -> res.getString(R.string.ref_too_late)
    "ref_old_phone" -> res.getString(R.string.ref_old_phone)
    "ref_own" -> res.getString(R.string.ref_own)
    "ref_not_found", "code not found" -> res.getString(R.string.ref_not_found)
    else -> message
}

/** "Invite friends": this user's code, how many joined with it, and a share button. */
@Composable
private fun InviteCard(ref: tj.sipar.vpn.api.Referral) {
    val context = androidx.compose.ui.platform.LocalContext.current
    val clipboard = androidx.compose.ui.platform.LocalClipboardManager.current
    val res = context.resources
    val accent = LocalStatusColors.current.protected
    Surface(shape = MaterialTheme.shapes.large, color = MaterialTheme.colorScheme.surfaceContainer, contentColor = MaterialTheme.colorScheme.onSurface) {
        Column(Modifier.fillMaxWidth().padding(16.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Box(
                    Modifier.size(36.dp).clip(RoundedCornerShape(12.dp)).background(accent.copy(alpha = 0.16f)),
                    contentAlignment = Alignment.Center,
                ) { Icon(Icons.Rounded.CardGiftcard, null, tint = accent, modifier = Modifier.size(20.dp)) }
                Spacer(Modifier.width(12.dp))
                Text(stringResource(R.string.invite_title), style = MaterialTheme.typography.titleMedium, modifier = Modifier.weight(1f))
                if (ref.invited > 0) {
                    Text(
                        stringResource(R.string.invite_count, ref.invited),
                        style = MaterialTheme.typography.labelLarge, color = accent,
                    )
                }
            }
            Spacer(Modifier.height(8.dp))
            Text(
                res.getQuantityString(R.plurals.invite_desc, ref.days, ref.days),
                style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            Spacer(Modifier.height(14.dp))
            Row(
                Modifier.fillMaxWidth().clip(MaterialTheme.shapes.medium)
                    .background(MaterialTheme.colorScheme.surfaceContainerHighest)
                    .padding(horizontal = 16.dp, vertical = 10.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Column(Modifier.weight(1f)) {
                    Text(stringResource(R.string.invite_your_code), style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    Text(
                        ref.code,
                        style = MaterialTheme.typography.headlineSmall.copy(
                            fontFamily = androidx.compose.ui.text.font.FontFamily.Monospace, letterSpacing = androidx.compose.ui.unit.TextUnit(4f, androidx.compose.ui.unit.TextUnitType.Sp),
                        ),
                    )
                }
                androidx.compose.material3.IconButton(onClick = {
                    clipboard.setText(androidx.compose.ui.text.AnnotatedString(ref.code))
                    android.widget.Toast.makeText(context, res.getString(R.string.invite_copied), android.widget.Toast.LENGTH_SHORT).show()
                }) { Icon(Icons.Rounded.ContentCopy, stringResource(R.string.invite_copy)) }
            }
            Spacer(Modifier.height(12.dp))
            androidx.compose.material3.FilledTonalButton(
                onClick = {
                    var text = res.getString(R.string.share_text, ref.code, res.getQuantityString(R.plurals.days_n, ref.days, ref.days))
                    if (ref.shareUrl.isNotBlank()) text += "\n" + res.getString(R.string.share_download, ref.shareUrl)
                    val send = android.content.Intent(android.content.Intent.ACTION_SEND)
                        .setType("text/plain").putExtra(android.content.Intent.EXTRA_TEXT, text)
                    context.startActivity(android.content.Intent.createChooser(send, null))
                },
                modifier = Modifier.fillMaxWidth().height(48.dp),
                shape = MaterialTheme.shapes.medium,
            ) {
                Icon(Icons.Rounded.Share, null, modifier = Modifier.size(18.dp))
                Spacer(Modifier.width(8.dp))
                Text(stringResource(R.string.invite_share))
            }
        }
    }
}

/** "1 month", "3 months", "1 year"; other lengths in days. */
private fun planName(res: android.content.res.Resources, days: Int): String = when {
    days % 365 == 0 -> res.getQuantityString(R.plurals.plan_years, days / 365, days / 365)
    days % 30 == 0 -> res.getQuantityString(R.plurals.plan_months, days / 30, days / 30)
    else -> res.getQuantityString(R.plurals.days_n, days, days)
}

/** 1490 → "1 490 ₽" (grouping as in the app's language). */
private fun money(amount: Long, currency: String): String =
    java.text.NumberFormat.getIntegerInstance().format(amount) + "\u00A0" + currency

@Composable
private fun PlanCard(plan: tj.sipar.vpn.api.Plan, currency: String, selected: Boolean, onClick: () -> Unit) {
    val res = androidx.compose.ui.platform.LocalContext.current.resources
    val accent = MaterialTheme.colorScheme.primary
    Surface(
        onClick = onClick,
        shape = MaterialTheme.shapes.large,
        color = if (selected) accent.copy(alpha = 0.10f) else MaterialTheme.colorScheme.surfaceContainer,
        contentColor = MaterialTheme.colorScheme.onSurface,
        border = androidx.compose.foundation.BorderStroke(if (selected) 2.dp else 1.dp, if (selected) accent else MaterialTheme.colorScheme.outlineVariant),
        modifier = Modifier.fillMaxWidth(),
    ) {
        Row(Modifier.padding(horizontal = 14.dp, vertical = 12.dp), verticalAlignment = Alignment.CenterVertically) {
            androidx.compose.material3.RadioButton(selected = selected, onClick = null)
            Spacer(Modifier.width(10.dp))
            Column(Modifier.weight(1f)) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text(planName(res, plan.days), style = MaterialTheme.typography.titleMedium)
                    if (plan.best) {
                        Spacer(Modifier.width(8.dp))
                        Text(
                            stringResource(R.string.plan_best),
                            style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onPrimary,
                            modifier = Modifier.clip(RoundedCornerShape(50)).background(Amber).padding(horizontal = 8.dp, vertical = 2.dp),
                        )
                    }
                }
                if (plan.days >= 60) {
                    Text(
                        stringResource(R.string.per_month, money(plan.perMonth, currency)),
                        style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }
            Column(horizontalAlignment = Alignment.End) {
                Text(money(plan.price, currency), style = MaterialTheme.typography.titleMedium)
                if (plan.discount > 0) {
                    Text("−${plan.discount}%", style = MaterialTheme.typography.labelMedium, color = LocalStatusColors.current.protected)
                }
            }
        }
    }
}
