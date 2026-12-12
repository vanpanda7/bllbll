package blbl.cat3399.feature.player

import android.os.SystemClock

/**
 * Carries the playback position from the full-screen player back to an embedded preview.
 *
 * `startActivityForResult` is fragile here (the player may leave the foreground without finishing,
 * be recreated by a configuration change, or be launched again before the caller resumes), so the
 * position is published to this small process-wide hand-off instead. The reader only accepts it
 * when it belongs to the same video and is reasonably fresh, which keeps a stale value from
 * yanking an unrelated preview somewhere random.
 */
object PlaybackHandoff {
    private const val MAX_AGE_MS = 5 * 60_000L

    @Volatile private var bvid: String = ""
    @Volatile private var cid: Long = -1L
    @Volatile private var positionMs: Long = -1L
    @Volatile private var updatedAtMs: Long = 0L

    fun publish(
        bvid: String,
        cid: Long,
        positionMs: Long,
    ) {
        if (positionMs <= 0L) return
        this.bvid = bvid
        this.cid = cid
        this.positionMs = positionMs
        this.updatedAtMs = SystemClock.elapsedRealtime()
    }

    /**
     * Returns the published position when it matches [bvid] or [cid], then clears it so it is not
     * applied twice.
     */
    fun consumeFor(
        bvid: String,
        cid: Long,
    ): Long? {
        if (positionMs <= 0L) return null
        if (SystemClock.elapsedRealtime() - updatedAtMs > MAX_AGE_MS) {
            positionMs = -1L
            return null
        }
        val cidMatches = cid > 0L && this.cid == cid
        val bvidMatches = bvid.isNotBlank() && this.bvid == bvid
        if (!cidMatches && !bvidMatches) return null
        val position = positionMs
        positionMs = -1L
        return position
    }
}
