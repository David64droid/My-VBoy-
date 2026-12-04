package com.simongellis.vvb.menu

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.ColorFilter
import android.graphics.Paint
import android.graphics.PixelFormat
import android.graphics.drawable.Drawable
import android.net.Uri
import java.io.File
import java.io.FileOutputStream
import java.security.MessageDigest
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt

/** Covers the user picked for their games, kept inside the app. */
object CoverStore {
    private const val MAX_SIZE = 512

    private fun directory(context: Context): File {
        return File(context.filesDir, "covers").apply { mkdirs() }
    }

    private fun key(gameUri: Uri): String {
        val digest = MessageDigest.getInstance("SHA-1").digest(gameUri.toString().toByteArray())
        return digest.joinToString("") { "%02x".format(it) }
    }

    fun file(context: Context, gameUri: Uri): File = File(directory(context), key(gameUri) + ".png")

    fun has(context: Context, gameUri: Uri): Boolean = file(context, gameUri).exists()

    fun remove(context: Context, gameUri: Uri) {
        file(context, gameUri).delete()
    }

    /** Copies the picked image into the app (shrinking it if it's huge). Returns false if it can't be used. */
    fun save(context: Context, gameUri: Uri, imageUri: Uri): Boolean {
        return try {
            val resolver = context.contentResolver
            val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
            resolver.openInputStream(imageUri)?.use { BitmapFactory.decodeStream(it, null, bounds) }
            if (bounds.outWidth <= 0 || bounds.outHeight <= 0) {
                return false
            }

            var sample = 1
            while (max(bounds.outWidth, bounds.outHeight) / sample > MAX_SIZE * 2) {
                sample *= 2
            }
            val options = BitmapFactory.Options().apply { inSampleSize = sample }
            val decoded = resolver.openInputStream(imageUri)?.use {
                BitmapFactory.decodeStream(it, null, options)
            } ?: return false

            val scale = min(1f, MAX_SIZE.toFloat() / max(decoded.width, decoded.height))
            val bitmap = if (scale < 1f) {
                Bitmap.createScaledBitmap(
                    decoded,
                    (decoded.width * scale).roundToInt().coerceAtLeast(1),
                    (decoded.height * scale).roundToInt().coerceAtLeast(1),
                    true
                )
            } else {
                decoded
            }
            FileOutputStream(file(context, gameUri)).use { bitmap.compress(Bitmap.CompressFormat.PNG, 100, it) }
            true
        } catch (_: Exception) {
            false
        } catch (_: OutOfMemoryError) {
            false
        }
    }
}

private val SMALL_WORDS = setOf("the", "of", "a", "an", "and", "de", "del", "la", "el", "los", "las", "y")

private val PLACEHOLDER_COLORS = intArrayOf(
    0xFFAB47BC.toInt(), // purple
    0xFF5C6BC0.toInt(), // indigo
    0xFF26A69A.toInt(), // teal
    0xFFEF5350.toInt(), // red
    0xFFFFA726.toInt(), // orange
    0xFF66BB6A.toInt(), // green
    0xFF29B6F6.toInt(), // light blue
    0xFF8D6E63.toInt(), // brown
)

/** "Pokemon Quetzal" -> "PQ" */
fun initialsFor(name: String): String {
    val cleaned = name.replace(Regex("[(\\[].*?[)\\]]"), " ")
    val words = cleaned.split(Regex("[^\\p{L}\\p{N}]+")).filter { it.isNotEmpty() }
    val significant = words.filter { it.lowercase() !in SMALL_WORDS }.ifEmpty { words }
    val letters = when {
        significant.size >= 2 -> "" + significant[0].first() + significant[1].first()
        significant.size == 1 -> significant[0].take(2)
        else -> "?"
    }
    return letters.uppercase()
}

fun placeholderColorFor(name: String): Int {
    return PLACEHOLDER_COLORS[Math.floorMod(name.lowercase().hashCode(), PLACEHOLDER_COLORS.size)]
}

/** A colored square with the game's initials, for games that have no cover. */
class InitialsDrawable(private val text: String, color: Int) : Drawable() {
    private val _background = Paint().apply { this.color = color }
    private val _textPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        this.color = Color.WHITE
        textAlign = Paint.Align.CENTER
    }

    override fun draw(canvas: Canvas) {
        val b = bounds
        canvas.drawRect(b, _background)
        _textPaint.textSize = b.height() * 0.42f
        val baseline = b.exactCenterY() - (_textPaint.descent() + _textPaint.ascent()) / 2f
        canvas.drawText(text, b.exactCenterX(), baseline, _textPaint)
    }

    override fun setAlpha(alpha: Int) {}

    override fun setColorFilter(colorFilter: ColorFilter?) {}

    @Deprecated("Deprecated in Java")
    override fun getOpacity(): Int = PixelFormat.OPAQUE
}
