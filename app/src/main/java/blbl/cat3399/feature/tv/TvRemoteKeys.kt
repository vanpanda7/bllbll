package blbl.cat3399.feature.tv

import android.view.KeyEvent

/** Delay a horizontal tap until key-up so holding a direction never starts another video. */
internal class TvRemoteKeys {
    enum class Action { Pass, Consume, Previous, Next, Player, List, Sidebar, FullScreen, Toggle, Play, Pause }

    private var pendingDirection: Int? = null

    fun reset() {
        pendingDirection = null
    }

    fun resolve(key: Int, down: Boolean, repeated: Boolean, cancelled: Boolean, inList: Boolean): Action {
        if (!down) {
            if (pendingDirection != key) return Action.Pass
            reset()
            if (cancelled || inList) return Action.Consume
            return if (key == KeyEvent.KEYCODE_DPAD_LEFT) Action.Previous else Action.Next
        }
        if (!repeated) reset()
        if (key == KeyEvent.KEYCODE_DPAD_LEFT || key == KeyEvent.KEYCODE_DPAD_RIGHT) {
            if (repeated && pendingDirection == key) {
                reset()
                return if (key == KeyEvent.KEYCODE_DPAD_LEFT) Action.Sidebar else Action.List
            }
            if (inList) return if (key == KeyEvent.KEYCODE_DPAD_LEFT) Action.Player else Action.Pass
            if (!repeated) pendingDirection = key
            return Action.Consume
        }
        val action = when (key) {
            KeyEvent.KEYCODE_MEDIA_PLAY_PAUSE, KeyEvent.KEYCODE_HEADSETHOOK, KeyEvent.KEYCODE_MENU -> Action.Toggle
            KeyEvent.KEYCODE_MEDIA_PAUSE -> Action.Pause
            KeyEvent.KEYCODE_MEDIA_PLAY -> Action.Play
            KeyEvent.KEYCODE_MEDIA_PREVIOUS, KeyEvent.KEYCODE_CHANNEL_UP -> Action.Previous
            KeyEvent.KEYCODE_MEDIA_NEXT, KeyEvent.KEYCODE_CHANNEL_DOWN -> Action.Next
            else -> if (inList) Action.Pass else when (key) {
                KeyEvent.KEYCODE_DPAD_UP -> Action.Previous
                KeyEvent.KEYCODE_DPAD_DOWN -> Action.Next
                KeyEvent.KEYCODE_DPAD_CENTER, KeyEvent.KEYCODE_ENTER, KeyEvent.KEYCODE_NUMPAD_ENTER -> Action.FullScreen
                else -> Action.Pass
            }
        }
        return if (repeated && action != Action.Pass) Action.Consume else action
    }
}
