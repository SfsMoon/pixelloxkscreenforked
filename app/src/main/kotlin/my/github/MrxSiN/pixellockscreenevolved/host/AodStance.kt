package my.github.MrxSiN.pixellockscreenevolved.host

import my.github.MrxSiN.pixellockscreenevolved.clock.AodPlace

/**
 * Where and how large the large face stands on the always-on display, as its
 * look chooses ([my.github.MrxSiN.pixellockscreenevolved.clock.ClockLook]),
 * and whether it is springing back from there ([WakeMotion]); read by
 * [ClockFacePlacement] before every draw.
 */
internal class AodStance {
    var place: AodPlace = AodPlace.SYSTEM
    var scale: Float = 1f
    var springing: Boolean = false
}
