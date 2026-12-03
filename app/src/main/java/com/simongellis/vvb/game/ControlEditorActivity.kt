package com.simongellis.vvb.game

import android.content.pm.ActivityInfo
import android.content.res.Configuration
import android.os.Bundle
import android.view.View
import android.widget.SeekBar
import androidx.appcompat.app.AppCompatActivity
import androidx.core.view.WindowCompat
import androidx.core.view.WindowInsetsCompat
import androidx.core.view.WindowInsetsControllerCompat
import com.simongellis.vvb.R
import com.simongellis.vvb.databinding.ControlEditorActivityBinding
import kotlin.math.roundToInt

/**
 * Lets the user drag the on-screen controls around (optionally snapping to a grid) and resize
 * each one independently: tap a control to select it, then use the size slider.
 * Positions and sizes are saved as soon as they change.
 */
class ControlEditorActivity : AppCompatActivity() {
    private lateinit var _binding: ControlEditorActivityBinding
    private lateinit var _store: ControlLayoutStore
    private var _sizeTracking = false

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        val preferences = GamePreferences(this)
        requestedOrientation = if (preferences.videoMode.supportsPortrait) {
            ActivityInfo.SCREEN_ORIENTATION_UNSPECIFIED
        } else {
            ActivityInfo.SCREEN_ORIENTATION_LANDSCAPE
        }

        _binding = ControlEditorActivityBinding.inflate(layoutInflater)
        setContentView(_binding.root)
        _store = ControlLayoutStore(this)

        if (resources.configuration.orientation == Configuration.ORIENTATION_LANDSCAPE) {
            hideSystemUI()
        }

        _binding.editorGamepad.apply {
            setPreferences(preferences)
            visibility = View.VISIBLE // show the controls even if they're off for the current video mode
            editMode = true
            onControlSelected = { name, scale -> showSelection(name, scale) }
        }

        _binding.sizeSeekbar.apply {
            max = SIZE_MAX_PERCENT - SIZE_MIN_PERCENT
            setOnSeekBarChangeListener(object : SeekBar.OnSeekBarChangeListener {
                override fun onProgressChanged(seekBar: SeekBar, value: Int, fromUser: Boolean) {
                    if (!fromUser) return
                    val percent = value + SIZE_MIN_PERCENT
                    updateSizeLabel(_binding.editorGamepad.selectedControlName, percent)
                    // while dragging the slider, skip the expensive sharp re-render
                    _binding.editorGamepad.setSelectedScale(percent / 100f, crisp = !_sizeTracking)
                }

                override fun onStartTrackingTouch(seekBar: SeekBar) {
                    _sizeTracking = true
                }

                override fun onStopTrackingTouch(seekBar: SeekBar) {
                    _sizeTracking = false
                    val percent = seekBar.progress + SIZE_MIN_PERCENT
                    _binding.editorGamepad.setSelectedScale(percent / 100f, crisp = true)
                }
            })
        }
        showSelection(null, 1f)

        _binding.gridSeekbar.apply {
            max = 100
            progress = _store.gridSize.coerceIn(0, 100)
            setOnSeekBarChangeListener(object : SeekBar.OnSeekBarChangeListener {
                override fun onProgressChanged(seekBar: SeekBar, value: Int, fromUser: Boolean) {
                    applyGridSize(value)
                }

                override fun onStartTrackingTouch(seekBar: SeekBar) {}

                override fun onStopTrackingTouch(seekBar: SeekBar) {}
            })
        }
        applyGridSize(_binding.gridSeekbar.progress)

        _binding.resetButton.setOnClickListener {
            _store.clear()
            _binding.editorGamepad.reloadLayout()
            // sizes went back to default too
            showSelection(
                _binding.editorGamepad.selectedControlName,
                1f
            )
        }
        _binding.doneButton.setOnClickListener { finish() }
    }

    private fun applyGridSize(value: Int) {
        _store.gridSize = value
        _binding.gridLabel.text = if (value == 0) {
            getString(R.string.control_editor_grid_off)
        } else {
            getString(R.string.control_editor_grid_value, value)
        }
        _binding.editorGamepad.gridSizePx = (value * resources.displayMetrics.density).roundToInt()
    }

    /** Point the size slider at the picked control (or disable it when nothing is picked). */
    private fun showSelection(name: String?, scale: Float) {
        val percent = (scale * 100).roundToInt().coerceIn(SIZE_MIN_PERCENT, SIZE_MAX_PERCENT)
        _binding.sizeSeekbar.apply {
            isEnabled = name != null
            progress = percent - SIZE_MIN_PERCENT
        }
        updateSizeLabel(name, percent)
    }

    private fun updateSizeLabel(name: String?, percent: Int) {
        _binding.sizeLabel.text = if (name == null) {
            getString(R.string.control_editor_size_none)
        } else {
            getString(R.string.control_editor_size_value, displayName(name), percent)
        }
    }

    private fun displayName(name: String): String = when (name) {
        "dpad_left" -> getString(R.string.control_name_dpad_left)
        "dpad_right" -> getString(R.string.control_name_dpad_right)
        "lt" -> getString(R.string.control_name_lt)
        "rt" -> getString(R.string.control_name_rt)
        "a" -> getString(R.string.control_name_a)
        "b" -> getString(R.string.control_name_b)
        "select" -> getString(R.string.control_name_select)
        "start" -> getString(R.string.control_name_start)
        else -> name
    }

    private fun hideSystemUI() {
        WindowCompat.getInsetsController(window, window.decorView).apply {
            systemBarsBehavior = WindowInsetsControllerCompat.BEHAVIOR_SHOW_TRANSIENT_BARS_BY_SWIPE
            hide(WindowInsetsCompat.Type.systemBars())
        }
    }

    private companion object {
        val SIZE_MIN_PERCENT = (ControlLayoutStore.MIN_SCALE * 100).roundToInt()
        val SIZE_MAX_PERCENT = (ControlLayoutStore.MAX_SCALE * 100).roundToInt()
    }
}
