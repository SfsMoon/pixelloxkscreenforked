package my.github.MrxSiN.pixellockscreenevolved.clock.parts

import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Test

import my.github.MrxSiN.pixellockscreenevolved.clock.ClockEffect

class ClockShadersTest {

    @Test
    fun everyPresetMeetsTheContractAnUploadIsHeldTo() {
        ClockEffect.entries.forEach { effect ->
            val source = ClockShaders.source(effect) ?: return@forEach
            assertNull(effect.name, ClockShaders.problemWith(source))
        }
    }

    @Test
    fun aShaderWithoutTheTimeOrMainIsRefused() {
        assertNotNull(ClockShaders.problemWith(""))
        assertNotNull(ClockShaders.problemWith("half4 main(float2 p) { return half4(1); }"))
        assertNotNull(ClockShaders.problemWith("uniform shader content;"))
        assertNull(ClockShaders.problemWith("uniform shader content;\nhalf4 main(float2 p) { return content.eval(p); }"))
    }
}
