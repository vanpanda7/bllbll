package blbl.cat3399.feature.player

import android.view.View
import blbl.cat3399.core.prefs.AppPrefs
import blbl.cat3399.core.prefs.PlayerPlaybackModes

internal fun PlayerActivity.initQuickSettings() {
    val controls = binding.quickSettings
    controls.root.visibility = View.VISIBLE
    controls.quickQuality.setOnClickListener { showResolutionDialog() }
    controls.quickDanmaku.setOnClickListener { showSettingsPanel(openDanmaku = true) }
    controls.quickSpeed.setOnClickListener { showSpeedDialog() }
    controls.quickMode.setOnClickListener { showPlaybackModeDialog() }
}

internal fun PlayerActivity.refreshQuickSettings() {
    val controls = binding.quickSettings
    val qn = selectedResolutionQn()
    controls.quickQuality.text = "画质  " + quickQualityLabel(qn)
    controls.quickDanmaku.text = if (session.danmaku.enabled) "弹幕  开" else "弹幕  关"
    controls.quickDanmaku.contentDescription = if (session.danmaku.enabled) "弹幕设置，已开启" else "弹幕设置，已关闭"
    controls.quickSpeed.text = "倍速  " + quickSpeedLabel(session.playbackSpeed)
    controls.quickSpeed.contentDescription = "播放速度，" + quickSpeedLabel(session.playbackSpeed)
    val mode = resolvedPlaybackMode()
    controls.quickMode.text = "模式  " + quickModeLabel(mode)
    controls.quickMode.contentDescription = "播放模式，" + PlayerPlaybackModes.label(mode)
}

internal fun quickQualityLabel(qn: Int): String =
    when {
        qn <= 0 -> "默认"
        qn == 129 -> qnLabel(qn)
        else -> qnLabel(qn).substringBefore(' ')
    }

internal fun quickSpeedLabel(speed: Float): String = speed.toString().removeSuffix(".0") + "×"

internal fun quickModeLabel(code: String): String =
    when (PlayerPlaybackModes.normalize(code)) {
        AppPrefs.PLAYER_PLAYBACK_MODE_LOOP_ONE -> "单集循环"
        AppPrefs.PLAYER_PLAYBACK_MODE_PAGE_LIST -> "列表连播"
        AppPrefs.PLAYER_PLAYBACK_MODE_PARTS_LIST -> "合集连播"
        AppPrefs.PLAYER_PLAYBACK_MODE_PARTS_LIST_THEN_RECOMMEND -> "合集后推荐"
        AppPrefs.PLAYER_PLAYBACK_MODE_RECOMMEND -> "推荐连播"
        AppPrefs.PLAYER_PLAYBACK_MODE_EXIT -> "播完退出"
        else -> "播完停留"
    }
