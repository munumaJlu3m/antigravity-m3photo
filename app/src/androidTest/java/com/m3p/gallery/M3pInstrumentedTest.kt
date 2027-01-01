package com.m3p.gallery

import android.Manifest
import android.app.Activity
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Build
import androidx.test.core.app.ActivityScenario
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import androidx.test.rule.GrantPermissionRule
import androidx.test.uiautomator.By
import androidx.test.uiautomator.UiDevice
import androidx.test.uiautomator.Until
import com.m3p.gallery.data.MediaRepository
import com.m3p.gallery.data.ThumbnailLoader
import com.m3p.gallery.model.MediaFilter
import com.m3p.gallery.model.MediaKind
import com.m3p.gallery.model.SortOrder
import com.m3p.gallery.prefs.AppConfig
import com.m3p.gallery.prefs.AppLocale
import com.m3p.gallery.prefs.ExpressivePalette
import com.m3p.gallery.prefs.FavoritesStore
import com.m3p.gallery.prefs.FontChoice
import com.m3p.gallery.prefs.ThemeStyle
import com.m3p.gallery.ui.MainActivity
import com.m3p.gallery.ui.OnboardingActivity
import com.m3p.gallery.ui.ThemeEngine
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class M3pInstrumentedTest {

    @get:Rule
    val permissionRule: GrantPermissionRule = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
        GrantPermissionRule.grant(
            Manifest.permission.READ_MEDIA_IMAGES,
            Manifest.permission.READ_MEDIA_VIDEO,
            Manifest.permission.READ_MEDIA_AUDIO
        )
    } else {
        GrantPermissionRule.grant(Manifest.permission.READ_EXTERNAL_STORAGE)
    }

    @Test
    fun appBrandAndBrowserUploadIntentsResolveToM3photo() {
        val ctx = InstrumentationRegistry.getInstrumentation().targetContext
        assertEquals("m3photo", ctx.getString(R.string.app_name))
        val pm = ctx.packageManager

        val intents = listOf(
            Intent(Intent.ACTION_GET_CONTENT).apply {
                addCategory(Intent.CATEGORY_OPENABLE)
                type = "image/*"
            },
            Intent(Intent.ACTION_GET_CONTENT).apply {
                addCategory(Intent.CATEGORY_OPENABLE)
                type = "video/*"
            },
            Intent(Intent.ACTION_GET_CONTENT).apply {
                addCategory(Intent.CATEGORY_OPENABLE)
                type = "audio/*"
            },
            Intent(Intent.ACTION_GET_CONTENT).apply {
                addCategory(Intent.CATEGORY_OPENABLE)
                type = "application/pdf"
            },
            Intent(Intent.ACTION_GET_CONTENT).apply {
                addCategory(Intent.CATEGORY_OPENABLE)
                type = "text/*"
            },
            Intent(Intent.ACTION_GET_CONTENT).apply {
                addCategory(Intent.CATEGORY_OPENABLE)
                type = "*/*"
                putExtra(Intent.EXTRA_MIME_TYPES, arrayOf("image/*", "video/*", "application/pdf"))
            },
            Intent(Intent.ACTION_PICK).apply {
                type = "image/*"
            }
        )

        intents.forEach { intent ->
            val resolved = pm.queryIntentActivities(intent, PackageManager.MATCH_DEFAULT_ONLY)
            assertTrue(resolved.any { it.activityInfo.packageName == ctx.packageName })
        }
    }

    @Test
    fun bundledFontsAndAllEightLocalesLoadCleanly() {
        val ctx = InstrumentationRegistry.getInstrumentation().targetContext
        FontChoice.entries.forEach { font ->
            assertNotNull(font.typeface(ctx, false))
            assertNotNull(font.typeface(ctx, true))
        }
        AppLocale.entries.forEach { locale ->
            val wrapped = ThemeEngine.wrapLocale(ctx, locale)
            assertFalse(wrapped.getString(R.string.customize_title).isBlank())
            assertFalse(wrapped.getString(R.string.filter_files).isBlank())
            assertFalse(wrapped.getString(R.string.sort_type).isBlank())
            assertFalse(wrapped.getString(R.string.open_external_btn).isBlank())
            assertFalse(wrapped.getString(R.string.add_folder_btn).isBlank())
            assertFalse(wrapped.getString(R.string.palette_sakura).isBlank())
        }
    }

    @Test
    fun filesAndMediaDetailsAndFavoritesWork() {
        val ctx = InstrumentationRegistry.getInstrumentation().targetContext
        val all = MediaRepository.loadAll(ctx, MediaFilter.ALL, SortOrder.NEWEST)
        assertTrue(all.size >= 2)

        val video = all.firstOrNull { it.isVideo }
        assertNotNull(video)
        val details = MediaRepository.loadMediaDetails(ctx, video!!)
        assertNotNull(details.hasAudio)

        val files = MediaRepository.loadAll(ctx, MediaFilter.FILES, SortOrder.TYPE)
        assertTrue(files.isNotEmpty())
        assertTrue(files.all { it.isFile })

        files.firstOrNull { it.kind == MediaKind.TEXT }?.let { txt ->
            assertFalse(MediaRepository.readTextPreview(ctx, txt.uri).isEmpty())
        }
        files.firstOrNull { it.kind == MediaKind.PDF }?.let { pdf ->
            assertTrue(ThumbnailLoader.getPdfPageCount(ctx, pdf.uri) >= 1)
            assertNotNull(ThumbnailLoader.renderPdfPage(ctx, pdf.uri, 0, 320))
        }

        val sample = all.first()
        FavoritesStore.removeAll(ctx, listOf(sample.uri))
        assertFalse(FavoritesStore.isFavorite(ctx, sample.uri))
        assertTrue(FavoritesStore.toggle(ctx, sample.uri))
        assertTrue(FavoritesStore.isFavorite(ctx, sample.uri))
        val favOnly = MediaRepository.loadAll(ctx, MediaFilter.FAVORITES, SortOrder.NEWEST)
        assertTrue(favOnly.any { it.uri == sample.uri })
        FavoritesStore.removeAll(ctx, listOf(sample.uri))
    }

    @Test
    fun onboardingPersistsChoicesAndOpensGallery() {
        val ctx = InstrumentationRegistry.getInstrumentation().targetContext
        AppConfig.save(ctx, AppConfig(onboardingDone = false, appLocale = AppLocale.RU))
        val device = UiDevice.getInstance(InstrumentationRegistry.getInstrumentation())

        ActivityScenario.launch(OnboardingActivity::class.java).use {
            val m3Card = device.wait(Until.findObject(By.text("Material 3")), 4000)
            assertNotNull(m3Card)
            m3Card.click()
            Thread.sleep(300)

            val unboundedChip = device.wait(Until.findObject(By.text("Unbounded")), 3000)
            assertNotNull(unboundedChip)
            unboundedChip.click()
            Thread.sleep(300)

            val startBtn = device.wait(Until.findObject(By.text("Открыть")), 3000)
            assertNotNull(startBtn)
            startBtn.click()
            Thread.sleep(800)
        }

        val saved = AppConfig.load(ctx)
        assertTrue(saved.onboardingDone)
        assertEquals(ThemeStyle.EXPRESSIVE, saved.themeStyle)
        assertEquals(FontChoice.UNBOUNDED, saved.fontChoice)
        assertEquals(AppLocale.RU, saved.appLocale)
    }

    @Test
    fun dualThemeTokensTenPalettesSortAndSwipeDismissWork() {
        val ctx = InstrumentationRegistry.getInstrumentation().targetContext
        val amoled = ThemeEngine.tokens(ctx, AppConfig(themeStyle = ThemeStyle.AMOLED))
        assertFalse(amoled.isExpressive)
        assertEquals(0xFF000000.toInt(), amoled.bg)

        val explicitContainers = ExpressivePalette.entries
            .filter { it != ExpressivePalette.DYNAMIC }
            .map { palette ->
                val tok = ThemeEngine.tokens(
                    ctx,
                    AppConfig(themeStyle = ThemeStyle.EXPRESSIVE, expressivePalette = palette)
                )
                assertTrue(tok.isExpressive)
                assertTrue(tok.bg != amoled.bg)
                tok.primaryContainer
            }
            .toSet()
        assertEquals(9, explicitContainers.size)

        AppConfig.save(
            ctx,
            AppConfig(
                onboardingDone = true,
                themeStyle = ThemeStyle.EXPRESSIVE,
                expressivePalette = ExpressivePalette.VIOLET,
                sortOrder = SortOrder.NEWEST,
                appLocale = AppLocale.RU
            )
        )
        val device = UiDevice.getInstance(InstrumentationRegistry.getInstrumentation())

        ActivityScenario.launch(MainActivity::class.java).use {
            val sortPill = device.wait(Until.findObject(By.textContains("Новые")), 4000)
            assertNotNull(sortPill)
            assertNull(device.findObject(By.desc("Выберите файлы")))

            sortPill.click()
            val typeChoice = device.wait(Until.findObject(By.text("Тип")), 3000)
            assertNotNull(typeChoice)
            typeChoice.click()
            assertNotNull(device.wait(Until.findObject(By.textContains("Тип")), 3000))
            assertEquals(SortOrder.TYPE, AppConfig.load(ctx).sortOrder)

            val filesTab = device.wait(Until.findObject(By.text("Файлы")), 3000)
            assertNotNull(filesTab)
            filesTab.click()
            Thread.sleep(500)

            val settingsBtn = device.wait(Until.findObject(By.desc("Настройки")), 3000)
            assertNotNull(settingsBtn)
            settingsBtn.click()

            val themeHeader = device.wait(Until.findObject(By.text("Тема")), 3000)
            assertNotNull(themeHeader)
            assertNull(device.findObject(By.text("Готово")))
            assertNull(device.findObject(By.text("Done")))
            assertNull(device.findObject(By.text("Сортировка")))

            val center = themeHeader.visibleCenter
            device.swipe(center.x, (center.y - 60).coerceAtLeast(100), center.x, center.y + 900, 10)
            Thread.sleep(700)
            assertNull(device.findObject(By.text("Тема")))
        }
    }

    @Test
    fun pickerMultiSelectReturnsReadableUrisWithoutOnboardingBlock() {
        val ctx = InstrumentationRegistry.getInstrumentation().targetContext
        AppConfig.save(ctx, AppConfig(onboardingDone = false, appLocale = AppLocale.RU))
        val device = UiDevice.getInstance(InstrumentationRegistry.getInstrumentation())

        val pickIntent = Intent(ctx, MainActivity::class.java).apply {
            action = Intent.ACTION_GET_CONTENT
            addCategory(Intent.CATEGORY_OPENABLE)
            type = "*/*"
            putExtra(Intent.EXTRA_MIME_TYPES, arrayOf("image/*", "video/*"))
            putExtra(Intent.EXTRA_ALLOW_MULTIPLE, true)
        }

        ActivityScenario.launchActivityForResult<MainActivity>(pickIntent).use { scenario ->
            val recycler = device.wait(Until.findObject(By.clazz("androidx.recyclerview.widget.RecyclerView")), 5000)
            assertNotNull(recycler)
            Thread.sleep(800)

            val cards = recycler.children
            assertTrue(cards.size >= 2)
            cards[0].click()
            Thread.sleep(300)
            cards[1].click()
            Thread.sleep(300)

            val confirmBtn = device.wait(Until.findObject(By.textContains("Выбрать (2)")), 3000)
            assertNotNull(confirmBtn)
            confirmBtn.click()

            val result = scenario.result
            assertEquals(Activity.RESULT_OK, result.resultCode)
            val clip = result.resultData?.clipData
            assertNotNull(clip)
            assertEquals(2, clip!!.itemCount)

            for (i in 0 until clip.itemCount) {
                val uri = clip.getItemAt(i).uri
                ctx.contentResolver.openInputStream(uri)?.use { stream ->
                    assertTrue(stream.read() != -1)
                } ?: error("Null stream for $uri")
            }
        }
    }
}
