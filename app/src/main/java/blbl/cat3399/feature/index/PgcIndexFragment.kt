package blbl.cat3399.feature.index

import android.content.Intent
import android.os.Bundle
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import android.widget.LinearLayout
import android.widget.TextView
import androidx.annotation.StringRes
import androidx.fragment.app.Fragment
import androidx.lifecycle.lifecycleScope
import androidx.recyclerview.widget.GridLayoutManager
import androidx.recyclerview.widget.RecyclerView
import androidx.recyclerview.widget.SimpleItemAnimator
import blbl.cat3399.R
import blbl.cat3399.core.api.PgcIndexApi
import blbl.cat3399.core.api.PgcIndexConditions
import blbl.cat3399.core.api.PgcIndexFilter
import blbl.cat3399.core.api.PgcIndexItem
import blbl.cat3399.core.api.PgcIndexPage
import blbl.cat3399.core.log.AppLog
import blbl.cat3399.core.model.BangumiSeason
import blbl.cat3399.core.net.BiliClient
import blbl.cat3399.core.ui.AppToast
import blbl.cat3399.core.ui.DpadGridController
import blbl.cat3399.core.ui.cloneInUserScale
import blbl.cat3399.core.ui.enableDpadTabFocus
import blbl.cat3399.core.ui.popup.AppPopup
import blbl.cat3399.databinding.FragmentPgcIndexBinding
import blbl.cat3399.databinding.ItemPgcFilterChipBinding
import blbl.cat3399.feature.my.BangumiDetailActivity
import blbl.cat3399.feature.my.BangumiFollowAdapter
import blbl.cat3399.core.ui.FocusTreeUtils
import blbl.cat3399.ui.BackPressHandler
import blbl.cat3399.ui.RefreshKeyHandler
import com.google.android.material.tabs.TabLayout
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.launch

/**
 * Full PGC catalogue page: 番剧 / 国创 / 电视剧 / 电影 / 纪录片 / 综艺 with the server-defined
 * filter groups (地区 / 年份 / 风格 / 付费 / 排序 ...).
 *
 * The filter row is built from `pgc/season/index/condition` for the selected type, because the
 * groups differ per type (bangumi uses `year`, drama uses `release_date`, ...). Values are sent
 * back verbatim to `pgc/season/index/result`.
 */
class PgcIndexFragment : Fragment(), RefreshKeyHandler, BackPressHandler {
    private data class TypeTab(
        val seasonType: Int,
        @StringRes val titleRes: Int,
    )

    private data class OrderEntry(
        val field: String,
        val sort: String,
        val label: String,
    )

    private var _binding: FragmentPgcIndexBinding? = null
    private val binding get() = _binding!!

    private lateinit var adapter: BangumiFollowAdapter
    private var dpadGridController: DpadGridController? = null

    private var seasonType: Int = PgcIndexApi.SEASON_TYPE_BANGUMI
    private var conditions: PgcIndexConditions = PgcIndexConditions.EMPTY
    private val selectedValues = LinkedHashMap<String, String>()
    private val chipLabels = LinkedHashMap<String, TextView>()
    private var selectedOrderField: String? = null
    private var selectedSort: String = "0"

    // Filter metadata rarely changes; caching it keeps tab switches from doing an extra round trip.
    private val conditionsCache = HashMap<Int, PgcIndexConditions>()
    private val loadedSeasonIds = HashSet<Long>()
    private var nextPage: Int = 1
    private var hasNext: Boolean = true
    private var isLoadingMore: Boolean = false
    private var requestToken: Int = 0
    private var initialLoadStarted: Boolean = false
    private var pendingRestorePosition: Int? = null

    override fun onCreateView(
        inflater: LayoutInflater,
        container: ViewGroup?,
        savedInstanceState: Bundle?,
    ): View {
        _binding = FragmentPgcIndexBinding.inflate(inflater, container, false)
        return binding.root
    }

    override fun onViewCreated(view: View, savedInstanceState: Bundle?) {
        super.onViewCreated(view, savedInstanceState)
        setUpTabs()
        setUpGrid()
        binding.swipeRefresh.setOnRefreshListener { startReload() }
    }

    override fun onResume() {
        super.onResume()
        val span = spanCount()
        val layoutManager = _binding?.recycler?.layoutManager as? GridLayoutManager
        if (layoutManager != null && layoutManager.spanCount != span) {
            layoutManager.spanCount = span
        }
        if (!initialLoadStarted) {
            initialLoadStarted = true
            startReload()
        }
        restoreFocusIfNeeded()
    }

    override fun onDestroyView() {
        requestToken++
        dpadGridController?.release()
        dpadGridController = null
        chipLabels.clear()
        _binding?.recycler?.adapter = null
        _binding = null
        super.onDestroyView()
    }

    override fun handleRefreshKey(): Boolean {
        if (_binding == null || !isResumed) return false
        if (binding.swipeRefresh.isRefreshing) return true
        startReload()
        return true
    }

    // ---------------------------------------------------------------- UI setup

    private fun setUpTabs() {
        val tab = binding.tabType
        tab.removeAllTabs()
        for (spec in TYPE_TABS) {
            tab.addTab(tab.newTab().setText(spec.titleRes).setTag(spec.seasonType))
        }
        tab.enableDpadTabFocus(selectOnFocusProvider = { BiliClient.prefs.tabSwitchFollowsFocus })
        tab.addOnTabSelectedListener(
            object : TabLayout.OnTabSelectedListener {
                override fun onTabSelected(selected: TabLayout.Tab) {
                    val target = selected.tag as? Int ?: return
                    if (target == seasonType) return
                    seasonType = target
                    conditions = PgcIndexConditions.EMPTY
                    startReload()
                }

                override fun onTabUnselected(tab: TabLayout.Tab) = Unit

                override fun onTabReselected(tab: TabLayout.Tab) = Unit
            },
        )
    }

    private fun setUpGrid() {
        if (!::adapter.isInitialized) {
            adapter =
                BangumiFollowAdapter { position, season ->
                    pendingRestorePosition = position
                    openDetail(season)
                }
        }
        binding.recycler.adapter = adapter
        binding.recycler.setHasFixedSize(true)
        binding.recycler.layoutManager = GridLayoutManager(requireContext(), spanCount())
        (binding.recycler.itemAnimator as? SimpleItemAnimator)?.supportsChangeAnimations = false
        binding.recycler.clearOnScrollListeners()
        binding.recycler.addOnScrollListener(
            object : RecyclerView.OnScrollListener() {
                override fun onScrolled(recyclerView: RecyclerView, dx: Int, dy: Int) {
                    if (dy <= 0) return
                    if (isLoadingMore || !hasNext) return
                    val layoutManager = recyclerView.layoutManager as? GridLayoutManager ?: return
                    val total = adapter.itemCount
                    if (total <= 0) return
                    val last = layoutManager.findLastVisibleItemPosition()
                    if (total - last - 1 <= 8) loadNextPage()
                }
            },
        )

        dpadGridController?.release()
        dpadGridController =
            DpadGridController(
                recyclerView = binding.recycler,
                callbacks =
                    object : DpadGridController.Callbacks {
                        override fun onTopEdge(): Boolean = focusFilterRowOrTab()

                        override fun onLeftEdge(): Boolean = false

                        override fun onRightEdge() = Unit

                        override fun canLoadMore(): Boolean = hasNext

                        override fun loadMore() {
                            loadNextPage()
                        }
                    },
                config = DpadGridController.Config(isEnabled = { _binding != null && isResumed }),
            ).also { it.install() }
    }

    private fun spanCount(): Int = BiliClient.prefs.pgcGridSpanCount.coerceIn(1, 6)

    private fun focusFilterRowOrTab(): Boolean {
        val b = _binding ?: return false
        for (index in 0 until b.filterRow.childCount) {
            val child = b.filterRow.getChildAt(index)
            if (child.isShown && child.isFocusable) {
                child.requestFocus()
                return true
            }
        }
        val tabView = b.tabType.getTabAt(b.tabType.selectedTabPosition)?.view
        tabView?.requestFocus()
        return tabView != null
    }

    // ---------------------------------------------------------------- filter chips

    private fun applyDefaultSelection() {
        selectedValues.clear()
        for (filter in conditions.filters) {
            val first = filter.values.firstOrNull() ?: continue
            selectedValues[filter.field] = first.keyword
        }
        val firstOrder = conditions.orders.firstOrNull()
        selectedOrderField = firstOrder?.field
        selectedSort = firstOrder?.sorts?.firstOrNull() ?: DEFAULT_SORT
    }

    private fun renderChips() {
        val row = _binding?.filterRow ?: return
        row.removeAllViews()
        chipLabels.clear()
        val inflater = LayoutInflater.from(requireContext()).cloneInUserScale(requireContext())

        if (conditions.orders.isNotEmpty()) {
            addChip(
                inflater = inflater,
                row = row,
                key = KEY_ORDER,
                text = buildOrderLabel(),
                onClick = { showOrderDialog() },
            )
        }
        for (filter in conditions.filters) {
            addChip(
                inflater = inflater,
                row = row,
                key = filter.field,
                text = buildFilterLabel(filter),
                onClick = { showFilterDialog(filter) },
            )
        }
    }

    private fun addChip(
        inflater: LayoutInflater,
        row: LinearLayout,
        key: String,
        text: CharSequence,
        onClick: () -> Unit,
    ) {
        val chip = ItemPgcFilterChipBinding.inflate(inflater, row, false)
        chip.tvLabel.text = text
        chip.root.setOnClickListener { onClick() }
        chipLabels[key] = chip.tvLabel
        row.addView(chip.root)
    }

    private fun buildFilterLabel(filter: PgcIndexFilter): String {
        val keyword = selectedValues[filter.field]
        val valueName = filter.valueFor(keyword)?.name ?: filter.values.firstOrNull()?.name ?: ""
        return "${filter.name}：$valueName"
    }

    private fun buildOrderLabel(): String {
        val order = conditions.orders.firstOrNull { it.field == selectedOrderField }
        if (order == null) return "排序"
        if (order.sorts.size <= 1) return "排序：${order.name}"
        val arrow = if (selectedSort == SORT_ASC) "↑" else "↓"
        return "排序：${order.name}$arrow"
    }

    private fun showFilterDialog(filter: PgcIndexFilter) {
        val items = filter.values.map { it.name }
        if (items.isEmpty()) return
        val checked = filter.values.indexOfFirst { it.keyword == selectedValues[filter.field] }.coerceAtLeast(0)
        AppPopup.singleChoice(
            context = requireContext(),
            title = filter.name,
            items = items,
            checkedIndex = checked,
        ) { index, _ ->
            val value = filter.values.getOrNull(index) ?: return@singleChoice
            if (selectedValues[filter.field] == value.keyword) return@singleChoice
            selectedValues[filter.field] = value.keyword
            chipLabels[filter.field]?.text = buildFilterLabel(filter)
            startReload()
        }
    }

    private fun showOrderDialog() {
        val entries = buildOrderEntries()
        if (entries.isEmpty()) return
        val checked = entries.indexOfFirst { it.field == selectedOrderField && it.sort == selectedSort }.coerceAtLeast(0)
        AppPopup.singleChoice(
            context = requireContext(),
            title = "排序",
            items = entries.map { it.label },
            checkedIndex = checked,
        ) { index, _ ->
            val entry = entries.getOrNull(index) ?: return@singleChoice
            if (entry.field == selectedOrderField && entry.sort == selectedSort) return@singleChoice
            selectedOrderField = entry.field
            selectedSort = entry.sort
            chipLabels[KEY_ORDER]?.text = buildOrderLabel()
            startReload()
        }
    }

    private fun buildOrderEntries(): List<OrderEntry> {
        val entries = ArrayList<OrderEntry>()
        for (order in conditions.orders) {
            if (order.sorts.size <= 1) {
                entries.add(OrderEntry(field = order.field, sort = order.sorts.firstOrNull() ?: DEFAULT_SORT, label = order.name))
                continue
            }
            for (sort in order.sorts) {
                val arrow = if (sort == SORT_ASC) "↑" else "↓"
                entries.add(OrderEntry(field = order.field, sort = sort, label = "${order.name} $arrow"))
            }
        }
        return entries
    }

    /**
     * Back inside the grid returns to the top and focuses the filter row; only when already at the
     * top does the press leave the page. Without this MainActivity jumps straight back to the
     * launch tab, which made the filters feel unreachable.
     */
    override fun handleBackPressed(): Boolean {
        val b = _binding ?: return false
        if (!isResumed) return false
        val layoutManager = b.recycler.layoutManager as? GridLayoutManager ?: return false
        val focused = activity?.currentFocus
        val headerFocused =
            focused != null &&
                (FocusTreeUtils.isDescendantOf(focused, b.filterScroll) ||
                    FocusTreeUtils.isDescendantOf(focused, b.tabType))
        val atTop = layoutManager.findFirstCompletelyVisibleItemPosition() <= 0
        if (atTop && headerFocused) return false
        b.recycler.scrollToPosition(0)
        b.recycler.post {
            if (_binding != null) focusFilterRowOrTab()
        }
        return true
    }
    // ---------------------------------------------------------------- loading

    private fun startReload() {
        val b = _binding ?: return
        val token = ++requestToken
        nextPage = 1
        hasNext = true
        isLoadingMore = false
        loadedSeasonIds.clear()
        pendingRestorePosition = null
        // Keep the current page on screen while refreshing: clearing first makes the grid blink and
        // drops focus on TV for no benefit.
        b.swipeRefresh.isRefreshing = true

        viewLifecycleOwner.lifecycleScope.launch {
            try {
                if (conditions.isEmpty) {
                    val cached = conditionsCache[seasonType]
                    val fetched =
                        if (cached != null) {
                            cached
                        } else {
                            PgcIndexApi.conditions(seasonType).also { conditionsCache[seasonType] = it }
                        }
                    if (token != requestToken) return@launch
                    conditions = fetched
                    applyDefaultSelection()
                    renderChips()
                }
                val page =
                    PgcIndexApi.page(
                        seasonType = seasonType,
                        page = 1,
                        pageSize = PAGE_SIZE,
                        filters = selectedValues,
                        orderField = selectedOrderField,
                        sort = selectedSort,
                    )
                if (token != requestToken) return@launch
                applyPage(page = page, isRefresh = true)
            } catch (t: Throwable) {
                if (t is CancellationException) throw t
                AppLog.e("PgcIndex", "reload failed type=$seasonType", t)
                context?.let { AppToast.show(it, getString(R.string.error_load_retry)) }
            } finally {
                if (token == requestToken) _binding?.swipeRefresh?.isRefreshing = false
            }
        }
    }

    private fun loadNextPage() {
        if (isLoadingMore || !hasNext) return
        val token = requestToken
        val page = nextPage
        isLoadingMore = true
        viewLifecycleOwner.lifecycleScope.launch {
            try {
                val fetched =
                    PgcIndexApi.page(
                        seasonType = seasonType,
                        page = page,
                        pageSize = PAGE_SIZE,
                        filters = selectedValues,
                        orderField = selectedOrderField,
                        sort = selectedSort,
                    )
                if (token != requestToken) return@launch
                applyPage(page = fetched, isRefresh = false)
            } catch (t: Throwable) {
                if (t is CancellationException) throw t
                AppLog.e("PgcIndex", "loadMore failed type=$seasonType page=$page", t)
            } finally {
                isLoadingMore = false
            }
        }
    }

    private fun applyPage(page: PgcIndexPage, isRefresh: Boolean) {
        hasNext = page.hasNext
        nextPage = page.page + 1
        val fresh = page.items.filter { loadedSeasonIds.add(it.seasonId) }
        // Paid entries first. sortedByDescending is stable, so the server's order is preserved
        // inside each group and page boundaries stay predictable.
        val ordered = fresh.sortedByDescending { if (it.badge?.contains("付费") == true) 1 else 0 }
        val seasons = ordered.map(::toBangumiSeason)
        if (isRefresh) {
            adapter.submit(seasons)
        } else {
            adapter.append(seasons)
        }
    }

    private fun toBangumiSeason(item: PgcIndexItem): BangumiSeason {
        val meta =
            buildList {
                item.score?.let { add("$it 分") }
                item.indexShow?.let { add(it) }
                // 上映/更新时间类的排序文本和 index_show 重复，避免一行里出现两次日期。
                item.orderText
                    ?.takeIf { text -> !text.endsWith("上映") && item.indexShow?.contains(text) != true }
                    ?.let { add(it) }
            }.joinToString(" · ")
        return BangumiSeason(
            seasonId = item.seasonId,
            seasonTypeName = null,
            title = item.title,
            coverUrl = item.coverUrl,
            badge = item.badge,
            badgeEp = null,
            progressText = meta.takeIf { it.isNotBlank() },
            totalCount = null,
            lastEpIndex = null,
            lastEpId = null,
            newestEpIndex = null,
            isFinish = null,
        )
    }

    private fun restoreFocusIfNeeded() {
        val position = pendingRestorePosition ?: return
        val b = _binding ?: return
        if (position < 0 || position >= adapter.itemCount) {
            pendingRestorePosition = null
            return
        }
        b.recycler.post outer@{
            if (_binding == null) return@outer
            b.recycler.scrollToPosition(position)
            b.recycler.post inner@{
                if (_binding == null) return@inner
                b.recycler.findViewHolderForAdapterPosition(position)?.itemView?.requestFocus()
                pendingRestorePosition = null
            }
        }
    }

    private fun openDetail(season: BangumiSeason) {
        if (!isAdded) return
        startActivity(
            Intent(requireContext(), BangumiDetailActivity::class.java)
                .putExtra(BangumiDetailActivity.EXTRA_SEASON_ID, season.seasonId)
                .putExtra(BangumiDetailActivity.EXTRA_IS_DRAMA, isDramaType()),
        )
    }

    private fun isDramaType(): Boolean =
        seasonType != PgcIndexApi.SEASON_TYPE_BANGUMI && seasonType != PgcIndexApi.SEASON_TYPE_GUOCHUANG

    companion object {
        private const val PAGE_SIZE = 30
        private const val DEFAULT_SORT = "0"
        private const val SORT_ASC = "1"
        private const val KEY_ORDER = "__order__"

        private val TYPE_TABS: List<TypeTab> =
            listOf(
                TypeTab(PgcIndexApi.SEASON_TYPE_BANGUMI, R.string.tab_bangumi),
                TypeTab(PgcIndexApi.SEASON_TYPE_MOVIE, R.string.tab_movie),
                TypeTab(PgcIndexApi.SEASON_TYPE_TV, R.string.tab_tv_drama),
                TypeTab(PgcIndexApi.SEASON_TYPE_GUOCHUANG, R.string.tab_guochuang),
                TypeTab(PgcIndexApi.SEASON_TYPE_DOCUMENTARY, R.string.tab_documentary),
                TypeTab(PgcIndexApi.SEASON_TYPE_VARIETY, R.string.tab_variety),
            )

        fun newInstance(): PgcIndexFragment = PgcIndexFragment()
    }
}
