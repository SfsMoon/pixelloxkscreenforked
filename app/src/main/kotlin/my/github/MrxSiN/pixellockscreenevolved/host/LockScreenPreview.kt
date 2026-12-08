package my.github.MrxSiN.pixellockscreenevolved.host

import android.annotation.SuppressLint
import android.content.Context
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.Path
import android.view.HapticFeedbackConstants
import android.view.MotionEvent
import android.view.ViewGroup

import kotlin.math.abs
import kotlin.math.atan2
import kotlin.math.cos
import kotlin.math.hypot
import kotlin.math.sin

import my.github.MrxSiN.pixellockscreenevolved.clock.ClockFace
import my.github.MrxSiN.pixellockscreenevolved.clock.ClockFrame
import my.github.MrxSiN.pixellockscreenevolved.clock.ClockTurn
import my.github.MrxSiN.pixellockscreenevolved.clock.ConfigurableClockFace
import my.github.MrxSiN.pixellockscreenevolved.clock.FramedClockFace

/**
 * The lock screen as the Position editor shows it ([PickerPositionEditor]): a
 * screen as large as the phone's, drawn smaller ([PhoneScreenPreview]), with
 * the lock screen's photo and [face] on it where the clock stands awake.
 *
 * What a finger does on it is the editor's [gesture]:
 *
 * - [Gesture.MOVE]: the clock follows the finger down the band the lock screen
 *   allows, from under the status bar ([bandTop]) to above the fingerprint
 *   sensor ([ClockLayoutReport.floorShare]) and on up to the top of the screen
 *   ([ClockPosition.HIGHEST]), snapping to the anchors ([ClockPosition.ANCHORS])
 *   with a tick and a guide across. A face framed by hand ([FramedClockFace])
 *   moves across too, snapping to the middle with a guide down. A style that
 *   cannot be moved down ([movable]), or a position left to Adaptive, keeps its
 *   height.
 * - [Gesture.TURN]: the time's frame is drawn turned with it, a handle at each
 *   corner; a finger dragged round its middle, best by a corner, turns it
 *   ([ClockTurn]).
 * - [Gesture.STRETCH]: a corner dragged stretches the time, the opposite corner
 *   held ([ClockFrame.stretched]); elsewhere the finger moves the clock.
 *
 * Two fingers turn the time whatever the gesture, where it can be turned
 * ([turnable]). [onChanged] hears every change, told whether the finger has
 * lifted.
 */
@SuppressLint("ViewConstructor")
internal class LockScreenPreview(
    context: Context,
    private val face: ClockFace,
    screenWidth: Int,
    screenHeight: Int,
    /** The top of the band the clock may stand in, under the status bar, in the screen's pixels. */
    private val bandTop: Float,
    /** Whether the style can be moved down the lock screen ([my.github.MrxSiN.pixellockscreenevolved.clock.ClockStyle.isMovable]). */
    private val movable: Boolean,
    /** Whether the time can be turned. */
    private val turnable: Boolean,
    private val onChanged: (lifted: Boolean) -> Unit,
) : PhoneScreenPreview(context, screenWidth, screenHeight) {

    /** What one finger does on the preview. */
    enum class Gesture { MOVE, TURN, STRETCH }

    var gesture = Gesture.MOVE
        set(value) {
            field = value
            screen.invalidate()
        }

    /** Where the clock stands down the lock screen. */
    var position = ClockPosition.TOP
        set(value) {
            field = value
            place()
        }

    /** How the time is stretched and moved across, where the face can be framed. */
    var frame = ClockFrame.NATURAL
        set(value) {
            field = value
            place()
        }

    /** How far the time is turned, in whole degrees. */
    var degrees = 0
        set(value) {
            field = value
            place()
        }

    /** Whether the face can be stretched and moved across by hand. */
    val framed: Boolean = face is FramedClockFace

    private var photo: Bitmap? = null
    private val photoPaint = Paint(Paint.FILTER_BITMAP_FLAG)

    private var dragging = false
    private var downX = 0f
    private var downY = 0f
    private var startTop = 0f
    private var startFrame = ClockFrame.NATURAL

    /** The anchor the clock is snapped to while dragged, or -1; and whether it is snapped to the middle across. */
    private var snapped = -1
    private var centred = false

    /** Whether the time is being turned: by one finger round its middle, or by two. */
    private var turning = false
    private var turningByTwo = false
    private var startAngle = 0f
    private var startDegrees = 0
    private var squared = false
    private var turnX = 0f
    private var turnY = 0f

    /** The corner a stretch drags, -1 or 1 across and down in the time's own turn, or 0 while none is. */
    private var cornerX = 0
    private var cornerY = 0
    private var startWidth = 0f
    private var startHeight = 0f
    private var naturalX = false
    private var naturalY = false

    /** The time's four corners, turned with it, in the screen's pixels, from its top left clockwise. */
    private val corners = FloatArray(CORNER_VALUES)
    private val outline = Path()

    private val guide = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE
        color = GUIDE
    }
    private val handle = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = Color.WHITE }

    init {
        screen.addView(face.view, LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT))
        // The time may be turned or stretched past the face's own box.
        (face.view as? ViewGroup)?.apply {
            clipChildren = false
            clipToPadding = false
        }
        (face.timeView.parent as? ViewGroup)?.clipChildren = false
        face.setColor(Color.WHITE)
        face.view.addOnLayoutChangeListener { _, _, _, _, _, _, _, _, _ -> place() }
        face.refresh()
    }

    /** Shows [step] of the face's option under [key], as one about what stands around the clock. */
    fun setOption(key: String, step: Int) {
        (face as? ConfigurableClockFace)?.setOption(key, step)
        screen.invalidate()
    }

    /** Shows the lock screen's [photo] under the clock, or black where it is null. */
    fun setPhoto(photo: Bitmap?) {
        this.photo = photo
        screen.invalidate()
    }

    override fun onDetachedFromWindow() {
        super.onDetachedFromWindow()
        dragging = false
    }

    /** The top of the band's floor: the lowest a large clock's bottom may reach, in the screen's pixels. */
    private fun floor(): Float = ClockLayoutReport.floorShare * screenHeight

    private fun faceHeight(): Float = face.view.height.toFloat()

    private fun topOf(share: Float): Float = ClockPosition.topAt(share, bandTop, floor(), faceHeight())

    /** The share the clock is shown at: where it was placed, or where SystemUI last put an adaptive one. */
    private fun shownShare(): Float = when {
        !movable -> 0f
        position.adaptive -> ClockLayoutReport.adaptiveShare
        else -> position.share
    }

    /** Whether a finger can move the clock down. */
    private val movesDown: Boolean get() = movable && !position.adaptive

    private fun place() {
        val view = face.view
        (face as? FramedClockFace)?.setFrame(frame)
        face.timeView.rotation = degrees.toFloat()
        if (view.height > 0) view.translationY = topOf(shownShare())
        screen.invalidate()
    }

    @SuppressLint("ClickableViewAccessibility")
    override fun onTouchEvent(event: MotionEvent): Boolean {
        when (event.actionMasked) {
            MotionEvent.ACTION_DOWN -> {
                if (!onScreen(event.x, event.y) || face.view.height == 0) return false
                parent?.requestDisallowInterceptTouchEvent(true)
                dragging = true
                downX = screenX(event.x)
                downY = screenY(event.y)
                startTop = face.view.translationY
                startFrame = frame
                snapped = -1
                centred = false
                turning = false
                turningByTwo = false
                cornerX = 0
                cornerY = 0
                readCorners()
                when (gesture) {
                    Gesture.TURN -> if (turnable) startTurn(angleAround(downX, downY), byTwo = false)
                    Gesture.STRETCH -> if (framed) pickCorner(downX, downY)
                    Gesture.MOVE -> Unit
                }
            }
            MotionEvent.ACTION_POINTER_DOWN -> if (dragging && turnable && event.pointerCount == 2) {
                readCorners()
                cornerX = 0
                cornerY = 0
                startTurn(angleOf(event), byTwo = true)
            }
            MotionEvent.ACTION_POINTER_UP -> if (turningByTwo && event.pointerCount <= 2) {
                // The finger left behind moves nothing more this touch, so the turn is not undone by a jump.
                turningByTwo = false
                turning = false
                onChanged(false)
            }
            MotionEvent.ACTION_MOVE -> if (dragging) move(event)
            MotionEvent.ACTION_UP, MotionEvent.ACTION_CANCEL -> if (dragging) {
                dragging = false
                turning = false
                turningByTwo = false
                cornerX = 0
                cornerY = 0
                snapped = -1
                centred = false
                screen.invalidate()
                onChanged(true)
            }
        }
        return dragging
    }

    private fun move(event: MotionEvent) {
        val x = screenX(event.x)
        val y = screenY(event.y)
        when {
            turningByTwo -> if (event.pointerCount >= 2) turnTo(angleOf(event))
            turning -> turnTo(angleAround(x, y))
            cornerX != 0 -> stretch(x - downX, y - downY)
            event.pointerCount == 1 && gesture != Gesture.TURN -> moveBy(x - downX, y - downY)
            else -> return
        }
        onChanged(false)
    }

    /** Moves the clock [dx] across and [dy] down from where the touch started, snapped near the anchors and the middle. */
    private fun moveBy(dx: Float, dy: Float) {
        if (movesDown) {
            val wanted = (startTop + dy).coerceIn(topOf(ClockPosition.HIGHEST), topOf(1f))
            val snap = shown(SNAP_DP)
            val nearest = ClockPosition.ANCHORS.indices.firstOrNull { abs(topOf(ClockPosition.ANCHORS[it]) - wanted) < snap } ?: -1
            if (nearest >= 0 && nearest != snapped) tick()
            snapped = nearest
            val share = if (nearest >= 0) {
                ClockPosition.ANCHORS[nearest]
            } else {
                ClockPosition.shareAt(wanted, bandTop, floor(), faceHeight()).coerceIn(ClockPosition.HIGHEST, 1f)
            }
            position = ClockPosition(share)
        }
        if (framed) {
            val wanted = startFrame.shiftX + dx / screenWidth
            val near = abs(wanted) * screenWidth < shown(SNAP_DP)
            if (near && !centred) tick()
            centred = near
            frame = startFrame.copy(shiftX = if (near) 0f else wanted).clamped()
        }
    }

    /** Takes the corner of the time's frame under [x], [y], in the screen's pixels, where there is one. */
    private fun pickCorner(x: Float, y: Float) {
        val reach = shown(HANDLE_REACH_DP)
        val index = (0 until CORNERS).minByOrNull { hypot(x - corners[2 * it], y - corners[2 * it + 1]) } ?: return
        if (hypot(x - corners[2 * index], y - corners[2 * index + 1]) > reach) return
        cornerX = if (index == 1 || index == 2) 1 else -1
        cornerY = if (index >= 2) 1 else -1
        startWidth = hypot(corners[2] - corners[0], corners[3] - corners[1])
        startHeight = hypot(corners[6] - corners[0], corners[7] - corners[1])
        naturalX = frame.scaleX == 1f
        naturalY = frame.scaleY == 1f
        performHapticFeedback(HapticFeedbackConstants.GESTURE_START)
    }

    /**
     * Stretches the time for its corner dragged [dx] across and [dy] down the screen, measured along the
     * time's own turn. The time hangs from its top, so a top corner moves the clock down by what it shrank.
     */
    private fun stretch(dx: Float, dy: Float) {
        val radians = Math.toRadians(-degrees.toDouble())
        val alongX = (dx * cos(radians) - dy * sin(radians)).toFloat()
        val alongY = (dx * sin(radians) + dy * cos(radians)).toFloat()
        val next = startFrame.stretched(cornerX, cornerY, alongX, alongY, startWidth, startHeight, screenWidth.toFloat(), shown(NATURAL_SNAP_DP))
        val nowX = next.scaleX == 1f
        val nowY = next.scaleY == 1f
        if ((nowX && !naturalX) || (nowY && !naturalY)) tick()
        naturalX = nowX
        naturalY = nowY
        frame = next
        if (cornerY < 0 && movesDown) {
            val grownY = startHeight * (next.scaleY / startFrame.scaleY - 1f)
            val top = (startTop - grownY).coerceIn(topOf(ClockPosition.HIGHEST), topOf(1f))
            position = ClockPosition(ClockPosition.shareAt(top, bandTop, floor(), faceHeight()).coerceIn(ClockPosition.HIGHEST, 1f))
        }
    }

    private fun startTurn(angle: Float, byTwo: Boolean) {
        turning = true
        turningByTwo = byTwo
        startAngle = angle
        startDegrees = degrees
        squared = ClockTurn.snap(degrees.toFloat()) != null
        performHapticFeedback(HapticFeedbackConstants.GESTURE_START)
    }

    private fun turnTo(angle: Float) {
        val next = ClockTurn.turned(startDegrees.toFloat(), angle - startAngle)
        val square = ClockTurn.snap(next.toFloat()) != null
        if (square && !squared) tick()
        squared = square
        if (next != degrees) degrees = next
    }

    /** The angle from the time's middle to [x], [y], in the screen's pixels, in degrees. */
    private fun angleAround(x: Float, y: Float): Float =
        Math.toDegrees(atan2((y - turnY).toDouble(), (x - turnX).toDouble())).toFloat()

    /** The angle from the first finger of [event] to the second, in degrees. */
    private fun angleOf(event: MotionEvent): Float =
        Math.toDegrees(atan2((event.getY(1) - event.getY(0)).toDouble(), (event.getX(1) - event.getX(0)).toDouble())).toFloat()

    /** Reads where the time's corners and middle are now. */
    private fun readCorners() {
        ViewBounds.cornersInAncestor(screen, face.timeView, corners)
        turnX = (corners[0] + corners[2] + corners[4] + corners[6]) / CORNERS
        turnY = (corners[1] + corners[3] + corners[5] + corners[7]) / CORNERS
    }

    private fun tick() = performHapticFeedback(HapticFeedbackConstants.SEGMENT_TICK)

    override fun drawUnder(canvas: Canvas) {
        photo?.let { drawCovering(canvas, it, photoPaint) }
    }

    override fun drawOver(canvas: Canvas) {
        guide.strokeWidth = shown(LINE_DP)
        if (dragging && snapped >= 0) {
            val middle = topOf(ClockPosition.ANCHORS[snapped]) + faceHeight() / 2f
            canvas.drawLine(0f, middle, screenWidth.toFloat(), middle, guide)
        }
        if (dragging && centred) canvas.drawLine(screenWidth / 2f, 0f, screenWidth / 2f, screenHeight.toFloat(), guide)
        val showsFrame = (gesture == Gesture.TURN && turnable) || (gesture == Gesture.STRETCH && framed)
        if (!showsFrame || face.timeView.width == 0) return
        readCorners()
        outline.rewind()
        outline.moveTo(corners[0], corners[1])
        for (i in 1 until CORNERS) outline.lineTo(corners[2 * i], corners[2 * i + 1])
        outline.close()
        canvas.drawPath(outline, guide)
        val radius = shown(HANDLE_DP)
        for (i in 0 until CORNERS) canvas.drawCircle(corners[2 * i], corners[2 * i + 1], radius, handle)
    }

    private companion object {
        const val CORNERS = 4
        const val CORNER_VALUES = 2 * CORNERS

        /** How large a corner's handle is drawn, and how near it a finger takes it, in dp of the preview. */
        const val HANDLE_DP = 6f
        const val HANDLE_REACH_DP = 32f

        /** How near its natural proportions, in dp of the preview, a stretched side snaps to them. */
        const val NATURAL_SNAP_DP = 8f
    }
}
