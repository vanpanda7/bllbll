package blbl.cat3399.feature.tv

/** Only request the segment being watched, plus a small lead at the next boundary. */
internal class TvDanmakuWindow {
    private val loaded = mutableSetOf<Int>()

    fun clear() = loaded.clear()

    fun next(positionMs: Long, durationMs: Long): Int? {
        val position = positionMs.coerceAtLeast(0)
        val current = segmentAt(position)
        if (current !in loaded) return current
        val boundary = current * SEGMENT_MS
        if (durationMs in 1..boundary || position < boundary - 15_000) return null
        return (current + 1).takeUnless { it in loaded }
    }

    /** Keep the previous segment for comments still crossing the screen at a boundary. */
    fun markLoaded(segment: Int): LongRange? {
        loaded.add(segment)
        val keep = (segment - 1).coerceAtLeast(1)..(segment + 1)
        if (!loaded.removeAll { it !in keep }) return null
        return (keep.first - 1) * SEGMENT_MS..(keep.last * SEGMENT_MS)
    }

    fun segmentAt(positionMs: Long) = (positionMs / SEGMENT_MS).toInt() + 1

    private companion object {
        const val SEGMENT_MS = 6 * 60_000L
    }
}
