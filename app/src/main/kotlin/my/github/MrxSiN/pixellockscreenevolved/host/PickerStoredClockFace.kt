package my.github.MrxSiN.pixellockscreenevolved.host

import android.content.Context
import android.view.ViewGroup

import my.github.MrxSiN.pixellockscreenevolved.clock.AdjustableWidthClockFace
import my.github.MrxSiN.pixellockscreenevolved.clock.ClockFace
import my.github.MrxSiN.pixellockscreenevolved.clock.ClockLooks
import my.github.MrxSiN.pixellockscreenevolved.clock.ClockStyle
import my.github.MrxSiN.pixellockscreenevolved.clock.ConfigurableClockFace
import my.github.MrxSiN.pixellockscreenevolved.clock.FaceSize
import my.github.MrxSiN.pixellockscreenevolved.clock.FramedClockFace
import my.github.MrxSiN.pixellockscreenevolved.clock.ResizableClockFace
import my.github.MrxSiN.pixellockscreenevolved.clock.TypefaceClockFace

/**
 * The large face of the clock the setting in effect chooses, drawn by the
 * module's own style in Wallpaper & style's process, with the width, size,
 * frame, options, rotation and font the setting stores, for a preview of
 * the picker's own outside its clock carousel ([PickerAodEditor]).
 */
internal object PickerStoredClockFace {

    /** A face, and whether it is the clock chosen; where one of the Pixel's is, this module's first style stands in. */
    class Built(val face: ClockFace, val isChosen: Boolean)

    fun build(context: Context, styles: List<ClockStyle>, state: PickerClockState): Built? {
        val id = state.storedClockId()
        val chosen = styles.firstOrNull { it.id == id }
        val style = chosen ?: styles.firstOrNull() ?: return null
        val face = style.createFace(context, FaceSize.LARGE)
        fun stored(key: String) = if (chosen != null) state.storedAxis(key) else null
        (face as? AdjustableWidthClockFace)?.setWidth(ClockAxes.widthOf(stored(ClockAxes.WIDTH_KEY)))
        (face as? ResizableClockFace)?.setSize(ClockAxes.sizeOf(stored(ClockAxes.SIZE_KEY), style.sizeSteps))
        if (chosen != null) (face as? FramedClockFace)?.setFrame(state.storedFrame())
        val lookSteps = HashMap<String, Int>()
        ClockLooks.allOptions(style).forEach { option ->
            val step = option.stepOf(stored(option.key))
            if (option.key in ClockLooks.keys) lookSteps[option.key] = step else (face as? ConfigurableClockFace)?.setOption(option.key, step)
        }
        val look = ClockLooks.look(lookSteps)
        if (look.rotation != 0f) {
            (face.timeView.parent as? ViewGroup)?.clipChildren = false
            face.timeView.rotation = look.rotation
        }
        if (look.uploadedFont) (face as? TypefaceClockFace)?.setUploadedTypeface(ClockFiles.typeface(context))
        return Built(face, chosen != null)
    }
}
