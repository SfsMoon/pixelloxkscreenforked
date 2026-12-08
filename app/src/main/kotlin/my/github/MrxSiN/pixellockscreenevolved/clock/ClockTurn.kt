package my.github.MrxSiN.pixellockscreenevolved.clock

import kotlin.math.abs
import kotlin.math.roundToInt

/**
 * How a finger turns the time ([ClockLooks.ROTATION_KEY]): by as far as it has
 * gone round, within a half turn either way, snapping to every eighth of a
 * turn near it, upright among them. Kept free of Android so it can be unit tested.
 */
object ClockTurn {

    /** The turns the time snaps to: every eighth of a full one. */
    const val SNAP_EVERY = 45f

    /** How near one of those, in degrees, the time snaps to it. */
    const val SNAP_WITHIN = 3f

    /** [degrees] brought within a half turn either way. */
    fun wrap(degrees: Float): Float = ((degrees + 540f) % 360f) - 180f

    /** The eighth of a turn [degrees] snaps to, or null where it is not near one. */
    fun snap(degrees: Float): Float? {
        val square = (degrees / SNAP_EVERY).roundToInt() * SNAP_EVERY
        return square.takeIf { abs(degrees - square) < SNAP_WITHIN }
    }

    /** The whole degrees the time stands at turned from [start] by [by], snapped where near an eighth of a turn. */
    fun turned(start: Float, by: Float): Int {
        val degrees = wrap(start + by)
        return (snap(degrees) ?: degrees).roundToInt().coerceIn(-ClockLooks.MAX_ROTATION, ClockLooks.MAX_ROTATION)
    }

    /** The rotation slider's step at [degrees]. */
    fun stepOf(degrees: Int): Int = degrees + ClockLooks.MAX_ROTATION
}
