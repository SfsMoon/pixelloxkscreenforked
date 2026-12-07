package my.github.MrxSiN.pixellockscreenevolved.clock

import kotlin.math.roundToInt

/**
 * What every style offers beyond its own [ClockStyle.options]: how far the
 * clock is turned, how it looks and stands on the always-on display, how it
 * springs back as the display wakes, a shader drawn over its time, and a font
 * of the person's own. Each is a [ClockOption] stored as the style's are, so
 * the picker shows them as sliders and the clock setting keeps them.
 *
 * Kept free of Android so the stepping can be unit tested; the host applies a
 * [ClockLook] to whichever face is shown.
 */
object ClockLooks {

    /** Axis keys. Renaming one silently resets that choice on every device. */
    const val ROTATION_KEY = "PIXEL_LOCK_SCREEN_EVOLVED_ROTATION"
    const val AOD_DIGITS_KEY = "PIXEL_LOCK_SCREEN_EVOLVED_AOD_DIGITS"
    const val AOD_BRIGHTNESS_KEY = "PIXEL_LOCK_SCREEN_EVOLVED_AOD_BRIGHTNESS"
    const val AOD_SIZE_KEY = "PIXEL_LOCK_SCREEN_EVOLVED_AOD_SIZE"
    const val AOD_PLACE_KEY = "PIXEL_LOCK_SCREEN_EVOLVED_AOD_PLACE"
    const val WAKE_KEY = "PIXEL_LOCK_SCREEN_EVOLVED_WAKE"
    const val WAKE_STIFFNESS_KEY = "PIXEL_LOCK_SCREEN_EVOLVED_WAKE_STIFFNESS"
    const val WAKE_BOUNCE_KEY = "PIXEL_LOCK_SCREEN_EVOLVED_WAKE_BOUNCE"
    const val EFFECT_KEY = "PIXEL_LOCK_SCREEN_EVOLVED_EFFECT"
    const val FONT_KEY = "PIXEL_LOCK_SCREEN_EVOLVED_FONT"

    /** The rotation slider's ends, in degrees; one stop per degree. */
    const val MAX_ROTATION = 180

    /** The always-on brightness slider: from 20% to 100%, in tens. */
    private val BRIGHTNESS_PERCENT = (20..100 step 10).toList()

    /** The always-on size slider: from 50% to 150% of the awake size, in tens. */
    private val SIZE_PERCENT = (50..150 step 10).toList()

    /** The spring's stiffness at each stop of its slider, the softest first, as Compose's spring takes it. */
    val STIFFNESS = listOf(100f, 200f, 300f, 400f, 600f, 800f, 1000f, 1300f, 1600f, 2000f)

    /** The spring's damping ratio at each stop of its bounce slider: no bounce first, the most last. */
    val DAMPING = listOf(1f, 0.9f, 0.8f, 0.7f, 0.6f, 0.5f, 0.4f, 0.3f)

    private const val DEFAULT_STIFFNESS_STEP = 3
    private const val DEFAULT_BOUNCE_STEP = 3

    /** Every key below, to tell an option of the look from one of the style's own. */
    val keys: Set<String> = setOf(
        ROTATION_KEY, AOD_DIGITS_KEY, AOD_BRIGHTNESS_KEY, AOD_SIZE_KEY, AOD_PLACE_KEY,
        WAKE_KEY, WAKE_STIFFNESS_KEY, WAKE_BOUNCE_KEY, EFFECT_KEY, FONT_KEY,
    )

    /** The look's options as [style] offers them: where it keeps its awake place on the always-on display, that is where it starts. */
    fun options(style: ClockStyle): List<ClockOption> = listOf(
        ClockOption(
            ROTATION_KEY, "Rotation",
            List(2 * MAX_ROTATION + 1) { degreesLabel(it - MAX_ROTATION) },
            MAX_ROTATION,
        ),
        ClockOption(AOD_DIGITS_KEY, "Digits", AodDigits.entries.map { it.label }, AodDigits.STYLE.ordinal, ClockOption.Tab.AOD),
        ClockOption(AOD_BRIGHTNESS_KEY, "Brightness", BRIGHTNESS_PERCENT.map { "$it%" }, BRIGHTNESS_PERCENT.lastIndex, ClockOption.Tab.AOD),
        ClockOption(AOD_SIZE_KEY, "Size", SIZE_PERCENT.map { "$it%" }, SIZE_PERCENT.indexOf(100), ClockOption.Tab.AOD),
        ClockOption(
            AOD_PLACE_KEY, "Place", AodPlace.entries.map { it.label },
            (if (style.keepsPlaceOnAod) AodPlace.AWAKE else AodPlace.SYSTEM).ordinal,
            ClockOption.Tab.AOD,
        ),
        ClockOption(WAKE_KEY, "Waking", listOf("System", "Spring"), 1, ClockOption.Tab.AOD),
        ClockOption(WAKE_STIFFNESS_KEY, "Spring stiffness", STIFFNESS.map { it.roundToInt().toString() }, DEFAULT_STIFFNESS_STEP, ClockOption.Tab.AOD),
        ClockOption(WAKE_BOUNCE_KEY, "Spring bounce", DAMPING.map { "${((1f - it) * 100).roundToInt()}%" }, DEFAULT_BOUNCE_STEP, ClockOption.Tab.AOD),
        ClockOption(EFFECT_KEY, "Effect", ClockEffect.entries.map { it.label }, ClockEffect.NONE.ordinal, ClockOption.Tab.EFFECTS),
        ClockOption(FONT_KEY, "Font", listOf("Style's own", "Uploaded"), 0, ClockOption.Tab.EFFECTS),
    )

    /** [style]'s own options and the look's together, as the picker and the clock read them. */
    fun allOptions(style: ClockStyle): List<ClockOption> = style.options + options(style)

    /** The look [steps] choose, a key without a step at its option's default. */
    fun look(options: List<ClockOption>, steps: Map<String, Int>): ClockLook {
        fun step(key: String): Int = steps[key] ?: options.first { it.key == key }.defaultStep
        return ClockLook(
            rotation = (step(ROTATION_KEY) - MAX_ROTATION).toFloat(),
            aodDigits = AodDigits.entries[step(AOD_DIGITS_KEY).coerceIn(0, AodDigits.entries.lastIndex)],
            aodBrightness = BRIGHTNESS_PERCENT[step(AOD_BRIGHTNESS_KEY).coerceIn(0, BRIGHTNESS_PERCENT.lastIndex)] / 100f,
            aodScale = SIZE_PERCENT[step(AOD_SIZE_KEY).coerceIn(0, SIZE_PERCENT.lastIndex)] / 100f,
            aodPlace = AodPlace.entries[step(AOD_PLACE_KEY).coerceIn(0, AodPlace.entries.lastIndex)],
            wakeSpring = if (step(WAKE_KEY) == 0) null else WakeSpring(
                stiffness = STIFFNESS[step(WAKE_STIFFNESS_KEY).coerceIn(0, STIFFNESS.lastIndex)],
                dampingRatio = DAMPING[step(WAKE_BOUNCE_KEY).coerceIn(0, DAMPING.lastIndex)],
            ),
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
    val aodDigits: AodDigits = AodDigits.STYLE,
    /** How bright the time is on the always-on display, against the style's own, from 0.2 to 1. */
    val aodBrightness: Float = 1f,
    /** How large the large clock is on the always-on display, against its size awake. */
    val aodScale: Float = 1f,
    val aodPlace: AodPlace = AodPlace.SYSTEM,
    /** The spring the clock wakes on, or null to follow SystemUI's own wake. */
    val wakeSpring: WakeSpring? = null,
    val effect: ClockEffect = ClockEffect.NONE,
    /** Whether the time is set in the font uploaded through the module's app rather than the style's own. */
    val uploadedFont: Boolean = false,
)

/** How the digits are drawn on the always-on display. */
enum class AodDigits(val label: String) {
    /** As the style draws them: thinned, outlined, or both. */
    STYLE("Style's own"),

    /** Filled, as awake, only dimmed. */
    FILLED("Filled"),

    /** As an outline, where the face can draw one. */
    OUTLINE("Outline"),
}

/** Where the large clock stands on the always-on display. */
enum class AodPlace(val label: String) {
    /** Where SystemUI puts its own clock, clear of the fingerprint sensor. */
    SYSTEM("System"),

    /** Where it stands awake. */
    AWAKE("As awake"),

    /** In the middle of the screen. */
    CENTRE("Centre"),
}

/** The spring the clock wakes on: digits filling from their always-on look, the clock moving to its awake place. */
data class WakeSpring(val stiffness: Float, val dampingRatio: Float)

/** A shader drawn over the time ([my.github.MrxSiN.pixellockscreenevolved.clock.parts.ClockShaders]). */
enum class ClockEffect(val label: String, val animated: Boolean) {
    NONE("None", false),
    GLASS("Glass", false),
    HOLOGRAM("Hologram", true),
    NEON("Neon", true),
    CHROME("Chrome", false),

    /** The AGSL uploaded through the module's app. */
    CUSTOM("Uploaded", false),
}
