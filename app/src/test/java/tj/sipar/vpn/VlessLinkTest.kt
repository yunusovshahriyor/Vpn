package tj.sipar.vpn

import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test
import tj.sipar.vpn.data.Server
import tj.sipar.vpn.xray.VlessLink
import tj.sipar.vpn.xray.XrayConfig
import java.io.File
import java.util.Base64

class VlessLinkTest {
    private val link = "vless://8b3c9f0e-2a6d-4c1b-9e7f-1d2c3b4a5f60@203.0.113.10:443" +
        "?encryption=none&flow=xtls-rprx-vision&security=reality&sni=www.microsoft.com&fp=chrome" +
        "&pbk=Jx0QnZ3yq6Vd1c2kW5tZ0yHf8l9mN4oP7rS1uV3wX5A&sid=6ba85179e30d4fc2&type=tcp#%F0%9F%87%B3%F0%9F%87%B1%20Amsterdam"

    @Test fun parsesRealityLink() {
        val p = VlessLink.parse(link)!!
        assertEquals("8b3c9f0e-2a6d-4c1b-9e7f-1d2c3b4a5f60", p.uuid)
        assertEquals("203.0.113.10", p.host)
        assertEquals(443, p.port)
        assertEquals("reality", p.security)
        assertEquals("xtls-rprx-vision", p.flow)
        assertEquals("www.microsoft.com", p.sni)
        assertEquals("6ba85179e30d4fc2", p.shortId)
        assertEquals("Jx0QnZ3yq6Vd1c2kW5tZ0yHf8l9mN4oP7rS1uV3wX5A", p.publicKey)
    }

    @Test fun serverTakesFlagFromRemark() {
        val s = Server.fromLink(link)!!
        assertEquals("NL", s.countryCode)
        assertEquals("Amsterdam", s.name)
    }

    @Test fun plusInNameIsSpace() {
        assertEquals("New York", Server.fromLink("vless://id@1.2.3.4:443?type=tcp#%F0%9F%87%BA%F0%9F%87%B8+New+York")!!.name)
    }

    @Test fun parsesIpv6Host() {
        val p = VlessLink.parse("vless://id@[2001:db8::1]:8443?security=tls&type=ws&path=%2Fws#x")!!
        assertEquals("2001:db8::1", p.host)
        assertEquals(8443, p.port)
        assertEquals("/ws", p.path)
    }

    @Test fun rejectsGarbage() {
        assertNull(VlessLink.parse("vmess://abc"))
        assertNull(VlessLink.parse("vless://id@host"))
    }

    @Test fun extractsFromBase64Subscription() {
        val sub = Base64.getEncoder().encodeToString("$link\nvless://other@1.2.3.4:443?type=tcp#B\n".toByteArray())
        assertEquals(2, VlessLink.extractLinks(sub).size)
    }

    @Test fun buildsTunConfig() {
        val json = XrayConfig.build(VlessLink.parse(link)!!, tun = true, bypassRu = true)
        val root = JSONObject(json)
        assertEquals("tun", root.getJSONArray("inbounds").getJSONObject(0).getString("protocol"))
        val proxy = root.getJSONArray("outbounds").getJSONObject(0)
        assertEquals("reality", proxy.getJSONObject("streamSettings").getString("security"))
        // Written out so it can be validated with `xray run -test`.
        File("build/xray-test").apply { mkdirs() }.resolve("tun.json").writeText(json)
        File("build/xray-test/probe.json").writeText(XrayConfig.build(VlessLink.parse(link)!!, tun = false, bypassRu = false))
    }

    @Test fun buildsXhttpRealityOutbound() {
        val xhttp = "vless://8b3c9f0e-2a6d-4c1b-9e7f-1d2c3b4a5f60@198.51.100.9:8443?encryption=none&security=reality" +
            "&sni=www.microsoft.com&fp=firefox&pbk=Jx0QnZ3yq6Vd1c2kW5tZ0yHf8l9mN4oP7rS1uV3wX5A&sid=6ba85179e30d4fc2" +
            "&type=xhttp&path=%2Fabc123&mode=auto#%F0%9F%87%B3%F0%9F%87%B1%20Moscow%20%E2%86%92%20Amsterdam"
        val s = Server.fromLink(xhttp)!!
        assertEquals("Moscow → Amsterdam", s.name)
        val proxy = JSONObject(XrayConfig.build(s.profile, tun = true, bypassRu = true))
            .getJSONArray("outbounds").getJSONObject(0)
        val stream = proxy.getJSONObject("streamSettings")
        assertEquals("xhttp", stream.getString("network"))
        assertEquals("/abc123", stream.getJSONObject("xhttpSettings").getString("path"))
        assertEquals("auto", stream.getJSONObject("xhttpSettings").getString("mode"))
        assertEquals("firefox", stream.getJSONObject("realitySettings").getString("fingerprint"))
        val user = proxy.getJSONObject("settings").getJSONArray("vnext").getJSONObject(0).getJSONArray("users").getJSONObject(0)
        assertEquals(false, user.has("flow"))
        File("build/xray-test").apply { mkdirs() }.resolve("tun-xhttp.json").writeText(XrayConfig.build(s.profile, true, true))
    }

    /** For the local end-to-end check: turns build/xray-test/e2e-link.txt into a client config. */
    @Test fun writesE2eConfigWhenLinkGiven() {
        val f = File("build/xray-test/e2e-link.txt")
        if (!f.exists()) return
        val p = VlessLink.parse(f.readText())!!
        File("build/xray-test/e2e-client.json").writeText(XrayConfig.build(p, tun = false, bypassRu = false))
    }
}
