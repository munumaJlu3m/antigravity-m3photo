package com.m3p.gallery.ui

import android.content.Context
import android.graphics.Color
import android.graphics.drawable.GradientDrawable
import android.net.Uri
import android.text.TextUtils
import android.view.Gravity
import android.view.View
import android.view.ViewGroup
import android.widget.FrameLayout
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.TextView
import androidx.recyclerview.widget.RecyclerView
import com.m3p.gallery.R
import com.m3p.gallery.data.ThumbnailLoader
import com.m3p.gallery.model.MediaItem
import com.m3p.gallery.model.MediaKind
import com.m3p.gallery.prefs.AppConfig
import com.m3p.gallery.ui.ThemeEngine.bindScaledText

class GalleryAdapter(
    private val context: Context,
    private val onItemClick: (MediaItem, Int) -> Unit,
    private val onItemLongClick: (MediaItem, Int) -> Unit
) : RecyclerView.Adapter<GalleryAdapter.CardViewHolder>() {

    private var items: List<MediaItem> = emptyList()
    private var config: AppConfig = AppConfig()
    private var tokens: ThemeTokens = ThemeEngine.tokens(context, AppConfig())
    private var columnWidthPx: Int = 360
    private var multiSelectMode: Boolean = false
    private var selectedOrder: List<Uri> = emptyList()
    private var favoriteUris: Set<String> = emptySet()
    private var animatedPositions = HashSet<Long>()

    init {
        setHasStableIds(true)
    }

    fun submitData(
        newItems: List<MediaItem>,
        newConfig: AppConfig,
        newTokens: ThemeTokens,
        newColumnWidthPx: Int,
        isMultiSelect: Boolean,
        selected: List<Uri>,
        favorites: Set<String>
    ) {
        if (newItems.size != items.size) {
            animatedPositions.clear()
        }
        items = newItems
        config = newConfig
        tokens = newTokens
        columnWidthPx = newColumnWidthPx.coerceAtLeast(120)
        multiSelectMode = isMultiSelect
        selectedOrder = selected
        favoriteUris = favorites
        notifyDataSetChanged()
    }

    override fun getItemId(position: Int): Long = items[position].id

    override fun getItemCount(): Int = items.size

    override fun onCreateViewHolder(parent: ViewGroup, viewType: Int): CardViewHolder {
        val root = FrameLayout(context).apply {
            layoutParams = ViewGroup.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.WRAP_CONTENT
            )
            setBackgroundColor(tokens.surfaceCard)
        }
        ThemeEngine.attachPressBounce(root, 0.96f)

        val imageView = ImageView(context).apply {
            scaleType = ImageView.ScaleType.CENTER_CROP
            layoutParams = FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.MATCH_PARENT
            )
        }
        root.addView(imageView)

        val fileLayout = LinearLayout(context).apply {
            orientation = LinearLayout.VERTICAL
            gravity = Gravity.CENTER_VERTICAL
            setPadding(
                ThemeEngine.dp(context, 12),
                ThemeEngine.dp(context, 14),
                ThemeEngine.dp(context, 12),
                ThemeEngine.dp(context, 36)
            )
            layoutParams = FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.MATCH_PARENT
            )
            visibility = View.GONE
        }
        val fileIcon = ImageView(context).apply {
            val sz = ThemeEngine.dp(context, 32)
            layoutParams = LinearLayout.LayoutParams(sz, sz).apply {
                bottomMargin = ThemeEngine.dp(context, 10)
            }
        }
        val fileTitle = TextView(context).apply {
            maxLines = 2
            ellipsize = TextUtils.TruncateAt.MIDDLE
            bindScaledText(12.5f, bold = true)
        }
        val fileMeta = TextView(context).apply {
            maxLines = 1
            bindScaledText(11f, bold = false)
            setPadding(0, ThemeEngine.dp(context, 4), 0, 0)
        }
        fileLayout.addView(fileIcon)
        fileLayout.addView(fileTitle)
        fileLayout.addView(fileMeta)
        root.addView(fileLayout)

        val borderOverlay = View(context).apply {
            layoutParams = FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.MATCH_PARENT
            )
        }
        root.addView(borderOverlay)

        val badgeView = TextView(context).apply {
            bindScaledText(10.5f, bold = true)
            setPadding(
                ThemeEngine.dp(context, 8),
                ThemeEngine.dp(context, 3),
                ThemeEngine.dp(context, 8),
                ThemeEngine.dp(context, 3)
            )
            val lp = FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT,
                ViewGroup.LayoutParams.WRAP_CONTENT,
                Gravity.BOTTOM or Gravity.START
            ).apply {
                val m = ThemeEngine.dp(context, 8)
                setMargins(m, m, m, m)
            }
            layoutParams = lp
        }
        root.addView(badgeView)

        val favBadge = ImageView(context).apply {
            setImageResource(R.drawable.ic_heart)
            val pad = ThemeEngine.dp(context, 4)
            setPadding(pad, pad, pad, pad)
            val size = ThemeEngine.dp(context, 22)
            val lp = FrameLayout.LayoutParams(size, size, Gravity.TOP or Gravity.START).apply {
                val m = ThemeEngine.dp(context, 8)
                setMargins(m, m, m, m)
            }
            layoutParams = lp
            visibility = View.GONE
        }
        root.addView(favBadge)

        val selectScrim = View(context).apply {
            layoutParams = FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.MATCH_PARENT
            )
            visibility = View.GONE
        }
        root.addView(selectScrim)

        val selectIndicator = TextView(context).apply {
            gravity = Gravity.CENTER
            bindScaledText(11f, bold = true)
            val size = ThemeEngine.dp(context, 24)
            val lp = FrameLayout.LayoutParams(size, size, Gravity.TOP or Gravity.END).apply {
                val m = ThemeEngine.dp(context, 8)
                setMargins(m, m, m, m)
            }
            layoutParams = lp
            visibility = View.GONE
        }
        root.addView(selectIndicator)

        return CardViewHolder(
            root,
            imageView,
            fileLayout,
            fileIcon,
            fileTitle,
            fileMeta,
            borderOverlay,
            badgeView,
            favBadge,
            selectScrim,
            selectIndicator
        )
    }

    override fun onBindViewHolder(holder: CardViewHolder, position: Int) {
        val item = items[position]
        val aspect = if (config.squareCrop) 1.0f else item.aspectRatio
        val minH = (columnWidthPx * 0.55f).toInt()
        val maxH = (columnWidthPx * 1.90f).toInt()
        val targetHeight = (columnWidthPx * aspect).toInt().coerceIn(minH, maxH)

        val lp = holder.root.layoutParams
        if (lp.height != targetHeight) {
            lp.height = targetHeight
            holder.root.layoutParams = lp
        }

        holder.root.setBackgroundColor(tokens.surfaceCard)
        val radiusPx = ThemeEngine.dpF(context, config.cornerRadiusDp.toFloat())
        ThemeEngine.applyRoundedClip(holder.root, radiusPx)

        holder.imageView.colorFilter = if (config.monochromeMedia) {
            ThemeEngine.grayscaleFilter
        } else {
            null
        }

        if (item.isFile && item.kind != MediaKind.PDF) {
            holder.imageView.visibility = View.GONE
            holder.fileLayout.visibility = View.VISIBLE
            holder.fileIcon.setImageResource(
                if (item.kind == MediaKind.AUDIO) R.drawable.ic_audio else R.drawable.ic_file
            )
            holder.fileIcon.setColorFilter(if (tokens.isExpressive) tokens.primary else tokens.textPrimary)
            holder.fileTitle.text = item.displayName
            holder.fileTitle.setTextColor(tokens.textPrimary)
            holder.fileMeta.text = "${item.formatSize()} · ${item.bucketName}"
            holder.fileMeta.setTextColor(tokens.textSecondary)
        } else {
            holder.imageView.visibility = View.VISIBLE
            holder.fileLayout.visibility = View.GONE
        }

        if (config.showBorder || (item.isFile && !tokens.isExpressive)) {
            holder.borderOverlay.visibility = View.VISIBLE
            holder.borderOverlay.background = GradientDrawable().apply {
                shape = GradientDrawable.RECTANGLE
                cornerRadius = radiusPx
                setColor(Color.TRANSPARENT)
                setStroke(ThemeEngine.dp(context, 1).coerceAtLeast(1), tokens.outline)
            }
        } else {
            holder.borderOverlay.visibility = View.GONE
        }

        if (config.showBadges) {
            holder.badgeView.visibility = View.VISIBLE
            holder.badgeView.text = if (item.isVideo || (item.kind == MediaKind.AUDIO && item.durationMs > 0L)) {
                "\u25B6 ${item.formatDuration()}"
            } else {
                item.shortExtension()
            }
            if (tokens.isExpressive) {
                val fill = when {
                    item.isVideo -> tokens.primaryContainer
                    item.isFile -> tokens.tertiaryContainer
                    else -> tokens.secondaryContainer
                }
                val txtCol = when {
                    item.isVideo -> tokens.onPrimaryContainer
                    item.isFile -> tokens.onTertiaryContainer
                    else -> tokens.onSecondaryContainer
                }
                holder.badgeView.setTextColor(txtCol)
                holder.badgeView.background = ThemeEngine.pillDrawable(
                    fillColor = fill,
                    radiusPx = 999f
                )
            } else {
                holder.badgeView.setTextColor(
                    if (item.isVideo) tokens.textPrimary else tokens.textSecondary
                )
                holder.badgeView.background = ThemeEngine.pillDrawable(
                    fillColor = tokens.overlayBadge,
                    strokeColor = tokens.outlineStrong,
                    radiusPx = ThemeEngine.dpF(context, 6f),
                    strokePx = ThemeEngine.dp(context, 1).coerceAtLeast(1)
                )
            }
        } else {
            holder.badgeView.visibility = View.GONE
        }

        val isFav = favoriteUris.contains(item.uri.toString())
        if (isFav) {
            holder.favBadge.visibility = View.VISIBLE
            holder.favBadge.setColorFilter(if (tokens.isExpressive) tokens.onTertiaryContainer else tokens.textPrimary)
            holder.favBadge.background = ThemeEngine.pillDrawable(
                fillColor = if (tokens.isExpressive) tokens.tertiaryContainer else tokens.overlayBadge,
                strokeColor = if (tokens.isExpressive) Color.TRANSPARENT else tokens.outlineStrong,
                radiusPx = 999f,
                strokePx = if (tokens.isExpressive) 0 else ThemeEngine.dp(context, 1).coerceAtLeast(1)
            )
        } else {
            holder.favBadge.visibility = View.GONE
        }

        if (multiSelectMode) {
            val selectedIndex = selectedOrder.indexOf(item.uri)
            holder.selectIndicator.visibility = View.VISIBLE
            holder.selectScrim.setBackgroundColor(tokens.scrimSelect)
            if (selectedIndex >= 0) {
                holder.selectScrim.visibility = View.VISIBLE
                holder.selectIndicator.text = (selectedIndex + 1).toString()
                holder.selectIndicator.setTextColor(tokens.onPrimary)
                holder.selectIndicator.background = ThemeEngine.pillDrawable(
                    fillColor = tokens.primary,
                    radiusPx = 999f
                )
            } else {
                holder.selectScrim.visibility = View.GONE
                holder.selectIndicator.text = ""
                holder.selectIndicator.background = ThemeEngine.pillDrawable(
                    fillColor = tokens.overlayBadge,
                    strokeColor = tokens.textPrimary,
                    radiusPx = 999f,
                    strokePx = ThemeEngine.dp(context, 1).coerceAtLeast(1)
                )
            }
        } else {
            holder.selectScrim.visibility = View.GONE
            holder.selectIndicator.visibility = View.GONE
        }

        ThemeEngine.applyTypography(holder.root, config)
        if (!item.isFile || item.kind == MediaKind.PDF) {
            ThumbnailLoader.loadThumbnail(context, item, columnWidthPx, targetHeight, holder.imageView)
        } else {
            ThumbnailLoader.cancel(holder.imageView)
        }

        if (animatedPositions.add(item.id)) {
            ThemeEngine.animateCardEntrance(holder.root, (position % 6) * 28L)
        }

        holder.root.setOnClickListener {
            val pos = holder.bindingAdapterPosition
            if (pos != RecyclerView.NO_POSITION) {
                onItemClick(items[pos], pos)
            }
        }
        holder.root.setOnLongClickListener {
            val pos = holder.bindingAdapterPosition
            if (pos != RecyclerView.NO_POSITION) {
                onItemLongClick(items[pos], pos)
            }
            true
        }
    }

    override fun onViewRecycled(holder: CardViewHolder) {
        super.onViewRecycled(holder)
        holder.root.animate().cancel()
        holder.root.alpha = 1f
        holder.root.scaleX = 1f
        holder.root.scaleY = 1f
        holder.root.translationY = 0f
        ThumbnailLoader.cancel(holder.imageView)
        holder.imageView.setImageDrawable(null)
    }

    class CardViewHolder(
        val root: FrameLayout,
        val imageView: ImageView,
        val fileLayout: LinearLayout,
        val fileIcon: ImageView,
        val fileTitle: TextView,
        val fileMeta: TextView,
        val borderOverlay: View,
        val badgeView: TextView,
        val favBadge: ImageView,
        val selectScrim: View,
        val selectIndicator: TextView
    ) : RecyclerView.ViewHolder(root)
}
