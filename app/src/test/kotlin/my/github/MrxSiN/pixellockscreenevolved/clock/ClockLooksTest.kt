package my.github.MrxSiN.pixellockscreenevolved.clock

import android.content.Context
import android.graphics.drawable.Drawable

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class ClockLooksTest {

    private class Style : ClockStyle {
        override val id = "test"
        override val name = "Test"
        override val description = "Test"
        override val options = listOf(ClockOption("OWN", "Own", listOf("a", "b"), 0))
        override fun createFace(context: Context, size: FaceSize): ClockFace = error("not drawn")
        override fun createThumbnail(context: Context): Drawable = error("not drawn")
    }

    private val options = ClockLooks.allOptions(Style())

    @Test
    fun everyStyleOffersTheLookAfterItsOwnOptions() {
        assertEquals("OWN", options.first().key)
        assertEquals(ClockLooks.keys, options.drop(1).map { it.key }.toSet())
        assertEquals(options.size, options.map { it.key }.distinct().size)
    }

    @Test
    fun aClockThatStoredNothingLooksAsItsStyleDoes() {
        val look = ClockLooks.look(emptyMap())
        assertEquals(0f, look.rotation)
        assertEquals(ClockEffect.NONE, look.effect)
        assertFalse(look.uploadedFont)
    }

    @Test
    fun theTimeIsTurnedOnThePreviewAndItsFontChosenWithTheDigits() {
        assertEquals(ClockOption.Tab.PREVIEW, ClockLooks.options.first { it.key == ClockLooks.ROTATION_KEY }.tab)
        assertEquals(ClockOption.Tab.DIGITS, ClockLooks.options.first { it.key == ClockLooks.FONT_KEY }.tab)
        assertEquals(ClockOption.Tab.EFFECTS, ClockLooks.options.first { it.key == ClockLooks.EFFECT_KEY }.tab)
    }

    @Test
    fun theAlwaysOnDisplayIsNoLongerChosenPerClock() {
        assertTrue(ClockLooks.options.none { it.key.contains("AOD") || it.key.contains("WAKE") })
    }

    @Test
    fun anEffectKeepsTheStepItWasStoredAt() {
        assertEquals(
            listOf("NONE", "GLASS", "HOLOGRAM", "NEON", "CHROME", "CUSTOM", "PHOSPHOR"),
            ClockEffect.entries.map { it.name },
        )
    }

    @Test
    fun theRotationSliderRunsAWholeTurnByTheDegree() {
        val rotation = options.first { it.key == ClockLooks.ROTATION_KEY }
        assertEquals(361, rotation.values.size)
        assertEquals("−180°", rotation.values.first())
        assertEquals("0°", rotation.values[rotation.defaultStep])
        assertEquals(-45f, ClockLooks.look(mapOf(ClockLooks.ROTATION_KEY to 135)).rotation)
        assertEquals(180f, ClockLooks.look(mapOf(ClockLooks.ROTATION_KEY to 360)).rotation)
    }

    @Test
    fun aStepOutOfRangeIsHeldToTheEnds() {
        val look = ClockLooks.look(mapOf(ClockLooks.EFFECT_KEY to 99, ClockLooks.FONT_KEY to 1))
        assertEquals(ClockEffect.entries.last(), look.effect)
        assertTrue(look.uploadedFont)
    }
}
