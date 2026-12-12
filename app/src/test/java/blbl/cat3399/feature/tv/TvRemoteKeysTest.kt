package blbl.cat3399.feature.tv

import android.view.KeyEvent
import blbl.cat3399.feature.tv.TvRemoteKeys.Action
import org.junit.Assert.assertEquals
import org.junit.Test

class TvRemoteKeysTest {
    private val keys = TvRemoteKeys()
    private fun press(key: Int, down: Boolean = true, repeat: Boolean = false, list: Boolean = false) =
        keys.resolve(key, down, repeat, cancelled = false, inList = list)

    @Test
    fun shortPressSkipsOnceAndLongPressOnlyMovesFocus() {
        for ((key, action, hold) in listOf(
            Triple(KeyEvent.KEYCODE_DPAD_LEFT, Action.Previous, Action.Sidebar),
            Triple(KeyEvent.KEYCODE_DPAD_RIGHT, Action.Next, Action.List),
        )) {
            assertEquals(Action.Consume, press(key))
            assertEquals(action, press(key, down = false))
            assertEquals(Action.Consume, press(key))
            assertEquals(hold, press(key, repeat = true))
            assertEquals(Action.Pass, press(key, down = false))
        }
    }

    @Test
    fun listOwnsItsNavigationAndHeldMediaKeysDoNotRepeat() {
        assertEquals(Action.Pass, press(KeyEvent.KEYCODE_DPAD_DOWN, list = true))
        assertEquals(Action.Pass, press(KeyEvent.KEYCODE_DPAD_CENTER, list = true))
        assertEquals(Action.Player, press(KeyEvent.KEYCODE_DPAD_LEFT, list = true))
        assertEquals(Action.Toggle, press(KeyEvent.KEYCODE_MENU, list = true))
        assertEquals(Action.Consume, press(KeyEvent.KEYCODE_MENU, repeat = true))
        assertEquals(Action.Next, press(KeyEvent.KEYCODE_MEDIA_NEXT))
        assertEquals(Action.Previous, press(KeyEvent.KEYCODE_MEDIA_PREVIOUS))
        assertEquals(Action.FullScreen, press(KeyEvent.KEYCODE_DPAD_CENTER))
        assertEquals(Action.Pass, press(KeyEvent.KEYCODE_BACK))
    }

    @Test
    fun cancelledPressAndLeavingPageNeverSkip() {
        val left = KeyEvent.KEYCODE_DPAD_LEFT
        press(left)
        assertEquals(Action.Consume, keys.resolve(left, false, false, cancelled = true, inList = false))
        press(left)
        keys.reset()
        assertEquals(Action.Pass, press(left, down = false))
    }
}
