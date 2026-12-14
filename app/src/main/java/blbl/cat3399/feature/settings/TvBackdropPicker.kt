package blbl.cat3399.feature.settings

import android.Manifest
import android.content.ContentResolver
import android.content.ContentUris
import android.content.pm.PackageManager
import android.graphics.Bitmap
import android.net.Uri
import android.os.Build
import android.provider.MediaStore
import android.util.Size
import android.view.KeyEvent
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import androidx.activity.result.contract.ActivityResultContracts
import androidx.core.content.ContextCompat
import androidx.core.view.doOnPreDraw
import androidx.core.view.isVisible
import androidx.lifecycle.lifecycleScope
import androidx.recyclerview.widget.GridLayoutManager
import androidx.recyclerview.widget.RecyclerView
import blbl.cat3399.core.ui.DpadGridController
import blbl.cat3399.core.ui.popup.AppPopup
import blbl.cat3399.core.ui.popup.PopupHandle
import blbl.cat3399.core.ui.popup.PopupModalSizing
import blbl.cat3399.core.ui.setDpadItemKeyHandler
import blbl.cat3399.databinding.ItemTvBackdropBinding
import blbl.cat3399.databinding.ViewTvBackdropPickerBinding
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Semaphore
import kotlinx.coroutines.sync.withPermit
import kotlinx.coroutines.withContext

internal fun backdropPermissions(sdk: Int): Array<String> = when {
    sdk >= 34 -> arrayOf(Manifest.permission.READ_MEDIA_IMAGES, Manifest.permission.READ_MEDIA_VISUAL_USER_SELECTED)
    sdk >= 33 -> arrayOf(Manifest.permission.READ_MEDIA_IMAGES)
    else -> arrayOf(Manifest.permission.READ_EXTERNAL_STORAGE)
}

/** Only TV uses MediaStore. The system picker remains available without library access. */
internal class TvBackdropPicker(
    private val activity: SettingsActivity,
    private val openSystemPicker: () -> Unit,
    private val select: (Uri, returnToGrid: () -> Unit) -> Job,
) {
    private val permissions = backdropPermissions(Build.VERSION.SDK_INT)
    private val request = activity.registerForActivityResult(ActivityResultContracts.RequestMultiplePermissions()) {
        if (canBrowse()) showGrid() else openSystemPicker()
    }

    private fun canBrowse() = permissions.any {
        ContextCompat.checkSelfPermission(activity, it) == PackageManager.PERMISSION_GRANTED
    }

    fun open() {
        if (canBrowse()) return showGrid()
        AppPopup.confirm(
            context = activity,
            title = "用遥控器选择背景图",
            message = "允许读取照片后，可以用方向键移动高亮框，按确定预览。也可以用系统相册单独选取一张图片。",
            positiveText = "继续授权",
            negativeText = "系统相册",
            onPositive = { request.launch(permissions) },
            onNegative = openSystemPicker,
        )
    }

    private fun showGrid(restoreId: Long? = null) {
        val session = SupervisorJob(activity.lifecycleScope.coroutineContext[Job])
        val scope = CoroutineScope(Dispatchers.Main.immediate + session)
        var controller: DpadGridController? = null
        var preview: Job? = null
        var handle: PopupHandle? = null
        handle = AppPopup.custom(
            context = activity,
            actions = emptyList(),
            autoFocus = false,
            modalSizing = PopupModalSizing(maxWidthDp = 760f),
            onBackPressed = { preview?.cancel(); false },
            onDismiss = {
                session.cancel()
                controller?.release()
                preview?.cancel()
            },
        ) { context ->
            val view = ViewTvBackdropPickerBinding.inflate(LayoutInflater.from(context))
            view.systemPicker.setOnClickListener {
                preview?.cancel()
                handle?.dismiss()
                openSystemPicker()
            }
            scope.launch {
                val photos = withContext(Dispatchers.IO) { queryPhotos(activity.contentResolver) }
                if (photos.isNullOrEmpty()) {
                    view.filename.text = if (photos == null) "无法读取图片，请使用系统相册" else "没有可用图片，请使用系统相册"
                    view.systemPicker.requestRemoteFocus()
                    return@launch
                }
                val start = photos.focusIndex(restoreId)
                val grid = view.photos
                val layout = GridLayoutManager(context, 4)
                var current = start
                grid.layoutManager = layout
                grid.itemAnimator = null
                view.systemPicker.setOnFocusChangeListener { _, focused ->
                    if (focused) {
                        view.position.text = ""
                        view.filename.text = "按确定打开系统相册，按下方向键返回图片列表"
                    }
                }
                view.systemPicker.setOnKeyListener { _, key, event ->
                    key == KeyEvent.KEYCODE_DPAD_DOWN && event.action == KeyEvent.ACTION_DOWN &&
                        layout.findViewByPosition(current)?.requestFocus() == true
                }
                grid.adapter = PhotoAdapter(
                    photos, scope,
                    onFocus = { index ->
                        current = index
                        view.position.text = "${index + 1} / ${photos.size}"
                        view.filename.text = "${photos[index].name}　·　按确定预览"
                    },
                    onPick = { photo ->
                        if (preview?.isActive != true) preview = select(photo.uri) { showGrid(photo.id) }
                    },
                )
                controller = DpadGridController(
                    grid,
                    object : DpadGridController.Callbacks {
                        override fun onTopEdge() = view.systemPicker.requestFocus()
                        override fun onLeftEdge() = true
                        override fun onRightEdge() = Unit
                        override fun canLoadMore() = false
                        override fun loadMore() = Unit
                    },
                ).also { it.install() }
                layout.scrollToPositionWithOffset(start, 0)
                grid.doOnPreDraw { layout.findViewByPosition(start)?.requestRemoteFocus() }
            }
            view.root
        }
    }

    // A permission dialog can return in touch mode, where requestFocus alone is ignored.
    private fun View.requestRemoteFocus() {
        if (isInTouchMode) requestFocusFromTouch() else requestFocus()
    }
}

internal data class BackdropPhoto(val id: Long, val name: String) {
    val uri: Uri get() = ContentUris.withAppendedId(MediaStore.Images.Media.EXTERNAL_CONTENT_URI, id)
}

// The system may have inserted or removed images while the preview was open.
internal fun List<BackdropPhoto>.focusIndex(restoreId: Long?): Int =
    if (restoreId == null) 0 else indexOfFirst { it.id == restoreId }.coerceAtLeast(0)

private fun queryPhotos(resolver: ContentResolver): List<BackdropPhoto>? {
    val columns = arrayOf(MediaStore.Images.Media._ID, MediaStore.Images.Media.DISPLAY_NAME)
    return try {
        resolver.query(
            MediaStore.Images.Media.EXTERNAL_CONTENT_URI, columns, null, null,
            "${MediaStore.Images.Media.DATE_ADDED} DESC, ${MediaStore.Images.Media._ID} DESC",
        )?.use { cursor ->
            buildList {
                while (cursor.moveToNext()) {
                    add(BackdropPhoto(cursor.getLong(0), cursor.getString(1) ?: "未命名图片"))
                }
            }
        }
    } catch (_: RuntimeException) {
        null
    }
}

private class PhotoAdapter(
    private val photos: List<BackdropPhoto>,
    private val scope: CoroutineScope,
    private val onFocus: (Int) -> Unit,
    private val onPick: (BackdropPhoto) -> Unit,
) : RecyclerView.Adapter<PhotoAdapter.Holder>() {
    private val readers = Semaphore(2)

    class Holder(val view: ItemTvBackdropBinding) : RecyclerView.ViewHolder(view.root) {
        var load: Job? = null
    }

    override fun getItemCount() = photos.size

    override fun onCreateViewHolder(parent: ViewGroup, viewType: Int) =
        Holder(ItemTvBackdropBinding.inflate(LayoutInflater.from(parent.context), parent, false))

    override fun onBindViewHolder(holder: Holder, position: Int) {
        val photo = photos[position]
        val view = holder.view
        fun highlight(focused: Boolean) {
            view.number.isVisible = focused
            view.thumbnail.alpha = if (focused) 1f else 0.68f
            if (focused) onFocus(position)
        }
        view.root.contentDescription = photo.name
        view.number.text = (position + 1).toString()
        view.root.setOnFocusChangeListener { _, focused -> highlight(focused) }
        view.root.setOnClickListener { onPick(photo) }
        // FocusFinder can jump diagonally into the previous row when the last row is short.
        view.root.setDpadItemKeyHandler { item, key, _ ->
            val forward = if (item.layoutDirection == View.LAYOUT_DIRECTION_RTL) {
                KeyEvent.KEYCODE_DPAD_LEFT
            } else {
                KeyEvent.KEYCODE_DPAD_RIGHT
            }
            position == photos.lastIndex && key == forward
        }
        highlight(view.root.isFocused)

        holder.load?.cancel()
        view.thumbnail.setImageDrawable(null)
        holder.load = scope.launch {
            val bitmap = readers.withPermit {
                withContext(Dispatchers.IO) { thumbnail(view.root.context.contentResolver, photo) }
            }
            view.thumbnail.setImageBitmap(bitmap)
        }
    }

    override fun onViewRecycled(holder: Holder) {
        holder.load?.cancel()
        holder.view.thumbnail.setImageDrawable(null)
    }

    @Suppress("DEPRECATION")
    private fun thumbnail(resolver: ContentResolver, photo: BackdropPhoto): Bitmap? = try {
        if (Build.VERSION.SDK_INT >= 29) {
            resolver.loadThumbnail(photo.uri, Size(320, 180), null)
        } else {
            MediaStore.Images.Thumbnails.getThumbnail(resolver, photo.id, MediaStore.Images.Thumbnails.MINI_KIND, null)
        }
    } catch (_: java.io.IOException) {
        null
    } catch (_: RuntimeException) {
        null
    }
}
