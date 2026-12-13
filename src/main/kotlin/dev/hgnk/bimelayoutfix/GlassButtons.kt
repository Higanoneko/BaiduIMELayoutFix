package dev.hgnk.bimelayoutfix

import android.content.res.Resources
import android.graphics.Color
import android.graphics.drawable.ColorDrawable
import android.view.View
import android.view.ViewGroup
import android.widget.ImageView

/** A single glass pass owns this snapshot. No window, icon or plugin survives the call. */
internal class GlassButtons private constructor(private val left: Icon?, private val right: Icon?) {
    private class Icon(val view: ImageView) {
        private val parent = view.parent
        private val root = view.rootView
        private val original = view.background

        fun restore() {
            val cleared = view.background as? ColorDrawable ?: return
            if (cleared.color == Color.TRANSPARENT && parent != null && view.parent === parent && view.rootView === root) {
                view.background = original
            }
        }
    }

    fun restore() {
        left?.restore()
        right?.restore()
    }

    companion object {
        @JvmStatic
        fun capture(left: ImageView?, right: ImageView?): GlassButtons? {
            fun icon(view: ImageView?): Icon? {
                val background = view?.background ?: return null
                return if (background is ColorDrawable) null else Icon(view)
            }
            val first = icon(left)
            val second = icon(right)
            return if (first == null && second == null) null else GlassButtons(first, second)
        }

        fun from(bar: ViewGroup) = withButtons(bar, ::capture)

        inline fun <T> withButtons(bar: ViewGroup, use: (ImageView?, ImageView?) -> T): T? {
            for (i in 0 until bar.childCount) {
                val plugin = bar.getChildAt(i) as? ViewGroup ?: continue
                if (plugin.javaClass.name != "com.miui.inputmethod.InputMethodBottomView") continue
                return use(plugin.button("input_bottom_button_left"), plugin.button("input_bottom_button_right"))
            }
            return null
        }

        // The plugin inflates its own resources. The system bar's context cannot resolve them.
        private fun ViewGroup.button(name: String): ImageView? {
            for (i in 0 until childCount) {
                when (val child = getChildAt(i)) {
                    is ImageView -> if (child.id != View.NO_ID && child.entryName() == name) return child
                    is ViewGroup -> child.button(name)?.let { return it }
                }
            }
            return null
        }

        private fun View.entryName() = try {
            resources.getResourceEntryName(id)
        } catch (_: Resources.NotFoundException) {
            null
        }
    }
}
