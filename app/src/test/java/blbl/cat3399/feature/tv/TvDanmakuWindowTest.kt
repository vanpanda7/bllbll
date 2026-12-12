package blbl.cat3399.feature.tv

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class TvDanmakuWindowTest {
    @Test
    fun longPlaylistFetchesOneSegmentThenPrefetchesNearBoundary() {
        val window = TvDanmakuWindow()
        val hour = 3_600_000L
        assertEquals(1, window.next(0L, hour))
        window.markLoaded(1)
        assertNull(window.next(12_000L, hour))
        assertNull(window.next(344_999L, hour))
        assertEquals(2, window.next(345_000L, hour))
        window.markLoaded(2)
        assertNull(window.next(360_000L, hour))
        assertNull(window.next(715_000L, 720_000L))
    }

    @Test
    fun jumpFromFullscreenFetchesOnlyDestinationAndDropsStaleSegments() {
        val window = TvDanmakuWindow()
        window.markLoaded(1)
        assertEquals(11, window.next(3_601_000L, 7_200_000L))
        assertEquals(3_240_000L..4_320_000L, window.markLoaded(11))
        assertNull(window.next(3_602_000L, 7_200_000L))
        assertEquals(1, window.next(0L, 7_200_000L))
        window.clear()
        assertEquals(11, window.next(3_601_000L, 7_200_000L))
    }
}
