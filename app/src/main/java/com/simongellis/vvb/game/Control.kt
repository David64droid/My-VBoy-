package com.simongellis.vvb.game

import android.content.Context
import android.graphics.*
import android.graphics.drawable.Drawable
import android.os.Build
import android.util.AttributeSet
import android.view.HapticFeedbackConstants
import android.view.View
import com.simongellis.vvb.emulator.Controller
import kotlin.math.ceil
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt
import androidx.core.graphics.createBitmap
import androidx.core.graphics.drawable.toDrawable

abstract class Control: View {
    private var _leftColor: Int = Color.RED
    private var _rightColor: Int = Color.BLUE
    private var _drawable: Drawable? = null

    protected var parallax: Float = 0f
    protected var shouldDrawBounds = false

    var controller: Controller? = null

    /**
     * Size chosen by the user (1 = original size). The control is scaled around its centre,
     * and its touch area scales with it, because touches are mapped back into the view.
     */
    var userScale: Float = 1f
        private set

    /**
     * Size of the touch area relative to the control's size (1 = the usual touch area).
     * It can be bigger or smaller than what is drawn.
     */
    var touchRatio: Float = 1f
        private set

    /** The part of the view (0..1) that reacts to touches, centered. */
    val touchFraction: Float
        get() = touchRatio / max(1f, touchRatio)

    /** Custom image for this control, if the user chose one. It replaces the default graphic. */
    var skin: Bitmap? = null
        set(value) {
            field = value
            recomputeDrawable()
        }

    /** Fraction of the view (on each side) left empty around a skin. */
    protected open val skinInset: Float
        get() = 0f

    private val _skinPaint = Paint(Paint.FILTER_BITMAP_FLAG or Paint.ANTI_ALIAS_FLAG)
    private val _skinRect = RectF()

    fun updateUserScale(value: Float, rerender: Boolean = true) {
        userScale = value
        applyViewScale()
        if (rerender) {
            recomputeDrawable()
        }
    }

    fun updateTouchRatio(value: Float) {
        touchRatio = value
        applyViewScale()
        invalidate()
    }

    // The view itself is as big as the biggest of "what is drawn" and "what reacts to touches"
    private fun applyViewScale() {
        val scale = userScale * max(1f, touchRatio)
        scaleX = scale
        scaleY = scale
    }

    /** Is this point (in the view's own coordinates) inside the touch area? */
    fun isInTouchArea(x: Float, y: Float): Boolean {
        // An exact square: the view is wider than tall only to leave room for the parallax effect
        val half = touchFraction * height / 2f
        return kotlin.math.abs(x - width / 2f) <= half &&
            kotlin.math.abs(y - height / 2f) <= half
    }

    constructor(context: Context) : super(context)
    constructor(context: Context, attrs: AttributeSet?) : super(context, attrs)
    constructor(context: Context, attrs: AttributeSet?, defStyleAttr: Int) : super(context, attrs, defStyleAttr)
    constructor(context: Context, attrs: AttributeSet?, defStyleAttr: Int, defStyleRes: Int) : super(context, attrs, defStyleAttr, defStyleRes)

    open fun setPreferences(preferences: GamePreferences) {
        _leftColor = preferences.colorLeft
        _rightColor = preferences.colorRight
        isHapticFeedbackEnabled = preferences.enableHapticFeedback
        parallax = preferences.controlParallax
        shouldDrawBounds = preferences.showControlBounds
    }

    override fun onMeasure(widthMeasureSpec: Int, heightMeasureSpec: Int) {
        super.onMeasure(widthMeasureSpec, heightMeasureSpec)
        setMeasuredDimension(measuredWidth + parallax.roundToInt(), measuredHeight)
    }

    override fun onSizeChanged(w: Int, h: Int, oldw: Int, oldh: Int) {
        super.onSizeChanged(w, h, oldw, oldh)
        recomputeDrawable()
    }

    fun performHapticPress() {
        performHapticFeedback(HapticFeedbackConstants.VIRTUAL_KEY)
    }

    fun performHapticRelease() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O_MR1) {
            performHapticFeedback(HapticFeedbackConstants.VIRTUAL_KEY_RELEASE)
        }
    }

    /**
     * Basic mechanism to only recompute the grayscale effect when needed
     */
    protected var drawingState = 0
        set(value) {
            if (field == value) return
            field = value
            recomputeDrawable()
        }

    /**
     * Draw a grayscale version of this control's graphic.
     */
    abstract fun drawGrayscale(canvas: Canvas, width: Int, height: Int)

    override fun onDraw(canvas: Canvas) {
        // When the touch area is bigger than the graphic, shrink the graphic back to its size
        val inverse = 1f / max(1f, touchRatio)
        canvas.save()
        canvas.scale(inverse, inverse, width / 2f, height / 2f)
        val customSkin = skin
        if (customSkin != null) {
            drawSkin(canvas, customSkin)
        } else {
            _drawable?.also {
                it.setBounds(0, 0, width, height)
                it.draw(canvas)
            }
        }
        canvas.restore()
    }

    /** Draw the custom image centered, keeping its proportions. Slightly see-through until pressed. */
    private fun drawSkin(canvas: Canvas, bitmap: Bitmap) {
        val availableWidth = (width - parallax.roundToInt()) * (1f - 2 * skinInset)
        val availableHeight = height * (1f - 2 * skinInset)
        val scale = min(availableWidth / bitmap.width, availableHeight / bitmap.height)
        val w = bitmap.width * scale
        val h = bitmap.height * scale
        _skinRect.set((width - w) / 2f, (height - h) / 2f, (width + w) / 2f, (height + h) / 2f)
        _skinPaint.alpha = if (drawingState != 0) 0xff else 0xb4
        canvas.drawBitmap(bitmap, null, _skinRect, _skinPaint)
    }

    private fun recomputeDrawable() {
        if (width <= 0 || height <= 0) {
            return
        }
        if (skin != null) {
            invalidate()
            return
        }
        // Render at a higher resolution when the control is enlarged, so it stays sharp
        val k = ceil(userScale).toInt().coerceIn(1, 4)
        val naturalWidth = width - parallax.roundToInt()
        val source = createBitmap(naturalWidth * k, height * k)
        val sourceCanvas = Canvas(source)
        sourceCanvas.scale(k.toFloat(), k.toFloat())
        drawGrayscale(sourceCanvas, naturalWidth, height)

        val bitmap = createBitmap(width * k, height * k)
        val canvas = Canvas(bitmap)

        val paint = Paint()
        paint.colorFilter = PorterDuffColorFilter(_rightColor, PorterDuff.Mode.MULTIPLY)
        canvas.drawBitmap(source, 0f, 0f, paint)

        paint.colorFilter = PorterDuffColorFilter(_leftColor, PorterDuff.Mode.MULTIPLY)
        paint.xfermode = PorterDuffXfermode(PorterDuff.Mode.LIGHTEN)
        canvas.drawBitmap(source, parallax * k, 0f, paint)

        _drawable = bitmap.toDrawable(resources)
        invalidate()
    }
}