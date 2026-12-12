package blbl.cat3399.core.theme

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.ImageDecoder
import android.net.Uri
import android.os.Build
import android.view.View
import android.widget.ImageView
import blbl.cat3399.core.net.BiliClient
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import java.io.File
import java.io.IOException
import java.lang.ref.WeakReference

/** Keeps a single resized copy. No storage permissions or long-lived access to the source URI. */
internal object UserBackdrop {
    private val lock = Mutex()
    private var cached = WeakReference<Bitmap>(null)
    @Volatile private var installed: Boolean? = null

    private fun file(context: Context) = File(context.noBackupFilesDir, "page-background.png")

    fun hasImage(context: Context): Boolean =
        installed ?: file(context).isFile.also { installed = it }

    suspend fun readSelection(context: Context, uri: Uri): Bitmap = withContext(Dispatchers.IO) {
        require(uri.scheme == "content")
        val resolver = context.contentResolver
        if (Build.VERSION.SDK_INT >= 28) {
            ImageDecoder.decodeBitmap(ImageDecoder.createSource(resolver, uri)) { decoder, info, _ ->
                val (width, height) = BackdropSizing.target(info.size.width, info.size.height)
                decoder.allocator = ImageDecoder.ALLOCATOR_SOFTWARE
                decoder.setTargetSize(width, height)
            }
        } else {
            val options = BitmapFactory.Options().apply { inJustDecodeBounds = true }
            resolver.openInputStream(uri)?.use { BitmapFactory.decodeStream(it, null, options) }
            val (width, height) = BackdropSizing.target(options.outWidth, options.outHeight)
            options.inJustDecodeBounds = false
            options.inSampleSize = 1
            while (maxOf(options.outWidth, options.outHeight) / options.inSampleSize / 2 >= maxOf(width, height)) {
                options.inSampleSize *= 2
            }
            val source = resolver.openInputStream(uri)?.use { BitmapFactory.decodeStream(it, null, options) }
                ?: throw IOException()
            Bitmap.createScaledBitmap(source, width, height, true)
        }
    }

    suspend fun load(context: Context): Bitmap? = withContext(Dispatchers.IO) {
        lock.withLock {
            cached.get() ?: BitmapFactory.decodeFile(file(context).path)?.also { cached = WeakReference(it) }
        }
    }

    suspend fun save(context: Context, bitmap: Bitmap?) = withContext(Dispatchers.IO) {
        lock.withLock {
            val dest = file(context)
            if (bitmap == null) {
                if (dest.exists() && !dest.delete()) throw IOException()
            } else {
                // Rename only after the entire PNG is written. Preserve both alpha and the old image on failure.
                val staged = File(context.noBackupFilesDir, "page-background.tmp")
                try {
                    staged.outputStream().buffered().use {
                        if (!bitmap.compress(Bitmap.CompressFormat.PNG, 100, it)) throw IOException()
                    }
                    if (!staged.renameTo(dest)) throw IOException()
                } finally {
                    staged.delete()
                }
            }
            cached = WeakReference(bitmap)
            installed = bitmap != null
        }
    }

    suspend fun display(view: ImageView) {
        if (!hasImage(view.context)) return
        val alpha = BackdropSizing.alpha(BiliClient.prefs.backdropTransparency)
        val bitmap = if (alpha > 0) load(view.context) else null
        view.setImageBitmap(bitmap)
        view.imageAlpha = alpha
        // Keep the base colour even at 100% transparency, including on the illustrated theme.
        view.visibility = View.VISIBLE
    }
}
