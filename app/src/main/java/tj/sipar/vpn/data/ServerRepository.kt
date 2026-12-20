package tj.sipar.vpn.data

/**
 * Static demo catalogue. Replace with a list fetched from your backend
 * (each entry needs a real endpoint + public key for WireGuard).
 */
object ServerRepository {
    const val FASTEST_ID = "auto"

    val servers: List<Server> = listOf(
        Server("de-fra", "Germany", "Frankfurt", "DE", 48, 41),
        Server("nl-ams", "Netherlands", "Amsterdam", "NL", 55, 63),
        Server("tr-ist", "Türkiye", "Istanbul", "TR", 38, 72),
        Server("kz-ala", "Kazakhstan", "Almaty", "KZ", 31, 24),
        Server("ru-msk", "Russia", "Moscow", "RU", 44, 58),
        Server("ae-dxb", "UAE", "Dubai", "AE", 72, 35, premium = true),
        Server("fi-hel", "Finland", "Helsinki", "FI", 66, 19),
        Server("gb-lon", "United Kingdom", "London", "GB", 81, 66, premium = true),
        Server("fr-par", "France", "Paris", "FR", 77, 47),
        Server("us-nyc", "United States", "New York", "US", 142, 52, premium = true),
        Server("us-lax", "United States", "Los Angeles", "US", 188, 29, premium = true),
        Server("sg-sin", "Singapore", "Singapore", "SG", 121, 38, premium = true),
        Server("jp-tyo", "Japan", "Tokyo", "JP", 164, 44, premium = true),
    )

    val fastest: Server get() = servers.filterNot { it.premium }.minBy { it.pingMs }

    fun byId(id: String?): Server =
        if (id == null || id == FASTEST_ID) fastest else servers.firstOrNull { it.id == id } ?: fastest
}
