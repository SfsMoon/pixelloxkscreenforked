package my.github.MrxSiN.pixellockscreenevolved.host

import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import android.widget.CompoundButton
import android.widget.LinearLayout
import android.widget.TextView

/**
 * The content of the clock sheet's Position tab ([PickerPositionTab]), its
 * rows built from the sheet's own Size tab switch row so they read as the
 * sheet's other controls:
 *
 * - "Adaptive position", for a clock that can be moved down the lock screen:
 *   on, the clock stands where it hides least of the wallpaper's subject; off,
 *   it stands where it is dragged in the preview ([PickerClockDrag]);
 * - "Rotate": on, a corner of the time turns it as it is dragged, rather than
 *   stretching it ([PickerClockState.rotateMode]);
 *
 * then the sliders of options about what stands around the clock
 * ([my.github.MrxSiN.pixellockscreenevolved.clock.ClockOption.Tab.POSITION]),
 * added with [add]. [PickerDragHint] says beside the preview what a finger
 * does there. The preview is the only place a position or an angle is chosen,
 * so no row repeats it.
 *
 * A choice previews on the clock at once and is kept until Apply, as the size
 * is ([PickerClockState]).
 */
internal class PickerPositionRows(
    sheet: View,
    private val state: PickerClockState,
    colors: PickerThemeColors.InFragment?,
) {

    private val adaptive = switchRow(sheet, ADAPTIVE_TITLE, ADAPTIVE_DESCRIPTION, colors, state.shownPosition().adaptive) { checked ->
        state.choosePosition(state.shownPosition().copy(adaptive = checked))
    }

    private val rotate = switchRow(sheet, ROTATE_TITLE, ROTATE_DESCRIPTION, colors, state.rotateMode) { checked ->
        state.rotateMode = checked
    }

    /** The tab's content, or null where the sheet's layouts are gone. */
    val view: LinearLayout? = if (adaptive == null || rotate == null) null else LinearLayout(sheet.context).apply {
        orientation = LinearLayout.VERTICAL
        layoutParams = ViewGroup.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT)
        addView(adaptive.first)
        addView(rotate.first)
    }

    /** Adds [row], an option's slider, under the switches. */
    fun add(row: View) {
        view?.addView(row)
    }

    /** Shows the rows for a clock that can be moved down the lock screen, or for one that cannot, where [movable] is false. */
    fun showFor(movable: Boolean) {
        adaptive?.first?.visibility = if (movable) View.VISIBLE else View.GONE
    }

    /**
     * The Size tab's own switch row, titled [title]: inflated afresh, its views
     * given ids of their own so nothing finds them for the picker's row, and its
     * constraints pointed at the new ids; [onChange] hears the switch.
     */
    private fun switchRow(
        sheet: View,
        title: String,
        description: String,
        colors: PickerThemeColors.InFragment?,
        checked: Boolean,
        onChange: (Boolean) -> Unit,
    ): Pair<ViewGroup, CompoundButton>? {
        val context = sheet.context
        val row = runCatching {
            LayoutInflater.from(context).inflate(PickerRows.resource(context, "layout", SIZE_CONTENT), null, false) as ViewGroup
        }.getOrNull() ?: return null
        val titleView = row.findViewById<TextView>(PickerRows.resource(context, "id", TITLE_ID)) ?: return null
        val descriptionView = row.findViewById<TextView>(PickerRows.resource(context, "id", DESCRIPTION_ID)) ?: return null
        val toggle = row.findViewById<View>(PickerRows.resource(context, "id", SWITCH_ID)) as? CompoundButton ?: return null
        titleView.text = title
        descriptionView.text = description
        toggle.contentDescription = title

        val renamed = listOf(titleView, descriptionView, toggle).associate { view -> view.id to View.generateViewId().also { view.id = it } }
        for (child in listOf(titleView, descriptionView, toggle)) {
            val params = child.layoutParams
            for (field in params.javaClass.fields) {
                if (field.type != Int::class.javaPrimitiveType || !field.name.contains("To")) continue
                renamed[field.getInt(params)]?.let { field.setInt(params, it) }
            }
            runCatching { params.javaClass.getMethod("validate").invoke(params) }
        }
        row.layoutParams = LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT)

        toggle.isChecked = checked
        val recolour = colors?.let { runCatching { it.follow(toggle) }.getOrNull() }
        toggle.setOnCheckedChangeListener { _, now ->
            recolour?.invoke(now)
            onChange(now)
        }
        row.setOnClickListener { toggle.toggle() }
        return row to toggle
    }

    private companion object {
        const val SIZE_CONTENT = "floating_sheet_clock_size_content"
        const val TITLE_ID = "clock_style_clock_size_title"
        const val DESCRIPTION_ID = "clock_style_clock_size_description"
        const val SWITCH_ID = "clock_style_clock_size_switch"

        const val ADAPTIVE_TITLE = "Adaptive position"
        const val ADAPTIVE_DESCRIPTION = "Keep the clock clear of your wallpaper's subject"
        const val ROTATE_TITLE = "Rotate"
        const val ROTATE_DESCRIPTION = "Drag a corner of the clock to turn it"
    }
}
