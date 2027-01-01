package com.m3p.gallery.model

import android.net.Uri
import com.m3p.gallery.R
import java.util.Locale
import kotlin.math.abs

enum class MediaKind {
    PHOTO,
    VIDEO,
    AUDIO,
    PDF,
    TEXT,
    ARCHIVE,
    OTHER
}

enum class MediaFilter {
    ALL,
    PHOTOS,
    VIDEOS,
    FILES,
    FAVORITES
}

enum class SortOrder(val id: String, val labelRes: Int) {
    NEWEST("newest", R.string.sort_newest),
    OLDEST("oldest", R.string.sort_oldest),
    LARGEST("largest", R.string.sort_largest),
    NAME("name", R.string.sort_name),
    TYPE("type", R.string.sort_type);

    companion object {
        fun fromId(id: String?): SortOrder =
            entries.firstOrNull { it.id == id } ?: NEWEST
    }
}

data class MediaDetails(
    val bitrateBps: Long = 0L,
    val fps: Float = 0f,
    val hasAudio: Boolean? = null,
    val cameraModel: String? = null,
    val exposureSummary: String? = null
)

data class MediaItem(
    val id: Long,
    val uri: Uri,
    val displayName: String,
    val mimeType: String,
    val dateAddedSec: Long,
    val sizeBytes: Long,
    val width: Int,
    val height: Int,
    val durationMs: Long,
    val bucketName: String,
    val kind: MediaKind,
    val isSafItem: Boolean = false
) {
    val isVideo: Boolean
        get() = kind == MediaKind.VIDEO

    val isPhoto: Boolean
        get() = kind == MediaKind.PHOTO

    val isFile: Boolean
        get() = kind != MediaKind.PHOTO && kind != MediaKind.VIDEO

    val aspectRatio: Float
        get() = if (isFile) {
            when ((abs(id) % 3L).toInt()) {
                0 -> 0.88f
                1 -> 0.78f
                else -> 0.96f
            }
        } else {
            computeAspectRatio(width, height, id)
        }

    fun formatDuration(): String = formatDurationMs(durationMs)

    fun shortExtension(): String = extractExtension(displayName, mimeType, isVideo)

    fun formatSize(): String = formatSizeBytes(sizeBytes)

    fun formatAspectLabel(): String = computeAspectLabel(width, height)

    fun formatMegapixels(): String? = computeMegapixels(width, height)

    companion object {
        fun classifyKind(mimeType: String, displayName: String): MediaKind {
            val mime = mimeType.lowercase(Locale.US)
            val ext = displayName.substringAfterLast('.', "").lowercase(Locale.US)
            return when {
                mime.startsWith("image/") -> MediaKind.PHOTO
                mime.startsWith("video/") -> MediaKind.VIDEO
                mime.startsWith("audio/") || ext in setOf("mp3", "wav", "ogg", "m4a", "flac", "aac") -> MediaKind.AUDIO
                mime == "application/pdf" || ext == "pdf" -> MediaKind.PDF
                mime.startsWith("text/") || mime in setOf(
                    "application/json",
                    "application/xml",
                    "application/javascript"
                ) || ext in setOf(
                    "txt", "md", "json", "xml", "csv", "log", "kt", "java", "py", "js", "ts", "html", "css", "yaml", "yml", "sh", "ini", "conf"
                ) -> MediaKind.TEXT
                mime in setOf(
                    "application/zip",
                    "application/x-zip-compressed",
                    "application/x-rar-compressed",
                    "application/x-7z-compressed",
                    "application/vnd.android.package-archive",
                    "application/gzip"
                ) || ext in setOf("zip", "rar", "7z", "tar", "gz", "apk") -> MediaKind.ARCHIVE
                else -> MediaKind.OTHER
            }
        }

        fun computeAspectRatio(width: Int, height: Int, seed: Long): Float {
            if (width > 0 && height > 0) {
                return (height.toFloat() / width.toFloat()).coerceIn(0.55f, 1.85f)
            }
            return when ((abs(seed) % 4L).toInt()) {
                0 -> 1.33f
                1 -> 0.78f
                2 -> 1.0f
                else -> 1.48f
            }
        }

        fun computeAspectLabel(width: Int, height: Int): String {
            if (width <= 0 || height <= 0) return "-"
            val ratio = width.toFloat() / height.toFloat()
            val common = listOf(
                1f to "1:1",
                4f / 3f to "4:3",
                3f / 4f to "3:4",
                16f / 9f to "16:9",
                9f / 16f to "9:16",
                3f / 2f to "3:2",
                2f / 3f to "2:3",
                5f / 4f to "5:4",
                4f / 5f to "4:5"
            )
            for ((target, label) in common) {
                if (abs(ratio - target) <= 0.03f) return label
            }
            var a = width
            var b = height
            while (b != 0) {
                val t = a % b
                a = b
                b = t
            }
            val rw = width / a
            val rh = height / a
            return if (rw <= 32 && rh <= 32) {
                "$rw:$rh"
            } else {
                String.format(Locale.US, "%.2f:1", ratio)
            }
        }

        fun computeMegapixels(width: Int, height: Int): String? {
            if (width <= 0 || height <= 0) return null
            val mp = (width.toLong() * height.toLong()) / 1_000_000.0
            if (mp < 0.1) return null
            return String.format(Locale.US, "%.1f MP", mp)
        }

        fun formatDurationMs(durationMs: Long): String {
            val totalSec = (durationMs / 1000L).coerceAtLeast(0L)
            val hours = totalSec / 3600L
            val minutes = (totalSec % 3600L) / 60L
            val seconds = totalSec % 60L
            return if (hours > 0L) {
                String.format(Locale.US, "%d:%02d:%02d", hours, minutes, seconds)
            } else {
                String.format(Locale.US, "%d:%02d", minutes, seconds)
            }
        }

        fun extractExtension(displayName: String, mimeType: String, isVideo: Boolean): String {
            val dot = displayName.lastIndexOf('.')
            if (dot in 1 until displayName.length - 1) {
                return displayName.substring(dot + 1).uppercase(Locale.US).take(5)
            }
            val slash = mimeType.indexOf('/')
            if (slash in 0 until mimeType.length - 1) {
                return mimeType.substring(slash + 1).uppercase(Locale.US).take(5)
            }
            return if (isVideo) "VID" else "FILE"
        }

        fun formatSizeBytes(sizeBytes: Long): String {
            if (sizeBytes < 1024L) return "$sizeBytes B"
            val kb = sizeBytes / 1024.0
            if (kb < 1024.0) return String.format(Locale.US, "%.0f KB", kb)
            val mb = kb / 1024.0
            if (mb < 1024.0) return String.format(Locale.US, "%.1f MB", mb)
            return String.format(Locale.US, "%.2f GB", mb / 1024.0)
        }
    }
}
