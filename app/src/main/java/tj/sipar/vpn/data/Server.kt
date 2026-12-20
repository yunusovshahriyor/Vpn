package tj.sipar.vpn.data

data class Server(
    val id: String,
    val country: String,
    val city: String,
    val countryCode: String,
    val pingMs: Int,
    val loadPercent: Int,
    val premium: Boolean = false,
    // Endpoint used by the real tunnel backend (to be filled in later).
    val host: String = "",
    val port: Int = 51820,
) {
    /** Regional-indicator emoji flag built from the ISO country code. */
    val flag: String
        get() = countryCode.uppercase().map { c ->
            String(Character.toChars(0x1F1E6 + (c - 'A')))
        }.joinToString("")

    /** 0..4 signal bars derived from latency. */
    val signal: Int
        get() = when {
            pingMs < 50 -> 4
            pingMs < 100 -> 3
            pingMs < 180 -> 2
            else -> 1
        }
}
