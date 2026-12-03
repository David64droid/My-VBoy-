package com.simongellis.vvb.game

import android.content.Context
import android.graphics.*
import android.graphics.drawable.Drawable
import android.os.Build
import android.util.AttributeSet
import android.view.HapticFeedbackConstants
import android.view.View
import com.simongellis.vvb.emulator.Controller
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

    // How much the user enlarged/shrank this control (1 = default size)
    var sizeScale: Float = 1f
        private set
    // Resolution the graphic is rendered at, so enlarged controls stay sharp
    private var _renderScale = 1f

    var controller: Controller? = null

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

    /**
     * Resize this control without touching the layout (so other controls don't move).
     * The touch area is resized with it, because touches are mapped through the view's scale.
     * Pass crisp = false while the user is dragging a slider, then call this again with
     * crisp = true (or [refreshRenderScale]) to re-render the graphic sharply.
     */
    fun setSizeScale(scale: Float, crisp: Boolean = true) {
        sizeScale = scale
        scaleX = scale
        scaleY = scale
        if (crisp) refreshRenderScale()
    }

    fun refreshRenderScale() {
        val target = min(max(1f, sizeScale), MAX_RENDER_SCALE)
        if (target != _renderScale) {
            _renderScale = target
            recomputeDrawable()
        }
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
        val rs = _renderScale
        val naturalWidth = width - parallax.roundToInt()
        val bitmapWidth = max(1, (width * rs).roundToInt())
        val bitmapHeight = max(1, (height * rs).roundToInt())
        val source = createBitmap(max(1, (naturalWidth * rs).roundToInt()), bitmapHeight)
        val sourceCanvas = Canvas(source)
        sourceCanvas.scale(rs, rs)
        drawGrayscale(sourceCanvas, naturalWidth, height)

        val bitmap = createBitmap(bitmapWidth, bitmapHeight)
        val canvas = Canvas(bitmap)

        val paint = Paint()
        paint.colorFilter = PorterDuffColorFilter(_rightColor, PorterDuff.Mode.MULTIPLY)
        canvas.drawBitmap(source, 0f, 0f, paint)

        paint.colorFilter = PorterDuffColorFilter(_leftColor, PorterDuff.Mode.MULTIPLY)
        paint.xfermode = PorterDuffXfermode(PorterDuff.Mode.LIGHTEN)
        canvas.drawBitmap(source, parallax * rs, 0f, paint)

        _drawable = bitmap.toDrawable(resources)
        invalidate()
    }

    private companion object {
        // Rendering bigger than this costs a lot of memory for each press/release redraw
        const val MAX_RENDER_SCALE = 1.5f
    }
}
