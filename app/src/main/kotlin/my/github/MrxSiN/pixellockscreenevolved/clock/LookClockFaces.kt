package my.github.MrxSiN.pixellockscreenevolved.clock

import android.graphics.Typeface

/**
 * A face that can trace its digits in outline on the always-on display when a
 * person asks for it ([AodDigits.OUTLINE]), though its style thins them there instead.
 *
 * Kept apart from [ClockFace] so a face that already outlines, or cannot, is
 * never made to answer for it.
 */
interface OutliningClockFace : ClockFace {

    /** Traces the digits in outline as the display dozes from now on, or leaves them to the style where [outline] is false. */
    fun setOutlineOnAod(outline: Boolean)
}

/**
 * A face that can set its time in a font a person uploaded ([ClockLook.uploadedFont]).
 *
 * Kept apart from [ClockFace] so a face that writes no digits is never made to answer for it.
 */
interface TypefaceClockFace : ClockFace {

    /** Sets the time in [typeface] from now on, or in the style's own font where it is null. */
    fun setUploadedTypeface(typeface: Typeface?)
}
