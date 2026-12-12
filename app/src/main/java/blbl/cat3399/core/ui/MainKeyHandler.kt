package blbl.cat3399.core.ui

import android.view.KeyEvent

/**
 * Lets a root page consume hardware keys before the Activity's own DPAD/sidebar logic.
 *
 * View-level `setOnKeyListener` is unreliable for embedded players: focus lands on an inner view
 * (e.g. PlayerView's content frame), so the listener on the outer view never fires. The Activity
 * always receives the event first, which makes this the dependable seam for TV pages that own the
 * whole screen's key semantics.
 */
interface MainKeyHandler {
    /** @return true when the key was consumed. */
    fun handleMainKey(
        keyCode: Int,
        event: KeyEvent,
    ): Boolean
}
