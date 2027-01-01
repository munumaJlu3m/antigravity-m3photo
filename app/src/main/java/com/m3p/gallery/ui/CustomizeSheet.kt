package com.m3p.gallery.ui

import android.app.Dialog
import android.content.Context
import android.graphics.Color
import android.graphics.PorterDuff
import android.graphics.PorterDuffColorFilter
import android.graphics.drawable.ColorDrawable
import android.view.Gravity
import android.view.MotionEvent
import android.view.VelocityTracker
import android.view.View
import android.view.ViewConfiguration
import android.view.ViewGroup
import android.view.Window
import android.view.animation.DecelerateInterpolator
import android.view.animation.OvershootInterpolator
import android.widget.FrameLayout
import android.widget.HorizontalScrollView
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.SeekBar
import android.widget.TextView
import com.m3p.gallery.R
import com.m3p.gallery.prefs.AppConfig
import com.m3p.gallery.prefs.AppLocale
import com.m3p.gallery.prefs.ExpressivePalette
import com.m3p.gallery.prefs.FontChoice
import com.m3p.gallery.prefs.ThemeStyle
import com.m3p.gallery.ui.ThemeEngine.bindScaledText
import kotlin.math.roundToInt

class CustomizeSheet(
    context: Context,
    initialConfig: AppConfig,
    private val onConfigChanged: (AppConfig) -> Unit,
    private val onLocaleChanged: (AppLocale) -> Unit
) : Dialog(context) {

    private var current = initialConfig
    private var tokens = ThemeEngine.tokens(context, initialConfig)
    private lateinit var sheetRoot: LinearLayout
    private lateinit var scrollView: ScrollView
    private lateinit var scaleValueText: TextView
    private var paletteSection: LinearLayout? = null
    private val optionUpdaters = mutableListOf<() -> Unit>()
    private var isDismissing = false

    init {
        requestWindowFeature(Window.FEATURE_NO_TITLE)
        setContentView(buildContent())
        window?.apply {
            setBackgroundDrawable(ColorDrawable(Color.TRANSPARENT))
            setLayout(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT)
            setGravity(Gravity.BOTTOM)
            setDimAmount(0.75f)
            @Suppress("DEPRECATION")
            navigationBarColor = tokens.surfaceLow
        }
        refreshUI()
    }

    override fun show() {
        super.show()
        sheetRoot.post {
            sheetRoot.translationY = sheetRoot.height.toFloat().coerceAtLeast(600f)
            sheetRoot.animate()
                .translationY(0f)
                .setDuration(260L)
                .setInterpolator(DecelerateInterpolator(1.5f))
                .start()
        }
    }

    override fun cancel() {
        dismissAnimated()
    }

    fun dismissAnimated() {
        if (isDismissing) return
        isDismissing = true
        val targetY = sheetRoot.height.toFloat().coerceAtLeast(600f)
        sheetRoot.animate()
            .translationY(targetY)
            .setDuration(200L)
            .setInterpolator(DecelerateInterpolator(1.3f))
            .withEndAction { super.dismiss() }
            .start()
    }

    private fun updateConfig(transform: (AppConfig) -> AppConfig) {
        current = transform(current)
        tokens = ThemeEngine.tokens(context, current)
        AppConfig.save(context, current)
        onConfigChanged(current)
        refreshUI()
    }

    private fun refreshUI() {
        sheetRoot.background = ThemeEngine.sheetTopDrawable(
            fillColor = tokens.surfaceLow,
            strokeColor = if (tokens.isExpressive) Color.TRANSPARENT else tokens.outline,
            topRadiusPx = ThemeEngine.dpF(context, if (tokens.isExpressive) 28f else 20f),
            strokePx = if (tokens.isExpressive) 0 else ThemeEngine.dp(context, 1).coerceAtLeast(1)
        )
        @Suppress("DEPRECATION")
        window?.navigationBarColor = tokens.surfaceLow
        paletteSection?.visibility = if (current.themeStyle == ThemeStyle.EXPRESSIVE) View.VISIBLE else View.GONE
        optionUpdaters.forEach { it() }
        ThemeEngine.applyTypography(sheetRoot, current)
    }

    private fun buildContent(): View {
        val outer = object : LinearLayout(context) {
            private var startRawY = 0f
            private var dragging = false
            private var tracker: VelocityTracker? = null
            private val touchSlop = ViewConfiguration.get(context).scaledTouchSlop

            override fun onInterceptTouchEvent(ev: MotionEvent): Boolean {
                when (ev.actionMasked) {
                    MotionEvent.ACTION_DOWN -> {
                        startRawY = ev.rawY
                        dragging = false
                        tracker?.recycle()
                        tracker = VelocityTracker.obtain().apply { addMovement(ev) }
                    }
                    MotionEvent.ACTION_MOVE -> {
                        tracker?.addMovement(ev)
                        val dy = ev.rawY - startRawY
                        val inHeader = ev.y < ThemeEngine.dpF(context, 92f)
                        val scrollAtTop = !scrollView.canScrollVertically(-1)
                        if (dy > touchSlop && (inHeader || scrollAtTop)) {
                            dragging = true
                            return true
                        }
                    }
                    MotionEvent.ACTION_UP, MotionEvent.ACTION_CANCEL -> {
                        tracker?.recycle()
                        tracker = null
                        dragging = false
                    }
                }
                return super.onInterceptTouchEvent(ev)
            }

            override fun onTouchEvent(event: MotionEvent): Boolean {
                when (event.actionMasked) {
                    MotionEvent.ACTION_DOWN -> {
                        startRawY = event.rawY
                        tracker?.recycle()
                        tracker = VelocityTracker.obtain().apply { addMovement(event) }
                        return true
                    }
                    MotionEvent.ACTION_MOVE -> {
                        tracker?.addMovement(event)
                        val dy = (event.rawY - startRawY).coerceAtLeast(0f)
                        translationY = dy
                        val progress = (dy / (height.toFloat().coerceAtLeast(400f))).coerceIn(0f, 1f)
                        window?.setDimAmount(0.75f * (1f - progress * 0.7f))
                        return true
                    }
                    MotionEvent.ACTION_UP, MotionEvent.ACTION_CANCEL -> {
                        tracker?.computeCurrentVelocity(1000)
                        val vy = tracker?.yVelocity ?: 0f
                        tracker?.recycle()
                        tracker = null
                        val dy = translationY
                        val threshold = ThemeEngine.dpF(context, 110f)
                        if (dy > threshold || vy > 1100f) {
                            dismissAnimated()
                        } else {
                            window?.setDimAmount(0.75f)
                            animate()
                                .translationY(0f)
                                .setDuration(220L)
                                .setInterpolator(OvershootInterpolator(0.9f))
                                .start()
                        }
                        dragging = false
                        return true
                    }
                }
                return super.onTouchEvent(event)
            }
        }.apply {
            orientation = LinearLayout.VERTICAL
            setPadding(
                ThemeEngine.dp(context, 18),
                ThemeEngine.dp(context, 10),
                ThemeEngine.dp(context, 18),
                ThemeEngine.dp(context, 22)
            )
        }
        sheetRoot = outer

        val handle = View(context).apply {
            val lp = LinearLayout.LayoutParams(
                ThemeEngine.dp(context, 44),
                ThemeEngine.dp(context, 5)
            ).apply {
                gravity = Gravity.CENTER_HORIZONTAL
                bottomMargin = ThemeEngine.dp(context, 12)
            }
            layoutParams = lp
        }
        optionUpdaters.add {
            handle.background = ThemeEngine.pillDrawable(tokens.outlineStrong, radiusPx = 999f)
        }
        outer.addView(handle)

        val headerRow = LinearLayout(context).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            layoutParams = LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.WRAP_CONTENT
            ).apply {
                bottomMargin = ThemeEngine.dp(context, 8)
            }
        }
        val titleView = TextView(context).apply {
            text = context.getString(R.string.customize_title)
            bindScaledText(19f, bold = true)
            layoutParams = LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f)
        }
        val resetBtn = TextView(context).apply {
            text = context.getString(R.string.reset_defaults)
            bindScaledText(12f, bold = true)
            setPadding(
                ThemeEngine.dp(context, 12),
                ThemeEngine.dp(context, 6),
                ThemeEngine.dp(context, 12),
                ThemeEngine.dp(context, 6)
            )
            ThemeEngine.attachPressBounce(this)
            setOnClickListener {
                val prevLocale = current.appLocale
                current = AppConfig(onboardingDone = true)
                tokens = ThemeEngine.tokens(context, current)
                AppConfig.save(context, current)
                onConfigChanged(current)
                refreshUI()
                if (prevLocale != current.appLocale) {
                    dismiss()
                    onLocaleChanged(current.appLocale)
                }
            }
        }
        optionUpdaters.add {
            titleView.setTextColor(tokens.textPrimary)
            resetBtn.setTextColor(tokens.textSecondary)
            resetBtn.background = ThemeEngine.pillDrawable(
                fillColor = tokens.surfaceCard,
                strokeColor = if (tokens.isExpressive) Color.TRANSPARENT else tokens.outline,
                radiusPx = 999f,
                strokePx = if (tokens.isExpressive) 0 else ThemeEngine.dp(context, 1).coerceAtLeast(1)
            )
        }
        headerRow.addView(titleView)
        headerRow.addView(resetBtn)
        outer.addView(headerRow)

        val maxScrollHeight = (context.resources.displayMetrics.heightPixels * 0.76f).toInt()
        scrollView = ScrollView(context).apply {
            layoutParams = LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.WRAP_CONTENT
            )
            isVerticalScrollBarEnabled = false
        }
        val body = LinearLayout(context).apply {
            orientation = LinearLayout.VERTICAL
        }

        body.addView(sectionLabel(R.string.section_theme))
        body.addView(buildRowPills(
            items = listOf(ThemeStyle.AMOLED to R.string.theme_amoled, ThemeStyle.EXPRESSIVE to R.string.theme_expressive),
            isSelected = { current.themeStyle == it.first },
            labelOf = { context.getString(it.second) },
            onSelect = { item ->
                if (current.themeStyle != item.first) {
                    updateConfig { it.withThemeStyleDefaults(item.first) }
                }
            }
        ))

        val palGroup = LinearLayout(context).apply {
            orientation = LinearLayout.VERTICAL
        }
        palGroup.addView(sectionLabel(R.string.section_palette))
        palGroup.addView(buildPalettePills())
        paletteSection = palGroup
        body.addView(palGroup)

        body.addView(sectionLabel(R.string.section_font))
        body.addView(buildScrollPills(
            items = FontChoice.entries,
            isSelected = { current.fontChoice == it },
            labelOf = { context.getString(it.labelRes) },
            customTypeface = { it.typeface(context, false) },
            onSelect = { item -> updateConfig { it.copy(fontChoice = item) } }
        ))

        val scaleHeader = LinearLayout(context).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            layoutParams = LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.WRAP_CONTENT
            ).apply {
                topMargin = ThemeEngine.dp(context, 12)
                bottomMargin = ThemeEngine.dp(context, 6)
            }
        }
        val scaleLabel = TextView(context).apply {
            text = context.getString(R.string.section_text_size)
            bindScaledText(12f, bold = true)
            layoutParams = LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f)
        }
        scaleValueText = TextView(context).apply {
            bindScaledText(12.5f, bold = true)
        }
        scaleHeader.addView(scaleLabel)
        scaleHeader.addView(scaleValueText)
        body.addView(scaleHeader)

        val seekBar = SeekBar(context).apply {
            max = 11
            progress = (((current.textScale - 0.80f) / 0.05f).roundToInt()).coerceIn(0, 11)
            layoutParams = LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.WRAP_CONTENT
            ).apply {
                bottomMargin = ThemeEngine.dp(context, 8)
            }
            setOnSeekBarChangeListener(object : SeekBar.OnSeekBarChangeListener {
                override fun onProgressChanged(sb: SeekBar?, progress: Int, fromUser: Boolean) {
                    if (fromUser) {
                        val nextScale = (0.80f + progress * 0.05f).coerceIn(0.80f, 1.35f)
                        updateConfig { it.copy(textScale = nextScale) }
                    }
                }

                override fun onStartTrackingTouch(sb: SeekBar?) {}
                override fun onStopTrackingTouch(sb: SeekBar?) {}
            })
        }
        optionUpdaters.add {
            scaleLabel.setTextColor(tokens.textSecondary)
            scaleValueText.setTextColor(tokens.textPrimary)
            val pct = (current.textScale * 100f).roundToInt()
            scaleValueText.text = "$pct%"
            seekBar.progressDrawable.colorFilter =
                PorterDuffColorFilter(tokens.primary, PorterDuff.Mode.SRC_IN)
            seekBar.thumb.colorFilter =
                PorterDuffColorFilter(tokens.primary, PorterDuff.Mode.SRC_IN)
            val expectedProgress = (((current.textScale - 0.80f) / 0.05f).roundToInt()).coerceIn(0, 11)
            if (seekBar.progress != expectedProgress) {
                seekBar.progress = expectedProgress
            }
        }
        body.addView(seekBar)

        body.addView(sectionLabel(R.string.section_columns))
        body.addView(buildRowPills(
            items = listOf(2, 3, 4),
            isSelected = { current.columns == it },
            labelOf = { "${it}x" },
            onSelect = { cols -> updateConfig { it.copy(columns = cols) } }
        ))

        body.addView(sectionLabel(R.string.section_layout))
        body.addView(buildRowPills(
            items = listOf(false to R.string.layout_masonry, true to R.string.layout_square),
            isSelected = { current.squareCrop == it.first },
            labelOf = { context.getString(it.second) },
            onSelect = { choice -> updateConfig { it.copy(squareCrop = choice.first) } }
        ))

        body.addView(sectionLabel(R.string.section_radius))
        body.addView(buildRowPills(
            items = listOf(0, 6, 12, 20),
            isSelected = { current.cornerRadiusDp == it },
            labelOf = { "${it}dp" },
            onSelect = { r -> updateConfig { it.copy(cornerRadiusDp = r) } }
        ))

        body.addView(sectionLabel(R.string.section_spacing))
        body.addView(buildRowPills(
            items = listOf(0, 4, 8, 12),
            isSelected = { current.spacingDp == it },
            labelOf = { "${it}dp" },
            onSelect = { s -> updateConfig { it.copy(spacingDp = s) } }
        ))

        body.addView(buildToggleRow(
            titleRes = R.string.toggle_borders,
            checked = { current.showBorder },
            onToggle = { updateConfig { it.copy(showBorder = !it.showBorder) } }
        ))
        body.addView(buildToggleRow(
            titleRes = R.string.toggle_badges,
            checked = { current.showBadges },
            onToggle = { updateConfig { it.copy(showBadges = !it.showBadges) } }
        ))
        body.addView(buildToggleRow(
            titleRes = R.string.toggle_monochrome,
            checked = { current.monochromeMedia },
            onToggle = { updateConfig { it.copy(monochromeMedia = !it.monochromeMedia) } }
        ))

        body.addView(sectionLabel(R.string.section_language))
        body.addView(buildScrollPills(
            items = AppLocale.entries,
            isSelected = { current.appLocale == it },
            labelOf = { it.nativeName },
            customTypeface = null,
            onSelect = { lang ->
                if (lang != current.appLocale) {
                    updateConfig { it.copy(appLocale = lang) }
                    dismiss()
                    onLocaleChanged(lang)
                }
            }
        ))

        scrollView.addView(body)
        val scrollContainer = LinearLayout(context).apply {
            orientation = LinearLayout.VERTICAL
            layoutParams = LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                maxScrollHeight
            )
            addView(scrollView, LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.MATCH_PARENT
            ))
        }
        outer.addView(scrollContainer)
        return outer
    }

    private fun sectionLabel(textRes: Int): TextView {
        val label = TextView(context).apply {
            text = context.getString(textRes)
            bindScaledText(12f, bold = true)
            layoutParams = LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.WRAP_CONTENT
            ).apply {
                topMargin = ThemeEngine.dp(context, 12)
                bottomMargin = ThemeEngine.dp(context, 6)
            }
        }
        optionUpdaters.add { label.setTextColor(tokens.textSecondary) }
        return label
    }

    private fun buildPalettePills(): HorizontalScrollView {
        val scroll = HorizontalScrollView(context).apply { isHorizontalScrollBarEnabled = false }
        val row = LinearLayout(context).apply { orientation = LinearLayout.HORIZONTAL }
        ExpressivePalette.entries.forEachIndexed { idx, pal ->
            val palTokens = ThemeEngine.buildExpressiveTokens(context, pal)
            val chip = LinearLayout(context).apply {
                orientation = LinearLayout.HORIZONTAL
                gravity = Gravity.CENTER_VERTICAL
                setPadding(
                    ThemeEngine.dp(context, 10),
                    ThemeEngine.dp(context, 7),
                    ThemeEngine.dp(context, 12),
                    ThemeEngine.dp(context, 7)
                )
                layoutParams = LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.WRAP_CONTENT,
                    ViewGroup.LayoutParams.WRAP_CONTENT
                ).apply {
                    if (idx < ExpressivePalette.entries.lastIndex) {
                        marginEnd = ThemeEngine.dp(context, 6)
                    }
                }
                ThemeEngine.attachPressBounce(this)
                setOnClickListener { updateConfig { it.copy(expressivePalette = pal) } }
            }
            val dot = View(context).apply {
                val sz = ThemeEngine.dp(context, 12)
                layoutParams = LinearLayout.LayoutParams(sz, sz).apply {
                    marginEnd = ThemeEngine.dp(context, 6)
                }
                background = ThemeEngine.pillDrawable(palTokens.primary, radiusPx = 999f)
            }
            val txt = TextView(context).apply {
                text = context.getString(pal.labelRes)
                bindScaledText(12f, bold = true)
            }
            chip.addView(dot)
            chip.addView(txt)
            optionUpdaters.add {
                val active = current.expressivePalette == pal
                txt.setTextColor(if (active) tokens.onPrimaryContainer else tokens.textPrimary)
                chip.background = ThemeEngine.pillDrawable(
                    fillColor = if (active) tokens.primaryContainer else tokens.surfaceCard,
                    strokeColor = if (active) tokens.primary else Color.TRANSPARENT,
                    radiusPx = 999f,
                    strokePx = if (active) ThemeEngine.dp(context, 1).coerceAtLeast(1) else 0
                )
            }
            row.addView(chip)
        }
        scroll.addView(row)
        return scroll
    }

    private fun <T> buildRowPills(
        items: List<T>,
        isSelected: (T) -> Boolean,
        labelOf: (T) -> String,
        onSelect: (T) -> Unit
    ): LinearLayout {
        val row = LinearLayout(context).apply {
            orientation = LinearLayout.HORIZONTAL
            layoutParams = LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.WRAP_CONTENT
            )
        }
        items.forEachIndexed { idx, item ->
            val pill = TextView(context).apply {
                text = labelOf(item)
                gravity = Gravity.CENTER
                bindScaledText(12.5f, bold = true)
                setPadding(
                    ThemeEngine.dp(context, 8),
                    ThemeEngine.dp(context, 9),
                    ThemeEngine.dp(context, 8),
                    ThemeEngine.dp(context, 9)
                )
                layoutParams = LinearLayout.LayoutParams(
                    0,
                    ViewGroup.LayoutParams.WRAP_CONTENT,
                    1f
                ).apply {
                    if (idx < items.lastIndex) {
                        marginEnd = ThemeEngine.dp(context, 5)
                    }
                }
                ThemeEngine.attachPressBounce(this)
                setOnClickListener { onSelect(item) }
            }
            optionUpdaters.add {
                val active = isSelected(item)
                if (tokens.isExpressive) {
                    pill.setTextColor(if (active) tokens.onPrimaryContainer else tokens.textPrimary)
                    pill.background = ThemeEngine.segmentedPillDrawable(
                        fillColor = if (active) tokens.primaryContainer else tokens.surfaceCard,
                        strokeColor = Color.TRANSPARENT,
                        strokePx = 0,
                        index = idx,
                        count = items.size,
                        active = active,
                        outerRadiusPx = ThemeEngine.dpF(context, 16f),
                        innerRadiusPx = ThemeEngine.dpF(context, 6f)
                    )
                } else {
                    pill.setTextColor(if (active) tokens.onPrimary else tokens.textPrimary)
                    pill.background = ThemeEngine.pillDrawable(
                        fillColor = if (active) tokens.primary else tokens.surfaceCard,
                        strokeColor = if (active) tokens.primary else tokens.outline,
                        radiusPx = ThemeEngine.dpF(context, 10f),
                        strokePx = ThemeEngine.dp(context, 1).coerceAtLeast(1)
                    )
                }
            }
            row.addView(pill)
        }
        return row
    }

    private fun <T> buildScrollPills(
        items: List<T>,
        isSelected: (T) -> Boolean,
        labelOf: (T) -> String,
        customTypeface: ((T) -> android.graphics.Typeface)?,
        onSelect: (T) -> Unit
    ): HorizontalScrollView {
        val scroll = HorizontalScrollView(context).apply {
            isHorizontalScrollBarEnabled = false
            layoutParams = LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.WRAP_CONTENT
            )
        }
        val row = LinearLayout(context).apply {
            orientation = LinearLayout.HORIZONTAL
        }
        items.forEachIndexed { idx, item ->
            val pill = TextView(context).apply {
                text = labelOf(item)
                gravity = Gravity.CENTER
                if (customTypeface == null) {
                    bindScaledText(12.5f, bold = true)
                }
                setPadding(
                    ThemeEngine.dp(context, 14),
                    ThemeEngine.dp(context, 9),
                    ThemeEngine.dp(context, 14),
                    ThemeEngine.dp(context, 9)
                )
                layoutParams = LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.WRAP_CONTENT,
                    ViewGroup.LayoutParams.WRAP_CONTENT
                ).apply {
                    if (idx < items.lastIndex) {
                        marginEnd = ThemeEngine.dp(context, 6)
                    }
                }
                ThemeEngine.attachPressBounce(this)
                setOnClickListener { onSelect(item) }
            }
            optionUpdaters.add {
                val active = isSelected(item)
                if (tokens.isExpressive) {
                    pill.setTextColor(if (active) tokens.onPrimaryContainer else tokens.textPrimary)
                    pill.background = ThemeEngine.pillDrawable(
                        fillColor = if (active) tokens.primaryContainer else tokens.surfaceCard,
                        radiusPx = ThemeEngine.dpF(context, if (active) 16f else 999f)
                    )
                } else {
                    pill.setTextColor(if (active) tokens.onPrimary else tokens.textPrimary)
                    pill.background = ThemeEngine.pillDrawable(
                        fillColor = if (active) tokens.primary else tokens.surfaceCard,
                        strokeColor = if (active) tokens.primary else tokens.outline,
                        radiusPx = ThemeEngine.dpF(context, 10f),
                        strokePx = ThemeEngine.dp(context, 1).coerceAtLeast(1)
                    )
                }
                if (customTypeface != null) {
                    pill.typeface = customTypeface(item)
                    pill.textSize = 12.5f * current.textScale
                }
            }
            row.addView(pill)
        }
        scroll.addView(row)
        return scroll
    }

    private fun buildToggleRow(
        titleRes: Int,
        checked: () -> Boolean,
        onToggle: () -> Unit
    ): LinearLayout {
        val row = LinearLayout(context).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            setPadding(
                ThemeEngine.dp(context, 14),
                ThemeEngine.dp(context, 11),
                ThemeEngine.dp(context, 14),
                ThemeEngine.dp(context, 11)
            )
            layoutParams = LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.WRAP_CONTENT
            ).apply {
                topMargin = ThemeEngine.dp(context, 10)
            }
            ThemeEngine.attachPressBounce(this, 0.98f)
            setOnClickListener { onToggle() }
        }
        val label = TextView(context).apply {
            text = context.getString(titleRes)
            bindScaledText(13.5f, bold = false)
            layoutParams = LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f)
        }

        val amoledPill = TextView(context).apply {
            gravity = Gravity.CENTER
            bindScaledText(11f, bold = true)
            setPadding(
                ThemeEngine.dp(context, 12),
                ThemeEngine.dp(context, 5),
                ThemeEngine.dp(context, 12),
                ThemeEngine.dp(context, 5)
            )
        }

        val m3Track = FrameLayout(context).apply {
            layoutParams = LinearLayout.LayoutParams(
                ThemeEngine.dp(context, 50),
                ThemeEngine.dp(context, 28)
            )
            setPadding(
                ThemeEngine.dp(context, 4),
                ThemeEngine.dp(context, 4),
                ThemeEngine.dp(context, 4),
                ThemeEngine.dp(context, 4)
            )
        }
        val m3Thumb = View(context)
        m3Track.addView(m3Thumb)

        optionUpdaters.add {
            val on = checked()
            label.setTextColor(tokens.textPrimary)
            row.background = ThemeEngine.pillDrawable(
                fillColor = tokens.surfaceCard,
                strokeColor = if (tokens.isExpressive) Color.TRANSPARENT else tokens.outline,
                radiusPx = ThemeEngine.dpF(context, if (tokens.isExpressive) 18f else 12f),
                strokePx = if (tokens.isExpressive) 0 else ThemeEngine.dp(context, 1).coerceAtLeast(1)
            )

            if (tokens.isExpressive) {
                amoledPill.visibility = View.GONE
                m3Track.visibility = View.VISIBLE
                m3Track.background = ThemeEngine.pillDrawable(
                    fillColor = if (on) tokens.primary else tokens.surfaceHigh,
                    strokeColor = if (on) Color.TRANSPARENT else tokens.outlineStrong,
                    radiusPx = 999f,
                    strokePx = if (on) 0 else ThemeEngine.dp(context, 1).coerceAtLeast(1)
                )
                val thumbSize = ThemeEngine.dp(context, if (on) 20 else 14)
                val lp = FrameLayout.LayoutParams(thumbSize, thumbSize, Gravity.CENTER_VERTICAL or Gravity.START)
                m3Thumb.layoutParams = lp
                m3Thumb.background = ThemeEngine.pillDrawable(
                    fillColor = if (on) tokens.onPrimary else tokens.textSecondary,
                    radiusPx = 999f
                )
                val travel = if (on) ThemeEngine.dpF(context, 22f) else ThemeEngine.dpF(context, 2f)
                m3Thumb.animate().translationX(travel).setDuration(180L).setInterpolator(OvershootInterpolator(1.2f)).start()
            } else {
                m3Track.visibility = View.GONE
                amoledPill.visibility = View.VISIBLE
                amoledPill.text = if (on) "ON" else "OFF"
                amoledPill.setTextColor(if (on) tokens.onPrimary else tokens.textSecondary)
                amoledPill.background = ThemeEngine.pillDrawable(
                    fillColor = if (on) tokens.primary else tokens.bg,
                    strokeColor = if (on) tokens.primary else tokens.outlineStrong,
                    radiusPx = 999f,
                    strokePx = ThemeEngine.dp(context, 1).coerceAtLeast(1)
                )
            }
        }
        row.addView(label)
        row.addView(amoledPill)
        row.addView(m3Track)
        return row
    }
}
