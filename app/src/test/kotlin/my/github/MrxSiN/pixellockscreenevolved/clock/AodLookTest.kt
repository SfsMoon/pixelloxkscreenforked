package my.github.MrxSiN.pixellockscreenevolved.clock

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class AodLookTest {

    @Test
    fun nothingStoredIsTheDefaultLook() {
        val look = AodLook.decode(null)
        assertEquals(AodLook(), look)
        assertEquals(AodDigits.STYLE, look.digits)
        assertEquals(1f, look.brightness)
        assertEquals(1f, look.scale)
        assertNull(look.spot)
        assertEquals(WakeSpring(stiffness = 400f, dampingRatio = 0.7f), look.wakeSpring)
    }

    @Test
    fun aLookReadsBackAsItWasStored() {
        val look = AodLook(
            digits = AodDigits.OUTLINE,
            brightnessStep = 0,
            sizeStep = AodLook.SIZE_PERCENT.lastIndex,
            spot = AodSpot(0.25f, 0.6f),
            springs = true,
            stiffnessStep = 0,
            bounceStep = AodLook.DAMPING.lastIndex,
        )
        val read = AodLook.decode(look.encode())
        assertEquals(look, read)
        assertEquals(0.2f, read.brightness, 1e-6f)
        assertEquals(1.5f, read.scale, 1e-6f)
        assertEquals(WakeSpring(stiffness = 100f, dampingRatio = 0.3f), read.wakeSpring)
    }

    @Test
    fun theSystemsPlaceAndWakeAreStoredToo() {
        val read = AodLook.decode(AodLook(spot = null, springs = false).encode())
        assertNull(read.spot)
        assertNull(read.wakeSpring)
    }

    @Test
    fun valuesBetweenStopsGoToTheNearestAndBrokenOnesToTheDefault() {
        val read = AodLook.decode("digits=SPARKLY;brightness=57;size=999;x=1500;y=-20;stiffness=650;bounce=x;junk")
        assertEquals(AodDigits.STYLE, read.digits)
        assertEquals(60, AodLook.BRIGHTNESS_PERCENT[read.brightnessStep])
        assertEquals(AodLook.SIZE_PERCENT.lastIndex, read.sizeStep)
        assertEquals(AodSpot(1f, 0f), read.spot)
        assertEquals(600f, AodLook.STIFFNESS[read.stiffnessStep])
        assertEquals(AodLook().bounceStep, read.bounceStep)
    }

    @Test
    fun filledDigitsTellTheFaceItDozesWithoutThinningThem() {
        val filled = AodLook(digits = AodDigits.FILLED)
        assertEquals(0f, filled.drawnDoze(0f))
        assertEquals(0.001f, filled.drawnDoze(1f), 1e-6f)
        assertEquals(1f, AodLook().drawnDoze(1f))
    }

    @Test
    fun brightnessDimsOnlyAsTheDisplayDozes() {
        val dim = AodLook(brightnessStep = 0)
        assertEquals(1f, dim.brightnessAt(0f))
        assertEquals(0.6f, dim.brightnessAt(0.5f), 1e-6f)
        assertEquals(0.2f, dim.brightnessAt(1f), 1e-6f)
    }
}
