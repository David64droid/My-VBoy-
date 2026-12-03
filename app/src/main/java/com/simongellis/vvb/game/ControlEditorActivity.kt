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
 * Lets the user drag the on-screen controls around, optionally snapping to a grid.
 * Positions are saved as soon as a control is released.
 */
class ControlEditorActivity : AppCompatActivity() {
    private lateinit var _binding: ControlEditorActivityBinding
    private lateinit var _store: ControlLayoutStore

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

        _binding.resetButton.setOnClickListener {
            _store.clear()
            _binding.editorGamepad.reloadLayout()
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

    private fun hideSystemUI() {
        WindowCompat.getInsetsController(window, window.decorView).apply {
            systemBarsBehavior = WindowInsetsControllerCompat.BEHAVIOR_SHOW_TRANSIENT_BARS_BY_SWIPE
            hide(WindowInsetsCompat.Type.systemBars())
        }
    }
}
