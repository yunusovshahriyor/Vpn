package tj.sipar.vpn

import org.junit.Assert.assertEquals
import org.junit.Test
import tj.sipar.vpn.api.Account
import tj.sipar.vpn.data.Server

class AccountParseTest {
    @Test fun parsesRelayAndLegacyIds() {
        val json = """{"user_id":7,"plan":"free","premium_until":0,"buy_url":"","support_url":"","servers":[
            {"id":"1-r2","name":"Moscow → Amsterdam","country":"NL","tier":"free","locked":false,
             "link":"vless://id@198.51.100.9:443?security=reality&type=xhttp&path=%2Fp#x"},
            {"id":1,"name":"Amsterdam","country":"NL","tier":"free","locked":false,"link":"vless://id@10.0.0.1:443?type=tcp#x"},
            {"id":"3","name":"Frankfurt","country":"DE","tier":"premium","locked":true,"link":null}]}"""
        val acc = Account.fromJson(json)
        assertEquals(listOf("1-r2", "1", "3"), acc.servers.map { it.id })
        val servers = acc.servers.mapNotNull { Server.fromRemote(it) }
        assertEquals(listOf("r1-r2", "r1", "r3"), servers.map { it.id })
        assertEquals("198.51.100.9", servers[0].profile.host)
        assertEquals("xhttp", servers[0].profile.network)
        assertEquals(acc, Account.fromJson(acc.toJson()))   // cache round trip
    }

    @Test fun parsesTrialFlag() {
        val trial = Account.fromJson("""{"user_id":1,"plan":"premium","premium_until":1800000000,"trial":true,"servers":[]}""")
        assertEquals(true, trial.trial)
        val g = Account.fromJson("""{"user_id":2,"plan":"free","premium_until":0,"email":"a@gmail.com","google_enabled":true,"servers":[]}""")
        assertEquals("a@gmail.com", g.email)
        assertEquals(true, g.googleEnabled)
        assertEquals(g, Account.fromJson(g.toJson()))
        assertEquals(trial, Account.fromJson(trial.toJson()))
        // Older backend without the field: not a trial.
        assertEquals(false, Account.fromJson("""{"user_id":1,"plan":"premium","premium_until":1,"servers":[]}""").trial)
    }

    @org.junit.Test fun parsesReferral() {
        val a = tj.sipar.vpn.api.Account.parse(org.json.JSONObject(
            """{"user_id":7,"plan":"premium","premium_until":1,"servers":[],
               "referral":{"code":"K7Q3MX","invited":2,"days":3,"can_enter":false,"share_url":"https://t.me/x"},
               "redeemed":{"kind":"referral","days":3}}"""
        ))
        org.junit.Assert.assertEquals(tj.sipar.vpn.api.Referral("K7Q3MX", 2, 3, false, "https://t.me/x"), a.referral)
        org.junit.Assert.assertEquals(3, a.redeemedReferralDays)
        val back = tj.sipar.vpn.api.Account.fromJson(a.toJson())
        org.junit.Assert.assertEquals(a.referral, back.referral)
        org.junit.Assert.assertEquals(0, back.redeemedReferralDays) // a one-off answer, not stored
        org.junit.Assert.assertNull(tj.sipar.vpn.api.Account.parse(org.json.JSONObject("""{"referral":null}""")).referral)
    }

    @org.junit.Test fun parsesUpdate() {
        val a = tj.sipar.vpn.api.Account.parse(org.json.JSONObject(
            """{"update":{"code":15,"name":"0.12.0","url":"https://t.me/x","notes":"N","min_code":12}}"""
        ))
        val u = a.update!!
        org.junit.Assert.assertEquals(tj.sipar.vpn.api.AppUpdate(15, "0.12.0", "https://t.me/x", "N", 12), u)
        org.junit.Assert.assertTrue(u.isNewerThan(14) && !u.isNewerThan(15))
        org.junit.Assert.assertTrue(u.isRequiredFor(11) && !u.isRequiredFor(12))
        org.junit.Assert.assertEquals(u, tj.sipar.vpn.api.Account.fromJson(a.toJson()).update)
        org.junit.Assert.assertNull(tj.sipar.vpn.api.Account.parse(org.json.JSONObject("""{"update":null}""")).update)
    }

    @org.junit.Test fun parsesAnnouncements() {
        val a = tj.sipar.vpn.api.Account.parse(org.json.JSONObject(
            """{"announcements":[{"id":3,"title":"T","body":"B","button_text":"Go","button_url":"https://x","push":true},{"id":0,"title":"bad"}]}"""
        ))
        org.junit.Assert.assertEquals(listOf(tj.sipar.vpn.api.Announcement(3, "T", "B", "Go", "https://x", push = true)), a.announcements)
        org.junit.Assert.assertEquals(a.announcements, tj.sipar.vpn.api.Account.fromJson(a.toJson()).announcements)
    }
}
