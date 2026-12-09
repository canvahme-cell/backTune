package com.backtune.ui.theme

import android.content.Context
import android.graphics.Bitmap
import android.graphics.drawable.BitmapDrawable
import androidx.compose.ui.graphics.Color
import coil.imageLoader
import coil.request.ImageRequest
import coil.request.SuccessResult
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/**
 * Extracts a muted, visually pleasing ambient color from a remote artwork URL
 * using Coil's cache and a tiny downsampled bitmap, requiring no extra library.
 */
suspend fun extractAmbientColor(context: Context, artworkUrl: String?): Color? {
    if (artworkUrl.isNullOrBlank()) return null
    return withContext(Dispatchers.IO) {
        runCatching {
            val request = ImageRequest.Builder(context)
                .data(artworkUrl)
                .size(24, 24)
                .allowHardware(false)
                .build()
            val result = context.imageLoader.execute(request) as? SuccessResult ?: return@runCatching null
            val bitmap = (result.drawable as? BitmapDrawable)?.bitmap ?: return@runCatching null
            dominantColorFromBitmap(bitmap)
        }.getOrNull()
    }
}

private fun dominantColorFromBitmap(bitmap: Bitmap): Color? {
    var rSum = 0L
    var gSum = 0L
    var bSum = 0L
    var count = 0L
    for (y in 0 until bitmap.height) {
        for (x in 0 until bitmap.width) {
            val pixel = bitmap.getPixel(x, y)
            val alpha = (pixel ushr 24) and 0xFF
            if (alpha < 128) continue
            val r = (pixel ushr 16) and 0xFF
            val g = (pixel ushr 8) and 0xFF
            val b = pixel and 0xFF
            // Skip near-black and near-white pixels so the ambient tint has character.
            val max = maxOf(r, g, b)
            val min = minOf(r, g, b)
            if (max < 30 || min > 235) continue
            val weight = (max - min + 16).toLong()
            rSum += r * weight
            gSum += g * weight
            bSum += b * weight
            count += weight
        }
    }
    if (count == 0L) return null
    return Color(
        red = (rSum / count).toInt().coerceIn(0, 255),
        green = (gSum / count).toInt().coerceIn(0, 255),
        blue = (bSum / count).toInt().coerceIn(0, 255),
    )
}
