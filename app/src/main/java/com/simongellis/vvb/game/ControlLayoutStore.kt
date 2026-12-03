package com.simongellis.vvb.game

import android.content.Context
import android.content.SharedPreferences
import android.content.res.Configuration
import android.graphics.PointF
import androidx.core.content.edit
import androidx.preference.PreferenceManager

/**
 * Remembers where the user moved each on-screen control, and how big they made it.
 * Positions are stored as a fraction of the gamepad's width/height (an offset from the
 * default position), sizes as a scale factor (1 = default size), both separately for
 * portrait and landscape.
 */
class ControlLayoutStore(private val context: Context) {
    private val prefs: SharedPreferences = PreferenceManager.getDefaultSharedPreferences(context)

    private val suffix: String
        get() = if (context.resources.configuration.orientation == Configuration.ORIENTATION_PORTRAIT) {
            "port"
        } else {
            "land"
        }

    private fun key(name: String, axis: String) = "control_pos_${suffix}_${name}_$axis"

    private fun scaleKey(name: String) = "control_scale_${suffix}_$name"

    /** Grid size in dp. 0 means no grid. */
    var gridSize: Int
        get() = prefs.getInt(GRID_KEY, 0)
        set(value) = prefs.edit { putInt(GRID_KEY, value) }

    fun get(name: String): PointF? {
        val kx = key(name, "x")
        val ky = key(name, "y")
        if (!prefs.contains(kx) || !prefs.contains(ky)) {
            return null
        }
        return PointF(prefs.getFloat(kx, 0f), prefs.getFloat(ky, 0f))
    }

    fun put(name: String, fractionX: Float, fractionY: Float) {
        prefs.edit {
            putFloat(key(name, "x"), fractionX)
            putFloat(key(name, "y"), fractionY)
        }
    }

    /** Size multiplier of a control (1 = default size). */
    fun getScale(name: String): Float {
        return prefs.getFloat(scaleKey(name), 1f).coerceIn(MIN_SCALE, MAX_SCALE)
    }

    fun putScale(name: String, scale: Float) {
        prefs.edit { putFloat(scaleKey(name), scale.coerceIn(MIN_SCALE, MAX_SCALE)) }
    }

    /** Forget every saved position and size for the current orientation. */
    fun clear() {
        val prefixes = listOf("control_pos_${suffix}_", "control_scale_${suffix}_")
        val keys = prefs.all.keys.filter { key -> prefixes.any { key.startsWith(it) } }
        prefs.edit {
            keys.forEach { remove(it) }
        }
    }

    companion object {
        private const val GRID_KEY = "control_grid_size"
        const val MIN_SCALE = 0.5f
        const val MAX_SCALE = 2f
    }
}
