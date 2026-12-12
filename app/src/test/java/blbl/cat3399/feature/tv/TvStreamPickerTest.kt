package blbl.cat3399.feature.tv

import blbl.cat3399.core.api.video.AudioTrack
import blbl.cat3399.core.api.video.VideoAudioKind
import blbl.cat3399.core.api.video.VideoTrack
import blbl.cat3399.core.api.video.VideoTrackInfo
import org.junit.Assert.assertEquals
import org.junit.Test

/**
 * Picking the wrong stream here means either a black picture (4K on a weak box) or "no audio"
 * (Dolby-only track on a device without the decoder), so the rules are pinned.
 */
class TvStreamPickerTest {
    private fun video(
        qn: Int,
        codecid: Int = 7,
    ) = VideoTrack(
        qn = qn,
        codecid = codecid,
        urls = listOf("https://example/v$qn"),
        info = info(qn.toLong() * 1_000L),
        isDolbyVision = false,
    )

    private fun audio(
        id: Int,
        kind: VideoAudioKind = VideoAudioKind.NORMAL,
        bandwidth: Long = 64_000L,
    ) = AudioTrack(
        id = id,
        kind = kind,
        urls = listOf("https://example/a$id"),
        info = info(bandwidth),
    )

    private fun info(bandwidth: Long) =
        VideoTrackInfo(
            mimeType = "video/mp4",
            codecs = "avc1",
            bandwidth = bandwidth,
            width = 1920,
            height = 1080,
            frameRate = "30",
            segmentBase = null,
        )

    @Test
    fun chooseVideo_should_cap_at_1080p_when_higher_qualities_exist() {
        val picked = TvStreamPicker.chooseVideo(listOf(video(120), video(80), video(64)))
        assertEquals(80, picked?.qn)
    }

    @Test
    fun chooseVideo_should_still_pick_something_when_everything_exceeds_the_cap() {
        val picked = TvStreamPicker.chooseVideo(listOf(video(120), video(116)))
        assertEquals(120, picked?.qn)
    }

    @Test
    fun chooseVideo_should_prefer_avc_on_the_same_quality() {
        val picked = TvStreamPicker.chooseVideo(listOf(video(80, codecid = 12), video(80, codecid = 7)))
        assertEquals(7, picked?.codecid)
    }

    @Test
    fun chooseVideo_should_ignore_tracks_without_urls() {
        val empty = video(120).copy(urls = emptyList())
        val picked = TvStreamPicker.chooseVideo(listOf(empty, video(64)))
        assertEquals(64, picked?.qn)
    }

    @Test
    fun chooseAudio_should_prefer_the_normal_mix_over_dolby() {
        val picked =
            TvStreamPicker.chooseAudio(
                listOf(
                    audio(1, kind = VideoAudioKind.DOLBY, bandwidth = 1_000_000L),
                    audio(2, kind = VideoAudioKind.NORMAL, bandwidth = 128_000L),
                ),
            )
        assertEquals(2, picked?.id)
    }

    @Test
    fun chooseAudio_should_pick_the_lightest_normal_track() {
        val picked =
            TvStreamPicker.chooseAudio(
                listOf(
                    audio(1, bandwidth = 320_000L),
                    audio(2, bandwidth = 64_000L),
                    audio(3, bandwidth = 192_000L),
                ),
            )
        assertEquals(2, picked?.id)
    }

    @Test
    fun chooseAudio_should_fall_back_to_the_lightest_when_only_special_mixes_exist() {
        val picked =
            TvStreamPicker.chooseAudio(
                listOf(
                    audio(1, kind = VideoAudioKind.FLAC, bandwidth = 900_000L),
                    audio(2, kind = VideoAudioKind.DOLBY, bandwidth = 400_000L),
                ),
            )
        assertEquals(2, picked?.id)
    }

    @Test
    fun chooseAudio_should_return_null_when_nothing_is_usable() {
        assertEquals(null, TvStreamPicker.chooseAudio(emptyList()))
        assertEquals(null, TvStreamPicker.chooseAudio(listOf(audio(1).copy(urls = emptyList()))))
    }
}
