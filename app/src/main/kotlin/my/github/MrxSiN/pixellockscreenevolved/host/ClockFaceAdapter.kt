package my.github.MrxSiN.pixellockscreenevolved.host

import android.animation.ArgbEvaluator
import android.content.Context
import android.view.View
import android.view.ViewGroup

import java.lang.ref.WeakReference

import my.github.MrxSiN.pixellockscreenevolved.clock.AdjustableWidthClockFace
import my.github.MrxSiN.pixellockscreenevolved.clock.AodDigits
import my.github.MrxSiN.pixellockscreenevolved.clock.Backdrop
import my.github.MrxSiN.pixellockscreenevolved.clock.BackdropClockFace
import my.github.MrxSiN.pixellockscreenevolved.clock.ClockEffect
import my.github.MrxSiN.pixellockscreenevolved.clock.ClockLook
import my.github.MrxSiN.pixellockscreenevolved.clock.ClockLooks
import my.github.MrxSiN.pixellockscreenevolved.clock.OutliningClockFace
import my.github.MrxSiN.pixellockscreenevolved.clock.TypefaceClockFace
import my.github.MrxSiN.pixellockscreenevolved.clock.parts.ShaderEffect
import my.github.MrxSiN.pixellockscreenevolved.core.AndroidLogger
import my.github.MrxSiN.pixellockscreenevolved.motion.ExpressiveSpring
import my.github.MrxSiN.pixellockscreenevolved.clock.ClockFace
import my.github.MrxSiN.pixellockscreenevolved.clock.ClockFrame
import my.github.MrxSiN.pixellockscreenevolved.clock.FramedClockFace
import my.github.MrxSiN.pixellockscreenevolved.clock.ClockOption
import my.github.MrxSiN.pixellockscreenevolved.clock.ConfigurableClockFace
import my.github.MrxSiN.pixellockscreenevolved.clock.DozingClockFace
import my.github.MrxSiN.pixellockscreenevolved.clock.EdgeToEdgeClockFace
import my.github.MrxSiN.pixellockscreenevolved.clock.ExpressiveClockFace
import my.github.MrxSiN.pixellockscreenevolved.clock.FaceSize
import my.github.MrxSiN.pixellockscreenevolved.clock.ResizableClockFace
import my.github.MrxSiN.pixellockscreenevolved.clock.LockScreenGlassFace
import my.github.MrxSiN.pixellockscreenevolved.clock.SmartspaceClockFace

/**
 * One [ClockFace] presented to SystemUI as a `ClockFaceController`.
 *
 * SystemUI talks to a face through four objects: the controller itself, its
 * layout, its events and its animations. This class builds all four and keeps
 * the one piece of state they share, the colour inputs, so the face only ever
 * hears a settled colour.
 */
internal class ClockFaceAdapter(
    private val api: ClockPluginApi,
    proxies: InterfaceProxy,
    private val face: ClockFace,
    private val size: FaceSize,
    /** The stops of the style's size slider ([ClockStyle.sizeSteps]). */
    private val sizeSteps: Int,
    /** Whether the large face may stand lower than the top ([ClockStyle.isMovable]). */
    movable: Boolean,
    /** The style's own choices ([ClockStyle.options]) and the look's ([ClockLooks]), read from the axes as the size is. */
    private val options: List<ClockOption>,
    /** Whether the large face keeps its awake place on the always-on display ([ClockStyle.keepsPlaceOnAod]). */
    keepsPlaceOnAod: Boolean,
    /** Whether a small face is given the size chosen for the large one ([ClockStyle.smallFaceFollowsLarge]). */
    private val followsLarge: Boolean,
    /** The host's own context, for whatever places the face against what SystemUI lays out around it. */
    val context: Context,
    initialTheme: Any,
) {

    private var theme: Any = initialTheme

    /**
     * Counts the changes to how the time is written (its text, size and width), so
     * whatever measures the time can tell its measure is out of date.
     */
    var timeChanges = 0
        private set

    /**
     * How far the parts of the face around its time have come in, from 0 to 1,
     * as the clock changes size; the time itself is carried across instead.
     */
    var arrival = 1f

    /**
     * How far the face has gone into the always-on display, from 0 awake to 1
     * dozing; below 0 while it overshoots its awake place waking on a spring ([WakeMotion]).
     */
    var dozeFraction = 0f
        private set

    /** Where the large face stands awake. */
    val clockLayout = ClockLayout(face.view, movable = movable && size == FaceSize.LARGE)

    /** The steps of the look's options chosen so far ([ClockLooks]); an option without one is at its default. */
    private val lookSteps = HashMap<String, Int>()

    /** What the look every style shares chooses: rotation, the always-on display, waking, effect and font. */
    var look: ClockLook = ClockLooks.look(options, lookSteps)
        private set

    private val stance = AodStance()

    private val placement = ClockFacePlacement(api.viewId(size), size, LockScreenInsets.largeClockTop(context), clockLayout, keepsPlaceOnAod, stance)

    private val wake = WakeMotion(::showDoze)

    /** The shader over the time ([ClockLook.effect]). */
    private val effect = ShaderEffect(face.timeView) { what, error -> AndroidLogger.warn(what, error) }

    /** The photo behind the face, as [GlassBackdrop] last gave it. */
    private var backdrop: Backdrop? = null

    /**
     * This face as the lock screen scene composes it, or null on a build whose
     * keyguard still adds and constrains the face's view itself.
     */
    private val element: Any? = api.elements?.let { elements ->
        proxies.create(
            elements.elementType,
            mapOf(
                "getKey" to { _ -> elements.key(size) },
                "getSource" to { _ -> elements.dynamicSource },
                "getContext" to { _ -> context },
                "LockscreenElement" to { args ->
                    elements.draw(requireNotNull(args[0]), requireNotNull(args[1]), face.view, size)
                    null
                },
            ),
        )
    }

    private val layout = proxies.create(
        api.faceLayoutType,
        mapOf(
            "getViews" to { _ -> listOf(face.view) },
            "applyConstraints" to { args -> args[0]?.also { placement.onLockScreen(ConstraintSetEditor(it)) } },
            "applyPreviewConstraints" to { args ->
                args[1]?.also { placement.inPreview(ConstraintSetEditor(it), api.previewTops(requireNotNull(args[0]))) }
            },
            "applyExternalDisplayPresentationConstraints" to { args -> args[0] },
            // SystemUI moves and scales the clock's views for burn-in itself, as Google's faces rely on;
            // moving them here too doubled the shift, which snapped back midway through waking up.
            "applyAodBurnIn" to IgnoreCall,
            "getElements" to { _ -> listOfNotNull(element) },
        ),
    )

    private val events = proxies.create(
        api.faceEventsType,
        mapOf(
            "onTimeTick" to { _ -> refresh() },
            "onThemeChanged" to { args -> setTheme(requireNotNull(args[0])) },
            "onFontSettingChanged" to IgnoreCall,
            "onSecondaryDisplayChanged" to IgnoreCall,
            "onTargetRegionChanged" to IgnoreCall,
        ),
    )

    private val animations = proxies.create(
        api.animationsType,
        mapOf(
            "doze" to { args -> setDoze(args[0] as Float) },
            "enter" to { _ -> (face as? ExpressiveClockFace)?.enter() },
            "charge" to { _ -> (face as? ExpressiveClockFace)?.charge() },
            "fold" to IgnoreCall,
            "onFidgetTap" to IgnoreCall,
            "onFontAxesChanged" to { args -> setAxes(requireNotNull(args[0])) },
            "onPickerCarouselSwiping" to IgnoreCall,
            "onPositionAnimated" to IgnoreCall,
        ),
    )

    private val config = api.faceConfig(hasCustomWeatherDataDisplay = face.drawsDate)

    /** Whether the face's time is moving to new text ([ClockFace.isChanging]). */
    val timeChanging: Boolean get() = face.isChanging

    /** The face's time, as [ClockFace.timeView] names it. */
    val timeView: View get() = face.timeView

    /** The face's whole view, as SystemUI places it. */
    val view: View get() = face.view

    /** The style face, exposed only for optional capabilities such as weather. */
    val viewFace: ClockFace get() = face

    val controller: Any = proxies.create(
        api.faceControllerType,
        mapOf(
            "getView" to { _ -> face.view },
            "getLayout" to { _ -> layout },
            "getConfig" to { _ -> config },
            "getEvents" to { _ -> events },
            "getAnimations" to { _ -> animations },
            "getTheme" to { _ -> theme },
            "setTheme" to { args -> setTheme(requireNotNull(args[0])) },
        ),
    )

    init {
        face.view.id = api.viewId(size)
        face.view.tag = ModuleClockFaceTag
        ModuleClockFaces.track(face, size)
        // The rows under a small clock are spaced against SystemUI's own band for it ([LockScreenInsets]).
        if (size == FaceSize.SMALL) face.view.minimumHeight = LockScreenInsets.smallClockHeight(context)
        if (api.elements != null && context.packageName == SYSTEMUI_PACKAGE) {
            val edgeToEdge = face as? EdgeToEdgeClockFace
            placement.inComposedLockScreen(face.view, { dozeFraction }, edgeToEdge?.let { edge -> DrawnScale(edge::setDrawnScale) })
        } else if (context.packageName != SYSTEMUI_PACKAGE) {
            placement.inPickerPreview(face.view)
        }
        ClockFiles.onChange(this) { showFiles() }
        recolor()
    }

    fun refresh() {
        timeChanges++
        face.refresh()
    }

    fun setTheme(theme: Any) {
        this.theme = theme
        recolor()
    }

    fun setDarkTheme(isDarkTheme: Boolean) {
        setTheme(api.withDarkTheme(theme, isDarkTheme))
    }

    /**
     * Shows what a `ClockAxisStyle` chooses. The picker passes only the axes it
     * is changing, so an axis the style does not hold is left as it is.
     */
    private fun setAxes(axisStyle: Any) {
        api.axisOf(axisStyle, ClockAxes.WIDTH_KEY)?.let(::setWidth)
        api.axisOf(axisStyle, ClockAxes.SIZE_KEY)?.let(::setSizeStep)
        options.forEach { option -> api.axisOf(axisStyle, option.key)?.let { setOption(option.key, it) } }
        val scaleX = api.axisOf(axisStyle, ClockAxes.FRAME_SCALE_X_KEY)
        val scaleY = api.axisOf(axisStyle, ClockAxes.FRAME_SCALE_Y_KEY)
        val shiftX = api.axisOf(axisStyle, ClockAxes.FRAME_SHIFT_X_KEY)
        if (scaleX != null || scaleY != null || shiftX != null) setFrame(ClockFrame.of(scaleX, scaleY, shiftX))
        val mode = api.axisOf(axisStyle, ClockAxes.POSITION_KEY)
        val share = api.axisOf(axisStyle, ClockAxes.POSITION_SHARE_KEY)
        if (mode != null || share != null) setPosition(mode, share)
    }

    /** Places the large face where stored position values choose ([ClockPosition]). */
    fun setPosition(mode: Float?, share: Float?) {
        clockLayout.position = ClockPosition.of(mode, share)
    }

    /**
     * Shows the size step the picker or the clock setting chose on the large
     * face; the small face keeps [ClockAxes.SMALL_CLOCK_SIZE_STEP]. A face that
     * cannot be resized has nothing to change.
     */
    fun setSizeStep(step: Float?) {
        val shown = if (size == FaceSize.SMALL && !followsLarge) ClockAxes.SMALL_CLOCK_SIZE_STEP else step
        timeChanges++
        (face as? ResizableClockFace)?.setSize(ClockAxes.sizeOf(shown, sizeSteps))
    }

    /** Whether a person can stretch and move this face by hand ([FramedClockFace]). */
    val isFramed: Boolean get() = face is FramedClockFace

    /** The frame shown now. */
    var frame: ClockFrame = ClockFrame.NATURAL
        private set

    /** Stretches and moves the face as [frame] says; a face that keeps its own proportions has nothing to change. */
    fun setFrame(frame: ClockFrame) {
        this.frame = frame
        timeChanges++
        (face as? FramedClockFace)?.setFrame(frame)
    }

    /** Shows the step a stored value chooses for the option under [key]; an option the style lacks is ignored. */
    fun setOption(key: String, value: Float?) {
        val option = options.firstOrNull { it.key == key } ?: return
        timeChanges++
        if (key in ClockLooks.keys) {
            lookSteps[key] = option.stepOf(value)
            showLook()
        } else {
            (face as? ConfigurableClockFace)?.setOption(key, option.stepOf(value))
        }
    }

    /** The option under [key] this face offers, its style's own or the look's, or null. */
    fun option(key: String): ClockOption? = options.firstOrNull { it.key == key }

    /** Whether the face draws through the photo behind it, its style's glass or its look's shader, so it should be given one. */
    val wantsPhoto: Boolean get() = face is BackdropClockFace || effect.wantsPhoto

    /** Draws through [backdrop], the photo behind the face, from now on, or without one where it is null. */
    fun setBackdrop(backdrop: Backdrop?) {
        this.backdrop = backdrop
        (face as? BackdropClockFace)?.setBackdrop(backdrop)
        effect.setBackdrop(backdrop)
    }

    /**
     * Shows [look]: the time turned, the always-on display's digits, place and
     * size, the wake's spring, the shader and the font. The time is turned on its
     * own view, inside the face, so where SystemUI and [ClockFacePlacement]
     * measure the face it keeps its size; its holder lets it draw past its bounds.
     */
    private fun showLook() {
        look = ClockLooks.look(options, lookSteps)
        val time = face.timeView
        if (time.rotation != look.rotation) {
            if (look.rotation != 0f) (time.parent as? ViewGroup)?.clipChildren = false
            time.rotation = look.rotation
        }
        (face as? OutliningClockFace)?.setOutlineOnAod(look.aodDigits == AodDigits.OUTLINE)
        stance.place = look.aodPlace
        stance.scale = look.aodScale
        wake.spring = look.wakeSpring?.let { ExpressiveSpring(dampingRatio = it.dampingRatio, stiffness = it.stiffness) }
        showFiles()
        showDoze(dozeFraction)
    }

    /** Shows the shader and the font uploaded through the module's app, where the look asks for them ([ClockFiles]). */
    private fun showFiles() {
        effect.set(look.effect, if (look.effect == ClockEffect.CUSTOM) ClockFiles.shaderSource() else null)
        (face as? TypefaceClockFace)?.setUploadedTypeface(if (look.uploadedFont) ClockFiles.typeface(context) else null)
    }

    /** Shows the width a stored width value chooses; a face with one width has nothing to change. */
    fun setWidth(value: Float?) {
        timeChanges++
        (face as? AdjustableWidthClockFace)?.setWidth(ClockAxes.widthOf(value))
    }

    /** Hears SystemUI's doze fraction, which the face shows at once or springs from as it wakes ([WakeMotion]). */
    fun setDoze(fraction: Float) {
        wake.onDoze(fraction.coerceIn(0f, 1f))
    }

    /** Draws the face [fraction] of the way into the always-on display, as its look draws it there. */
    private fun showDoze(fraction: Float) {
        dozeFraction = fraction
        stance.springing = wake.springing
        val dozing = fraction.coerceIn(0f, 1f)
        // Filled digits still tell the face it dozes, so it changes its time at once, but too little to thin them.
        val drawn = if (look.aodDigits == AodDigits.FILLED) minOf(dozing, FILLED_DOZE) else dozing
        (face as? DozingClockFace)?.setDoze(drawn)
        effect.setDoze(dozing)
        recolor()
        // While springing no other change redraws the face, which SystemUI no longer animates.
        if (stance.springing) face.view.invalidate()
    }

    private fun recolor() {
        val colors = api.colors(theme, context)
        val dozing = dozeFraction.coerceIn(0f, 1f)
        val color = COLOR_EVALUATOR.evaluate(dozing, colors.normal, colors.doze) as Int
        val dimmed = AodBrightness.dim(color, 1f - (1f - look.aodBrightness) * dozing)
        face.setColor(dimmed)
        effect.setTint(dimmed)
    }

    private companion object {
        const val SYSTEMUI_PACKAGE = "com.android.systemui"
        val COLOR_EVALUATOR = ArgbEvaluator()

        /** The doze a face with filled always-on digits is told of: dozing, so its time changes at once, yet not visibly thinned. */
        const val FILLED_DOZE = 0.001f
    }
}

/** Identifies this module's face without coupling smartspace placement to its concrete view type. */
internal object ModuleClockFaceTag

/**
 * Module-owned faces currently attached to one SystemUI root, so what SystemUI
 * lays out around the clock can tell one of this module's from a Pixel clock.
 */
internal object ModuleClockFaces {

    /** A face tracked without keeping it alive. */
    private class Tracked(face: ClockFace, var size: FaceSize) {
        val face = WeakReference(face)
        val view = WeakReference(face.view)
    }

    // A list walked by index: [largeIn] runs before every frame the lock screen draws, and a map's walk
    // allocates an iterator each time.
    private val faces = ArrayList<Tracked>()

    fun track(face: ClockFace, size: FaceSize) = synchronized(faces) {
        faces.removeAll { it.view.get() == null }
        val tracked = faces.firstOrNull { it.view.get() === face.view }
        if (tracked != null) tracked.size = size else faces += Tracked(face, size)
    }

    /** The module face shown in [root] that says how the lock screen's surfaces are drawn beside it ([LockScreenGlassFace]), or null. */
    fun glassFaceIn(root: View): LockScreenGlassFace? = synchronized(faces) {
        for (i in faces.indices) {
            val face = faces[i].face.get() as? LockScreenGlassFace ?: continue
            val view = face.view
            if (view.isAttachedToWindow && view.isShown && view.rootView === root) return@synchronized face
        }
        null
    }

    /** Whether a module face shown in [root] asks for SystemUI's smartspace card to be left out ([SmartspaceClockFace]). */
    fun hidesCardIn(root: View): Boolean = synchronized(faces) {
        for (i in faces.indices) {
            val face = faces[i].face.get() as? SmartspaceClockFace ?: continue
            if (face.showsSmartspace) continue
            val view = face.view
            if (view.isAttachedToWindow && view.isShown && view.rootView === root) return@synchronized true
        }
        false
    }

    /**
     * Whether a module face that writes its own date is shown in [root]: every
     * large face, and a small face that follows its large one; SystemUI's own
     * date row then has no place beside it.
     */
    fun writesDateIn(root: View): Boolean = synchronized(faces) {
        for (i in faces.indices) {
            val tracked = faces[i]
            if (tracked.size != FaceSize.LARGE && tracked.face.get()?.drawsDate != true) continue
            val view = tracked.view.get() ?: continue
            if (view.isAttachedToWindow && view.isShown && view.rootView === root) return@synchronized true
        }
        false
    }

    /** Scratch for [largeIn], under the lock. */
    private val location = IntArray(2)

    /** The large module face shown in [root], the highest where there are several. */
    fun largeIn(root: View): View? = synchronized(faces) {
        var highest: View? = null
        var highestTop = 0
        for (i in faces.indices) {
            val tracked = faces[i]
            if (tracked.size != FaceSize.LARGE) continue
            val view = tracked.view.get() ?: continue
            if (!view.isAttachedToWindow || !view.isShown || view.rootView !== root) continue
            view.getLocationOnScreen(location)
            if (highest == null || location[1] < highestTop) {
                highest = view
                highestTop = location[1]
            }
        }
        highest
    }

    /**
     * The height of the small module face on screen, in dp as Compose reads a
     * dimension, or 0 where there is none ([KeyguardSmallClockBand]). When the
     * scene first makes room for it, the face is not yet on screen; the faces
     * built for the lock screen are then measured instead, so the room is right
     * from the first frame. Faces built for previews are left out: they are
     * laid out for another window, and are taller.
     */
    fun smallFaceHeightDp(): Float = synchronized(faces) {
        var shown = 0f
        var waiting = 0f
        for (i in faces.indices) {
            val tracked = faces[i]
            if (tracked.size != FaceSize.SMALL) continue
            val view = tracked.view.get() ?: continue
            val density = view.resources.displayMetrics.density
            if (view.isAttachedToWindow) {
                if (!view.isInNotificationShade()) continue
                shown = maxOf(shown, view.measuredHeight / density)
            } else {
                if (view.measuredHeight == 0) view.measure(UNBOUNDED, UNBOUNDED)
                waiting = maxOf(waiting, view.measuredHeight / density)
            }
        }
        if (shown > 0f) shown else waiting
    }

    private val UNBOUNDED = View.MeasureSpec.makeMeasureSpec(0, View.MeasureSpec.UNSPECIFIED)
}
