package my.github.MrxSiN.pixellockscreenevolved.host

import android.content.Context
import android.content.Intent
import android.content.SharedPreferences
import android.graphics.Typeface
import android.graphics.fonts.Font
import android.graphics.fonts.FontFamily
import android.os.Handler
import android.os.Looper
import android.os.ParcelFileDescriptor

import java.io.File
import java.io.InputStream
import java.util.WeakHashMap

import io.github.libxposed.api.XposedInterface

import my.github.MrxSiN.pixellockscreenevolved.core.AndroidLogger
import my.github.MrxSiN.pixellockscreenevolved.files.ClockFileNames
import my.github.MrxSiN.pixellockscreenevolved.files.ClockFilesActivity

/**
 * The font and the shader a person uploaded through the module's app
 * ([my.github.MrxSiN.pixellockscreenevolved.files.ClockFilesActivity]), read in
 * a hooked host through libxposed's remote files ([ClockFileNames]).
 *
 * Each is read once for each upload and kept; the faces that use them hear of
 * a new upload, or its removal, through [onChange]. Where the framework serves
 * no remote files, there are none, and the faces draw as their style does.
 */
internal object ClockFiles {

    @Volatile private var module: XposedInterface? = null
    private var names: SharedPreferences? = null

    private var fontName: String? = null
    private var font: Typeface? = null
    private var shaderName: String? = null
    private var shader: String? = null

    private val listeners = WeakHashMap<Any, () -> Unit>()
    private val main = Handler(Looper.getMainLooper())

    // Held here: the preferences keep their listeners weakly.
    private val changed = SharedPreferences.OnSharedPreferenceChangeListener { _, _ ->
        main.post { synchronized(listeners) { listeners.values.toList() }.forEach { it() } }
    }

    /** Reads the uploads through [module] from now on, as each load of the module does. */
    fun attach(module: XposedInterface) {
        this.module = module
        names?.unregisterOnSharedPreferenceChangeListener(changed)
        names = runCatching { module.getRemotePreferences(ClockFileNames.GROUP) }
            .onFailure { AndroidLogger.warn("Remote preferences are not served; uploaded fonts and shaders are unavailable", it) }
            .getOrNull()
            ?.also { it.registerOnSharedPreferenceChangeListener(changed) }
    }

    /**
     * Opens the module's screen for uploading them, from a hooked host such as
     * Wallpaper & style; false where it could not be opened, as where the host
     * may not see the module's app.
     */
    fun openUploads(context: Context): Boolean {
        val app = module?.moduleApplicationInfo?.packageName ?: return false
        val intent = Intent().setClassName(app, ClockFilesActivity::class.java.name).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        return runCatching { context.startActivity(intent) }
            .onFailure { AndroidLogger.warn("The module's Clock files screen could not be opened", it) }
            .isSuccess
    }

    /** Calls [listener] on the main thread whenever an upload comes or goes, for as long as [owner] is alive. */
    fun onChange(owner: Any, listener: () -> Unit) {
        synchronized(listeners) { listeners[owner] = listener }
    }

    /** The uploaded font, or null where there is none or it cannot be read. */
    fun typeface(context: Context): Typeface? {
        val name = names?.getString(ClockFileNames.FONT, null)
        if (name == fontName) return font
        fontName = name
        font = name?.let { readFont(context, it) }
        return font
    }

    /** The uploaded shader's AGSL, or null where there is none or it cannot be read. */
    fun shaderSource(): String? {
        val name = names?.getString(ClockFileNames.SHADER, null)
        if (name == shaderName) return shader
        shaderName = name
        shader = name?.let { remote ->
            runCatching { open(remote).use { it.readBytes().toString(Charsets.UTF_8) } }
                .onFailure { AndroidLogger.warn("The uploaded shader could not be read", it) }
                .getOrNull()
        }
        return shader
    }

    /** The font in remote file [name], copied into the host's cache first: a font is read from a file it can map. */
    private fun readFont(context: Context, name: String): Typeface? = runCatching {
        val copy = File(context.cacheDir, "pixel_lock_screen_evolved_$name")
        if (!copy.exists()) {
            context.cacheDir.listFiles { file -> file.name.startsWith("pixel_lock_screen_evolved_font-") }?.forEach { it.delete() }
            open(name).use { input -> copy.outputStream().use { input.copyTo(it) } }
        }
        val family = FontFamily.Builder(Font.Builder(copy).build()).build()
        Typeface.CustomFallbackBuilder(family).build()
    }.onFailure { AndroidLogger.warn("The uploaded font could not be read", it) }.getOrNull()

    private fun open(name: String): InputStream {
        val reader = module ?: error("Remote files are not served")
        return ParcelFileDescriptor.AutoCloseInputStream(reader.openRemoteFile(name))
    }
}
