package tj.sipar.vpn

import org.junit.Assert.assertEquals
import org.junit.Test
import tj.sipar.vpn.notify.PremiumReminder

class PremiumReminderTest {
    private val day = 24 * 60 * 60 * 1000L

    @Test fun remindsThreeDaysOneDayAndAtTheEnd() {
        val now = 1_700_000_000_000L
        val until = (now + 7 * day) / 1000
        assertEquals(listOf(3 to until * 1000 - 3 * day, 1 to until * 1000 - day, 0 to until * 1000), PremiumReminder.due(until, now))
    }

    @Test fun skipsReminderTimesAlreadyPast() {
        val now = 1_700_000_000_000L
        val until = (now + 2 * day) / 1000 // a 3-day invite bonus seen a day later
        assertEquals(listOf(1, 0), PremiumReminder.due(until, now).map { it.first })
        assertEquals(emptyList<Pair<Int, Long>>(), PremiumReminder.due(now / 1000 - 1, now))
    }
}
