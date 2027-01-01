package com.m3p.gallery.ui

import android.app.Activity
import android.content.Context
import android.content.Intent
import android.graphics.Color
import android.os.Bundle
import android.view.Gravity
import android.view.View
import android.view.ViewGroup
import android.widget.FrameLayout
import android.widget.HorizontalScrollView
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView
import androidx.core.view.ViewCompat
import androidx.core.view.WindowInsetsCompat
import com.m3p.gallery.R
import com.m3p.gallery.prefs.AppConfig
import com.m3p.gallery.prefs.AppLocale
import com.m3p.gallery.prefs.ExpressivePalette
import com.m3p.gallery.prefs.FontChoice
import com.m3p.gallery.prefs.ThemeStyle
import com.m3p.gallery.ui.ThemeEngine.bindScaledText

class OnboardingActivity : Activity() {

    private lateinit var config: AppConfig
    private lateinit var tokens: ThemeTokens
    private lateinit var rootLayout: LinearLayout

    override fun attachBaseContext(newBase: Context) {
        val loaded = AppConfig.load(newBase)
        super.attachBaseContext(ThemeEngine.wrapLocale(newBase, loaded.appLocale))
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        config = AppConfig.load(this)
        renderUi(animateSections = true)
    }

    private fun renderUi(animateSections: Boolean = false) {
        tokens = ThemeEngine.tokens(this, config)
        ThemeEngine.applyEdgeToEdge(this, tokens)

        rootLayout = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setBackgroundColor(tokens.bg)
            layoutParams = ViewGroup.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.MATCH_PARENT
            )
        }

        val header = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(
                ThemeEngine.dp(this@OnboardingActivity, 20),
                ThemeEngine.dp(this@OnboardingActivity, 20),
                ThemeEngine.dp(this@OnboardingActivity, 20),
                ThemeEngine.dp(this@OnboardingActivity, 10)
            )
        }
        val title = TextView(this).apply {
            text = getString(R.string.onboarding_title)
            setTextColor(tokens.textPrimary)
            bindScaledText(24f, bold = true)
        }
        header.addView(title)
        rootLayout.addView(header)

        val scroll = ScrollView(this).apply {
            isVerticalScrollBarEnabled = false
            layoutParams = LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                0,
                1f
            )
        }
        val body = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(
                ThemeEngine.dp(this@OnboardingActivity, 20),
                ThemeEngine.dp(this@OnboardingActivity, 6),
                ThemeEngine.dp(this@OnboardingActivity, 20),
                ThemeEngine.dp(this@OnboardingActivity, 20)
            )
        }

        body.addView(sectionTitle(R.string.section_language))
        body.addView(buildLanguageStrip())

        body.addView(sectionTitle(R.string.section_theme))
        body.addView(buildThemeCards())

        if (config.themeStyle == ThemeStyle.EXPRESSIVE) {
            body.addView(sectionTitle(R.string.section_palette))
            body.addView(buildPaletteRow())
        }

        body.addView(sectionTitle(R.string.section_columns))
        body.addView(buildColumnsRow())

        body.addView(sectionTitle(R.string.section_font))
        body.addView(buildFontsStrip())

        scroll.addView(body)
        rootLayout.addView(scroll)

        val footer = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(
                ThemeEngine.dp(this@OnboardingActivity, 20),
                ThemeEngine.dp(this@OnboardingActivity, 10),
                ThemeEngine.dp(this@OnboardingActivity, 20),
                ThemeEngine.dp(this@OnboardingActivity, 20)
            )
        }
        val startBtn = TextView(this).apply {
            text = getString(R.string.onboarding_start)
            gravity = Gravity.CENTER
            setTextColor(if (tokens.isExpressive) tokens.onPrimary else tokens.onPrimaryContainer)
            bindScaledText(15f, bold = true)
            setPadding(0, ThemeEngine.dp(this@OnboardingActivity, 14), 0, ThemeEngine.dp(this@OnboardingActivity, 14))
            background = ThemeEngine.pillDrawable(
                fillColor = tokens.primary,
                radiusPx = ThemeEngine.dpF(this@OnboardingActivity, if (tokens.isExpressive) 20f else 12f)
            )
            ThemeEngine.attachPressBounce(this)
            setOnClickListener {
                config = config.copy(onboardingDone = true)
                AppConfig.save(this@OnboardingActivity, config)
                startActivity(Intent(this@OnboardingActivity, MainActivity::class.java))
                @Suppress("DEPRECATION")
                overridePendingTransition(android.R.anim.fade_in, android.R.anim.fade_out)
                finish()
            }
        }
        footer.addView(startBtn)
        rootLayout.addView(footer)

        ViewCompat.setOnApplyWindowInsetsListener(rootLayout) { _, insets ->
            val bars = insets.getInsets(
                WindowInsetsCompat.Type.systemBars() or WindowInsetsCompat.Type.displayCutout()
            )
            rootLayout.setPadding(bars.left, bars.top, bars.right, bars.bottom)
            insets
        }

        setContentView(rootLayout)
        ThemeEngine.applyTypography(rootLayout, config)
        if (animateSections) {
            for (i in 0 until body.childCount) {
                ThemeEngine.animateCardEntrance(body.getChildAt(i), i * 35L)
            }
        }
    }

    private fun sectionTitle(resId: Int): TextView {
        return TextView(this).apply {
            text = getString(resId)
            setTextColor(tokens.textSecondary)
            bindScaledText(12.5f, bold = true)
            layoutParams = LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.WRAP_CONTENT
            ).apply {
                topMargin = ThemeEngine.dp(this@OnboardingActivity, 14)
                bottomMargin = ThemeEngine.dp(this@OnboardingActivity, 8)
            }
        }
    }

    private fun buildLanguageStrip(): HorizontalScrollView {
        val scroll = HorizontalScrollView(this).apply {
            isHorizontalScrollBarEnabled = false
        }
        val row = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
        }
        AppLocale.entries.forEachIndexed { idx, loc ->
            val active = config.appLocale == loc
            val pill = TextView(this).apply {
                text = loc.nativeName
                gravity = Gravity.CENTER
                bindScaledText(13f, bold = active)
                setTextColor(
                    if (active) {
                        if (tokens.isExpressive) tokens.onPrimaryContainer else tokens.onPrimary
                    } else {
                        tokens.textPrimary
                    }
                )
                setPadding(
                    ThemeEngine.dp(this@OnboardingActivity, 14),
                    ThemeEngine.dp(this@OnboardingActivity, 9),
                    ThemeEngine.dp(this@OnboardingActivity, 14),
                    ThemeEngine.dp(this@OnboardingActivity, 9)
                )
                background = ThemeEngine.pillDrawable(
                    fillColor = if (active) tokens.primaryContainer else tokens.surfaceCard,
                    strokeColor = if (active) tokens.primary else tokens.outline,
                    radiusPx = 999f,
                    strokePx = if (!tokens.isExpressive || active) ThemeEngine.dp(this@OnboardingActivity, 1).coerceAtLeast(1) else 0
                )
                layoutParams = LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.WRAP_CONTENT,
                    ViewGroup.LayoutParams.WRAP_CONTENT
                ).apply {
                    if (idx < AppLocale.entries.lastIndex) {
                        marginEnd = ThemeEngine.dp(this@OnboardingActivity, 8)
                    }
                }
                ThemeEngine.attachPressBounce(this)
                setOnClickListener {
                    if (config.appLocale != loc) {
                        config = config.copy(appLocale = loc)
                        AppConfig.save(this@OnboardingActivity, config)
                        recreate()
                    }
                }
            }
            row.addView(pill)
        }
        scroll.addView(row)
        return scroll
    }

    private fun buildThemeCards(): LinearLayout {
        val row = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            layoutParams = LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.WRAP_CONTENT
            )
        }

        val amoledActive = config.themeStyle == ThemeStyle.AMOLED
        val expActive = config.themeStyle == ThemeStyle.EXPRESSIVE

        row.addView(themePreviewCard(
            title = getString(R.string.theme_amoled),
            subtitle = getString(R.string.theme_amoled_sub),
            selected = amoledActive,
            previewBg = 0xFF000000.toInt(),
            tileA = 0xFFFFFFFF.toInt(),
            tileB = 0xFF2B2B2B.toInt(),
            tileC = 0xFF6E6E6E.toInt(),
            tileRadiusDp = 6f,
            marginEndDp = 10
        ) {
            config = config.withThemeStyleDefaults(ThemeStyle.AMOLED)
            AppConfig.save(this, config)
            renderUi(animateSections = false)
        })

        val expTokens = ThemeEngine.buildExpressiveTokens(this, config.expressivePalette)
        row.addView(themePreviewCard(
            title = getString(R.string.theme_expressive),
            subtitle = getString(R.string.theme_expressive_sub),
            selected = expActive,
            previewBg = expTokens.bg,
            tileA = expTokens.primary,
            tileB = expTokens.primaryContainer,
            tileC = expTokens.tertiaryContainer,
            tileRadiusDp = 14f,
            marginEndDp = 0
        ) {
            config = config.withThemeStyleDefaults(ThemeStyle.EXPRESSIVE)
            AppConfig.save(this, config)
            renderUi(animateSections = false)
        })

        return row
    }

    private fun themePreviewCard(
        title: String,
        subtitle: String,
        selected: Boolean,
        previewBg: Int,
        tileA: Int,
        tileB: Int,
        tileC: Int,
        tileRadiusDp: Float,
        marginEndDp: Int,
        onClick: () -> Unit
    ): LinearLayout {
        val cardRadius = ThemeEngine.dpF(this, if (tokens.isExpressive) 22f else 12f)
        val card = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(
                ThemeEngine.dp(this@OnboardingActivity, 12),
                ThemeEngine.dp(this@OnboardingActivity, 12),
                ThemeEngine.dp(this@OnboardingActivity, 12),
                ThemeEngine.dp(this@OnboardingActivity, 12)
            )
            background = ThemeEngine.pillDrawable(
                fillColor = if (selected) tokens.surfaceHigh else tokens.surfaceLow,
                strokeColor = if (selected) tokens.primary else tokens.outline,
                radiusPx = cardRadius,
                strokePx = ThemeEngine.dp(this@OnboardingActivity, if (selected) 2 else 1).coerceAtLeast(1)
            )
            layoutParams = LinearLayout.LayoutParams(
                0,
                ViewGroup.LayoutParams.WRAP_CONTENT,
                1f
            ).apply {
                if (marginEndDp > 0) {
                    marginEnd = ThemeEngine.dp(this@OnboardingActivity, marginEndDp)
                }
            }
            ThemeEngine.attachPressBounce(this)
            setOnClickListener { onClick() }
        }

        val miniCanvas = FrameLayout(this).apply {
            layoutParams = LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ThemeEngine.dp(this@OnboardingActivity, 84)
            ).apply {
                bottomMargin = ThemeEngine.dp(this@OnboardingActivity, 10)
            }
            background = ThemeEngine.pillDrawable(
                fillColor = previewBg,
                strokeColor = tokens.outline,
                radiusPx = ThemeEngine.dpF(this@OnboardingActivity, tileRadiusDp),
                strokePx = ThemeEngine.dp(this@OnboardingActivity, 1).coerceAtLeast(1)
            )
            setPadding(
                ThemeEngine.dp(this@OnboardingActivity, 8),
                ThemeEngine.dp(this@OnboardingActivity, 8),
                ThemeEngine.dp(this@OnboardingActivity, 8),
                ThemeEngine.dp(this@OnboardingActivity, 8)
            )
        }

        val cols = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            layoutParams = FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.MATCH_PARENT
            )
        }
        val leftCol = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            layoutParams = LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.MATCH_PARENT, 1f).apply {
                marginEnd = ThemeEngine.dp(this@OnboardingActivity, 5)
            }
        }
        val rightCol = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            layoutParams = LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.MATCH_PARENT, 1f)
        }

        val r = ThemeEngine.dpF(this, tileRadiusDp * 0.55f)
        leftCol.addView(View(this).apply {
            background = ThemeEngine.pillDrawable(tileA, radiusPx = r)
            layoutParams = LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, 0, 1.4f).apply {
                bottomMargin = ThemeEngine.dp(this@OnboardingActivity, 5)
            }
        })
        leftCol.addView(View(this).apply {
            background = ThemeEngine.pillDrawable(tileB, radiusPx = r)
            layoutParams = LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, 0, 1f)
        })
        rightCol.addView(View(this).apply {
            background = ThemeEngine.pillDrawable(tileC, radiusPx = r)
            layoutParams = LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, 0, 0.9f).apply {
                bottomMargin = ThemeEngine.dp(this@OnboardingActivity, 5)
            }
        })
        rightCol.addView(View(this).apply {
            background = ThemeEngine.pillDrawable(tileA, radiusPx = r)
            layoutParams = LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, 0, 1.5f)
        })
        cols.addView(leftCol)
        cols.addView(rightCol)
        miniCanvas.addView(cols)
        card.addView(miniCanvas)

        val titleView = TextView(this).apply {
            text = title
            setTextColor(tokens.textPrimary)
            bindScaledText(14.5f, bold = true)
        }
        val subView = TextView(this).apply {
            text = subtitle
            setTextColor(tokens.textSecondary)
            bindScaledText(11.5f, bold = false)
            setPadding(0, ThemeEngine.dp(this@OnboardingActivity, 2), 0, 0)
        }
        card.addView(titleView)
        card.addView(subView)
        return card
    }

    private fun buildPaletteRow(): HorizontalScrollView {
        val scroll = HorizontalScrollView(this).apply { isHorizontalScrollBarEnabled = false }
        val row = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL }
        ExpressivePalette.entries.forEachIndexed { idx, pal ->
            val palTokens = ThemeEngine.buildExpressiveTokens(this, pal)
            val active = config.expressivePalette == pal
            val chip = LinearLayout(this).apply {
                orientation = LinearLayout.HORIZONTAL
                gravity = Gravity.CENTER_VERTICAL
                setPadding(
                    ThemeEngine.dp(this@OnboardingActivity, 10),
                    ThemeEngine.dp(this@OnboardingActivity, 7),
                    ThemeEngine.dp(this@OnboardingActivity, 12),
                    ThemeEngine.dp(this@OnboardingActivity, 7)
                )
                background = ThemeEngine.pillDrawable(
                    fillColor = if (active) tokens.primaryContainer else tokens.surfaceCard,
                    strokeColor = if (active) tokens.primary else Color.TRANSPARENT,
                    radiusPx = 999f,
                    strokePx = if (active) ThemeEngine.dp(this@OnboardingActivity, 1).coerceAtLeast(1) else 0
                )
                layoutParams = LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.WRAP_CONTENT,
                    ViewGroup.LayoutParams.WRAP_CONTENT
                ).apply {
                    if (idx < ExpressivePalette.entries.lastIndex) {
                        marginEnd = ThemeEngine.dp(this@OnboardingActivity, 8)
                    }
                }
                ThemeEngine.attachPressBounce(this)
                setOnClickListener {
                    config = config.copy(expressivePalette = pal)
                    AppConfig.save(this@OnboardingActivity, config)
                    renderUi(animateSections = false)
                }
            }
            val dot = View(this).apply {
                val sz = ThemeEngine.dp(this@OnboardingActivity, 14)
                layoutParams = LinearLayout.LayoutParams(sz, sz).apply {
                    marginEnd = ThemeEngine.dp(this@OnboardingActivity, 7)
                }
                background = ThemeEngine.pillDrawable(palTokens.primary, radiusPx = 999f)
            }
            val label = TextView(this).apply {
                text = getString(pal.labelRes)
                setTextColor(if (active) tokens.onPrimaryContainer else tokens.textPrimary)
                bindScaledText(12f, bold = active)
            }
            chip.addView(dot)
            chip.addView(label)
            row.addView(chip)
        }
        scroll.addView(row)
        return scroll
    }

    private fun buildColumnsRow(): LinearLayout {
        val row = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            layoutParams = LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.WRAP_CONTENT
            )
        }
        val choices = listOf(2, 3, 4)
        choices.forEachIndexed { idx, cols ->
            val active = config.columns == cols
            val pill = TextView(this).apply {
                text = "${cols}x"
                gravity = Gravity.CENTER
                bindScaledText(13f, bold = true)
                setTextColor(
                    if (active) {
                        if (tokens.isExpressive) tokens.onPrimaryContainer else tokens.onPrimary
                    } else {
                        tokens.textPrimary
                    }
                )
                setPadding(0, ThemeEngine.dp(this@OnboardingActivity, 10), 0, ThemeEngine.dp(this@OnboardingActivity, 10))
                background = if (tokens.isExpressive) {
                    ThemeEngine.segmentedPillDrawable(
                        fillColor = if (active) tokens.primaryContainer else tokens.surfaceCard,
                        strokeColor = Color.TRANSPARENT,
                        strokePx = 0,
                        index = idx,
                        count = choices.size,
                        active = active,
                        outerRadiusPx = ThemeEngine.dpF(this@OnboardingActivity, 18f),
                        innerRadiusPx = ThemeEngine.dpF(this@OnboardingActivity, 6f)
                    )
                } else {
                    ThemeEngine.pillDrawable(
                        fillColor = if (active) tokens.primary else tokens.surfaceCard,
                        strokeColor = if (active) tokens.primary else tokens.outline,
                        radiusPx = ThemeEngine.dpF(this@OnboardingActivity, 10f),
                        strokePx = ThemeEngine.dp(this@OnboardingActivity, 1).coerceAtLeast(1)
                    )
                }
                layoutParams = LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f).apply {
                    if (idx < choices.lastIndex) {
                        marginEnd = ThemeEngine.dp(this@OnboardingActivity, if (tokens.isExpressive) 3 else 8)
                    }
                }
                ThemeEngine.attachPressBounce(this)
                setOnClickListener {
                    config = config.copy(columns = cols)
                    AppConfig.save(this@OnboardingActivity, config)
                    renderUi(animateSections = false)
                }
            }
            row.addView(pill)
        }
        return row
    }

    private fun buildFontsStrip(): HorizontalScrollView {
        val scroll = HorizontalScrollView(this).apply { isHorizontalScrollBarEnabled = false }
        val row = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL }
        FontChoice.entries.forEachIndexed { idx, font ->
            val active = config.fontChoice == font
            val pill = TextView(this).apply {
                text = getString(font.labelRes)
                gravity = Gravity.CENTER
                typeface = font.typeface(this@OnboardingActivity, active)
                textSize = 13f * config.textScale
                setTextColor(
                    if (active) {
                        if (tokens.isExpressive) tokens.onPrimaryContainer else tokens.onPrimary
                    } else {
                        tokens.textPrimary
                    }
                )
                setPadding(
                    ThemeEngine.dp(this@OnboardingActivity, 14),
                    ThemeEngine.dp(this@OnboardingActivity, 9),
                    ThemeEngine.dp(this@OnboardingActivity, 14),
                    ThemeEngine.dp(this@OnboardingActivity, 9)
                )
                background = ThemeEngine.pillDrawable(
                    fillColor = if (active) tokens.primaryContainer else tokens.surfaceCard,
                    strokeColor = if (!tokens.isExpressive) (if (active) tokens.primary else tokens.outline) else Color.TRANSPARENT,
                    radiusPx = ThemeEngine.dpF(this@OnboardingActivity, if (tokens.isExpressive) 16f else 10f),
                    strokePx = if (!tokens.isExpressive) ThemeEngine.dp(this@OnboardingActivity, 1).coerceAtLeast(1) else 0
                )
                layoutParams = LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.WRAP_CONTENT,
                    ViewGroup.LayoutParams.WRAP_CONTENT
                ).apply {
                    if (idx < FontChoice.entries.lastIndex) {
                        marginEnd = ThemeEngine.dp(this@OnboardingActivity, 8)
                    }
                }
                ThemeEngine.attachPressBounce(this)
                setOnClickListener {
                    config = config.copy(fontChoice = font)
                    AppConfig.save(this@OnboardingActivity, config)
                    renderUi(animateSections = false)
                }
            }
            row.addView(pill)
        }
        scroll.addView(row)
        return scroll
    }
}
