package dev.hgnk.bimelayoutfix

import android.annotation.SuppressLint
import android.content.res.ColorStateList
import android.content.res.Configuration
import android.graphics.Color
import android.view.View
import android.widget.ImageView
import java.lang.ref.WeakReference

/** Follow the actual Baidu glass theme, even when another module replays an old navigation color. */
internal class GlassTint {
    private var active: Surface? = null

    fun rendered(carrier: View, night: Boolean, left: ImageView?, right: ImageView?) {
        if (carrier.tag != CARRIER) return
        val current = active
        if (current != null && current.matches(carrier, night, left, right)) {
            current.refresh()
            return
        }
        current?.release()
        active = if (left == null && right == null) null else Surface(carrier, night, left, right)
        active?.refresh()
    }

    // Reuse the existing IME callback. No polling, tree search or resource lookup on stable frames.
    fun afterLayout() {
        val surface = active ?: return
        if (surface.visible()) {
            surface.refresh()
        } else {
            active = null
            surface.release()
        }
    }

    private class Surface(carrier: View, val night: Boolean, left: ImageView?, right: ImageView?) {
        private val carrierRef = WeakReference(carrier)
        private val first = Button(left)
        private val second = Button(right)
        private var palette: ColorStateList? = null

        fun matches(view: View, dark: Boolean, left: ImageView?, right: ImageView?) =
            carrierRef.get() === view && night == dark && first.view.get() === left && second.view.get() === right

        fun visible(): Boolean {
            val view = carrierRef.get() ?: return false
            return view.parent != null && view.visibility == View.VISIBLE && view.background != null && view.tag == CARRIER
        }

        fun refresh() {
            update(first)
            update(second)
        }

        private fun update(button: Button) {
            val icon = button.view.get() ?: return
            val tint = icon.backgroundTintList
            if (tint === button.seen) return
            // Another writer owns the new list. Never put back an older plugin choice.
            button.previous = null
            button.seen = tint
            if (tint == null || !conflicts(tint, night)) return
            val colors = palette ?: loadPalette(icon, night)?.also { palette = it } ?: return
            icon.backgroundTintList = colors
            button.previous = tint
            button.seen = colors
        }

        fun release() {
            first.release()
            second.release()
        }
    }

    private class Button(icon: ImageView?) {
        val view = WeakReference(icon)
        var seen: ColorStateList? = null
        var previous: ColorStateList? = null

        fun release() {
            val saved = previous ?: return
            val icon = view.get() ?: return
            if (icon.backgroundTintList === seen) icon.backgroundTintList = saved
        }
    }

    companion object {
        const val CARRIER = "com.baidu.input.ime.glass.carrier"
        private val normal = intArrayOf(-android.R.attr.state_pressed)
        private val pressed = intArrayOf(android.R.attr.state_pressed)
        private val states = arrayOf(normal, pressed)

        // Limit the repair to a reversed black/white state list. Preserve colored or invisible icons.
        private fun conflicts(tint: ColorStateList, night: Boolean): Boolean {
            val wrong = if (night) Color.BLACK else Color.WHITE
            val up = tint.getColorForState(normal, tint.defaultColor)
            val down = tint.getColorForState(pressed, tint.defaultColor)
            return Color.alpha(up) > 0 && Color.alpha(down) > 0 &&
                (up or Color.BLACK) == wrong && (down or Color.BLACK) == wrong
        }

        @SuppressLint("DiscouragedApi") // Resources belong to the currently loaded MIUI plugin.
        private fun loadPalette(icon: ImageView, night: Boolean): ColorStateList? {
            val resources = icon.resources
            val pkg = resources.getResourcePackageName(icon.id)
            if (pkg != ThumbnailManifest.PLUGIN_PACKAGE) return null
            val up = resources.getIdentifier("input_method_bottom_icon_color_unpressed", "color", pkg)
            val down = resources.getIdentifier("input_method_bottom_icon_color_pressed", "color", pkg)
            if (up == 0 || down == 0) return null
            val mode = if (night) Configuration.UI_MODE_NIGHT_YES else Configuration.UI_MODE_NIGHT_NO
            val themed = if (resources.configuration.uiMode and Configuration.UI_MODE_NIGHT_MASK == mode) {
                resources
            } else {
                icon.context.createConfigurationContext(Configuration().apply { uiMode = mode }).resources
            }
            val colors = intArrayOf(themed.getColor(up, null), themed.getColor(down, null))
            return ColorStateList(states, colors).takeUnless { conflicts(it, night) }
        }
    }
}
