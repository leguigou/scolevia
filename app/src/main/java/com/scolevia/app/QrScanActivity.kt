package com.scolevia.app

import android.content.Context
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.Path
import android.graphics.Rect
import android.graphics.RectF
import android.util.AttributeSet
import android.view.View
import androidx.core.view.ViewCompat
import androidx.core.view.WindowCompat
import androidx.core.view.WindowInsetsCompat
import com.journeyapps.barcodescanner.BarcodeView
import com.journeyapps.barcodescanner.CaptureActivity
import com.journeyapps.barcodescanner.DecoratedBarcodeView
import com.journeyapps.barcodescanner.ViewfinderView

class QrScanActivity : CaptureActivity() {
    override fun initializeContent(): DecoratedBarcodeView {
        WindowCompat.setDecorFitsSystemWindows(window, false)
        setContentView(R.layout.qr_scan)
        val root = findViewById<View>(R.id.qr_scan_root)
        ViewCompat.setOnApplyWindowInsetsListener(root) { view, insets ->
            val safe = insets.getInsets(WindowInsetsCompat.Type.systemBars() or WindowInsetsCompat.Type.displayCutout())
            view.setPadding(safe.left, safe.top, safe.right, safe.bottom)
            insets
        }
        ViewCompat.requestApplyInsets(root)
        findViewById<View>(R.id.qr_scan_close).setOnClickListener { finish() }
        return findViewById(R.id.qr_scan_preview)
    }
}

class SquareBarcodeView(context: Context, attrs: AttributeSet) : BarcodeView(context, attrs) {
    override fun calculateFramingRect(container: Rect, surface: Rect): Rect {
        val visible = Rect(container)
        if (!visible.intersect(surface)) return super.calculateFramingRect(container, surface)
        val edge = (minOf(visible.width(), visible.height()) * 0.78f).toInt().coerceAtMost(320.dp(context).toInt())
        visible.inset((visible.width() - edge) / 2, (visible.height() - edge) / 2)
        // Keep equal sides even when centering rounds differently on the two axes.
        visible.right = visible.left + edge
        visible.bottom = visible.top + edge
        return visible
    }
}

class QrSquareFinder(context: Context, attrs: AttributeSet) : ViewfinderView(context, attrs) {
    private val outline = Path()
    private val corners = Path()
    private val area = RectF()
    private val dim = 0xBF06192C.toInt()
    private val accent = 0xFF42E1D2.toInt()

    override fun onDraw(canvas: Canvas) {
        val frame = cameraPreview?.framingRect
        if (frame == null) {
            canvas.drawColor(dim)
            return
        }
        area.set(frame)
        val rounding = 16.dp(context)
        outline.rewind()
        outline.addRoundRect(area, rounding, rounding, Path.Direction.CW)
        val saved = canvas.save()
        canvas.clipOutPath(outline)
        canvas.drawColor(dim)
        canvas.restoreToCount(saved)

        paint.color = 0xA6ECF9FF.toInt()
        paint.style = Paint.Style.STROKE
        paint.strokeWidth = 1.dp(context)
        canvas.drawPath(outline, paint)

        val length = minOf(30.dp(context), area.width() / 4)
        val radius = minOf(rounding, length)
        corners.rewind()
        corners.moveTo(area.left, area.top + length)
        corners.lineTo(area.left, area.top + radius)
        corners.quadTo(area.left, area.top, area.left + radius, area.top)
        corners.lineTo(area.left + length, area.top)
        paint.color = accent
        paint.strokeWidth = 4.dp(context)
        paint.strokeCap = Paint.Cap.ROUND
        for (rotation in 0..3) {
            val transform = canvas.save()
            canvas.rotate(rotation * 90f, area.centerX(), area.centerY())
            canvas.drawPath(corners, paint)
            canvas.restoreToCount(transform)
        }
    }
}

private fun Int.dp(context: Context): Float = this * context.resources.displayMetrics.density
