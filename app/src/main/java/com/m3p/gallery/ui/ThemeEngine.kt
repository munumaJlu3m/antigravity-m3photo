package com.m3p.gallery.ui

import android.app.Activity
import android.content.Context
import android.content.res.Configuration
import android.graphics.Color
import android.graphics.ColorMatrix
import android.graphics.ColorMatrixColorFilter
import android.graphics.Outline
import android.graphics.drawable.GradientDrawable
import android.os.Build
import android.util.TypedValue
import android.view.MotionEvent
import android.view.View
import android.view.ViewGroup
import android.view.ViewOutlineProvider
import android.view.animation.DecelerateInterpolator
import android.view.animation.OvershootInterpolator
import android.widget.TextView
import androidx.core.content.ContextCompat
import androidx.core.graphics.ColorUtils
import androidx.core.view.WindowCompat
import androidx.core.view.WindowInsetsControllerCompat
import androidx.viewpager2.widget.ViewPager2
import com.m3p.gallery.R
import com.m3p.gallery.prefs.AppConfig
import com.m3p.gallery.prefs.AppLocale
import com.m3p.gallery.prefs.ExpressivePalette
import com.m3p.gallery.prefs.ThemeStyle
import java.util.Locale
import kotlin.math.abs

data class TextStyleMeta(val baseSp: Float, val bold: Boolean)

data class ThemeTokens(
    val isExpressive: Boolean,
    val bg: Int,
    val surfaceLow: Int,
    val surfaceCard: Int,
    val surfaceHigh: Int,
    val primary: Int,
    val onPrimary: Int,
    val primaryContainer: Int,
    val onPrimaryContainer: Int,
    val secondaryContainer: Int,
    val onSecondaryContainer: Int,
    val tertiaryContainer: Int,
    val onTertiaryContainer: Int,
    val outline: Int,
    val outlineStrong: Int,
    val textPrimary: Int,
    val textSecondary: Int,
    val textMuted: Int,
    val overlayBadge: Int,
    val scrimSelect: Int,
    val danger: Int
)

object ThemeEngine {
    val grayscaleFilter: ColorMatrixColorFilter by lazy {
        val matrix = ColorMatrix().apply { setSaturation(0f) }
        ColorMatrixColorFilter(matrix)
    }

    private val decelerate = DecelerateInterpolator(1.6f)
    private val overshoot = OvershootInterpolator(1.4f)

    private val amoledTokens = ThemeTokens(
        isExpressive = false,
        bg = 0xFF000000.toInt(),
        surfaceLow = 0xFF0A0A0A.toInt(),
        surfaceCard = 0xFF121212.toInt(),
        surfaceHigh = 0xFF1A1A1A.toInt(),
        primary = 0xFFFFFFFF.toInt(),
        onPrimary = 0xFF000000.toInt(),
        primaryContainer = 0xFFFFFFFF.toInt(),
        onPrimaryContainer = 0xFF000000.toInt(),
        secondaryContainer = 0xFF171717.toInt(),
        onSecondaryContainer = 0xFFFFFFFF.toInt(),
        tertiaryContainer = 0xFF222222.toInt(),
        onTertiaryContainer = 0xFFFFFFFF.toInt(),
        outline = 0xFF262626.toInt(),
        outlineStrong = 0xFF424242.toInt(),
        textPrimary = 0xFFFFFFFF.toInt(),
        textSecondary = 0xFF969696.toInt(),
        textMuted = 0xFF565656.toInt(),
        overlayBadge = 0xD6000000.toInt(),
        scrimSelect = 0x66000000,
        danger = 0xFFFFFFFF.toInt()
    )

    fun tokens(context: Context, config: AppConfig): ThemeTokens {
        if (config.themeStyle == ThemeStyle.AMOLED) return amoledTokens
        return buildExpressiveTokens(context, config.expressivePalette)
    }

    fun buildExpressiveTokens(context: Context, palette: ExpressivePalette): ThemeTokens {
        if (palette == ExpressivePalette.DYNAMIC && Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
            val dynamic = readSystemMonetTokens(context)
            if (dynamic != null) return dynamic
        }
        return when (palette) {
            ExpressivePalette.EMERALD -> ThemeTokens(
                isExpressive = true,
                bg = 0xFF0E1512.toInt(),
                surfaceLow = 0xFF161E1A.toInt(),
                surfaceCard = 0xFF1C2621.toInt(),
                surfaceHigh = 0xFF26332D.toInt(),
                primary = 0xFF8BD8B4.toInt(),
                onPrimary = 0xFF003825.toInt(),
                primaryContainer = 0xFF115239.toInt(),
                onPrimaryContainer = 0xFFA8F5CF.toInt(),
                secondaryContainer = 0xFF31493E.toInt(),
                onSecondaryContainer = 0xFFCFE9DA.toInt(),
                tertiaryContainer = 0xFF274B5B.toInt(),
                onTertiaryContainer = 0xFFC1E8FB.toInt(),
                outline = 0xFF3C4B44.toInt(),
                outlineStrong = 0xFF6B7F75.toInt(),
                textPrimary = 0xFFE1E8E4.toInt(),
                textSecondary = 0xFFB8C9C0.toInt(),
                textMuted = 0xFF778A80.toInt(),
                overlayBadge = 0xE6161E1A.toInt(),
                scrimSelect = 0x66115239,
                danger = 0xFFFFB4AB.toInt()
            )
            ExpressivePalette.TERRACOTTA -> ThemeTokens(
                isExpressive = true,
                bg = 0xFF181110.toInt(),
                surfaceLow = 0xFF211917.toInt(),
                surfaceCard = 0xFF29201E.toInt(),
                surfaceHigh = 0xFF352A27.toInt(),
                primary = 0xFFFFB4A1.toInt(),
                onPrimary = 0xFF561E11.toInt(),
                primaryContainer = 0xFF733425.toInt(),
                onPrimaryContainer = 0xFFFFDAD1.toInt(),
                secondaryContainer = 0xFF543F3A.toInt(),
                onSecondaryContainer = 0xFFFADCD5.toInt(),
                tertiaryContainer = 0xFF55451E.toInt(),
                onTertiaryContainer = 0xFFF6E2A8.toInt(),
                outline = 0xFF51413E.toInt(),
                outlineStrong = 0xFF8C7570.toInt(),
                textPrimary = 0xFFF1E4E1.toInt(),
                textSecondary = 0xFFD5BEBA.toInt(),
                textMuted = 0xFF8F7B77.toInt(),
                overlayBadge = 0xE6211917.toInt(),
                scrimSelect = 0x66733425,
                danger = 0xFFFFB4AB.toInt()
            )
            ExpressivePalette.COBALT -> ThemeTokens(
                isExpressive = true,
                bg = 0xFF0F131D.toInt(),
                surfaceLow = 0xFF171C28.toInt(),
                surfaceCard = 0xFF1E2433.toInt(),
                surfaceHigh = 0xFF293145.toInt(),
                primary = 0xFFAEC6FF.toInt(),
                onPrimary = 0xFF0D2D66.toInt(),
                primaryContainer = 0xFF284580.toInt(),
                onPrimaryContainer = 0xFFD8E3FF.toInt(),
                secondaryContainer = 0xFF36425C.toInt(),
                onSecondaryContainer = 0xFFD7E2FA.toInt(),
                tertiaryContainer = 0xFF493A5C.toInt(),
                onTertiaryContainer = 0xFFEBD9FF.toInt(),
                outline = 0xFF3E475C.toInt(),
                outlineStrong = 0xFF74819E.toInt(),
                textPrimary = 0xFFE3E7F2.toInt(),
                textSecondary = 0xFFBFC6D8.toInt(),
                textMuted = 0xFF7C849A.toInt(),
                overlayBadge = 0xE6171C28.toInt(),
                scrimSelect = 0x66284580,
                danger = 0xFFFFB4AB.toInt()
            )
            ExpressivePalette.SAKURA -> ThemeTokens(
                isExpressive = true,
                bg = 0xFF1A1015.toInt(),
                surfaceLow = 0xFF24181E.toInt(),
                surfaceCard = 0xFF2E2027.toInt(),
                surfaceHigh = 0xFF3C2A33.toInt(),
                primary = 0xFFFFB0CD.toInt(),
                onPrimary = 0xFF5E1135.toInt(),
                primaryContainer = 0xFF7B294E.toInt(),
                onPrimaryContainer = 0xFFFFD9E5.toInt(),
                secondaryContainer = 0xFF573B47.toInt(),
                onSecondaryContainer = 0xFFFAD8E4.toInt(),
                tertiaryContainer = 0xFF59402B.toInt(),
                onTertiaryContainer = 0xFFFFDDC2.toInt(),
                outline = 0xFF553F49.toInt(),
                outlineStrong = 0xFF937483.toInt(),
                textPrimary = 0xFFF3E4EA.toInt(),
                textSecondary = 0xFFD6BEC8.toInt(),
                textMuted = 0xFF947B86.toInt(),
                overlayBadge = 0xE624181E.toInt(),
                scrimSelect = 0x667B294E,
                danger = 0xFFFFB4AB.toInt()
            )
            ExpressivePalette.AMBER -> ThemeTokens(
                isExpressive = true,
                bg = 0xFF16130B.toInt(),
                surfaceLow = 0xFF201C12.toInt(),
                surfaceCard = 0xFF282317.toInt(),
                surfaceHigh = 0xFF352E1F.toInt(),
                primary = 0xFFF4C56A.toInt(),
                onPrimary = 0xFF422C00.toInt(),
                primaryContainer = 0xFF5E4208.toInt(),
                onPrimaryContainer = 0xFFFFE0A6.toInt(),
                secondaryContainer = 0xFF4E432B.toInt(),
                onSecondaryContainer = 0xFFF0E1C0.toInt(),
                tertiaryContainer = 0xFF324D3C.toInt(),
                onTertiaryContainer = 0xFFC5EED3.toInt(),
                outline = 0xFF4E4533.toInt(),
                outlineStrong = 0xFF8A7E66.toInt(),
                textPrimary = 0xFFEFE9DB.toInt(),
                textSecondary = 0xFFD1C7B2.toInt(),
                textMuted = 0xFF8E8470.toInt(),
                overlayBadge = 0xE6201C12.toInt(),
                scrimSelect = 0x665E4208,
                danger = 0xFFFFB4AB.toInt()
            )
            ExpressivePalette.TEAL -> ThemeTokens(
                isExpressive = true,
                bg = 0xFF0C1517.toInt(),
                surfaceLow = 0xFF131F22.toInt(),
                surfaceCard = 0xFF1A282C.toInt(),
                surfaceHigh = 0xFF22343A.toInt(),
                primary = 0xFF7FD5E5.toInt(),
                onPrimary = 0xFF00363F.toInt(),
                primaryContainer = 0xFF0E4F5B.toInt(),
                onPrimaryContainer = 0xFFAEEFFF.toInt(),
                secondaryContainer = 0xFF2D484F.toInt(),
                onSecondaryContainer = 0xFFCBE7EE.toInt(),
                tertiaryContainer = 0xFF3F4368.toInt(),
                onTertiaryContainer = 0xFFDDE1FF.toInt(),
                outline = 0xFF374A50.toInt(),
                outlineStrong = 0xFF69828A.toInt(),
                textPrimary = 0xFFE0EAEC.toInt(),
                textSecondary = 0xFFB6C9CE.toInt(),
                textMuted = 0xFF74898F.toInt(),
                overlayBadge = 0xE6131F22.toInt(),
                scrimSelect = 0x660E4F5B,
                danger = 0xFFFFB4AB.toInt()
            )
            ExpressivePalette.CRIMSON -> ThemeTokens(
                isExpressive = true,
                bg = 0xFF1A0F12.toInt(),
                surfaceLow = 0xFF24161A.toInt(),
                surfaceCard = 0xFF2E1D22.toInt(),
                surfaceHigh = 0xFF3C262C.toInt(),
                primary = 0xFFFFB2BB.toInt(),
                onPrimary = 0xFF640B21.toInt(),
                primaryContainer = 0xFF832237.toInt(),
                onPrimaryContainer = 0xFFFFD9DD.toInt(),
                secondaryContainer = 0xFF5A3B41.toInt(),
                onSecondaryContainer = 0xFFFAD8DD.toInt(),
                tertiaryContainer = 0xFF574124.toInt(),
                onTertiaryContainer = 0xFFFADCB4.toInt(),
                outline = 0xFF553D42.toInt(),
                outlineStrong = 0xFF947279.toInt(),
                textPrimary = 0xFFF4E4E6.toInt(),
                textSecondary = 0xFFD8BEC3.toInt(),
                textMuted = 0xFF967B81.toInt(),
                overlayBadge = 0xE624161A.toInt(),
                scrimSelect = 0x66832237,
                danger = 0xFFFFB4AB.toInt()
            )
            ExpressivePalette.SLATE -> ThemeTokens(
                isExpressive = true,
                bg = 0xFF111316.toInt(),
                surfaceLow = 0xFF191C20.toInt(),
                surfaceCard = 0xFF21252B.toInt(),
                surfaceHigh = 0xFF2C3139.toInt(),
                primary = 0xFFC5D0DE.toInt(),
                onPrimary = 0xFF252D38.toInt(),
                primaryContainer = 0xFF3B4554.toInt(),
                onPrimaryContainer = 0xFFE3EBF6.toInt(),
                secondaryContainer = 0xFF363B44.toInt(),
                onSecondaryContainer = 0xFFDCE1EA.toInt(),
                tertiaryContainer = 0xFF433E4F.toInt(),
                onTertiaryContainer = 0xFFE8E1F5.toInt(),
                outline = 0xFF3E434B.toInt(),
                outlineStrong = 0xFF777E89.toInt(),
                textPrimary = 0xFFE7E9ED.toInt(),
                textSecondary = 0xFFC2C7CE.toInt(),
                textMuted = 0xFF818790.toInt(),
                overlayBadge = 0xE6191C20.toInt(),
                scrimSelect = 0x663B4554,
                danger = 0xFFFFB4AB.toInt()
            )
            else -> ThemeTokens(
                isExpressive = true,
                bg = 0xFF13111A.toInt(),
                surfaceLow = 0xFF1B1825.toInt(),
                surfaceCard = 0xFF221F2E.toInt(),
                surfaceHigh = 0xFF2E293E.toInt(),
                primary = 0xFFD3BCFF.toInt(),
                onPrimary = 0xFF391E72.toInt(),
                primaryContainer = 0xFF51368A.toInt(),
                onPrimaryContainer = 0xFFECDDFF.toInt(),
                secondaryContainer = 0xFF48405D.toInt(),
                onSecondaryContainer = 0xFFE8DEF8.toInt(),
                tertiaryContainer = 0xFF663A4B.toInt(),
                onTertiaryContainer = 0xFFFFD8E5.toInt(),
                outline = 0xFF494356.toInt(),
                outlineStrong = 0xFF837C96.toInt(),
                textPrimary = 0xFFE9E4F0.toInt(),
                textSecondary = 0xFFC7C0D4.toInt(),
                textMuted = 0xFF857D94.toInt(),
                overlayBadge = 0xE61B1825.toInt(),
                scrimSelect = 0x6651368A,
                danger = 0xFFFFB4AB.toInt()
            )
        }
    }

    private fun readSystemMonetTokens(context: Context): ThemeTokens? {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.S) return null
        return runCatching {
            val a1_200 = ContextCompat.getColor(context, android.R.color.system_accent1_200)
            val a1_800 = ContextCompat.getColor(context, android.R.color.system_accent1_800)
            val a1_700 = ContextCompat.getColor(context, android.R.color.system_accent1_700)
            val a1_100 = ContextCompat.getColor(context, android.R.color.system_accent1_100)
            val a2_700 = ContextCompat.getColor(context, android.R.color.system_accent2_700)
            val a2_100 = ContextCompat.getColor(context, android.R.color.system_accent2_100)
            val a3_700 = ContextCompat.getColor(context, android.R.color.system_accent3_700)
            val a3_100 = ContextCompat.getColor(context, android.R.color.system_accent3_100)
            val n1_900 = ContextCompat.getColor(context, android.R.color.system_neutral1_900)
            val n1_800 = ContextCompat.getColor(context, android.R.color.system_neutral1_800)
            val n1_100 = ContextCompat.getColor(context, android.R.color.system_neutral1_100)
            val n2_200 = ContextCompat.getColor(context, android.R.color.system_neutral2_200)
            val n2_700 = ContextCompat.getColor(context, android.R.color.system_neutral2_700)

            val bg = ColorUtils.blendARGB(n1_900, a1_800, 0.12f)
            val surfaceLow = ColorUtils.blendARGB(n1_900, n1_800, 0.36f)
            val surfaceCard = ColorUtils.blendARGB(n1_900, n1_800, 0.60f)
            val surfaceHigh = ColorUtils.blendARGB(n1_800, a1_700, 0.24f)

            ThemeTokens(
                isExpressive = true,
                bg = bg,
                surfaceLow = surfaceLow,
                surfaceCard = surfaceCard,
                surfaceHigh = surfaceHigh,
                primary = a1_200,
                onPrimary = a1_800,
                primaryContainer = a1_700,
                onPrimaryContainer = a1_100,
                secondaryContainer = a2_700,
                onSecondaryContainer = a2_100,
                tertiaryContainer = a3_700,
                onTertiaryContainer = a3_100,
                outline = n2_700,
                outlineStrong = n2_200,
                textPrimary = n1_100,
                textSecondary = n2_200,
                textMuted = ColorUtils.setAlphaComponent(n2_200, 145),
                overlayBadge = ColorUtils.setAlphaComponent(surfaceLow, 232),
                scrimSelect = ColorUtils.setAlphaComponent(a1_700, 102),
                danger = 0xFFFFB4AB.toInt()
            )
        }.getOrNull()
    }

    fun dp(context: Context, value: Int): Int =
        (value * context.resources.displayMetrics.density).toInt()

    fun dpF(context: Context, value: Float): Float =
        value * context.resources.displayMetrics.density

    fun applyEdgeToEdge(activity: Activity, tokens: ThemeTokens = amoledTokens) {
        val window = activity.window
        WindowCompat.setDecorFitsSystemWindows(window, false)
        @Suppress("DEPRECATION")
        window.statusBarColor = tokens.bg
        @Suppress("DEPRECATION")
        window.navigationBarColor = tokens.bg
        window.decorView.setBackgroundColor(tokens.bg)
        val controller = WindowInsetsControllerCompat(window, window.decorView)
        controller.isAppearanceLightStatusBars = false
        controller.isAppearanceLightNavigationBars = false
    }

    fun wrapLocale(base: Context, localeChoice: AppLocale): Context {
        val locale = Locale(localeChoice.code)
        Locale.setDefault(locale)
        val config = Configuration(base.resources.configuration)
        config.setLocale(locale)
        return base.createConfigurationContext(config)
    }

    fun TextView.bindScaledText(baseSp: Float, bold: Boolean = false) {
        setTag(R.id.tag_base_text_sp, TextStyleMeta(baseSp, bold))
    }

    fun applyTypography(root: View, config: AppConfig) {
        val ctx = root.context
        if (root is TextView) {
            val meta = root.getTag(R.id.tag_base_text_sp) as? TextStyleMeta
            if (meta != null) {
                root.typeface = config.fontChoice.typeface(ctx, meta.bold)
                root.setTextSize(TypedValue.COMPLEX_UNIT_SP, meta.baseSp * config.textScale)
            } else {
                root.typeface = config.fontChoice.typeface(ctx, false)
            }
        }
        if (root is ViewGroup) {
            for (i in 0 until root.childCount) {
                applyTypography(root.getChildAt(i), config)
            }
        }
    }

    fun pillDrawable(
        fillColor: Int,
        strokeColor: Int = Color.TRANSPARENT,
        radiusPx: Float = 999f,
        strokePx: Int = 0
    ): GradientDrawable {
        return GradientDrawable().apply {
            shape = GradientDrawable.RECTANGLE
            cornerRadius = radiusPx
            setColor(fillColor)
            if (strokePx > 0 && strokeColor != Color.TRANSPARENT) {
                setStroke(strokePx, strokeColor)
            }
        }
    }

    fun segmentedPillDrawable(
        fillColor: Int,
        strokeColor: Int,
        strokePx: Int,
        index: Int,
        count: Int,
        active: Boolean,
        outerRadiusPx: Float,
        innerRadiusPx: Float
    ): GradientDrawable {
        val tl: Float
        val tr: Float
        val br: Float
        val bl: Float
        if (active || count <= 1) {
            tl = outerRadiusPx
            tr = outerRadiusPx
            br = outerRadiusPx
            bl = outerRadiusPx
        } else {
            val isStart = index == 0
            val isEnd = index == count - 1
            tl = if (isStart) outerRadiusPx else innerRadiusPx
            bl = if (isStart) outerRadiusPx else innerRadiusPx
            tr = if (isEnd) outerRadiusPx else innerRadiusPx
            br = if (isEnd) outerRadiusPx else innerRadiusPx
        }
        return GradientDrawable().apply {
            shape = GradientDrawable.RECTANGLE
            cornerRadii = floatArrayOf(tl, tl, tr, tr, br, br, bl, bl)
            setColor(fillColor)
            if (strokePx > 0 && strokeColor != Color.TRANSPARENT) {
                setStroke(strokePx, strokeColor)
            }
        }
    }

    fun sheetTopDrawable(
        fillColor: Int,
        strokeColor: Int,
        topRadiusPx: Float,
        strokePx: Int
    ): GradientDrawable {
        return GradientDrawable().apply {
            shape = GradientDrawable.RECTANGLE
            cornerRadii = floatArrayOf(
                topRadiusPx, topRadiusPx,
                topRadiusPx, topRadiusPx,
                0f, 0f,
                0f, 0f
            )
            setColor(fillColor)
            if (strokePx > 0 && strokeColor != Color.TRANSPARENT) {
                setStroke(strokePx, strokeColor)
            }
        }
    }

    fun applyRoundedClip(view: View, radiusPx: Float) {
        if (radiusPx <= 0.5f) {
            view.clipToOutline = false
            view.outlineProvider = ViewOutlineProvider.BACKGROUND
            return
        }
        view.outlineProvider = object : ViewOutlineProvider() {
            override fun getOutline(target: View, outline: Outline) {
                outline.setRoundRect(0, 0, target.width, target.height, radiusPx)
            }
        }
        view.clipToOutline = true
    }

    fun attachPressBounce(view: View, scaleDown: Float = 0.95f) {
        view.setOnTouchListener { v, event ->
            when (event.actionMasked) {
                MotionEvent.ACTION_DOWN -> {
                    v.animate().scaleX(scaleDown).scaleY(scaleDown)
                        .setDuration(110L).setInterpolator(decelerate).start()
                }
                MotionEvent.ACTION_UP, MotionEvent.ACTION_CANCEL -> {
                    v.animate().scaleX(1f).scaleY(1f)
                        .setDuration(220L).setInterpolator(overshoot).start()
                }
            }
            false
        }
    }

    fun animateCardEntrance(view: View, delayMs: Long = 0L) {
        view.alpha = 0f
        view.scaleX = 0.94f
        view.scaleY = 0.94f
        view.translationY = dpF(view.context, 14f)
        view.animate()
            .alpha(1f)
            .scaleX(1f)
            .scaleY(1f)
            .translationY(0f)
            .setStartDelay(delayMs)
            .setDuration(260L)
            .setInterpolator(decelerate)
            .start()
    }

    fun animateFadeVisibility(view: View, show: Boolean, durationMs: Long = 180L) {
        if (show) {
            if (view.visibility != View.VISIBLE) {
                view.alpha = 0f
                view.visibility = View.VISIBLE
            }
            view.animate().alpha(1f).setDuration(durationMs).setInterpolator(decelerate).start()
        } else if (view.visibility == View.VISIBLE) {
            view.animate().alpha(0f).setDuration(durationMs).withEndAction {
                view.visibility = View.GONE
                view.alpha = 1f
            }.start()
        }
    }

    val expressivePageTransformer = ViewPager2.PageTransformer { page, position ->
        val absPos = abs(position)
        if (absPos >= 1f) {
            page.alpha = 0f
        } else {
            page.alpha = 1f - absPos * 0.35f
            val scale = 0.92f + (1f - absPos) * 0.08f
            page.scaleX = scale
            page.scaleY = scale
        }
    }
}
