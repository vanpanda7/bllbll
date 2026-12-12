package blbl.cat3399.feature.player

import blbl.cat3399.core.prefs.AppPrefs
import blbl.cat3399.core.prefs.PlayerPlaybackModes
import org.junit.Assert.assertEquals
import org.junit.Test

class PlayerQuickSettingsTest {
    @Test
    fun qualityKeepsDistinctFormatsAndFrameRates() {
        val labels = listOf(0, 80, 112, 116, 120, 125, 129, 126).map(::quickQualityLabel)
        assertEquals(listOf("默认", "1080P", "1080P+", "1080P60", "4K", "HDR", "HDR Vivid", "杜比视界"), labels)
    }

    @Test
    fun speedLabelKeepsFractionalSpeeds() {
        val labels = listOf(0.75f, 1f, 1.25f, 1.5f, 2.75f, 3f, 4f).map(::quickSpeedLabel)
        assertEquals(listOf("0.75×", "1×", "1.25×", "1.5×", "2.75×", "3×", "4×"), labels)
    }

    @Test
    fun speedMenuIncludesTheCurrentShortcutOrRestoredSpeedExactlyOnce() {
        val standard = PlaybackSettingChoices.playbackSpeeds
        assertEquals(standard, PlaybackSettingChoices.playbackSpeedsFor(1.5f))
        for (speed in listOf(0.25f, 1.1f, 3f, 4f)) {
            val choices = PlaybackSettingChoices.playbackSpeedsFor(speed)
            assertEquals((standard + speed).sorted(), choices)
            assertEquals(speed, choices[choices.indexOf(speed)])
        }
    }

    @Test
    fun modeLabelsDistinguishListPartsAndLegacyPlayback() {
        val codes = PlayerPlaybackModes.ordered + AppPrefs.PLAYER_PLAYBACK_MODE_PARTS_LIST_THEN_RECOMMEND
        assertEquals(codes.size, codes.map(::quickModeLabel).distinct().size)
        assertEquals("列表连播", quickModeLabel(AppPrefs.PLAYER_PLAYBACK_MODE_PAGE_LIST))
        assertEquals("合集连播", quickModeLabel(AppPrefs.PLAYER_PLAYBACK_MODE_PARTS_LIST))
        assertEquals("播完停留", quickModeLabel("unknown"))
    }
}
