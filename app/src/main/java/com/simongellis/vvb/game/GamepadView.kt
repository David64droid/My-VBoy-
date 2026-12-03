package com.simongellis.vvb.game

import android.content.Context
import android.graphics.Canvas
import android.graphics.Color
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

    // Edit mode (moving the controls around)
    private var _editMode = false
    private var _dragging: Control? = null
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

    /** While true, touching a control drags it instead of pressing it. */
    var editMode: Boolean
        get() = _editMode
        set(value) {
            _editMode = value
            _dragging = null
            invalidate()
        }

    /** Grid cell size in pixels while moving controls. 0 means move freely. */
    var gridSizePx: Int = 0
        set(value) {
            field = value
            invalidate()
        }

    /** Put every control back in its saved position (or the default one if none is saved). */
    fun reloadLayout() {
        applySavedLayout()
        invalidate()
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
        if (_dragging != null) return
        if (width <= 0 || height <= 0) return
        for (control in controls) {
            val name = controlName(control) ?: continue
            val saved = _store.get(name)
            if (saved == null) {
                control.translationX = 0f
                control.translationY = 0f
            } else {
                control.translationX = clampX(control, saved.x * width)
                control.translationY = clampY(control, saved.y * height)
            }
        }
    }

    // Controls can't leave the gamepad area (which is the screen)
    private fun clampX(control: View, tx: Float): Float {
        val lo = -control.left.toFloat()
        val hi = (width - control.width - control.left).toFloat()
        return if (hi < lo) lo else tx.coerceIn(lo, hi)
    }

    private fun clampY(control: View, ty: Float): Float {
        val lo = -control.top.toFloat()
        val hi = (height - control.height - control.top).toFloat()
        return if (hi < lo) lo else ty.coerceIn(lo, hi)
    }

    private fun findControlAt(x: Float, y: Float): Control? {
        return controls
            .filter { c ->
                x >= c.left + c.translationX && x <= c.right + c.translationX &&
                    y >= c.top + c.translationY && y <= c.bottom + c.translationY
            }
            .minByOrNull { it.width * it.height } // smallest wins when controls overlap
    }

    private fun moveControl(control: Control, desiredTx: Float, desiredTy: Float) {
        var tx = desiredTx
        var ty = desiredTy
        val grid = gridSizePx
        if (grid > 0) {
            // snap the control's top-left corner to the grid
            tx = (((control.left + tx) / grid).roundToInt() * grid - control.left).toFloat()
            ty = (((control.top + ty) / grid).roundToInt() * grid - control.top).toFloat()
        }
        control.translationX = clampX(control, tx)
        control.translationY = clampY(control, ty)
        invalidate()
    }

    private fun saveControl(control: Control) {
        val name = controlName(control) ?: return
        if (width <= 0 || height <= 0) return
        _store.put(name, control.translationX / width, control.translationY / height)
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
            val paint = if (control === _dragging) _activeOutlinePaint else _outlinePaint
            canvas.drawRect(
                control.left + control.translationX,
                control.top + control.translationY,
                control.right + control.translationX,
                control.bottom + control.translationY,
                paint
            )
        }
    }
}
