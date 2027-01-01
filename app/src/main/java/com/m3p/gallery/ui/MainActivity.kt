package com.m3p.gallery.ui

import android.Manifest
import android.app.Activity
import android.app.Dialog
import android.content.ClipData
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.content.res.Configuration
import android.database.ContentObserver
import android.graphics.Color
import android.graphics.Rect
import android.graphics.drawable.ColorDrawable
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.os.Environment
import android.os.Handler
import android.os.Looper
import android.provider.MediaStore
import android.provider.Settings
import android.text.Editable
import android.text.TextWatcher
import android.transition.TransitionManager
import android.view.Gravity
import android.view.View
import android.view.ViewGroup
import android.view.Window
import android.widget.EditText
import android.widget.FrameLayout
import android.widget.HorizontalScrollView
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView
import androidx.core.content.ContextCompat
import androidx.core.view.ViewCompat
import androidx.core.view.WindowInsetsCompat
import androidx.recyclerview.widget.RecyclerView
import androidx.recyclerview.widget.StaggeredGridLayoutManager
import androidx.swiperefreshlayout.widget.SwipeRefreshLayout
import com.m3p.gallery.R
import com.m3p.gallery.data.MediaRepository
import com.m3p.gallery.data.MediaSessionStore
import com.m3p.gallery.model.MediaFilter
import com.m3p.gallery.model.MediaItem
import com.m3p.gallery.model.SortOrder
import com.m3p.gallery.prefs.AppConfig
import com.m3p.gallery.prefs.FavoritesStore
import com.m3p.gallery.prefs.SafFolderStore
import com.m3p.gallery.ui.ThemeEngine.bindScaledText
import java.util.concurrent.Executors

class MainActivity : Activity() {

    companion object {
        private const val REQ_PERMISSIONS = 1001
        private const val REQ_VIEWER_PICK = 1002
        private const val REQ_BATCH_DELETE = 1003
        private const val REQ_SAF_TREE = 1004
    }

    private lateinit var config: AppConfig
    private lateinit var tokens: ThemeTokens
    private var allItems: List<MediaItem> = emptyList()
    private var displayedItems: List<MediaItem> = emptyList()
    private var favoriteUris: Set<String> = emptySet()
    private var activeFilter: MediaFilter = MediaFilter.ALL
    private var forcedFilter: MediaFilter? = null
    private var selectedBucket: String? = null
    private var searchQuery: String = ""

    private var isPickerMode: Boolean = false
    private var allowMultiple: Boolean = false
    private var isGalleryMultiSelect: Boolean = false
    private val selectedUris = mutableListOf<Uri>()

    private lateinit var rootLayout: FrameLayout
    private lateinit var mainColumn: LinearLayout
    private lateinit var headerTitle: TextView
    private lateinit var headerSubtitle: TextView
    private lateinit var pickerCloseBtn: ImageView
    private lateinit var searchToggleBtn: ImageView
    private var selectBtn: ImageView? = null
    private lateinit var customizeBtn: ImageView
    private lateinit var searchBarContainer: LinearLayout
    private lateinit var searchInput: EditText
    private lateinit var filterAllPill: TextView
    private lateinit var filterPhotosPill: TextView
    private lateinit var filterVideosPill: TextView
    private lateinit var filterFilesPill: TextView
    private lateinit var filterFavPill: TextView
    private lateinit var sortPill: TextView
    private lateinit var folderPill: TextView
    private lateinit var addSafFolderRow: LinearLayout
    private lateinit var allFilesBtn: TextView
    private var lastAllFilesGranted: Boolean = false
    private lateinit var partialBanner: LinearLayout
    private lateinit var swipeRefresh: SwipeRefreshLayout
    private lateinit var recyclerView: RecyclerView
    private lateinit var emptyStateLayout: LinearLayout
    private lateinit var permissionLayout: LinearLayout
    private lateinit var floatingDock: LinearLayout
    private lateinit var pickerConfirmBar: LinearLayout
    private lateinit var pickerConfirmBtn: TextView
    private lateinit var gallerySelectionBar: LinearLayout

    private lateinit var gridLayoutManager: StaggeredGridLayoutManager
    private lateinit var adapter: GalleryAdapter
    private var spacingDecoration: SpacingDecoration? = null

    private val loadExecutor = Executors.newSingleThreadExecutor()
    private val mainHandler = Handler(Looper.getMainLooper())
    private var mediaObserver: ContentObserver? = null

    override fun attachBaseContext(newBase: Context) {
        val loaded = AppConfig.load(newBase)
        super.attachBaseContext(ThemeEngine.wrapLocale(newBase, loaded.appLocale))
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        config = AppConfig.load(this)
        lastAllFilesGranted = Build.VERSION.SDK_INT < Build.VERSION_CODES.R || Environment.isExternalStorageManager()
        resolveIntentMode(intent)

        if (!isPickerMode && !config.onboardingDone) {
            startActivity(Intent(this, OnboardingActivity::class.java))
            finish()
            return
        }

        tokens = ThemeEngine.tokens(this, config)
        ThemeEngine.applyEdgeToEdge(this, tokens)
        favoriteUris = FavoritesStore.loadAll(this)

        buildRootUi()
        registerMediaObserver()
        checkAndLoadMedia()
    }

    override fun onResume() {
        super.onResume()
        val nowAllFiles = Build.VERSION.SDK_INT < Build.VERSION_CODES.R || Environment.isExternalStorageManager()
        if (nowAllFiles != lastAllFilesGranted) {
            lastAllFilesGranted = nowAllFiles
            syncHeaderAndFilters()
            loadMediaAsync()
        }
        val freshFavs = FavoritesStore.loadAll(this)
        if (freshFavs != favoriteUris) {
            favoriteUris = freshFavs
            applyFiltersAndRefreshGrid()
        }
        if (hasFullOrPartialPermission().first && allItems.size != MediaSessionStore.items.size && searchQuery.isEmpty() && selectedBucket == null && activeFilter == MediaFilter.ALL) {
            loadMediaAsync()
        }
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        selectedUris.clear()
        isGalleryMultiSelect = false
        resolveIntentMode(intent)
        syncHeaderAndFilters()
        checkAndLoadMedia()
    }

    override fun onConfigurationChanged(newConfig: Configuration) {
        super.onConfigurationChanged(newConfig)
        recyclerView.post { applyFiltersAndRefreshGrid() }
    }

    override fun onDestroy() {
        super.onDestroy()
        mediaObserver?.let { contentResolver.unregisterContentObserver(it) }
        loadExecutor.shutdownNow()
    }

    @Suppress("DEPRECATION")
    @Deprecated("Deprecated in Java")
    override fun onBackPressed() {
        if (isGalleryMultiSelect) {
            exitGalleryMultiSelect()
            return
        }
        if (searchBarContainer.visibility == View.VISIBLE) {
            searchInput.setText("")
            TransitionManager.beginDelayedTransition(mainColumn)
            searchBarContainer.visibility = View.GONE
            return
        }
        super.onBackPressed()
    }

    private fun resolveIntentMode(targetIntent: Intent?) {
        val action = targetIntent?.action
        isPickerMode = action == Intent.ACTION_GET_CONTENT || action == Intent.ACTION_PICK
        allowMultiple = isPickerMode && targetIntent?.getBooleanExtra(Intent.EXTRA_ALLOW_MULTIPLE, false) == true

        forcedFilter = null
        if (isPickerMode) {
            val extraMimes = targetIntent?.getStringArrayExtra(Intent.EXTRA_MIME_TYPES)
            val mimes = when {
                extraMimes != null && extraMimes.isNotEmpty() -> extraMimes.toList()
                !targetIntent?.type.isNullOrBlank() -> listOf(targetIntent!!.type!!)
                else -> emptyList()
            }
            val wantsImages = mimes.any { it.startsWith("image/") || it == "*/*" }
            val wantsVideos = mimes.any { it.startsWith("video/") || it == "*/*" }
            val wantsFiles = mimes.any { it == "*/*" || (!it.startsWith("image/") && !it.startsWith("video/")) }
            if (wantsImages && !wantsVideos && !wantsFiles) {
                forcedFilter = MediaFilter.PHOTOS
                activeFilter = MediaFilter.PHOTOS
            } else if (wantsVideos && !wantsImages && !wantsFiles) {
                forcedFilter = MediaFilter.VIDEOS
                activeFilter = MediaFilter.VIDEOS
            } else if (wantsFiles && !wantsImages && !wantsVideos) {
                forcedFilter = MediaFilter.FILES
                activeFilter = MediaFilter.FILES
            } else {
                activeFilter = MediaFilter.ALL
            }
        }
    }

    private fun buildRootUi() {
        tokens = ThemeEngine.tokens(this, config)
        ThemeEngine.applyEdgeToEdge(this, tokens)

        rootLayout = FrameLayout(this).apply {
            setBackgroundColor(tokens.bg)
            layoutParams = ViewGroup.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.MATCH_PARENT
            )
        }

        mainColumn = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            layoutParams = FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.MATCH_PARENT
            )
        }

        if (tokens.isExpressive) {
            buildExpressiveTop()
        } else {
            buildAmoledTop()
        }

        searchBarContainer = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            visibility = View.GONE
            background = ThemeEngine.pillDrawable(
                fillColor = tokens.surfaceLow,
                strokeColor = if (tokens.isExpressive) Color.TRANSPARENT else tokens.outline,
                radiusPx = ThemeEngine.dpF(this@MainActivity, if (tokens.isExpressive) 20f else 12f),
                strokePx = if (tokens.isExpressive) 0 else ThemeEngine.dp(this@MainActivity, 1).coerceAtLeast(1)
            )
            setPadding(
                ThemeEngine.dp(this@MainActivity, 14),
                ThemeEngine.dp(this@MainActivity, 5),
                ThemeEngine.dp(this@MainActivity, 8),
                ThemeEngine.dp(this@MainActivity, 5)
            )
            layoutParams = LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.WRAP_CONTENT
            ).apply {
                val m = ThemeEngine.dp(this@MainActivity, 14)
                setMargins(m, 0, m, ThemeEngine.dp(this@MainActivity, 8))
            }
        }
        searchInput = EditText(this).apply {
            hint = getString(R.string.search_hint)
            setText(searchQuery)
            setHintTextColor(tokens.textMuted)
            setTextColor(tokens.textPrimary)
            background = null
            isSingleLine = true
            bindScaledText(13.5f, bold = false)
            layoutParams = LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f)
            addTextChangedListener(object : TextWatcher {
                override fun beforeTextChanged(s: CharSequence?, start: Int, count: Int, after: Int) {}
                override fun onTextChanged(s: CharSequence?, start: Int, before: Int, count: Int) {
                    searchQuery = s?.toString()?.trim() ?: ""
                    applyFiltersAndRefreshGrid()
                }
                override fun afterTextChanged(s: Editable?) {}
            })
        }
        val clearSearchBtn = ImageView(this).apply {
            setImageResource(R.drawable.ic_close)
            setColorFilter(tokens.textSecondary)
            val pad = ThemeEngine.dp(this@MainActivity, 6)
            setPadding(pad, pad, pad, pad)
            layoutParams = LinearLayout.LayoutParams(
                ThemeEngine.dp(this@MainActivity, 32),
                ThemeEngine.dp(this@MainActivity, 32)
            )
            setOnClickListener {
                searchInput.setText("")
                TransitionManager.beginDelayedTransition(mainColumn)
                searchBarContainer.visibility = View.GONE
            }
        }
        searchBarContainer.addView(searchInput)
        searchBarContainer.addView(clearSearchBtn)
        mainColumn.addView(searchBarContainer)

        buildFilterStrip()

        addSafFolderRow = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            visibility = View.GONE
            setPadding(
                ThemeEngine.dp(this@MainActivity, 14),
                0,
                ThemeEngine.dp(this@MainActivity, 14),
                ThemeEngine.dp(this@MainActivity, 8)
            )
        }
        val addSafBtn = TextView(this).apply {
            text = getString(R.string.add_folder_btn)
            setTextColor(if (tokens.isExpressive) tokens.onTertiaryContainer else tokens.textPrimary)
            bindScaledText(12f, bold = true)
            setPadding(
                ThemeEngine.dp(this@MainActivity, 14),
                ThemeEngine.dp(this@MainActivity, 7),
                ThemeEngine.dp(this@MainActivity, 14),
                ThemeEngine.dp(this@MainActivity, 7)
            )
            background = ThemeEngine.pillDrawable(
                fillColor = if (tokens.isExpressive) tokens.tertiaryContainer else tokens.surfaceLow,
                strokeColor = if (tokens.isExpressive) Color.TRANSPARENT else tokens.outline,
                radiusPx = 999f,
                strokePx = if (tokens.isExpressive) 0 else ThemeEngine.dp(this@MainActivity, 1).coerceAtLeast(1)
            )
            ThemeEngine.attachPressBounce(this)
            setOnClickListener { openSafFolderPicker() }
        }
        addSafFolderRow.addView(addSafBtn)
        allFilesBtn = TextView(this).apply {
            text = getString(R.string.all_files_btn)
            setTextColor(if (tokens.isExpressive) tokens.onSecondaryContainer else tokens.textPrimary)
            bindScaledText(12f, bold = true)
            setPadding(
                ThemeEngine.dp(this@MainActivity, 14),
                ThemeEngine.dp(this@MainActivity, 7),
                ThemeEngine.dp(this@MainActivity, 14),
                ThemeEngine.dp(this@MainActivity, 7)
            )
            background = ThemeEngine.pillDrawable(
                fillColor = if (tokens.isExpressive) tokens.secondaryContainer else tokens.surfaceLow,
                strokeColor = if (tokens.isExpressive) Color.TRANSPARENT else tokens.outline,
                radiusPx = 999f,
                strokePx = if (tokens.isExpressive) 0 else ThemeEngine.dp(this@MainActivity, 1).coerceAtLeast(1)
            )
            layoutParams = LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT,
                ViewGroup.LayoutParams.WRAP_CONTENT
            ).apply {
                marginStart = ThemeEngine.dp(this@MainActivity, 8)
            }
            ThemeEngine.attachPressBounce(this)
            setOnClickListener { openAllFilesPermission() }
        }
        addSafFolderRow.addView(allFilesBtn)
        mainColumn.addView(addSafFolderRow)

        partialBanner = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            visibility = View.GONE
            background = ThemeEngine.pillDrawable(
                fillColor = tokens.surfaceLow,
                strokeColor = if (tokens.isExpressive) Color.TRANSPARENT else tokens.outline,
                radiusPx = ThemeEngine.dpF(this@MainActivity, if (tokens.isExpressive) 16f else 10f),
                strokePx = if (tokens.isExpressive) 0 else ThemeEngine.dp(this@MainActivity, 1).coerceAtLeast(1)
            )
            setPadding(
                ThemeEngine.dp(this@MainActivity, 12),
                ThemeEngine.dp(this@MainActivity, 8),
                ThemeEngine.dp(this@MainActivity, 12),
                ThemeEngine.dp(this@MainActivity, 8)
            )
            layoutParams = LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.WRAP_CONTENT
            ).apply {
                val m = ThemeEngine.dp(this@MainActivity, 14)
                setMargins(m, 0, m, ThemeEngine.dp(this@MainActivity, 8))
            }
        }
        val partialLabel = TextView(this).apply {
            text = getString(R.string.partial_access_banner)
            setTextColor(tokens.textSecondary)
            bindScaledText(12f, bold = false)
            layoutParams = LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f)
        }
        val partialBtn = TextView(this).apply {
            text = getString(R.string.partial_access_action)
            setTextColor(if (tokens.isExpressive) tokens.onPrimaryContainer else tokens.onPrimary)
            bindScaledText(11.5f, bold = true)
            setPadding(
                ThemeEngine.dp(this@MainActivity, 10),
                ThemeEngine.dp(this@MainActivity, 5),
                ThemeEngine.dp(this@MainActivity, 10),
                ThemeEngine.dp(this@MainActivity, 5)
            )
            background = ThemeEngine.pillDrawable(tokens.primaryContainer, radiusPx = 999f)
            setOnClickListener { requestMediaPermissions() }
        }
        partialBanner.addView(partialLabel)
        partialBanner.addView(partialBtn)
        mainColumn.addView(partialBanner)

        val contentStack = FrameLayout(this).apply {
            layoutParams = LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                0,
                1f
            )
        }

        gridLayoutManager = StaggeredGridLayoutManager(config.columns, StaggeredGridLayoutManager.VERTICAL).apply {
            gapStrategy = StaggeredGridLayoutManager.GAP_HANDLING_NONE
        }
        adapter = GalleryAdapter(
            context = this,
            onItemClick = { item, pos -> handleCardClick(item, pos) },
            onItemLongClick = { item, pos -> handleCardLongClick(item, pos) }
        )
        recyclerView = RecyclerView(this).apply {
            layoutManager = gridLayoutManager
            adapter = this@MainActivity.adapter
            clipToPadding = false
            itemAnimator = null
            setHasFixedSize(false)
            layoutParams = ViewGroup.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.MATCH_PARENT
            )
        }
        swipeRefresh = SwipeRefreshLayout(this).apply {
            setColorSchemeColors(tokens.primary)
            setProgressBackgroundColorSchemeColor(tokens.surfaceHigh)
            setOnRefreshListener { loadMediaAsync() }
            layoutParams = FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.MATCH_PARENT
            )
            addView(recyclerView)
        }
        contentStack.addView(swipeRefresh)

        emptyStateLayout = buildMessageOverlay(
            titleText = getString(R.string.empty_title),
            subtitleText = getString(R.string.empty_subtitle),
            buttonText = null,
            onButtonClick = null
        )
        permissionLayout = buildMessageOverlay(
            titleText = getString(R.string.permission_title),
            subtitleText = getString(R.string.permission_desc),
            buttonText = getString(R.string.permission_button),
            onButtonClick = { requestMediaPermissions() }
        )
        contentStack.addView(emptyStateLayout)
        contentStack.addView(permissionLayout)
        mainColumn.addView(contentStack)

        pickerConfirmBar = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER
            visibility = View.GONE
            setBackgroundColor(tokens.surfaceLow)
            setPadding(
                ThemeEngine.dp(this@MainActivity, 16),
                ThemeEngine.dp(this@MainActivity, 10),
                ThemeEngine.dp(this@MainActivity, 16),
                ThemeEngine.dp(this@MainActivity, 12)
            )
        }
        pickerConfirmBtn = TextView(this).apply {
            gravity = Gravity.CENTER
            setTextColor(if (tokens.isExpressive) tokens.onPrimary else tokens.onPrimaryContainer)
            bindScaledText(14f, bold = true)
            setPadding(0, ThemeEngine.dp(this@MainActivity, 12), 0, ThemeEngine.dp(this@MainActivity, 12))
            background = ThemeEngine.pillDrawable(
                fillColor = tokens.primary,
                radiusPx = ThemeEngine.dpF(this@MainActivity, if (tokens.isExpressive) 20f else 12f)
            )
            layoutParams = LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.WRAP_CONTENT
            )
            ThemeEngine.attachPressBounce(this)
            setOnClickListener { finishWithMultipleSelection() }
        }
        pickerConfirmBar.addView(pickerConfirmBtn)
        mainColumn.addView(pickerConfirmBar)

        gallerySelectionBar = buildGallerySelectionBar()
        mainColumn.addView(gallerySelectionBar)

        rootLayout.addView(mainColumn)

        floatingDock = buildExpressiveFloatingDock()
        rootLayout.addView(floatingDock)

        ViewCompat.setOnApplyWindowInsetsListener(rootLayout) { _, insets ->
            val bars = insets.getInsets(
                WindowInsetsCompat.Type.systemBars() or WindowInsetsCompat.Type.displayCutout()
            )
            mainColumn.setPadding(bars.left, bars.top, bars.right, bars.bottom)
            val dockLp = floatingDock.layoutParams as FrameLayout.LayoutParams
            dockLp.bottomMargin = bars.bottom + ThemeEngine.dp(this, 14)
            floatingDock.layoutParams = dockLp
            insets
        }

        setContentView(rootLayout)
        applyGridLayoutConfig()
        syncHeaderAndFilters()
        ThemeEngine.applyTypography(rootLayout, config)
    }

    private fun buildAmoledTop() {
        val headerRow = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            setPadding(
                ThemeEngine.dp(this@MainActivity, 14),
                ThemeEngine.dp(this@MainActivity, 10),
                ThemeEngine.dp(this@MainActivity, 14),
                ThemeEngine.dp(this@MainActivity, 8)
            )
        }

        pickerCloseBtn = headerIconButton(R.drawable.ic_close) {
            if (isGalleryMultiSelect) {
                exitGalleryMultiSelect()
            } else {
                setResult(RESULT_CANCELED)
                finish()
            }
        }.apply {
            layoutParams = LinearLayout.LayoutParams(
                ThemeEngine.dp(this@MainActivity, 38),
                ThemeEngine.dp(this@MainActivity, 38)
            ).apply {
                marginEnd = ThemeEngine.dp(this@MainActivity, 10)
            }
        }

        val titleCol = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            layoutParams = LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f)
        }
        headerTitle = TextView(this).apply {
            setTextColor(tokens.textPrimary)
            bindScaledText(20f, bold = true)
        }
        headerSubtitle = TextView(this).apply {
            setTextColor(tokens.textSecondary)
            bindScaledText(11.5f, bold = false)
        }
        titleCol.addView(headerTitle)
        titleCol.addView(headerSubtitle)

        searchToggleBtn = headerIconButton(R.drawable.ic_search) { toggleSearchBar() }.apply {
            contentDescription = getString(R.string.search_hint)
        }
        val sel = headerIconButton(R.drawable.ic_check_double) { toggleGalleryMultiSelect() }.apply {
            contentDescription = getString(R.string.picker_multi_title)
        }
        selectBtn = sel
        customizeBtn = headerIconButton(R.drawable.ic_settings) { openCustomizeSheet() }.apply {
            contentDescription = getString(R.string.customize_title)
        }

        headerRow.addView(pickerCloseBtn)
        headerRow.addView(titleCol)
        headerRow.addView(searchToggleBtn)
        headerRow.addView(gapView(6))
        headerRow.addView(sel)
        headerRow.addView(gapView(6))
        headerRow.addView(customizeBtn)
        mainColumn.addView(headerRow)
    }

    private fun buildExpressiveTop() {
        val headerCard = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            background = ThemeEngine.pillDrawable(
                fillColor = tokens.surfaceLow,
                radiusPx = ThemeEngine.dpF(this@MainActivity, 24f)
            )
            setPadding(
                ThemeEngine.dp(this@MainActivity, 16),
                ThemeEngine.dp(this@MainActivity, 14),
                ThemeEngine.dp(this@MainActivity, 14),
                ThemeEngine.dp(this@MainActivity, 14)
            )
            layoutParams = LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.WRAP_CONTENT
            ).apply {
                val m = ThemeEngine.dp(this@MainActivity, 12)
                setMargins(m, ThemeEngine.dp(this@MainActivity, 8), m, ThemeEngine.dp(this@MainActivity, 8))
            }
        }

        pickerCloseBtn = headerIconButton(R.drawable.ic_close) {
            if (isGalleryMultiSelect) {
                exitGalleryMultiSelect()
            } else {
                setResult(RESULT_CANCELED)
                finish()
            }
        }.apply {
            layoutParams = LinearLayout.LayoutParams(
                ThemeEngine.dp(this@MainActivity, 38),
                ThemeEngine.dp(this@MainActivity, 38)
            ).apply {
                marginEnd = ThemeEngine.dp(this@MainActivity, 10)
            }
        }

        val titleCol = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            layoutParams = LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f)
        }
        headerTitle = TextView(this).apply {
            setTextColor(tokens.textPrimary)
            bindScaledText(23f, bold = true)
        }
        headerSubtitle = TextView(this).apply {
            setTextColor(tokens.onSecondaryContainer)
            bindScaledText(11.5f, bold = true)
            setPadding(
                ThemeEngine.dp(this@MainActivity, 10),
                ThemeEngine.dp(this@MainActivity, 3),
                ThemeEngine.dp(this@MainActivity, 10),
                ThemeEngine.dp(this@MainActivity, 3)
            )
            background = ThemeEngine.pillDrawable(tokens.secondaryContainer, radiusPx = 999f)
            layoutParams = LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT,
                ViewGroup.LayoutParams.WRAP_CONTENT
            ).apply {
                topMargin = ThemeEngine.dp(this@MainActivity, 4)
            }
        }
        titleCol.addView(headerTitle)
        titleCol.addView(headerSubtitle)

        folderPill = TextView(this).apply {
            text = getString(R.string.all_folders)
            setTextColor(tokens.onTertiaryContainer)
            bindScaledText(12f, bold = true)
            maxLines = 1
            ellipsize = android.text.TextUtils.TruncateAt.END
            setPadding(
                ThemeEngine.dp(this@MainActivity, 14),
                ThemeEngine.dp(this@MainActivity, 9),
                ThemeEngine.dp(this@MainActivity, 14),
                ThemeEngine.dp(this@MainActivity, 9)
            )
            background = ThemeEngine.pillDrawable(
                fillColor = tokens.tertiaryContainer,
                radiusPx = ThemeEngine.dpF(this@MainActivity, 16f)
            )
            ThemeEngine.attachPressBounce(this)
            setOnClickListener { showFolderPickerDialog() }
        }

        selectBtn = null
        headerCard.addView(pickerCloseBtn)
        headerCard.addView(titleCol)
        headerCard.addView(folderPill)
        mainColumn.addView(headerCard)
    }

    private fun buildFilterStrip() {
        val outerRow = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            setPadding(
                ThemeEngine.dp(this@MainActivity, if (tokens.isExpressive) 12 else 14),
                ThemeEngine.dp(this@MainActivity, 2),
                ThemeEngine.dp(this@MainActivity, if (tokens.isExpressive) 12 else 14),
                ThemeEngine.dp(this@MainActivity, 10)
            )
        }
        val filterScroll = HorizontalScrollView(this).apply {
            isHorizontalScrollBarEnabled = false
            layoutParams = LinearLayout.LayoutParams(
                0,
                ViewGroup.LayoutParams.WRAP_CONTENT,
                1f
            )
        }
        val filterStrip = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
        }
        filterAllPill = filterChip(R.string.filter_all) { selectMediaFilter(MediaFilter.ALL) }
        filterPhotosPill = filterChip(R.string.filter_photos) { selectMediaFilter(MediaFilter.PHOTOS) }
        filterVideosPill = filterChip(R.string.filter_videos) { selectMediaFilter(MediaFilter.VIDEOS) }
        filterFilesPill = filterChip(R.string.filter_files) { selectMediaFilter(MediaFilter.FILES) }
        filterFavPill = filterChip(R.string.filter_favorites) { selectMediaFilter(MediaFilter.FAVORITES) }

        sortPill = TextView(this).apply {
            gravity = Gravity.CENTER
            bindScaledText(11.5f, bold = true)
            setPadding(
                ThemeEngine.dp(this@MainActivity, 9),
                ThemeEngine.dp(this@MainActivity, 8),
                ThemeEngine.dp(this@MainActivity, 9),
                ThemeEngine.dp(this@MainActivity, 8)
            )
            ThemeEngine.attachPressBounce(this)
            setOnClickListener { showSortPickerDialog() }
        }

        val gapDp = if (tokens.isExpressive) 3 else 4
        filterStrip.addView(filterAllPill)
        filterStrip.addView(gapView(gapDp))
        filterStrip.addView(filterPhotosPill)
        filterStrip.addView(gapView(gapDp))
        filterStrip.addView(filterVideosPill)
        filterStrip.addView(gapView(gapDp))
        filterStrip.addView(filterFilesPill)
        filterStrip.addView(gapView(gapDp))
        filterStrip.addView(filterFavPill)
        filterStrip.addView(gapView(4))
        filterStrip.addView(sortPill)
        filterScroll.addView(filterStrip)
        outerRow.addView(filterScroll)

        if (!tokens.isExpressive) {
            folderPill = TextView(this).apply {
                text = getString(R.string.all_folders)
                setTextColor(tokens.textPrimary)
                bindScaledText(11.5f, bold = true)
                maxLines = 1
                ellipsize = android.text.TextUtils.TruncateAt.END
                setPadding(
                    ThemeEngine.dp(this@MainActivity, 12),
                    ThemeEngine.dp(this@MainActivity, 8),
                    ThemeEngine.dp(this@MainActivity, 12),
                    ThemeEngine.dp(this@MainActivity, 8)
                )
                background = ThemeEngine.pillDrawable(
                    fillColor = tokens.surfaceLow,
                    strokeColor = tokens.outline,
                    radiusPx = 999f,
                    strokePx = ThemeEngine.dp(this@MainActivity, 1).coerceAtLeast(1)
                )
                layoutParams = LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.WRAP_CONTENT,
                    ViewGroup.LayoutParams.WRAP_CONTENT
                ).apply {
                    marginStart = ThemeEngine.dp(this@MainActivity, 8)
                }
                ThemeEngine.attachPressBounce(this)
                setOnClickListener { showFolderPickerDialog() }
            }
            outerRow.addView(folderPill)
        }

        mainColumn.addView(outerRow)
    }

    private fun buildExpressiveFloatingDock(): LinearLayout {
        val dock = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            elevation = ThemeEngine.dpF(this@MainActivity, 8f)
            background = ThemeEngine.pillDrawable(
                fillColor = tokens.surfaceHigh,
                radiusPx = ThemeEngine.dpF(this@MainActivity, 28f)
            )
            setPadding(
                ThemeEngine.dp(this@MainActivity, 10),
                ThemeEngine.dp(this@MainActivity, 8),
                ThemeEngine.dp(this@MainActivity, 10),
                ThemeEngine.dp(this@MainActivity, 8)
            )
            layoutParams = FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT,
                ViewGroup.LayoutParams.WRAP_CONTENT,
                Gravity.BOTTOM or Gravity.CENTER_HORIZONTAL
            ).apply {
                bottomMargin = ThemeEngine.dp(this@MainActivity, 14)
            }
        }

        if (tokens.isExpressive) {
            searchToggleBtn = dockIconButton(R.drawable.ic_search, false) { toggleSearchBar() }.apply {
                contentDescription = getString(R.string.search_hint)
            }
            customizeBtn = dockIconButton(R.drawable.ic_settings, true) { openCustomizeSheet() }.apply {
                contentDescription = getString(R.string.customize_title)
            }

            dock.addView(searchToggleBtn)
            dock.addView(gapView(8))
            dock.addView(customizeBtn)
        } else {
            dock.visibility = View.GONE
        }
        return dock
    }

    private fun dockIconButton(resId: Int, primaryFab: Boolean, onClick: () -> Unit): ImageView {
        val size = ThemeEngine.dp(this, if (primaryFab) 48 else 44)
        val pad = ThemeEngine.dp(this, if (primaryFab) 12 else 11)
        return ImageView(this).apply {
            setImageResource(resId)
            setColorFilter(if (primaryFab) tokens.onPrimary else tokens.textPrimary)
            setPadding(pad, pad, pad, pad)
            layoutParams = LinearLayout.LayoutParams(size, size)
            background = ThemeEngine.pillDrawable(
                fillColor = if (primaryFab) tokens.primary else tokens.surfaceCard,
                radiusPx = if (primaryFab) ThemeEngine.dpF(this@MainActivity, 16f) else 999f
            )
            ThemeEngine.attachPressBounce(this, 0.90f)
            setOnClickListener { onClick() }
        }
    }

    private fun buildGallerySelectionBar(): LinearLayout {
        val bar = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            visibility = View.GONE
            setBackgroundColor(tokens.surfaceLow)
            setPadding(
                ThemeEngine.dp(this@MainActivity, 14),
                ThemeEngine.dp(this@MainActivity, 10),
                ThemeEngine.dp(this@MainActivity, 14),
                ThemeEngine.dp(this@MainActivity, 12)
            )
        }
        fun actionPill(labelRes: Int, accent: Boolean, onClick: () -> Unit): TextView {
            return TextView(this).apply {
                text = getString(labelRes)
                gravity = Gravity.CENTER
                setTextColor(
                    if (accent) {
                        if (tokens.isExpressive) tokens.onPrimary else tokens.onPrimaryContainer
                    } else {
                        tokens.textPrimary
                    }
                )
                bindScaledText(12.5f, bold = true)
                setPadding(
                    ThemeEngine.dp(this@MainActivity, 12),
                    ThemeEngine.dp(this@MainActivity, 10),
                    ThemeEngine.dp(this@MainActivity, 12),
                    ThemeEngine.dp(this@MainActivity, 10)
                )
                background = ThemeEngine.pillDrawable(
                    fillColor = if (accent) tokens.primary else tokens.surfaceCard,
                    strokeColor = if (!tokens.isExpressive && !accent) tokens.outline else Color.TRANSPARENT,
                    radiusPx = ThemeEngine.dpF(this@MainActivity, if (tokens.isExpressive) 16f else 10f),
                    strokePx = if (!tokens.isExpressive && !accent) ThemeEngine.dp(this@MainActivity, 1).coerceAtLeast(1) else 0
                )
                layoutParams = LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f)
                ThemeEngine.attachPressBounce(this)
                setOnClickListener { onClick() }
            }
        }
        bar.addView(actionPill(R.string.action_favorite, false) {
            if (selectedUris.isNotEmpty()) {
                val allFav = selectedUris.all { favoriteUris.contains(it.toString()) }
                if (allFav) {
                    FavoritesStore.removeAll(this, selectedUris)
                } else {
                    FavoritesStore.addAll(this, selectedUris)
                }
                favoriteUris = FavoritesStore.loadAll(this)
                exitGalleryMultiSelect()
            }
        })
        bar.addView(gapView(8))
        bar.addView(actionPill(R.string.share_title, true) {
            if (selectedUris.isNotEmpty()) {
                val share = Intent(Intent.ACTION_SEND_MULTIPLE).apply {
                    type = "*/*"
                    putParcelableArrayListExtra(Intent.EXTRA_STREAM, ArrayList(selectedUris))
                    addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
                }
                startActivity(Intent.createChooser(share, getString(R.string.share_title)))
                exitGalleryMultiSelect()
            }
        })
        bar.addView(gapView(8))
        bar.addView(actionPill(R.string.delete_action, false) {
            if (selectedUris.isNotEmpty()) {
                val uriSet = selectedUris.toHashSet()
                val targetItems = allItems.filter { uriSet.contains(it.uri) }
                val pi = MediaRepository.deleteMedia(this, targetItems)
                if (pi != null) {
                    startIntentSenderForResult(pi.intentSender, REQ_BATCH_DELETE, null, 0, 0, 0)
                } else {
                    exitGalleryMultiSelect()
                    loadMediaAsync()
                }
            }
        })
        return bar
    }

    private fun buildMessageOverlay(
        titleText: String,
        subtitleText: String,
        buttonText: String?,
        onButtonClick: (() -> Unit)?
    ): LinearLayout {
        return LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            gravity = Gravity.CENTER
            visibility = View.GONE
            setPadding(
                ThemeEngine.dp(this@MainActivity, 32),
                ThemeEngine.dp(this@MainActivity, 32),
                ThemeEngine.dp(this@MainActivity, 32),
                ThemeEngine.dp(this@MainActivity, 32)
            )
            layoutParams = FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.MATCH_PARENT
            )
            addView(TextView(this@MainActivity).apply {
                text = titleText
                gravity = Gravity.CENTER
                setTextColor(tokens.textPrimary)
                bindScaledText(17f, bold = true)
            })
            addView(TextView(this@MainActivity).apply {
                text = subtitleText
                gravity = Gravity.CENTER
                setTextColor(tokens.textSecondary)
                bindScaledText(13f, bold = false)
                setPadding(0, ThemeEngine.dp(this@MainActivity, 8), 0, ThemeEngine.dp(this@MainActivity, 18))
            })
            if (buttonText != null && onButtonClick != null) {
                addView(TextView(this@MainActivity).apply {
                    text = buttonText
                    gravity = Gravity.CENTER
                    setTextColor(if (tokens.isExpressive) tokens.onPrimary else tokens.onPrimaryContainer)
                    bindScaledText(13.5f, bold = true)
                    setPadding(
                        ThemeEngine.dp(this@MainActivity, 24),
                        ThemeEngine.dp(this@MainActivity, 11),
                        ThemeEngine.dp(this@MainActivity, 24),
                        ThemeEngine.dp(this@MainActivity, 11)
                    )
                    background = ThemeEngine.pillDrawable(tokens.primary, radiusPx = 999f)
                    ThemeEngine.attachPressBounce(this)
                    setOnClickListener { onButtonClick() }
                })
            }
        }
    }

    private fun headerIconButton(resId: Int, onClick: () -> Unit): ImageView {
        val size = ThemeEngine.dp(this, 38)
        val pad = ThemeEngine.dp(this, 9)
        return ImageView(this).apply {
            setImageResource(resId)
            setColorFilter(tokens.textPrimary)
            setPadding(pad, pad, pad, pad)
            layoutParams = LinearLayout.LayoutParams(size, size)
            background = ThemeEngine.pillDrawable(
                fillColor = tokens.surfaceLow,
                strokeColor = if (tokens.isExpressive) Color.TRANSPARENT else tokens.outline,
                radiusPx = if (tokens.isExpressive) ThemeEngine.dpF(this@MainActivity, 14f) else 999f,
                strokePx = if (tokens.isExpressive) 0 else ThemeEngine.dp(this@MainActivity, 1).coerceAtLeast(1)
            )
            ThemeEngine.attachPressBounce(this, 0.90f)
            setOnClickListener { onClick() }
        }
    }

    private fun filterChip(textRes: Int, onClick: () -> Unit): TextView {
        return TextView(this).apply {
            text = getString(textRes)
            gravity = Gravity.CENTER
            bindScaledText(11.5f, bold = true)
            setPadding(
                ThemeEngine.dp(this@MainActivity, 10),
                ThemeEngine.dp(this@MainActivity, 8),
                ThemeEngine.dp(this@MainActivity, 10),
                ThemeEngine.dp(this@MainActivity, 8)
            )
            ThemeEngine.attachPressBounce(this)
            setOnClickListener { onClick() }
        }
    }

    private fun gapView(dpSize: Int): View {
        return View(this).apply {
            layoutParams = LinearLayout.LayoutParams(ThemeEngine.dp(this@MainActivity, dpSize), 1)
        }
    }

    private fun toggleSearchBar() {
        TransitionManager.beginDelayedTransition(mainColumn)
        val showing = searchBarContainer.visibility == View.VISIBLE
        if (showing) {
            searchInput.setText("")
            searchBarContainer.visibility = View.GONE
        } else {
            searchBarContainer.visibility = View.VISIBLE
            searchInput.requestFocus()
        }
    }

    private fun toggleGalleryMultiSelect() {
        if (isPickerMode) return
        if (isGalleryMultiSelect) {
            exitGalleryMultiSelect()
        } else {
            isGalleryMultiSelect = true
            selectedUris.clear()
            applyFiltersAndRefreshGrid()
        }
    }

    private fun exitGalleryMultiSelect() {
        isGalleryMultiSelect = false
        selectedUris.clear()
        applyFiltersAndRefreshGrid()
    }

    private fun selectMediaFilter(next: MediaFilter) {
        if (forcedFilter != null && forcedFilter != next) return
        if (activeFilter != next) {
            TransitionManager.beginDelayedTransition(mainColumn)
            activeFilter = next
            syncHeaderAndFilters()
            applyFiltersAndRefreshGrid()
        }
    }

    private fun syncHeaderAndFilters() {
        val showClose = isPickerMode || isGalleryMultiSelect
        pickerCloseBtn.visibility = if (showClose) View.VISIBLE else View.GONE
        if (isGalleryMultiSelect) {
            headerTitle.text = getString(R.string.selected_count, selectedUris.size)
            headerSubtitle.text = getString(R.string.items_count, displayedItems.size)
        } else if (isPickerMode) {
            headerTitle.text = getString(
                if (allowMultiple) R.string.picker_multi_title else R.string.picker_single_title
            )
            headerSubtitle.text = getString(R.string.picker_hint_preview)
        } else {
            headerTitle.text = getString(R.string.app_name)
            if (tokens.isExpressive) {
                val totalBytes = displayedItems.sumOf { it.sizeBytes }
                headerSubtitle.text = "${displayedItems.size} · ${MediaItem.formatSizeBytes(totalBytes)}"
            } else {
                headerSubtitle.text = getString(R.string.items_count, displayedItems.size)
            }
        }

        val allPills = listOf(
            filterAllPill to MediaFilter.ALL,
            filterPhotosPill to MediaFilter.PHOTOS,
            filterVideosPill to MediaFilter.VIDEOS,
            filterFilesPill to MediaFilter.FILES,
            filterFavPill to MediaFilter.FAVORITES
        )
        val visiblePills = allPills.filter { (_, filter) ->
            if (isPickerMode && filter == MediaFilter.FAVORITES) false
            else forcedFilter == null || forcedFilter == filter
        }
        allPills.forEach { (view, filter) ->
            val visIdx = visiblePills.indexOfFirst { it.second == filter }
            if (visIdx < 0) {
                view.visibility = View.GONE
            } else {
                view.visibility = View.VISIBLE
                val active = activeFilter == filter
                if (tokens.isExpressive) {
                    view.setTextColor(if (active) tokens.onPrimaryContainer else tokens.textSecondary)
                    view.background = ThemeEngine.segmentedPillDrawable(
                        fillColor = if (active) tokens.primaryContainer else tokens.surfaceCard,
                        strokeColor = Color.TRANSPARENT,
                        strokePx = 0,
                        index = visIdx,
                        count = visiblePills.size,
                        active = active,
                        outerRadiusPx = ThemeEngine.dpF(this, 18f),
                        innerRadiusPx = ThemeEngine.dpF(this, 6f)
                    )
                } else {
                    view.setTextColor(if (active) tokens.onPrimary else tokens.textSecondary)
                    view.background = ThemeEngine.pillDrawable(
                        fillColor = if (active) tokens.primary else tokens.surfaceLow,
                        strokeColor = if (active) tokens.primary else tokens.outline,
                        radiusPx = 999f,
                        strokePx = ThemeEngine.dp(this, 1).coerceAtLeast(1)
                    )
                }
            }
        }

        sortPill.text = "\u21C5 ${getString(config.sortOrder.labelRes)}"
        if (tokens.isExpressive) {
            sortPill.setTextColor(tokens.onSecondaryContainer)
            sortPill.background = ThemeEngine.pillDrawable(
                fillColor = tokens.secondaryContainer,
                radiusPx = 999f
            )
        } else {
            sortPill.setTextColor(tokens.textPrimary)
            sortPill.background = ThemeEngine.pillDrawable(
                fillColor = tokens.surfaceLow,
                strokeColor = tokens.outlineStrong,
                radiusPx = 999f,
                strokePx = ThemeEngine.dp(this, 1).coerceAtLeast(1)
            )
        }

        addSafFolderRow.visibility = if (activeFilter == MediaFilter.FILES) View.VISIBLE else View.GONE
        allFilesBtn.visibility = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R && !Environment.isExternalStorageManager()) {
            View.VISIBLE
        } else {
            View.GONE
        }
        folderPill.text = selectedBucket ?: getString(R.string.all_folders)

        val showPickerBar = isPickerMode && allowMultiple && selectedUris.isNotEmpty()
        val showGalleryBar = !isPickerMode && isGalleryMultiSelect
        pickerConfirmBar.visibility = if (showPickerBar) View.VISIBLE else View.GONE
        if (showPickerBar) {
            pickerConfirmBtn.text = getString(R.string.picker_confirm, selectedUris.size)
        }
        gallerySelectionBar.visibility = if (showGalleryBar) View.VISIBLE else View.GONE

        selectBtn?.visibility = if (isPickerMode) View.GONE else View.VISIBLE
        if (tokens.isExpressive) {
            floatingDock.visibility = if (showPickerBar || showGalleryBar) View.GONE else View.VISIBLE
        }
    }

    private fun hasFullOrPartialPermission(): Pair<Boolean, Boolean> {
        return if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.UPSIDE_DOWN_CAKE) {
            val img = ContextCompat.checkSelfPermission(this, Manifest.permission.READ_MEDIA_IMAGES) ==
                PackageManager.PERMISSION_GRANTED
            val vid = ContextCompat.checkSelfPermission(this, Manifest.permission.READ_MEDIA_VIDEO) ==
                PackageManager.PERMISSION_GRANTED
            val partial = ContextCompat.checkSelfPermission(this, Manifest.permission.READ_MEDIA_VISUAL_USER_SELECTED) ==
                PackageManager.PERMISSION_GRANTED
            val hasFull = img && vid
            Pair(hasFull || partial, !hasFull && partial)
        } else if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            val img = ContextCompat.checkSelfPermission(this, Manifest.permission.READ_MEDIA_IMAGES) ==
                PackageManager.PERMISSION_GRANTED
            val vid = ContextCompat.checkSelfPermission(this, Manifest.permission.READ_MEDIA_VIDEO) ==
                PackageManager.PERMISSION_GRANTED
            Pair(img || vid, false)
        } else {
            val storage = ContextCompat.checkSelfPermission(this, Manifest.permission.READ_EXTERNAL_STORAGE) ==
                PackageManager.PERMISSION_GRANTED
            Pair(storage, false)
        }
    }

    private fun requestMediaPermissions() {
        val perms = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.UPSIDE_DOWN_CAKE) {
            arrayOf(
                Manifest.permission.READ_MEDIA_IMAGES,
                Manifest.permission.READ_MEDIA_VIDEO,
                Manifest.permission.READ_MEDIA_AUDIO,
                Manifest.permission.READ_MEDIA_VISUAL_USER_SELECTED
            )
        } else if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            arrayOf(
                Manifest.permission.READ_MEDIA_IMAGES,
                Manifest.permission.READ_MEDIA_VIDEO,
                Manifest.permission.READ_MEDIA_AUDIO
            )
        } else {
            arrayOf(Manifest.permission.READ_EXTERNAL_STORAGE)
        }
        requestPermissions(perms, REQ_PERMISSIONS)
    }

    override fun onRequestPermissionsResult(
        requestCode: Int,
        permissions: Array<out String>,
        grantResults: IntArray
    ) {
        super.onRequestPermissionsResult(requestCode, permissions, grantResults)
        if (requestCode == REQ_PERMISSIONS) {
            checkAndLoadMedia()
        }
    }

    private fun checkAndLoadMedia() {
        val (granted, isPartial) = hasFullOrPartialPermission()
        if (!granted) {
            permissionLayout.visibility = View.VISIBLE
            emptyStateLayout.visibility = View.GONE
            swipeRefresh.visibility = View.GONE
            partialBanner.visibility = View.GONE
            requestMediaPermissions()
            return
        }
        permissionLayout.visibility = View.GONE
        swipeRefresh.visibility = View.VISIBLE
        partialBanner.visibility = if (isPartial) View.VISIBLE else View.GONE
        loadMediaAsync()
    }

    private fun loadMediaAsync() {
        val sort = config.sortOrder
        loadExecutor.submit {
            val loaded = MediaRepository.loadAll(applicationContext, MediaFilter.ALL, sort)
            val favs = FavoritesStore.loadAll(applicationContext)
            mainHandler.post {
                swipeRefresh.isRefreshing = false
                allItems = loaded
                favoriteUris = favs
                applyFiltersAndRefreshGrid()
            }
        }
    }

    private fun applyFiltersAndRefreshGrid() {
        val query = searchQuery.lowercase()
        val filtered = allItems.filter { item ->
            val typeMatch = when (activeFilter) {
                MediaFilter.ALL -> true
                MediaFilter.PHOTOS -> item.isPhoto
                MediaFilter.VIDEOS -> item.isVideo
                MediaFilter.FILES -> item.isFile
                MediaFilter.FAVORITES -> favoriteUris.contains(item.uri.toString())
            }
            val bucketMatch = selectedBucket == null || item.bucketName == selectedBucket
            val queryMatch = query.isEmpty() ||
                item.displayName.lowercase().contains(query) ||
                item.bucketName.lowercase().contains(query)
            typeMatch && bucketMatch && queryMatch
        }
        displayedItems = filtered
        MediaSessionStore.items = filtered

        val (granted, _) = hasFullOrPartialPermission()
        if (granted) {
            emptyStateLayout.visibility = if (filtered.isEmpty()) View.VISIBLE else View.GONE
        }

        val colWidth = computeColumnWidthPx()
        val multi = (isPickerMode && allowMultiple) || (!isPickerMode && isGalleryMultiSelect)
        adapter.submitData(
            newItems = filtered,
            newConfig = config,
            newTokens = tokens,
            newColumnWidthPx = colWidth,
            isMultiSelect = multi,
            selected = selectedUris.toList(),
            favorites = favoriteUris
        )
        syncHeaderAndFilters()
    }

    private fun computeColumnWidthPx(): Int {
        val totalW = if (recyclerView.width > 0) {
            recyclerView.width
        } else {
            resources.displayMetrics.widthPixels
        }
        val spacingPx = ThemeEngine.dp(this, config.spacingDp)
        val totalGutters = spacingPx * (config.columns + 1)
        return ((totalW - totalGutters) / config.columns).coerceAtLeast(120)
    }

    private fun applyGridLayoutConfig() {
        gridLayoutManager.spanCount = config.columns
        val spacingPx = ThemeEngine.dp(this, config.spacingDp)
        val half = spacingPx / 2
        val bottomExtra = if (tokens.isExpressive) ThemeEngine.dp(this, 88) else half
        recyclerView.setPadding(half, half, half, bottomExtra)
        spacingDecoration?.let { recyclerView.removeItemDecoration(it) }
        val nextDeco = SpacingDecoration(half)
        spacingDecoration = nextDeco
        recyclerView.addItemDecoration(nextDeco)
    }

    private fun handleCardClick(item: MediaItem, position: Int) {
        if (isPickerMode) {
            if (!allowMultiple) {
                finishWithSingleUri(item.uri)
                return
            }
            toggleSelection(item.uri)
            return
        }
        if (isGalleryMultiSelect) {
            toggleSelection(item.uri)
            return
        }
        openViewerAt(position)
    }

    private fun handleCardLongClick(item: MediaItem, position: Int) {
        if (isPickerMode) {
            openViewerAt(position)
            return
        }
        if (!isGalleryMultiSelect) {
            TransitionManager.beginDelayedTransition(mainColumn)
            isGalleryMultiSelect = true
            selectedUris.clear()
        }
        toggleSelection(item.uri)
    }

    private fun toggleSelection(uri: Uri) {
        val idx = selectedUris.indexOf(uri)
        if (idx >= 0) {
            selectedUris.removeAt(idx)
        } else {
            selectedUris.add(uri)
        }
        if (!isPickerMode && isGalleryMultiSelect && selectedUris.isEmpty()) {
            exitGalleryMultiSelect()
            return
        }
        applyFiltersAndRefreshGrid()
    }

    private fun openViewerAt(position: Int) {
        MediaSessionStore.items = displayedItems
        val viewerIntent = Intent(this, ViewerActivity::class.java).apply {
            putExtra(ViewerActivity.EXTRA_START_INDEX, position)
            putExtra(ViewerActivity.EXTRA_PICK_PREVIEW, isPickerMode)
        }
        if (isPickerMode) {
            startActivityForResult(viewerIntent, REQ_VIEWER_PICK)
        } else {
            startActivity(viewerIntent)
        }
        @Suppress("DEPRECATION")
        overridePendingTransition(android.R.anim.fade_in, android.R.anim.fade_out)
    }

    private fun openSafFolderPicker() {
        val intent = Intent(Intent.ACTION_OPEN_DOCUMENT_TREE).apply {
            addFlags(
                Intent.FLAG_GRANT_READ_URI_PERMISSION or
                    Intent.FLAG_GRANT_WRITE_URI_PERMISSION or
                    Intent.FLAG_GRANT_PERSISTABLE_URI_PERMISSION
            )
        }
        startActivityForResult(intent, REQ_SAF_TREE)
    }

    private fun openAllFilesPermission() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
            runCatching {
                val intent = Intent(
                    Settings.ACTION_MANAGE_APP_ALL_FILES_ACCESS_PERMISSION,
                    Uri.parse("package:$packageName")
                )
                startActivity(intent)
            }.onFailure {
                runCatching {
                    startActivity(Intent(Settings.ACTION_MANAGE_ALL_FILES_ACCESS_PERMISSION))
                }
            }
        }
    }

    @Suppress("DEPRECATION")
    override fun onActivityResult(requestCode: Int, resultCode: Int, data: Intent?) {
        super.onActivityResult(requestCode, resultCode, data)
        if (requestCode == REQ_VIEWER_PICK && resultCode == RESULT_OK) {
            val uri = data?.getParcelableExtra<Uri>(ViewerActivity.EXTRA_PICKED_URI)
            if (uri != null) {
                finishWithSingleUri(uri)
            }
        } else if (requestCode == REQ_BATCH_DELETE && resultCode == RESULT_OK) {
            exitGalleryMultiSelect()
            loadMediaAsync()
        } else if (requestCode == REQ_SAF_TREE && resultCode == RESULT_OK) {
            val treeUri = data?.data ?: return
            val flags = data.flags and (Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_GRANT_WRITE_URI_PERMISSION)
            runCatching { contentResolver.takePersistableUriPermission(treeUri, flags) }
            SafFolderStore.addTree(this, treeUri)
            loadMediaAsync()
        }
    }

    private fun finishWithSingleUri(uri: Uri) {
        val result = Intent().apply {
            data = uri
            addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
        }
        setResult(RESULT_OK, result)
        finish()
    }

    private fun finishWithMultipleSelection() {
        if (selectedUris.isEmpty()) return
        val result = Intent().apply {
            addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
            if (selectedUris.size == 1) {
                data = selectedUris.first()
            }
            val clip = ClipData.newUri(contentResolver, "m3photo", selectedUris.first())
            for (i in 1 until selectedUris.size) {
                clip.addItem(ClipData.Item(selectedUris[i]))
            }
            clipData = clip
        }
        setResult(RESULT_OK, result)
        finish()
    }

    private fun openCustomizeSheet() {
        val sheet = CustomizeSheet(
            context = this,
            initialConfig = config,
            onConfigChanged = { updated ->
                val themeStructureChanged = updated.themeStyle != config.themeStyle ||
                    updated.expressivePalette != config.expressivePalette
                val gridChanged = updated.columns != config.columns || updated.spacingDp != config.spacingDp
                config = updated
                tokens = ThemeEngine.tokens(this, config)
                if (themeStructureChanged) {
                    buildRootUi()
                    applyFiltersAndRefreshGrid()
                    return@CustomizeSheet
                }
                if (gridChanged) {
                    applyGridLayoutConfig()
                }
                ThemeEngine.applyTypography(rootLayout, config)
                applyFiltersAndRefreshGrid()
            },
            onLocaleChanged = {
                recreate()
            }
        )
        sheet.show()
    }

    private fun showSortPickerDialog() {
        val dialog = Dialog(this)
        dialog.requestWindowFeature(Window.FEATURE_NO_TITLE)

        val container = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            background = ThemeEngine.pillDrawable(
                fillColor = tokens.surfaceLow,
                strokeColor = if (tokens.isExpressive) Color.TRANSPARENT else tokens.outline,
                radiusPx = ThemeEngine.dpF(this@MainActivity, if (tokens.isExpressive) 24f else 16f),
                strokePx = if (tokens.isExpressive) 0 else ThemeEngine.dp(this@MainActivity, 1).coerceAtLeast(1)
            )
            setPadding(
                ThemeEngine.dp(this@MainActivity, 16),
                ThemeEngine.dp(this@MainActivity, 16),
                ThemeEngine.dp(this@MainActivity, 16),
                ThemeEngine.dp(this@MainActivity, 12)
            )
        }

        container.addView(TextView(this).apply {
            text = getString(R.string.section_sort)
            setTextColor(tokens.textPrimary)
            bindScaledText(17f, bold = true)
            setPadding(0, 0, 0, ThemeEngine.dp(this@MainActivity, 10))
        })

        SortOrder.entries.forEach { order ->
            val active = config.sortOrder == order
            val row = TextView(this).apply {
                text = getString(order.labelRes)
                setTextColor(
                    if (active) {
                        if (tokens.isExpressive) tokens.onPrimaryContainer else tokens.onPrimary
                    } else {
                        tokens.textPrimary
                    }
                )
                bindScaledText(14f, bold = active)
                setPadding(
                    ThemeEngine.dp(this@MainActivity, 14),
                    ThemeEngine.dp(this@MainActivity, 11),
                    ThemeEngine.dp(this@MainActivity, 14),
                    ThemeEngine.dp(this@MainActivity, 11)
                )
                background = ThemeEngine.pillDrawable(
                    fillColor = if (active) tokens.primaryContainer else tokens.surfaceCard,
                    strokeColor = if (!tokens.isExpressive) (if (active) tokens.primary else tokens.outline) else Color.TRANSPARENT,
                    radiusPx = ThemeEngine.dpF(this@MainActivity, if (tokens.isExpressive) 16f else 10f),
                    strokePx = if (!tokens.isExpressive) ThemeEngine.dp(this@MainActivity, 1).coerceAtLeast(1) else 0
                )
                layoutParams = LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT,
                    ViewGroup.LayoutParams.WRAP_CONTENT
                ).apply {
                    bottomMargin = ThemeEngine.dp(this@MainActivity, 6)
                }
                ThemeEngine.attachPressBounce(this)
                setOnClickListener {
                    dialog.dismiss()
                    if (config.sortOrder != order) {
                        config = config.copy(sortOrder = order)
                        AppConfig.save(this@MainActivity, config)
                        loadMediaAsync()
                    }
                }
            }
            container.addView(row)
        }

        ThemeEngine.applyTypography(container, config)
        dialog.setContentView(container)
        dialog.window?.apply {
            setBackgroundDrawable(ColorDrawable(Color.TRANSPARENT))
            setLayout((resources.displayMetrics.widthPixels * 0.78f).toInt(), ViewGroup.LayoutParams.WRAP_CONTENT)
            setDimAmount(0.75f)
        }
        dialog.show()
    }

    private fun showFolderPickerDialog() {
        val buckets = allItems.groupingBy { it.bucketName }.eachCount()
            .entries
            .sortedByDescending { it.value }

        val photoCount = allItems.count { it.isPhoto }
        val videoCount = allItems.count { it.isVideo }
        val fileCount = allItems.count { it.isFile }
        val totalSizeStr = MediaItem.formatSizeBytes(allItems.sumOf { it.sizeBytes })

        val dialog = Dialog(this)
        dialog.requestWindowFeature(Window.FEATURE_NO_TITLE)

        val container = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            background = ThemeEngine.pillDrawable(
                fillColor = tokens.surfaceLow,
                strokeColor = if (tokens.isExpressive) Color.TRANSPARENT else tokens.outline,
                radiusPx = ThemeEngine.dpF(this@MainActivity, if (tokens.isExpressive) 24f else 16f),
                strokePx = if (tokens.isExpressive) 0 else ThemeEngine.dp(this@MainActivity, 1).coerceAtLeast(1)
            )
            setPadding(
                ThemeEngine.dp(this@MainActivity, 16),
                ThemeEngine.dp(this@MainActivity, 16),
                ThemeEngine.dp(this@MainActivity, 16),
                ThemeEngine.dp(this@MainActivity, 14)
            )
        }

        container.addView(TextView(this).apply {
            text = getString(R.string.folder_dialog_title)
            setTextColor(tokens.textPrimary)
            bindScaledText(17f, bold = true)
        })
        container.addView(TextView(this).apply {
            text = getString(R.string.library_summary, photoCount, videoCount, fileCount, totalSizeStr)
            setTextColor(tokens.textSecondary)
            bindScaledText(12f, bold = false)
            setPadding(0, ThemeEngine.dp(this@MainActivity, 2), 0, ThemeEngine.dp(this@MainActivity, 12))
        })

        val scroll = ScrollView(this).apply {
            isVerticalScrollBarEnabled = false
            layoutParams = LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.WRAP_CONTENT
            )
        }
        val listCol = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
        }

        fun addFolderRow(label: String, count: Int, bucketValue: String?) {
            val active = selectedBucket == bucketValue
            val row = LinearLayout(this).apply {
                orientation = LinearLayout.HORIZONTAL
                gravity = Gravity.CENTER_VERTICAL
                setPadding(
                    ThemeEngine.dp(this@MainActivity, 14),
                    ThemeEngine.dp(this@MainActivity, 11),
                    ThemeEngine.dp(this@MainActivity, 14),
                    ThemeEngine.dp(this@MainActivity, 11)
                )
                background = ThemeEngine.pillDrawable(
                    fillColor = if (active) tokens.primaryContainer else tokens.surfaceCard,
                    strokeColor = if (!tokens.isExpressive) (if (active) tokens.primary else tokens.outline) else Color.TRANSPARENT,
                    radiusPx = ThemeEngine.dpF(this@MainActivity, if (tokens.isExpressive) 16f else 10f),
                    strokePx = if (!tokens.isExpressive) ThemeEngine.dp(this@MainActivity, 1).coerceAtLeast(1) else 0
                )
                layoutParams = LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT,
                    ViewGroup.LayoutParams.WRAP_CONTENT
                ).apply {
                    bottomMargin = ThemeEngine.dp(this@MainActivity, 6)
                }
                ThemeEngine.attachPressBounce(this)
                setOnClickListener {
                    selectedBucket = bucketValue
                    dialog.dismiss()
                    applyFiltersAndRefreshGrid()
                }
            }
            val activeTextColor = if (tokens.isExpressive) tokens.onPrimaryContainer else tokens.onPrimary
            val nameText = TextView(this).apply {
                text = label
                setTextColor(if (active) activeTextColor else tokens.textPrimary)
                bindScaledText(13.5f, bold = active)
                layoutParams = LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f)
            }
            val countText = TextView(this).apply {
                text = count.toString()
                setTextColor(if (active) activeTextColor else tokens.textSecondary)
                bindScaledText(12f, bold = true)
            }
            row.addView(nameText)
            row.addView(countText)
            listCol.addView(row)
        }

        addFolderRow(getString(R.string.all_folders), allItems.size, null)
        buckets.forEach { (name, count) ->
            addFolderRow(name, count, name)
        }

        scroll.addView(listCol)
        container.addView(scroll)
        ThemeEngine.applyTypography(container, config)

        dialog.setContentView(container)
        dialog.window?.apply {
            setBackgroundDrawable(ColorDrawable(Color.TRANSPARENT))
            setLayout(
                (resources.displayMetrics.widthPixels * 0.88f).toInt(),
                ViewGroup.LayoutParams.WRAP_CONTENT
            )
            setDimAmount(0.75f)
        }
        dialog.show()
    }

    private fun registerMediaObserver() {
        val observer = object : ContentObserver(mainHandler) {
            private val reloadRunnable = Runnable {
                if (hasFullOrPartialPermission().first) {
                    loadMediaAsync()
                }
            }

            override fun onChange(selfChange: Boolean) {
                mainHandler.removeCallbacks(reloadRunnable)
                mainHandler.postDelayed(reloadRunnable, 500L)
            }
        }
        mediaObserver = observer
        contentResolver.registerContentObserver(
            MediaStore.Images.Media.EXTERNAL_CONTENT_URI,
            true,
            observer
        )
        contentResolver.registerContentObserver(
            MediaStore.Video.Media.EXTERNAL_CONTENT_URI,
            true,
            observer
        )
    }

    private class SpacingDecoration(private val halfSpacingPx: Int) : RecyclerView.ItemDecoration() {
        override fun getItemOffsets(
            outRect: Rect,
            view: View,
            parent: RecyclerView,
            state: RecyclerView.State
        ) {
            outRect.set(halfSpacingPx, halfSpacingPx, halfSpacingPx, halfSpacingPx)
        }
    }
}
