package com.m3p.gallery.ui

import android.app.Activity
import android.app.Dialog
import android.app.WallpaperManager
import android.content.Context
import android.content.Intent
import android.graphics.Bitmap
import android.graphics.Color
import android.graphics.Paint
import android.graphics.SurfaceTexture
import android.graphics.drawable.ColorDrawable
import android.media.MediaPlayer
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.transition.TransitionManager
import android.view.Gravity
import android.view.Surface
import android.view.TextureView
import android.view.View
import android.view.ViewGroup
import android.view.Window
import android.widget.FrameLayout
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.ProgressBar
import android.widget.ScrollView
import android.widget.SeekBar
import android.widget.TextView
import androidx.core.view.ViewCompat
import androidx.core.view.WindowInsetsCompat
import androidx.recyclerview.widget.RecyclerView
import androidx.viewpager2.widget.ViewPager2
import com.m3p.gallery.R
import com.m3p.gallery.data.MediaRepository
import com.m3p.gallery.data.MediaSessionStore
import com.m3p.gallery.data.ThumbnailLoader
import com.m3p.gallery.model.MediaDetails
import com.m3p.gallery.model.MediaFilter
import com.m3p.gallery.model.MediaItem
import com.m3p.gallery.model.MediaKind
import com.m3p.gallery.prefs.AppConfig
import com.m3p.gallery.prefs.FavoritesStore
import com.m3p.gallery.ui.ThemeEngine.bindScaledText
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.concurrent.Executors

class ViewerActivity : Activity() {

    companion object {
        const val EXTRA_START_INDEX = "start_index"
        const val EXTRA_PICK_PREVIEW = "pick_preview"
        const val EXTRA_PICKED_URI = "picked_uri"
        private const val REQ_DELETE = 2001
    }

    private lateinit var config: AppConfig
    private lateinit var tokens: ThemeTokens
    private var items: MutableList<MediaItem> = mutableListOf()
    private var pickPreviewMode: Boolean = false
    private var hudVisible: Boolean = true
    private var infoVisible: Boolean = false
    private var isMuted: Boolean = false
    private var isLooping: Boolean = true
    private var playbackSpeed: Float = 1.0f
    private var pendingDeleteItem: MediaItem? = null
    private var systemBottomInsetPx: Int = 0

    private lateinit var viewPager: ViewPager2
    private lateinit var pagerAdapter: PagerAdapter
    private lateinit var topOverlay: LinearLayout
    private lateinit var topHud: LinearLayout
    private lateinit var titleText: TextView
    private lateinit var counterText: TextView
    private lateinit var favBtn: ImageView
    private lateinit var wallpaperBtn: ImageView
    private lateinit var deleteBtn: ImageView
    private lateinit var infoPanel: LinearLayout
    private lateinit var infoBody: TextView
    private lateinit var bottomActionBar: LinearLayout
    private lateinit var pickButton: TextView

    private val decodeExecutor = Executors.newFixedThreadPool(2)
    private val mainHandler = Handler(Looper.getMainLooper())
    private val mediaHolders = mutableMapOf<Int, PagerAdapter.MediaPlayerHolder>()
    private val detailsCache = mutableMapOf<Uri, MediaDetails>()

    override fun attachBaseContext(newBase: Context) {
        val loaded = AppConfig.load(newBase)
        super.attachBaseContext(ThemeEngine.wrapLocale(newBase, loaded.appLocale))
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        config = AppConfig.load(this)
        tokens = ThemeEngine.tokens(this, config)
        ThemeEngine.applyEdgeToEdge(this, tokens)

        pickPreviewMode = intent.getBooleanExtra(EXTRA_PICK_PREVIEW, false)
        val startIndex = intent.getIntExtra(EXTRA_START_INDEX, 0)

        items = if (intent.action == Intent.ACTION_VIEW && intent.data != null) {
            mutableListOf(MediaRepository.resolveExternalUri(this, intent.data!!, intent.type))
        } else {
            val session = MediaSessionStore.items
            session.ifEmpty {
                MediaRepository.loadAll(this, MediaFilter.ALL, config.sortOrder)
            }.toMutableList()
        }

        if (items.isEmpty()) {
            finish()
            return
        }

        val initialPos = startIndex.coerceIn(0, items.lastIndex)
        buildLayout(initialPos)
    }

    override fun finish() {
        super.finish()
        @Suppress("DEPRECATION")
        overridePendingTransition(android.R.anim.fade_in, android.R.anim.fade_out)
    }

    private fun buildLayout(initialPos: Int) {
        val root = FrameLayout(this).apply {
            setBackgroundColor(tokens.bg)
            layoutParams = ViewGroup.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.MATCH_PARENT
            )
        }

        pagerAdapter = PagerAdapter()
        viewPager = ViewPager2(this).apply {
            layoutParams = FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.MATCH_PARENT
            )
            offscreenPageLimit = 1
            setPageTransformer(ThemeEngine.expressivePageTransformer)
            adapter = pagerAdapter
        }
        root.addView(viewPager)

        topOverlay = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            layoutParams = FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.WRAP_CONTENT,
                Gravity.TOP
            )
        }

        topHud = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            if (tokens.isExpressive) {
                background = ThemeEngine.pillDrawable(
                    fillColor = tokens.overlayBadge,
                    radiusPx = ThemeEngine.dpF(this@ViewerActivity, 24f)
                )
                setPadding(
                    ThemeEngine.dp(this@ViewerActivity, 10),
                    ThemeEngine.dp(this@ViewerActivity, 8),
                    ThemeEngine.dp(this@ViewerActivity, 10),
                    ThemeEngine.dp(this@ViewerActivity, 8)
                )
                layoutParams = LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT,
                    ViewGroup.LayoutParams.WRAP_CONTENT
                ).apply {
                    val m = ThemeEngine.dp(this@ViewerActivity, 12)
                    setMargins(m, ThemeEngine.dp(this@ViewerActivity, 6), m, 0)
                }
            } else {
                setBackgroundColor(tokens.overlayBadge)
                setPadding(
                    ThemeEngine.dp(this@ViewerActivity, 10),
                    ThemeEngine.dp(this@ViewerActivity, 10),
                    ThemeEngine.dp(this@ViewerActivity, 10),
                    ThemeEngine.dp(this@ViewerActivity, 10)
                )
                layoutParams = LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT,
                    ViewGroup.LayoutParams.WRAP_CONTENT
                )
            }
        }

        val backBtn = iconButton(R.drawable.ic_back) { finish() }
        val titleCol = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            layoutParams = LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f).apply {
                marginStart = ThemeEngine.dp(this@ViewerActivity, 8)
                marginEnd = ThemeEngine.dp(this@ViewerActivity, 6)
            }
        }
        titleText = TextView(this).apply {
            setTextColor(tokens.textPrimary)
            bindScaledText(14f, bold = true)
            maxLines = 1
            ellipsize = android.text.TextUtils.TruncateAt.MIDDLE
        }
        counterText = TextView(this).apply {
            setTextColor(tokens.textSecondary)
            bindScaledText(11f, bold = false)
        }
        titleCol.addView(titleText)
        titleCol.addView(counterText)

        favBtn = iconButton(R.drawable.ic_heart_outline) {
            val item = items.getOrNull(viewPager.currentItem) ?: return@iconButton
            FavoritesStore.toggle(this, item.uri)
            syncActionButtons(item)
        }
        val infoBtn = iconButton(R.drawable.ic_info) {
            infoVisible = !infoVisible
            TransitionManager.beginDelayedTransition(topOverlay)
            infoPanel.visibility = if (infoVisible) View.VISIBLE else View.GONE
            if (infoVisible) {
                items.getOrNull(viewPager.currentItem)?.let { loadDetailsAsync(it) }
            }
        }
        wallpaperBtn = iconButton(R.drawable.ic_wallpaper) {
            val item = items.getOrNull(viewPager.currentItem) ?: return@iconButton
            if (item.isPhoto) {
                launchWallpaperIntent(item)
            }
        }
        val shareBtn = iconButton(R.drawable.ic_share) {
            val currentItem = items.getOrNull(viewPager.currentItem) ?: return@iconButton
            val shareIntent = Intent(Intent.ACTION_SEND).apply {
                type = currentItem.mimeType
                putExtra(Intent.EXTRA_STREAM, currentItem.uri)
                addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
            }
            startActivity(Intent.createChooser(shareIntent, getString(R.string.share_title)))
        }
        deleteBtn = iconButton(R.drawable.ic_trash) {
            val item = items.getOrNull(viewPager.currentItem) ?: return@iconButton
            requestDeleteItem(item)
        }

        topHud.addView(backBtn)
        topHud.addView(titleCol)
        topHud.addView(favBtn)
        topHud.addView(gapView(5))
        topHud.addView(infoBtn)
        topHud.addView(gapView(5))
        topHud.addView(wallpaperBtn)
        topHud.addView(gapView(5))
        topHud.addView(shareBtn)
        topHud.addView(gapView(5))
        topHud.addView(deleteBtn)
        topOverlay.addView(topHud)

        infoPanel = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            visibility = View.GONE
            background = ThemeEngine.pillDrawable(
                fillColor = tokens.overlayBadge,
                strokeColor = if (tokens.isExpressive) Color.TRANSPARENT else tokens.outline,
                radiusPx = ThemeEngine.dpF(this@ViewerActivity, if (tokens.isExpressive) 20f else 14f),
                strokePx = if (tokens.isExpressive) 0 else ThemeEngine.dp(this@ViewerActivity, 1).coerceAtLeast(1)
            )
            setPadding(
                ThemeEngine.dp(this@ViewerActivity, 14),
                ThemeEngine.dp(this@ViewerActivity, 12),
                ThemeEngine.dp(this@ViewerActivity, 14),
                ThemeEngine.dp(this@ViewerActivity, 12)
            )
            layoutParams = LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.WRAP_CONTENT
            ).apply {
                val m = ThemeEngine.dp(this@ViewerActivity, 12)
                setMargins(m, ThemeEngine.dp(this@ViewerActivity, 8), m, 0)
            }
        }
        infoBody = TextView(this).apply {
            setTextColor(tokens.textPrimary)
            bindScaledText(12.5f, bold = false)
            setLineSpacing(ThemeEngine.dpF(this@ViewerActivity, 3f), 1f)
        }
        infoPanel.addView(infoBody)
        topOverlay.addView(infoPanel)
        root.addView(topOverlay)

        val bottomOverlay = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            layoutParams = FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.WRAP_CONTENT,
                Gravity.BOTTOM
            )
        }
        bottomActionBar = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER
            visibility = if (pickPreviewMode) View.VISIBLE else View.GONE
            setPadding(
                ThemeEngine.dp(this@ViewerActivity, 16),
                ThemeEngine.dp(this@ViewerActivity, 8),
                ThemeEngine.dp(this@ViewerActivity, 16),
                ThemeEngine.dp(this@ViewerActivity, 14)
            )
        }
        pickButton = TextView(this).apply {
            text = getString(R.string.pick_this)
            gravity = Gravity.CENTER
            setTextColor(if (tokens.isExpressive) tokens.onPrimary else tokens.onPrimaryContainer)
            bindScaledText(14f, bold = true)
            setPadding(
                ThemeEngine.dp(this@ViewerActivity, 28),
                ThemeEngine.dp(this@ViewerActivity, 12),
                ThemeEngine.dp(this@ViewerActivity, 28),
                ThemeEngine.dp(this@ViewerActivity, 12)
            )
            background = ThemeEngine.pillDrawable(
                fillColor = tokens.primary,
                radiusPx = ThemeEngine.dpF(this@ViewerActivity, if (tokens.isExpressive) 20f else 999f)
            )
            ThemeEngine.attachPressBounce(this)
            setOnClickListener {
                val item = items.getOrNull(viewPager.currentItem) ?: return@setOnClickListener
                val data = Intent().putExtra(EXTRA_PICKED_URI, item.uri)
                setResult(RESULT_OK, data)
                finish()
            }
        }
        bottomActionBar.addView(pickButton)
        bottomOverlay.addView(bottomActionBar)
        root.addView(bottomOverlay)

        ViewCompat.setOnApplyWindowInsetsListener(root) { _, insets ->
            val bars = insets.getInsets(
                WindowInsetsCompat.Type.systemBars() or WindowInsetsCompat.Type.displayCutout()
            )
            systemBottomInsetPx = bars.bottom
            topOverlay.setPadding(bars.left, bars.top, bars.right, 0)
            bottomOverlay.setPadding(bars.left, 0, bars.right, bars.bottom)
            mediaHolders.values.forEach { it.updateBottomInset(systemBottomInsetPx) }
            insets
        }

        setContentView(root)
        ThemeEngine.applyTypography(root, config)

        viewPager.registerOnPageChangeCallback(object : ViewPager2.OnPageChangeCallback() {
            override fun onPageSelected(position: Int) {
                updateHeader(position)
                mediaHolders.forEach { (pos, holder) ->
                    if (pos == position) {
                        holder.onSelected()
                    } else {
                        holder.onDeselected()
                    }
                }
            }
        })

        viewPager.setCurrentItem(initialPos, false)
        updateHeader(initialPos)
    }

    private fun iconButton(resId: Int, onClick: () -> Unit): ImageView {
        val size = ThemeEngine.dp(this, 36)
        val pad = ThemeEngine.dp(this, 8)
        return ImageView(this).apply {
            setImageResource(resId)
            setColorFilter(tokens.textPrimary)
            setPadding(pad, pad, pad, pad)
            layoutParams = LinearLayout.LayoutParams(size, size)
            background = ThemeEngine.pillDrawable(
                fillColor = tokens.surfaceCard,
                strokeColor = if (tokens.isExpressive) Color.TRANSPARENT else tokens.outline,
                radiusPx = if (tokens.isExpressive) ThemeEngine.dpF(this@ViewerActivity, 12f) else 999f,
                strokePx = if (tokens.isExpressive) 0 else ThemeEngine.dp(this@ViewerActivity, 1).coerceAtLeast(1)
            )
            ThemeEngine.attachPressBounce(this, 0.90f)
            setOnClickListener { onClick() }
        }
    }

    private fun gapView(dpSize: Int): View {
        return View(this).apply {
            layoutParams = LinearLayout.LayoutParams(ThemeEngine.dp(this@ViewerActivity, dpSize), 1)
        }
    }

    private fun syncActionButtons(item: MediaItem) {
        val fav = FavoritesStore.isFavorite(this, item.uri)
        favBtn.setImageResource(if (fav) R.drawable.ic_heart else R.drawable.ic_heart_outline)
        favBtn.setColorFilter(
            if (fav) {
                if (tokens.isExpressive) tokens.onPrimaryContainer else tokens.onPrimary
            } else {
                tokens.textPrimary
            }
        )
        favBtn.background = ThemeEngine.pillDrawable(
            fillColor = if (fav) tokens.primaryContainer else tokens.surfaceCard,
            strokeColor = if (!tokens.isExpressive && !fav) tokens.outline else Color.TRANSPARENT,
            radiusPx = if (tokens.isExpressive) ThemeEngine.dpF(this, 12f) else 999f,
            strokePx = if (!tokens.isExpressive && !fav) ThemeEngine.dp(this, 1).coerceAtLeast(1) else 0
        )

        val isExternal = intent.action == Intent.ACTION_VIEW
        wallpaperBtn.visibility = if (item.isPhoto) View.VISIBLE else View.GONE
        deleteBtn.visibility = if (isExternal || pickPreviewMode) View.GONE else View.VISIBLE
    }

    private fun updateHeader(pos: Int) {
        val item = items.getOrNull(pos) ?: return
        titleText.text = item.displayName
        counterText.text = "${pos + 1} / ${items.size}"
        syncActionButtons(item)
        renderInfoText(item, detailsCache[item.uri])
        if (infoVisible && !detailsCache.containsKey(item.uri)) {
            loadDetailsAsync(item)
        }
    }

    private fun loadDetailsAsync(item: MediaItem) {
        if (detailsCache.containsKey(item.uri)) {
            renderInfoText(item, detailsCache[item.uri])
            return
        }
        decodeExecutor.submit {
            val details = MediaRepository.loadMediaDetails(applicationContext, item)
            mainHandler.post {
                detailsCache[item.uri] = details
                val current = items.getOrNull(viewPager.currentItem)
                if (current?.uri == item.uri) {
                    renderInfoText(item, details)
                }
            }
        }
    }

    private fun renderInfoText(item: MediaItem, details: MediaDetails?) {
        val dateStr = SimpleDateFormat("yyyy-MM-dd HH:mm", Locale.getDefault())
            .format(Date(item.dateAddedSec * 1000L))
        val resStr = if (item.width > 0 && item.height > 0) "${item.width} x ${item.height}" else "-"
        val ratio = item.formatAspectLabel()
        val mp = item.formatMegapixels()

        infoBody.text = buildString {
            append(getString(R.string.info_name)).append(": ").append(item.displayName).append('\n')
            if (!item.isFile) {
                append(getString(R.string.info_resolution)).append(": ").append(resStr)
                if (ratio != "-") append(" (").append(ratio).append(')')
                if (mp != null) append(" · ").append(mp)
                append('\n')
            }
            append(getString(R.string.info_size)).append(": ").append(item.formatSize()).append('\n')
            append(getString(R.string.info_type)).append(": ").append(item.mimeType).append('\n')
            append(getString(R.string.info_folder)).append(": ").append(item.bucketName).append('\n')
            append(getString(R.string.info_date)).append(": ").append(dateStr)

            if (details != null) {
                if (item.isVideo || item.kind == MediaKind.AUDIO) {
                    if (details.bitrateBps > 0L) {
                        val mbps = details.bitrateBps / 1_000_000.0
                        append('\n').append(getString(R.string.info_bitrate)).append(": ")
                        append(String.format(Locale.US, "%.2f Mbps", mbps))
                    }
                    if (details.fps > 0f && item.isVideo) {
                        append('\n').append(getString(R.string.info_fps)).append(": ")
                        append(String.format(Locale.US, "%.0f", details.fps))
                    }
                    if (details.hasAudio != null && item.isVideo) {
                        append('\n').append(getString(R.string.info_audio)).append(": ")
                        append(getString(if (details.hasAudio) R.string.yes_label else R.string.no_label))
                    }
                } else if (item.isPhoto) {
                    if (!details.cameraModel.isNullOrBlank()) {
                        append('\n').append(getString(R.string.info_camera)).append(": ").append(details.cameraModel)
                    }
                    if (!details.exposureSummary.isNullOrBlank()) {
                        append('\n').append(getString(R.string.info_exposure)).append(": ").append(details.exposureSummary)
                    }
                }
            }
        }
    }

    private fun launchWallpaperIntent(item: MediaItem) {
        val intent = runCatching {
            WallpaperManager.getInstance(this).getCropAndSetWallpaperIntent(item.uri)
        }.getOrElse {
            Intent(Intent.ACTION_ATTACH_DATA).apply {
                addCategory(Intent.CATEGORY_DEFAULT)
                setDataAndType(item.uri, item.mimeType)
                putExtra("mimeType", item.mimeType)
                addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
            }
        }
        startActivity(Intent.createChooser(intent, getString(R.string.wallpaper_title)))
    }

    private fun openInExternalApp(item: MediaItem) {
        val intent = Intent(Intent.ACTION_VIEW).apply {
            setDataAndType(item.uri, item.mimeType)
            addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
        }
        runCatching {
            startActivity(Intent.createChooser(intent, item.displayName))
        }
    }

    private fun requestDeleteItem(item: MediaItem) {
        if (!item.isSafItem && Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
            pendingDeleteItem = item
            val pi = MediaRepository.deleteMedia(this, listOf(item)) ?: return
            startIntentSenderForResult(pi.intentSender, REQ_DELETE, null, 0, 0, 0)
            return
        }
        showConfirmDeleteDialog(item)
    }

    private fun showConfirmDeleteDialog(item: MediaItem) {
        val dialog = Dialog(this)
        dialog.requestWindowFeature(Window.FEATURE_NO_TITLE)
        val box = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            background = ThemeEngine.pillDrawable(
                fillColor = tokens.surfaceLow,
                strokeColor = if (tokens.isExpressive) Color.TRANSPARENT else tokens.outline,
                radiusPx = ThemeEngine.dpF(this@ViewerActivity, if (tokens.isExpressive) 24f else 14f),
                strokePx = if (tokens.isExpressive) 0 else ThemeEngine.dp(this@ViewerActivity, 1).coerceAtLeast(1)
            )
            setPadding(
                ThemeEngine.dp(this@ViewerActivity, 20),
                ThemeEngine.dp(this@ViewerActivity, 18),
                ThemeEngine.dp(this@ViewerActivity, 20),
                ThemeEngine.dp(this@ViewerActivity, 16)
            )
        }
        box.addView(TextView(this).apply {
            text = getString(R.string.delete_confirm_title)
            setTextColor(tokens.textPrimary)
            bindScaledText(16f, bold = true)
        })
        box.addView(TextView(this).apply {
            text = item.displayName
            setTextColor(tokens.textSecondary)
            bindScaledText(12.5f, bold = false)
            setPadding(0, ThemeEngine.dp(this@ViewerActivity, 6), 0, ThemeEngine.dp(this@ViewerActivity, 16))
        })
        val btnRow = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.END
        }
        val cancelBtn = TextView(this).apply {
            text = getString(R.string.cancel_action)
            setTextColor(tokens.textPrimary)
            bindScaledText(13f, bold = true)
            setPadding(
                ThemeEngine.dp(this@ViewerActivity, 16),
                ThemeEngine.dp(this@ViewerActivity, 9),
                ThemeEngine.dp(this@ViewerActivity, 16),
                ThemeEngine.dp(this@ViewerActivity, 9)
            )
            setOnClickListener { dialog.dismiss() }
        }
        val confirmBtn = TextView(this).apply {
            text = getString(R.string.delete_action)
            setTextColor(if (tokens.isExpressive) tokens.onPrimary else tokens.onPrimaryContainer)
            bindScaledText(13f, bold = true)
            setPadding(
                ThemeEngine.dp(this@ViewerActivity, 16),
                ThemeEngine.dp(this@ViewerActivity, 9),
                ThemeEngine.dp(this@ViewerActivity, 16),
                ThemeEngine.dp(this@ViewerActivity, 9)
            )
            background = ThemeEngine.pillDrawable(tokens.primary, radiusPx = 999f)
            setOnClickListener {
                dialog.dismiss()
                MediaRepository.deleteMedia(this@ViewerActivity, listOf(item))
                onItemDeleted(item.uri)
            }
        }
        btnRow.addView(cancelBtn)
        btnRow.addView(confirmBtn)
        box.addView(btnRow)
        ThemeEngine.applyTypography(box, config)
        dialog.setContentView(box)
        dialog.window?.apply {
            setBackgroundDrawable(ColorDrawable(Color.TRANSPARENT))
            setLayout((resources.displayMetrics.widthPixels * 0.82f).toInt(), ViewGroup.LayoutParams.WRAP_CONTENT)
        }
        dialog.show()
    }

    @Suppress("DEPRECATION")
    override fun onActivityResult(requestCode: Int, resultCode: Int, data: Intent?) {
        super.onActivityResult(requestCode, resultCode, data)
        if (requestCode == REQ_DELETE && resultCode == RESULT_OK) {
            pendingDeleteItem?.let { onItemDeleted(it.uri) }
            pendingDeleteItem = null
        }
    }

    private fun onItemDeleted(uri: Uri) {
        val idx = items.indexOfFirst { it.uri == uri }
        if (idx < 0) return
        mediaHolders[idx]?.releasePlayer()
        items.removeAt(idx)
        MediaSessionStore.items = items.toList()
        if (items.isEmpty()) {
            finish()
            return
        }
        pagerAdapter.notifyDataSetChanged()
        val next = idx.coerceAtMost(items.lastIndex)
        viewPager.setCurrentItem(next, false)
        updateHeader(next)
    }

    private fun toggleHud() {
        hudVisible = !hudVisible
        ThemeEngine.animateFadeVisibility(topHud, hudVisible)
        if (!hudVisible && infoVisible) {
            ThemeEngine.animateFadeVisibility(infoPanel, false)
        } else if (hudVisible && infoVisible) {
            ThemeEngine.animateFadeVisibility(infoPanel, true)
        }
        if (pickPreviewMode) {
            ThemeEngine.animateFadeVisibility(bottomActionBar, hudVisible)
        }
        mediaHolders[viewPager.currentItem]?.setControlsVisible(hudVisible)
    }

    override fun onPause() {
        super.onPause()
        mediaHolders.values.forEach { it.pausePlayback() }
    }

    override fun onDestroy() {
        super.onDestroy()
        mediaHolders.values.forEach { it.releasePlayer() }
        mediaHolders.clear()
        decodeExecutor.shutdownNow()
    }

    inner class PagerAdapter : RecyclerView.Adapter<RecyclerView.ViewHolder>() {

        override fun getItemViewType(position: Int): Int {
            return when (items[position].kind) {
                MediaKind.PHOTO -> 0
                MediaKind.VIDEO -> 1
                MediaKind.AUDIO -> 2
                MediaKind.PDF -> 3
                MediaKind.TEXT -> 4
                MediaKind.ARCHIVE, MediaKind.OTHER -> 5
            }
        }

        override fun getItemCount(): Int = items.size

        override fun onCreateViewHolder(parent: ViewGroup, viewType: Int): RecyclerView.ViewHolder {
            return when (viewType) {
                1 -> MediaPlayerHolder(createMediaContainer(parent, isAudio = false), isAudio = false)
                2 -> MediaPlayerHolder(createMediaContainer(parent, isAudio = true), isAudio = true)
                3 -> PdfPageHolder(createPdfContainer(parent))
                4 -> TextPageHolder(createTextContainer(parent))
                5 -> BinaryFileHolder(createBinaryContainer(parent))
                else -> PhotoPageHolder(createPhotoContainer(parent))
            }
        }

        override fun onBindViewHolder(holder: RecyclerView.ViewHolder, position: Int) {
            val item = items[position]
            when (holder) {
                is PhotoPageHolder -> holder.bind(item)
                is MediaPlayerHolder -> {
                    mediaHolders[position] = holder
                    holder.bind(item, position == viewPager.currentItem)
                }
                is PdfPageHolder -> holder.bind(item)
                is TextPageHolder -> holder.bind(item)
                is BinaryFileHolder -> holder.bind(item)
            }
        }

        override fun onViewRecycled(holder: RecyclerView.ViewHolder) {
            super.onViewRecycled(holder)
            if (holder is MediaPlayerHolder) {
                val keys = mediaHolders.filterValues { it === holder }.keys.toList()
                keys.forEach { mediaHolders.remove(it) }
                holder.releasePlayer()
            } else if (holder is PhotoPageHolder) {
                holder.clear()
            } else if (holder is PdfPageHolder) {
                holder.clear()
            }
        }

        private fun createPhotoContainer(parent: ViewGroup): FrameLayout {
            val container = FrameLayout(parent.context).apply {
                layoutParams = ViewGroup.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT,
                    ViewGroup.LayoutParams.MATCH_PARENT
                )
                setBackgroundColor(tokens.bg)
            }
            val zoomView = ZoomableImageView(parent.context).apply {
                layoutParams = FrameLayout.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT,
                    ViewGroup.LayoutParams.MATCH_PARENT
                )
                onSingleTap = { toggleHud() }
                if (config.monochromeMedia) {
                    colorFilter = ThemeEngine.grayscaleFilter
                }
            }
            val progress = ProgressBar(parent.context).apply {
                isIndeterminate = true
                indeterminateDrawable.setTint(tokens.primary)
                layoutParams = FrameLayout.LayoutParams(
                    ThemeEngine.dp(parent.context, 36),
                    ThemeEngine.dp(parent.context, 36),
                    Gravity.CENTER
                )
            }
            container.addView(zoomView)
            container.addView(progress)
            return container
        }

        private fun createPdfContainer(parent: ViewGroup): FrameLayout {
            val ctx = parent.context
            val container = FrameLayout(ctx).apply {
                layoutParams = ViewGroup.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT,
                    ViewGroup.LayoutParams.MATCH_PARENT
                )
                setBackgroundColor(tokens.bg)
            }
            val zoomView = ZoomableImageView(ctx).apply {
                layoutParams = FrameLayout.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT,
                    ViewGroup.LayoutParams.MATCH_PARENT
                )
                onSingleTap = { toggleHud() }
            }
            val progress = ProgressBar(ctx).apply {
                isIndeterminate = true
                indeterminateDrawable.setTint(tokens.primary)
                layoutParams = FrameLayout.LayoutParams(
                    ThemeEngine.dp(ctx, 36),
                    ThemeEngine.dp(ctx, 36),
                    Gravity.CENTER
                )
            }
            val pageBar = LinearLayout(ctx).apply {
                orientation = LinearLayout.HORIZONTAL
                gravity = Gravity.CENTER_VERTICAL
                background = ThemeEngine.pillDrawable(
                    fillColor = tokens.overlayBadge,
                    strokeColor = if (tokens.isExpressive) Color.TRANSPARENT else tokens.outline,
                    radiusPx = 999f,
                    strokePx = if (tokens.isExpressive) 0 else ThemeEngine.dp(ctx, 1).coerceAtLeast(1)
                )
                setPadding(
                    ThemeEngine.dp(ctx, 10),
                    ThemeEngine.dp(ctx, 6),
                    ThemeEngine.dp(ctx, 10),
                    ThemeEngine.dp(ctx, 6)
                )
                layoutParams = FrameLayout.LayoutParams(
                    ViewGroup.LayoutParams.WRAP_CONTENT,
                    ViewGroup.LayoutParams.WRAP_CONTENT,
                    Gravity.BOTTOM or Gravity.CENTER_HORIZONTAL
                ).apply {
                    bottomMargin = systemBottomInsetPx + ThemeEngine.dp(ctx, 22)
                }
            }
            val prevBtn = TextView(ctx).apply {
                text = "\u2039"
                setTextColor(tokens.textPrimary)
                bindScaledText(18f, bold = true)
                setPadding(ThemeEngine.dp(ctx, 12), ThemeEngine.dp(ctx, 4), ThemeEngine.dp(ctx, 12), ThemeEngine.dp(ctx, 4))
            }
            val pageLabel = TextView(ctx).apply {
                setTextColor(tokens.textPrimary)
                bindScaledText(12.5f, bold = true)
                setPadding(ThemeEngine.dp(ctx, 10), 0, ThemeEngine.dp(ctx, 10), 0)
            }
            val nextBtn = TextView(ctx).apply {
                text = "\u203A"
                setTextColor(tokens.textPrimary)
                bindScaledText(18f, bold = true)
                setPadding(ThemeEngine.dp(ctx, 12), ThemeEngine.dp(ctx, 4), ThemeEngine.dp(ctx, 12), ThemeEngine.dp(ctx, 4))
            }
            pageBar.addView(prevBtn)
            pageBar.addView(pageLabel)
            pageBar.addView(nextBtn)

            container.addView(zoomView)
            container.addView(progress)
            container.addView(pageBar)
            ThemeEngine.applyTypography(container, config)
            return container
        }

        private fun createTextContainer(parent: ViewGroup): FrameLayout {
            val ctx = parent.context
            val container = FrameLayout(ctx).apply {
                layoutParams = ViewGroup.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT,
                    ViewGroup.LayoutParams.MATCH_PARENT
                )
                setBackgroundColor(tokens.bg)
            }
            val scroll = ScrollView(ctx).apply {
                layoutParams = FrameLayout.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT,
                    ViewGroup.LayoutParams.MATCH_PARENT
                )
                setPadding(
                    ThemeEngine.dp(ctx, 16),
                    ThemeEngine.dp(ctx, 96),
                    ThemeEngine.dp(ctx, 16),
                    ThemeEngine.dp(ctx, 48)
                )
                clipToPadding = false
            }
            val card = LinearLayout(ctx).apply {
                orientation = LinearLayout.VERTICAL
                background = ThemeEngine.pillDrawable(
                    fillColor = tokens.surfaceLow,
                    strokeColor = if (tokens.isExpressive) Color.TRANSPARENT else tokens.outline,
                    radiusPx = ThemeEngine.dpF(ctx, if (tokens.isExpressive) 22f else 12f),
                    strokePx = if (tokens.isExpressive) 0 else ThemeEngine.dp(ctx, 1).coerceAtLeast(1)
                )
                setPadding(
                    ThemeEngine.dp(ctx, 16),
                    ThemeEngine.dp(ctx, 16),
                    ThemeEngine.dp(ctx, 16),
                    ThemeEngine.dp(ctx, 16)
                )
            }
            val textBody = TextView(ctx).apply {
                setTextColor(tokens.textPrimary)
                bindScaledText(12.5f, bold = false)
                setTextIsSelectable(true)
                setLineSpacing(ThemeEngine.dpF(ctx, 4f), 1f)
                setOnClickListener { toggleHud() }
            }
            card.addView(textBody)
            scroll.addView(card)
            container.addView(scroll)
            ThemeEngine.applyTypography(container, config)
            return container
        }

        private fun createBinaryContainer(parent: ViewGroup): LinearLayout {
            val ctx = parent.context
            val container = LinearLayout(ctx).apply {
                orientation = LinearLayout.VERTICAL
                gravity = Gravity.CENTER
                setBackgroundColor(tokens.bg)
                setPadding(
                    ThemeEngine.dp(ctx, 28),
                    ThemeEngine.dp(ctx, 28),
                    ThemeEngine.dp(ctx, 28),
                    ThemeEngine.dp(ctx, 28)
                )
                layoutParams = ViewGroup.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT,
                    ViewGroup.LayoutParams.MATCH_PARENT
                )
                setOnClickListener { toggleHud() }
            }
            val icon = ImageView(ctx).apply {
                setImageResource(R.drawable.ic_file)
                setColorFilter(if (tokens.isExpressive) tokens.onPrimaryContainer else tokens.textPrimary)
                val pad = ThemeEngine.dp(ctx, 20)
                setPadding(pad, pad, pad, pad)
                background = ThemeEngine.pillDrawable(
                    fillColor = if (tokens.isExpressive) tokens.primaryContainer else tokens.surfaceCard,
                    strokeColor = if (tokens.isExpressive) Color.TRANSPARENT else tokens.outline,
                    radiusPx = ThemeEngine.dpF(ctx, if (tokens.isExpressive) 28f else 16f),
                    strokePx = if (tokens.isExpressive) 0 else ThemeEngine.dp(ctx, 1).coerceAtLeast(1)
                )
                layoutParams = LinearLayout.LayoutParams(
                    ThemeEngine.dp(ctx, 84),
                    ThemeEngine.dp(ctx, 84)
                ).apply {
                    bottomMargin = ThemeEngine.dp(ctx, 18)
                }
            }
            val title = TextView(ctx).apply {
                gravity = Gravity.CENTER
                setTextColor(tokens.textPrimary)
                bindScaledText(17f, bold = true)
            }
            val sub = TextView(ctx).apply {
                gravity = Gravity.CENTER
                setTextColor(tokens.textSecondary)
                bindScaledText(13f, bold = false)
                setPadding(0, ThemeEngine.dp(ctx, 6), 0, ThemeEngine.dp(ctx, 22))
            }
            val openBtn = TextView(ctx).apply {
                text = getString(R.string.open_external_btn)
                gravity = Gravity.CENTER
                setTextColor(if (tokens.isExpressive) tokens.onPrimary else tokens.onPrimaryContainer)
                bindScaledText(13.5f, bold = true)
                setPadding(
                    ThemeEngine.dp(ctx, 24),
                    ThemeEngine.dp(ctx, 11),
                    ThemeEngine.dp(ctx, 24),
                    ThemeEngine.dp(ctx, 11)
                )
                background = ThemeEngine.pillDrawable(
                    fillColor = tokens.primary,
                    radiusPx = ThemeEngine.dpF(ctx, if (tokens.isExpressive) 20f else 999f)
                )
                ThemeEngine.attachPressBounce(this)
            }
            container.addView(icon)
            container.addView(title)
            container.addView(sub)
            container.addView(openBtn)
            ThemeEngine.applyTypography(container, config)
            return container
        }

        private fun createMediaContainer(parent: ViewGroup, isAudio: Boolean): FrameLayout {
            val ctx = parent.context
            val container = FrameLayout(ctx).apply {
                layoutParams = ViewGroup.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT,
                    ViewGroup.LayoutParams.MATCH_PARENT
                )
                setBackgroundColor(tokens.bg)
                setOnClickListener { toggleHud() }
            }
            val textureView = TextureView(ctx).apply {
                layoutParams = FrameLayout.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT,
                    ViewGroup.LayoutParams.MATCH_PARENT,
                    Gravity.CENTER
                )
                visibility = if (isAudio) View.GONE else View.VISIBLE
                if (config.monochromeMedia) {
                    setLayerPaint(Paint().apply { colorFilter = ThemeEngine.grayscaleFilter })
                }
            }
            container.addView(textureView)

            val audioCard = LinearLayout(ctx).apply {
                orientation = LinearLayout.VERTICAL
                gravity = Gravity.CENTER
                visibility = if (isAudio) View.VISIBLE else View.GONE
                layoutParams = FrameLayout.LayoutParams(
                    ViewGroup.LayoutParams.WRAP_CONTENT,
                    ViewGroup.LayoutParams.WRAP_CONTENT,
                    Gravity.CENTER
                )
            }
            val audioIcon = ImageView(ctx).apply {
                setImageResource(R.drawable.ic_audio)
                setColorFilter(if (tokens.isExpressive) tokens.onPrimaryContainer else tokens.textPrimary)
                val pad = ThemeEngine.dp(ctx, 26)
                setPadding(pad, pad, pad, pad)
                background = ThemeEngine.pillDrawable(
                    fillColor = if (tokens.isExpressive) tokens.primaryContainer else tokens.surfaceCard,
                    strokeColor = if (tokens.isExpressive) Color.TRANSPARENT else tokens.outline,
                    radiusPx = ThemeEngine.dpF(ctx, if (tokens.isExpressive) 34f else 20f),
                    strokePx = if (tokens.isExpressive) 0 else ThemeEngine.dp(ctx, 1).coerceAtLeast(1)
                )
                layoutParams = LinearLayout.LayoutParams(
                    ThemeEngine.dp(ctx, 108),
                    ThemeEngine.dp(ctx, 108)
                )
            }
            audioCard.addView(audioIcon)
            container.addView(audioCard)

            val centerPlay = ImageView(ctx).apply {
                setImageResource(R.drawable.ic_play)
                setColorFilter(if (tokens.isExpressive) tokens.onPrimaryContainer else tokens.textPrimary)
                val pad = ThemeEngine.dp(ctx, 16)
                setPadding(pad, pad, pad, pad)
                background = ThemeEngine.pillDrawable(
                    fillColor = if (tokens.isExpressive) tokens.primaryContainer else tokens.overlayBadge,
                    strokeColor = if (tokens.isExpressive) Color.TRANSPARENT else tokens.outlineStrong,
                    radiusPx = if (tokens.isExpressive) ThemeEngine.dpF(ctx, 22f) else 999f,
                    strokePx = if (tokens.isExpressive) 0 else ThemeEngine.dp(ctx, 1).coerceAtLeast(1)
                )
                layoutParams = FrameLayout.LayoutParams(
                    ThemeEngine.dp(ctx, 64),
                    ThemeEngine.dp(ctx, 64),
                    Gravity.CENTER
                )
                visibility = View.GONE
            }
            container.addView(centerPlay)

            val controls = LinearLayout(ctx).apply {
                orientation = LinearLayout.VERTICAL
                background = ThemeEngine.pillDrawable(
                    fillColor = tokens.overlayBadge,
                    strokeColor = if (tokens.isExpressive) Color.TRANSPARENT else tokens.outline,
                    radiusPx = ThemeEngine.dpF(ctx, if (tokens.isExpressive) 24f else 14f),
                    strokePx = if (tokens.isExpressive) 0 else ThemeEngine.dp(ctx, 1).coerceAtLeast(1)
                )
                setPadding(
                    ThemeEngine.dp(ctx, 14),
                    ThemeEngine.dp(ctx, 10),
                    ThemeEngine.dp(ctx, 14),
                    ThemeEngine.dp(ctx, 10)
                )
                layoutParams = FrameLayout.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT,
                    ViewGroup.LayoutParams.WRAP_CONTENT,
                    Gravity.BOTTOM
                ).apply {
                    val m = ThemeEngine.dp(ctx, 12)
                    val bottom = systemBottomInsetPx + if (pickPreviewMode) ThemeEngine.dp(ctx, 84) else ThemeEngine.dp(ctx, 14)
                    setMargins(m, m, m, bottom)
                }
            }

            val seekRow = LinearLayout(ctx).apply {
                orientation = LinearLayout.HORIZONTAL
                gravity = Gravity.CENTER_VERTICAL
            }
            val currentTime = TextView(ctx).apply {
                text = "0:00"
                setTextColor(tokens.textPrimary)
                bindScaledText(11.5f, bold = false)
            }
            val seekBar = SeekBar(ctx).apply {
                layoutParams = LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f).apply {
                    marginStart = ThemeEngine.dp(ctx, 8)
                    marginEnd = ThemeEngine.dp(ctx, 8)
                }
                progressDrawable.setTint(tokens.primary)
                thumb.setTint(tokens.primary)
            }
            val totalTime = TextView(ctx).apply {
                text = "0:00"
                setTextColor(tokens.textSecondary)
                bindScaledText(11.5f, bold = false)
            }
            seekRow.addView(currentTime)
            seekRow.addView(seekBar)
            seekRow.addView(totalTime)
            controls.addView(seekRow)

            val btnRow = LinearLayout(ctx).apply {
                orientation = LinearLayout.HORIZONTAL
                gravity = Gravity.CENTER_VERTICAL
                setPadding(0, ThemeEngine.dp(ctx, 6), 0, 0)
            }
            val playPauseBtn = iconButton(R.drawable.ic_pause) {}
            if (tokens.isExpressive) {
                playPauseBtn.setColorFilter(tokens.onPrimaryContainer)
                playPauseBtn.background = ThemeEngine.pillDrawable(
                    fillColor = tokens.primaryContainer,
                    radiusPx = ThemeEngine.dpF(ctx, 14f)
                )
            }
            val muteBtn = iconButton(if (isMuted) R.drawable.ic_volume_off else R.drawable.ic_volume_on) {}
            val speedBtn = TextView(ctx).apply {
                text = "1x"
                setTextColor(tokens.textPrimary)
                bindScaledText(11.5f, bold = true)
                setPadding(
                    ThemeEngine.dp(ctx, 12),
                    ThemeEngine.dp(ctx, 7),
                    ThemeEngine.dp(ctx, 12),
                    ThemeEngine.dp(ctx, 7)
                )
                background = ThemeEngine.pillDrawable(
                    fillColor = tokens.surfaceCard,
                    strokeColor = if (tokens.isExpressive) Color.TRANSPARENT else tokens.outline,
                    radiusPx = 999f,
                    strokePx = if (tokens.isExpressive) 0 else ThemeEngine.dp(ctx, 1).coerceAtLeast(1)
                )
                ThemeEngine.attachPressBounce(this)
            }
            val loopBtn = TextView(ctx).apply {
                text = getString(if (isLooping) R.string.loop_on else R.string.loop_off)
                bindScaledText(11.5f, bold = true)
                setPadding(
                    ThemeEngine.dp(ctx, 12),
                    ThemeEngine.dp(ctx, 7),
                    ThemeEngine.dp(ctx, 12),
                    ThemeEngine.dp(ctx, 7)
                )
                ThemeEngine.attachPressBounce(this)
            }
            val spacer = View(ctx).apply {
                layoutParams = LinearLayout.LayoutParams(0, 1, 1f)
            }
            btnRow.addView(playPauseBtn)
            btnRow.addView(gapView(8))
            btnRow.addView(muteBtn)
            btnRow.addView(spacer)
            btnRow.addView(speedBtn)
            btnRow.addView(gapView(6))
            btnRow.addView(loopBtn)
            controls.addView(btnRow)

            container.addView(controls)
            ThemeEngine.applyTypography(container, config)
            return container
        }

        inner class PhotoPageHolder(private val container: FrameLayout) :
            RecyclerView.ViewHolder(container) {
            private val imageView = container.getChildAt(0) as ZoomableImageView
            private val progress = container.getChildAt(1) as ProgressBar
            private var boundUri: Uri? = null

            fun bind(item: MediaItem) {
                boundUri = item.uri
                progress.visibility = View.VISIBLE
                imageView.setImageBitmap(null)
                val targetUri = item.uri
                decodeExecutor.submit {
                    val bmp: Bitmap? = ThumbnailLoader.loadFullBitmap(applicationContext, targetUri, 2048)
                    mainHandler.post {
                        if (boundUri == targetUri) {
                            progress.visibility = View.GONE
                            if (bmp != null) {
                                imageView.alpha = 0f
                                imageView.setImageBitmap(bmp)
                                imageView.animate().alpha(1f).setDuration(180L).start()
                            }
                        }
                    }
                }
            }

            fun clear() {
                boundUri = null
                imageView.setImageBitmap(null)
            }
        }

        inner class PdfPageHolder(private val container: FrameLayout) :
            RecyclerView.ViewHolder(container) {
            private val zoomView = container.getChildAt(0) as ZoomableImageView
            private val progress = container.getChildAt(1) as ProgressBar
            private val pageBar = container.getChildAt(2) as LinearLayout
            private val prevBtn = pageBar.getChildAt(0) as TextView
            private val pageLabel = pageBar.getChildAt(1) as TextView
            private val nextBtn = pageBar.getChildAt(2) as TextView

            private var boundUri: Uri? = null
            private var currentPage = 0
            private var pageCount = 1

            fun bind(item: MediaItem) {
                boundUri = item.uri
                currentPage = 0
                pageCount = 1
                prevBtn.setOnClickListener {
                    if (currentPage > 0) {
                        currentPage--
                        renderCurrentPage()
                    }
                }
                nextBtn.setOnClickListener {
                    if (currentPage < pageCount - 1) {
                        currentPage++
                        renderCurrentPage()
                    }
                }
                decodeExecutor.submit {
                    val count = ThumbnailLoader.getPdfPageCount(applicationContext, item.uri).coerceAtLeast(1)
                    mainHandler.post {
                        if (boundUri == item.uri) {
                            pageCount = count
                            renderCurrentPage()
                        }
                    }
                }
            }

            private fun renderCurrentPage() {
                val targetUri = boundUri ?: return
                progress.visibility = View.VISIBLE
                pageLabel.text = getString(R.string.pdf_page_label, currentPage + 1, pageCount)
                val targetPage = currentPage
                decodeExecutor.submit {
                    val bmp = ThumbnailLoader.renderPdfPage(applicationContext, targetUri, targetPage, 1440)
                    mainHandler.post {
                        if (boundUri == targetUri && currentPage == targetPage) {
                            progress.visibility = View.GONE
                            if (bmp != null) {
                                zoomView.setImageBitmap(bmp)
                            }
                        }
                    }
                }
            }

            fun clear() {
                boundUri = null
                zoomView.setImageBitmap(null)
            }
        }

        inner class TextPageHolder(private val container: FrameLayout) :
            RecyclerView.ViewHolder(container) {
            private val scroll = container.getChildAt(0) as ScrollView
            private val card = scroll.getChildAt(0) as LinearLayout
            private val body = card.getChildAt(0) as TextView
            private var boundUri: Uri? = null

            fun bind(item: MediaItem) {
                boundUri = item.uri
                body.text = "..."
                val targetUri = item.uri
                decodeExecutor.submit {
                    val content = MediaRepository.readTextPreview(applicationContext, targetUri)
                    mainHandler.post {
                        if (boundUri == targetUri) {
                            body.text = content.ifEmpty { getString(R.string.file_no_preview) }
                        }
                    }
                }
            }
        }

        inner class BinaryFileHolder(private val container: LinearLayout) :
            RecyclerView.ViewHolder(container) {
            private val title = container.getChildAt(1) as TextView
            private val sub = container.getChildAt(2) as TextView
            private val openBtn = container.getChildAt(3) as TextView

            fun bind(item: MediaItem) {
                title.text = item.displayName
                sub.text = "${item.shortExtension()} · ${item.formatSize()} · ${item.mimeType}"
                openBtn.setOnClickListener { openInExternalApp(item) }
            }
        }

        inner class MediaPlayerHolder(
            private val container: FrameLayout,
            private val isAudio: Boolean
        ) : RecyclerView.ViewHolder(container), TextureView.SurfaceTextureListener {

            private val textureView = container.getChildAt(0) as TextureView
            private val centerPlay = container.getChildAt(2) as ImageView
            private val controls = container.getChildAt(3) as LinearLayout
            private val seekRow = controls.getChildAt(0) as LinearLayout
            private val currentTimeText = seekRow.getChildAt(0) as TextView
            private val seekBar = seekRow.getChildAt(1) as SeekBar
            private val totalTimeText = seekRow.getChildAt(2) as TextView
            private val btnRow = controls.getChildAt(1) as LinearLayout
            private val playPauseBtn = btnRow.getChildAt(0) as ImageView
            private val muteBtn = btnRow.getChildAt(2) as ImageView
            private val speedBtn = btnRow.getChildAt(4) as TextView
            private val loopBtn = btnRow.getChildAt(6) as TextView

            private var mediaPlayer: MediaPlayer? = null
            private var surface: Surface? = null
            private var boundItem: MediaItem? = null
            private var isPrepared = false
            private var shouldAutoPlay = false
            private var videoW = 0
            private var videoH = 0

            private val progressTicker = object : Runnable {
                override fun run() {
                    val mp = mediaPlayer
                    if (mp != null && isPrepared && mp.isPlaying) {
                        val pos = mp.currentPosition
                        seekBar.progress = pos
                        currentTimeText.text = formatMs(pos)
                        mainHandler.postDelayed(this, 200L)
                    }
                }
            }

            init {
                if (!isAudio) {
                    textureView.surfaceTextureListener = this
                    container.addOnLayoutChangeListener { _, _, _, _, _, _, _, _, _ ->
                        adjustVideoAspect()
                    }
                }
                val togglePlay = {
                    val mp = mediaPlayer
                    if (mp != null && isPrepared) {
                        if (mp.isPlaying) {
                            mp.pause()
                        } else {
                            mp.start()
                            mainHandler.post(progressTicker)
                        }
                        syncPlayButtonState()
                    }
                }
                centerPlay.setOnClickListener { togglePlay() }
                playPauseBtn.setOnClickListener { togglePlay() }
                muteBtn.setOnClickListener {
                    isMuted = !isMuted
                    applyVolume()
                    syncMuteButtonState()
                }
                speedBtn.setOnClickListener {
                    playbackSpeed = when (playbackSpeed) {
                        1.0f -> 1.5f
                        1.5f -> 2.0f
                        2.0f -> 0.5f
                        else -> 1.0f
                    }
                    applyPlaybackSpeed()
                    syncSpeedButtonState()
                }
                loopBtn.setOnClickListener {
                    isLooping = !isLooping
                    mediaPlayer?.isLooping = isLooping
                    syncLoopButtonState()
                }
                seekBar.setOnSeekBarChangeListener(object : SeekBar.OnSeekBarChangeListener {
                    override fun onProgressChanged(sb: SeekBar?, progress: Int, fromUser: Boolean) {
                        if (fromUser) {
                            currentTimeText.text = formatMs(progress)
                        }
                    }

                    override fun onStartTrackingTouch(sb: SeekBar?) {}
                    override fun onStopTrackingTouch(sb: SeekBar?) {
                        val mp = mediaPlayer
                        if (mp != null && isPrepared && sb != null) {
                            mp.seekTo(sb.progress)
                        }
                    }
                })
            }

            fun bind(item: MediaItem, active: Boolean) {
                releasePlayer()
                boundItem = item
                shouldAutoPlay = active
                videoW = item.width
                videoH = item.height
                totalTimeText.text = formatMs(item.durationMs.toInt())
                currentTimeText.text = "0:00"
                setControlsVisible(hudVisible)
                updateBottomInset(systemBottomInsetPx)
                syncMuteButtonState()
                syncSpeedButtonState()
                syncLoopButtonState()
                syncPlayButtonState()

                if (isAudio) {
                    preparePlayer(null)
                } else if (textureView.isAvailable && textureView.surfaceTexture != null) {
                    preparePlayer(textureView.surfaceTexture)
                }
            }

            fun onSelected() {
                shouldAutoPlay = true
                val mp = mediaPlayer
                if (mp != null && isPrepared && !mp.isPlaying) {
                    mp.start()
                    mainHandler.post(progressTicker)
                    syncPlayButtonState()
                }
            }

            fun onDeselected() {
                shouldAutoPlay = false
                pausePlayback()
            }

            fun pausePlayback() {
                mainHandler.removeCallbacks(progressTicker)
                val mp = mediaPlayer
                if (mp != null && isPrepared && mp.isPlaying) {
                    mp.pause()
                }
                syncPlayButtonState()
            }

            fun setControlsVisible(visible: Boolean) {
                ThemeEngine.animateFadeVisibility(controls, visible)
            }

            fun updateBottomInset(insetPx: Int) {
                val lp = controls.layoutParams as FrameLayout.LayoutParams
                val m = ThemeEngine.dp(this@ViewerActivity, 12)
                val targetBottom = insetPx + if (pickPreviewMode) {
                    ThemeEngine.dp(this@ViewerActivity, 84)
                } else {
                    ThemeEngine.dp(this@ViewerActivity, 14)
                }
                if (lp.bottomMargin != targetBottom) {
                    lp.setMargins(m, m, m, targetBottom)
                    controls.layoutParams = lp
                }
            }

            fun releasePlayer() {
                mainHandler.removeCallbacks(progressTicker)
                isPrepared = false
                runCatching { mediaPlayer?.stop() }
                runCatching { mediaPlayer?.release() }
                mediaPlayer = null
                runCatching { surface?.release() }
                surface = null
            }

            override fun onSurfaceTextureAvailable(st: SurfaceTexture, width: Int, height: Int) {
                preparePlayer(st)
            }

            override fun onSurfaceTextureSizeChanged(st: SurfaceTexture, width: Int, height: Int) {
                adjustVideoAspect()
            }

            override fun onSurfaceTextureDestroyed(st: SurfaceTexture): Boolean {
                releasePlayer()
                return true
            }

            override fun onSurfaceTextureUpdated(st: SurfaceTexture) {}

            private fun preparePlayer(st: SurfaceTexture?) {
                val item = boundItem ?: return
                releasePlayer()
                val s = st?.let { Surface(it) }
                surface = s
                val mp = MediaPlayer()
                mediaPlayer = mp
                isPrepared = false
                runCatching {
                    mp.setDataSource(this@ViewerActivity, item.uri)
                    if (s != null) {
                        mp.setSurface(s)
                    }
                    mp.isLooping = isLooping
                    mp.setOnVideoSizeChangedListener { _, w, h ->
                        if (w > 0 && h > 0) {
                            videoW = w
                            videoH = h
                            adjustVideoAspect()
                        }
                    }
                    mp.setOnPreparedListener { player ->
                        isPrepared = true
                        val dur = player.duration.coerceAtLeast(0)
                        seekBar.max = dur
                        totalTimeText.text = formatMs(dur)
                        applyVolume()
                        if (!isAudio) adjustVideoAspect()
                        if (shouldAutoPlay) {
                            player.start()
                            applyPlaybackSpeed()
                            mainHandler.post(progressTicker)
                        } else {
                            player.seekTo(1)
                        }
                        syncPlayButtonState()
                    }
                    mp.setOnCompletionListener {
                        if (!isLooping) {
                            mainHandler.removeCallbacks(progressTicker)
                            seekBar.progress = 0
                            currentTimeText.text = "0:00"
                            syncPlayButtonState()
                        }
                    }
                    mp.prepareAsync()
                }
            }

            private fun adjustVideoAspect() {
                if (isAudio) return
                val cw = container.width
                val ch = container.height
                if (cw <= 0 || ch <= 0 || videoW <= 0 || videoH <= 0) return
                val videoRatio = videoW.toFloat() / videoH.toFloat()
                val viewRatio = cw.toFloat() / ch.toFloat()
                val targetW: Int
                val targetH: Int
                if (videoRatio > viewRatio) {
                    targetW = cw
                    targetH = (cw / videoRatio).toInt().coerceAtLeast(1)
                } else {
                    targetH = ch
                    targetW = (ch * videoRatio).toInt().coerceAtLeast(1)
                }
                val lp = textureView.layoutParams as FrameLayout.LayoutParams
                if (lp.width != targetW || lp.height != targetH) {
                    lp.width = targetW
                    lp.height = targetH
                    lp.gravity = Gravity.CENTER
                    textureView.layoutParams = lp
                }
            }

            private fun applyVolume() {
                val vol = if (isMuted) 0f else 1f
                mediaPlayer?.setVolume(vol, vol)
            }

            private fun applyPlaybackSpeed() {
                val mp = mediaPlayer ?: return
                if (!isPrepared) return
                runCatching {
                    val wasPlaying = mp.isPlaying
                    mp.playbackParams = mp.playbackParams.setSpeed(playbackSpeed)
                    if (!wasPlaying && mp.isPlaying) {
                        mp.pause()
                    }
                }
            }

            private fun syncPlayButtonState() {
                val playing = isPrepared && mediaPlayer?.isPlaying == true
                playPauseBtn.setImageResource(if (playing) R.drawable.ic_pause else R.drawable.ic_play)
                centerPlay.visibility = if (playing || isAudio) View.GONE else View.VISIBLE
            }

            private fun syncMuteButtonState() {
                muteBtn.setImageResource(if (isMuted) R.drawable.ic_volume_off else R.drawable.ic_volume_on)
            }

            private fun syncSpeedButtonState() {
                speedBtn.text = if (playbackSpeed == 1.0f) {
                    "1x"
                } else if (playbackSpeed == 2.0f) {
                    "2x"
                } else {
                    "${playbackSpeed}x"
                }
            }

            private fun syncLoopButtonState() {
                loopBtn.text = getString(if (isLooping) R.string.loop_on else R.string.loop_off)
                if (tokens.isExpressive) {
                    loopBtn.setTextColor(if (isLooping) tokens.onPrimaryContainer else tokens.textPrimary)
                    loopBtn.background = ThemeEngine.pillDrawable(
                        fillColor = if (isLooping) tokens.primaryContainer else tokens.surfaceCard,
                        radiusPx = 999f
                    )
                } else {
                    loopBtn.setTextColor(if (isLooping) tokens.onPrimary else tokens.textPrimary)
                    loopBtn.background = ThemeEngine.pillDrawable(
                        fillColor = if (isLooping) tokens.primary else tokens.surfaceCard,
                        strokeColor = if (isLooping) tokens.primary else tokens.outline,
                        radiusPx = 999f,
                        strokePx = ThemeEngine.dp(this@ViewerActivity, 1).coerceAtLeast(1)
                    )
                }
            }

            private fun formatMs(ms: Int): String {
                val totalSec = (ms / 1000).coerceAtLeast(0)
                val mins = totalSec / 60
                val secs = totalSec % 60
                return String.format(Locale.US, "%d:%02d", mins, secs)
            }
        }
    }
}
