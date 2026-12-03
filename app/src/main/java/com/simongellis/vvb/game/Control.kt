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

    fun setUserScale(value: Float, rerender: Boolean = true) {
        userScale = value
        scaleX = value
        scaleY = value
        if (rerender) {
            recomputeDrawable()
        }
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
        _drawable?.apply {
            setBounds(0, 0, width, height)
            draw(canvas)
        }
    }

    private fun recomputeDrawable() {
        if (width <= 0 || height <= 0) {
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