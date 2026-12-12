package blbl.cat3399.core.api

import blbl.cat3399.core.log.AppLog
import blbl.cat3399.core.model.VideoCard
import blbl.cat3399.core.net.BiliClient
import blbl.cat3399.core.prefs.AppPrefs
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.withContext
import org.json.JSONArray
import java.security.MessageDigest

/**
 * Feed for the TV first screen. The source is selectable in settings (电视页推荐内容):
 *
 * - **电视推荐**: Bilibili's TV home stream (`/x/v2/feed/index`), personalized when signed in.
 * - **音乐区** / **音乐综合** / **Playlist**: randomized music videos found through the search API.
 *
 * Why the music sources work this way:
 * - `ranking/v2` is a frozen snapshot (94 of 97 entries published in 2025-03/04) — never fresh.
 * - `newlist` ignores `pn` entirely: pages 1, 10, 20 and 24 return the *same* 20 items.
 * - The video search endpoint does paginate, so a random page + random ordering yields a
 *   different list every refresh. It is rate limited (`-412`), hence the newest fallback.
 * - Ordering `pubdate` is deliberately avoided: "newest" means "least watched", which used to
 *   fill the page with zero-view uploads.
 */
object TvFeedApi {
    private const val TAG = "TvFeedApi"

    // TV feed signing.
    private const val TV_APPKEY = "4409e2ce8ffd12b8"
    private const val TV_APPSEC = "59b43e04ad6965f34319062b478f83dd"
    private const val TV_MOBI_APP = "android_tv_yst"
    private const val TV_BUILD = "102801"
    private const val TV_FEED_URL = "https://app.bilibili.com/x/v2/feed/index"

    private const val NEWLIST_URL = "https://api.bilibili.com/x/web-interface/newlist"
    private const val MUSIC_ROOT_RID = 3
    private const val MUSIC_GENERAL_TID = 130

    private const val PAGE_SIZE = 10
    private const val NEWLIST_PAGE_SIZE = 20
    private const val PAGES_PER_REFILL = 2
    private const val SEARCH_MAX_PAGE = 5

    /** Playback-count floor; without it random pages pull in untouched uploads. */
    private const val MIN_VIEWS = 10_000L

    /**
     * The search endpoint is the one that gets rate limited. Keeping a hard floor between calls
     * (and a cooldown after an empty answer) is what keeps the page from hammering itself into a
     * block — which is exactly how it ended up showing nothing.
     */
    private const val MIN_SEARCH_INTERVAL_MS = 1_200L
    private const val SEARCH_COOLDOWN_MS = 90_000L

    /**
     * Playlist compilations are long; requiring a few minutes naturally drops single songs so the
     * source really behaves like a music list.
     */
    private const val PLAYLIST_MIN_DURATION_SEC = 300

    private const val KEYWORD_POP = "流行音乐"
    private const val KEYWORD_ALL_MUSIC = "音乐"
    private const val KEYWORD_PLAYLIST = "playlist"
    private val KEYWORD_PLAYLIST_FALLBACKS = listOf("歌单", "音乐合集", "playlist")

    /** What to search for, and how strictly to filter the results. */
    private data class MusicQuery(
        val keyword: String,
        val minDurationSec: Int = 0,
        val musicGeneralOnly: Boolean = false,
    )

    private val buffer = ArrayDeque<VideoCard>()
    private val seenBvids = HashSet<String>()
    private var bufferQuery: MusicQuery? = null
    private var lastSearchAtMs: Long = 0L
    private var searchCooldownUntilMs: Long = 0L

    /**
     * @param page zero-based page; for the TV feed it doubles as the stream cursor.
     * @return an empty list when the selected source is exhausted.
     */
    suspend fun homeFeed(page: Int = 0): List<VideoCard> {
        val query = musicQuery() ?: return tvHomeFeed(page)
        if (page <= 0 || bufferQuery != query) resetMusicCursor(query)
        return musicBatch(query)
    }

    private fun musicQuery(): MusicQuery? =
        when (BiliClient.prefs.tvFeedSource) {
            AppPrefs.TV_FEED_MUSIC -> MusicQuery(keyword = KEYWORD_ALL_MUSIC)
            AppPrefs.TV_FEED_MUSIC_GENERAL -> MusicQuery(keyword = KEYWORD_POP, musicGeneralOnly = true)
            AppPrefs.TV_FEED_PLAYLIST ->
                MusicQuery(keyword = KEYWORD_PLAYLIST, minDurationSec = PLAYLIST_MIN_DURATION_SEC)
            else -> null
        }

    private fun resetMusicCursor(query: MusicQuery) {
        buffer.clear()
        seenBvids.clear()
        bufferQuery = query
    }

    /** Drains the buffer, refilling it from a randomly paged search so refreshes differ. */
    private suspend fun musicBatch(query: MusicQuery): List<VideoCard> {
        // A partial batch is playable. Don't hold the first frame for another search.
        if (buffer.isEmpty()) refill(query)
        return List(minOf(PAGE_SIZE, buffer.size)) { buffer.removeFirst() }
    }

    private suspend fun refill(query: MusicQuery) {
        val candidates = ArrayList<VideoCard>(NEWLIST_PAGE_SIZE * PAGES_PER_REFILL)
        var fetched = 0
        while (fetched < PAGES_PER_REFILL) {
            fetched++
            candidates.addAll(searchBatch(query).filterNot { it.bvid in seenBvids })
            if (candidates.isNotEmpty() || System.currentTimeMillis() < searchCooldownUntilMs) break
        }
        if (candidates.isEmpty()) {
            // Search is throttled from time to time. Next best: the music chart restricted to
            // long-form entries, which still looks like a playlist and keeps the quality bar.
            candidates.addAll(fetchChartLongForm(query).filterNot { it.bvid in seenBvids })
        }
        if (candidates.isEmpty()) {
            // Last resort: newest uploads with no filters at all. Their stats read 0 until the
            // counters update, so any filter here empties the page.
            candidates.addAll(fetchNewest(query))
        }
        if (candidates.isEmpty()) {
            AppLog.w(TAG, "feed empty: search, chart and newest all returned nothing kw=${query.keyword}")
            return
        }
        candidates.shuffle()
        for (card in candidates) {
            if (seenBvids.add(card.bvid)) buffer.addLast(card)
        }
    }

    private suspend fun searchBatch(query: MusicQuery): List<VideoCard> =
        withContext(Dispatchers.IO) {
            val now = System.currentTimeMillis()
            if (now < searchCooldownUntilMs) {
                AppLog.d(TAG, "search skipped, cooldown ${(searchCooldownUntilMs - now) / 1000}s left")
                return@withContext emptyList()
            }
            val waitMs = MIN_SEARCH_INTERVAL_MS - (now - lastSearchAtMs)
            if (waitMs > 0) delay(waitMs)
            lastSearchAtMs = System.currentTimeMillis()

            val page = kotlin.random.Random.nextInt(1, SEARCH_MAX_PAGE + 1)
            // "click" = 最多播放, "totalrank" = 综合排序. Never "pubdate" (zero-view uploads).
            val order = if (kotlin.random.Random.nextInt(4) == 0) "totalrank" else "click"
            val items =
                runCatching { BiliApi.searchVideo(keyword = query.keyword, page = page, order = order) }
                    .onFailure {
                        if (it is CancellationException) throw it
                        if (it !is SearchVerificationRequired) {
                            AppLog.w(TAG, "music search failed kw=${query.keyword} page=$page", it)
                        }
                    }
                    .getOrNull()
                    ?.items
                    .orEmpty()
                    .filter { it.bvid.isNotBlank() && it.durationSec > 0 }
            val kept =
                items.filter { card ->
                    (card.view ?: 0L) >= MIN_VIEWS && card.durationSec >= query.minDurationSec
                }
            AppLog.d(
                TAG,
                "search kw=${query.keyword} page=$page order=$order kept=${kept.size}/${items.size} " +
                    "minDur=${query.minDurationSec}",
            )
            if (items.isEmpty()) {
                // A 200 with no items is the soft form of the rate limit; back off instead of
                // retrying immediately with another keyword.
                searchCooldownUntilMs = System.currentTimeMillis() + SEARCH_COOLDOWN_MS
                AppLog.w(TAG, "search returned nothing, cooldown ${SEARCH_COOLDOWN_MS / 1000}s")
                return@withContext kept
            }
            if (kept.isNotEmpty() || query.minDurationSec == 0) return@withContext kept

            // Nothing qualified: retry with a tighter, playlist-specific query before giving up.
            for (fallback in KEYWORD_PLAYLIST_FALLBACKS) {
                if (fallback == query.keyword) continue
                val wait = MIN_SEARCH_INTERVAL_MS - (System.currentTimeMillis() - lastSearchAtMs)
                if (wait > 0) delay(wait)
                lastSearchAtMs = System.currentTimeMillis()
                val retry =
                    runCatching { BiliApi.searchVideo(keyword = fallback, page = 1, order = "click") }
                        .onFailure {
                            if (it is CancellationException) throw it
                            if (it is SearchVerificationRequired) {
                                searchCooldownUntilMs = System.currentTimeMillis() + SEARCH_COOLDOWN_MS
                                return@withContext emptyList()
                            }
                        }
                        .getOrNull()
                        ?.items
                        .orEmpty()
                        .filter { card ->
                            card.bvid.isNotBlank() &&
                                card.durationSec >= query.minDurationSec &&
                                (card.view ?: 0L) >= MIN_VIEWS
                        }
                    .orEmpty()
                AppLog.d(TAG, "search fallback kw=$fallback kept=${retry.size}")
                if (retry.isNotEmpty()) return@withContext retry
            }
            kept
        }

    /**
     * Music chart restricted to long-form entries: a decent stand-in for "playlist" content when
     * the search endpoint is throttled. The chart is stable, so it is only a fallback.
     */
    private suspend fun fetchChartLongForm(query: MusicQuery): List<VideoCard> =
        withContext(Dispatchers.IO) {
            val chart =
                runCatching { BiliApi.regionRank(rid = MUSIC_ROOT_RID, pn = 1, ps = 50) }
                    .onFailure {
                        if (it is CancellationException) throw it
                        AppLog.w(TAG, "chart fallback failed", it)
                    }
                    .getOrDefault(emptyList())
            val minDuration = query.minDurationSec
            val kept =
                chart.filter { card ->
                    (card.view ?: 0L) >= MIN_VIEWS &&
                        (minDuration <= 0 || card.durationSec >= minDuration)
                }
            AppLog.d(TAG, "chart fallback kept=${kept.size}/${chart.size} minDur=$minDuration")
            kept
        }
    /** Newest music submissions, used when search is throttled. */
    private suspend fun fetchNewest(query: MusicQuery): List<VideoCard> =
        withContext(Dispatchers.IO) {
            val url = "$NEWLIST_URL?rid=$MUSIC_ROOT_RID&pn=1&ps=$NEWLIST_PAGE_SIZE&type=0"
            val json =
                runCatching { BiliClient.getJson(url) }
                    .onFailure {
                        if (it is CancellationException) throw it
                        AppLog.w(TAG, "music newest failed", it)
                    }
                    .getOrNull() ?: return@withContext emptyList()
            if (json.optInt("code", -1) != 0) {
                AppLog.w(TAG, "music newest code=${json.optInt("code")}")
                return@withContext emptyList()
            }
            val arr = json.optJSONObject("data")?.optJSONArray("archives")
                ?: return@withContext emptyList()
            val parsed = parseNewest(arr, query.musicGeneralOnly)
            AppLog.d(TAG, "newest fallback kept=${parsed.size}")
            parsed
        }

    private fun parseNewest(
        arr: JSONArray,
        generalOnly: Boolean,
    ): List<VideoCard> {
        val out = ArrayList<VideoCard>(arr.length())
        for (i in 0 until arr.length()) {
            val obj = arr.optJSONObject(i) ?: continue
            if (generalOnly && obj.optInt("tid", -1) != MUSIC_GENERAL_TID) continue
            val bvid = obj.optString("bvid").trim()
            val title = obj.optString("title").trim()
            val cover = obj.optString("pic").trim()
            if (bvid.isBlank() || title.isBlank() || cover.isBlank()) continue
            val owner = obj.optJSONObject("owner")
            val stat = obj.optJSONObject("stat")
            out.add(
                VideoCard(
                    bvid = bvid,
                    cid = obj.optLong("cid").takeIf { it > 0L },
                    aid = obj.optLong("aid").takeIf { it > 0L },
                    title = title,
                    coverUrl = cover,
                    durationSec = obj.optInt("duration", 0),
                    ownerName = owner?.optString("name").orEmpty(),
                    ownerFace = owner?.optString("face")?.takeIf { it.isNotBlank() },
                    ownerMid = owner?.optLong("mid")?.takeIf { it > 0L },
                    view = stat?.optLong("view")?.takeIf { it > 0L },
                    danmaku = stat?.optLong("danmaku")?.takeIf { it > 0L },
                    pubDate = obj.optLong("pubdate").takeIf { it > 0L },
                    pubDateText = null,
                ),
            )
        }
        return out
    }

    // ---------------------------------------------------------------- TV home feed

    private suspend fun tvHomeFeed(page: Int): List<VideoCard> =
        withContext(Dispatchers.IO) {
            val params = LinkedHashMap<String, String>(8)
            params["appkey"] = TV_APPKEY
            params["build"] = TV_BUILD
            params["mobi_app"] = TV_MOBI_APP
            params["platform"] = "android"
            params["ts"] = (System.currentTimeMillis() / 1000L).toString()
            // Signed-in requests are tailored to the user; anonymous ones get the popular mix.
            val accessKey =
                runCatching { BiliClient.prefs.appAuthSession?.accessKey?.trim() }
                    .getOrNull()
                    ?.takeIf { it.isNotBlank() }
            if (accessKey != null) params["access_key"] = accessKey
            if (page > 0) params["idx"] = page.toString()
            params["sign"] = sign(params)

            val url = BiliClient.withQuery(TV_FEED_URL, params)
            val json =
                runCatching { BiliClient.getJson(url) }
                    .onFailure {
                        if (it is CancellationException) throw it
                        AppLog.w(TAG, "tv feed failed", it)
                    }
                    .getOrNull() ?: return@withContext emptyList()
            if (json.optInt("code", 0) != 0) {
                AppLog.w(TAG, "tv feed code=${json.optInt("code")}")
                return@withContext emptyList()
            }
            val items = json.optJSONObject("data")?.optJSONArray("items")
                ?: return@withContext emptyList()
            AppLog.d(TAG, "tv feed page=$page personalized=${accessKey != null} cards=${items.length()}")
            parseTvItems(items)
        }

    private fun parseTvItems(arr: JSONArray): List<VideoCard> {
        val out = ArrayList<VideoCard>(arr.length())
        for (i in 0 until arr.length()) {
            val obj = arr.optJSONObject(i) ?: continue
            val cardGoto = obj.optString("card_goto").trim().ifBlank { obj.optString("goto").trim() }
            if (cardGoto != "av") continue
            val playerArgs = obj.optJSONObject("player_args")
            val args = obj.optJSONObject("args")
            val aid =
                playerArgs?.optLong("aid")?.takeIf { it > 0L }
                    ?: args?.optLong("aid")?.takeIf { it > 0L }
                    ?: obj.optLong("param").takeIf { it > 0L }
                    ?: continue
            val title = obj.optString("title").trim()
            val cover = obj.optString("cover").trim()
            if (title.isBlank() || cover.isBlank()) continue
            out.add(
                VideoCard(
                    bvid = "",
                    cid = playerArgs?.optLong("cid")?.takeIf { it > 0L },
                    aid = aid,
                    title = title,
                    coverUrl = cover,
                    durationSec =
                        playerArgs?.optInt("duration")?.takeIf { it > 0 }
                            ?: parseDurationText(obj.optString("cover_right_text")),
                    ownerName = args?.optString("up_name").orEmpty().trim(),
                    ownerFace = null,
                    ownerMid = args?.optLong("up_id")?.takeIf { it > 0L },
                    view = LiveApi.parseCnCount(obj.optString("cover_left_text_1")).takeIf { it > 0L },
                    danmaku = LiveApi.parseCnCount(obj.optString("cover_left_text_2")).takeIf { it > 0L },
                    pubDate = null,
                    pubDateText = null,
                    trackId = obj.optString("track_id").trim().takeIf { it.isNotBlank() },
                ),
            )
        }
        return out
    }

    /** TV app signing: `md5(sortedQuery + appsec)`. */
    internal fun sign(params: Map<String, String>): String {
        val query = params.entries.sortedBy { it.key }.joinToString("&") { "${it.key}=${it.value}" }
        return md5Hex(query + TV_APPSEC)
    }

    /** "4:11" / "1:06:45", as served by the TV feed. */
    internal fun parseDurationText(raw: String): Int {
        val text = raw.trim()
        if (text.isBlank()) return 0
        val parts = text.split(':')
        return when (parts.size) {
            2 -> (parts[0].toIntOrNull() ?: return 0) * 60 + (parts[1].toIntOrNull() ?: return 0)
            3 -> {
                val h = parts[0].toIntOrNull() ?: return 0
                val m = parts[1].toIntOrNull() ?: return 0
                val s = parts[2].toIntOrNull() ?: return 0
                h * 3600 + m * 60 + s
            }
            else -> 0
        }
    }

    private fun md5Hex(text: String): String {
        val digest = MessageDigest.getInstance("MD5").digest(text.toByteArray(Charsets.UTF_8))
        val sb = StringBuilder(digest.size * 2)
        for (b in digest) sb.append(String.format("%02x", b))
        return sb.toString()
    }
}
