package my.github.MrxSiN.pixellockscreenevolved.host

import android.content.Context
import android.view.ViewGroup

import my.github.MrxSiN.pixellockscreenevolved.clock.AdjustableWidthClockFace
import my.github.MrxSiN.pixellockscreenevolved.clock.ClockFace
import my.github.MrxSiN.pixellockscreenevolved.clock.ClockFrame
import my.github.MrxSiN.pixellockscreenevolved.clock.ClockLooks
import my.github.MrxSiN.pixellockscreenevolved.clock.ClockStyle
import my.github.MrxSiN.pixellockscreenevolved.clock.ConfigurableClockFace
import my.github.MrxSiN.pixellockscreenevolved.clock.FaceSize
import my.github.MrxSiN.pixellockscreenevolved.clock.FramedClockFace
import my.github.MrxSiN.pixellockscreenevolved.clock.ResizableClockFace
import my.github.MrxSiN.pixellockscreenevolved.clock.TypefaceClockFace

/**
 * The large face of one of this module's clocks, drawn by its own style in
 * Wallpaper & style's process, with the width, size, frame, options, rotation
 * and font a clock setting gives it, for a preview of the picker's own outside
 * its clock carousel: the face the setting in effect stores ([build], for
 * [PickerAodEditor]), or a style as the clock sheet shows it now, what was
 * chosen since the picker opened over what is stored ([asShown], for
 * [PickerPositionEditor]).
 */
internal object PickerStoredClockFace {

    /** A face, and whether it is the clock chosen; where one of the Pixel's is, this module's first style stands in. */
    class Built(val face: ClockFace, val isChosen: Boolean)

    fun build(context: Context, styles: List<ClockStyle>, state: PickerClockState): Built? {
        val id = state.storedClockId()
        val chosen = styles.firstOrNull { it.id == id }
        val style = chosen ?: styles.firstOrNull() ?: return null
        return Built(dressed(context, style) { key -> if (chosen != null) state.storedAxis(key) else null }, chosen != null)
    }

    /** [style]'s face as the clock sheet shows it now ([PickerClockState.shownAxis]). */
    fun asShown(context: Context, style: ClockStyle, state: PickerClockState): ClockFace =
        dressed(context, style) { key -> state.shownAxis(style.id, key) }

    /** [style]'s large face with what [axis] gives under each key; a key it gives nothing for is at its default. */
    private fun dressed(context: Context, style: ClockStyle, axis: (String) -> Float?): ClockFace {
        val face = style.createFace(context, FaceSize.LARGE)
        (face as? AdjustableWidthClockFace)?.setWidth(ClockAxes.widthOf(axis(ClockAxes.WIDTH_KEY)))
        (face as? ResizableClockFace)?.setSize(ClockAxes.sizeOf(axis(ClockAxes.SIZE_KEY), style.sizeSteps))
        (face as? FramedClockFace)?.setFrame(
            ClockFrame.of(axis(ClockAxes.FRAME_SCALE_X_KEY), axis(ClockAxes.FRAME_SCALE_Y_KEY), axis(ClockAxes.FRAME_SHIFT_X_KEY)),
        )
        val lookSteps = HashMap<String, Int>()
        ClockLooks.allOptions(style).forEach { option ->
            val step = option.stepOf(axis(option.key))
            if (option.key in ClockLooks.keys) lookSteps[option.key] = step else (face as? ConfigurableClockFace)?.setOption(option.key, step)
        }
        val look = ClockLooks.look(lookSteps)
        if (look.rotation != 0f) {
            (face.timeView.parent as? ViewGroup)?.clipChildren = false
            face.timeView.rotation = look.rotation
        }
        if (look.uploadedFont) (face as? TypefaceClockFace)?.setUploadedTypeface(ClockFiles.typeface(context))
        return face
    }
}
