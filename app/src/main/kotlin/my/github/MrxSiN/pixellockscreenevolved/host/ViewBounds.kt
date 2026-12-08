package my.github.MrxSiN.pixellockscreenevolved.host

import android.graphics.Matrix
import android.graphics.RectF
import android.view.View

/**
 * Where views are drawn, with every move and scale of theirs and their parents' applied.
 *
 * Every answer is written into a matrix or rectangle the caller owns, since
 * several callers ask before each frame; on the main thread.
 */
internal object ViewBounds {

    private val viewToWindow = Matrix()
    private val ancestorToWindow = Matrix()
    private val windowToAncestor = Matrix()

    /**
     * Writes [view]'s pixels in its window's into [out], including what a Compose
     * scene hosting it applies ([ComposedViewPlacement]), which its view matrices leave out.
     */
    fun toWindow(view: View, out: Matrix, beforeDraw: Boolean = false): Matrix {
        if (!ComposedViewPlacement.toWindow(view, out, beforeDraw)) {
            out.reset()
            view.transformMatrixToGlobal(out)
        }
        return out
    }

    /** Writes the window's pixels in [view]'s own into [out]. */
    fun fromWindow(view: View, out: Matrix): Matrix {
        // A matrix that cannot be inverted leaves the identity, as a new matrix would be.
        out.reset()
        toWindow(view, viewToWindow).invert(out)
        return out
    }

    /** Writes [view]'s bounds in its window into [out]; [beforeDraw] as for [ComposedViewPlacement.toWindow]. */
    fun inWindow(view: View, out: RectF, beforeDraw: Boolean = false): RectF {
        out.set(0f, 0f, view.width.toFloat(), view.height.toFloat())
        toWindow(view, viewToWindow, beforeDraw).mapRect(out)
        return out
    }

    /** Writes [view]'s bounds in [ancestor]'s own pixels into [out], with every move and scale between them applied and none above. */
    fun inAncestor(ancestor: View, view: View, out: RectF, beforeDraw: Boolean = false): RectF {
        out.set(0f, 0f, view.width.toFloat(), view.height.toFloat())
        toAncestor(ancestor, view, beforeDraw).mapRect(out)
        return out
    }

    /**
     * Writes [view]'s four corners in [ancestor]'s own pixels into [out], as x and y in turn from its top left
     * clockwise, turned as it is turned rather than boxed as [inAncestor] boxes it.
     */
    fun cornersInAncestor(ancestor: View, view: View, out: FloatArray, beforeDraw: Boolean = false): FloatArray {
        val width = view.width.toFloat()
        val height = view.height.toFloat()
        out[0] = 0f
        out[1] = 0f
        out[2] = width
        out[3] = 0f
        out[4] = width
        out[5] = height
        out[6] = 0f
        out[7] = height
        toAncestor(ancestor, view, beforeDraw).mapPoints(out)
        return out
    }

    /** [view]'s pixels in [ancestor]'s own, in a matrix kept here. */
    private fun toAncestor(ancestor: View, view: View, beforeDraw: Boolean): Matrix {
        windowToAncestor.reset()
        toWindow(ancestor, ancestorToWindow, beforeDraw).invert(windowToAncestor)
        val matrix = toWindow(view, viewToWindow, beforeDraw)
        matrix.postConcat(windowToAncestor)
        return matrix
    }
}
