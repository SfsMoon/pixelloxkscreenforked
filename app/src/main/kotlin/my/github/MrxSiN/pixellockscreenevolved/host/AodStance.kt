package my.github.MrxSiN.pixellockscreenevolved.host

import my.github.MrxSiN.pixellockscreenevolved.clock.AodSpot

/**
 * Where and how large the large face stands on the always-on display, as its
 * look chooses ([my.github.MrxSiN.pixellockscreenevolved.clock.AodLook]),
 * and whether it is springing back from there ([WakeMotion]); read by
 * [ClockFacePlacement] before every draw.
 */
internal class AodStance {
    /** Where the face's middle stands, or null where SystemUI puts its own clock. */
    var spot: AodSpot? = null
    var scale: Float = 1f
    var springing: Boolean = false
}
