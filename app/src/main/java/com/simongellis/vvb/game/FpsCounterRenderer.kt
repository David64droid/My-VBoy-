package com.simongellis.vvb.game

import android.os.SystemClock
import com.simongellis.vvb.emulator.Renderer

/**
 * Wraps another Renderer and counts how many frames it draws per second.
 * [onFps] is called from the GL thread about once per second.
 */
class FpsCounterRenderer(
    private val inner: Renderer,
    private val onFps: (Int) -> Unit
) : Renderer by inner {
    private var _frames = 0
    private var _windowStart = 0L

    override fun onDrawFrame() {
        inner.onDrawFrame()

        val now = SystemClock.elapsedRealtime()
        if (_windowStart == 0L) {
            _windowStart = now
        }
        _frames++
        val elapsed = now - _windowStart
        if (elapsed >= 1000) {
            onFps((_frames * 1000f / elapsed).toInt())
            _frames = 0
            _windowStart = now
        }
    }

    override fun onResume() {
        inner.onResume()
        _frames = 0
        _windowStart = 0L
    }
}
