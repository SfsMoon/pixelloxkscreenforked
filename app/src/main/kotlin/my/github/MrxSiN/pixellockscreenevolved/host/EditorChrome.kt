package my.github.MrxSiN.pixellockscreenevolved.host

import android.content.Context
import android.content.res.ColorStateList
import android.graphics.Color
import android.graphics.drawable.GradientDrawable
import android.util.TypedValue
import android.view.Gravity
import android.view.View
import android.view.ViewGroup
import android.view.WindowInsets
import android.widget.FrameLayout
import android.widget.LinearLayout
import android.widget.SeekBar
import android.widget.TextView

/**
 * What this module's full-screen editors are made of, so they look alike: a
 * black page with Cancel, a title and Save along its top, and a rounded panel
 * of controls at its foot, with pill-shaped buttons whose chosen one is filled
 * in the wallpaper's accent ([DepthMaskEditor], [PickerAodEditor]).
 */
internal class EditorChrome(private val context: Context) {

    private val density = context.resources.displayMetrics.density
    /** The wallpaper's accent, as a chosen button is filled. */
    val accent: Int = context.getColor(android.R.color.system_accent1_200)

    fun dp(value: Float): Float = value * density

    /** The editor's page, black, with [content] filling it under [top] and over [bottom], clear of the system bars. */
    fun page(top: View, content: View, bottom: View, onInsets: (top: Int, bottom: Int) -> Unit = { _, _ -> }): FrameLayout =
        FrameLayout(context).apply {
            setBackgroundColor(Color.BLACK)
            addView(content, FrameLayout.LayoutParams(MATCH, MATCH))
            addView(top, FrameLayout.LayoutParams(MATCH, WRAP, Gravity.TOP))
            val side = dp(PANEL_MARGIN_DP).toInt()
            addView(bottom, FrameLayout.LayoutParams(MATCH, WRAP, Gravity.BOTTOM).apply { setMargins(side, 0, side, side) })
            // Clear of the status and navigation bars, which the editor draws under.
            setOnApplyWindowInsetsListener { _, insets ->
                val bars = insets.getInsets(WindowInsets.Type.systemBars() or WindowInsets.Type.displayCutout())
                val pad = dp(PANEL_MARGIN_DP).toInt()
                top.setPadding(pad, bars.top + pad, pad, pad)
                (bottom.layoutParams as ViewGroup.MarginLayoutParams).bottomMargin = bars.bottom + pad
                bottom.requestLayout()
                onInsets(bars.top, bars.bottom)
                insets
            }
        }

    /** Cancel, [title] and Save, in a row. */
    fun topBar(title: String, onCancel: () -> Unit, onSave: () -> Unit): LinearLayout = LinearLayout(context).apply {
        orientation = LinearLayout.HORIZONTAL
        gravity = Gravity.CENTER_VERTICAL
        addView(button("Cancel", onClick = onCancel))
        addView(View(context), LinearLayout.LayoutParams(0, 1, 1f))
        addView(TextView(context).apply {
            text = title
            setTextColor(Color.WHITE)
            setTextSize(TypedValue.COMPLEX_UNIT_SP, TITLE_SP)
        })
        addView(View(context), LinearLayout.LayoutParams(0, 1, 1f))
        addView(button("Save", filled = true, onClick = onSave))
    }

    /** The rounded panel the controls stand in, one under the other. */
    fun panel(): LinearLayout = LinearLayout(context).apply {
        orientation = LinearLayout.VERTICAL
        background = GradientDrawable().apply {
            setColor(PANEL)
            cornerRadius = dp(PANEL_RADIUS_DP)
        }
        val pad = dp(PANEL_PADDING_DP).toInt()
        setPadding(pad, pad, pad, pad)
    }

    /** A pill-shaped button, filled where [filled]. */
    fun button(label: String, filled: Boolean = false, onClick: () -> Unit): TextView = TextView(context).apply {
        text = label
        setTextSize(TypedValue.COMPLEX_UNIT_SP, BUTTON_SP)
        gravity = Gravity.CENTER
        isSingleLine = true
        val horizontal = dp(18f).toInt()
        val vertical = dp(10f).toInt()
        setPadding(horizontal, vertical, horizontal, vertical)
        layoutParams = LinearLayout.LayoutParams(WRAP, WRAP).apply { setMargins(dp(4f).toInt(), 0, dp(4f).toInt(), 0) }
        paint(this, filled)
        setOnClickListener { onClick() }
    }

    /** Fills [button] in the accent where [selected], and leaves it a faint pill where not. */
    fun paint(button: TextView, selected: Boolean) {
        button.background = GradientDrawable().apply {
            setColor(if (selected) accent else BUTTON)
            cornerRadius = dp(BUTTON_RADIUS_DP)
        }
        button.setTextColor(if (selected) Color.BLACK else Color.WHITE)
    }

    /** Greys [view] out, and keeps it from being used, where not [enabled]. */
    fun enable(view: View, enabled: Boolean) {
        view.isEnabled = enabled
        view.alpha = if (enabled) 1f else DISABLED
    }

    /** A line of small grey text, centred. */
    fun hint(value: String = ""): TextView = TextView(context).apply {
        text = value
        setTextColor(HINT)
        gravity = Gravity.CENTER
        setTextSize(TypedValue.COMPLEX_UNIT_SP, HINT_SP)
    }

    /** White text, for a control's label. */
    fun label(value: String = ""): TextView = TextView(context).apply {
        text = value
        setTextColor(Color.WHITE)
    }

    /** A slider in the accent, from 0 to [max] at [progress], calling [onChange] as a finger moves it. */
    fun slider(max: Int, progress: Int, onChange: (Int) -> Unit): SeekBar = SeekBar(context).apply {
        this.max = max
        this.progress = progress
        val tint = ColorStateList.valueOf(accent)
        progressTintList = tint
        thumbTintList = tint
        setOnSeekBarChangeListener(object : SeekBar.OnSeekBarChangeListener {
            override fun onProgressChanged(bar: SeekBar, value: Int, fromUser: Boolean) {
                if (fromUser) onChange(value)
            }

            override fun onStartTrackingTouch(bar: SeekBar) = Unit

            override fun onStopTrackingTouch(bar: SeekBar) = Unit
        })
    }

    companion object {
        const val MATCH = ViewGroup.LayoutParams.MATCH_PARENT
        const val WRAP = ViewGroup.LayoutParams.WRAP_CONTENT

        const val DISABLED = 0.4f
        const val PANEL = 0xE6202124.toInt()
        const val BUTTON = 0x33FFFFFF
        const val HINT = 0x99FFFFFF.toInt()

        private const val TITLE_SP = 18f
        private const val BUTTON_SP = 15f
        private const val HINT_SP = 12f
        private const val PANEL_MARGIN_DP = 12f
        private const val PANEL_RADIUS_DP = 28f
        private const val PANEL_PADDING_DP = 16f
        private const val BUTTON_RADIUS_DP = 20f
    }
}
