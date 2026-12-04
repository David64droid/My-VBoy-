package com.simongellis.vvb.game

import android.content.Context
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.DashPathEffect
import android.graphics.Paint
import android.util.AttributeSet
import android.view.LayoutInflater
import android.view.MotionEvent
import android.view.View
import androidx.constraintlayout.widget.ConstraintLayout
import androidx.core.view.children
import com.simongellis.vvb.databinding.GamepadViewBinding
import com.simongellis.vvb.emulator.Controller
import kotlin.math.roundToInt

class GamepadView : ConstraintLayout {
    private val controls
        get() = children.filterIsInstance<Control>()

    private val _store = ControlLayoutStore(context)

    // Edit mode (moving and resizing the controls)
    private var _editMode = false
    private var _selected: Control? = null
    private var _dragging: Control? = null
    private var _resizing = false
    private var _dragPointerId = 0
    private var _dragDownX = 0f
    private var _dragDownY = 0f
    private var _dragStartTx = 0f
    private var _dragStartTy = 0f
    private val _gridPaint = Paint().apply {
        color = Color.argb(70, 255, 255, 255)
        strokeWidth = 1f
    }
    private val _outlinePaint = Paint().apply {
        color = Color.argb(200, 255, 255, 255)
        style = Paint.Style.STROKE
        strokeWidth = 3f
    }
    private val _activeOutlinePaint = Paint().apply {
        color = Color.argb(255, 255, 220, 0)
        style = Paint.Style.STROKE
        strokeWidth = 5f
    }

    private val _touchPaint = Paint().apply {
        color = Color.argb(150, 0, 220, 255)
        style = Paint.Style.STROKE
        strokeWidth = 2f
        pathEffect = DashPathEffect(floatArrayOf(14f, 10f), 0f)
    }
    private val _touchActivePaint = Paint().apply {
        color = Color.argb(255, 0, 220, 255)
        style = Paint.Style.STROKE
        strokeWidth = 4f
        pathEffect = DashPathEffect(floatArrayOf(14f, 10f), 0f)
    }

    constructor(context: Context) : super(context)
    constructor(context: Context, attrs: AttributeSet?) : super(context, attrs)
    constructor(context: Context, attrs: AttributeSet?, defStyleAttr: Int) : super(context, attrs, defStyleAttr)
    @Suppress("unused")
    constructor(context: Context, attrs: AttributeSet?, defStyleAttr: Int, defStyleRes: Int) : super(context, attrs, defStyleAttr, defStyleRes)

    init {
        val inflater = LayoutInflater.from(context)
        GamepadViewBinding.inflate(inflater, this)
    }

    fun setPreferences(preferences: GamePreferences) {
        visibility = if (preferences.showVirtualGamepad) { VISIBLE } else { INVISIBLE }
        for (control in controls) {
            control.setPreferences(preferences)
            control.skin = controlName(control)?.let { ControlSkins.load(context, it) }
        }
        applySavedLayout()
    }

    var controller: Controller? = null
        set(value) {
            field = value
            for (control in controls) {
                control.controller = value
            }
        }

    /** While true, touching a control selects and drags it instead of pressing it. */
    var editMode: Boolean
        get() = _editMode
        set(value) {
            _editMode = value
            _dragging = null
            _selected = null
            invalidate()
        }

    /** Grid cell size in pixels while moving controls. 0 means move freely. */
    var gridSizePx: Int = 0
        set(value) {
            field = value
            invalidate()
        }

    /** Called when the user taps a control (name = layout id, e.g. "dpad_left") or deselects it (null). */
    var onControlSelected: ((name: String?, scale: Float, touchRatio: Float) -> Unit)? = null

    /** Put every control back in its saved position and size (or the default ones if none is saved). */
    fun reloadLayout() {
        applySavedLayout()
        invalidate()
    }

    fun clearSelection() {
        _selected = null
        onControlSelected?.invoke(null, 1f, 1f)
        invalidate()
    }

    /**
     * Resize the selected control. Call with commit = false while a slider is being dragged
     * (cheap, only scales the view) and commit = true when it is released (re-renders and saves).
     * Returns the scale that was really applied (it may differ because of the grid or the screen size).
     */
    fun setSelectedScale(scale: Float, commit: Boolean): Float {
        val control = _selected ?: return scale
        _resizing = !commit
        val applied = snapScale(control, scale)
        control.updateUserScale(applied, rerender = commit)
        control.translationX = clampX(control, control.translationX)
        control.translationY = clampY(control, control.translationY)
        if (commit) {
            saveControl(control)
        }
        invalidate()
        return applied
    }

    /**
     * Change the touch area of the selected control (1 = the usual touch area for its size),
     * independently of how big it is drawn. Same commit rules as [setSelectedScale].
     * Returns the ratio that was really applied.
     */
    fun setSelectedTouchRatio(ratio: Float, commit: Boolean): Float {
        val control = _selected ?: return ratio
        _resizing = !commit
        var applied = ratio
        val grid = gridSizePx
        if (grid > 0 && control.height > 0) {
            // the touch area (in px) snaps to whole grid cells
            val cells = (control.height * control.userScale * applied / grid).roundToInt().coerceAtLeast(1)
            applied = cells * grid / (control.height * control.userScale)
        }
        if (control.width > 0 && control.height > 0 && width > 0 && height > 0) {
            val maxScale = minOf(width.toFloat() / control.width, height.toFloat() / control.height)
            applied = minOf(applied, maxScale / control.userScale)
        }
        control.updateTouchRatio(applied)
        control.translationX = clampX(control, control.translationX)
        control.translationY = clampY(control, control.translationY)
        if (commit) {
            saveControl(control)
        }
        invalidate()
        return applied
    }

    /** With a grid, the control's size snaps to whole grid cells. It can never be bigger than the screen. */
    private fun snapScale(control: Control, desired: Float): Float {
        var scale = desired
        val grid = gridSizePx
        if (grid > 0 && control.height > 0) {
            val cells = (control.height * scale / grid).roundToInt().coerceAtLeast(1)
            scale = cells * grid / control.height.toFloat()
        }
        if (control.width > 0 && control.height > 0 && width > 0 && height > 0) {
            val maxScale = minOf(width.toFloat() / control.width, height.toFloat() / control.height)
            scale = minOf(scale, maxScale / maxOf(1f, control.touchRatio))
        }
        return scale
    }

    override fun onLayout(changed: Boolean, left: Int, top: Int, right: Int, bottom: Int) {
        super.onLayout(changed, left, top, right, bottom)
        applySavedLayout()
    }

    private fun controlName(control: View): String? {
        if (control.id == NO_ID) return null
        return try {
            resources.getResourceEntryName(control.id)
        } catch (_: Exception) {
            null
        }
    }

    private fun applySavedLayout() {
        if (_dragging != null || _resizing) return
        if (width <= 0 || height <= 0) return
        for (control in controls) {
            val name = controlName(control) ?: continue
            val scale = _store.getScale(name)
            if (control.userScale != scale) {
                control.updateUserScale(scale)
            }
            val ratio = _store.getTouchRatio(name)
            if (control.touchRatio != ratio) {
                control.updateTouchRatio(ratio)
            }
            val saved = _store.get(name)
            control.translationX = clampX(control, (saved?.x ?: 0f) * width)
            control.translationY = clampY(control, (saved?.y ?: 0f) * height)
        }
    }

    // Controls are scaled around their centre; these work with the scaled (visible) rectangle
    private fun centerX(control: View) = control.left + control.width / 2f
    private fun centerY(control: View) = control.top + control.height / 2f
    private fun halfWidth(control: View) = control.width * control.scaleX / 2f
    private fun halfHeight(control: View) = control.height * control.scaleY / 2f

    // Controls can't leave the gamepad area (which is the screen)
    private fun clampX(control: View, tx: Float): Float {
        val lo = halfWidth(control) - centerX(control)
        val hi = width - halfWidth(control) - centerX(control)
        return if (hi < lo) lo else tx.coerceIn(lo, hi)
    }

    private fun clampY(control: View, ty: Float): Float {
        val lo = halfHeight(control) - centerY(control)
        val hi = height - halfHeight(control) - centerY(control)
        return if (hi < lo) lo else ty.coerceIn(lo, hi)
    }

    private fun findControlAt(x: Float, y: Float): Control? {
        return controls
            .filter { c ->
                val cx = centerX(c) + c.translationX
                val cy = centerY(c) + c.translationY
                x >= cx - halfWidth(c) && x <= cx + halfWidth(c) &&
                    y >= cy - halfHeight(c) && y <= cy + halfHeight(c)
            }
            .minByOrNull { it.width * it.height * it.scaleX * it.scaleY } // smallest wins when they overlap
    }

    private fun moveControl(control: Control, desiredTx: Float, desiredTy: Float) {
        var tx = desiredTx
        var ty = desiredTy
        val grid = gridSizePx
        if (grid > 0) {
            // snap the control's visible top-left corner to the grid
            val left = centerX(control) + tx - halfWidth(control)
            val top = centerY(control) + ty - halfHeight(control)
            val snappedLeft = (left / grid).roundToInt() * grid
            val snappedTop = (top / grid).roundToInt() * grid
            tx = snappedLeft - centerX(control) + halfWidth(control)
            ty = snappedTop - centerY(control) + halfHeight(control)
        }
        control.translationX = clampX(control, tx)
        control.translationY = clampY(control, ty)
        invalidate()
    }

    private fun saveControl(control: Control) {
        val name = controlName(control) ?: return
        if (width <= 0 || height <= 0) return
        _store.put(name, control.translationX / width, control.translationY / height)
        _store.putScale(name, control.userScale)
        _store.putTouchRatio(name, control.touchRatio)
    }

    override fun onInterceptTouchEvent(ev: MotionEvent): Boolean {
        return if (_editMode) true else super.onInterceptTouchEvent(ev)
    }

    override fun onTouchEvent(event: MotionEvent): Boolean {
        if (!_editMode) return super.onTouchEvent(event)

        when (event.actionMasked) {
            MotionEvent.ACTION_DOWN -> {
                val control = findControlAt(event.x, event.y)
                if (control != null) {
                    _dragging = control
                    _dragPointerId = event.getPointerId(0)
                    _dragDownX = event.x
                    _dragDownY = event.y
                    _dragStartTx = control.translationX
                    _dragStartTy = control.translationY
                    if (_selected !== control) {
                        _selected = control
                    }
                    onControlSelected?.invoke(controlName(control), control.userScale, control.touchRatio)
                    invalidate()
                }
            }
            MotionEvent.ACTION_MOVE -> {
                val control = _dragging
                val index = event.findPointerIndex(_dragPointerId)
                if (control != null && index >= 0) {
                    moveControl(
                        control,
                        _dragStartTx + (event.getX(index) - _dragDownX),
                        _dragStartTy + (event.getY(index) - _dragDownY)
                    )
                }
            }
            MotionEvent.ACTION_UP, MotionEvent.ACTION_CANCEL -> {
                _dragging?.also { saveControl(it) }
                _dragging = null
                invalidate()
            }
        }
        return true
    }

    override fun dispatchDraw(canvas: Canvas) {
        super.dispatchDraw(canvas)
        if (!_editMode) return

        val grid = gridSizePx
        // Don't draw an absurd number of lines for tiny grids (snapping still works)
        if (grid > 0 && width / grid <= 200 && height / grid <= 200) {
            var x = 0
            while (x <= width) {
                canvas.drawLine(x.toFloat(), 0f, x.toFloat(), height.toFloat(), _gridPaint)
                x += grid
            }
            var y = 0
            while (y <= height) {
                canvas.drawLine(0f, y.toFloat(), width.toFloat(), y.toFloat(), _gridPaint)
                y += grid
            }
        }

        for (control in controls) {
            val active = control === _selected || control === _dragging
            val cx = centerX(control) + control.translationX
            val cy = centerY(control) + control.translationY
            // the control itself
            val hw = control.width * control.userScale / 2f
            val hh = control.height * control.userScale / 2f
            canvas.drawRect(cx - hw, cy - hh, cx + hw, cy + hh, if (active) _activeOutlinePaint else _outlinePaint)
            // its touch area (dashed)
            val tw = hw * control.touchRatio
            val th = hh * control.touchRatio
            canvas.drawRect(cx - tw, cy - th, cx + tw, cy + th, if (active) _touchActivePaint else _touchPaint)
        }
    }
}
