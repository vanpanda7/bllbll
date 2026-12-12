package blbl.cat3399.core.ui

import blbl.cat3399.core.net.BiliClient

/**
 * Column-count policy for the app's grids.
 *
 * The `resolve*` functions are pure so they can be unit tested; the `*ForWidthDp` entry points are
 * thin wrappers that pull the current preference values (and the portrait-only override).
 */
object GridSpanPolicy {
    private const val MIN_SPAN = 1
    private const val MAX_SPAN = 6

    // ---------------------------------------------------------------- pure resolvers

    fun resolveFixedSpanCount(
        widthDp: Float,
        overrideSpanCount: Int,
        portraitOverrideSpanCount: Int = 0,
    ): Int {
        portraitOverrideSpanCount.takeIf { it in MIN_SPAN..MAX_SPAN }?.let { return it }
        if (overrideSpanCount > 0) return overrideSpanCount.coerceIn(MIN_SPAN, MAX_SPAN)
        return when {
            widthDp >= 1100f -> 4
            widthDp >= 800f -> 3
            else -> 2
        }
    }

    fun resolveDynamicSpanCount(
        widthDp: Float,
        dynamicOverrideSpanCount: Int,
        globalOverrideSpanCount: Int,
        portraitOverrideSpanCount: Int = 0,
    ): Int {
        portraitOverrideSpanCount.takeIf { it in MIN_SPAN..MAX_SPAN }?.let { return it }
        if (dynamicOverrideSpanCount > 0) return dynamicOverrideSpanCount.coerceIn(MIN_SPAN, MAX_SPAN)
        return resolveFixedSpanCount(
            widthDp = widthDp,
            overrideSpanCount = globalOverrideSpanCount,
        )
    }

    fun resolveAutoSpanCount(
        widthDp: Float,
        overrideSpanCount: Int,
        uiScale: Float,
        minCardWidthDp: Float = 210f,
        minSpan: Int = 2,
        maxSpan: Int = MAX_SPAN,
        portraitOverrideSpanCount: Int = 0,
    ): Int {
        portraitOverrideSpanCount.takeIf { it in MIN_SPAN..MAX_SPAN }?.let { return it }
        if (overrideSpanCount > 0) return overrideSpanCount.coerceIn(MIN_SPAN, MAX_SPAN)
        val minWidthDp = minCardWidthDp * uiScale
        if (minWidthDp <= 0f) return minSpan.coerceIn(MIN_SPAN, MAX_SPAN)
        val raw = (widthDp / minWidthDp).toInt()
        return raw.coerceIn(minSpan, maxSpan)
    }

    // ---------------------------------------------------------------- app entry points

    fun fixedSpanCountForWidthDp(widthDp: Float, overrideSpanCount: Int): Int =
        resolveFixedSpanCount(
            widthDp = widthDp,
            overrideSpanCount = overrideSpanCount,
            portraitOverrideSpanCount = portraitOverrideOrZero(),
        )

    fun dynamicSpanCountForWidthDp(widthDp: Float, dynamicOverrideSpanCount: Int, globalOverrideSpanCount: Int): Int =
        resolveDynamicSpanCount(
            widthDp = widthDp,
            dynamicOverrideSpanCount = dynamicOverrideSpanCount,
            globalOverrideSpanCount = globalOverrideSpanCount,
            portraitOverrideSpanCount = portraitOverrideOrZero(),
        )

    fun autoSpanCountForWidthDp(
        widthDp: Float,
        overrideSpanCount: Int,
        uiScale: Float,
        minCardWidthDp: Float = 210f,
        minSpan: Int = 2,
        maxSpan: Int = MAX_SPAN,
    ): Int =
        resolveAutoSpanCount(
            widthDp = widthDp,
            overrideSpanCount = overrideSpanCount,
            uiScale = uiScale,
            minCardWidthDp = minCardWidthDp,
            minSpan = minSpan,
            maxSpan = maxSpan,
            portraitOverrideSpanCount = portraitOverrideOrZero(),
        )

    /**
     * Portrait-only column override (`0` = follow the regular setting).
     *
     * A phone running this TV-first UI sees a normalized width that still yields 4 columns, which
     * makes cards tiny. Returning 0 when not in portrait keeps TV/landscape behaviour untouched.
     */
    private fun portraitOverrideOrZero(): Int {
        val prefs = runCatching { BiliClient.prefs }.getOrNull() ?: return 0
        if (!runCatching { prefs.isPortraitLayout() }.getOrDefault(false)) return 0
        return runCatching { prefs.portraitGridSpanCount }.getOrDefault(0)
    }
}
