package blbl.cat3399.feature.index

import blbl.cat3399.core.api.PgcIndexApi
import blbl.cat3399.core.api.PgcIndexItem

private val releaseYear = Regex("""^([12][0-9]{3})(?:年|[-/.]|$)""")

internal fun indexCardSubtitle(item: PgcIndexItem): String {
    val movie = item.seasonType == PgcIndexApi.SEASON_TYPE_MOVIE
    val release = item.indexShow?.takeIf { it.isNotBlank() }
    val year = if (movie) release?.let { releaseYear.find(it)?.groupValues?.get(1) } else null
    return buildList {
        item.score?.takeIf { it.isNotBlank() }?.let { add("$it 分") }
        (year ?: release)?.let { add(it) }
        if (size < 2) {
            item.orderText
                ?.takeIf { it.isNotBlank() && release?.contains(it) != true && !it.endsWith("上映") }
                ?.let { add(it) }
        }
    }.joinToString(" · ")
}
