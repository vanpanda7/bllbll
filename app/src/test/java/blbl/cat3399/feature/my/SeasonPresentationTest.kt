package blbl.cat3399.feature.my

import blbl.cat3399.core.model.BangumiEpisode
import blbl.cat3399.core.model.BangumiEpisodeSection
import blbl.cat3399.core.model.BangumiSeasonDetail
import blbl.cat3399.core.util.pgcAccessBadgeColorOf
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class SeasonPresentationTest {
    private val episode = BangumiEpisode(
        epId = 1, aid = 2, cid = 3, bvid = "BV1", title = "1", longTitle = "",
        coverUrl = "episode", badge = null,
    )

    private val detail = BangumiSeasonDetail(
        seasonId = 42, title = "片名", coverUrl = "poster", subtitle = null, evaluate = null,
        ratingScore = null, views = null, danmaku = null, episodes = listOf(episode),
        extraSections = emptyList(), progressLastEpId = null, progressLastTimeSec = null, isFollowed = null,
    )

    @Test
    fun prefersLandscapeArtAndSkipsMissingCovers() {
        assertEquals("banner", detail.copy(bannerUrl = "banner").heroImage())
        val episodes = listOf(episode.copy(coverUrl = " "), episode)
        assertEquals("episode", detail.copy(bannerUrl = "", episodes = episodes).heroImage())
        assertEquals("poster", detail.copy(episodes = emptyList()).heroImage())
        assertNull(detail.copy(episodes = emptyList(), coverUrl = null).heroImage())
    }

    @Test
    fun displayUsesOnlyAvailableFactsAndDoesNotRepeatViews() {
        val film = detail.copy(
            typeName = "电影", releaseYear = "2022", area = " ", ratingScore = 7.0,
            subtitle = "1.2亿 次观看", views = 120_000_000, danmaku = 123,
        )
        assertEquals("电影   ·   2022", film.facts())
        assertEquals("7.0 分   ·   1.2亿 次观看   ·   123 条弹幕", film.statistics())
        assertEquals("更新至3集", detail.copy(ratingScore = Double.NaN, subtitle = "更新至3集").statistics())
        assertEquals("", detail.statistics())
    }

    @Test
    fun separateChargeWinsOverVipInTheHeaderAndEpisodeCard() {
        val vip = episode.copy(badge = "大会员")
        for (label in listOf("付费", "大会员特价", "霹雳套餐")) {
            val paid = episode.copy(epId = 4, badge = label)
            val film = detail.copy(episodes = listOf(vip, paid))
            assertEquals("付费", film.accessLabel())
            assertEquals(film.accessLabel(), paid.accessLabel())
            assertEquals(0xFFFF7A00.toInt(), pgcAccessBadgeColorOf(paid.accessLabel()))
            assertEquals(0xFFFB7299.toInt(), pgcAccessBadgeColorOf(vip.accessLabel()))
        }
    }

    @Test
    fun trailerCannotMakeUnknownEpisodesFree() {
        assertNull(detail.accessLabel())
        assertNull(detail.copy(episodes = emptyList()).accessLabel())
        for (label in listOf("免费", "限时免费", "限免")) {
            val trailer = BangumiEpisodeSection("预告", listOf(episode.copy(badge = label)))
            assertNull(detail.copy(extraSections = listOf(trailer)).accessLabel())
        }
    }

    @Test
    fun freeRequiresAnExplicitLabelOnEveryEpisode() {
        val free = episode.copy(badge = " 免费 ")
        assertEquals("免费", free.accessLabel())
        assertEquals("免费", detail.copy(episodes = listOf(free)).accessLabel())
        assertNull(detail.copy(episodes = listOf(free, episode)).accessLabel())
        assertEquals("限免", episode.copy(badge = "限时免费").accessLabel())
        assertEquals(0xFF2FA84F.toInt(), pgcAccessBadgeColorOf(free.accessLabel()))
    }

    @Test
    fun resumeUsesPlayerThresholdAndAvoidsLongEpisodeTitles() {
        assertEquals("继续观看  ·  第3集  ·  1:05", resumeLabel("3", 65))
        assertEquals("继续观看  ·  中文版  ·  0:05", resumeLabel("中文版", 5))
        assertEquals("继续观看  ·  1:01:02", resumeLabel(null, 3662))
        assertEquals("继续观看", resumeLabel("这是一段非常长的剧集标题", 4))
        assertEquals("继续观看", resumeLabel("", null))
    }
}
