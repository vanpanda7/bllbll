package blbl.cat3399.core.api

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Test

/**
 * The catalogue endpoint is picky: `type` must stay `1` (using `2` returns `-400`), `st` mirrors
 * `season_type`, and unknown/blank filter values must not be forwarded.
 */
class PgcIndexApiParamsTest {
    @Test
    fun should_always_send_type_one_and_mirror_season_type() {
        val params =
            PgcIndexApi.buildResultParams(
                seasonType = PgcIndexApi.SEASON_TYPE_MOVIE,
                page = 1,
                pageSize = 30,
                filters = emptyMap(),
                orderField = null,
                sort = "0",
            )

        assertEquals("1", params["type"])
        assertEquals("2", params["season_type"])
        assertEquals("2", params["st"])
        assertEquals("0", params["sort"])
        assertEquals("1", params["page"])
        assertEquals("30", params["pagesize"])
        assertFalse(params.containsKey("order"))
    }

    @Test
    fun should_forward_selected_filters_and_skip_blank_ones() {
        val params =
            PgcIndexApi.buildResultParams(
                seasonType = PgcIndexApi.SEASON_TYPE_BANGUMI,
                page = 2,
                pageSize = 20,
                filters =
                    linkedMapOf(
                        "year" to "[2025,2026)",
                        "style_id" to "   ",
                        "area" to "-1",
                    ),
                orderField = "4",
                sort = "0",
            )

        assertEquals("[2025,2026)", params["year"])
        assertEquals("-1", params["area"])
        assertFalse(params.containsKey("style_id"))
        assertEquals("4", params["order"])
        assertEquals("2", params["page"])
    }

    @Test
    fun should_clamp_page_and_page_size_into_the_api_range() {
        val params =
            PgcIndexApi.buildResultParams(
                seasonType = PgcIndexApi.SEASON_TYPE_TV,
                page = 0,
                pageSize = 999,
                filters = emptyMap(),
                orderField = " ",
                sort = "1",
            )

        assertEquals("1", params["page"])
        assertEquals("50", params["pagesize"])
        assertFalse(params.containsKey("order"))
    }

    @Test
    fun all_supported_season_types_should_map_to_their_api_codes() {
        val expected =
            mapOf(
                PgcIndexApi.SEASON_TYPE_BANGUMI to "1",
                PgcIndexApi.SEASON_TYPE_MOVIE to "2",
                PgcIndexApi.SEASON_TYPE_DOCUMENTARY to "3",
                PgcIndexApi.SEASON_TYPE_GUOCHUANG to "4",
                PgcIndexApi.SEASON_TYPE_TV to "5",
                PgcIndexApi.SEASON_TYPE_VARIETY to "7",
            )

        expected.forEach { (seasonType, code) ->
            val params =
                PgcIndexApi.buildResultParams(
                    seasonType = seasonType,
                    page = 1,
                    pageSize = 20,
                    filters = emptyMap(),
                    orderField = null,
                    sort = "0",
                )
            assertEquals(code, params["season_type"])
            assertEquals(code, params["st"])
        }
    }
}
