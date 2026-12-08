package my.github.MrxSiN.pixellockscreenevolved.host

import android.app.WallpaperManager
import android.content.Context
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.DashPathEffect
import android.graphics.Outline
import android.graphics.Paint
import android.graphics.drawable.BitmapDrawable
import android.graphics.drawable.Drawable
import android.view.View
import android.view.ViewOutlineProvider
import android.widget.FrameLayout

import my.github.MrxSiN.pixellockscreenevolved.core.Logger

/**
 * A picture of the phone's screen in one of this module's full-screen editors
 * ([PickerAodEditor], [PickerPositionEditor]): a [screen] as large as the
 * phone's, in its own pixels, drawn smaller and fitted between the editor's
 * bars ([setArea]), with rounded corners. What it shows is drawn by a subclass:
 * under the clock ([drawUnder]) and over it ([drawOver]); the clock goes in [screen].
 *
 * The lowest a large clock may reach, above the fingerprint sensor
 * ([ClockLayoutReport.floorShare]), is drawn as a dashed line.
 */
internal abstract class PhoneScreenPreview(
    context: Context,
    /** The phone's screen, in pixels, the preview is a picture of. */
    protected val screenWidth: Int,
    protected val screenHeight: Int,
) : FrameLayout(context) {

    protected val density = resources.displayMetrics.density

    /** The phone's screen, in its own pixels. */
    protected val screen: FrameLayout = Screen()

    /** The screen's scale, from its pixels to the preview's. */
    protected var fit = 1f
        private set

    private var areaTop = 0
    private var areaBottom = 0

    private val floorLine = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE
        color = FLOOR
    }

    init {
        clipChildren = false
        addView(screen, LayoutParams(screenWidth, screenHeight))
    }

    /** Fits the screen between [top] and [bottom], in the preview's pixels. */
    fun setArea(top: Int, bottom: Int) {
        if (top == areaTop && bottom == areaBottom) return
        areaTop = top
        areaBottom = bottom
        fitScreen()
    }

    override fun onSizeChanged(w: Int, h: Int, oldw: Int, oldh: Int) = fitScreen()

    private fun fitScreen() {
        val bottom = if (areaBottom > areaTop) areaBottom else height
        val roomHeight = bottom - areaTop
        if (width == 0 || roomHeight <= 0) return
        fit = minOf(width * WIDTH_SHARE / screenWidth, roomHeight * HEIGHT_SHARE / screenHeight)
        screen.pivotX = 0f
        screen.pivotY = 0f
        screen.scaleX = fit
        screen.scaleY = fit
        screen.translationX = (width - screenWidth * fit) / 2f
        screen.translationY = areaTop + (roomHeight - screenHeight * fit) / 2f
        screen.invalidateOutline()
    }

    /** Whether [x], [y], in the preview's pixels, fall on the screen. */
    protected fun onScreen(x: Float, y: Float): Boolean = screenX(x) in 0f..screenWidth.toFloat() && screenY(y) in 0f..screenHeight.toFloat()

    /** [x] and [y], in the preview's pixels, in the screen's. */
    protected fun screenX(x: Float): Float = (x - screen.translationX) / fit

    protected fun screenY(y: Float): Float = (y - screen.translationY) / fit

    /** [dp] as the screen's pixels, drawn that large in the preview. */
    protected fun shown(dp: Float): Float = dp * density / fit

    /** Draws what stands under the clock: black where a subclass draws nothing. */
    protected open fun drawUnder(canvas: Canvas) = Unit

    /** Draws what stands over the clock, as guides. */
    protected open fun drawOver(canvas: Canvas) = Unit

    /** Draws [photo] covering the screen, centred, as a wallpaper with no scroll is placed. */
    protected fun drawCovering(canvas: Canvas, photo: Bitmap, paint: Paint?) {
        val placed = centreCrop(photo)
        canvas.save()
        canvas.translate(placed.left, placed.top)
        canvas.scale(placed.width / photo.width, placed.height / photo.height)
        canvas.drawBitmap(photo, 0f, 0f, paint)
        canvas.restore()
    }

    /** [photo] covering the screen, centred, as a wallpaper with no scroll is placed. */
    protected fun centreCrop(photo: Bitmap): WallpaperPlacement.Placed {
        val cover = maxOf(screenWidth.toFloat() / photo.width, screenHeight.toFloat() / photo.height)
        val placedWidth = photo.width * cover
        val placedHeight = photo.height * cover
        return WallpaperPlacement.Placed(
            left = (screenWidth - placedWidth) / 2f,
            top = (screenHeight - placedHeight) / 2f,
            width = placedWidth,
            height = placedHeight,
            scale = 1f,
            pivotX = screenWidth / 2f,
            pivotY = screenHeight / 2f,
        )
    }

    /** The phone's screen, with what a subclass draws under and over its views. */
    private inner class Screen : FrameLayout(context) {

        init {
            setWillNotDraw(false)
            setBackgroundColor(Color.BLACK)
            clipToOutline = true
            outlineProvider = object : ViewOutlineProvider() {
                override fun getOutline(view: View, outline: Outline) {
                    outline.setRoundRect(0, 0, view.width, view.height, shown(CORNER_DP))
                }
            }
        }

        override fun onDraw(canvas: Canvas) = drawUnder(canvas)

        override fun dispatchDraw(canvas: Canvas) {
            super.dispatchDraw(canvas)
            val stroke = shown(LINE_DP)
            floorLine.strokeWidth = stroke
            floorLine.pathEffect = DashPathEffect(floatArrayOf(stroke * DASH, stroke * DASH), 0f)
            val floor = ClockLayoutReport.floorShare * height
            canvas.drawLine(0f, floor, width.toFloat(), floor, floorLine)
            drawOver(canvas)
        }
    }

    companion object {
        /** How much of the room between the bars the screen may take across and down. */
        private const val WIDTH_SHARE = 0.9f
        private const val HEIGHT_SHARE = 0.94f

        private const val CORNER_DP = 24f
        private const val DASH = 4f
        private const val FLOOR = 0x66FFFFFF

        /** How thick the guides over the screen are drawn. */
        const val LINE_DP = 1.5f

        /** The colour of a guide over the screen. */
        const val GUIDE = 0xCCFFFFFF.toInt()

        /** How near a guide, in dp of the preview, what is dragged snaps to it. */
        const val SNAP_DP = 10f

        /**
         * Reads the lock screen's photo off the main thread and hands it to [onRead] on [view]'s, or null
         * where it cannot be read, as for a live wallpaper.
         */
        fun readLockPhoto(view: View, logger: Logger, onRead: (Bitmap?) -> Unit) {
            val manager = WallpaperManager.getInstance(view.context)
            Thread {
                val photo = runCatching {
                    (manager.getDrawable(WallpaperManager.FLAG_LOCK) ?: manager.getDrawable(WallpaperManager.FLAG_SYSTEM))?.let(::bitmapOf)
                }.onFailure { logger.warn("The lock screen photo could not be read for an editor's preview", it) }.getOrNull()
                view.post { onRead(photo) }
            }.start()
        }

        private fun bitmapOf(drawable: Drawable): Bitmap? {
            if (drawable is BitmapDrawable) return drawable.bitmap
            val width = drawable.intrinsicWidth
            val height = drawable.intrinsicHeight
            if (width <= 0 || height <= 0) return null
            return Bitmap.createBitmap(width, height, Bitmap.Config.ARGB_8888).also { bitmap ->
                drawable.setBounds(0, 0, width, height)
                drawable.draw(Canvas(bitmap))
            }
        }
    }
}
