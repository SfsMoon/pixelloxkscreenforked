package my.github.MrxSiN.pixellockscreenevolved.clock

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class ClockTurnTest {

    @Test
    fun aTurnStaysWithinAHalfTurnEitherWay() {
        assertEquals(-170f, ClockTurn.wrap(190f), 1e-4f)
        assertEquals(170f, ClockTurn.wrap(-190f), 1e-4f)
        assertEquals(-170, ClockTurn.turned(170f, 20f))
    }

    @Test
    fun aTurnSnapsToEveryEighthNearIt() {
        assertEquals(0, ClockTurn.turned(10f, -8f))
        assertEquals(45, ClockTurn.turned(40f, 3f))
        assertEquals(30, ClockTurn.turned(0f, 30f))
        assertNull(ClockTurn.snap(30f))
    }

    @Test
    fun theStepIsTheSlidersOwn() {
        assertEquals(ClockLooks.MAX_ROTATION, ClockTurn.stepOf(0))
        assertEquals(0, ClockTurn.stepOf(-ClockLooks.MAX_ROTATION))
    }
}

class ClockFrameStretchTest {

    @Test
    fun theDraggedCornerFollowsTheFingerAndTheOppositeStays() {
        val frame = ClockFrame.NATURAL.stretched(cornerX = 1, cornerY = 1, dx = 100f, dy = 50f, width = 200f, height = 100f, screenWidth = 1000f, snap = 0f)
        assertEquals(1.5f, frame.scaleX, 1e-6f)
        assertEquals(1.5f, frame.scaleY, 1e-6f)
        assertEquals(0.05f, frame.shiftX, 1e-6f)
    }

    @Test
    fun aSideNearItsNaturalLengthTakesIt() {
        val frame = ClockFrame(scaleX = 2f).stretched(cornerX = -1, cornerY = 1, dx = 195f, dy = 3f, width = 400f, height = 100f, screenWidth = 1000f, snap = 8f)
        assertEquals(1f, frame.scaleX, 1e-6f)
        assertEquals(1f, frame.scaleY, 1e-6f)
    }
}
