package my.github.MrxSiN.pixellockscreenevolved.host

import android.graphics.Color

import kotlin.math.roundToInt

/** Dims a colour for the always-on display's brightness choice ([my.github.MrxSiN.pixellockscreenevolved.clock.ClockLook.aodBrightness]). */
internal object AodBrightness {

    /** [color] with its red, green and blue taken to [share] of themselves, its alpha kept. */
    fun dim(color: Int, share: Float): Int {
        if (share >= 1f) return color
        val s = share.coerceIn(0f, 1f)
        return Color.argb(
            Color.alpha(color),
            (Color.red(color) * s).roundToInt(),
            (Color.green(color) * s).roundToInt(),
            (Color.blue(color) * s).roundToInt(),
        )
    }
}
