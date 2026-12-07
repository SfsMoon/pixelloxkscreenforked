package my.github.MrxSiN.pixellockscreenevolved.host

import android.app.Dialog
import android.app.WallpaperManager
import android.content.ContentResolver
import android.content.Context
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Rect
import android.graphics.drawable.BitmapDrawable
import android.graphics.drawable.ColorDrawable
import android.graphics.drawable.Drawable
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

import my.github.MrxSiN.pixellockscreenevolved.clock.AodDigits
import my.github.MrxSiN.pixellockscreenevolved.clock.AodLook
import my.github.MrxSiN.pixellockscreenevolved.clock.AodSpot
import my.github.MrxSiN.pixellockscreenevolved.clock.ClockStyle
import my.github.MrxSiN.pixellockscreenevolved.core.Logger
import my.github.MrxSiN.pixellockscreenevolved.motion.ExpressiveSpring

/**
 * Wallpaper & style's Always-on display editor, opened from the Lock screen
 * list: a preview of the always-on display ([AodPreview]) over the whole
 * screen, with Cancel and Save along its top, as Refine subject is laid out
 * ([EditorChrome]).
 *
 * The panel at its foot shows one setting at a time, chosen from a strip of
 * them that scrolls sideways: the wallpaper and its appearance, the digits,
 * brightness, size and place of the clock, and how it wakes. The clock is
 * placed by dragging it on the preview. Nothing is stored until Save, which
 * writes the clock's look ([AodLookSetting]) and the wallpaper's
 * ([AodWallpaperSetting], [AodAppearanceSetting]); SystemUI follows at once.
 *
 * [unavailable] says why SystemUI cannot take the wallpaper now, or is null
 * where it can; the clock's settings stay open either way.
 */
internal class PickerAodEditor(
    context: Context,
    private val styles: List<ClockStyle>,
    private val state: PickerClockState,
    private val unavailable: String?,
    private val logger: Logger,
    private val onClosed: () -> Unit,
) {

    private val dialog = Dialog(context, android.R.style.Theme_DeviceDefault_NoActionBar)
    private val ui: Context = dialog.context
    private val chrome = EditorChrome(ui)
    private val resolver: ContentResolver = context.contentResolver

    private var look = AodLookSetting.get(resolver)
    private var wallpaper: AodWallpaperStyle? = AodWallpaperStyle.chosen(resolver)
    private var setting = Setting.POSITION

    private lateinit var preview: AodPreview

    /** A note shown under every setting's own hint, where the preview's clock is not the one chosen. */
    private var hintNote: String? = null
    private var pictureLoaded = false
    private val chips = LinkedHashMap<Setting, TextView>()
    private val control = FrameLayout(ui)
    private val hint = chrome.hint()

    /** The settings the strip offers, one shown at a time. */
    private enum class Setting(val title: String) {
        POSITION("Position"),
        WALLPAPER("Wallpaper"),
        DIGITS("Digits"),
        BRIGHTNESS("Brightness"),
        SIZE("Size"),
        WAKING("Waking"),
        STIFFNESS("Stiffness"),
        BOUNCE("Bounce"),
    }

    fun show() {
        ClockLayoutReport.follow(resolver)
        val built = PickerStoredClockFace.build(ui, styles, state) ?: return
        val size = ui.getSystemService(WindowManager::class.java).maximumWindowMetrics.bounds
        preview = AodPreview(ui, built.face, size.width(), size.height()) { spot ->
            val before = positionChoice()
            look = look.copy(spot = spot)
            showLook()
            if (setting == Setting.POSITION && positionChoice() != before) showSetting()
        }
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
        if (!built.isChosen) hintNote = NOT_CHOSEN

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
        dialog.setOnDismissListener { onClosed() }
        showLook()
        choose(setting)
        dialog.show()
        if (wallpaper != null) loadPicture()
    }

    private fun save() {
        AodLookSetting.put(resolver, look)
        val chosen = wallpaper
        AodWallpaperSetting.set(resolver, chosen != null)
        if (chosen != null) AodAppearanceSetting.put(resolver, chosen)
        dialog.dismiss()
    }

    /** The strip of settings, one chip each, scrolling sideways. */
    private fun strip(): View {
        val row = LinearLayout(ui).apply { orientation = LinearLayout.HORIZONTAL }
        Setting.entries.forEach { each ->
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
        chips.forEach { (each, chip) -> chrome.paint(chip, each == chosen) }
        chips[chosen]?.let { chip -> chip.post { chip.requestRectangleOnScreen(Rect(0, 0, chip.width, chip.height)) } }
        showSetting()
    }

    /** Shows the chosen setting's one control, and what it says of it. */
    private fun showSetting() {
        control.removeAllViews()
        val (view, says) = when (setting) {
            Setting.POSITION -> choices(
                listOf("System" to (positionChoice() == 0), "Centre" to (positionChoice() == 1)),
            ) { index ->
                look = look.copy(spot = if (index == 0) null else CENTRE)
            } to "Drag the clock on the preview. It snaps to the middle and to the system's place, and stays above the fingerprint line."
            Setting.WALLPAPER -> choices(
                listOf("Off" to (wallpaper == null)) + AodWallpaperStyle.entries.map { it.title to (wallpaper == it) },
                enabled = unavailable == null,
            ) { index ->
                wallpaper = if (index == 0) null else AodWallpaperStyle.entries[index - 1]
                if (wallpaper != null) loadPicture()
            } to (unavailable ?: wallpaper?.description ?: "No wallpaper on the always-on display")
            Setting.DIGITS -> choices(AodDigits.entries.map { it.label to (look.digits == it) }) { index ->
                look = look.copy(digits = AodDigits.entries[index])
            } to "Outline is drawn by styles that can outline their digits"
            Setting.BRIGHTNESS -> slider(AodLook.BRIGHTNESS_PERCENT.map { "$it%" }, look.brightnessStep) { step ->
                look = look.copy(brightnessStep = step)
            } to "How bright the clock is while the screen is off"
            Setting.SIZE -> slider(AodLook.SIZE_PERCENT.map { "$it%" }, look.sizeStep) { step ->
                look = look.copy(sizeStep = step)
            } to "Against the clock's size on the lock screen"
            Setting.WAKING -> choices(
                listOf("System" to !look.springs, "Spring" to look.springs),
                trailing = tryButton(),
            ) { index ->
                look = look.copy(springs = index == 1)
            } to "Spring: the digits fill and the clock springs to its place as the screen wakes"
            Setting.STIFFNESS -> slider(AodLook.STIFFNESS.map { it.roundToInt().toString() }, look.stiffnessStep, look.springs, tryButton()) { step ->
                look = look.copy(stiffnessStep = step)
            } to springHint("How quickly it springs")
            Setting.BOUNCE -> slider(AodLook.DAMPING.indices.map { "${AodLook.bouncePercent(it)}%" }, look.bounceStep, look.springs, tryButton()) { step ->
                look = look.copy(bounceStep = step)
            } to springHint("How far it overshoots its place and back")
        }
        control.addView(view, FrameLayout.LayoutParams(EditorChrome.MATCH, EditorChrome.WRAP, Gravity.CENTER_VERTICAL))
        hint.text = listOfNotNull(says, hintNote).joinToString("\n")
    }

    /** Which of the Position setting's choices the clock's place is: 0 SystemUI's, 1 the middle, or -1 one dragged to. */
    private fun positionChoice(): Int = when (look.spot) {
        null -> 0
        CENTRE -> 1
        else -> -1
    }

    private fun springHint(what: String): String = if (look.springs) "$what · Try plays it" else "Choose Spring under Waking first"

    /** A row of [options], each a label and whether it is chosen, calling [onChoose] with the one tapped. */
    private fun choices(options: List<Pair<String, Boolean>>, enabled: Boolean = true, trailing: View? = null, onChoose: (Int) -> Unit): View {
        val row = LinearLayout(ui).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
        }
        options.forEachIndexed { index, (label, chosen) ->
            row.addView(chrome.button(label, filled = chosen) {
                onChoose(index)
                showLook()
                showSetting()
            }.also { chrome.enable(it, enabled) })
        }
        trailing?.let(row::addView)
        return HorizontalScrollView(ui).apply {
            isHorizontalScrollBarEnabled = false
            addView(row)
        }
    }

    /** A slider over [labels] at [step], its label beside it, calling [onStep] as it moves. */
    private fun slider(labels: List<String>, step: Int, enabled: Boolean = true, trailing: View? = null, onStep: (Int) -> Unit): View {
        val value = chrome.label(labels[step.coerceIn(0, labels.lastIndex)]).apply {
            minWidth = chrome.dp(VALUE_WIDTH_DP).toInt()
            gravity = Gravity.END
        }
        val bar = chrome.slider(labels.lastIndex, step) { moved ->
            value.text = labels[moved]
            onStep(moved)
            showLook()
        }
        chrome.enable(bar, enabled)
        return LinearLayout(ui).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            addView(bar, LinearLayout.LayoutParams(0, EditorChrome.WRAP, 1f))
            addView(value)
            trailing?.let(::addView)
        }
    }

    /** Plays the wake on the preview with the spring chosen; greyed out without one. */
    private fun tryButton(): View = chrome.button("Try") {
        look.wakeSpring?.let { preview.playWake(ExpressiveSpring(dampingRatio = it.dampingRatio, stiffness = it.stiffness)) }
    }.also { chrome.enable(it, look.springs) }

    private fun showLook() = preview.show(look, wallpaper)

    /** Reads the lock screen's photo off the main thread, for the preview's wallpaper. */
    private fun loadPicture() {
        if (pictureLoaded) return
        pictureLoaded = true
        val manager = WallpaperManager.getInstance(ui)
        Thread {
            val photo = runCatching {
                (manager.getDrawable(WallpaperManager.FLAG_LOCK) ?: manager.getDrawable(WallpaperManager.FLAG_SYSTEM))?.let(::bitmapOf)
            }.onFailure { logger.warn("The lock screen photo could not be read for the always-on preview", it) }.getOrNull()
            preview.post { preview.setPicture(photo) }
        }.start()
    }

    companion object {
        const val TITLE = "Always-on display"

        private const val GAP_DP = 10f
        private const val CONTROL_HEIGHT_DP = 48f
        private const val VALUE_WIDTH_DP = 52f
        private const val NOT_CHOSEN = "Shown with this module's first clock: these settings change this module's clocks only."

        private val CENTRE = AodSpot(0.5f, 0.5f)

        /** What the Lock screen list says of the always-on display: "Wallpaper · Dots", or that it shows none. */
        fun summary(resolver: ContentResolver): String =
            AodWallpaperStyle.chosen(resolver)?.let { "Wallpaper · ${it.title}" } ?: "Wallpaper off"

        private fun bitmapOf(drawable: Drawable): Bitmap? {
            if (drawable is BitmapDrawable) return drawable.bitmap
            val width = drawable.intrinsicWidth
            val height = drawable.intrinsicHeight
            if (width <= 0 || height <= 0) return null
            return Bitmap.createBitmap(width, height, Bitmap.Config.ARGB_8888).also { bitmap ->
                drawable.setBounds(0, 0, width, height)
                drawable.draw(Canvas(bitmap))
            }
        }
    }
}
