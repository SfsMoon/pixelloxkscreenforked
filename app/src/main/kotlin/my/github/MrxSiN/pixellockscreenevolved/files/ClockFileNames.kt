package my.github.MrxSiN.pixellockscreenevolved.files

/**
 * Where the module's app leaves a font and a shader a person uploads, for the
 * hooked hosts to read: libxposed's remote files, which the framework serves to
 * the module's hooks in any process, named in one remote preference group.
 *
 * Each upload is written under a new name and the group then names it, so a
 * host never reads a file half written; the one it replaces is deleted.
 */
object ClockFileNames {

    /** The remote preference group naming the files in use. */
    const val GROUP = "clock_files"

    /** Keys in [GROUP] holding the remote file name of the font and of the shader, absent where none is uploaded. */
    const val FONT = "font"
    const val SHADER = "shader"

    /** A new remote file name for a font uploaded at [stamp]. */
    fun font(stamp: Long): String = "font-$stamp"

    /** A new remote file name for a shader uploaded at [stamp]. */
    fun shader(stamp: Long): String = "shader-$stamp.agsl"
}
