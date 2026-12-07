package my.github.MrxSiN.pixellockscreenevolved.clock.parts

import android.graphics.BitmapShader
import android.graphics.Color
import android.graphics.LinearGradient
import android.graphics.Matrix
import android.graphics.RenderEffect
import android.graphics.RuntimeShader
import android.graphics.Shader
import android.os.SystemClock
import android.view.View
import android.view.ViewTreeObserver

import my.github.MrxSiN.pixellockscreenevolved.clock.Backdrop
import my.github.MrxSiN.pixellockscreenevolved.clock.ClockEffect

/**
 * Draws [view], a face's time, through a shader ([ClockShaders]) as a
 * `RenderEffect`, so any style can be drawn as glass, a hologram, neon, chrome
 * or a person's own AGSL.
 *
 * The effect is set again only when what it reads changes: the time's size,
 * the photo behind it and where that stands, its colour, and on every frame
 * for a shader that reads the time. It is off on the always-on display, where
 * the time is drawn as the style draws it, with as few pixels lit as it allows.
 * A shader that fails to build or to draw is left off and reported once
 * ([onFailure]); the time is then drawn as the style draws it.
 */
class ShaderEffect(private val view: View, private val onFailure: (String, Throwable) -> Unit) {

    private var effect = ClockEffect.NONE
    private var customSource: String? = null
    private var shader: RuntimeShader? = null

    /** The optional uniforms the shader declares, found once as it is built. */
    private var declared = emptySet<String>()

    private var tint = Color.WHITE
    private var dozing = false
    private var backdrop: Backdrop? = null
    private var photoShader: BitmapShader? = null
    private val photoToView = Matrix()
    private val appliedPhotoToView = Matrix()
    private var appliedWidth = 0
    private var appliedHeight = 0
    private var hadPhoto = false
    private var started = 0L
    private var dirty = true

    private val beforeDraw = ViewTreeObserver.OnPreDrawListener {
        if (shader != null && !dozing) refresh()
        true
    }

    init {
        view.addOnAttachStateChangeListener(object : View.OnAttachStateChangeListener {
            override fun onViewAttachedToWindow(attached: View) {
                attached.viewTreeObserver.addOnPreDrawListener(beforeDraw)
            }

            override fun onViewDetachedFromWindow(detached: View) {
                detached.viewTreeObserver.removeOnPreDrawListener(beforeDraw)
            }
        })
        if (view.isAttachedToWindow) view.viewTreeObserver.addOnPreDrawListener(beforeDraw)
    }

    /** Whether the effect draws through the photo behind the time, so the face should be given one. */
    val wantsPhoto: Boolean get() = ClockShaders.PHOTO in declared

    /** Draws the time through [effect] from now on, [custom] being the AGSL of [ClockEffect.CUSTOM]. */
    fun set(effect: ClockEffect, custom: String?) {
        if (effect == this.effect && (effect != ClockEffect.CUSTOM || custom == customSource)) return
        this.effect = effect
        customSource = custom
        build()
    }

    fun setTint(color: Int) {
        if (color == tint) return
        tint = color
        dirty = true
        view.invalidate()
    }

    /** Takes the effect off while the display dozes at all, and puts it back once it is awake. */
    fun setDoze(fraction: Float) {
        val next = fraction > 0f
        if (next == dozing) return
        dozing = next
        if (dozing) {
            view.setRenderEffect(null)
        } else {
            dirty = true
            view.invalidate()
        }
    }

    fun setBackdrop(backdrop: Backdrop?) {
        if (backdrop === this.backdrop) return
        this.backdrop = backdrop
        photoShader = backdrop?.let { BitmapShader(it.picture, Shader.TileMode.CLAMP, Shader.TileMode.CLAMP) }
        dirty = true
        view.invalidate()
    }

    private fun build() {
        shader = null
        declared = emptySet()
        val source = if (effect == ClockEffect.CUSTOM) customSource else ClockShaders.source(effect)
        if (source == null || ClockShaders.problemWith(source) != null) {
            view.setRenderEffect(null)
            return
        }
        try {
            val built = RuntimeShader(source)
            declared = OPTIONAL.filterTo(HashSet()) { declares(built, it) }
            shader = built
            started = SystemClock.uptimeMillis()
            dirty = true
            view.invalidate()
        } catch (error: RuntimeException) {
            onFailure("The ${effect.label} shader could not be built", error)
            view.setRenderEffect(null)
        }
    }

    /** Sets the effect again where what it reads has changed; before every draw while it is on. */
    private fun refresh() {
        val built = shader ?: return
        val width = view.width
        val height = view.height
        if (width <= 0 || height <= 0) return
        val photo = placedPhoto()
        val animated = ClockShaders.TIME in declared
        if (!dirty && !animated && width == appliedWidth && height == appliedHeight && photo == hadPhoto &&
            (!photo || photoToView == appliedPhotoToView)
        ) {
            return
        }
        try {
            uniforms(built, width, height, photo)
            view.setRenderEffect(RenderEffect.createRuntimeShaderEffect(built, ClockShaders.CONTENT))
        } catch (error: RuntimeException) {
            onFailure("The ${effect.label} shader could not be drawn", error)
            shader = null
            view.setRenderEffect(null)
            return
        }
        dirty = false
        appliedWidth = width
        appliedHeight = height
        hadPhoto = photo
        appliedPhotoToView.set(photoToView)
        if (animated) view.postInvalidateOnAnimation()
    }

    /** Whether the photo stands behind the time now, leaving where in [photoToView]. */
    private fun placedPhoto(): Boolean {
        if (ClockShaders.PHOTO !in declared) return false
        val behind = backdrop ?: return false
        val picture = photoShader ?: return false
        if (!behind.place(view, photoToView)) return false
        picture.setLocalMatrix(photoToView)
        return true
    }

    private fun uniforms(built: RuntimeShader, width: Int, height: Int, photo: Boolean) {
        if (ClockShaders.RESOLUTION in declared) built.setFloatUniform(ClockShaders.RESOLUTION, width.toFloat(), height.toFloat())
        if (ClockShaders.TIME in declared) built.setFloatUniform(ClockShaders.TIME, (SystemClock.uptimeMillis() - started) / MILLIS_PER_SECOND)
        if (ClockShaders.TINT in declared) {
            built.setFloatUniform(ClockShaders.TINT, Color.red(tint) / CHANNEL, Color.green(tint) / CHANNEL, Color.blue(tint) / CHANNEL, Color.alpha(tint) / CHANNEL)
        }
        if (ClockShaders.HAS_PHOTO in declared) built.setFloatUniform(ClockShaders.HAS_PHOTO, if (photo) 1f else 0f)
        if (ClockShaders.PHOTO in declared) built.setInputShader(ClockShaders.PHOTO, (if (photo) photoShader else null) ?: NO_PHOTO)
    }

    private companion object {
        const val MILLIS_PER_SECOND = 1000f
        const val CHANNEL = 255f

        val OPTIONAL = listOf(ClockShaders.PHOTO, ClockShaders.RESOLUTION, ClockShaders.TIME, ClockShaders.TINT, ClockShaders.HAS_PHOTO)

        /** What `photo` reads where there is none: nothing. */
        val NO_PHOTO: Shader = LinearGradient(0f, 0f, 1f, 0f, Color.TRANSPARENT, Color.TRANSPARENT, Shader.TileMode.CLAMP)

        /** Whether [shader] declares [name] as the type [ClockShaders] documents for it, found by setting it once. */
        fun declares(shader: RuntimeShader, name: String): Boolean = try {
            when (name) {
                ClockShaders.PHOTO -> shader.setInputShader(name, NO_PHOTO)
                ClockShaders.RESOLUTION -> shader.setFloatUniform(name, 1f, 1f)
                ClockShaders.TINT -> shader.setFloatUniform(name, 1f, 1f, 1f, 1f)
                else -> shader.setFloatUniform(name, 0f)
            }
            true
        } catch (_: IllegalArgumentException) {
            false
        }
    }
}
