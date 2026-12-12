package blbl.cat3399.core.util

/**
 * Normalises the access badges that PGC listings return ("大会员" / "限免" / "付费" / "独家") and
 * gives each kind its own colour, so VIP-only and paid content are distinguishable at a glance
 * instead of sharing one grey chip.
 */
fun pgcAccessBadgeTextOf(rawBadges: Iterable<String?>): String? {
    val badges = rawBadges.mapNotNull { it?.trim()?.takeIf(String::isNotBlank) }
    if (badges.isEmpty()) return null

    fun anyContains(token: String): Boolean = badges.any { it.contains(token) }

    // 付费 first: when an entry is both VIP and paid, the paid label is the one worth surfacing.
    return when {
        anyContains("付费") -> "付费"
        anyContains("大会员") || anyContains("会员") -> "大会员"
        anyContains("限免") -> "限免"
        else -> null
    }
}

fun pgcAccessBadgeTextOf(vararg rawBadges: String?): String? = pgcAccessBadgeTextOf(rawBadges.asIterable())

/** Brand-ish colours per badge kind; used when the API does not provide `badge_info.bg_color`. */
fun pgcAccessBadgeColorOf(rawBadges: Iterable<String?>): Int? {
    val badges = rawBadges.mapNotNull { it?.trim()?.takeIf(String::isNotBlank) }
    if (badges.isEmpty()) return null

    fun anyContains(token: String): Boolean = badges.any { it.contains(token) }

    return when {
        anyContains("付费") -> 0xFFFF7A00.toInt()
        anyContains("大会员") || anyContains("会员") -> 0xFFFB7299.toInt()
        anyContains("限免") -> 0xFF2FA84F.toInt()
        anyContains("独家") -> 0xFF4C8DFF.toInt()
        else -> null
    }
}

fun pgcAccessBadgeColorOf(vararg rawBadges: String?): Int? = pgcAccessBadgeColorOf(rawBadges.asIterable())
