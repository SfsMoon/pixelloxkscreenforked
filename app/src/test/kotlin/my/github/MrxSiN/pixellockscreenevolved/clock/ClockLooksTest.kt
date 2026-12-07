package my.github.MrxSiN.pixellockscreenevolved.clock

import android.content.Context
import android.graphics.drawable.Drawable

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class ClockLooksTest {

    private class Style(override val keepsPlaceOnAod: Boolean = false) : ClockStyle {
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
        val look = ClockLooks.look(options, emptyMap())
        assertEquals(0f, look.rotation)
        assertEquals(AodDigits.STYLE, look.aodDigits)
        assertEquals(1f, look.aodBrightness)
        assertEquals(1f, look.aodScale)
        assertEquals(AodPlace.SYSTEM, look.aodPlace)
        assertEquals(ClockEffect.NONE, look.effect)
        assertFalse(look.uploadedFont)
    }

    @Test
    fun aStyleThatKeepsItsPlaceOnAodStartsThere() {
        assertEquals(AodPlace.AWAKE, ClockLooks.look(ClockLooks.allOptions(Style(keepsPlaceOnAod = true)), emptyMap()).aodPlace)
    }

    @Test
    fun theRotationSliderRunsAWholeTurnByTheDegree() {
        val rotation = options.first { it.key == ClockLooks.ROTATION_KEY }
        assertEquals(361, rotation.values.size)
        assertEquals("−180°", rotation.values.first())
        assertEquals("0°", rotation.values[rotation.defaultStep])
        assertEquals(-45f, ClockLooks.look(options, mapOf(ClockLooks.ROTATION_KEY to 135)).rotation)
        assertEquals(180f, ClockLooks.look(options, mapOf(ClockLooks.ROTATION_KEY to 360)).rotation)
    }

    @Test
    fun theWakeSpringIsReadFromItsSliders() {
        val look = ClockLooks.look(
            options,
            mapOf(ClockLooks.WAKE_KEY to 1, ClockLooks.WAKE_STIFFNESS_KEY to 0, ClockLooks.WAKE_BOUNCE_KEY to 7),
        )
        assertEquals(WakeSpring(stiffness = 100f, dampingRatio = 0.3f), look.wakeSpring)
        assertNull(ClockLooks.look(options, mapOf(ClockLooks.WAKE_KEY to 0)).wakeSpring)
    }

    @Test
    fun theAlwaysOnChoicesAreReadAsShares() {
        val look = ClockLooks.look(
            options,
            mapOf(ClockLooks.AOD_BRIGHTNESS_KEY to 0, ClockLooks.AOD_SIZE_KEY to 10, ClockLooks.AOD_PLACE_KEY to 2, ClockLooks.AOD_DIGITS_KEY to 2),
        )
        assertEquals(0.2f, look.aodBrightness, 1e-6f)
        assertEquals(1.5f, look.aodScale, 1e-6f)
        assertEquals(AodPlace.CENTRE, look.aodPlace)
        assertEquals(AodDigits.OUTLINE, look.aodDigits)
    }

    @Test
    fun aStepOutOfRangeIsHeldToTheEnds() {
        val look = ClockLooks.look(options, mapOf(ClockLooks.EFFECT_KEY to 99, ClockLooks.FONT_KEY to 1))
        assertEquals(ClockEffect.CUSTOM, look.effect)
        assertTrue(look.uploadedFont)
    }
}
