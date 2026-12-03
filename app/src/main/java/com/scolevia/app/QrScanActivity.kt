package com.scolevia.app

import android.Manifest
import android.app.Activity
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.Path
import android.graphics.Rect
import android.graphics.RectF
import android.os.Bundle
import android.util.AttributeSet
import android.view.KeyEvent
import android.view.View
import android.widget.Button
import android.widget.TextView
import androidx.activity.ComponentActivity
import androidx.activity.result.contract.ActivityResultContracts
import androidx.core.view.ViewCompat
import androidx.core.view.WindowCompat
import androidx.core.view.WindowInsetsCompat
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.lifecycleScope
import com.google.zxing.BarcodeFormat
import com.google.zxing.client.android.Intents
import com.journeyapps.barcodescanner.BarcodeView
import com.journeyapps.barcodescanner.CaptureManager
import com.journeyapps.barcodescanner.DecoratedBarcodeView
import com.journeyapps.barcodescanner.ViewfinderView
import java.io.IOException
import kotlinx.coroutines.launch

class QrScanActivity : ComponentActivity() {
    private lateinit var preview: DecoratedBarcodeView
    private lateinit var capture: CaptureManager
    private lateinit var hint: TextView
    private lateinit var importButton: Button
    private var pickingImage = false
    private var readingImage = false

    private val cameraPermission = registerForActivityResult(ActivityResultContracts.RequestPermission()) { granted ->
        if (granted) {
            hint.setText(R.string.qr_scan_hint)
            resumeCameraIfReady()
        }
    }

    private val imagePicker = registerForActivityResult(ActivityResultContracts.OpenDocument()) { image ->
        pickingImage = false
        if (image == null) {
            importButton.isEnabled = true
            resumeCameraIfReady()
        } else {
            readingImage = true
            hint.setText(R.string.qr_scan_reading_image)
            lifecycleScope.launch {
                val contents = try {
                    readQrImage(contentResolver, image)
                } catch (_: IOException) {
                    null
                } catch (_: SecurityException) {
                    null
                }
                readingImage = false
                if (contents != null) {
                    val result = Intent(Intents.Scan.ACTION)
                        .putExtra(Intents.Scan.RESULT, contents)
                        .putExtra(Intents.Scan.RESULT_FORMAT, BarcodeFormat.QR_CODE.name)
                    setResult(Activity.RESULT_OK, result)
                    finish()
                } else {
                    importButton.isEnabled = true
                    hint.setText(R.string.qr_scan_no_code)
                    resumeCameraIfReady()
                }
            }
        }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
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
        preview = findViewById(R.id.qr_scan_preview)
        hint = findViewById(R.id.qr_scan_status)
        importButton = findViewById(R.id.qr_scan_import)
        pickingImage = savedInstanceState?.getBoolean(PickingImage) ?: false
        importButton.isEnabled = !pickingImage
        importButton.setOnClickListener {
            pickingImage = true
            importButton.isEnabled = false
            imagePicker.launch(arrayOf("image/*"))
        }
        capture = CaptureManager(this, preview)
        capture.initializeFromIntent(intent, savedInstanceState)
        capture.decode()
        if (!hasCameraPermission()) {
            hint.setText(R.string.qr_scan_camera_denied)
            if (savedInstanceState == null) cameraPermission.launch(Manifest.permission.CAMERA)
        }
    }

    override fun onResume() {
        super.onResume()
        if (canResumeCamera()) capture.onResume()
    }

    override fun onPause() {
        super.onPause()
        capture.onPause()
    }

    override fun onDestroy() {
        super.onDestroy()
        capture.onDestroy()
    }

    override fun onSaveInstanceState(outState: Bundle) {
        super.onSaveInstanceState(outState)
        outState.putBoolean(PickingImage, pickingImage)
        capture.onSaveInstanceState(outState)
    }

    override fun onKeyDown(keyCode: Int, event: KeyEvent): Boolean =
        preview.onKeyDown(keyCode, event) || super.onKeyDown(keyCode, event)

    private fun resumeCameraIfReady() {
        if (canResumeCamera() && lifecycle.currentState.isAtLeast(Lifecycle.State.RESUMED)) capture.onResume()
    }

    private fun canResumeCamera() = !pickingImage && !readingImage && hasCameraPermission()

    private fun hasCameraPermission() =
        checkSelfPermission(Manifest.permission.CAMERA) == PackageManager.PERMISSION_GRANTED

    private companion object {
        const val PickingImage = "pickingImage"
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
