package tj.sipar.vpn.xray

import java.net.URLDecoder

/** Everything a `vless://` share link carries. */
data class VlessProfile(
    val uuid: String,
    val host: String,
    val port: Int,
    val network: String = "tcp",
    val security: String = "none",
    val flow: String = "",
    val sni: String = "",
    val fingerprint: String = "chrome",
    val publicKey: String = "",
    val shortId: String = "",
    val spiderX: String = "",
    val alpn: String = "",
    val path: String = "",
    val hostHeader: String = "",
    val serviceName: String = "",
    val mode: String = "",
    val headerType: String = "",
    val remark: String = "",
) {
    val label: String
        get() = buildString {
            append("VLESS")
            if (security == "reality") append(" · Reality") else if (security == "tls") append(" · TLS")
            if (network != "tcp") append(" · ").append(network)
        }
}

/**
 * Parser for the de-facto standard VLESS share link:
 * `vless://<uuid>@<host>:<port>?security=reality&sni=…&pbk=…&sid=…&fp=chrome&flow=xtls-rprx-vision&type=tcp#Name`
 */
object VlessLink {
    fun parse(raw: String): VlessProfile? {
        val link = raw.trim()
        if (!link.startsWith("vless://", ignoreCase = true)) return null
        var rest = link.substring("vless://".length)

        // In the name, '+' means a space (form encoding used by many generators).
        val remark = rest.substringAfter('#', "").let { decode(it.replace("+", "%20")) }
        rest = rest.substringBefore('#')
        val query = rest.substringAfter('?', "")
        val authority = rest.substringBefore('?').trimEnd('/')

        val uuid = decode(authority.substringBefore('@', "")).ifBlank { return null }
        val hostPort = authority.substringAfter('@')
        val host: String
        val portStr: String
        if (hostPort.startsWith("[")) {
            host = hostPort.substring(1, hostPort.indexOf(']').takeIf { it > 0 } ?: return null)
            portStr = hostPort.substringAfter("]:", "")
        } else {
            host = hostPort.substringBeforeLast(':')
            portStr = hostPort.substringAfterLast(':', "")
        }
        val port = portStr.toIntOrNull()?.takeIf { it in 1..65535 } ?: return null
        if (host.isBlank()) return null

        val q = query.split('&').filter { '=' in it }.associate {
            it.substringBefore('=').lowercase() to decode(it.substringAfter('='))
        }
        return VlessProfile(
            uuid = uuid,
            host = host,
            port = port,
            network = q["type"]?.ifBlank { null } ?: "tcp",
            security = q["security"]?.ifBlank { null } ?: "none",
            flow = q["flow"].orEmpty(),
            sni = q["sni"] ?: q["peer"].orEmpty(),
            fingerprint = q["fp"]?.ifBlank { null } ?: "chrome",
            publicKey = q["pbk"].orEmpty(),
            shortId = q["sid"].orEmpty(),
            spiderX = q["spx"].orEmpty(),
            alpn = q["alpn"].orEmpty(),
            path = q["path"].orEmpty(),
            hostHeader = q["host"].orEmpty(),
            serviceName = q["servicename"].orEmpty(),
            mode = q["mode"].orEmpty(),
            headerType = q["headertype"].orEmpty(),
            remark = remark,
        )
    }

    /**
     * Accepts what users paste or what a subscription URL returns: one or more
     * links separated by new lines, optionally Base64-encoded as a whole.
     */
    fun extractLinks(text: String): List<String> {
        val plain = if ("://" in text) text else decodeBase64(text) ?: return emptyList()
        return plain.split('\n', '\r', ' ')
            .map { it.trim() }
            .filter { it.startsWith("vless://", ignoreCase = true) && parse(it) != null }
            .distinct()
    }

    private fun decodeBase64(s: String): String? = runCatching {
        val clean = s.trim().replace("\n", "").replace("\r", "")
        val padded = clean + "=".repeat((4 - clean.length % 4) % 4)
        String(java.util.Base64.getMimeDecoder().decode(padded.replace('-', '+').replace('_', '/')))
    }.getOrNull()

    private fun decode(s: String): String =
        runCatching { URLDecoder.decode(s.replace("+", "%2B"), "UTF-8") }.getOrDefault(s)
}
