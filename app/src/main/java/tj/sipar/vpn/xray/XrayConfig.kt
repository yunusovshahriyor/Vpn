package tj.sipar.vpn.xray

import org.json.JSONArray
import org.json.JSONObject

/** Builds Xray-core JSON configs for a VLESS profile. */
object XrayConfig {
    const val TUN_TAG = "tun-in"
    const val DNS_SERVER = "1.1.1.1"

    /**
     * @param tun        true: full VPN config with the TUN inbound (fd passed separately);
     *                   false: outbound-only config used for latency probes.
     * @param bypassRu   send Russian domains / IPs directly (banks and state services
     *                   often refuse foreign IPs).
     */
    fun build(p: VlessProfile, tun: Boolean, bypassRu: Boolean): String {
        val root = JSONObject()
        root.put("log", JSONObject().put("loglevel", "warning"))

        if (tun) {
            root.put("stats", JSONObject())
            root.put(
                "policy", JSONObject().put(
                    "system", JSONObject()
                        .put("statsOutboundUplink", true)
                        .put("statsOutboundDownlink", true)
                )
            )
            root.put(
                "inbounds", JSONArray().put(
                    JSONObject()
                        .put("tag", TUN_TAG)
                        .put("protocol", "tun")
                        .put("settings", JSONObject().put("name", "xray0").put("mtu", 1500))
                        .put(
                            "sniffing", JSONObject()
                                .put("enabled", true)
                                .put("destOverride", JSONArray(listOf("http", "tls", "quic")))
                                .put("routeOnly", true)
                        )
                )
            )
            root.put(
                "dns", JSONObject()
                    .put("servers", JSONArray(listOf(DNS_SERVER, "8.8.8.8")))
                    .put("queryStrategy", "UseIPv4")
            )
        }

        val outbounds = JSONArray().put(proxyOutbound(p))
        if (tun) {
            outbounds.put(JSONObject().put("tag", "direct").put("protocol", "freedom"))
            outbounds.put(JSONObject().put("tag", "block").put("protocol", "blackhole"))
            outbounds.put(JSONObject().put("tag", "dns-out").put("protocol", "dns"))
        }
        root.put("outbounds", outbounds)

        if (tun) {
            val rules = JSONArray()
            rules.put(rule().put("inboundTag", JSONArray(listOf(TUN_TAG))).put("port", "53").put("outboundTag", "dns-out"))
            rules.put(rule().put("ip", JSONArray(listOf("geoip:private"))).put("outboundTag", "direct"))
            if (bypassRu) {
                rules.put(
                    rule().put(
                        "domain", JSONArray(listOf("geosite:category-ru", "domain:ru", "domain:su", "domain:xn--p1ai"))
                    ).put("outboundTag", "direct")
                )
                rules.put(rule().put("ip", JSONArray(listOf("geoip:ru"))).put("outboundTag", "direct"))
            }
            root.put("routing", JSONObject().put("domainStrategy", "AsIs").put("rules", rules))
        }
        return root.toString()
    }

    private fun rule() = JSONObject().put("type", "field")

    private fun proxyOutbound(p: VlessProfile): JSONObject {
        val user = JSONObject().put("id", p.uuid).put("encryption", "none")
        if (p.flow.isNotBlank()) user.put("flow", p.flow)

        val stream = JSONObject().put("network", p.network).put("security", p.security)
        when (p.security) {
            "reality" -> stream.put(
                "realitySettings", JSONObject()
                    .put("serverName", p.sni)
                    .put("fingerprint", p.fingerprint)
                    .put("publicKey", p.publicKey)
                    .put("shortId", p.shortId)
                    .put("spiderX", p.spiderX)
            )
            "tls" -> stream.put(
                "tlsSettings", JSONObject()
                    .put("serverName", p.sni.ifBlank { p.host })
                    .put("fingerprint", p.fingerprint)
                    .apply { if (p.alpn.isNotBlank()) put("alpn", JSONArray(p.alpn.split(','))) }
            )
        }
        when (p.network) {
            "ws" -> stream.put(
                "wsSettings", JSONObject().put("path", p.path.ifBlank { "/" })
                    .apply { if (p.hostHeader.isNotBlank()) put("host", p.hostHeader) }
            )
            "grpc" -> stream.put("grpcSettings", JSONObject().put("serviceName", p.serviceName))
            "xhttp" -> stream.put(
                "xhttpSettings", JSONObject().put("path", p.path.ifBlank { "/" })
                    .apply {
                        if (p.hostHeader.isNotBlank()) put("host", p.hostHeader)
                        if (p.mode.isNotBlank()) put("mode", p.mode)
                    }
            )
        }

        return JSONObject()
            .put("tag", "proxy")
            .put("protocol", "vless")
            .put(
                "settings", JSONObject().put(
                    "vnext", JSONArray().put(
                        JSONObject().put("address", p.host).put("port", p.port).put("users", JSONArray().put(user))
                    )
                )
            )
            .put("streamSettings", stream)
    }
}
