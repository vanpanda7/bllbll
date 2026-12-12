package blbl.cat3399.feature.tv

import android.content.Context
import androidx.media3.common.Player
import androidx.media3.ui.PlayerView
import blbl.cat3399.core.api.BiliApi
import blbl.cat3399.core.api.video.VideoPlayKind
import blbl.cat3399.core.api.video.VideoPlayRequest
import blbl.cat3399.core.log.AppLog
import blbl.cat3399.core.net.BiliClient
import blbl.cat3399.feature.player.danmaku.DanmakuConfig
import blbl.cat3399.feature.player.danmaku.DanmakuFontWeight
import blbl.cat3399.feature.player.danmaku.DanmakuLaneDensity
import blbl.cat3399.feature.player.danmaku.DanmakuSessionSettings
import blbl.cat3399.feature.player.danmaku.DanmakuView
import blbl.cat3399.feature.player.engine.BlblPlayerEngine
import blbl.cat3399.feature.player.engine.ExoPlayerEngine
import blbl.cat3399.feature.player.engine.PlaybackSource
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/**
 * Small self-contained player used by the TV first screen.
 *
 * Only exposes what that page needs (play by aid, toggle, release). Stream resolution is done here
 * so the page never touches `PlayerActivity`'s startup pipeline.
 */
internal class TvEmbeddedPlayer(
    context: Context,
    private val playerView: PlayerView,
    private val danmakuView: DanmakuView,
) {
    private val appContext: Context = context.applicationContext
    private val engine: ExoPlayerEngine = ExoPlayerEngine(appContext)
    private var loadJob: Job? = null
    private var loadToken: Int = 0
    private var danmakuJob: Job? = null
    private val danmakuWindow = TvDanmakuWindow()
    private var danmakuCid: Long? = null
    private var interruptedLoad: (() -> Unit)? = null
    private var playRequested = false
    private var released: Boolean = false
    private var danmakuConfig: DanmakuConfig? = null

    /** Real bvid resolved for the current video; used to hand off to the full-screen player. */
    @Volatile
    var resolvedBvid: String? = null
        private set

    var onPlayingChanged: ((Boolean) -> Unit)? = null
    var onError: ((String) -> Unit)? = null

    /** Called once when the current video plays to its end. */
    var onEnded: (() -> Unit)? = null

    init {
        playerView.player = engine.exoPlayer
        playerView.useController = false
        setupDanmaku()
        engine.addListener(
            object : BlblPlayerEngine.Listener {
                override fun onIsPlayingChanged(isPlaying: Boolean) {
                    onPlayingChanged?.invoke(isPlaying)
                }

                override fun onPlaybackStateChanged(playbackState: Int) {
                    if (playbackState == Player.STATE_ENDED) onEnded?.invoke()
                }

                override fun onPlayerError(error: Throwable) {
                    AppLog.w(TAG, "embedded playback failed", error)
                    onError?.invoke(error.message ?: error.javaClass.simpleName)
                }
            },
        )
    }

    fun play(
        aid: Long,
        cid: Long?,
        bvid: String? = null,
        scope: CoroutineScope,
        startPlaying: Boolean = true,
    ) {
        if (released) return
        if (aid <= 0L && bvid.isNullOrBlank()) return
        loadJob?.cancel()
        val token = ++loadToken
        resolvedBvid = null
        playRequested = startPlaying
        engine.stop()
        danmakuJob?.cancel()
        danmakuCid = null
        danmakuWindow.clear()
        danmakuView.setDanmakus(emptyList())
        interruptedLoad = { play(aid, cid, bvid, scope, startPlaying = playRequested) }
        loadJob =
            scope.launch {
                try {
                    // playurl needs both a bvid and a cid. Search-sourced cards carry only a bvid,
                    // so the catalogue detail API fills in whatever is missing.
                    val needsDetail = bvid.isNullOrBlank() || cid == null || cid <= 0L
                    val detail =
                        if (needsDetail && aid > 0L) {
                            BiliApi.videoDetail(aid)
                        } else {
                            null
                        }
                    ensureActive()
                    val playableBvid =
                        bvid?.takeIf { it.isNotBlank() }
                            ?: detail?.bvid?.trim()?.takeIf { it.isNotBlank() }
                    val playableCid = cid?.takeIf { it > 0L } ?: detail?.cid?.takeIf { it > 0L }
                    if (playableBvid == null || playableCid == null) {
                        onError?.invoke("无法解析播放信息")
                        return@launch
                    }
                    resolvedBvid = playableBvid
                    val stream =
                        BiliApi.playUrl(
                            VideoPlayRequest(
                                kind = VideoPlayKind.UGC,
                                bvid = playableBvid,
                                aid = aid.takeIf { it > 0L },
                                cid = playableCid,
                                qn = EMBEDDED_QN,
                                fnval = EMBEDDED_FNVAL,
                            ),
                        )
                    if (token != loadToken) return@launch
                    val playable = TvStreamPicker.pick(stream)
                    if (playable == null) {
                        onError?.invoke("没有可用的播放地址")
                        return@launch
                    }
                    AppLog.d(TAG, "pick ${TvStreamPicker.describe(playable)}")
                    engine.setSource(
                        PlaybackSource.Vod(
                            playable = playable,
                            subtitle = null,
                            durationMs = stream.durationMs,
                            initialPositionMs = 0L,
                        ),
                    )
                    engine.playWhenReady = playRequested
                    engine.prepare()
                    danmakuCid = playableCid
                } catch (t: Throwable) {
                    if (t is CancellationException) throw t
                    AppLog.w(TAG, "resolve playable failed aid=$aid cid=$cid", t)
                    onError?.invoke(t.message ?: t.javaClass.simpleName)
                } finally {
                    if (token == loadToken) interruptedLoad = null
                }
            }
    }

    val positionMs: Long
        get() = if (interruptedLoad != null) 0L else runCatching { engine.currentPosition }.getOrDefault(0L)

    val durationMs: Long
        get() = if (interruptedLoad != null) 0L else runCatching { engine.duration }.getOrDefault(0L)

    fun togglePlayPause() {
        // isPlaying is false while buffering, even when playback is already requested.
        if (playRequested) pause() else play()
    }

    fun pause() {
        playRequested = false
        runCatching { engine.pause() }
    }

    fun play() {
        playRequested = true
        if (interruptedLoad == null) runCatching { engine.play() }
    }

    /**
     * Stops this player while the page is not visible.
     *
     * Without this the embedded player keeps decoding (and rendering audio) underneath the
     * full-screen PlayerActivity, which shows up as two videos playing at once.
     */
    fun pauseForBackground() {
        // A late playUrl must not start audio underneath another page or the full player.
        if (loadJob?.isActive == true) {
            loadToken++
            loadJob?.cancel()
        }
        danmakuJob?.cancel()
        if (engine.playWhenReady) engine.pause()
    }

    /** Resumes playback that [pauseForBackground] stopped, e.g. after returning from full screen. */
    fun resumeIfWasPlaying() {
        danmakuConfig = readDanmakuConfig()
        danmakuView.invalidate()
        interruptedLoad?.let { retry ->
            retry()
            return
        }
        if (playRequested) engine.play()
    }

    /** Moves playback to [positionMs], used when the full-screen player reports back. */
    fun seekTo(positionMs: Long) {
        if (positionMs <= 0L) return
        runCatching { engine.seekTo(positionMs) }
    }

    fun release() {
        if (released) return
        released = true
        loadToken++
        interruptedLoad = null
        danmakuJob?.cancel()
        loadJob?.cancel()
        loadJob = null
        // Stop and detach the surface before releasing: releasing a player that is still attached
        // to a live SurfaceView can block the main thread on some TV chipsets.
        AppLog.d(TAG, "release: stop")
        runCatching { engine.exoPlayer.stop() }
        runCatching { engine.exoPlayer.clearVideoSurface() }
        runCatching { danmakuView.setDanmakus(emptyList()) }
        playerView.player = null
        AppLog.d(TAG, "release: engine")
        runCatching { engine.release() }
        AppLog.d(TAG, "release: done")
    }

    // ---------------------------------------------------------------- danmaku

    private fun setupDanmaku() {
        danmakuView.setPositionProvider { engine.currentPosition }
        danmakuView.setIsPlayingProvider { engine.isPlaying }
        danmakuView.setPlaybackSpeedProvider { engine.playbackSpeed }
        danmakuView.setConfigProvider { danmakuConfig ?: readDanmakuConfig().also { danmakuConfig = it } }
    }

    private fun readDanmakuConfig(): DanmakuConfig {
        val prefs = BiliClient.prefs
        return DanmakuSessionSettings(
            enabled = prefs.danmakuEnabled,
            opacity = prefs.danmakuOpacity,
            textSizeSp = prefs.danmakuTextSizeSp,
            fontWeight = DanmakuFontWeight.fromPrefValue(prefs.danmakuFontWeight),
            strokeWidthPx = prefs.danmakuStrokeWidthPx,
            speedLevel = prefs.danmakuSpeed,
            area = prefs.danmakuArea,
            laneDensity = DanmakuLaneDensity.fromPrefValue(prefs.danmakuLaneDensity),
        ).toConfig()
    }

    fun updateDanmaku(scope: CoroutineScope, positionMs: Long, durationMs: Long) {
        val cid = danmakuCid ?: return
        if (danmakuConfig?.enabled != true || !engine.isPlaying || danmakuJob?.isActive == true) return
        val segment = danmakuWindow.next(positionMs, durationMs) ?: return
        danmakuJob = scope.launch {
            val items = try {
                withContext(Dispatchers.IO) { BiliApi.dmSeg(cid, segment) }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                // A failed segment should not cause requests every progress tick.
                emptyList()
            }
            ensureActive()
            danmakuWindow.markLoaded(segment)?.let { keep ->
                danmakuView.trimToTimeRange(keep.first, keep.last)
            }
            if (items.isNotEmpty()) {
                // Sorting is already performed on DanmakuPlayer's action thread.
                danmakuView.appendDanmakus(items)
                if (danmakuWindow.segmentAt(engine.currentPosition) == segment) {
                    danmakuView.notifySeek(engine.currentPosition)
                }
            }
        }
    }

    private companion object {
        private const val TAG = "TvEmbeddedPlayer"

        // 1080P cap + DASH-enabled fnval; matches what a TV box can comfortably decode.
        private const val EMBEDDED_QN = 80
        private const val EMBEDDED_FNVAL = 16
    }
}
