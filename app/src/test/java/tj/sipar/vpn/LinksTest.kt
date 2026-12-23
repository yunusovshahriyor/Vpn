package tj.sipar.vpn

import org.junit.Assert.assertEquals
import org.junit.Test
import tj.sipar.vpn.util.Links

class LinksTest {
    @Test fun telegramLinksGoToTheApp() {
        assertEquals("tg://resolve?domain=sipar_vpn", Links.telegramUri("https://t.me/sipar_vpn"))
        assertEquals("tg://resolve?domain=sipar_vpn", Links.telegramUri(" https://www.t.me/sipar_vpn/ "))
        assertEquals("tg://resolve?domain=chan&post=15", Links.telegramUri("https://t.me/chan/15"))
        assertEquals("tg://resolve?domain=pay_bot&start=42", Links.telegramUri("https://t.me/pay_bot?start=42"))
        assertEquals("tg://join?invite=AbC-1", Links.telegramUri("https://t.me/+AbC-1"))
        assertEquals("tg://join?invite=XyZ", Links.telegramUri("https://telegram.me/joinchat/XyZ"))
        assertEquals("tg://resolve?domain=x_y", Links.telegramUri("tg://resolve?domain=x_y"))
    }

    @Test fun otherLinksStayAsTheyAre() {
        assertEquals(null, Links.telegramUri("https://example.com/sipar"))
        assertEquals(null, Links.telegramUri("https://t.me/"))
        assertEquals(null, Links.telegramUri("https://t.me/s/chan"))
        assertEquals(null, Links.telegramUri("not a link"))
    }
}
