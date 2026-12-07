package my.github.MrxSiN.pixellockscreenevolved.host

import android.content.ContentResolver
import android.database.ContentObserver
import android.os.Handler
import android.os.Looper
import android.provider.Settings

/**
 * A secure setting of this module's, shared by Wallpaper & style and SystemUI:
 * mostly what the picker's options choose ([PickerLockScreenOptions]) for
 * SystemUI to read, and what SystemUI reports back for the picker to show.
 */
internal abstract class SecureSetting(protected val key: String) {

    /**
     * Calls [onChange] on the main thread now and whenever the setting changes, until the returned
     * handle is closed.
     */
    fun observe(resolver: ContentResolver, onChange: () -> Unit): AutoCloseable {
        val observer = object : ContentObserver(Handler(Looper.getMainLooper())) {
            override fun onChange(selfChange: Boolean) = onChange()
        }
        resolver.registerContentObserver(Settings.Secure.getUriFor(key), false, observer)
        onChange()
        return AutoCloseable { resolver.unregisterContentObserver(observer) }
    }
}

/** A whole-number [SecureSetting]. Renaming a key sends every device back to [default]. */
internal open class SecureIntSetting(key: String, private val default: Int) : SecureSetting(key) {

    fun get(resolver: ContentResolver): Int = Settings.Secure.getInt(resolver, key, default)

    fun put(resolver: ContentResolver, value: Int) {
        Settings.Secure.putInt(resolver, key, value)
    }
}

/** A text [SecureSetting], null until written. */
internal open class SecureTextSetting(key: String) : SecureSetting(key) {

    fun get(resolver: ContentResolver): String? = Settings.Secure.getString(resolver, key)

    fun put(resolver: ContentResolver, value: String) {
        Settings.Secure.putString(resolver, key, value)
    }
}

/** An on/off secure setting, off until turned on. */
internal open class SecureSwitch(key: String) : SecureIntSetting(key, OFF) {

    fun isOn(resolver: ContentResolver): Boolean = get(resolver) == ON

    fun set(resolver: ContentResolver, on: Boolean) = put(resolver, if (on) ON else OFF)

    /** Calls [onChange] on the main thread with the setting now and whenever it changes. */
    fun watch(resolver: ContentResolver, onChange: (Boolean) -> Unit): AutoCloseable = observe(resolver) { onChange(isOn(resolver)) }

    private companion object {
        const val ON = 1
        const val OFF = 0
    }
}
