package my.github.MrxSiN.pixellockscreenevolved.host

import android.content.ContentResolver

import java.util.concurrent.Executors

/**
 * What SystemUI's lock screen tells Wallpaper & style about where a large
 * clock may stand, so the picker's preview, which cannot read the photo's
 * subject or the fingerprint sensor, places the clock as the lock screen will:
 * the anchor an adaptive clock stands at ([ClockLayout]), the lowest its
 * bottom may reach ([LockScreenFloor]), as a share of the screen's height, and
 * where and how large SystemUI's own always-on place draws it, for the
 * Always-on display editor's preview ([PickerAodEditor]).
 *
 * Written only when a value changes, off the main thread; read from what was
 * last seen, kept up to date by one observer per process ([follow]).
 */
internal object ClockLayoutReport {

    private val adaptiveSetting = SecureIntSetting("pixel_lock_screen_evolved_clock_adaptive", 0)
    private val floorSetting = SecureIntSetting("pixel_lock_screen_evolved_clock_floor", DEFAULT_FLOOR_PERMILLE)
    private val aodCentreSetting = SecureIntSetting("pixel_lock_screen_evolved_clock_aod_centre", DEFAULT_AOD_CENTRE_PERMILLE)
    private val aodSceneSetting = SecureIntSetting("pixel_lock_screen_evolved_clock_aod_scene", PERMILLE.toInt())

    private val writer by lazy { Executors.newSingleThreadExecutor() }
    private val written = IntArray(SLOTS) { UNWRITTEN }
    private var following = false

    /** The share of the band SystemUI last put an adaptive clock at, as last seen. */
    @Volatile
    var adaptiveShare: Float = 0f
        private set

    /** The lowest a large clock's bottom may reach, as a share of the screen's height, as last seen. */
    @Volatile
    var floorShare: Float = DEFAULT_FLOOR_PERMILLE / PERMILLE
        private set

    /** Where the middle of a large clock SystemUI places itself stands on the always-on display, as a share of the screen's height, as last seen. */
    @Volatile
    var aodCentreShare: Float = DEFAULT_AOD_CENTRE_PERMILLE / PERMILLE
        private set

    /** How much larger than awake the always-on display's scene draws the clock, as last seen. */
    @Volatile
    var aodSceneScale: Float = 1f
        private set

    /** Reports the share of the band an adaptive clock moved to. On the main thread. */
    fun putAdaptive(resolver: ContentResolver, share: Float) = write(resolver, ADAPTIVE, adaptiveSetting, (share * PERMILLE).toInt())

    /** Reports the lowest a large clock's bottom may reach, as a share of the screen's height. On the main thread. */
    fun putFloor(resolver: ContentResolver, share: Float) = write(resolver, FLOOR, floorSetting, (share * PERMILLE).toInt())

    /**
     * Reports where SystemUI's own always-on place put a large clock's middle, as a share of the screen's
     * height, and how much larger than awake the scene draws it there. On the main thread.
     */
    fun putAod(resolver: ContentResolver, centreShare: Float, sceneScale: Float) {
        write(resolver, AOD_CENTRE, aodCentreSetting, (centreShare * PERMILLE).toInt())
        write(resolver, AOD_SCENE, aodSceneSetting, (sceneScale * PERMILLE).toInt())
    }

    /** Starts keeping what SystemUI last reported up to date, once per process. On the main thread. */
    fun follow(resolver: ContentResolver) {
        if (following) return
        following = true
        adaptiveSetting.observe(resolver) { adaptiveShare = adaptiveSetting.get(resolver) / PERMILLE }
        floorSetting.observe(resolver) { floorShare = floorSetting.get(resolver) / PERMILLE }
        aodCentreSetting.observe(resolver) { aodCentreShare = aodCentreSetting.get(resolver) / PERMILLE }
        aodSceneSetting.observe(resolver) { aodSceneScale = aodSceneSetting.get(resolver) / PERMILLE }
    }

    private fun write(resolver: ContentResolver, slot: Int, setting: SecureIntSetting, value: Int) {
        if (written[slot] == value) return
        written[slot] = value
        writer.execute { runCatching { setting.put(resolver, value) } }
    }

    private const val ADAPTIVE = 0
    private const val FLOOR = 1
    private const val AOD_CENTRE = 2
    private const val AOD_SCENE = 3
    private const val SLOTS = 4
    private const val UNWRITTEN = Int.MIN_VALUE
    private const val PERMILLE = 1000f

    /** Where a phone with nothing reported keeps the clock above: the shortcuts at the bottom. */
    private const val DEFAULT_FLOOR_PERMILLE = 700

    /** Where a phone with nothing reported shows the always-on clock's middle: about where SystemUI puts its own. */
    private const val DEFAULT_AOD_CENTRE_PERMILLE = 330
}
