package com.pokescan.ai.camera

import android.graphics.Bitmap
import android.graphics.Point
import java.io.ByteArrayOutputStream
import kotlin.math.max
import kotlin.math.roundToInt

internal const val MAX_CAPTURE_DIM = 1280
private const val MAX_JPEG_BYTES = 360_000

internal fun scaledDimensions(width: Int, height: Int, maxDim: Int = MAX_CAPTURE_DIM): Point {
    val scale = minOf(1.0, maxDim.toDouble() / max(width, height).coerceAtLeast(1))
    return Point(
        (width * scale).roundToInt().coerceAtLeast(1),
        (height * scale).roundToInt().coerceAtLeast(1)
    )
}

internal fun compressBitmapToJpeg(initial: Bitmap): ByteArray {
    var bitmap = initial
    val out = ByteArrayOutputStream(65_536)
    try {
        out.reset()
        check(bitmap.compress(Bitmap.CompressFormat.JPEG, 74, out))
        if (out.size() < MAX_JPEG_BYTES) return out.toByteArray()

        out.reset()
        check(bitmap.compress(Bitmap.CompressFormat.JPEG, 62, out))
        if (out.size() < MAX_JPEG_BYTES) return out.toByteArray()

        while (true) {
            val old = bitmap
            bitmap = Bitmap.createScaledBitmap(
                old,
                max(1, old.width * 4 / 5),
                max(1, old.height * 4 / 5),
                true
            )
            old.recycle()
            out.reset()
            check(bitmap.compress(Bitmap.CompressFormat.JPEG, 62, out))
            if (out.size() < MAX_JPEG_BYTES || max(bitmap.width, bitmap.height) <= 320) {
                return out.toByteArray()
            }
        }
    } finally {
        if (!bitmap.isRecycled) bitmap.recycle()
    }
}
