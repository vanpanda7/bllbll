package blbl.cat3399.core.theme

import blbl.cat3399.core.prefs.AppPrefs
import org.junit.Assert.assertEquals
import org.junit.Assert.assertThrows
import org.junit.Test

class BackdropSizingTest {
    @Test
    fun scalesLargePhotosWithoutStretchingOrEnlargingSmallImages() {
        assertEquals(1920 to 1080, BackdropSizing.target(7680, 4320))
        assertEquals(1080 to 1440, BackdropSizing.target(3024, 4032))
        assertEquals(1080 to 1080, BackdropSizing.target(4096, 4096))
        assertEquals(1920 to 864, BackdropSizing.target(3200, 1440))
        assertEquals(600 to 400, BackdropSizing.target(600, 400))
        assertThrows(IllegalArgumentException::class.java) { BackdropSizing.target(-1, 0) }
    }

    @Test
    fun transparencyAffectsOnlyImageAlphaAndHasPredictableEndpoints() {
        assertEquals(255, BackdropSizing.alpha(-5))
        assertEquals(255, BackdropSizing.alpha(0))
        assertEquals(128, BackdropSizing.alpha(50))
        assertEquals(64, BackdropSizing.alpha(75))
        assertEquals(0, BackdropSizing.alpha(100))
        assertEquals(0, BackdropSizing.alpha(150))
    }

    @Test
    fun mintSurvivesPrefsNormalizationWithoutChangingTheFallback() {
        assertEquals("mint", AppPrefs.normalizeThemePreset("mint"))
        assertEquals("default", AppPrefs.normalizeThemePreset(null))
        assertEquals("default", AppPrefs.normalizeThemePreset("unknown"))
        assertEquals("tv_pink", AppPrefs.normalizeThemePreset("tv_pink"))
    }
}
