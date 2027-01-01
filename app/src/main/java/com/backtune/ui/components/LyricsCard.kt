package com.backtune.ui.components

import android.content.ClipData
import android.content.Context
import android.content.Intent
import android.graphics.Bitmap
import android.graphics.BitmapShader
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.LinearGradient
import android.graphics.Paint
import android.graphics.RectF
import android.graphics.Shader
import android.graphics.Typeface
import android.text.Layout
import android.text.StaticLayout
import android.text.TextPaint
import android.text.TextUtils
import androidx.core.content.FileProvider
import androidx.core.graphics.drawable.toBitmap
import coil.imageLoader
import coil.request.ImageRequest
import coil.request.SuccessResult
import com.backtune.R
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File

/** Draws a few chosen lyric lines on a picture and opens the share sheet. */
object LyricsCard {

    const val MAX_LINES = 6
    private const val WIDTH = 1080
    private const val HEIGHT = 1350
    private const val MARGIN = 96f
    private const val COVER = 150

    suspend fun share(context: Context, lines: List<String>, title: String, artist: String, artworkUrl: String?, color: Int) {
        val file = withContext(Dispatchers.IO) {
            val cover = artworkUrl?.let { loadCover(context, it) }
            val bitmap = draw(lines, title, artist, cover, color)
            File(context.cacheDir, "shared").apply { mkdirs() }.let { File(it, "lyrics.png") }.also { f ->
                f.outputStream().use { bitmap.compress(Bitmap.CompressFormat.PNG, 100, it) }
                bitmap.recycle()
            }
        }
        val uri = FileProvider.getUriForFile(context, context.packageName + ".files", file)
        val send = Intent(Intent.ACTION_SEND)
            .setType("image/png")
            .putExtra(Intent.EXTRA_STREAM, uri)
            .addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
        // Lets the share sheet show a preview of the picture.
        send.clipData = ClipData.newRawUri(null, uri)
        context.startActivity(Intent.createChooser(send, context.getString(R.string.lyrics_share_card)))
    }

    private suspend fun loadCover(context: Context, url: String): Bitmap? = runCatching {
        val request = ImageRequest.Builder(context).data(url).size(COVER * 2).allowHardware(false).build()
        (context.imageLoader.execute(request) as? SuccessResult)?.drawable?.toBitmap()
    }.getOrNull()

    private fun draw(lines: List<String>, title: String, artist: String, cover: Bitmap?, color: Int): Bitmap {
        val bitmap = Bitmap.createBitmap(WIDTH, HEIGHT, Bitmap.Config.ARGB_8888)
        val canvas = Canvas(bitmap)
        val hsv = FloatArray(3).also { Color.colorToHSV(color, it) }
        // Dark enough for white text whatever the theme colour is.
        val top = Color.HSVToColor(floatArrayOf(hsv[0], hsv[1].coerceIn(0.35f, 0.75f), 0.48f))
        val bottom = Color.HSVToColor(floatArrayOf(hsv[0], hsv[1].coerceIn(0.35f, 0.75f), 0.16f))
        canvas.drawPaint(Paint().apply {
            shader = LinearGradient(0f, 0f, 0f, HEIGHT.toFloat(), top, bottom, Shader.TileMode.CLAMP)
        })

        val textWidth = (WIDTH - 2 * MARGIN).toInt()
        val room = HEIGHT - 2 * MARGIN - COVER - 80
        val text = lines.joinToString("\n")
        val paint = TextPaint(Paint.ANTI_ALIAS_FLAG).apply {
            this.color = Color.WHITE
            typeface = Typeface.create(Typeface.DEFAULT, Typeface.BOLD)
            textSize = 76f
        }
        var layout = layout(text, paint, textWidth)
        while (layout.height > room && paint.textSize > 30f) {
            paint.textSize -= 4f
            layout = layout(text, paint, textWidth)
        }
        canvas.save()
        canvas.translate(MARGIN, MARGIN + ((room - layout.height) / 2f).coerceAtLeast(0f))
        layout.draw(canvas)
        canvas.restore()

        val footerTop = HEIGHT - MARGIN - COVER
        var textLeft = MARGIN
        if (cover != null) {
            val side = minOf(cover.width, cover.height)
            val square = Bitmap.createBitmap(cover, (cover.width - side) / 2, (cover.height - side) / 2, side, side)
            val scaled = Bitmap.createScaledBitmap(square, COVER, COVER, true)
            canvas.save()
            canvas.translate(MARGIN, footerTop)
            canvas.drawRoundRect(
                RectF(0f, 0f, COVER.toFloat(), COVER.toFloat()), 24f, 24f,
                Paint(Paint.ANTI_ALIAS_FLAG).apply {
                    shader = BitmapShader(scaled, Shader.TileMode.CLAMP, Shader.TileMode.CLAMP)
                },
            )
            canvas.restore()
            textLeft += COVER + 32f
        }
        val small = TextPaint(paint).apply { textSize = 40f }
        val available = WIDTH - MARGIN - textLeft
        canvas.drawText(ellipsize(title, small, available), textLeft, footerTop + 66f, small)
        small.typeface = Typeface.DEFAULT
        small.textSize = 34f
        small.alpha = 190
        canvas.drawText(ellipsize(artist, small, available), textLeft, footerTop + 118f, small)
        return bitmap
    }

    private fun ellipsize(text: String, paint: TextPaint, width: Float) =
        TextUtils.ellipsize(text, paint, width, TextUtils.TruncateAt.END).toString()

    private fun layout(text: String, paint: TextPaint, width: Int): StaticLayout =
        StaticLayout.Builder.obtain(text, 0, text.length, paint, width)
            .setAlignment(Layout.Alignment.ALIGN_NORMAL)
            .setLineSpacing(0f, 1.18f)
            .build()
}
