package blbl.cat3399.core.ui

import android.app.Activity
import android.content.pm.ActivityInfo
import blbl.cat3399.core.net.BiliClient
import blbl.cat3399.core.prefs.AppPrefs

/**
 * Applies the user's screen-orientation preference to the app shell.
 *
 * The manifest declares every activity as `sensorLandscape`, which suits TV/box hardware and stays
 * the default. This overrides that at runtime so a phone can run the UI upright. Player activities
 * opt out (see `BaseActivity.shouldApplyScreenOrientation`) and keep their own landscape handling.
 */
object ScreenOrientation {
    fun apply(activity: Activity) {
        if (activity.isFinishing || activity.isDestroyed) return
        val mode =
            runCatching { BiliClient.prefs.screenOrientationMode }.getOrNull()
                ?: AppPrefs.SCREEN_ORIENTATION_LANDSCAPE
        val requested =
            when (mode) {
                AppPrefs.SCREEN_ORIENTATION_PORTRAIT -> ActivityInfo.SCREEN_ORIENTATION_PORTRAIT
                AppPrefs.SCREEN_ORIENTATION_AUTO -> ActivityInfo.SCREEN_ORIENTATION_FULL_USER
                else -> ActivityInfo.SCREEN_ORIENTATION_SENSOR_LANDSCAPE
            }
        if (activity.requestedOrientation != requested) {
            activity.requestedOrientation = requested
        }
    }
}
