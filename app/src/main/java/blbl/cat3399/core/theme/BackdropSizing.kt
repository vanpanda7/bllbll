package blbl.cat3399.core.theme

import kotlin.math.roundToInt

/** A single wallpaper should fit in an HD texture, even on a 4K display. */
internal object BackdropSizing {
    fun target(width: Int, height: Int): Pair<Int, Int> {
        require(width > 0 && height > 0)
        val longSide = maxOf(width, height)
        val shortSide = minOf(width, height)
        val scale = minOf(1.0, 1920.0 / longSide, 1080.0 / shortSide)
        return (width * scale).roundToInt().coerceAtLeast(1) to
            (height * scale).roundToInt().coerceAtLeast(1)
    }

    fun alpha(transparency: Int): Int = ((100 - transparency.coerceIn(0, 100)) * 255 + 50) / 100
}
