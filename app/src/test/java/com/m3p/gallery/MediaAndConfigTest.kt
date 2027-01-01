package com.m3p.gallery

import com.m3p.gallery.model.MediaFilter
import com.m3p.gallery.model.MediaItem
import com.m3p.gallery.model.MediaKind
import com.m3p.gallery.model.SortOrder
import com.m3p.gallery.prefs.AppConfig
import com.m3p.gallery.prefs.AppLocale
import com.m3p.gallery.prefs.ExpressivePalette
import com.m3p.gallery.prefs.FontChoice
import com.m3p.gallery.prefs.ThemeStyle
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class MediaAndConfigTest {

    @Test
    fun aspectRatioAndLabelsWorkCleanly() {
        assertEquals(1.85f, MediaItem.computeAspectRatio(100, 500, 1L), 0.001f)
        assertEquals(0.55f, MediaItem.computeAspectRatio(500, 100, 1L), 0.001f)
        assertEquals(1.25f, MediaItem.computeAspectRatio(1080, 1350, 1L), 0.001f)
        assertEquals("9:16", MediaItem.computeAspectLabel(720, 1280))
        assertEquals("16:9", MediaItem.computeAspectLabel(1920, 1080))
        assertEquals("1:1", MediaItem.computeAspectLabel(900, 900))
        assertEquals("3:4", MediaItem.computeAspectLabel(960, 1280))
    }

    @Test
    fun megapixelsAndSizeFormattingWork() {
        assertEquals("2.1 MP", MediaItem.computeMegapixels(1920, 1080))
        assertNull(MediaItem.computeMegapixels(100, 100))
        assertEquals("0:14", MediaItem.formatDurationMs(14_000L))
        assertEquals("1:01:05", MediaItem.formatDurationMs(3_665_000L))
        assertEquals("WEBP", MediaItem.extractExtension("sample.webp", "image/webp", false))
        assertEquals("1.5 MB", MediaItem.formatSizeBytes(1_572_864L))
    }

    @Test
    fun fileKindClassificationCoversMediaAndFiles() {
        assertEquals(MediaKind.PHOTO, MediaItem.classifyKind("image/jpeg", "photo.jpg"))
        assertEquals(MediaKind.VIDEO, MediaItem.classifyKind("video/mp4", "clip.mp4"))
        assertEquals(MediaKind.AUDIO, MediaItem.classifyKind("audio/wav", "ambient_tone.wav"))
        assertEquals(MediaKind.AUDIO, MediaItem.classifyKind("application/octet-stream", "track.mp3"))
        assertEquals(MediaKind.PDF, MediaItem.classifyKind("application/pdf", "guide_preview.pdf"))
        assertEquals(MediaKind.TEXT, MediaItem.classifyKind("application/json", "palette_config.json"))
        assertEquals(MediaKind.TEXT, MediaItem.classifyKind("text/plain", "notes_manifest.txt"))
        assertEquals(MediaKind.ARCHIVE, MediaItem.classifyKind("application/zip", "assets_bundle.zip"))
        assertEquals(MediaKind.OTHER, MediaItem.classifyKind("application/octet-stream", "data.bin"))
    }

    @Test
    fun defaultsLanguagesFontsPalettesSortAndThemesMatchRequirements() {
        val defaults = AppConfig()
        assertEquals(AppLocale.RU, defaults.appLocale)
        assertFalse(defaults.onboardingDone)
        assertEquals(8, AppLocale.entries.size)
        assertEquals(8, FontChoice.entries.size)
        assertTrue(FontChoice.entries.contains(FontChoice.UNBOUNDED))
        assertTrue(FontChoice.entries.contains(FontChoice.JURA))
        assertTrue(FontChoice.entries.contains(FontChoice.COMFORTAA))
        assertEquals(10, ExpressivePalette.entries.size)
        assertTrue(ExpressivePalette.entries.contains(ExpressivePalette.SAKURA))
        assertTrue(ExpressivePalette.entries.contains(ExpressivePalette.AMBER))
        assertTrue(ExpressivePalette.entries.contains(ExpressivePalette.TEAL))
        assertTrue(ExpressivePalette.entries.contains(ExpressivePalette.CRIMSON))
        assertTrue(ExpressivePalette.entries.contains(ExpressivePalette.SLATE))
        assertEquals(5, SortOrder.entries.size)
        assertEquals(SortOrder.TYPE, SortOrder.fromId("type"))
        assertEquals(SortOrder.NEWEST, SortOrder.fromId(null))
        assertEquals(5, MediaFilter.entries.size)
        assertTrue(MediaFilter.entries.contains(MediaFilter.FILES))
        assertEquals(ThemeStyle.AMOLED, ThemeStyle.fromId("unknown"))
        assertEquals(ThemeStyle.EXPRESSIVE, ThemeStyle.fromId("expressive"))
        assertEquals(ExpressivePalette.EMERALD, ExpressivePalette.fromId("emerald"))

        val exp = defaults.withThemeStyleDefaults(ThemeStyle.EXPRESSIVE)
        assertEquals(20, exp.cornerRadiusDp)
        assertEquals(8, exp.spacingDp)
        assertFalse(exp.showBorder)
    }
}
