package my.github.MrxSiN.pixellockscreenevolved.host

import android.animation.ValueAnimator
import android.annotation.SuppressLint
import android.content.Context
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.view.HapticFeedbackConstants
import android.view.MotionEvent
import android.view.ViewGroup

import kotlin.math.abs

import my.github.MrxSiN.pixellockscreenevolved.clock.AodDigits
import my.github.MrxSiN.pixellockscreenevolved.clock.AodLook
import my.github.MrxSiN.pixellockscreenevolved.clock.AodSpot
import my.github.MrxSiN.pixellockscreenevolved.clock.ClockFace
import my.github.MrxSiN.pixellockscreenevolved.clock.DozingClockFace
import my.github.MrxSiN.pixellockscreenevolved.clock.OutliningClockFace
import my.github.MrxSiN.pixellockscreenevolved.motion.ExpressiveSpring

/**
 * The always-on display as the Always-on display editor shows it
 * ([PickerAodEditor]): a screen as large as the phone's, drawn smaller, with the
 * wallpaper in the appearance chosen ([AodWallpaperPaint]) and [face] on it as
 * the always-on display draws it ([AodLook]).
 *
 * A finger drags the clock anywhere on it, as the Position editor drags the lock
 * screen's clock ([LockScreenPreview]): it snaps to the middle across and down, and to where SystemUI
 * puts its own clock, which the always-on display then keeps ([AodSpot] null);
 * it stays above the fingerprint sensor's floor ([ClockLayoutReport]), shown as
 * a dashed line. [onSpot] hears each move.
 */
@SuppressLint("ViewConstructor")
internal class AodPreview(
    context: Context,
    private val face: ClockFace,
    screenWidth: Int,
    screenHeight: Int,
    private val onSpot: (AodSpot?) -> Unit,
) : PhoneScreenPreview(context, screenWidth, screenHeight) {

    private var look = AodLook()
    private var wallpaper: AodWallpaperStyle? = null
    private var picture: Bitmap? = null
    private val wallpaperPaint = runCatching { AodWallpaperPaint(resources) }.getOrNull()

    /** How far the clock is into the always-on display: 1 while it is shown, less while a wake is played. */
    private var doze = 1f
    private var playing: ValueAnimator? = null

    private var dragging = false
    private var downX = 0f
    private var downY = 0f
    private var startX = 0f
    private var startY = 0f
    private var snappedX = false
    private var snappedY = false

    private val guide = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE
        color = GUIDE
    }

    init {
        screen.addView(face.view, LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT))
        face.view.addOnLayoutChangeListener { _, _, _, _, _, _, _, _, _ -> place() }
        face.refresh()
    }

    /** Shows [look] with the wallpaper drawn as [wallpaper], or none where it is null. */
    fun show(look: AodLook, wallpaper: AodWallpaperStyle?) {
        this.look = look
        this.wallpaper = wallpaper
        (face as? OutliningClockFace)?.setOutlineOnAod(look.digits == AodDigits.OUTLINE)
        showDoze()
        screen.invalidate()
    }

    /** Shows the lock screen [photo] as the always-on display's wallpaper. */
    fun setPicture(photo: Bitmap?) {
        picture = photo
        screen.invalidate()
    }

    /**
     * Plays the clock waking on [spring], from the always-on display to awake, digits filling and size settling
     * as they do on the phone, then lets it doze again.
     */
    fun playWake(spring: ExpressiveSpring) {
        playing?.cancel()
        playing = spring.animator(update = { seconds ->
            doze = 1f - spring.valueAt(seconds)
            showDoze()
        }, end = {
            playing = ValueAnimator.ofFloat(0f, 1f).apply {
                startDelay = AWAKE_HOLD_MILLIS
                duration = DOZE_MILLIS
                addUpdateListener {
                    doze = it.animatedValue as Float
                    showDoze()
                }
                start()
            }
        }).also { it.start() }
    }

    override fun onDetachedFromWindow() {
        playing?.cancel()
        super.onDetachedFromWindow()
    }

    /** Draws the face [doze] of the way into the always-on display, as SystemUI does. */
    private fun showDoze() {
        val dozing = doze.coerceIn(0f, 1f)
        (face as? DozingClockFace)?.setDoze(look.drawnDoze(dozing))
        face.setColor(AodBrightness.dim(Color.WHITE, look.brightnessAt(dozing)))
        place()
    }

    /** Where the clock's middle stands, in the screen's pixels. */
    private fun centreX(): Float = (look.spot?.x ?: HALF) * screenWidth

    private fun centreY(): Float = (look.spot?.y ?: ClockLayoutReport.aodCentreShare) * screenHeight

    /** The clock's scale on the screen: as large as the look makes it, and as the always-on display's scene draws it. */
    private fun clockScale(): Float = 1f + (look.scale * ClockLayoutReport.aodSceneScale - 1f) * doze

    private fun place() {
        val view = face.view
        if (view.height == 0) return
        val scale = clockScale()
        view.pivotX = view.width / 2f
        view.pivotY = view.height / 2f
        view.scaleX = scale
        view.scaleY = scale
        view.translationX = centreX() - view.width / 2f
        view.translationY = centreY() - view.height / 2f
        screen.invalidate()
    }

    @SuppressLint("ClickableViewAccessibility")
    override fun onTouchEvent(event: MotionEvent): Boolean {
        when (event.actionMasked) {
            MotionEvent.ACTION_DOWN -> {
                if (!onScreen(event.x, event.y)) return false
                dragging = true
                parent?.requestDisallowInterceptTouchEvent(true)
                downX = event.x
                downY = event.y
                startX = centreX() / screenWidth
                startY = centreY() / screenHeight
                snappedX = false
                snappedY = false
            }
            MotionEvent.ACTION_MOVE -> if (dragging) drag(event.x, event.y)
            MotionEvent.ACTION_UP, MotionEvent.ACTION_CANCEL -> {
                dragging = false
                screen.invalidate()
            }
        }
        return dragging
    }

    /** Moves the clock's middle with the finger, snapped and kept on the screen and above the floor. */
    private fun drag(x: Float, y: Float) {
        val snap = shown(SNAP_DP)
        val view = face.view
        val scale = clockScale()
        val halfWidth = minOf(face.timeView.width * scale / 2f, screenWidth / 2f)
        val halfHeight = view.height * scale / 2f
        var centreX = (startX * screenWidth + (x - downX) / fit).coerceIn(halfWidth, screenWidth - halfWidth)
        val floor = ClockLayoutReport.floorShare * screenHeight
        var centreY = (startY * screenHeight + (y - downY) / fit).coerceIn(halfHeight, maxOf(halfHeight, floor - halfHeight))
        val middleX = screenWidth * HALF
        val nowX = abs(centreX - middleX) < snap
        if (nowX) centreX = middleX
        val system = ClockLayoutReport.aodCentreShare * screenHeight
        val middleY = screenHeight * HALF
        val nowY = when {
            abs(centreY - system) < snap -> true.also { centreY = system }
            abs(centreY - middleY) < snap -> true.also { centreY = middleY }
            else -> false
        }
        if ((nowX && !snappedX) || (nowY && !snappedY)) performHapticFeedback(HapticFeedbackConstants.SEGMENT_TICK)
        snappedX = nowX
        snappedY = nowY
        // Back at SystemUI's own place, the always-on display keeps it, wherever SystemUI puts its clock.
        onSpot(if (nowX && centreY == system) null else AodSpot(centreX / screenWidth, centreY / screenHeight))
    }

    override fun drawUnder(canvas: Canvas) {
        val style = wallpaper ?: return
        val photo = picture ?: return
        val paint = wallpaperPaint ?: return
        paint.draw(canvas, AodWallpaperLook(photo, WallpaperPlacement.Size(photo.width, photo.height), style, null), screenWidth, screenHeight, centreCrop(photo))
    }

    override fun drawOver(canvas: Canvas) {
        if (!dragging) return
        guide.strokeWidth = shown(LINE_DP)
        if (snappedX) canvas.drawLine(screenWidth * HALF, 0f, screenWidth * HALF, screenHeight.toFloat(), guide)
        if (snappedY) canvas.drawLine(0f, centreY(), screenWidth.toFloat(), centreY(), guide)
    }

    private companion object {
        const val HALF = 0.5f

        /** How long a played wake stays awake, and how long it takes to doze again. */
        const val AWAKE_HOLD_MILLIS = 700L
        const val DOZE_MILLIS = 450L
    }
}
