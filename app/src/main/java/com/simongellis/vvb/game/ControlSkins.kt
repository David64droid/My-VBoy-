package com.simongellis.vvb.game

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.net.Uri
import java.io.File
import java.io.FileOutputStream
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt

/**
 * Custom PNG images for the on-screen controls. Each one is copied into the app's own
 * storage, so it keeps working even if the original file is moved or deleted.
 */
object ControlSkins {
    /** Layout ids of the controls that can have a skin. */
    val CONTROL_NAMES = listOf("lt", "rt", "a", "b", "start", "select", "dpad_left", "dpad_right")

    private const val MAX_SIZE = 512

    private fun file(context: Context, name: String) =
        File(File(context.filesDir, "control_skins"), "$name.png")

    fun has(context: Context, name: String) = file(context, name).exists()

    fun load(context: Context, name: String): Bitmap? {
        val file = file(context, name)
        return if (file.exists()) BitmapFactory.decodeFile(file.path) else null
    }

    /** Copy the image at [uri] in as the skin for [name]. Returns false if it isn't a usable image. */
    fun import(context: Context, name: String, uri: Uri): Boolean {
        return try {
            val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
            context.contentResolver.openInputStream(uri)?.use { BitmapFactory.decodeStream(it, null, bounds) }
            if (bounds.outWidth <= 0 || bounds.outHeight <= 0) return false

            // Don't load huge images at full size
            var sample = 1
            while (bounds.outWidth / sample > MAX_SIZE * 2 || bounds.outHeight / sample > MAX_SIZE * 2) {
                sample *= 2
            }
            val options = BitmapFactory.Options().apply { inSampleSize = sample }
            val decoded = context.contentResolver.openInputStream(uri)?.use {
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

            val target = file(context, name)
            target.parentFile?.mkdirs()
            FileOutputStream(target).use { bitmap.compress(Bitmap.CompressFormat.PNG, 100, it) }
            true
        } catch (_: Exception) {
            false
        }
    }

    fun remove(context: Context, name: String) {
        file(context, name).delete()
    }

    fun removeAll(context: Context) {
        CONTROL_NAMES.forEach { remove(context, it) }
    }
}
