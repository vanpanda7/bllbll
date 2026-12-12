package blbl.cat3399.core.util

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNull
import org.junit.Test

/**
 * VIP and paid content must be visually distinguishable on the index page: sharing one chip colour
 * means the user cannot tell them apart without reading the label.
 */
class PgcAccessBadgeTest {
    @Test
    fun vip_and_paid_should_have_different_colors() {
        val vip = pgcAccessBadgeColorOf("大会员")
        val paid = pgcAccessBadgeColorOf("付费")
        assertNotEquals(vip, paid)
        assertEquals(0xFFFB7299.toInt(), vip)
        assertEquals(0xFFFF7A00.toInt(), paid)
    }

    @Test
    fun paid_should_win_when_an_entry_has_several_badges() {
        assertEquals("付费", pgcAccessBadgeTextOf("大会员", "付费"))
        assertEquals(0xFFFF7A00.toInt(), pgcAccessBadgeColorOf("大会员", "付费"))
    }

    @Test
    fun text_should_normalise_to_the_known_kinds() {
        assertEquals("大会员", pgcAccessBadgeTextOf("大会员专享"))
        assertEquals("限免", pgcAccessBadgeTextOf("限免"))
        assertEquals("付费", pgcAccessBadgeTextOf("付费"))
        assertNull(pgcAccessBadgeTextOf("普通"))
        assertNull(pgcAccessBadgeTextOf(null, " "))
    }

    @Test
    fun exclusive_should_get_its_own_color_without_normalised_text() {
        assertEquals(0xFF4C8DFF.toInt(), pgcAccessBadgeColorOf("独家"))
        assertNull(pgcAccessBadgeTextOf("独家"))
    }
}