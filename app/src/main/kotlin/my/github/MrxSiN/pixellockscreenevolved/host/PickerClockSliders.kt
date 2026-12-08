package my.github.MrxSiN.pixellockscreenevolved.host

import android.content.Context
import android.util.TypedValue
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import android.widget.CompoundButton
import android.widget.LinearLayout
import android.widget.TextView
import android.widget.Toast

import kotlin.math.roundToInt

import my.github.MrxSiN.pixellockscreenevolved.clock.ClockLooks
import my.github.MrxSiN.pixellockscreenevolved.clock.ClockOption
import my.github.MrxSiN.pixellockscreenevolved.clock.ClockStyle
import my.github.MrxSiN.pixellockscreenevolved.core.Logger
import my.github.MrxSiN.pixellockscreenevolved.hook.Hooks
import my.github.MrxSiN.pixellockscreenevolved.hook.HostPatch

/**
 * The controls Wallpaper & style shows for this module's clocks.
 *
 * Style tab: the picker's own "Clock face width" preset slider steps through a
 * clock's width presets ([ClockPluginApi.pickerConfig]), as it does for Google's.
 *
 * Size tab: the picker has a switch there and no slider, so a "Clock size" row
 * is added, built from the picker's own slider layout so it looks like the one
 * in the Style tab and copying that slider's colours as the wallpaper changes
 * them. The tabs this module adds ([PickerPositionTab]) ride in the same slot:
 * Position shows its Adaptive and Rotate switches ([PickerPositionRows]) and
 * the options about what stands around the clock, and says beside the
 * preview what a finger does there ([PickerDragHint]); Digits, Glass,
 * Notifications, Fingerprint and Effects show the sliders of their options
 * ([ClockOption.Tab]). An option chosen by hand on the preview has no slider
 * ([ClockOption.Tab.PREVIEW]). Each previews at once; Apply
 * stores them through [PickerClockSettings]. [PickerSizeTab] lays the slot out
 * for the clock previewed and the tab open.
 */
internal class PickerClockSliders(
    private val hooks: Hooks,
    styles: List<ClockStyle>,
    private val state: PickerClockState,
    /** The Position tab, or null where the feature is held off or the picker lacks what it needs. */
    private val positionTab: PickerPositionTab?,
    private val logger: Logger,
) : HostPatch {

    private val styles = styles.associateBy { it.id }

    /** Every option any style offers, once per key, with the tab it is shown in: styles sharing a key share its slider. */
    private val optionTabs: Map<String, ClockOption.Tab> = styles.flatMap(ClockLooks::allOptions).distinctBy { it.key }.associate { it.key to it.tab }

    override fun install(classLoader: ClassLoader) {
        val sliders = try {
            PickerSliderApi(classLoader)
        } catch (error: ReflectiveOperationException) {
            logger.warn("Picker clock sheet not found; the size slider is unavailable", error)
            return
        }
        val edits = runCatching { PickerClockEditApi(classLoader) }
            .onFailure { logger.warn("Picker clock choice not found; the Size tab follows the stored clock", it) }
            .getOrNull()
        val colors = runCatching { PickerThemeColors(classLoader) }.getOrNull()

        hooks.after(sliders.bindSheet) { binding, _ ->
            val sheetBinding = requireNotNull(binding)
            val sheet = sliders.sheetView(sheetBinding) ?: return@after
            val clockPicker = sliders.sheetOptions(sheetBinding)?.let { options -> edits?.clockPickerViewModel(options) }
            val previewed = {
                val chosen = runCatching { clockPicker?.let { edits?.chosenClockId(it) } }.getOrNull()
                styles[chosen ?: state.storedClockId()]
            }
            positionTab?.bind(sheetBinding, sheet)
            addRows(sliders, sheet, previewed, colors?.let { sliders.sheetColors(sheetBinding, it) })
        }
        positionTab?.install(hooks)
    }

    private fun addRows(sliders: PickerSliderApi, sheet: View, previewed: () -> ClockStyle?, colors: PickerThemeColors.InFragment?) {
        val context = sheet.context
        val sizeContent = sheet.findViewById<ViewGroup>(id(sheet, "clock_floating_sheet_size_content")) ?: return
        // The call that binds the sheet is a coroutine, and resumes more than once.
        if (sizeContent.findViewWithTag<View>(SIZE_LABEL) != null) return
        val presetSlider = sheet.findViewById<View>(id(sheet, "clock_axis_preset_slider")) ?: return
        val largeSwitch = sizeContent.findViewById<View>(id(sheet, "clock_style_clock_size_switch")) as? CompoundButton

        val size = sliderRow(sheet, SIZE_LABEL) ?: return
        state.reset()
        sliders.onValueChange(size.slider) { value, fromUser -> if (fromUser) state.chooseSizeStep(value) }
        followColours(sliders, presetSlider, size.slider)

        val positionRows = positionTab?.let { PickerPositionRows(sheet, state, colors) }?.takeIf { it.view != null }
        val position = positionRows?.view
        if (position != null) PickerDragHint(sheet, state, colors)
        val rows = LinearLayout(context).apply {
            orientation = LinearLayout.VERTICAL
            tag = SIZE_LABEL
            addView(size.row)
        }
        // Options outside the size have tabs of their own where this module can add tabs; elsewhere they join the size's,
        // and an option chosen by hand on the preview gets a slider there after all.
        val tabs = position != null
        val tabRows = if (!tabs) {
            emptyMap()
        } else {
            optionTabs.values.mapNotNull(PickerClockState.SheetTab::of).filter { it != PickerClockState.SheetTab.POSITION }.distinct()
                .associateWith { LinearLayout(context).apply { orientation = LinearLayout.VERTICAL } }
        }
        val options = optionTabs.mapNotNull { (key, tab) ->
            if (tabs && tab == ClockOption.Tab.PREVIEW) return@mapNotNull null
            optionRow(sliders, sheet, key, presetSlider)?.also {
                val sheetTab = if (tabs) PickerClockState.SheetTab.of(tab) else null
                when (sheetTab) {
                    null -> rows.addView(it.row.row)
                    PickerClockState.SheetTab.POSITION -> positionRows?.add(it.row.row)
                    else -> tabRows[sheetTab]?.addView(it.row.row)
                }
            }
        }
        // Where an uploaded file is chosen, a link to where it is uploaded.
        tabRows[PickerClockState.SheetTab.DIGITS]?.addView(uploadRow(context))
        tabRows[PickerClockState.SheetTab.EFFECTS]?.addView(uploadRow(context))
        var steps = 0
        var optionsShownFor: ClockStyle? = null
        val onStyle = { style: ClockStyle? ->
            // Every clock of this module can be turned; only one that can be moved is offered Adaptive position.
            positionTab?.isAvailable = style != null
            state.previewedMovable = style?.isMovable == true
            positionRows?.showFor(style?.isMovable == true)
            tabRows.keys.forEach { tab ->
                positionTab?.setAvailable(tab, style?.let(ClockLooks::allOptions)?.any { PickerClockState.SheetTab.of(it.tab) == tab } == true)
            }
            if (style !== optionsShownFor) {
                optionsShownFor = style
                options.forEach { it.showFor(style) }
            }
            // Each style has its own number of sizes; the slider is given them as its clock is previewed.
            val count = style?.sizeSteps ?: ClockStyle.DEFAULT_SIZE_STEPS
            if (count != steps) {
                steps = count
                val last = (count - 1).toFloat()
                sliders.configure(size.slider, 0f, last, 1f, (state.chosenSizeStep ?: storedSizeStep()).coerceAtMost(last))
            }
        }
        PickerSizeTab(sizeContent, rows, position, tabRows, largeSwitch, sliders, previewed, state, onStyle, logger)
    }

    /** A link under the Effects tab's sliders to the module's screen where a font or shader is uploaded ([ClockFiles]). */
    private fun uploadRow(context: Context): View = TextView(context).apply {
        text = UPLOAD_LABEL
        setTextSize(TypedValue.COMPLEX_UNIT_SP, UPLOAD_TEXT_SP)
        val pad = PickerRows.dp(context, UPLOAD_PADDING_DP)
        setPadding(pad, pad, pad, pad)
        TypedValue().takeIf { context.theme.resolveAttribute(android.R.attr.colorAccent, it, true) }?.let { setTextColor(it.data) }
        isClickable = true
        isFocusable = true
        setOnClickListener {
            if (!ClockFiles.openUploads(context)) Toast.makeText(context, UPLOAD_FALLBACK, Toast.LENGTH_LONG).show()
        }
    }

    /** A slider row for the option stored under [key], for whichever style is previewed. */
    private fun optionRow(sliders: PickerSliderApi, sheet: View, key: String, presetSlider: View): OptionRow? {
        val row = sliderRow(sheet, key) ?: return null
        followColours(sliders, presetSlider, row.slider)
        return OptionRow(sliders, row, key).also { option ->
            sliders.onValueChange(row.slider) { value, fromUser -> option.onValue(value.roundToInt(), fromUser) }
            // A step chosen elsewhere, as the time is turned with two fingers in the preview, moves the slider too.
            state.onAxesChosen { option.followChoice() }
        }
    }

    /** One option's row: hidden for a style without the option, and labelled with the step it is on. */
    private inner class OptionRow(private val sliders: PickerSliderApi, val row: SliderRow, private val key: String) {

        private var option: ClockOption? = null

        /** The step the slider stands at. */
        private var shownStep = -1

        fun showFor(style: ClockStyle?) {
            val shown = style?.let(ClockLooks::allOptions)?.firstOrNull { it.key == key }
            option = shown
            row.row.visibility = if (shown == null) View.GONE else View.VISIBLE
            if (shown == null) return
            val stored = state.storedAxis(key)?.takeIf { state.storedClockId() == style.id }
            val step = state.chosenOptionStep(key) ?: shown.stepOf(stored)
            sliders.configure(row.slider, 0f, shown.lastStep.toFloat(), 1f, step.toFloat())
            label(shown, step)
        }

        /** Moves the slider to the step chosen for its option, where that is not where it stands. */
        fun followChoice() {
            val shown = option ?: return
            val step = state.chosenOptionStep(key) ?: return
            if (step == shownStep) return
            sliders.configure(row.slider, 0f, shown.lastStep.toFloat(), 1f, step.toFloat())
            label(shown, step)
        }

        fun onValue(step: Int, fromUser: Boolean) {
            val shown = option ?: return
            label(shown, step)
            if (fromUser) state.chooseOption(shown, step)
        }

        private fun label(option: ClockOption, step: Int) {
            shownStep = step
            row.label.text = option.describe(step)
            row.label.contentDescription = row.label.text
            row.slider.contentDescription = option.label
        }
    }

    /** The size the setting in effect stores, when it is one of this module's clocks. */
    private fun storedSizeStep(): Float =
        state.storedAxis(ClockAxes.SIZE_KEY)?.takeIf { state.storedClockId() in styles } ?: 0f

    /** One of the Style tab's slider rows: its label and its stepped `Slider`. */
    class SliderRow(val row: ViewGroup, val label: TextView, val slider: View)

    companion object {
        private const val SIZE_LABEL = "Clock size"
        private const val UPLOAD_LABEL = "Upload a font or shader…"
        private const val UPLOAD_FALLBACK = "Open Clock files from the app list to upload a font or shader."
        private const val UPLOAD_TEXT_SP = 16f
        private const val UPLOAD_PADDING_DP = 16f

        /**
         * A copy of the Style tab's "Clock face width" row, labelled [label],
         * inflated afresh and given ids of its own, not yet added anywhere.
         */
        fun sliderRow(sheet: View, label: String): SliderRow? {
            val context = sheet.context
            val styleContent = runCatching {
                LayoutInflater.from(context).inflate(PickerRows.resource(context, "layout", "floating_sheet_clock_style_content"), null, false)
            }.getOrNull() ?: return null
            val row = styleContent.findViewById<ViewGroup>(id(sheet, "clock_face_width_container")) ?: return null
            val labelView = row.findViewById<TextView>(id(sheet, "clock_face_width_label")) ?: return null
            val slider = row.findViewById<View>(id(sheet, "clock_axis_preset_slider")) ?: return null
            (row.parent as ViewGroup).removeView(row)
            // The Style tab spaces the row from the clock list above it; alone, it starts at the sheet's padding, as the Large row does.
            (row.layoutParams as? ViewGroup.MarginLayoutParams)?.topMargin = 0
            listOf(row, labelView, slider).forEach { it.id = View.generateViewId() }
            labelView.text = label
            labelView.contentDescription = label
            slider.contentDescription = label
            return SliderRow(row, labelView, slider)
        }

        /** Keeps [slider] in [source]'s colours, which the picker changes with the wallpaper, before each of its draws. */
        fun followColours(sliders: PickerSliderApi, source: View, slider: View) {
            slider.viewTreeObserver.addOnPreDrawListener {
                runCatching { sliders.copyColours(source, slider) }
                true
            }
        }

        private fun id(view: View, name: String): Int =
            view.resources.getIdentifier(name, "id", view.context.packageName)
    }
}
