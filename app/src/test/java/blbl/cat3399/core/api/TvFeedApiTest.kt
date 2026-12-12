package blbl.cat3399.core.api

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * The TV feed uses its own app signing; a regression breaks that source silently (every request
 * answers with a signature error), so it is pinned. Duration parsing is shared with the chart.
 */
class TvFeedApiTest {
    private val base =
        linkedMapOf(
            "appkey" to "4409e2ce8ffd12b8",
            "build" to "102801",
            "mobi_app" to "android_tv_yst",
            "platform" to "android",
            "ts" to "1700000000",
        )

    @Test
    fun sign_should_be_stable_and_order_independent() {
        val reversed = LinkedHashMap(base.entries.reversed().associate { it.key to it.value })
        assertEquals(TvFeedApi.sign(base), TvFeedApi.sign(reversed))
        assertEquals(32, TvFeedApi.sign(base).length)
        assertTrue(TvFeedApi.sign(base).all { it in "0123456789abcdef" })
    }

    @Test
    fun sign_should_change_with_any_parameter() {
        val other = LinkedHashMap(base).apply { put("ts", "1700000001") }
        assertNotEquals(TvFeedApi.sign(base), TvFeedApi.sign(other))
    }

    @Test
    fun parseDurationText_should_handle_minutes_hours_and_garbage() {
        assertEquals(0, TvFeedApi.parseDurationText(""))
        assertEquals(0, TvFeedApi.parseDurationText("abc"))
        assertEquals(251, TvFeedApi.parseDurationText("4:11"))
        assertEquals(44672, TvFeedApi.parseDurationText("12:24:32"))
        assertEquals(4005, TvFeedApi.parseDurationText("1:06:45"))
    }
}