package blbl.cat3399.feature.my

import blbl.cat3399.core.model.BangumiEpisode
import blbl.cat3399.core.model.BangumiSeasonDetail
import blbl.cat3399.core.util.Format
import blbl.cat3399.core.util.pgcAccessBadgeTextOf
import java.util.Locale

internal fun BangumiSeasonDetail.heroImage(): String? =
    bannerUrl?.takeIf { it.isNotBlank() }
        ?: episodes.firstNotNullOfOrNull { it.coverUrl?.takeIf(String::isNotBlank) }
        ?: coverUrl

internal fun BangumiSeasonDetail.facts(): String =
    listOfNotNull(typeName, releaseYear, area).filter(String::isNotBlank).joinToString("   ·   ")

internal fun BangumiSeasonDetail.statistics(): String =
    buildList {
        ratingScore?.takeIf { it.isFinite() && it > 0 }?.let { add(String.format(Locale.CHINA, "%.1f 分", it)) }
        views?.let { add("${Format.count(it)} 次观看") }
        danmaku?.let { add("${Format.count(it)} 条弹幕") }
        if (isEmpty()) subtitle?.takeIf(String::isNotBlank)?.let { add(it) }
    }.joinToString("   ·   ")

internal fun BangumiEpisode.accessLabel(): String? =
    pgcAccessBadgeTextOf(badge) ?: badge?.trim()?.takeIf { it == "免费" }

internal fun BangumiSeasonDetail.accessLabel(): String? {
    // No badge does not imply free access. A free trailer does not make the feature free.
    val main = pgcAccessBadgeTextOf(episodes.map { it.badge })
    if (main == "付费") return main
    val extras = pgcAccessBadgeTextOf(extraSections.flatMap { it.episodes.map { ep -> ep.badge } })
    return pgcAccessBadgeTextOf(main, extras?.takeUnless { it == "限免" })
        ?: "免费".takeIf { episodes.isNotEmpty() && episodes.all { ep -> ep.badge?.trim() == "免费" } }
}

internal fun resumeLabel(episode: String?, seconds: Long?): String =
    buildList {
        add("继续观看")
        episode?.trim()?.takeIf { it.isNotBlank() && it.length <= 8 }?.let {
            add(if (it.all(Char::isDigit)) "第${it}集" else it)
        }
        seconds?.takeIf { it >= 5 }?.let { add(Format.clock(it)) }
    }.joinToString("  ·  ")
