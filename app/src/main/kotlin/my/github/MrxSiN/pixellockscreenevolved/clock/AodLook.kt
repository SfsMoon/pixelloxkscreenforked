package my.github.MrxSiN.pixellockscreenevolved.clock

import kotlin.math.roundToInt

/**
 * How this module's large clock looks and stands on the always-on display, and
 * how it springs back as the display wakes, whichever style is chosen: the
 * digits' look, how bright and how large it is, where it stands, and the wake's
 * spring. Wallpaper & style's Always-on display editor chooses it and stores it
 * as one line of text ([encode]); SystemUI reads it back ([decode]).
 *
 * Kept free of Android so the stepping and the stored form can be unit tested.
 */
data class AodLook(
    val digits: AodDigits = AodDigits.STYLE,
    /** The brightness step, an index into [BRIGHTNESS_PERCENT]. */
    val brightnessStep: Int = BRIGHTNESS_PERCENT.lastIndex,
    /** The size step, an index into [SIZE_PERCENT]. */
    val sizeStep: Int = SIZE_PERCENT.indexOf(100),
    /** Where the clock's middle stands, or null where SystemUI puts its own clock. */
    val spot: AodSpot? = null,
    /** Whether the clock wakes on [wakeSpring] rather than SystemUI's own curve. */
    val springs: Boolean = true,
    /** The spring's stiffness step, an index into [STIFFNESS]. */
    val stiffnessStep: Int = DEFAULT_STIFFNESS_STEP,
    /** The spring's bounce step, an index into [DAMPING]. */
    val bounceStep: Int = DEFAULT_BOUNCE_STEP,
) {

    /** How bright the time is against the style's own, from 0.2 to 1. */
    val brightness: Float get() = BRIGHTNESS_PERCENT[brightnessStep.coerceIn(0, BRIGHTNESS_PERCENT.lastIndex)] / PERCENT

    /** How large the large clock is against its size awake. */
    val scale: Float get() = SIZE_PERCENT[sizeStep.coerceIn(0, SIZE_PERCENT.lastIndex)] / PERCENT

    /** The spring the clock wakes on, or null to follow SystemUI's own wake. */
    val wakeSpring: WakeSpring?
        get() = if (!springs) null else WakeSpring(
            stiffness = STIFFNESS[stiffnessStep.coerceIn(0, STIFFNESS.lastIndex)],
            dampingRatio = DAMPING[bounceStep.coerceIn(0, DAMPING.lastIndex)],
        )

    /**
     * The doze a face is told of at [dozing]: filled digits still tell it that it dozes, so it changes its
     * time at once, but too little to thin them.
     */
    fun drawnDoze(dozing: Float): Float = if (digits == AodDigits.FILLED) minOf(dozing, FILLED_DOZE) else dozing

    /** How much of its colour the time keeps at [dozing], from 1 awake to [brightness] dozing. */
    fun brightnessAt(dozing: Float): Float = 1f - (1f - brightness) * dozing

    /** The look as one line, `key=value` pairs split by `;`, as [decode] reads it back. */
    fun encode(): String = buildList {
        add("$DIGITS=${digits.name}")
        add("$BRIGHTNESS=${BRIGHTNESS_PERCENT[brightnessStep.coerceIn(0, BRIGHTNESS_PERCENT.lastIndex)]}")
        add("$SIZE=${SIZE_PERCENT[sizeStep.coerceIn(0, SIZE_PERCENT.lastIndex)]}")
        spot?.let {
            add("$X=${(it.x * PERMILLE).roundToInt()}")
            add("$Y=${(it.y * PERMILLE).roundToInt()}")
        }
        add("$SPRING=${if (springs) 1 else 0}")
        add("$STIFFNESS_KEY=${STIFFNESS[stiffnessStep.coerceIn(0, STIFFNESS.lastIndex)].roundToInt()}")
        add("$BOUNCE=${bouncePercent(bounceStep)}")
    }.joinToString(";")

    companion object {
        /** The brightness slider: from 20% to 100%, in tens. */
        val BRIGHTNESS_PERCENT: List<Int> = (20..100 step 10).toList()

        /** The size slider: from 50% to 150% of the awake size, in tens. */
        val SIZE_PERCENT: List<Int> = (50..150 step 10).toList()

        /** The spring's stiffness at each stop of its slider, the softest first, as Compose's spring takes it. */
        val STIFFNESS: List<Float> = listOf(100f, 200f, 300f, 400f, 600f, 800f, 1000f, 1300f, 1600f, 2000f)

        /** The spring's damping ratio at each stop of its bounce slider: no bounce first, the most last. */
        val DAMPING: List<Float> = listOf(1f, 0.9f, 0.8f, 0.7f, 0.6f, 0.5f, 0.4f, 0.3f)

        /** The bounce slider's label at [step]: how far from critically damped, in percent. */
        fun bouncePercent(step: Int): Int = ((1f - DAMPING[step.coerceIn(0, DAMPING.lastIndex)]) * PERCENT).roundToInt()

        /** The look [stored] describes; what it lacks, or holds out of range, is at its default. */
        fun decode(stored: String?): AodLook {
            val values = stored.orEmpty().split(';').mapNotNull { pair ->
                val at = pair.indexOf('=')
                if (at <= 0) null else pair.substring(0, at).trim() to pair.substring(at + 1).trim()
            }.toMap()
            fun int(key: String): Int? = values[key]?.toIntOrNull()
            val default = AodLook()
            val x = int(X)
            val y = int(Y)
            return AodLook(
                digits = AodDigits.entries.firstOrNull { it.name == values[DIGITS] } ?: default.digits,
                brightnessStep = int(BRIGHTNESS)?.let { nearest(BRIGHTNESS_PERCENT.map(Int::toFloat), it.toFloat()) } ?: default.brightnessStep,
                sizeStep = int(SIZE)?.let { nearest(SIZE_PERCENT.map(Int::toFloat), it.toFloat()) } ?: default.sizeStep,
                spot = if (x != null && y != null) AodSpot(x / PERMILLE, y / PERMILLE).clamped() else null,
                springs = int(SPRING)?.let { it != 0 } ?: default.springs,
                stiffnessStep = int(STIFFNESS_KEY)?.let { nearest(STIFFNESS, it.toFloat()) } ?: default.stiffnessStep,
                bounceStep = int(BOUNCE)?.let { percent -> nearest(DAMPING.map { (1f - it) * PERCENT }, percent.toFloat()) } ?: default.bounceStep,
            )
        }

        /** The index of the stop in [stops] closest to [value]. */
        private fun nearest(stops: List<Float>, value: Float): Int = stops.indices.minBy { kotlin.math.abs(stops[it] - value) }

        private const val DEFAULT_STIFFNESS_STEP = 3
        private const val DEFAULT_BOUNCE_STEP = 3
        private const val PERCENT = 100f
        private const val PERMILLE = 1000f
        private const val FILLED_DOZE = 0.001f

        /** Stored keys. Renaming one silently resets that choice on every device. */
        private const val DIGITS = "digits"
        private const val BRIGHTNESS = "brightness"
        private const val SIZE = "size"
        private const val X = "x"
        private const val Y = "y"
        private const val SPRING = "spring"
        private const val STIFFNESS_KEY = "stiffness"
        private const val BOUNCE = "bounce"
    }
}

/** Where the large clock's middle stands on the always-on display, as shares of the screen's width and height. */
data class AodSpot(val x: Float, val y: Float) {
    fun clamped(): AodSpot = AodSpot(x.coerceIn(0f, 1f), y.coerceIn(0f, 1f))
}

/** How the digits are drawn on the always-on display. */
enum class AodDigits(val label: String) {
    /** As the style draws them: thinned, outlined, or both. */
    STYLE("Style's own"),

    /** Filled, as awake, only dimmed. */
    FILLED("Filled"),

    /** As an outline, where the face can draw one. */
    OUTLINE("Outline"),
}

/** The spring the clock wakes on: digits filling from their always-on look, the clock moving to its awake place. */
data class WakeSpring(val stiffness: Float, val dampingRatio: Float)
