package tj.sipar.vpn.data

import tj.sipar.vpn.xray.VlessLink
import tj.sipar.vpn.xray.VlessProfile

data class Server(
    val id: String,
    val name: String,
    val profile: VlessProfile,
    val link: String,
    val countryCode: String? = null,
    val pingMs: Int? = null,
    val premium: Boolean = false,
) {
    /** Emoji flag, or a globe when the country is unknown. */
    val flag: String
        get() = countryCode?.uppercase()?.map { c ->
            String(Character.toChars(0x1F1E6 + (c - 'A')))
        }?.joinToString("") ?: "\uD83C\uDF10"

    /** 0..4 signal bars derived from latency; 0 = not measured / unreachable. */
    val signal: Int
        get() = when (val p = pingMs) {
            null -> 0
            in 0 until 150 -> 4
            in 150 until 300 -> 3
            in 300 until 600 -> 2
            else -> 1
        }

    val subtitle: String get() = profile.label

    companion object {
        fun fromLink(link: String): Server? {
            val p = VlessLink.parse(link) ?: return null
            val (code, cleanName) = splitFlag(p.remark)
            return Server(
                id = Integer.toHexString(link.trim().hashCode()),
                name = cleanName.ifBlank { p.host },
                profile = p,
                link = link.trim(),
                countryCode = code,
            )
        }

        /** "🇳🇱 Amsterdam" → ("NL", "Amsterdam"). */
        private fun splitFlag(remark: String): Pair<String?, String> {
            val cps = remark.trim().codePoints().toArray()
            if (cps.size >= 2 && cps[0] in 0x1F1E6..0x1F1FF && cps[1] in 0x1F1E6..0x1F1FF) {
                val code = "${'A' + (cps[0] - 0x1F1E6)}${'A' + (cps[1] - 0x1F1E6)}"
                return code to String(cps, 2, cps.size - 2).trim()
            }
            return null to remark.trim()
        }
    }
}
