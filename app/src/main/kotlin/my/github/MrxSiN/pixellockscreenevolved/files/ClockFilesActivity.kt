package my.github.MrxSiN.pixellockscreenevolved.files

import android.app.Activity
import android.content.Intent
import android.graphics.RuntimeShader
import android.graphics.fonts.Font
import android.net.Uri
import android.os.Bundle
import android.util.TypedValue
import android.view.Gravity
import android.view.View
import android.widget.Button
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView

import java.io.File
import java.io.FileOutputStream

import io.github.libxposed.service.XposedService
import io.github.libxposed.service.XposedServiceHelper

import my.github.MrxSiN.pixellockscreenevolved.clock.parts.ClockShaders

/**
 * The module's one screen: where a person uploads a font for the time and an
 * AGSL shader to draw it through, then picks them per clock in Wallpaper &
 * style (Digits tab: Font: Uploaded; Effects tab: Effect: Uploaded).
 *
 * A file is chosen through the system's document picker, checked here (the
 * font must load, the shader must compile against [ClockShaders]' contract),
 * and handed to the hooks as a libxposed remote file ([ClockFileNames]). The
 * framework connects to the module's app when it starts
 * ([XposedServiceHelper]); without it nothing can be uploaded, and the screen says so.
 */
class ClockFilesActivity : Activity() {

    private lateinit var status: TextView
    private lateinit var fontState: TextView
    private lateinit var shaderState: TextView

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContentView(layout())
        ModuleService.whenBound { runOnUiThread { show() } }
        show()
    }

    private fun layout(): View {
        val column = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            val pad = dp(24)
            setPadding(pad, pad, pad, pad)
        }
        column.addView(text("Clock files", 24f))
        status = text("", 14f).also(column::addView)

        column.addView(text("Font", 20f).apply { setPadding(0, dp(24), 0, dp(4)) })
        column.addView(text("A TTF or OTF file. In Wallpaper & style, open a clock's Digits tab and set Font to Uploaded.", 14f))
        fontState = text("", 14f).also(column::addView)
        column.addView(row(button("Choose font") { pick(REQUEST_FONT) }, button("Remove") { remove(ClockFileNames.FONT) }))

        column.addView(text("Shader", 20f).apply { setPadding(0, dp(24), 0, dp(4)) })
        column.addView(text(SHADER_HELP, 14f))
        shaderState = text("", 14f).also(column::addView)
        column.addView(row(button("Choose shader") { pick(REQUEST_SHADER) }, button("Remove") { remove(ClockFileNames.SHADER) }))

        return ScrollView(this).apply {
            fitsSystemWindows = true
            addView(column)
        }
    }

    private fun show() {
        val service = ModuleService.service
        status.text = if (service == null) {
            "Waiting for the Xposed framework. Enable the module in Vector and open this screen again."
        } else {
            "Connected to ${service.frameworkName} ${service.frameworkVersion}."
        }
        val names = service?.let { runCatching { it.getRemotePreferences(ClockFileNames.GROUP) }.getOrNull() }
        fontState.text = names?.getString(ClockFileNames.FONT, null)?.let { "Uploaded: $it" } ?: "None uploaded."
        shaderState.text = names?.getString(ClockFileNames.SHADER, null)?.let { "Uploaded: $it" } ?: "None uploaded."
    }

    private fun pick(request: Int) {
        val intent = Intent(Intent.ACTION_OPEN_DOCUMENT).apply {
            addCategory(Intent.CATEGORY_OPENABLE)
            type = "*/*"
        }
        startActivityForResult(intent, request)
    }

    @Deprecated("The platform's own result callback; this screen has no AndroidX.")
    override fun onActivityResult(requestCode: Int, resultCode: Int, data: Intent?) {
        super.onActivityResult(requestCode, resultCode, data)
        val uri = data?.data ?: return
        if (resultCode != RESULT_OK) return
        val outcome = runCatching {
            when (requestCode) {
                REQUEST_FONT -> uploadFont(uri)
                REQUEST_SHADER -> uploadShader(uri)
                else -> return
            }
        }
        status.text = outcome.fold({ it }, { "Not uploaded: ${it.message ?: it.javaClass.simpleName}" })
        if (outcome.isSuccess) show()
    }

    private fun uploadFont(uri: Uri): String {
        val bytes = read(uri, MAX_FONT_BYTES)
        val check = File(cacheDir, "font-check").apply { writeBytes(bytes) }
        try {
            Font.Builder(check).build()
        } catch (error: Exception) {
            throw IllegalArgumentException("not a font this phone can read (${error.message})")
        } finally {
            check.delete()
        }
        store(ClockFileNames.FONT, ClockFileNames.font(System.currentTimeMillis()), bytes)
        return "Font uploaded. Lock the screen to see it."
    }

    private fun uploadShader(uri: Uri): String {
        val source = read(uri, MAX_SHADER_BYTES).toString(Charsets.UTF_8)
        ClockShaders.problemWith(source)?.let { throw IllegalArgumentException(it) }
        try {
            RuntimeShader(source)
        } catch (error: RuntimeException) {
            throw IllegalArgumentException("it does not compile: ${error.message}")
        }
        store(ClockFileNames.SHADER, ClockFileNames.shader(System.currentTimeMillis()), source.toByteArray(Charsets.UTF_8))
        return "Shader uploaded. Lock the screen to see it."
    }

    private fun read(uri: Uri, limit: Int): ByteArray {
        val bytes = contentResolver.openInputStream(uri)?.use { it.readNBytes(limit + 1) } ?: error("the file could not be opened")
        require(bytes.size <= limit) { "the file is larger than ${limit / 1024} KB" }
        return bytes
    }

    /** Writes [bytes] as remote file [name], names it under [key] and deletes the file it replaces. */
    private fun store(key: String, name: String, bytes: ByteArray) {
        val service = ModuleService.service ?: error("the Xposed framework is not connected")
        service.openRemoteFile(name).use { file -> FileOutputStream(file.fileDescriptor).use { it.write(bytes) } }
        val names = service.getRemotePreferences(ClockFileNames.GROUP)
        val replaced = names.getString(key, null)
        names.edit().putString(key, name).commit()
        if (replaced != null && replaced != name) service.deleteRemoteFile(replaced)
    }

    private fun remove(key: String) {
        val service = ModuleService.service ?: return
        val names = service.getRemotePreferences(ClockFileNames.GROUP)
        val replaced = names.getString(key, null) ?: return
        names.edit().remove(key).commit()
        service.deleteRemoteFile(replaced)
        status.text = "Removed."
        show()
    }

    private fun text(value: String, sp: Float) = TextView(this).apply {
        text = value
        setTextSize(TypedValue.COMPLEX_UNIT_SP, sp)
        setPadding(0, dp(4), 0, dp(4))
    }

    private fun button(label: String, onClick: () -> Unit) = Button(this).apply {
        text = label
        setOnClickListener { onClick() }
    }

    private fun row(vararg views: View) = LinearLayout(this).apply {
        orientation = LinearLayout.HORIZONTAL
        gravity = Gravity.START
        views.forEach { addView(it, LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f)) }
    }

    private fun dp(value: Int): Int = (value * resources.displayMetrics.density).toInt()

    /** The framework's service, bound once per process as the framework connects to the module's app. */
    private object ModuleService {
        @Volatile var service: XposedService? = null
            private set

        private val waiting = mutableListOf<() -> Unit>()

        init {
            XposedServiceHelper.registerListener(object : XposedServiceHelper.OnServiceListener {
                override fun onServiceBind(bound: XposedService) {
                    service = bound
                    synchronized(waiting) { waiting.toList().also { waiting.clear() } }.forEach { it() }
                }

                override fun onServiceDied(died: XposedService) {
                    if (service === died) service = null
                }
            })
        }

        fun whenBound(action: () -> Unit) {
            if (service != null) action() else synchronized(waiting) { waiting += action }
        }
    }

    private companion object {
        const val REQUEST_FONT = 1
        const val REQUEST_SHADER = 2
        const val MAX_FONT_BYTES = 32 * 1024 * 1024
        const val MAX_SHADER_BYTES = 64 * 1024

        const val SHADER_HELP = "An AGSL file with half4 main(float2 p). It must declare " +
            "uniform shader content; (the time as the clock draws it). It may declare " +
            "uniform shader photo; (the lock screen photo behind it), uniform float2 resolution;, " +
            "uniform float time; (seconds, redrawn every frame), uniform half4 tint; (the clock's colour) " +
            "and uniform float hasPhoto;. In Wallpaper & style, open a clock's Effects tab and set Effect to Uploaded."
    }
}
