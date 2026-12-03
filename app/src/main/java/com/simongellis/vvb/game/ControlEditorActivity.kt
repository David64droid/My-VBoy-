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
 * Lets the user drag the on-screen controls around (optionally snapping to a grid) and
 * resize each one independently. Everything is saved as soon as a control is released.
 */
class ControlEditorActivity : AppCompatActivity() {
    private lateinit var _binding: ControlEditorActivityBinding
    private lateinit var _store: ControlLayoutStore
    private var _updatingSliders = false

    private companion object {
        const val MIN_SIZE_PERCENT = 30
        const val MAX_SIZE_PERCENT = 250
    }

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
            onControlSelected = { name, scale, touchRatio -> showSelection(name, scale, touchRatio) }
        }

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

        _binding.sizeSeekbar.apply {
            max = MAX_SIZE_PERCENT - MIN_SIZE_PERCENT
            setOnSeekBarChangeListener(object : SeekBar.OnSeekBarChangeListener {
                override fun onProgressChanged(seekBar: SeekBar, value: Int, fromUser: Boolean) {
                    if (_updatingSliders) return
                    val applied = _binding.editorGamepad.setSelectedScale((MIN_SIZE_PERCENT + value) / 100f, commit = false)
                    showSizeLabel((applied * 100).roundToInt())
                }

                override fun onStartTrackingTouch(seekBar: SeekBar) {}

                override fun onStopTrackingTouch(seekBar: SeekBar) {
                    val applied = _binding.editorGamepad.setSelectedScale(
                        (MIN_SIZE_PERCENT + seekBar.progress) / 100f,
                        commit = true
                    )
                    // the grid may have rounded the size: show what was really applied
                    val percent = (applied * 100).roundToInt()
                    _updatingSliders = true
                    seekBar.progress = percent.coerceIn(MIN_SIZE_PERCENT, MAX_SIZE_PERCENT) - MIN_SIZE_PERCENT
                    _updatingSliders = false
                    showSizeLabel(percent)
                }
            })
        }

        _binding.touchSeekbar.apply {
            max = MAX_SIZE_PERCENT - MIN_SIZE_PERCENT
            setOnSeekBarChangeListener(object : SeekBar.OnSeekBarChangeListener {
                override fun onProgressChanged(seekBar: SeekBar, value: Int, fromUser: Boolean) {
                    if (_updatingSliders) return
                    val applied = _binding.editorGamepad.setSelectedTouchRatio(
                        (MIN_SIZE_PERCENT + value) / 100f,
                        commit = false
                    )
                    showTouchLabel((applied * 100).roundToInt())
                }

                override fun onStartTrackingTouch(seekBar: SeekBar) {}

                override fun onStopTrackingTouch(seekBar: SeekBar) {
                    val applied = _binding.editorGamepad.setSelectedTouchRatio(
                        (MIN_SIZE_PERCENT + seekBar.progress) / 100f,
                        commit = true
                    )
                    // the grid may have rounded the area: show what was really applied
                    val percent = (applied * 100).roundToInt()
                    _updatingSliders = true
                    seekBar.progress = percent.coerceIn(MIN_SIZE_PERCENT, MAX_SIZE_PERCENT) - MIN_SIZE_PERCENT
                    _updatingSliders = false
                    showTouchLabel(percent)
                }
            })
        }
        showSelection(null, 1f, 1f)

        _binding.resetButton.setOnClickListener {
            _store.clear()
            _binding.editorGamepad.reloadLayout()
            _binding.editorGamepad.clearSelection()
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

    private fun showSelection(name: String?, scale: Float, touchRatio: Float) {
        _updatingSliders = true
        if (name == null) {
            _binding.selectedLabel.setText(R.string.control_editor_hint)
            _binding.sizeSeekbar.isEnabled = false
            _binding.sizeSeekbar.progress = 100 - MIN_SIZE_PERCENT
            _binding.sizeLabel.text = ""
            _binding.touchSeekbar.isEnabled = false
            _binding.touchSeekbar.progress = 100 - MIN_SIZE_PERCENT
            _binding.touchLabel.text = ""
        } else {
            val touchPercent = (touchRatio * 100).roundToInt().coerceIn(MIN_SIZE_PERCENT, MAX_SIZE_PERCENT)
            _binding.touchSeekbar.isEnabled = true
            _binding.touchSeekbar.progress = touchPercent - MIN_SIZE_PERCENT
            showTouchLabel(touchPercent)
            _binding.selectedLabel.text = getString(R.string.control_editor_selected, controlTitle(name))
            _binding.sizeSeekbar.isEnabled = true
            val percent = (scale * 100).roundToInt().coerceIn(MIN_SIZE_PERCENT, MAX_SIZE_PERCENT)
            _binding.sizeSeekbar.progress = percent - MIN_SIZE_PERCENT
            showSizeLabel(percent)
        }
        _updatingSliders = false
    }

    private fun showTouchLabel(percent: Int) {
        _binding.touchLabel.text = getString(R.string.control_editor_touch_value, percent)
    }

    private fun showSizeLabel(percent: Int) {
        _binding.sizeLabel.text = getString(R.string.control_editor_size_value, percent)
    }

    private fun controlTitle(name: String): String {
        val resId = when (name) {
            "dpad_left" -> R.string.control_name_dpad_left
            "dpad_right" -> R.string.control_name_dpad_right
            "lt" -> R.string.control_name_lt
            "rt" -> R.string.control_name_rt
            "a" -> R.string.control_name_a
            "b" -> R.string.control_name_b
            "select" -> R.string.control_name_select
            "start" -> R.string.control_name_start
            else -> return name
        }
        return getString(resId)
    }

    private fun hideSystemUI() {
        WindowCompat.getInsetsController(window, window.decorView).apply {
            systemBarsBehavior = WindowInsetsControllerCompat.BEHAVIOR_SHOW_TRANSIENT_BARS_BY_SWIPE
            hide(WindowInsetsCompat.Type.systemBars())
        }
    }
}
