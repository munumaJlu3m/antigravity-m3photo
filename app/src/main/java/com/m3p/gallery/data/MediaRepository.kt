package com.m3p.gallery.data

import android.app.PendingIntent
import android.content.ContentUris
import android.content.Context
import android.media.ExifInterface
import android.media.MediaMetadataRetriever
import android.net.Uri
import android.os.Build
import android.provider.DocumentsContract
import android.provider.MediaStore
import android.provider.OpenableColumns
import com.m3p.gallery.model.MediaDetails
import com.m3p.gallery.model.MediaFilter
import com.m3p.gallery.model.MediaItem
import com.m3p.gallery.model.MediaKind
import com.m3p.gallery.model.SortOrder
import com.m3p.gallery.prefs.FavoritesStore
import com.m3p.gallery.prefs.SafFolderStore
import java.io.ByteArrayOutputStream
import java.util.Locale

object MediaSessionStore {
    @Volatile
    var items: List<MediaItem> = emptyList()
}

object MediaRepository {

    fun loadAll(
        context: Context,
        filter: MediaFilter,
        sortOrder: SortOrder
    ): List<MediaItem> {
        val result = ArrayList<MediaItem>(160)
        val seenUris = HashSet<String>(160)

        if (filter == MediaFilter.ALL || filter == MediaFilter.PHOTOS || filter == MediaFilter.FAVORITES) {
            queryImages(context, result, seenUris)
        }
        if (filter == MediaFilter.ALL || filter == MediaFilter.VIDEOS || filter == MediaFilter.FAVORITES) {
            queryVideos(context, result, seenUris)
        }
        if (filter == MediaFilter.ALL || filter == MediaFilter.FILES || filter == MediaFilter.FAVORITES) {
            queryAudio(context, result, seenUris)
            queryMediaStoreFiles(context, result, seenUris)
            querySafFolders(context, result, seenUris)
        }

        val filtered = when (filter) {
            MediaFilter.ALL -> result
            MediaFilter.PHOTOS -> result.filter { it.isPhoto }.toMutableList()
            MediaFilter.VIDEOS -> result.filter { it.isVideo }.toMutableList()
            MediaFilter.FILES -> result.filter { it.isFile }.toMutableList()
            MediaFilter.FAVORITES -> {
                val favs = FavoritesStore.loadAll(context)
                result.filter { favs.contains(it.uri.toString()) }.toMutableList()
            }
        }

        when (sortOrder) {
            SortOrder.NEWEST -> filtered.sortByDescending { it.dateAddedSec }
            SortOrder.OLDEST -> filtered.sortBy { it.dateAddedSec }
            SortOrder.LARGEST -> filtered.sortByDescending { it.sizeBytes }
            SortOrder.NAME -> filtered.sortBy { it.displayName.lowercase() }
            SortOrder.TYPE -> filtered.sortWith(compareBy<MediaItem> { it.kind.ordinal }.thenBy { it.shortExtension() }.thenByDescending { it.dateAddedSec })
        }
        return filtered
    }

    fun readTextPreview(context: Context, uri: Uri, maxBytes: Int = 65536): String {
        return runCatching {
            context.contentResolver.openInputStream(uri)?.use { stream ->
                val out = ByteArrayOutputStream()
                val buf = ByteArray(4096)
                var total = 0
                while (total < maxBytes) {
                    val read = stream.read(buf, 0, minOf(buf.size, maxBytes - total))
                    if (read <= 0) break
                    out.write(buf, 0, read)
                    total += read
                }
                out.toString(Charsets.UTF_8.name())
            } ?: ""
        }.getOrDefault("")
    }

    fun loadMediaDetails(context: Context, item: MediaItem): MediaDetails {
        if (item.isVideo || item.kind == MediaKind.AUDIO) {
            val retriever = MediaMetadataRetriever()
            var bitrate = 0L
            var fps = 0f
            var hasAudio: Boolean? = null
            runCatching {
                retriever.setDataSource(context, item.uri)
                bitrate = retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_BITRATE)?.toLongOrNull() ?: 0L
                val rawFps = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.M) {
                    retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_CAPTURE_FRAMERATE)?.toFloatOrNull()
                } else {
                    null
                }
                if (rawFps != null && rawFps > 0f) {
                    fps = rawFps
                } else if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P && item.durationMs > 0L) {
                    val frames = retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_VIDEO_FRAME_COUNT)?.toLongOrNull()
                    if (frames != null && frames > 0L) {
                        fps = frames.toFloat() / (item.durationMs.toFloat() / 1000f)
                    }
                }
                hasAudio = retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_HAS_AUDIO)
                    ?.equals("yes", ignoreCase = true) ?: (item.kind == MediaKind.AUDIO)
            }
            runCatching { retriever.release() }
            return MediaDetails(bitrateBps = bitrate, fps = fps, hasAudio = hasAudio)
        }

        if (!item.isPhoto) return MediaDetails()

        var camera: String? = null
        var exposure: String? = null
        runCatching {
            context.contentResolver.openInputStream(item.uri)?.use { stream ->
                val exif = ExifInterface(stream)
                val make = exif.getAttribute(ExifInterface.TAG_MAKE)?.trim().orEmpty()
                val model = exif.getAttribute(ExifInterface.TAG_MODEL)?.trim().orEmpty()
                val joined = listOf(make, model).filter { it.isNotEmpty() }.distinct().joinToString(" ")
                if (joined.isNotEmpty()) camera = joined

                val parts = mutableListOf<String>()
                exif.getAttribute(ExifInterface.TAG_F_NUMBER)?.toDoubleOrNull()?.let {
                    parts.add(String.format(Locale.US, "f/%.1f", it))
                }
                exif.getAttribute(ExifInterface.TAG_EXPOSURE_TIME)?.toDoubleOrNull()?.let { exp ->
                    if (exp > 0.0) {
                        if (exp < 1.0) {
                            parts.add("1/${(1.0 / exp).toInt().coerceAtLeast(1)}s")
                        } else {
                            parts.add(String.format(Locale.US, "%.1fs", exp))
                        }
                    }
                }
                @Suppress("DEPRECATION")
                val iso = exif.getAttribute(ExifInterface.TAG_ISO_SPEED_RATINGS)
                    ?: exif.getAttribute("PhotographicSensitivity")
                if (!iso.isNullOrBlank()) parts.add("ISO $iso")
                val focal = exif.getAttributeDouble(ExifInterface.TAG_FOCAL_LENGTH, -1.0)
                if (focal > 0.0) parts.add("${focal.toInt()}mm")
                if (parts.isNotEmpty()) exposure = parts.joinToString(" · ")
            }
        }
        return MediaDetails(cameraModel = camera, exposureSummary = exposure)
    }

    fun deleteMedia(context: Context, items: List<MediaItem>): PendingIntent? {
        if (items.isEmpty()) return null
        val safItems = items.filter { it.isSafItem }
        safItems.forEach { item ->
            runCatching { DocumentsContract.deleteDocument(context.contentResolver, item.uri) }
        }
        val mediaItems = items.filter { !it.isSafItem }.map { it.uri }
        if (mediaItems.isEmpty()) return null
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
            return MediaStore.createDeleteRequest(context.contentResolver, mediaItems)
        }
        mediaItems.forEach { uri ->
            runCatching { context.contentResolver.delete(uri, null, null) }
        }
        return null
    }

    private fun queryImages(context: Context, out: MutableList<MediaItem>, seen: MutableSet<String>) {
        val collection = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            MediaStore.Images.Media.getContentUri(MediaStore.VOLUME_EXTERNAL)
        } else {
            MediaStore.Images.Media.EXTERNAL_CONTENT_URI
        }
        val projection = arrayOf(
            MediaStore.Images.Media._ID,
            MediaStore.Images.Media.DISPLAY_NAME,
            MediaStore.Images.Media.MIME_TYPE,
            MediaStore.Images.Media.DATE_ADDED,
            MediaStore.Images.Media.SIZE,
            MediaStore.Images.Media.WIDTH,
            MediaStore.Images.Media.HEIGHT,
            MediaStore.Images.Media.ORIENTATION,
            MediaStore.Images.Media.BUCKET_DISPLAY_NAME
        )
        runCatching {
            context.contentResolver.query(
                collection,
                projection,
                null,
                null,
                "${MediaStore.Images.Media.DATE_ADDED} DESC"
            )?.use { cursor ->
                val idCol = cursor.getColumnIndexOrThrow(MediaStore.Images.Media._ID)
                val nameCol = cursor.getColumnIndexOrThrow(MediaStore.Images.Media.DISPLAY_NAME)
                val mimeCol = cursor.getColumnIndexOrThrow(MediaStore.Images.Media.MIME_TYPE)
                val dateCol = cursor.getColumnIndexOrThrow(MediaStore.Images.Media.DATE_ADDED)
                val sizeCol = cursor.getColumnIndexOrThrow(MediaStore.Images.Media.SIZE)
                val widthCol = cursor.getColumnIndexOrThrow(MediaStore.Images.Media.WIDTH)
                val heightCol = cursor.getColumnIndexOrThrow(MediaStore.Images.Media.HEIGHT)
                val orientCol = cursor.getColumnIndexOrThrow(MediaStore.Images.Media.ORIENTATION)
                val bucketCol = cursor.getColumnIndexOrThrow(MediaStore.Images.Media.BUCKET_DISPLAY_NAME)

                while (cursor.moveToNext()) {
                    val id = cursor.getLong(idCol)
                    val uri = ContentUris.withAppendedId(MediaStore.Images.Media.EXTERNAL_CONTENT_URI, id)
                    seen.add(uri.toString())
                    val rawW = cursor.getInt(widthCol)
                    val rawH = cursor.getInt(heightCol)
                    val orient = cursor.getInt(orientCol)
                    val rotated = orient == 90 || orient == 270
                    val w = if (rotated) rawH else rawW
                    val h = if (rotated) rawW else rawH
                    out.add(
                        MediaItem(
                            id = id,
                            uri = uri,
                            displayName = cursor.getString(nameCol) ?: "image_$id",
                            mimeType = cursor.getString(mimeCol) ?: "image/*",
                            dateAddedSec = cursor.getLong(dateCol),
                            sizeBytes = cursor.getLong(sizeCol),
                            width = w,
                            height = h,
                            durationMs = 0L,
                            bucketName = cursor.getString(bucketCol) ?: "Gallery",
                            kind = MediaKind.PHOTO
                        )
                    )
                }
            }
        }
    }

    private fun queryVideos(context: Context, out: MutableList<MediaItem>, seen: MutableSet<String>) {
        val collection = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            MediaStore.Video.Media.getContentUri(MediaStore.VOLUME_EXTERNAL)
        } else {
            MediaStore.Video.Media.EXTERNAL_CONTENT_URI
        }
        val projection = arrayOf(
            MediaStore.Video.Media._ID,
            MediaStore.Video.Media.DISPLAY_NAME,
            MediaStore.Video.Media.MIME_TYPE,
            MediaStore.Video.Media.DATE_ADDED,
            MediaStore.Video.Media.SIZE,
            MediaStore.Video.Media.WIDTH,
            MediaStore.Video.Media.HEIGHT,
            MediaStore.Video.Media.DURATION,
            MediaStore.Video.Media.BUCKET_DISPLAY_NAME
        )
        runCatching {
            context.contentResolver.query(
                collection,
                projection,
                null,
                null,
                "${MediaStore.Video.Media.DATE_ADDED} DESC"
            )?.use { cursor ->
                val idCol = cursor.getColumnIndexOrThrow(MediaStore.Video.Media._ID)
                val nameCol = cursor.getColumnIndexOrThrow(MediaStore.Video.Media.DISPLAY_NAME)
                val mimeCol = cursor.getColumnIndexOrThrow(MediaStore.Video.Media.MIME_TYPE)
                val dateCol = cursor.getColumnIndexOrThrow(MediaStore.Video.Media.DATE_ADDED)
                val sizeCol = cursor.getColumnIndexOrThrow(MediaStore.Video.Media.SIZE)
                val widthCol = cursor.getColumnIndexOrThrow(MediaStore.Video.Media.WIDTH)
                val heightCol = cursor.getColumnIndexOrThrow(MediaStore.Video.Media.HEIGHT)
                val durCol = cursor.getColumnIndexOrThrow(MediaStore.Video.Media.DURATION)
                val bucketCol = cursor.getColumnIndexOrThrow(MediaStore.Video.Media.BUCKET_DISPLAY_NAME)

                while (cursor.moveToNext()) {
                    val id = cursor.getLong(idCol)
                    val uri = ContentUris.withAppendedId(MediaStore.Video.Media.EXTERNAL_CONTENT_URI, id)
                    seen.add(uri.toString())
                    out.add(
                        MediaItem(
                            id = -id - 1L,
                            uri = uri,
                            displayName = cursor.getString(nameCol) ?: "video_$id",
                            mimeType = cursor.getString(mimeCol) ?: "video/*",
                            dateAddedSec = cursor.getLong(dateCol),
                            sizeBytes = cursor.getLong(sizeCol),
                            width = cursor.getInt(widthCol),
                            height = cursor.getInt(heightCol),
                            durationMs = cursor.getLong(durCol),
                            bucketName = cursor.getString(bucketCol) ?: "Videos",
                            kind = MediaKind.VIDEO
                        )
                    )
                }
            }
        }
    }

    private fun queryAudio(context: Context, out: MutableList<MediaItem>, seen: MutableSet<String>) {
        val collection = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            MediaStore.Audio.Media.getContentUri(MediaStore.VOLUME_EXTERNAL)
        } else {
            MediaStore.Audio.Media.EXTERNAL_CONTENT_URI
        }
        val projection = arrayOf(
            MediaStore.Audio.Media._ID,
            MediaStore.Audio.Media.DISPLAY_NAME,
            MediaStore.Audio.Media.MIME_TYPE,
            MediaStore.Audio.Media.DATE_ADDED,
            MediaStore.Audio.Media.SIZE,
            MediaStore.Audio.Media.DURATION
        )
        runCatching {
            context.contentResolver.query(
                collection,
                projection,
                null,
                null,
                "${MediaStore.Audio.Media.DATE_ADDED} DESC"
            )?.use { cursor ->
                val idCol = cursor.getColumnIndexOrThrow(MediaStore.Audio.Media._ID)
                val nameCol = cursor.getColumnIndexOrThrow(MediaStore.Audio.Media.DISPLAY_NAME)
                val mimeCol = cursor.getColumnIndexOrThrow(MediaStore.Audio.Media.MIME_TYPE)
                val dateCol = cursor.getColumnIndexOrThrow(MediaStore.Audio.Media.DATE_ADDED)
                val sizeCol = cursor.getColumnIndexOrThrow(MediaStore.Audio.Media.SIZE)
                val durCol = cursor.getColumnIndexOrThrow(MediaStore.Audio.Media.DURATION)

                while (cursor.moveToNext()) {
                    val id = cursor.getLong(idCol)
                    val uri = ContentUris.withAppendedId(MediaStore.Audio.Media.EXTERNAL_CONTENT_URI, id)
                    seen.add(uri.toString())
                    val name = cursor.getString(nameCol) ?: "audio_$id"
                    val mime = cursor.getString(mimeCol) ?: "audio/*"
                    val size = cursor.getLong(sizeCol)
                    if (size <= 0L) continue
                    out.add(
                        MediaItem(
                            id = 2_000_000_000L + id,
                            uri = uri,
                            displayName = name,
                            mimeType = mime,
                            dateAddedSec = cursor.getLong(dateCol),
                            sizeBytes = size,
                            width = 0,
                            height = 0,
                            durationMs = cursor.getLong(durCol),
                            bucketName = "Music",
                            kind = MediaKind.AUDIO
                        )
                    )
                }
            }
        }
    }

    private fun queryMediaStoreFiles(context: Context, out: MutableList<MediaItem>, seen: MutableSet<String>) {
        val collection = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            MediaStore.Files.getContentUri(MediaStore.VOLUME_EXTERNAL)
        } else {
            MediaStore.Files.getContentUri("external")
        }
        val projection = arrayOf(
            MediaStore.Files.FileColumns._ID,
            MediaStore.Files.FileColumns.DISPLAY_NAME,
            MediaStore.Files.FileColumns.MIME_TYPE,
            MediaStore.Files.FileColumns.DATE_ADDED,
            MediaStore.Files.FileColumns.SIZE,
            MediaStore.Files.FileColumns.MEDIA_TYPE,
            MediaStore.Files.FileColumns.BUCKET_DISPLAY_NAME
        )
        val selection = "${MediaStore.Files.FileColumns.MEDIA_TYPE} != ? AND ${MediaStore.Files.FileColumns.MEDIA_TYPE} != ? AND ${MediaStore.Files.FileColumns.SIZE} > 0"
        val args = arrayOf(
            MediaStore.Files.FileColumns.MEDIA_TYPE_IMAGE.toString(),
            MediaStore.Files.FileColumns.MEDIA_TYPE_VIDEO.toString()
        )
        runCatching {
            context.contentResolver.query(
                collection,
                projection,
                selection,
                args,
                "${MediaStore.Files.FileColumns.DATE_ADDED} DESC"
            )?.use { cursor ->
                val idCol = cursor.getColumnIndexOrThrow(MediaStore.Files.FileColumns._ID)
                val nameCol = cursor.getColumnIndexOrThrow(MediaStore.Files.FileColumns.DISPLAY_NAME)
                val mimeCol = cursor.getColumnIndexOrThrow(MediaStore.Files.FileColumns.MIME_TYPE)
                val dateCol = cursor.getColumnIndexOrThrow(MediaStore.Files.FileColumns.DATE_ADDED)
                val sizeCol = cursor.getColumnIndexOrThrow(MediaStore.Files.FileColumns.SIZE)
                val bucketCol = cursor.getColumnIndexOrThrow(MediaStore.Files.FileColumns.BUCKET_DISPLAY_NAME)

                while (cursor.moveToNext()) {
                    val id = cursor.getLong(idCol)
                    val uri = ContentUris.withAppendedId(collection, id)
                    val audioUri = ContentUris.withAppendedId(MediaStore.Audio.Media.EXTERNAL_CONTENT_URI, id)
                    if (seen.contains(uri.toString()) || seen.contains(audioUri.toString())) continue
                    val name = cursor.getString(nameCol) ?: continue
                    val mime = cursor.getString(mimeCol) ?: continue
                    val size = cursor.getLong(sizeCol)
                    if (size <= 0L) continue
                    val kind = MediaItem.classifyKind(mime, name)
                    if (kind == MediaKind.PHOTO || kind == MediaKind.VIDEO) continue
                    seen.add(uri.toString())
                    out.add(
                        MediaItem(
                            id = 4_000_000_000L + id,
                            uri = uri,
                            displayName = name,
                            mimeType = mime,
                            dateAddedSec = cursor.getLong(dateCol),
                            sizeBytes = size,
                            width = 0,
                            height = 0,
                            durationMs = 0L,
                            bucketName = cursor.getString(bucketCol) ?: "Files",
                            kind = kind
                        )
                    )
                }
            }
        }
    }

    private fun querySafFolders(context: Context, out: MutableList<MediaItem>, seen: MutableSet<String>) {
        val trees = SafFolderStore.loadTrees(context)
        if (trees.isEmpty()) return
        val proj = arrayOf(
            DocumentsContract.Document.COLUMN_DOCUMENT_ID,
            DocumentsContract.Document.COLUMN_DISPLAY_NAME,
            DocumentsContract.Document.COLUMN_MIME_TYPE,
            DocumentsContract.Document.COLUMN_LAST_MODIFIED,
            DocumentsContract.Document.COLUMN_SIZE
        )
        trees.forEach { treeUri ->
            runCatching {
                val rootId = DocumentsContract.getTreeDocumentId(treeUri)
                val folderLabel = rootId.substringAfterLast(':').substringAfterLast('/').ifEmpty { "Folder" }
                val childrenUri = DocumentsContract.buildChildDocumentsUriUsingTree(treeUri, rootId)
                context.contentResolver.query(childrenUri, proj, null, null, null)?.use { c ->
                    val idCol = c.getColumnIndex(DocumentsContract.Document.COLUMN_DOCUMENT_ID)
                    val nameCol = c.getColumnIndex(DocumentsContract.Document.COLUMN_DISPLAY_NAME)
                    val mimeCol = c.getColumnIndex(DocumentsContract.Document.COLUMN_MIME_TYPE)
                    val modCol = c.getColumnIndex(DocumentsContract.Document.COLUMN_LAST_MODIFIED)
                    val sizeCol = c.getColumnIndex(DocumentsContract.Document.COLUMN_SIZE)
                    while (c.moveToNext()) {
                        val docId = if (idCol >= 0) c.getString(idCol) else continue
                        val mime = (if (mimeCol >= 0) c.getString(mimeCol) else null) ?: "application/octet-stream"
                        if (mime == DocumentsContract.Document.MIME_TYPE_DIR) continue
                        val name = (if (nameCol >= 0) c.getString(nameCol) else null) ?: docId
                        val size = if (sizeCol >= 0) c.getLong(sizeCol) else 0L
                        val modSec = if (modCol >= 0) c.getLong(modCol) / 1000L else 0L
                        val docUri = DocumentsContract.buildDocumentUriUsingTree(treeUri, docId)
                        if (seen.contains(docUri.toString())) continue
                        val kind = MediaItem.classifyKind(mime, name)
                        seen.add(docUri.toString())
                        out.add(
                            MediaItem(
                                id = 6_000_000_000L + (docUri.toString().hashCode().toLong() and 0x7FFFFFFFL),
                                uri = docUri,
                                displayName = name,
                                mimeType = mime,
                                dateAddedSec = modSec,
                                sizeBytes = size,
                                width = 0,
                                height = 0,
                                durationMs = 0L,
                                bucketName = folderLabel,
                                kind = kind,
                                isSafItem = true
                            )
                        )
                    }
                }
            }
        }
    }

    fun resolveExternalUri(context: Context, uri: Uri, hintMime: String?): MediaItem {
        val resolver = context.contentResolver
        val mime = resolver.getType(uri) ?: hintMime ?: "application/octet-stream"
        var name = uri.lastPathSegment ?: "file"
        var size = 0L

        runCatching {
            resolver.query(uri, arrayOf(OpenableColumns.DISPLAY_NAME, OpenableColumns.SIZE), null, null, null)?.use { c ->
                if (c.moveToFirst()) {
                    val nIdx = c.getColumnIndex(OpenableColumns.DISPLAY_NAME)
                    val sIdx = c.getColumnIndex(OpenableColumns.SIZE)
                    if (nIdx >= 0) name = c.getString(nIdx) ?: name
                    if (sIdx >= 0) size = c.getLong(sIdx)
                }
            }
        }

        val kind = MediaItem.classifyKind(mime, name)
        var w = 0
        var h = 0
        var duration = 0L
        if (kind == MediaKind.VIDEO || kind == MediaKind.AUDIO) {
            val retriever = MediaMetadataRetriever()
            runCatching {
                retriever.setDataSource(context, uri)
                w = retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_VIDEO_WIDTH)?.toIntOrNull() ?: 0
                h = retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_VIDEO_HEIGHT)?.toIntOrNull() ?: 0
                duration = retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_DURATION)?.toLongOrNull() ?: 0L
            }
            runCatching { retriever.release() }
        }

        return MediaItem(
            id = uri.hashCode().toLong(),
            uri = uri,
            displayName = name,
            mimeType = mime,
            dateAddedSec = System.currentTimeMillis() / 1000L,
            sizeBytes = size,
            width = w,
            height = h,
            durationMs = duration,
            bucketName = "External",
            kind = kind
        )
    }
}
