package com.scolevia.app

import android.content.ContentResolver
import android.graphics.BitmapFactory
import android.net.Uri
import com.google.zxing.BinaryBitmap
import com.google.zxing.DecodeHintType
import com.google.zxing.RGBLuminanceSource
import com.google.zxing.common.HybridBinarizer
import com.google.zxing.qrcode.QRCodeReader
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

internal suspend fun readQrImage(resolver: ContentResolver, image: Uri): String? = withContext(Dispatchers.IO) {
    val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
    resolver.openInputStream(image)?.use { BitmapFactory.decodeStream(it, null, bounds) }
    if (bounds.outWidth < 1 || bounds.outHeight < 1) return@withContext null
    val options = BitmapFactory.Options()
    options.inSampleSize = 1
    while (maxOf(bounds.outWidth, bounds.outHeight) / options.inSampleSize > 2048) options.inSampleSize *= 2
    val bitmap = resolver.openInputStream(image)?.use { BitmapFactory.decodeStream(it, null, options) }
        ?: return@withContext null
    try {
        val pixels = IntArray(bitmap.width * bitmap.height)
        bitmap.getPixels(pixels, 0, bitmap.width, 0, 0, bitmap.width, bitmap.height)
        val source = RGBLuminanceSource(bitmap.width, bitmap.height, pixels)
        val hints = mapOf(DecodeHintType.TRY_HARDER to true)
        runCatching { QRCodeReader().decode(BinaryBitmap(HybridBinarizer(source)), hints).text }
            .recoverCatching { QRCodeReader().decode(BinaryBitmap(HybridBinarizer(source.invert())), hints).text }
            .getOrNull()
    } finally {
        bitmap.recycle()
    }
}
