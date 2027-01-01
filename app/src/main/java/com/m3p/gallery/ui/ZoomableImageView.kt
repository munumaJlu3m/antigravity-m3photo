package com.m3p.gallery.ui

import android.content.Context
import android.graphics.Bitmap
import android.graphics.Matrix
import android.graphics.PointF
import android.graphics.RectF
import android.view.GestureDetector
import android.view.MotionEvent
import android.view.ScaleGestureDetector
import android.widget.ImageView

class ZoomableImageView(context: Context) : ImageView(context) {

    var onSingleTap: (() -> Unit)? = null

    private val drawMatrix = Matrix()
    private val matrixValues = FloatArray(9)
    private var currentScale = 1f
    private var baseScale = 1f
    private var minScale = 1f
    private var maxScale = 4.5f
    private var bitmapWidth = 0
    private var bitmapHeight = 0

    private val lastTouch = PointF()
    private var isDragging = false

    private val scaleDetector = ScaleGestureDetector(
        context,
        object : ScaleGestureDetector.SimpleOnScaleGestureListener() {
            override fun onScale(detector: ScaleGestureDetector): Boolean {
                val factor = detector.scaleFactor
                val targetScale = (currentScale * factor).coerceIn(minScale, maxScale)
                val appliedFactor = targetScale / currentScale
                if (appliedFactor != 1f) {
                    drawMatrix.postScale(appliedFactor, appliedFactor, detector.focusX, detector.focusY)
                    currentScale = targetScale
                    clampTranslation()
                    imageMatrix = drawMatrix
                }
                return true
            }
        }
    )

    private val gestureDetector = GestureDetector(
        context,
        object : GestureDetector.SimpleOnGestureListener() {
            override fun onSingleTapConfirmed(e: MotionEvent): Boolean {
                onSingleTap?.invoke()
                return true
            }

            override fun onDoubleTap(e: MotionEvent): Boolean {
                val target = if (currentScale > 1.25f) 1f else 2.5f
                val factor = target / currentScale
                drawMatrix.postScale(factor, factor, e.x, e.y)
                currentScale = target
                clampTranslation()
                imageMatrix = drawMatrix
                return true
            }
        }
    )

    init {
        scaleType = ScaleType.MATRIX
    }

    override fun setImageBitmap(bm: Bitmap?) {
        super.setImageBitmap(bm)
        bitmapWidth = bm?.width ?: 0
        bitmapHeight = bm?.height ?: 0
        resetZoom()
    }

    override fun onSizeChanged(w: Int, h: Int, oldw: Int, oldh: Int) {
        super.onSizeChanged(w, h, oldw, oldh)
        if (w > 0 && h > 0) {
            resetZoom()
        }
    }

    fun resetZoom() {
        val viewW = width.toFloat()
        val viewH = height.toFloat()
        if (viewW <= 0f || viewH <= 0f || bitmapWidth <= 0 || bitmapHeight <= 0) return

        val scale = minOf(viewW / bitmapWidth.toFloat(), viewH / bitmapHeight.toFloat())
        baseScale = scale
        currentScale = 1f
        val dx = (viewW - bitmapWidth * scale) * 0.5f
        val dy = (viewH - bitmapHeight * scale) * 0.5f
        drawMatrix.reset()
        drawMatrix.postScale(scale, scale)
        drawMatrix.postTranslate(dx, dy)
        imageMatrix = drawMatrix
    }

    private fun clampTranslation() {
        val viewW = width.toFloat()
        val viewH = height.toFloat()
        if (viewW <= 0f || viewH <= 0f || bitmapWidth <= 0 || bitmapHeight <= 0) return

        val rect = RectF(0f, 0f, bitmapWidth.toFloat(), bitmapHeight.toFloat())
        drawMatrix.mapRect(rect)

        var dx = 0f
        var dy = 0f
        if (rect.width() <= viewW) {
            dx = (viewW - rect.width()) * 0.5f - rect.left
        } else {
            if (rect.left > 0f) dx = -rect.left
            else if (rect.right < viewW) dx = viewW - rect.right
        }
        if (rect.height() <= viewH) {
            dy = (viewH - rect.height()) * 0.5f - rect.top
        } else {
            if (rect.top > 0f) dy = -rect.top
            else if (rect.bottom < viewH) dy = viewH - rect.bottom
        }
        if (dx != 0f || dy != 0f) {
            drawMatrix.postTranslate(dx, dy)
        }
    }

    override fun canScrollHorizontally(direction: Int): Boolean {
        if (currentScale <= 1.02f) return false
        val rect = RectF(0f, 0f, bitmapWidth.toFloat(), bitmapHeight.toFloat())
        drawMatrix.mapRect(rect)
        return if (direction < 0) {
            rect.left < -2f
        } else {
            rect.right > width + 2f
        }
    }

    override fun onTouchEvent(event: MotionEvent): Boolean {
        gestureDetector.onTouchEvent(event)
        scaleDetector.onTouchEvent(event)

        when (event.actionMasked) {
            MotionEvent.ACTION_DOWN -> {
                lastTouch.set(event.x, event.y)
                isDragging = true
                parent?.requestDisallowInterceptTouchEvent(currentScale > 1.02f || event.pointerCount > 1)
            }
            MotionEvent.ACTION_POINTER_DOWN -> {
                parent?.requestDisallowInterceptTouchEvent(true)
            }
            MotionEvent.ACTION_MOVE -> {
                if (isDragging && !scaleDetector.isInProgress && currentScale > 1.02f) {
                    val dx = event.x - lastTouch.x
                    val dy = event.y - lastTouch.y
                    drawMatrix.postTranslate(dx, dy)
                    clampTranslation()
                    imageMatrix = drawMatrix
                    lastTouch.set(event.x, event.y)
                    val atLeftEdge = !canScrollHorizontally(-1) && dx > 0
                    val atRightEdge = !canScrollHorizontally(1) && dx < 0
                    parent?.requestDisallowInterceptTouchEvent(!(atLeftEdge || atRightEdge))
                } else if (!scaleDetector.isInProgress && currentScale <= 1.02f) {
                    parent?.requestDisallowInterceptTouchEvent(false)
                }
            }
            MotionEvent.ACTION_UP, MotionEvent.ACTION_CANCEL -> {
                isDragging = false
                parent?.requestDisallowInterceptTouchEvent(false)
            }
        }
        drawMatrix.getValues(matrixValues)
        return true
    }
}
