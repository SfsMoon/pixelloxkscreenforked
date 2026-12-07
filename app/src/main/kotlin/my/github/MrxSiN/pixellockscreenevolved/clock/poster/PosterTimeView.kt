package my.github.MrxSiN.pixellockscreenevolved.clock.poster

import android.content.Context
import android.graphics.BitmapShader
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Matrix
import android.graphics.Paint
import android.graphics.Path
import android.graphics.Rect
import android.graphics.RectF
import android.graphics.Shader
import android.graphics.Typeface
import android.view.View
import android.view.ViewTreeObserver

import kotlin.math.ceil

import my.github.MrxSiN.pixellockscreenevolved.clock.Backdrop
import my.github.MrxSiN.pixellockscreenevolved.clock.parts.GlassLook

/**
 * The time on one line, the hours then the minutes with no separator, each
 * run drawn in its own [GlyphLook], in a [PosterFont] at the figure height and
 * weight chosen, and stretched as a person framed it by hand ([setScale]):
 * the line is first fitted to its size and the screen, then stretched, so a
 * corner dragged moves the time's edge exactly as far as the finger.
 *
 * The figures are drawn from their outlines rather than as text, so an outline
 * keeps one width around every stroke at any size and glass can light and bend
 * through the figures' own edges. The view is exactly as tall as the figures
 * plus room for the glass's shadow, so a face can stack it tightly under its
 * date. Every digit is sized as the widest, so the line keeps its size whichever
 * minute it shows.
 */
internal class PosterTimeView(context: Context, private val font: PosterFont, typeface: Typeface) : View(context) {

    private val paint = Paint(Paint.ANTI_ALIAS_FLAG).apply { this.typeface = typeface }
    private val hours = GlyphRun()
    private val minutes = GlyphRun()
    private val figures = Rect()
    private val hairline = context.resources.displayMetrics.density * HAIRLINE_DP
    private val stretching = Matrix()

    private var hourText = ""
    private var minuteText = ""
    private var numeralHeight = 0f
    private var maxWidth = Float.MAX_VALUE
    private var color = Color.WHITE
    private var doze = 0f

    /** The figure height and weight, each from 0 to 1 across the font's range. */
    private var heightShare = font.heights.initialShare
    private var weightShare = font.weights.initialShare

    /** How much wider and taller than fitted the line is drawn. */
    private var scaleX = 1f
    private var scaleY = 1f

    /** How glass is drawn. */
    private var glass = GlassLook()

    /** How opaque the figures are drawn, from 0 to 1. */
    private var opacity = 1f

    /** The photo behind, and its shaders, made once per photo and placed again on every draw. */
    private var backdrop: Backdrop? = null
    private var sharpShader: BitmapShader? = null
    private var frostedShader: BitmapShader? = null
    private val sharpToView = Matrix()
    private val frostedToView = Matrix()

    /** Whether the last draw showed the photo. */
    private var throughPhoto = false

    /** Where the view stood in its window when it was last drawn over the photo, to tell when it has moved since. */
    private val drawnAt = Matrix()
    private val standsAt = Matrix()

    /**
     * Draws the view again before any frame it has moved in, while it shows the
     * photo: the glass must bend what is behind it now, and moving a view, as a
     * drag or a stretch across does, does not draw it again by itself.
     */
    private val followMoves = ViewTreeObserver.OnPreDrawListener {
        // Only once the photo has been drawn: a view whose photo cannot be placed is not drawn again for it.
        if (backdrop != null && throughPhoto) {
            standsAt.reset()
            transformMatrixToGlobal(standsAt)
            if (standsAt != drawnAt) invalidate()
        }
        true
    }

    /** The figures' top against the baseline, and their height, at the text size in use. */
    private var figuresTop = 0f
    private var figuresHeight = 0f

    /** How tall the figures are drawn now, the stretch included. */
    val figuresTall: Float get() = figuresHeight

    /**
     * How wide the line's ink is, where it starts from the first glyph's
     * origin, and the room kept around it for glass's shadow. The line is
     * centred by the ink of the widest time it can show, every figure a 0, as
     * other systems centre their big clocks: not by the font's advances, which
     * a heavy cut of these fonts overruns on one side, so the time stood off to
     * one side of the date above it; and not by the ink of the figures shown,
     * which would slide the line each minute a narrow 1 comes or goes. Measured
     * awake, and kept while dozing, so the line does not slide as its strokes thin.
     */
    private var lineWidth = 0f
    private var inkLeft = 0f
    private var inkMeasured = false
    private val ink = RectF()
    private val widest = Path()
    private var inset = 0

    /** Sets the figures in [typeface] from now on, outlining them again. */
    fun setTypeface(typeface: Typeface) {
        if (paint.typeface === typeface) return
        paint.typeface = typeface
        inkMeasured = false
        resize()
        requestLayout()
    }

    fun setTime(hour: String, minute: String) {
        if (hour == hourText && minute == minuteText) return
        val widthBefore = lineWidth
        hourText = hour
        minuteText = minute
        resize()
        if (lineWidth != widthBefore) requestLayout()
    }

    /** Sets the figures [numeralHeight] pixels tall, or smaller where the line would be wider than [maxWidth]. */
    fun fit(numeralHeight: Float, maxWidth: Float) {
        if (numeralHeight == this.numeralHeight && maxWidth == this.maxWidth) return
        this.numeralHeight = numeralHeight
        this.maxWidth = maxWidth
        resize()
        requestLayout()
    }

    /** Sets the font's figure [height] and [weight], each from 0 to 1 across its range. */
    fun setCut(height: Float, weight: Float) {
        if (height == heightShare && weight == weightShare) return
        heightShare = height
        weightShare = weight
        resize()
        requestLayout()
    }

    /** Draws the line [x] times as wide and [y] times as tall as it is fitted. */
    fun setScale(x: Float, y: Float) {
        if (x == scaleX && y == scaleY) return
        scaleX = x
        scaleY = y
        resize()
        requestLayout()
    }

    fun setGlass(look: GlassLook) {
        if (look == glass) return
        glass = look
        prepare(reshaped = true)
        invalidate()
    }

    fun setLooks(hour: GlyphLook, minute: GlyphLook) {
        if (hours.look == hour && minutes.look == minute) return
        hours.look = hour
        minutes.look = minute
        prepare(reshaped = false)
        invalidate()
    }

    fun setOpacity(opacity: Float) {
        val next = opacity.coerceIn(0f, 1f)
        if (next == this.opacity) return
        this.opacity = next
        invalidate()
    }

    fun setColor(color: Int) {
        if (color == this.color) return
        this.color = color
        prepare(reshaped = true)
        invalidate()
    }

    /** Thins the figures toward the always-on display's light cut, from 0 awake to 1 dozing. */
    fun setDoze(fraction: Float) {
        val next = fraction.coerceIn(0f, 1f)
        if (next == doze) return
        doze = next
        val shapes = dozeEnds()
        if (shapes == null) {
            outline()
        } else {
            // A frame of the doze only moves the outlines between their two ends: nothing is read from the font,
            // and the paints, shadow and glass are kept from the awake figures, so the motion keeps its frame rate.
            shapes.awakeHours.interpolate(shapes.dozingHours, 1f - next, hours.path)
            shapes.awakeMinutes.interpolate(shapes.dozingMinutes, 1f - next, minutes.path)
        }
        invalidate()
    }

    /** The outlines awake and fully dozing, for a doze to move between, made once for each time shown. */
    private class DozeEnds(val awakeHours: Path, val awakeMinutes: Path, val dozingHours: Path, val dozingMinutes: Path)

    private var ends: DozeEnds? = null

    /**
     * The outlines at both ends of the doze, made now if they are not made yet;
     * or null where they cannot be moved between point by point, and each frame
     * is outlined from the font instead. A variable font's cuts share their
     * contours, so its two ends always can be.
     */
    private fun dozeEnds(): DozeEnds? {
        ends?.let { return it }
        paint.fontVariationSettings = awakeCut()
        val hourWidth = paint.measureText(hourText)
        val gap = gapPerSize() * paint.textSize / PROBE_SIZE
        val hourAdvances = advances(hourText)
        val minuteAdvances = advances(minuteText)
        fun at(dozing: Float): Pair<Path, Path> {
            paint.fontVariationSettings = font.settings(heightShare, weightShare, dozing)
            val hourPath = Path().also { outlineInto(it, hourText, hourAdvances, 0f) }
            val minutePath = Path().also { outlineInto(it, minuteText, minuteAdvances, hourWidth + gap) }
            if (scaleX != 1f || scaleY != 1f) {
                hourPath.transform(stretching)
                minutePath.transform(stretching)
            }
            return hourPath to minutePath
        }
        stretching.setScale(scaleX, scaleY)
        val (awakeHours, awakeMinutes) = at(0f)
        val (dozingHours, dozingMinutes) = at(1f)
        paint.fontVariationSettings = awakeCut()
        if (!awakeHours.isInterpolatable(dozingHours) || !awakeMinutes.isInterpolatable(dozingMinutes)) return null
        return DozeEnds(awakeHours, awakeMinutes, dozingHours, dozingMinutes).also { ends = it }
    }

    fun setBackdrop(backdrop: Backdrop?) {
        if (backdrop === this.backdrop) return
        this.backdrop = backdrop
        sharpShader = backdrop?.let { BitmapShader(it.picture, Shader.TileMode.CLAMP, Shader.TileMode.CLAMP) }
        frostedShader = backdrop?.let { BitmapShader(it.frosted, Shader.TileMode.CLAMP, Shader.TileMode.CLAMP) }
        invalidate()
    }

    override fun onAttachedToWindow() {
        super.onAttachedToWindow()
        viewTreeObserver.addOnPreDrawListener(followMoves)
    }

    override fun onDetachedFromWindow() {
        viewTreeObserver.removeOnPreDrawListener(followMoves)
        super.onDetachedFromWindow()
    }

    override fun onMeasure(widthMeasureSpec: Int, heightMeasureSpec: Int) {
        val width = ceil(lineWidth).toInt() + 2 * inset
        val height = ceil(figuresHeight).toInt() + 2 * inset
        setMeasuredDimension(resolveSize(width, widthMeasureSpec), resolveSize(height, heightMeasureSpec))
    }

    override fun onDraw(canvas: Canvas) {
        if (opacity <= 0f) return
        val layer = if (opacity < 1f) canvas.saveLayerAlpha(0f, 0f, width.toFloat(), height.toFloat(), (opacity * 255).toInt()) else canvas.save()
        val left = (width - lineWidth) / 2 - inkLeft
        val top = inset - figuresTop
        canvas.translate(left, top)
        // A drawing into a bitmap, as the depth effect measures how much of the time its subject hides, has no
        // use for the glass's shader, and draws the glass from its outline alone.
        val placed = canvas.isHardwareAccelerated && placeBackdrop(left, top)
        if (canvas.isHardwareAccelerated) throughPhoto = placed
        val sharp = sharpShader.takeIf { placed }
        val frosted = frostedShader.takeIf { placed }
        hours.draw(canvas, doze, sharp, frosted)
        minutes.draw(canvas, doze, sharp, frosted)
        canvas.restoreToCount(layer)
    }

    /** Places the photo behind in the units the figures are drawn in, shifted by [left] and [top] from the view's own; false where there is none. */
    private fun placeBackdrop(left: Float, top: Float): Boolean {
        val behind = backdrop ?: return false
        val sharp = sharpShader ?: return false
        val frosted = frostedShader ?: return false
        drawnAt.reset()
        transformMatrixToGlobal(drawnAt)
        if (!behind.place(this, sharpToView)) return false
        sharpToView.postTranslate(-left, -top)
        sharp.setLocalMatrix(sharpToView)
        // The frosted picture covers what the sharp one does, at its own size.
        frostedToView.setScale(behind.picture.width.toFloat() / behind.frosted.width, behind.picture.height.toFloat() / behind.frosted.height)
        frostedToView.postConcat(sharpToView)
        frosted.setLocalMatrix(frostedToView)
        return true
    }

    /**
     * Sets the text size for [numeralHeight] and [maxWidth] in the awake cut,
     * outlines the figures again and redraws them. The redraw is needed even where
     * the line keeps its width: on the always-on display nothing else redraws the
     * view, so a new minute was outlined and never shown.
     */
    private fun resize() {
        paint.fontVariationSettings = awakeCut()
        paint.textSize = PROBE_SIZE
        paint.getTextBounds(DIGITS, 0, DIGITS.length, figures)
        val heightPerSize = figures.height() / PROBE_SIZE
        val widthPerSize = (measureWidest(hourText) + gapPerSize() + measureWidest(minuteText)) / PROBE_SIZE
        val size = if (heightPerSize > 0f) {
            minOf(numeralHeight / heightPerSize, if (widthPerSize > 0f) maxWidth / widthPerSize else Float.MAX_VALUE)
        } else {
            1f
        }
        paint.textSize = size.coerceAtLeast(1f)
        paint.getTextBounds(DIGITS, 0, DIGITS.length, figures)
        figuresTop = figures.top * scaleY
        figuresHeight = figures.height() * scaleY
        inset = ceil(figuresHeight * ROOM_TO_HEIGHT).toInt()
        outline()
        invalidate()
    }

    /** Outlines both runs in the cut shown now, placed by the awake cut's advances so nothing shifts as it thins. */
    private fun outline() {
        ends = null
        paint.fontVariationSettings = awakeCut()
        val hourWidth = paint.measureText(hourText)
        val gap = gapPerSize() * paint.textSize / PROBE_SIZE
        val hourAdvances = advances(hourText)
        val minuteAdvances = advances(minuteText)
        paint.fontVariationSettings = font.settings(heightShare, weightShare, doze)
        stretching.setScale(scaleX, scaleY)
        outline(hours, hourText, hourAdvances, 0f)
        outline(minutes, minuteText, minuteAdvances, hourWidth + gap)
        paint.fontVariationSettings = awakeCut()
        if (doze == 0f || !inkMeasured) measureInk(gap, fallbackWidth = (hourWidth + gap + paint.measureText(minuteText)) * scaleX)
        // The glass's height field follows the awake figures; while dozing only its rim is drawn.
        prepare(reshaped = doze == 0f)
    }

    /**
     * Takes the width and start of the ink of the widest time, every figure a
     * 0, laid out as the time is with [gap] between hours and minutes, in the
     * awake cut; or of [fallbackWidth] from the origin where it has none.
     */
    private fun measureInk(gap: Float, fallbackWidth: Float) {
        val hour = hourText.map { if (it.isDigit()) WIDE_DIGIT else it }.joinToString("")
        val minute = minuteText.map { if (it.isDigit()) WIDE_DIGIT else it }.joinToString("")
        widest.reset()
        outlineInto(widest, hour, advances(hour), 0f)
        outlineInto(widest, minute, advances(minute), paint.measureText(hour) + gap)
        if (scaleX != 1f || scaleY != 1f) widest.transform(stretching)
        widest.computeBounds(ink, true)
        if (ink.isEmpty) {
            inkLeft = 0f
            lineWidth = fallbackWidth
        } else {
            inkLeft = ink.left
            lineWidth = ink.width()
        }
        inkMeasured = true
    }

    /** Each glyph of [text] centred in the awake cut's advance, from [start], stretched across. */
    private fun outline(run: GlyphRun, text: String, advances: FloatArray, start: Float) {
        run.path.reset()
        outlineInto(run.path, text, advances, start)
        if (scaleX != 1f || scaleY != 1f) run.path.transform(stretching)
    }

    /** Adds each glyph of [text] to [path], centred in [advances], from [start], in the cut [paint] is set to. */
    private fun outlineInto(path: Path, text: String, advances: FloatArray, start: Float) {
        var left = start
        text.indices.forEach { index ->
            val offset = (advances[index] - paint.measureText(text, index, index + 1)) / 2
            glyph.reset()
            paint.getTextPath(text, index, index + 1, left + offset, 0f, glyph)
            path.addPath(glyph)
            left += advances[index]
        }
    }

    private val glyph = Path()

    private fun advances(text: String): FloatArray = FloatArray(text.length) { paint.measureText(text, it, it + 1) }

    private fun prepare(reshaped: Boolean) {
        hours.prepare(color, figuresHeight, hairline, reshaped, glass)
        minutes.prepare(color, figuresHeight, hairline, reshaped, glass)
    }

    private fun awakeCut(): String = font.settings(heightShare, weightShare, doze = 0f)

    /** [text] measured with every digit as the widest, in the awake cut at [PROBE_SIZE]. */
    private fun measureWidest(text: String): Float {
        val size = paint.textSize
        paint.textSize = PROBE_SIZE
        val width = paint.measureText(text.map { if (it.isDigit()) WIDE_DIGIT else it }.joinToString(""))
        paint.textSize = size
        return width
    }

    /** The space between the hours and the minutes, at [PROBE_SIZE]. */
    private fun gapPerSize(): Float {
        val size = paint.textSize
        paint.textSize = PROBE_SIZE
        val gap = paint.measureText(WIDE_DIGIT.toString()) * GAP_TO_DIGIT
        paint.textSize = size
        return gap
    }

    private companion object {
        const val DIGITS = "0123456789"
        const val WIDE_DIGIT = '0'
        const val PROBE_SIZE = 200f

        /** Space between the hours and the minutes, against one digit's advance. */
        const val GAP_TO_DIGIT = 0.08f

        /** Room around the figures for glass's shadow, against their height. */
        const val ROOM_TO_HEIGHT = 0.04f

        /** The thinnest an outline or rim is drawn, so it never breaks up on a small face. */
        const val HAIRLINE_DP = 1.25f
    }
}
