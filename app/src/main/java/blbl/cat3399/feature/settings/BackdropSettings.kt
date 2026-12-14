package blbl.cat3399.feature.settings

import android.content.ActivityNotFoundException
import android.graphics.Bitmap
import android.view.LayoutInflater
import android.widget.SeekBar
import androidx.lifecycle.lifecycleScope
import blbl.cat3399.BuildConfig
import blbl.cat3399.core.io.DocumentPickerContract
import blbl.cat3399.core.net.BiliClient
import blbl.cat3399.core.theme.BackdropSizing
import blbl.cat3399.core.theme.UserBackdrop
import blbl.cat3399.core.tv.isTvDevice
import blbl.cat3399.core.ui.AppToast
import blbl.cat3399.core.ui.popup.AppPopup
import blbl.cat3399.core.ui.popup.PopupAction
import blbl.cat3399.core.ui.popup.PopupActionRole
import blbl.cat3399.databinding.ViewBackdropPreviewBinding
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch

internal class BackdropSettings(
    private val activity: SettingsActivity,
    private val onChanged: (presenceChanged: Boolean) -> Unit,
) {
    private var work: Job? = null
    private val picker = activity.registerForActivityResult(DocumentPickerContract()) { result ->
        when (result) {
            DocumentPickerContract.Result.Cancelled -> Unit
            is DocumentPickerContract.Result.Selected -> read { UserBackdrop.readSelection(activity, result.uri) }
            else -> AppToast.show(activity, "无法打开图片，请重新选择")
        }
    }
    private val tvPicker = TvBackdropPicker(activity, ::openSystemPicker) { uri, returnToGrid ->
        read(returnToGrid = returnToGrid) { UserBackdrop.readSelection(activity, uri) }
    }

    fun show() {
        if (work?.isActive == true) return
        if (!UserBackdrop.hasImage(activity)) return chooseImage()
        AppPopup.singleChoice(
            context = activity,
            title = "自定义背景图",
            items = listOf("调整透明度", "更换图片", "恢复主题背景"),
            checkedIndex = 0,
        ) { index, _ ->
            when (index) {
                0 -> read(replacing = false) { UserBackdrop.load(activity) }
                1 -> chooseImage()
                2 -> AppPopup.confirm(
                    context = activity,
                    title = "恢复主题背景",
                    message = "将移除应用内的背景图副本，原图会保留。",
                    positiveText = "恢复",
                    onPositive = { save(null, 75, replacing = true) },
                )
            }
        }
    }

    private fun chooseImage() {
        if (BuildConfig.STANDALONE_TV || activity.isTvDevice()) tvPicker.open() else openSystemPicker()
    }

    private fun openSystemPicker() {
        for (action in DocumentPickerContract.OpenAction.entries) {
            try {
                picker.launch(DocumentPickerContract.Request.Open(action, listOf("image/*")))
                return
            } catch (_: ActivityNotFoundException) {
                // Some TV boxes only offer GET_CONTENT.
            } catch (_: SecurityException) {
                continue
            }
        }
        AppPopup.message(activity, "无法选择图片", "请安装支持选择图片的文件管理器，再从本机或 U 盘选择。")
    }

    private fun read(
        replacing: Boolean = true,
        returnToGrid: (() -> Unit)? = null,
        source: suspend () -> Bitmap?,
    ): Job {
        work?.takeIf { it.isActive }?.let { return it }
        return activity.lifecycleScope.launch {
            val image = try {
                source()
            } catch (e: CancellationException) {
                throw e
            } catch (_: Exception) {
                null
            } catch (_: OutOfMemoryError) {
                null
            }
            if (image == null) AppToast.show(activity, "无法读取背景图，请更换图片")
            else preview(image, replacing, returnToGrid)
        }.also { work = it }
    }

    private fun preview(bitmap: Bitmap, replacing: Boolean, returnToGrid: (() -> Unit)?) {
        var percent = BiliClient.prefs.backdropTransparency
        AppPopup.custom(
            context = activity,
            title = "背景图预览",
            autoFocus = false,
            onBackPressed = returnToGrid?.let { reopen -> { reopen(); true } },
            actions = listOf(
                PopupAction(PopupActionRole.NEGATIVE, if (returnToGrid == null) "取消" else "重新选择", onClick = returnToGrid),
                PopupAction(PopupActionRole.POSITIVE, "保存") { save(bitmap, percent, replacing) },
            ),
        ) { context ->
            val view = ViewBackdropPreviewBinding.inflate(LayoutInflater.from(context))
            view.preview.setImageBitmap(bitmap)
            fun update(step: Int) {
                percent = step * 5
                view.preview.imageAlpha = BackdropSizing.alpha(percent)
                view.value.text = "透明度 $percent%　　左右调整，数值越大背景越淡"
            }
            view.transparency.apply {
                keyProgressIncrement = 1
                progress = percent / 5
                update(progress)
                setOnSeekBarChangeListener(object : SeekBar.OnSeekBarChangeListener {
                    override fun onProgressChanged(bar: SeekBar, progress: Int, fromUser: Boolean) = update(progress)
                    override fun onStartTrackingTouch(bar: SeekBar) = Unit
                    override fun onStopTrackingTouch(bar: SeekBar) = Unit
                })
                post { requestFocus() }
            }
            view.root
        }
    }

    private fun save(bitmap: Bitmap?, percent: Int, replacing: Boolean) {
        val hadImage = UserBackdrop.hasImage(activity)
        work = activity.lifecycleScope.launch {
            try {
                if (replacing) UserBackdrop.save(activity, bitmap)
                BiliClient.prefs.backdropTransparency = percent
                onChanged(hadImage != (bitmap != null))
            } catch (e: CancellationException) {
                throw e
            } catch (_: Exception) {
                AppToast.show(activity, "保存背景图失败，请检查可用空间")
            }
        }
    }
}
