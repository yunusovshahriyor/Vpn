package tj.sipar.vpn

import org.junit.Assert.assertEquals
import org.junit.Test
import tj.sipar.vpn.api.Announcement
import tj.sipar.vpn.notify.NewsCheck

class NewsCheckTest {
    private fun a(id: Long, push: Boolean) = Announcement(id, "T$id", "", "", "", push)

    @Test fun onlyPushNotSeenOldestFirst() {
        val all = listOf(a(5, true), a(4, false), a(3, true), a(2, true))
        assertEquals(listOf(2L, 5L), NewsCheck.toNotify(all, setOf("3")).map { it.id })
        assertEquals(emptyList<Long>(), NewsCheck.toNotify(all, setOf("2", "3", "5")).map { it.id })
    }
}
