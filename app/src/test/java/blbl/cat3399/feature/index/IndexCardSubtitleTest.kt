package blbl.cat3399.feature.index

import blbl.cat3399.core.api.PgcIndexApi
import blbl.cat3399.core.api.PgcIndexItem
import org.junit.Assert.assertEquals
import org.junit.Test

class IndexCardSubtitleTest {
    private val movie = PgcIndexItem(
        seasonId = 1L,
        title = "电影",
        coverUrl = null,
        badge = "付费",
        score = "8.0",
        indexShow = "2024年3月1日上映",
        orderText = "20万次播放",
        isFinish = true,
        seasonType = PgcIndexApi.SEASON_TYPE_MOVIE,
    )

    @Test
    fun filmShowsScoreAndYearWithoutTruncatedDateOrExtraStats() {
        assertEquals("8.0 分 · 2024", indexCardSubtitle(movie))
        assertEquals("8.0 分 · 2024", indexCardSubtitle(movie.copy(indexShow = "2024-03-01")))
    }

    @Test
    fun missingScoreUsesSortingDetailButDoesNotRepeatRelease() {
        assertEquals("2024 · 20万次播放", indexCardSubtitle(movie.copy(score = null)))
        assertEquals("2024", indexCardSubtitle(movie.copy(score = null, orderText = movie.indexShow)))
    }

    @Test
    fun episodeStatusAndNonDateTextStayIntact() {
        val show = movie.copy(seasonType = PgcIndexApi.SEASON_TYPE_BANGUMI, indexShow = "更新至第 9 话")
        assertEquals("8.0 分 · 更新至第 9 话", indexCardSubtitle(show))
        assertEquals("8.0 分 · 2026 特别篇", indexCardSubtitle(movie.copy(indexShow = "2026 特别篇")))
    }
}
