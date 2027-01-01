package com.m3p.gallery.prefs

import android.content.Context
import android.content.SharedPreferences
import android.graphics.Typeface
import android.os.Build
import com.m3p.gallery.R
import com.m3p.gallery.model.SortOrder
import java.util.concurrent.ConcurrentHashMap

enum class ThemeStyle(val id: String) {
    AMOLED("amoled"),
    EXPRESSIVE("expressive");

    companion object {
        fun fromId(id: String?): ThemeStyle =
            entries.firstOrNull { it.id == id } ?: AMOLED
    }
}

enum class ExpressivePalette(val id: String, val labelRes: Int) {
    DYNAMIC("dynamic", R.string.palette_dynamic),
    VIOLET("violet", R.string.palette_violet),
    EMERALD("emerald", R.string.palette_emerald),
    TERRACOTTA("terracotta", R.string.palette_terracotta),
    COBALT("cobalt", R.string.palette_cobalt),
    SAKURA("sakura", R.string.palette_sakura),
    AMBER("amber", R.string.palette_amber),
    TEAL("teal", R.string.palette_teal),
    CRIMSON("crimson", R.string.palette_crimson),
    SLATE("slate", R.string.palette_slate);

    companion object {
        fun fromId(id: String?): ExpressivePalette =
            entries.firstOrNull { it.id == id } ?: DYNAMIC
    }
}

enum class FontChoice(
    val id: String,
    val labelRes: Int,
    private val familyName: String?,
    private val fontResId: Int?
) {
    GROTESK("sans", R.string.font_sans, "sans-serif", null),
    UNBOUNDED("unbounded", R.string.font_unbounded, null, R.font.font_unbounded),
    JURA("jura", R.string.font_jura, null, R.font.font_jura),
    COMFORTAA("comfortaa", R.string.font_comfortaa, null, R.font.font_comfortaa),
    MONO("mono", R.string.font_mono, "monospace", null),
    SERIF("serif", R.string.font_serif, "serif", null),
    CONDENSED("condensed", R.string.font_condensed, "sans-serif-condensed", null),
    LIGHT("light", R.string.font_light, "sans-serif-light", null);

    fun typeface(context: Context, bold: Boolean = false): Typeface {
        val resId = fontResId
        val base = if (resId != null) {
            fontCache.getOrPut(this) {
                runCatching { context.resources.getFont(resId) }.getOrDefault(Typeface.SANS_SERIF)
            }
        } else {
            Typeface.create(familyName ?: "sans-serif", Typeface.NORMAL)
        }
        if (!bold) return base
        return if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
            Typeface.create(base, 700, false)
        } else {
            Typeface.create(base, Typeface.BOLD)
        }
    }

    companion object {
        private val fontCache = ConcurrentHashMap<FontChoice, Typeface>()

        fun fromId(id: String?): FontChoice =
            entries.firstOrNull { it.id == id } ?: GROTESK
    }
}

enum class AppLocale(val id: String, val code: String, val nativeName: String) {
    RU("ru", "ru", "Русский"),
    EN("en", "en", "English"),
    ES("es", "es", "Español"),
    DE("de", "de", "Deutsch"),
    FR("fr", "fr", "Français"),
    PT("pt", "pt", "Português"),
    ZH("zh", "zh", "中文"),
    JA("ja", "ja", "日本語");

    companion object {
        fun fromId(id: String?): AppLocale =
            entries.firstOrNull { it.id == id } ?: RU
    }
}

data class AppConfig(
    val onboardingDone: Boolean = false,
    val themeStyle: ThemeStyle = ThemeStyle.AMOLED,
    val expressivePalette: ExpressivePalette = ExpressivePalette.DYNAMIC,
    val fontChoice: FontChoice = FontChoice.GROTESK,
    val textScale: Float = 1.0f,
    val columns: Int = 2,
    val spacingDp: Int = 4,
    val cornerRadiusDp: Int = 12,
    val showBorder: Boolean = true,
    val showBadges: Boolean = true,
    val monochromeMedia: Boolean = false,
    val squareCrop: Boolean = false,
    val sortOrder: SortOrder = SortOrder.NEWEST,
    val appLocale: AppLocale = AppLocale.RU
) {
    fun withThemeStyleDefaults(style: ThemeStyle): AppConfig {
        return if (style == ThemeStyle.EXPRESSIVE) {
            copy(
                themeStyle = style,
                cornerRadiusDp = 20,
                spacingDp = 8,
                showBorder = false
            )
        } else {
            copy(
                themeStyle = style,
                cornerRadiusDp = 12,
                spacingDp = 4,
                showBorder = true
            )
        }
    }

    companion object {
        private const val PREFS_NAME = "m3p_prefs"
        private const val KEY_ONBOARDING = "onboarding_done"
        private const val KEY_THEME = "theme_style"
        private const val KEY_PALETTE = "expressive_palette"
        private const val KEY_FONT = "font_choice"
        private const val KEY_SCALE = "text_scale"
        private const val KEY_COLUMNS = "columns"
        private const val KEY_SPACING = "spacing_dp"
        private const val KEY_RADIUS = "corner_radius_dp"
        private const val KEY_BORDER = "show_border"
        private const val KEY_BADGES = "show_badges"
        private const val KEY_MONO = "monochrome_media"
        private const val KEY_SQUARE = "square_crop"
        private const val KEY_SORT = "sort_order"
        private const val KEY_LOCALE = "app_locale"

        private fun prefs(context: Context): SharedPreferences =
            context.applicationContext.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)

        fun load(context: Context): AppConfig {
            val p = prefs(context)
            val style = ThemeStyle.fromId(p.getString(KEY_THEME, null))
            return AppConfig(
                onboardingDone = p.getBoolean(KEY_ONBOARDING, false),
                themeStyle = style,
                expressivePalette = ExpressivePalette.fromId(p.getString(KEY_PALETTE, null)),
                fontChoice = FontChoice.fromId(p.getString(KEY_FONT, null)),
                textScale = p.getFloat(KEY_SCALE, 1.0f).coerceIn(0.80f, 1.35f),
                columns = p.getInt(KEY_COLUMNS, 2).coerceIn(2, 4),
                spacingDp = p.getInt(KEY_SPACING, if (style == ThemeStyle.EXPRESSIVE) 8 else 4).coerceIn(0, 20),
                cornerRadiusDp = p.getInt(KEY_RADIUS, if (style == ThemeStyle.EXPRESSIVE) 20 else 12).coerceIn(0, 28),
                showBorder = p.getBoolean(KEY_BORDER, style == ThemeStyle.AMOLED),
                showBadges = p.getBoolean(KEY_BADGES, true),
                monochromeMedia = p.getBoolean(KEY_MONO, false),
                squareCrop = p.getBoolean(KEY_SQUARE, false),
                sortOrder = SortOrder.fromId(p.getString(KEY_SORT, null)),
                appLocale = AppLocale.fromId(p.getString(KEY_LOCALE, null))
            )
        }

        fun save(context: Context, config: AppConfig) {
            prefs(context).edit()
                .putBoolean(KEY_ONBOARDING, config.onboardingDone)
                .putString(KEY_THEME, config.themeStyle.id)
                .putString(KEY_PALETTE, config.expressivePalette.id)
                .putString(KEY_FONT, config.fontChoice.id)
                .putFloat(KEY_SCALE, config.textScale.coerceIn(0.80f, 1.35f))
                .putInt(KEY_COLUMNS, config.columns.coerceIn(2, 4))
                .putInt(KEY_SPACING, config.spacingDp.coerceIn(0, 20))
                .putInt(KEY_RADIUS, config.cornerRadiusDp.coerceIn(0, 28))
                .putBoolean(KEY_BORDER, config.showBorder)
                .putBoolean(KEY_BADGES, config.showBadges)
                .putBoolean(KEY_MONO, config.monochromeMedia)
                .putBoolean(KEY_SQUARE, config.squareCrop)
                .putString(KEY_SORT, config.sortOrder.id)
                .putString(KEY_LOCALE, config.appLocale.id)
                .apply()
        }
    }
}
