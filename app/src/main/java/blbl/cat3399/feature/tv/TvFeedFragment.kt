package blbl.cat3399.feature.tv

import android.content.Intent
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.RectF
import android.os.Bundle
import android.view.KeyEvent
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import androidx.fragment.app.Fragment
import androidx.lifecycle.lifecycleScope
import androidx.recyclerview.widget.RecyclerView
import androidx.recyclerview.widget.SimpleItemAnimator
import androidx.recyclerview.widget.StaggeredGridLayoutManager
import blbl.cat3399.R
import blbl.cat3399.core.api.TvFeedApi
import blbl.cat3399.core.log.AppLog
import blbl.cat3399.core.model.VideoCard
import blbl.cat3399.core.net.BiliClient
import blbl.cat3399.core.ui.AppToast
import blbl.cat3399.core.ui.DpadGridController
import blbl.cat3399.core.ui.FocusTreeUtils
import blbl.cat3399.core.ui.MainKeyHandler
import blbl.cat3399.core.ui.TabContentSwitchFocusHost
import blbl.cat3399.core.ui.ThemeColor
import blbl.cat3399.databinding.FragmentTvFeedBinding
import blbl.cat3399.feature.player.PlaybackHandoff
import blbl.cat3399.feature.player.PlayerActivity
import blbl.cat3399.feature.video.VideoCardAdapter
import blbl.cat3399.ui.RefreshKeyHandler
import blbl.cat3399.ui.BackPressHandler
import blbl.cat3399.ui.SidebarFocusHost
import blbl.cat3399.ui.SidebarNavAdapter
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch

/**
 * TV first screen: a video starts playing on the left the moment the page opens, with the pushed
 * recommendation feed flowing down a single column on the right.
 *
 * See handleMainKey for picture and list controls.
 */
class TvFeedFragment : Fragment(), RefreshKeyHandler, TabContentSwitchFocusHost, MainKeyHandler, BackPressHandler {
    private var _binding: FragmentTvFeedBinding? = null
    private val binding get() = _binding!!

    private lateinit var adapter: VideoCardAdapter
    private var dpadGridController: DpadGridController? = null
    private var embeddedPlayer: TvEmbeddedPlayer? = null

    private val cards = ArrayList<VideoCard>()
    private val loadedKeys = HashSet<String>()
    private var currentIndex: Int = -1
    private var nextIdx: Int = 0
    private var isLoading: Boolean = false
    private var endReached: Boolean = false
    private var requestToken: Int = 0
    private var initialLoadStarted: Boolean = false
    private var initialFocusApplied: Boolean = false
    private var openingFullScreen: Boolean = false
    private var autoAdvancePending: Boolean = false
    private var appliedSource: String = ""
    private var progressJob: Job? = null
    private var feedJob: Job? = null
    private val remoteKeys = TvRemoteKeys()

    override fun onCreateView(
        inflater: LayoutInflater,
        container: ViewGroup?,
        savedInstanceState: Bundle?,
    ): View {
        _binding = FragmentTvFeedBinding.inflate(inflater, container, false)
        return binding.root
    }

    override fun onViewCreated(view: View, savedInstanceState: Bundle?) {
        super.onViewCreated(view, savedInstanceState)
        if (!::adapter.isInitialized) {
            adapter =
                VideoCardAdapter(
                    compact = true,
                    onClick = { card, _ -> playCard(card) },
                    onLongClick = { card, _ ->
                        openFullPlayer(card)
                        true
                    },
                )
        }
        binding.recycler.adapter = adapter
        binding.recycler.addItemDecoration(PlayingHighlightDecoration())
        binding.recycler.layoutManager = StaggeredGridLayoutManager(1, StaggeredGridLayoutManager.VERTICAL)
        (binding.recycler.itemAnimator as? SimpleItemAnimator)?.supportsChangeAnimations = false
        binding.recycler.clearOnScrollListeners()
        binding.recycler.addOnScrollListener(
            object : RecyclerView.OnScrollListener() {
                override fun onScrolled(recyclerView: RecyclerView, dx: Int, dy: Int) {
                    if (dy <= 0) return
                    if (isLoading || endReached) return
                    val layoutManager = recyclerView.layoutManager as? StaggeredGridLayoutManager ?: return
                    val last = layoutManager.findLastVisibleItemPositions(null).maxOrNull() ?: return
                    val total = adapter.itemCount
                    if (total <= 0) return
                    if (total - last - 1 <= 3) loadNextPage()
                }
            },
        )

        dpadGridController?.release()
        dpadGridController =
            DpadGridController(
                recyclerView = binding.recycler,
                callbacks =
                    object : DpadGridController.Callbacks {
                        override fun onTopEdge(): Boolean = false

                        override fun onLeftEdge(): Boolean = focusPlayer()

                        override fun onRightEdge() = Unit

                        override fun canLoadMore(): Boolean = !endReached

                        override fun loadMore() {
                            loadNextPage()
                        }
                    },
                config = DpadGridController.Config(isEnabled = { _binding != null && isResumed }),
            ).also { it.install() }

        setupPlayer()
    }

    private fun setupPlayer() {
        val player =
            TvEmbeddedPlayer(requireContext(), binding.playerView, binding.danmakuView).also {
                embeddedPlayer = it
            }
        player.onError = { message ->
            context?.let { AppToast.show(it, "播放失败：$message") }
        }
        player.onEnded = { playNextAfterEnded() }
        player.onPlayingChanged = { playing ->
            if (isResumed && _binding != null) {
                if (playing) startProgressUpdates() else {
                    progressJob?.cancel()
                    updateProgressUi()
                }
            }
        }
        // Touch: tapping the picture goes full screen (the remote uses OK, handled at Activity level).
        binding.playerView.setOnClickListener { openCurrentFullScreen() }
        binding.playerView.requestFocus()
    }

    /**
     * Back leaves this page instead of dead-ending on "press again to exit".
     *
     * The TV page is itself a selectable launch page; when it *is* the launch page the stock
     * handler only offers the exit flow, so there was no way to reach any other page.
     */
    override fun handleBackPressed(): Boolean {
        if (!isResumed) return false
        val b = _binding ?: return false
        AppLog.d("TvFeed", "back: focusInFeed=${isFocusInFeed(b)}")
        // One step out of the list first, then out of the page.
        if (isFocusInFeed(b)) {
            focusPlayer()
            return true
        }
        return (activity as? SidebarFocusHost)?.requestSelectRootNav(SidebarNavAdapter.ID_HOME) ?: false
    }

    private fun isFocusInFeed(b: FragmentTvFeedBinding): Boolean {
        val focused = activity?.currentFocus ?: return false
        return FocusTreeUtils.isDescendantOf(focused, b.recycler)
    }

    /**
     * Remote keys drive playback directly, without having to focus a card first.
     *
     * On the picture: UP/LEFT = previous, DOWN/RIGHT = next, OK = full screen, hold RIGHT = move the
     * focus into the list, hold LEFT = back to the sidebar.
     * Inside the list: the D-pad navigates normally and LEFT returns to the picture.
     * Play/pause keys work from anywhere on the page.
     */
    override fun handleMainKey(
        keyCode: Int,
        event: KeyEvent,
    ): Boolean {
        val b = _binding ?: return false
        if (!isResumed) return false
        val action = remoteKeys.resolve(
            key = keyCode,
            down = event.action == KeyEvent.ACTION_DOWN,
            repeated = event.repeatCount > 0,
            cancelled = event.isCanceled,
            inList = isFocusInFeed(b),
        )
        when (action) {
            TvRemoteKeys.Action.Pass -> return false
            TvRemoteKeys.Action.Consume -> Unit
            TvRemoteKeys.Action.Previous -> playRelative(-1)
            TvRemoteKeys.Action.Next -> playRelative(1)
            TvRemoteKeys.Action.Player -> focusPlayer()
            TvRemoteKeys.Action.List -> focusFeed()
            TvRemoteKeys.Action.Sidebar -> (activity as? SidebarFocusHost)?.requestFocusSidebarSelectedNav()
            TvRemoteKeys.Action.FullScreen -> openCurrentFullScreen()
            TvRemoteKeys.Action.Toggle -> embeddedPlayer?.togglePlayPause()
            TvRemoteKeys.Action.Play -> embeddedPlayer?.play()
            TvRemoteKeys.Action.Pause -> embeddedPlayer?.pause()
        }
        return true
    }

    override fun onResume() {
        super.onResume()
        if (!initialLoadStarted || appliedSource != BiliClient.prefs.tvFeedSource) {
            initialLoadStarted = true
            reload()
        } else if (autoAdvancePending) {
            loadNextPage()
        }
        // Re-arm on every resume until the picture actually owns the focus: the first scheduling
        // can happen on a view that is about to be recreated.
        scheduleInitialPlayerFocus()
        applyHandoffPosition()
        updateProgressUi()
    }

    /**
     * Continues from where the full-screen player stopped, so the preview never jumps back.
     * See [PlaybackHandoff] for why this does not use an activity result.
     */
    private fun applyHandoffPosition() {
        val player = embeddedPlayer ?: return
        val card = cards.getOrNull(currentIndex)
        val position =
            PlaybackHandoff.consumeFor(
                bvid = player.resolvedBvid.orEmpty(),
                cid = card?.cid ?: -1L,
            )
        if (position != null) {
            AppLog.d("TvFeed", "handoff seek=$position")
            player.seekTo(position)
        }
        player.resumeIfWasPlaying()
    }

    override fun onPause() {
        remoteKeys.reset()
        // Cached roots stay STARTED. Their view lifecycle scopes are not cancelled by hide().
        progressJob?.cancel()
        progressJob = null
        if (feedJob?.isActive == true) {
            requestToken++
            feedJob?.cancel()
            isLoading = false
            if (cards.isEmpty()) initialLoadStarted = false
        }
        // The embedded player must not keep playing underneath the full-screen player.
        embeddedPlayer?.pauseForBackground()
        super.onPause()
    }

    override fun onDestroyView() {
        requestToken++
        initialLoadStarted = false
        initialFocusApplied = false
        openingFullScreen = false
        cards.clear()
        currentIndex = -1
        adapter.submit(emptyList())
        dpadGridController?.release()
        dpadGridController = null
        embeddedPlayer?.release()
        embeddedPlayer = null
        _binding?.recycler?.adapter = null
        _binding = null
        super.onDestroyView()
    }

    override fun handleRefreshKey(): Boolean {
        if (_binding == null || !isResumed) return false
        reload()
        return true
    }

    /** Entry target for the sidebar: the picture, not the list. */
    override fun requestFocusCurrentPagePrimaryItemFromContentSwitch(): Boolean = focusPlayer()

    // ---------------------------------------------------------------- feed loading

    private fun reload() {
        feedJob?.cancel()
        val token = ++requestToken
        val source = BiliClient.prefs.tvFeedSource
        isLoading = true
        autoAdvancePending = false

        feedJob = viewLifecycleOwner.lifecycleScope.launch {
            try {
                val first = TvFeedApi.homeFeed(page = 0)
                if (token != requestToken) return@launch
                if (first.isEmpty()) {
                    if (cards.isEmpty()) initialLoadStarted = false
                    context?.let { AppToast.show(it, getString(R.string.error_load_retry)) }
                    return@launch
                }
                appliedSource = source
                initialLoadStarted = true
                loadedKeys.clear()
                nextIdx = 1
                endReached = false
                applyCards(first, isFirstPage = true)
            } catch (t: Throwable) {
                if (t is CancellationException) throw t
                if (cards.isEmpty()) initialLoadStarted = false
                AppLog.e("TvFeed", "reload failed", t)
                context?.let { AppToast.show(it, getString(R.string.error_load_retry)) }
            } finally {
                if (token == requestToken) isLoading = false
            }
        }
    }

    private fun loadNextPage() {
        if (isLoading || endReached || !isResumed || _binding == null || cards.isEmpty()) return
        if (appliedSource != BiliClient.prefs.tvFeedSource) return
        val token = requestToken
        val idx = nextIdx
        isLoading = true
        feedJob = viewLifecycleOwner.lifecycleScope.launch {
            try {
                val page = TvFeedApi.homeFeed(page = idx)
                if (token != requestToken) return@launch
                if (page.isEmpty()) {
                    endReached = true
                    autoAdvancePending = false
                    return@launch
                }
                nextIdx = idx + 1
                applyCards(page, isFirstPage = false)
            } catch (t: Throwable) {
                if (t is CancellationException) throw t
                autoAdvancePending = false
                AppLog.w("TvFeed", "loadNextPage failed idx=$idx", t)
            } finally {
                if (token == requestToken) isLoading = false
            }
        }
    }

    private fun applyCards(page: List<VideoCard>, isFirstPage: Boolean) {
        val fresh = page.filter { loadedKeys.add(it.stableKey()) }
        if (fresh.isEmpty()) return
        if (isFirstPage) {
            cards.clear()
            cards.addAll(fresh)
            adapter.submit(fresh)
            // First screen: start playing immediately.
            playAt(0)
            // The video is already playing, so the picture should own the remote from the start
            // instead of the sidebar.
            scheduleInitialPlayerFocus()
        } else {
            cards.addAll(fresh)
            adapter.append(fresh)
        }
        // A video may have ended while the next page was still loading.
        if (autoAdvancePending) {
            autoAdvancePending = false
            val next = currentIndex + 1
            if (next < cards.size) playAt(next)
        }
    }

    /**
     * Auto-advance: finishing a video continues down the recommendation feed.
     *
     * If the loaded cards run out, the next page is requested and the continuation happens once it
     * arrives (see [applyCards]).
     */
    private fun playNextAfterEnded() {
        if (!isResumed) return
        val next = currentIndex + 1
        AppLog.d("TvFeed", "ended next=$next total=${cards.size} endReached=$endReached loading=$isLoading")
        if (next < cards.size) {
            playAt(next)
            return
        }
        if (endReached) return
        autoAdvancePending = true
        if (isLoading) return
        loadNextPage()
    }

    private fun ensurePlayerFocusIfNeeded() {
        val b = _binding ?: return
        if (!isResumed) return
        val focused = activity?.currentFocus
        if (focused != null && FocusTreeUtils.isDescendantOf(focused, b.root)) return
        b.playerView.requestFocus()
    }

    /**
     * Moves the initial focus onto the picture.
     *
     * MainActivity focuses the sidebar when a root page is shown, and it may do so a frame or two
     * after the page resumes, so this retries briefly and then gives up (never stealing focus once
     * the user has started navigating).
     */
    private fun scheduleInitialPlayerFocus() {
        if (initialFocusApplied) return
        val rootView = _binding?.root ?: return
        for (delayMs in INITIAL_FOCUS_RETRY_DELAYS_MS) {
            rootView.postDelayed(
                {
                    if (initialFocusApplied) return@postDelayed
                    val b = _binding ?: return@postDelayed
                    if (!isResumed) return@postDelayed
                    // Only count it as done once focus actually stuck inside this page: the
                    // Activity runs its own initial-focus pass and would otherwise win the race.
                    val focused = activity?.currentFocus
                    if (focused != null && FocusTreeUtils.isDescendantOf(focused, b.root)) {
                        initialFocusApplied = true
                        return@postDelayed
                    }
                    b.playerView.requestFocus()
                },
                delayMs,
            )
        }
    }

    // ---------------------------------------------------------------- playback

    private fun playCard(card: VideoCard) {
        val index = cards.indexOfFirst { it.stableKey() == card.stableKey() }
        if (index >= 0) playAt(index) else openFullPlayer(card)
    }

    private fun playRelative(delta: Int) {
        if (cards.isEmpty()) return
        val base = if (currentIndex >= 0) currentIndex else 0
        val next = base + delta
        if (next in cards.indices) playAt(next)
        else if (next >= cards.size) playNextAfterEnded()
    }

    private fun playAt(index: Int) {
        val card = cards.getOrNull(index) ?: return
        autoAdvancePending = false
        val aid = card.aid?.takeIf { it > 0L }
        if (aid == null) {
            openFullPlayer(card)
            return
        }
        currentIndex = index
        _binding?.recycler?.scrollToPosition(index)
        _binding?.recycler?.invalidate()
        embeddedPlayer?.play(
            aid = aid,
            cid = card.cid,
            bvid = card.bvid.takeIf { it.isNotBlank() },
            scope = viewLifecycleOwner.lifecycleScope,
        )
    }

    private fun openFullPlayer(card: VideoCard, startPositionMs: Long = 0L) {
        if (!isAdded) return
        val intent = Intent(requireContext(), PlayerActivity::class.java)
        val bvid = card.bvid.ifBlank { embeddedPlayer?.resolvedBvid.orEmpty() }
        if (bvid.isNotBlank()) intent.putExtra(PlayerActivity.EXTRA_BVID, bvid)
        card.aid?.takeIf { it > 0L }?.let { intent.putExtra(PlayerActivity.EXTRA_AID, it) }
        card.cid?.takeIf { it > 0L }?.let { intent.putExtra(PlayerActivity.EXTRA_CID, it) }
        // Continue exactly where the embedded preview is, without letting resume history win.
        if (startPositionMs > 0L) {
            intent.putExtra(PlayerActivity.EXTRA_HANDOFF_POSITION_MS, startPositionMs)
        }
        startActivity(intent)
    }

    /** OK on the picture hands off to the full player (same controls as normal playback). */
    private fun openCurrentFullScreen() {
        // Guard against a double tap / key repeat pushing two players onto the back stack.
        if (openingFullScreen) return
        val card = cards.getOrNull(currentIndex) ?: return
        openingFullScreen = true
        _binding?.root?.postDelayed({ openingFullScreen = false }, FULLSCREEN_OPEN_GUARD_MS)
        openFullPlayer(card, startPositionMs = embeddedPlayer?.positionMs ?: 0L)
    }

    /**
     * Marks the video that is playing right now: an accent outline around its card and a light
     * scrim over the others, so the list always reflects what the picture is showing.
     */
    private inner class PlayingHighlightDecoration : RecyclerView.ItemDecoration() {
        private val density = resources.displayMetrics.density
        private val radius = 10f * density
        private val rect = RectF()
        private val innerRect = RectF()
        private val outline =
            Paint(Paint.ANTI_ALIAS_FLAG).apply {
                style = Paint.Style.STROKE
                strokeWidth = 3f * density
                color = ThemeColor.resolve(requireContext(), R.attr.blblAccent, R.color.blbl_purple)
            }
        private val scrim =
            Paint(Paint.ANTI_ALIAS_FLAG).apply {
                style = Paint.Style.FILL
                color = 0x59000000
            }

        override fun onDrawOver(canvas: Canvas, parent: RecyclerView, state: RecyclerView.State) {
            val playing = currentIndex
            if (playing < 0) return
            for (i in 0 until parent.childCount) {
                val child = parent.getChildAt(i)
                val position = parent.getChildAdapterPosition(child)
                if (position == RecyclerView.NO_POSITION) continue
                rect.set(child.left.toFloat(), child.top.toFloat(), child.right.toFloat(), child.bottom.toFloat())
                if (position == playing) {
                    val inset = outline.strokeWidth / 2f
                    innerRect.set(rect.left + inset, rect.top + inset, rect.right - inset, rect.bottom - inset)
                    canvas.drawRoundRect(innerRect, radius, radius, outline)
                } else {
                    canvas.drawRoundRect(rect, radius, radius, scrim)
                }
            }
        }
    }

    /** Keeps the thin progress line and the time label in sync with playback. */
    private fun startProgressUpdates() {
        if (progressJob?.isActive == true) return
        progressJob =
            viewLifecycleOwner.lifecycleScope.launch {
                while (isActive) {
                    updateProgressUi()
                    delay(PROGRESS_UPDATE_INTERVAL_MS)
                }
            }
    }

    private fun updateProgressUi() {
        val b = _binding ?: return
        val player = embeddedPlayer ?: return
        val duration = player.durationMs
        val current = player.positionMs
        player.updateDanmaku(viewLifecycleOwner.lifecycleScope, current, duration)
        if (duration <= 0L) {
            if (b.playerProgress.progress != 0) b.playerProgress.progress = 0
            if (b.playerTime.text.isNotEmpty()) b.playerTime.text = ""
            return
        }
        val position = current.coerceIn(0L, duration)
        b.playerProgress.progress = ((position * 1000L) / duration).toInt()
        val time = formatTime(position) + " / " + formatTime(duration)
        if (b.playerTime.text != time) b.playerTime.text = time
    }

    private fun formatTime(ms: Long): String {
        val totalSeconds = (ms / 1000L).coerceAtLeast(0L)
        val seconds = totalSeconds % 60
        val minutes = (totalSeconds / 60) % 60
        val hours = totalSeconds / 3600
        return if (hours > 0) {
            String.format(java.util.Locale.US, "%d:%02d:%02d", hours, minutes, seconds)
        } else {
            String.format(java.util.Locale.US, "%d:%02d", minutes, seconds)
        }
    }
    private fun focusPlayer(): Boolean = _binding?.playerView?.requestFocus() ?: false

    private fun focusFeed(): Boolean {
        val recycler = _binding?.recycler ?: return false
        val position = currentIndex.coerceAtLeast(0)
        recycler.scrollToPosition(position)
        recycler.post {
            recycler.findViewHolderForAdapterPosition(position)?.itemView?.requestFocus()
                ?: recycler.requestFocus()
        }
        return true
    }

    companion object {
        private val INITIAL_FOCUS_RETRY_DELAYS_MS = longArrayOf(200L, 600L, 1_200L, 2_200L, 3_200L)
        private const val FULLSCREEN_OPEN_GUARD_MS = 900L
        private const val PROGRESS_UPDATE_INTERVAL_MS = 500L

        fun newInstance(): TvFeedFragment = TvFeedFragment()
    }
}
