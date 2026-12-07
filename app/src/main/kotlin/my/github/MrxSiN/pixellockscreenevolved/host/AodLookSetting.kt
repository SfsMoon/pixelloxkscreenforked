package my.github.MrxSiN.pixellockscreenevolved.host

import android.content.ContentResolver

import java.util.Collections
import java.util.WeakHashMap

import my.github.MrxSiN.pixellockscreenevolved.clock.AodLook

/**
 * The always-on display's clock look ([AodLook]), as Wallpaper & style's
 * Always-on display editor saves it ([PickerAodEditor]), stored as one line so a
 * save changes it at once.
 *
 * SystemUI reads it through one observer per process ([follow]), and every
 * face that shows it hears each change ([onChange]).
 */
internal object AodLookSetting {

    private val setting = SecureTextSetting("pixel_lock_screen_evolved_aod_clock")
    private val listeners = Collections.synchronizedMap(WeakHashMap<Any, () -> Unit>())
    private var following = false

    /** The look as last seen by [follow], or as stored where nothing follows it. */
    @Volatile
    var current: AodLook = AodLook()
        private set

    fun get(resolver: ContentResolver): AodLook = AodLook.decode(setting.get(resolver))

    fun put(resolver: ContentResolver, look: AodLook) = setting.put(resolver, look.encode())

    /** Starts keeping [current] up to date, once per process, telling each listener of a change. On the main thread. */
    @Synchronized
    fun follow(resolver: ContentResolver) {
        if (following) return
        following = true
        setting.observe(resolver) {
            current = get(resolver)
            synchronized(listeners) { listeners.values.toList() }.forEach { it() }
        }
    }

    /** Calls [listener] on each change for as long as [owner] lives. */
    fun onChange(owner: Any, listener: () -> Unit) {
        listeners[owner] = listener
    }
}
