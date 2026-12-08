package my.github.MrxSiN.pixellockscreenevolved.host

import android.app.Dialog
import android.content.Context
import android.graphics.Color
import android.graphics.Rect
import android.graphics.drawable.ColorDrawable
import android.view.Gravity
import android.view.View
import android.view.ViewGroup
import android.view.WindowInsetsController
import android.view.WindowManager
import android.widget.FrameLayout
import android.widget.HorizontalScrollView
import android.widget.LinearLayout
import android.widget.TextView

import kotlin.math.roundToInt

import my.github.MrxSiN.pixellockscreenevolved.clock.ClockFrame
import my.github.MrxSiN.pixellockscreenevolved.clock.ClockLooks
import my.github.MrxSiN.pixellockscreenevolved.clock.ClockOption
import my.github.MrxSiN.pixellockscreenevolved.clock.ClockStyle
import my.github.MrxSiN.pixellockscreenevolved.clock.ClockTurn
import my.github.MrxSiN.pixellockscreenevolved.core.Logger

/**
 * The clock sheet's Position tab, opened full screen ([PickerPositionTab]): a
 * large preview of the lock screen ([LockScreenPreview]) with [style]'s clock
 * on it as the sheet shows it now, with Cancel and Save along its top, laid out
 * as the Always-on display editor is ([EditorChrome], [PickerAodEditor]).
 *
 * The panel at its foot shows one setting at a time, chosen from a strip of
 * them that scrolls sideways, and the setting chosen says what a finger does on
 * the preview: Move (down the lock screen, and across for a face framed by
 * hand), Rotate, Stretch, Adaptive, then the style's options about what stands
 * around the clock ([ClockOption.Tab.POSITION]). A setting the style cannot
 * take is not offered.
 *
 * Save hands what was chosen to the clock sheet ([PickerClockState]), which
 * previews it on the picker's clock and keeps it until Apply, as the sheet's
 * own sliders do; Cancel drops it.
 */
internal class PickerPositionEditor(
    context: Context,
    private val style: ClockStyle,
    private val state: PickerClockState,
    private val logger: Logger,
) {

    private val dialog = Dialog(context, android.R.style.Theme_DeviceDefault_NoActionBar)
    private val ui: Context = dialog.context
    private val chrome = EditorChrome(ui)

    private val options = ClockLooks.allOptions(style)
    private val rotation: ClockOption? = options.firstOrNull { it.key == ClockLooks.ROTATION_KEY }
    private val aroundOptions = options.filter { it.tab == ClockOption.Tab.POSITION }

    /** Each option's step as the sheet shows it, and as this editor has it now. */
    private val startSteps = aroundOptions.associate { it.key to stepOf(it) }
    private val steps = startSteps.toMutableMap()

    private lateinit var preview: LockScreenPreview
    private lateinit var startPosition: ClockPosition
    private lateinit var startFrame: ClockFrame
    private var startDegrees = 0

    private lateinit var settings: List<Setting>
    private lateinit var setting: Setting
    private val chips = LinkedHashMap<Setting, TextView>()
    private val control = FrameLayout(ui)
    private val hint = chrome.hint()

    /** One entry of the strip: its chip's [title], what a finger does on the preview while it is shown, and its control. */
    private class Setting(val title: String, val gesture: LockScreenPreview.Gesture, val show: () -> Pair<View?, String>)

    fun show() {
        ClockLayoutReport.follow(ui.contentResolver)
        val face = PickerStoredClockFace.asShown(ui, style, state)
        val size = ui.getSystemService(WindowManager::class.java).maximumWindowMetrics.bounds
        preview = LockScreenPreview(
            ui, face, size.width(), size.height(),
            bandTop = LockScreenInsets.largeClockTop(ui).toFloat(),
            movable = style.isMovable,
            turnable = rotation != null,
        ) { lifted -> if (lifted) showSetting() }
        startPosition = ClockPosition.of(state.shownAxis(style.id, ClockAxes.POSITION_KEY), state.shownAxis(style.id, ClockAxes.POSITION_SHARE_KEY))
        startFrame = ClockFrame.of(
            state.shownAxis(style.id, ClockAxes.FRAME_SCALE_X_KEY),
            state.shownAxis(style.id, ClockAxes.FRAME_SCALE_Y_KEY),
            state.shownAxis(style.id, ClockAxes.FRAME_SHIFT_X_KEY),
        )
        startDegrees = rotation?.let { stepOf(it) - ClockLooks.MAX_ROTATION } ?: 0
        preview.position = startPosition
        preview.frame = startFrame
        preview.degrees = startDegrees
        settings = buildSettings()

        val top = chrome.topBar(TITLE, onCancel = dialog::dismiss, onSave = ::save)
        val panel = chrome.panel().apply {
            addView(strip())
            addView(control, LinearLayout.LayoutParams(EditorChrome.MATCH, EditorChrome.WRAP).apply { topMargin = chrome.dp(GAP_DP).toInt() })
            addView(hint, LinearLayout.LayoutParams(EditorChrome.MATCH, EditorChrome.WRAP).apply { topMargin = chrome.dp(GAP_DP).toInt() })
        }
        control.minimumHeight = chrome.dp(CONTROL_HEIGHT_DP).toInt()
        val page = chrome.page(top, preview, panel)
        // The screen is fitted between the bars as they are laid out.
        val fit = View.OnLayoutChangeListener { _, _, _, _, _, _, _, _, _ -> preview.setArea(top.bottom, panel.top) }
        top.addOnLayoutChangeListener(fit)
        panel.addOnLayoutChangeListener(fit)

        dialog.setContentView(page)
        dialog.window?.apply {
            setLayout(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT)
            setDecorFitsSystemWindows(false)
            setBackgroundDrawable(ColorDrawable(Color.BLACK))
            clearFlags(WindowManager.LayoutParams.FLAG_DIM_BEHIND)
            // Light icons on the black page, whatever the picker's own theme draws.
            insetsController?.setSystemBarsAppearance(
                0,
                WindowInsetsController.APPEARANCE_LIGHT_STATUS_BARS or WindowInsetsController.APPEARANCE_LIGHT_NAVIGATION_BARS,
            )
        }
        choose(settings.first())
        dialog.show()
        PhoneScreenPreview.readLockPhoto(preview, logger, preview::setPhoto)
    }

    /** Hands what changed to the clock sheet, which previews it and keeps it until Apply. */
    private fun save() {
        if (preview.position != startPosition) state.choosePosition(preview.position)
        if (preview.framed && preview.frame != startFrame) state.chooseFrame(preview.frame)
        rotation?.takeIf { preview.degrees != startDegrees }?.let { state.chooseOption(it, ClockTurn.stepOf(preview.degrees)) }
        aroundOptions.forEach { option ->
            val step = steps.getValue(option.key)
            if (step != startSteps[option.key]) state.chooseOption(option, step)
        }
        dialog.dismiss()
    }

    /** The step [option] stands at in the sheet. */
    private fun stepOf(option: ClockOption): Int = option.stepOf(state.shownAxis(style.id, option.key))

    private fun buildSettings(): List<Setting> = buildList {
        add(Setting(MOVE, LockScreenPreview.Gesture.MOVE, ::moveControl))
        if (rotation != null) add(Setting(ROTATE, LockScreenPreview.Gesture.TURN, ::rotateControl))
        if (preview.framed) add(Setting(STRETCH, LockScreenPreview.Gesture.STRETCH, ::stretchControl))
        if (style.isMovable) add(Setting(ADAPTIVE, LockScreenPreview.Gesture.MOVE, ::adaptiveControl))
        aroundOptions.forEach { option ->
            add(Setting(option.label, LockScreenPreview.Gesture.MOVE) {
                slider(option.values, steps.getValue(option.key)) { step ->
                    steps[option.key] = step
                    preview.setOption(option.key, step)
                    hint.text = option.describe(step)
                } to option.describe(steps.getValue(option.key))
            })
        }
    }

    private fun moveControl(): Pair<View?, String> {
        val position = preview.position
        return when {
            style.isMovable && !position.adaptive -> choices(
                ClockPosition.ANCHOR_NAMES.mapIndexed { index, name -> name to (position.share == ClockPosition.ANCHORS[index]) },
            ) { index -> preview.position = ClockPosition(ClockPosition.ANCHORS[index]) } to
                "${ClockPosition.nameOf(position.share)} · Drag the clock: it snaps to the top, the quarters and the bottom" +
                if (preview.framed) ", and to the middle across" else ""
            style.isMovable -> null to "Adaptive places this clock. Turn Adaptive off to drag it down" + if (preview.framed) "; it still moves across" else ""
            preview.framed -> null to "This style keeps to the top. Drag it across; it snaps to the middle"
            else -> null to "This style keeps its place at the top"
        }
    }

    private fun rotateControl(): Pair<View?, String> {
        val option = rotation ?: return null to ""
        val straighten = chrome.button(STRAIGHTEN) {
            preview.degrees = 0
            showSetting()
        }.also { chrome.enable(it, preview.degrees != 0) }
        return slider(option.values, ClockTurn.stepOf(preview.degrees), straighten) { step ->
            preview.degrees = step - ClockLooks.MAX_ROTATION
        } to "Drag round the clock, best by a corner, or turn it with two fingers. It snaps every ${ClockTurn.SNAP_EVERY.roundToInt()}°"
    }

    private fun stretchControl(): Pair<View?, String> {
        val frame = preview.frame
        val reset = chrome.button(RESET) {
            preview.frame = ClockFrame.NATURAL.copy(shiftX = preview.frame.shiftX)
            showSetting()
        }.also { chrome.enable(it, frame.scaleX != 1f || frame.scaleY != 1f) }
        val size = chrome.label("Width ${percent(frame.scaleX)} · Height ${percent(frame.scaleY)}")
        val row = LinearLayout(ui).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            addView(size, LinearLayout.LayoutParams(0, EditorChrome.WRAP, 1f))
            addView(reset)
        }
        return row to "Drag a corner to stretch the time. It snaps back to its own proportions"
    }

    private fun adaptiveControl(): Pair<View?, String> =
        choices(listOf(OFF to !preview.position.adaptive, ON to preview.position.adaptive)) { index ->
            preview.position = preview.position.copy(adaptive = index == 1)
        } to "On: the clock stands where it hides least of your wallpaper's subject"

    private fun percent(scale: Float): String = "${(scale * PERCENT).roundToInt()}%"

    /** The strip of settings, one chip each, scrolling sideways. */
    private fun strip(): View {
        val row = LinearLayout(ui).apply { orientation = LinearLayout.HORIZONTAL }
        settings.forEach { each ->
            val chip = chrome.button(each.title) { choose(each) }
            chips[each] = chip
            row.addView(chip)
        }
        return HorizontalScrollView(ui).apply {
            isHorizontalScrollBarEnabled = false
            addView(row)
        }
    }

    private fun choose(chosen: Setting) {
        setting = chosen
        preview.gesture = chosen.gesture
        chips.forEach { (each, chip) -> chrome.paint(chip, each === chosen) }
        chips[chosen]?.let { chip -> chip.post { chip.requestRectangleOnScreen(Rect(0, 0, chip.width, chip.height)) } }
        showSetting()
    }

    /** Shows the chosen setting's control, and what it says of it. */
    private fun showSetting() {
        control.removeAllViews()
        val (view, says) = setting.show()
        view?.let { control.addView(it, FrameLayout.LayoutParams(EditorChrome.MATCH, EditorChrome.WRAP, Gravity.CENTER_VERTICAL)) }
        hint.text = says
    }

    /** A row of [options], each a label and whether it is chosen, calling [onChoose] with the one tapped. */
    private fun choices(options: List<Pair<String, Boolean>>, onChoose: (Int) -> Unit): View {
        val row = LinearLayout(ui).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
        }
        options.forEachIndexed { index, (label, chosen) ->
            row.addView(chrome.button(label, filled = chosen) {
                onChoose(index)
                showSetting()
            })
        }
        return HorizontalScrollView(ui).apply {
            isHorizontalScrollBarEnabled = false
            addView(row)
        }
    }

    /** A slider over [labels] at [step], its label beside it, calling [onStep] as it moves. */
    private fun slider(labels: List<String>, step: Int, trailing: View? = null, onStep: (Int) -> Unit): View {
        val value = chrome.label(labels[step.coerceIn(0, labels.lastIndex)]).apply {
            minWidth = chrome.dp(VALUE_WIDTH_DP).toInt()
            gravity = Gravity.END
        }
        val bar = chrome.slider(labels.lastIndex, step) { moved ->
            value.text = labels[moved]
            onStep(moved)
        }
        return LinearLayout(ui).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            addView(bar, LinearLayout.LayoutParams(0, EditorChrome.WRAP, 1f))
            addView(value)
            trailing?.let(::addView)
        }
    }

    companion object {
        const val TITLE = "Position"

        private const val MOVE = "Move"
        private const val ROTATE = "Rotate"
        private const val STRETCH = "Stretch"
        private const val ADAPTIVE = "Adaptive"
        private const val STRAIGHTEN = "Straighten"
        private const val RESET = "Reset"
        private const val OFF = "Off"
        private const val ON = "On"

        private const val GAP_DP = 10f
        private const val CONTROL_HEIGHT_DP = 48f
        private const val VALUE_WIDTH_DP = 64f
        private const val PERCENT = 100f
    }
}
