package blbl.cat3399.feature.tv

import blbl.cat3399.core.api.video.AudioTrack
import blbl.cat3399.core.api.video.VideoAudioKind
import blbl.cat3399.core.api.video.VideoPlayStream
import blbl.cat3399.core.api.video.VideoSegmentBase
import blbl.cat3399.core.api.video.VideoTrack
import blbl.cat3399.core.api.video.VideoTrackInfo
import blbl.cat3399.feature.player.DashAudioKind
import blbl.cat3399.feature.player.DashSegmentBase
import blbl.cat3399.feature.player.DashTrackInfo
import blbl.cat3399.feature.player.Playable

/**
 * Minimal DASH picker for the embedded TV player.
 *
 * The main player has a much richer picker (codec preference, seamless quality switching, Dolby
 * fallbacks) that lives inside `PlayerActivity`. This one is deliberately small and pure so the
 * embedded preview can be unit tested and cannot drift into the player's fragile code path.
 */
internal object TvStreamPicker {
    /** Cap at 1080P: cheap TV boxes often cannot decode 4K even when the account allows it. */
    private const val MAX_PREFERRED_QN = 80

    private const val AVC_CODEC_ID = 7

    fun pick(stream: VideoPlayStream): Playable? {
        val videos = stream.dash?.videos.orEmpty().filter { it.urls.isNotEmpty() }
        if (videos.isNotEmpty()) {
            val video = chooseVideo(videos) ?: return null
            val audio = chooseAudio(stream.dash?.audios.orEmpty())
            if (audio == null) {
                return Playable.VideoOnly(
                    videoUrl = video.urls.first(),
                    videoUrlCandidates = video.urls,
                    videoMediaRequestProfile = video.mediaRequestProfile,
                    qn = video.qn,
                    codecid = video.codecid,
                    isDolbyVision = video.isDolbyVision,
                )
            }
            return Playable.Dash(
                videoUrl = video.urls.first(),
                audioUrl = audio.urls.first(),
                videoUrlCandidates = video.urls,
                audioUrlCandidates = audio.urls,
                videoMediaRequestProfile = video.mediaRequestProfile,
                audioMediaRequestProfile = audio.mediaRequestProfile,
                videoTrackInfo = video.info.toDashTrackInfo(),
                audioTrackInfo = audio.info.toDashTrackInfo(),
                qn = video.qn,
                codecid = video.codecid,
                audioId = audio.id,
                audioKind = audio.kind.toDashAudioKind(),
                isDolbyVision = video.isDolbyVision,
            )
        }

        val progressive = stream.progressive.firstOrNull { it.urls.isNotEmpty() } ?: return null
        return Playable.Progressive(
            url = progressive.urls.first(),
            urlCandidates = progressive.urls,
            mediaRequestProfile = progressive.mediaRequestProfile,
        )
    }

    /** Highest quality at or below the cap, preferring AVC which decodes on almost anything. */
    internal fun chooseVideo(videos: List<VideoTrack>): VideoTrack? {
        val usable = videos.filter { it.urls.isNotEmpty() }
        if (usable.isEmpty()) return null
        val capped = usable.filter { it.qn > 0 && it.qn <= MAX_PREFERRED_QN }
        val pool = capped.ifEmpty { usable }
        val bestQn = pool.maxOf { it.qn }
        val atBest = pool.filter { it.qn == bestQn }
        return atBest.firstOrNull { it.codecid == AVC_CODEC_ID } ?: atBest.firstOrNull()
    }

    /**
     * Prefer the normal mix over Dolby/FLAC, then the *lightest* track.
     *
     * Deliberately the lowest bitrate: the preview window only needs intelligible sound, and a
     * heavy track (high-bitrate or multichannel) makes low-end TV boxes underrun, which is heard
     * as crackling/popping rather than as a dropped frame. The full-screen player keeps the
     * quality the user actually configured.
     */
    internal fun chooseAudio(audios: List<AudioTrack>): AudioTrack? {
        val usable = audios.filter { it.urls.isNotEmpty() }
        if (usable.isEmpty()) return null
        val normal = usable.filter { it.kind == VideoAudioKind.NORMAL }
        val pool = normal.ifEmpty { usable }
        return pool.minByOrNull { it.info.bandwidth ?: Long.MAX_VALUE } ?: pool.first()
    }

    /** One-line description of what was picked, for the embedded player's diagnostics. */
    internal fun describe(playable: Playable): String =
        when (playable) {
            is Playable.Dash ->
                "dash qn=${playable.qn} codec=${playable.codecid} " +
                    "audio=${playable.audioKind}/${playable.audioTrackInfo.codecs}@${playable.audioTrackInfo.bandwidth}"
            is Playable.VideoOnly -> "video-only qn=${playable.qn} codec=${playable.codecid} (no audio track)"
            is Playable.Progressive -> "progressive"
        }
}

internal fun VideoTrackInfo.toDashTrackInfo(): DashTrackInfo =
    DashTrackInfo(
        mimeType = mimeType,
        codecs = codecs,
        bandwidth = bandwidth,
        width = width,
        height = height,
        frameRate = frameRate,
        segmentBase = segmentBase?.toDashSegmentBase(),
    )

internal fun VideoSegmentBase.toDashSegmentBase(): DashSegmentBase =
    DashSegmentBase(initialization = initialization, indexRange = indexRange)

internal fun VideoAudioKind.toDashAudioKind(): DashAudioKind =
    when (this) {
        VideoAudioKind.NORMAL -> DashAudioKind.NORMAL
        VideoAudioKind.DOLBY -> DashAudioKind.DOLBY
        VideoAudioKind.FLAC -> DashAudioKind.FLAC
    }
