package my.github.MrxSiN.pixellockscreenevolved.host

import android.view.Choreographer

import my.github.MrxSiN.pixellockscreenevolved.motion.ExpressiveSpring

/**
 * The doze fraction a face is drawn at, from the one SystemUI hands it.
 *
 * Without a [spring] it is SystemUI's own. With one, as the display starts to
 * wake from fully dozing the face leaves SystemUI's curve and follows the
 * spring from 1 to 0 instead, frame by frame: its digits fill from their
 * always-on look and it moves to its awake place, overshooting it and settling
 * as the spring's bounce says ([AodStance.springing]); a fraction below 0 is
 * that overshoot. Once the spring has settled the face stays awake until
 * SystemUI's own fraction reaches 0 too; going back to sleep at any point
 * hands the face back to SystemUI at once.
 */
internal class WakeMotion(private val show: (Float) -> Unit) {

    private enum class State { FOLLOWING, SPRINGING, SETTLED }

    var spring: ExpressiveSpring? = null

    private var state = State.FOLLOWING
    private var last = 0f
    private var startNanos = 0L

    /** Whether the face follows the spring now rather than SystemUI. */
    val springing: Boolean get() = state == State.SPRINGING

    private val frame = object : Choreographer.FrameCallback {
        override fun doFrame(frameTimeNanos: Long) {
            if (state != State.SPRINGING) return
            val shape = spring
            val seconds = (frameTimeNanos - startNanos).coerceAtLeast(0L) / NANOS_PER_SECOND
            if (shape == null || seconds * MILLIS_PER_SECOND >= shape.settleMillis) {
                state = if (last == 0f) State.FOLLOWING else State.SETTLED
                show(0f)
                return
            }
            show(1f - shape.valueAt(seconds))
            Choreographer.getInstance().postFrameCallback(this)
        }
    }

    /** Hears SystemUI's doze fraction [raw], showing it or leaving the face to the spring. */
    fun onDoze(raw: Float) {
        val before = last
        last = raw
        when {
            raw > before -> stop()
            state == State.FOLLOWING && spring != null && before >= FULLY_DOZING && raw < before -> {
                state = State.SPRINGING
                startNanos = System.nanoTime()
                Choreographer.getInstance().postFrameCallback(frame)
                return
            }
            state == State.SETTLED && raw == 0f -> state = State.FOLLOWING
        }
        when (state) {
            State.FOLLOWING -> show(raw)
            State.SPRINGING -> Unit
            State.SETTLED -> show(0f)
        }
    }

    private fun stop() {
        if (state == State.SPRINGING) Choreographer.getInstance().removeFrameCallback(frame)
        state = State.FOLLOWING
    }

    private companion object {
        /** A fraction at or above this is taken for the display fully dozing, from which a wake springs. */
        const val FULLY_DOZING = 0.99f
        const val NANOS_PER_SECOND = 1_000_000_000f
        const val MILLIS_PER_SECOND = 1000f
    }
}
