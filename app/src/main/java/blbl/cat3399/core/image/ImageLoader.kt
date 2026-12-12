package blbl.cat3399.core.image

import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.drawable.ColorDrawable
import android.widget.ImageView
import androidx.collection.LruCache
import blbl.cat3399.R
import blbl.cat3399.core.log.AppLog
import blbl.cat3399.core.net.BiliClient
import okhttp3.HttpUrl.Companion.toHttpUrlOrNull
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.util.WeakHashMap
import kotlin.math.ceil

object ImageLoader {
    private const val TAG = "ImageLoader"

    /** Decoded size used when the view has not been laid out yet. */
    private const val DEFAULT_DECODE_PX = 512

    /** Never decode larger than this on the long side; a TV card is far smaller than a poster. */
    private const val MAX_DECODE_PX = 1024

    /** Sizes are bucketed so a card resize does not invalidate the whole cache. */
    private const val BUCKET_PX = 128

    private val placeholder = ColorDrawable(0xFF2A2A2A.toInt())
    private val inFlight = WeakHashMap<ImageView, Job>()
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
    private val requests = SharedImageRequests<Bitmap?>(scope)

    private val cache = object : LruCache<String, Bitmap>(maxCacheBytes()) {
        override fun sizeOf(key: String, value: Bitmap): Int = value.byteCount
    }

    fun loadInto(view: ImageView, url: String?) {
        val normalized = normalizeImageUrl(url)

        if (normalized == null) {
            view.setTag(R.id.tag_image_loader_url, null)
            inFlight.remove(view)?.cancel()
            if (view.drawable !== placeholder) view.setImageDrawable(placeholder)
            return
        }

        val lastUrl = view.getTag(R.id.tag_image_loader_url) as? String
        if (lastUrl == normalized) {
            // If we already have a non-placeholder image for the same URL, keep it to prevent
            // flicker on rebind (e.g. switching tabs triggers notifyItemRangeChanged).
            val drawable = view.drawable
            if (drawable != null && drawable !== placeholder) {
                inFlight.remove(view)?.cancel()
                return
            }
            // If the same URL is already loading, keep the current placeholder.
            val inFlightJob = inFlight[view]
            if (inFlightJob != null && inFlightJob.isActive) return
        } else {
            view.setTag(R.id.tag_image_loader_url, normalized)
            inFlight.remove(view)?.cancel()
        }

        // Decoding at the view's own size keeps a 1920x1080 cover (~8 MB) down to a few hundred KB,
        // which is the difference between a handful and a few hundred bitmaps in the cache.
        val targetPx = bucketPx(targetPxFor(view))
        val cacheKey = normalized + "@" + targetPx
        val cached = cache.get(cacheKey)
        if (cached != null) {
            view.setImageBitmap(cached)
            return
        }

        if (view.drawable !== placeholder) view.setImageDrawable(placeholder)
        val job = scope.launch {
            try {
                val bmp = requests.load(cacheKey) {
                    val bytes = BiliClient.getBytes(normalized)
                    withContext(Dispatchers.Default) { decodeSampled(bytes, targetPx) }
                        ?.also { cache.put(cacheKey, it) }
                }
                if (bmp != null && view.getTag(R.id.tag_image_loader_url) == normalized) {
                    view.setImageBitmap(bmp)
                }
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (t: Throwable) {
                AppLog.w(TAG, "load failed", t)
            }
        }
        inFlight[view] = job
    }

    /** Long side the view can actually show. */
    private fun targetPxFor(view: ImageView): Int {
        val width = if (view.width > 0) view.width else view.layoutParams?.width ?: 0
        val height = if (view.height > 0) view.height else view.layoutParams?.height ?: 0
        val longest = maxOf(width, height)
        if (longest in 1..MAX_DECODE_PX) return longest
        val resources = view.resources
        val screenPx =
            (resources.displayMetrics.widthPixels)
                .coerceAtMost(resources.displayMetrics.heightPixels)
        return screenPx.coerceIn(1, MAX_DECODE_PX).takeIf { screenPx > 0 } ?: DEFAULT_DECODE_PX
    }

    private fun bucketPx(px: Int): Int {
        val safe = px.coerceIn(1, MAX_DECODE_PX)
        return ceil(safe.toDouble() / BUCKET_PX).toInt() * BUCKET_PX
    }

    /**
     * Two-pass decode: read the bounds, then decode with a power-of-two [BitmapFactory.Options.inSampleSize]
     * so the bitmap roughly matches [targetPx] instead of the original resolution.
     */
    private fun decodeSampled(bytes: ByteArray, targetPx: Int): Bitmap? {
        if (bytes.isEmpty()) return null
        val bounds =
            BitmapFactory.Options().apply { inJustDecodeBounds = true }
        BitmapFactory.decodeByteArray(bytes, 0, bytes.size, bounds)
        val width = bounds.outWidth
        val height = bounds.outHeight
        if (width <= 0 || height <= 0) return null

        var sample = 1
        while (width / (sample * 2) >= targetPx || height / (sample * 2) >= targetPx) {
            sample *= 2
        }
        val options =
            BitmapFactory.Options().apply {
                inSampleSize = sample
                inPreferredConfig = Bitmap.Config.ARGB_8888
            }
        return BitmapFactory.decodeByteArray(bytes, 0, bytes.size, options)
    }

    private fun normalizeImageUrl(url: String?): String? {
        val raw = url?.trim().takeIf { !it.isNullOrBlank() } ?: return null
        if (raw.startsWith("//")) return "https:$raw"
        if (!raw.startsWith("http://")) return raw

        val host = raw.toHttpUrlOrNull()?.host?.lowercase().orEmpty()
        val isBiliCdn =
            host == "hdslb.com" ||
                host.endsWith(".hdslb.com") ||
                host == "bilibili.com" ||
                host.endsWith(".bilibili.com") ||
                host == "bilivideo.com" ||
                host.endsWith(".bilivideo.com") ||
                host == "bilivideo.cn" ||
                host.endsWith(".bilivideo.cn")
        return if (isBiliCdn) raw.replaceFirst("http://", "https://") else raw
    }

    private fun maxCacheBytes(): Int {
        val maxMemory = Runtime.getRuntime().maxMemory().toInt()
        return maxMemory / 8
    }
}
