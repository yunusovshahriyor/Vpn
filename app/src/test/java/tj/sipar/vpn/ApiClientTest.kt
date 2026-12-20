package tj.sipar.vpn

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Assert.fail
import org.junit.Test
import tj.sipar.vpn.api.ApiClient
import tj.sipar.vpn.data.Server
import java.io.File

/**
 * Talks to a real backend when build/api-test.properties exists
 * (url=..., pin=..., code=...). Skipped otherwise.
 */
class ApiClientTest {
    private val props = File("build/api-test.properties").takeIf { it.exists() }?.readLines()
        ?.associate { it.substringBefore('=') to it.substringAfter('=') }

    @Test fun fullFlowAgainstLiveBackend() {
        val p = props ?: return
        val api = ApiClient(p.getValue("url"), p.getValue("pin"))
        val token = api.register("jvm-test-device-1")
        val acc = api.account(token)
        assertEquals("free", acc.plan)
        val free = acc.servers.first { !it.locked }
        assertTrue(Server.fromRemote(free)!!.profile.publicKey.isNotBlank())
        assertTrue(acc.servers.any { it.locked })

        val after = api.redeem(token, p.getValue("code").lowercase())
        assertEquals("premium", after.plan)
        assertTrue(after.servers.none { it.locked })
    }

    @Test fun wrongPinIsRejected() {
        val p = props ?: return
        val api = ApiClient(p.getValue("url"), "AAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAA=")
        try {
            api.register("jvm-test-device-2")
            fail("connection with a wrong pin must fail")
        } catch (e: javax.net.ssl.SSLException) {
            // expected
        }
    }
}
