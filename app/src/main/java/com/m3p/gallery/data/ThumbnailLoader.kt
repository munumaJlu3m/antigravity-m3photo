package com.m3p.gallery.data

import android.content.ContentUris
import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.ImageDecoder
import android.graphics.Matrix
import android.graphics.pdf.PdfRenderer
import android.media.ExifInterface
import android.media.MediaMetadataRetriever
import android.net.Uri
import android.os.Build
import android.os.CancellationSignal
import android.os.Handler
import android.os.Looper
import android.provider.MediaStore
import android.util.LruCache
import android.util.Size
import android.widget.ImageView
import com.m3p.gallery.model.MediaItem
import com.m3p.gallery.model.MediaKind
import java.util.WeakHashMap
import java.util.concurrent.Executors
import java.util.concurrent.Future

object ThumbnailLoader {
    private val maxMemoryKb = (Runtime.getRuntime().maxMemory() / 1024L).toInt()
    private val cacheSizeKb = (maxMemoryKb / 6).coerceIn(16 * 1024, 96 * 1024)

    private val memoryCache = object : LruCache<String, Bitmap>(cacheSizeKb) {
        override fun sizeOf(key: String, value: Bitmap): Int =
            (value.allocationByteCount / 1024).coerceAtLeast(1)
    }

    private val executor = Executors.newFixedThreadPool(4)
    private val mainHandler = Handler(Looper.getMainLooper())
    private val activeRequests = WeakHashMap<ImageView, PendingTask>()

    private data class PendingTask(
        val key: String,
        val signal: CancellationSignal,
        var future: Future<*>? = null
    )

    fun clearMemoryCache() {
        memoryCache.evictAll()
    }

    fun cancel(imageView: ImageView) {
        val pending = synchronized(activeRequests) { activeRequests.remove(imageView) }
        pending?.signal?.cancel()
        pending?.future?.cancel(false)
    }

    fun loadThumbnail(
        context: Context,
        item: MediaItem,
        targetWidthPx: Int,
        targetHeightPx: Int,
        imageView: ImageView
    ) {
        if (item.isFile && item.kind != MediaKind.PDF) {
            cancel(imageView)
            imageView.tag = null
            imageView.setImageDrawable(null)
            return
        }

        val bucketWidth = targetWidthPx.coerceIn(160, 720)
        val bucketHeight = targetHeightPx.coerceIn(160, 1080)
        val key = "${item.id}_${bucketWidth}x$bucketHeight"

        cancel(imageView)
        imageView.tag = key

        val cached = memoryCache.get(key)
        if (cached != null && !cached.isRecycled) {
            imageView.setImageBitmap(cached)
            return
        }

        imageView.setImageDrawable(null)
        val signal = CancellationSignal()
        val task = PendingTask(key, signal)
        synchronized(activeRequests) {
            activeRequests[imageView] = task
        }

        val appCtx = context.applicationContext
        task.future = executor.submit {
            if (signal.isCanceled) return@submit
            val bmp = decodeThumbnail(appCtx, item, bucketWidth, bucketHeight, signal)
            if (bmp != null && !signal.isCanceled) {
                memoryCache.put(key, bmp)
                mainHandler.post {
                    if (imageView.tag == key && !signal.isCanceled) {
                        imageView.alpha = 0f
                        imageView.setImageBitmap(bmp)
                        imageView.animate().alpha(1f).setDuration(180L).start()
                    }
                }
            }
        }
    }

    private fun decodeThumbnail(
        context: Context,
        item: MediaItem,
        targetWidth: Int,
        targetHeight: Int,
        signal: CancellationSignal
    ): Bitmap? {
        if (item.kind == MediaKind.PDF) {
            return renderPdfPage(context, item.uri, 0, targetWidth)
        }

        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            val loaded = runCatching {
                context.contentResolver.loadThumbnail(
                    item.uri,
                    Size(targetWidth, targetHeight),
                    signal
                )
            }.getOrNull()
            if (loaded != null) return loaded
        }

        if (signal.isCanceled) return null
        if (item.isVideo) {
            val rawId = runCatching { ContentUris.parseId(item.uri) }.getOrNull()
            if (rawId != null) {
                @Suppress("DEPRECATION")
                val legacy = runCatching {
                    MediaStore.Video.Thumbnails.getThumbnail(
                        context.contentResolver,
                        rawId,
                        MediaStore.Video.Thumbnails.MINI_KIND,
                        null
                    )
                }.getOrNull()
                if (legacy != null) return legacy
            }
            return decodeVideoFrameFallback(context, item.uri, targetWidth, targetHeight)
        }

        return decodeSampledBitmap(context, item.uri, targetWidth, targetHeight)
    }

    fun renderPdfPage(context: Context, uri: Uri, pageIndex: Int, targetWidth: Int): Bitmap? {
        return runCatching {
            context.contentResolver.openFileDescriptor(uri, "r")?.use { pfd ->
                PdfRenderer(pfd).use { renderer ->
                    if (renderer.pageCount <= 0) return null
                    val safeIdx = pageIndex.coerceIn(0, renderer.pageCount - 1)
                    renderer.openPage(safeIdx).use { page ->
                        val ratio = page.height.toFloat() / page.width.toFloat().coerceAtLeast(1f)
                        val outW = targetWidth.coerceIn(240, 1800)
                        val outH = (outW * ratio).toInt().coerceIn(240, 2600)
                        val bmp = Bitmap.createBitmap(outW, outH, Bitmap.Config.ARGB_8888)
                        Canvas(bmp).drawColor(Color.WHITE)
                        page.render(bmp, null, null, PdfRenderer.Page.RENDER_MODE_FOR_DISPLAY)
                        bmp
                    }
                }
            }
        }.getOrNull()
    }

    fun getPdfPageCount(context: Context, uri: Uri): Int {
        return runCatching {
            context.contentResolver.openFileDescriptor(uri, "r")?.use { pfd ->
                PdfRenderer(pfd).use { it.pageCount }
            } ?: 0
        }.getOrDefault(0)
    }

    private fun decodeVideoFrameFallback(
        context: Context,
        uri: Uri,
        targetWidth: Int,
        targetHeight: Int
    ): Bitmap? {
        val retriever = MediaMetadataRetriever()
        return try {
            retriever.setDataSource(context, uri)
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O_MR1) {
                retriever.getScaledFrameAtTime(
                    0L,
                    MediaMetadataRetriever.OPTION_CLOSEST_SYNC,
                    targetWidth,
                    targetHeight
                )
            } else {
                retriever.getFrameAtTime(0L, MediaMetadataRetriever.OPTION_CLOSEST_SYNC)
            }
        } catch (_: Throwable) {
            null
        } finally {
            runCatching { retriever.release() }
        }
    }

    fun loadFullBitmap(context: Context, uri: Uri, maxDimPx: Int = 2048): Bitmap? {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
            val decoded = runCatching {
                val source = ImageDecoder.createSource(context.contentResolver, uri)
                ImageDecoder.decodeBitmap(source) { decoder, info, _ ->
                    val w = info.size.width
                    val h = info.size.height
                    val longest = maxOf(w, h)
                    if (longest > maxDimPx && maxDimPx > 0) {
                        val scale = maxDimPx.toFloat() / longest.toFloat()
                        decoder.setTargetSize(
                            (w * scale).toInt().coerceAtLeast(1),
                            (h * scale).toInt().coerceAtLeast(1)
                        )
                    }
                    decoder.allocator = ImageDecoder.ALLOCATOR_SOFTWARE
                }
            }.getOrNull()
            if (decoded != null) return decoded
        }
        return decodeSampledBitmap(context, uri, maxDimPx, maxDimPx)
    }

    private fun decodeSampledBitmap(
        context: Context,
        uri: Uri,
        reqWidth: Int,
        reqHeight: Int
    ): Bitmap? {
        val resolver = context.contentResolver
        val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        runCatching {
            resolver.openInputStream(uri)?.use { stream ->
                BitmapFactory.decodeStream(stream, null, bounds)
            }
        }
        if (bounds.outWidth <= 0 || bounds.outHeight <= 0) return null

        var inSampleSize = 1
        while (bounds.outHeight / (inSampleSize * 2) >= reqHeight &&
            bounds.outWidth / (inSampleSize * 2) >= reqWidth
        ) {
            inSampleSize *= 2
        }

        val opts = BitmapFactory.Options().apply {
            this.inSampleSize = inSampleSize
            inPreferredConfig = Bitmap.Config.ARGB_8888
        }
        val bitmap = runCatching {
            resolver.openInputStream(uri)?.use { stream ->
                BitmapFactory.decodeStream(stream, null, opts)
            }
        }.getOrNull() ?: return null

        val rotation = readExifRotation(context, uri)
        if (rotation == 0) return bitmap
        val matrix = Matrix().apply { postRotate(rotation.toFloat()) }
        val rotated = Bitmap.createBitmap(bitmap, 0, 0, bitmap.width, bitmap.height, matrix, true)
        if (rotated !== bitmap) bitmap.recycle()
        return rotated
    }

    private fun readExifRotation(context: Context, uri: Uri): Int {
        return runCatching {
            context.contentResolver.openInputStream(uri)?.use { stream ->
                val exif = ExifInterface(stream)
                when (exif.getAttributeInt(
                    ExifInterface.TAG_ORIENTATION,
                    ExifInterface.ORIENTATION_NORMAL
                )) {
                    ExifInterface.ORIENTATION_ROTATE_90 -> 90
                    ExifInterface.ORIENTATION_ROTATE_180 -> 180
                    ExifInterface.ORIENTATION_ROTATE_270 -> 270
                    else -> 0
                }
            } ?: 0
        }.getOrDefault(0)
    }
}
