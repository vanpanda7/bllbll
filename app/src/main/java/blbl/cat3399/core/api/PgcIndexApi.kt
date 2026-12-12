package blbl.cat3399.core.api

import blbl.cat3399.core.net.BiliClient
import blbl.cat3399.core.util.isPgcPaidBadge
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.json.JSONObject

/**
 * Bilibili PGC (bangumi / drama) catalogue index.
 *
 * Two public endpoints drive the whole page:
 * - `/pgc/season/index/condition` returns the filter groups for one season type. The groups differ
 *   per type (bangumi has 配音/季度/年份, drama has 地区/上映时间/出品方), so the UI must be built
 *   from this response instead of a hardcoded list.
 * - `/pgc/season/index/result` returns one page of the filtered catalogue. `type` must stay `1`.
 */
data class PgcIndexFilterValue(
    val keyword: String,
    val name: String,
)

data class PgcIndexFilter(
    val field: String,
    val name: String,
    val values: List<PgcIndexFilterValue>,
) {
    fun valueFor(keyword: String?): PgcIndexFilterValue? = values.firstOrNull { it.keyword == keyword }
}

data class PgcIndexOrder(
    val field: String,
    val name: String,
    val sorts: List<String>,
)

data class PgcIndexConditions(
    val filters: List<PgcIndexFilter>,
    val orders: List<PgcIndexOrder>,
) {
    val isEmpty: Boolean
        get() = filters.isEmpty() && orders.isEmpty()

    companion object {
        val EMPTY: PgcIndexConditions = PgcIndexConditions(filters = emptyList(), orders = emptyList())
    }
}

data class PgcIndexItem(
    val seasonId: Long,
    val title: String,
    val coverUrl: String?,
    val badge: String?,
    /** Brand colour for the badge (`badge_info.bg_color`), e.g. `#FB7299` for 大会员. */
    val badgeColor: String? = null,
    val score: String?,
    val indexShow: String?,
    val orderText: String?,
    val isFinish: Boolean,
    val seasonType: Int,
)

data class PgcIndexPage(
    val items: List<PgcIndexItem>,
    val page: Int,
    val hasNext: Boolean,
    val total: Int,
)

object PgcIndexApi {
    const val SEASON_TYPE_BANGUMI = 1
    const val SEASON_TYPE_MOVIE = 2
    const val SEASON_TYPE_DOCUMENTARY = 3
    const val SEASON_TYPE_GUOCHUANG = 4
    const val SEASON_TYPE_TV = 5
    const val SEASON_TYPE_VARIETY = 7

    private const val CONDITION_URL = "https://api.bilibili.com/pgc/season/index/condition"
    private const val RESULT_URL = "https://api.bilibili.com/pgc/season/index/result"

    /** The API rejects the call unless `type` is `1`, regardless of the season type. */
    private const val INDEX_TYPE = "1"

    // Item statuses in the response, distinct from the season_status filter keywords.
    private const val STATUS_PAID = 8
    private const val STATUS_PAID_PACKAGE = 12

    suspend fun conditions(seasonType: Int): PgcIndexConditions {
        val url =
            BiliClient.withQuery(
                CONDITION_URL,
                mapOf(
                    "season_type" to seasonType.toString(),
                    "type" to INDEX_TYPE,
                ),
            )
        val json = BiliClient.getJson(url)
        ensureSuccess(json)
        val data = json.optJSONObject("data") ?: return PgcIndexConditions.EMPTY
        return withContext(Dispatchers.Default) { parseConditions(data) }
    }

    suspend fun page(
        seasonType: Int,
        page: Int,
        pageSize: Int,
        filters: Map<String, String> = emptyMap(),
        orderField: String? = null,
        sort: String = "0",
    ): PgcIndexPage {
        val params = buildResultParams(
            seasonType = seasonType,
            page = page,
            pageSize = pageSize,
            filters = filters,
            orderField = orderField,
            sort = sort,
        )
        val url = BiliClient.withQuery(RESULT_URL, params)
        val json = BiliClient.getJson(url)
        ensureSuccess(json)
        val data = json.optJSONObject("data")
            ?: throw BiliApiException(apiCode = -1, apiMessage = "索引数据为空")
        return withContext(Dispatchers.Default) { parsePage(data = data, requestedPage = page) }
    }

    /**
     * Query parameters for the catalogue result endpoint.
     *
     * Kept pure (no IO) so the rules can be unit tested: `type` must stay `1`, `st` mirrors
     * `season_type`, and only non-blank filter values are forwarded.
     */
    internal fun buildResultParams(
        seasonType: Int,
        page: Int,
        pageSize: Int,
        filters: Map<String, String>,
        orderField: String?,
        sort: String,
    ): LinkedHashMap<String, String> {
        val params = LinkedHashMap<String, String>(8 + filters.size)
        params["type"] = INDEX_TYPE
        params["season_type"] = seasonType.toString()
        params["st"] = seasonType.toString()
        orderField?.takeIf { it.isNotBlank() }?.let { params["order"] = it }
        params["sort"] = sort
        params["page"] = page.coerceAtLeast(1).toString()
        params["pagesize"] = pageSize.coerceIn(1, 50).toString()
        for ((field, keyword) in filters) {
            if (field.isBlank() || keyword.isBlank()) continue
            params[field] = keyword
        }
        return params
    }

    private fun ensureSuccess(json: JSONObject) {
        val code = json.optInt("code", 0)
        if (code == 0) return
        val message = json.optString("message", json.optString("msg", ""))
        throw BiliApiException(apiCode = code, apiMessage = message.ifBlank { "索引请求失败" })
    }

    private fun parseConditions(data: JSONObject): PgcIndexConditions {
        val filters = ArrayList<PgcIndexFilter>(8)
        val filterArray = data.optJSONArray("filter")
        if (filterArray != null) {
            for (i in 0 until filterArray.length()) {
                val obj = filterArray.optJSONObject(i) ?: continue
                val field = obj.optString("field").trim()
                if (field.isBlank()) continue
                val valuesArray = obj.optJSONArray("values") ?: continue
                val values = ArrayList<PgcIndexFilterValue>(valuesArray.length())
                for (j in 0 until valuesArray.length()) {
                    val valueObj = valuesArray.optJSONObject(j) ?: continue
                    val keyword = valueObj.optString("keyword").trim()
                    if (keyword.isBlank()) continue
                    val name = valueObj.optString("name").trim().ifBlank { keyword }
                    values.add(PgcIndexFilterValue(keyword = keyword, name = name))
                }
                if (values.isEmpty()) continue
                val name = obj.optString("name").trim().ifBlank { field }
                filters.add(PgcIndexFilter(field = field, name = name, values = values))
            }
        }

        val orders = ArrayList<PgcIndexOrder>(8)
        val orderArray = data.optJSONArray("order")
        if (orderArray != null) {
            for (i in 0 until orderArray.length()) {
                val obj = orderArray.optJSONObject(i) ?: continue
                val field = obj.optString("field").trim()
                if (field.isBlank()) continue
                val name = obj.optString("name").trim().ifBlank { field }
                val sorts =
                    obj.optString("sort")
                        .split(',')
                        .map { it.trim() }
                        .filter { it.isNotBlank() }
                        .ifEmpty { listOf("0") }
                orders.add(PgcIndexOrder(field = field, name = name, sorts = sorts))
            }
        }

        return PgcIndexConditions(filters = filters, orders = orders)
    }

    internal fun resolveBadge(seasonStatus: Int, badgeInfoText: String?, badge: String?): String? {
        // Paid seasons can be advertised as 会员特价 or 独家 even when every episode says 付费.
        if (seasonStatus == STATUS_PAID || seasonStatus == STATUS_PAID_PACKAGE) return "付费"

        fun String?.label() = this?.trim()?.takeUnless { it.isEmpty() || it == "0" || it.equals("null", true) }

        val primary = badgeInfoText.label()
        val fallback = badge.label()
        if (primary?.isPgcPaidBadge() == true || fallback?.isPgcPaidBadge() == true) return "付费"
        return primary ?: fallback
    }

    private fun parsePage(
        data: JSONObject,
        requestedPage: Int,
    ): PgcIndexPage {
        val array = data.optJSONArray("list")
        val items = ArrayList<PgcIndexItem>(array?.length() ?: 0)
        if (array != null) {
            for (i in 0 until array.length()) {
                val obj = array.optJSONObject(i) ?: continue
                val seasonId = obj.optLong("season_id", 0L)
                if (seasonId <= 0L) continue
                val title = obj.optString("title").trim()
                if (title.isBlank()) continue
                val badgeInfo = obj.optJSONObject("badge_info")
                val badgeText =
                    resolveBadge(
                        seasonStatus = obj.optInt("season_status"),
                        badgeInfoText = badgeInfo?.optString("text"),
                        badge = obj.optString("badge"),
                    )
                items.add(
                    PgcIndexItem(
                        seasonId = seasonId,
                        title = title,
                        coverUrl = obj.optString("cover").trim().takeIf { it.isNotBlank() },
                        badge = badgeText,
                        // A pink VIP or blue exclusive promotion must not tint a paid badge.
                        badgeColor = badgeInfo?.optString("bg_color")?.trim()?.takeIf { it.isNotBlank() && badgeText != "付费" },
                        score = obj.optString("score").trim().takeIf { it.isNotBlank() },
                        indexShow = obj.optString("index_show").trim().takeIf { it.isNotBlank() },
                        orderText = obj.optString("order").trim().takeIf { it.isNotBlank() },
                        isFinish = obj.optInt("is_finish", 0) == 1,
                        seasonType = obj.optInt("season_type", 0),
                    ),
                )
            }
        }
        val page = data.optInt("num", requestedPage).takeIf { it > 0 } ?: requestedPage
        return PgcIndexPage(
            items = items,
            page = page,
            hasNext = data.optInt("has_next", 0) == 1,
            total = data.optInt("total", 0),
        )
    }
}
