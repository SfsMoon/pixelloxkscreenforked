package my.github.MrxSiN.pixellockscreenevolved.clock

/**
 * What every style offers beyond its own [ClockStyle.options]: how far the
 * clock is turned, a shader drawn over its time, and a font of the person's
 * own. Each is a [ClockOption] stored as the style's are, so the picker shows
 * them as sliders and the clock setting keeps them. How the clock looks on the
 * always-on display is chosen once for every style instead ([AodLook]).
 *
 * Kept free of Android so the stepping can be unit tested; the host applies a
 * [ClockLook] to whichever face is shown.
 */
object ClockLooks {

    /** Axis keys. Renaming one silently resets that choice on every device. */
    const val ROTATION_KEY = "PIXEL_LOCK_SCREEN_EVOLVED_ROTATION"
    const val EFFECT_KEY = "PIXEL_LOCK_SCREEN_EVOLVED_EFFECT"
    const val FONT_KEY = "PIXEL_LOCK_SCREEN_EVOLVED_FONT"

    /** The rotation slider's ends, in degrees; one stop per degree. */
    const val MAX_ROTATION = 180

    /** Every key below, to tell an option of the look from one of the style's own. */
    val keys: Set<String> = setOf(ROTATION_KEY, EFFECT_KEY, FONT_KEY)

    /** The look's options, the same for every style. */
    val options: List<ClockOption> = listOf(
        ClockOption(
            ROTATION_KEY, "Rotation",
            List(2 * MAX_ROTATION + 1) { degreesLabel(it - MAX_ROTATION) },
            MAX_ROTATION,
            ClockOption.Tab.PREVIEW,
        ),
        ClockOption(EFFECT_KEY, "Effect", ClockEffect.entries.map { it.label }, ClockEffect.NONE.ordinal, ClockOption.Tab.EFFECTS),
        ClockOption(FONT_KEY, "Font", listOf("Style's own", "Uploaded"), 0, ClockOption.Tab.DIGITS),
    )

    /** [style]'s own options and the look's together, as the picker and the clock read them. */
    fun allOptions(style: ClockStyle): List<ClockOption> = style.options + options

    /** The look [steps] choose, a key without a step at its option's default. */
    fun look(steps: Map<String, Int>): ClockLook {
        fun step(key: String): Int = steps[key] ?: options.first { it.key == key }.defaultStep
        return ClockLook(
            rotation = (step(ROTATION_KEY) - MAX_ROTATION).toFloat(),
            effect = ClockEffect.entries[step(EFFECT_KEY).coerceIn(0, ClockEffect.entries.lastIndex)],
            uploadedFont = step(FONT_KEY) == 1,
        )
    }

    /** "−45°", with a true minus, as a slider label. */
    fun degreesLabel(degrees: Int): String = if (degrees < 0) "−${-degrees}°" else "$degrees°"
}

/** The choices of [ClockLooks], read from the clock setting. */
data class ClockLook(
    /** Degrees the clock is turned, clockwise, from −180 to 180. */
    val rotation: Float = 0f,
    val effect: ClockEffect = ClockEffect.NONE,
    /** Whether the time is set in the font uploaded through the module's app rather than the style's own. */
    val uploadedFont: Boolean = false,
)

/**
 * A shader drawn over the time ([my.github.MrxSiN.pixellockscreenevolved.clock.parts.ClockShaders]).
 * The clock setting stores an effect by its place in this list, so a new one is only ever added at its end.
 */
enum class ClockEffect(val label: String, val animated: Boolean) {
    NONE("None", false),
    GLASS("Glass", false),
    HOLOGRAM("Hologram", true),
    NEON("Neon", true),
    CHROME("Chrome", false),

    /** The AGSL uploaded through the module's app. */
    CUSTOM("Uploaded", false),

    /** An old vector monitor: the time as glowing outlines, one colour, bent and lined like a CRT. */
    PHOSPHOR("Phosphor", true),
}
