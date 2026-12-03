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
    private var _selected: Control? = null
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
            if (!value) select(null)
            invalidate()
        }

    /** Called (in edit mode) when the user picks a control: its name and current size scale. */
    var onControlSelected: ((name: String?, scale: Float) -> Unit)? = null

    /** The control picked in edit mode, if any. */
    val selectedControlName: String?
        get() = _selected?.let { controlName(it) }

    /**
     * Resize the selected control (1 = default size). Its touch area is resized with it,
     * which includes the D-pads' touch zones. The new size is saved right away.
     * Use crisp = false while a slider is being dragged and call again with true when it's released.
     */
    fun setSelectedScale(scale: Float, crisp: Boolean = true) {
        val control = _selected ?: return
        val name = controlName(control) ?: return
        val clamped = scale.coerceIn(ControlLayoutStore.MIN_SCALE, ControlLayoutStore.MAX_SCALE)
        control.setSizeScale(clamped, crisp)
        // keep it inside the screen after growing
        control.translationX = clampX(control, control.translationX)
        control.translationY = clampY(control, control.translationY)
        _store.putScale(name, clamped)
        saveControl(control)
        invalidate()
    }

    private fun select(control: Control?) {
        if (_selected === control) return
        _selected = control
        onControlSelected?.invoke(control?.let { controlName(it) }, control?.sizeScale ?: 1f)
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
            control.setSizeScale(_store.getScale(name))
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

    // Resizing scales a control around its center, so these give its on-screen horizontal/vertical
    // extent once the scale is applied.
    private fun scaledLeft(c: View) = c.left + c.width * (1f - c.scaleX) / 2f + c.translationX
    private fun scaledTop(c: View) = c.top + c.height * (1f - c.scaleY) / 2f + c.translationY
    private fun scaledRight(c: View) = scaledLeft(c) + c.width * c.scaleX
    private fun scaledBottom(c: View) = scaledTop(c) + c.height * c.scaleY

    // Controls can't leave the gamepad area (which is the screen)
    private fun clampX(control: View, tx: Float): Float {
        val lo = -(control.left + control.width * (1f - control.scaleX) / 2f)
        val hi = width - control.left - control.width * (1f + control.scaleX) / 2f
        return if (hi < lo) lo else tx.coerceIn(lo, hi)
    }

    private fun clampY(control: View, ty: Float): Float {
        val lo = -(control.top + control.height * (1f - control.scaleY) / 2f)
        val hi = height - control.top - control.height * (1f + control.scaleY) / 2f
        return if (hi < lo) lo else ty.coerceIn(lo, hi)
    }

    private fun findControlAt(x: Float, y: Float): Control? {
        return controls
            .filter { c ->
                x >= scaledLeft(c) && x <= scaledRight(c) &&
                    y >= scaledTop(c) && y <= scaledBottom(c)
            }
            .minByOrNull { it.width * it.scaleX * it.height * it.scaleY } // smallest wins when controls overlap
    }

    private fun moveControl(control: Control, desiredTx: Float, desiredTy: Float) {
        var tx = desiredTx
        var ty = desiredTy
        val grid = gridSizePx
        if (grid > 0) {
            // snap the control's (visible) top-left corner to the grid
            val offsetX = control.left + control.width * (1f - control.scaleX) / 2f
            val offsetY = control.top + control.height * (1f - control.scaleY) / 2f
            tx = ((offsetX + tx) / grid).roundToInt() * grid - offsetX
            ty = ((offsetY + ty) / grid).roundToInt() * grid - offsetY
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
                    select(control)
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
            val paint = if (control === _selected) _activeOutlinePaint else _outlinePaint
            canvas.drawRect(
                scaledLeft(control),
                scaledTop(control),
                scaledRight(control),
                scaledBottom(control),
                paint
            )
        }
    }
}
