package dev.hgnk.bimelayoutfix

import android.graphics.Color
import android.inputmethodservice.InputMethodService
import android.view.View
import android.view.ViewGroup
import android.view.Window
import android.view.WindowInsets
import android.widget.LinearLayout
import java.lang.ref.WeakReference

/** Reconcile the system bottom bar and gesture area after Baidu lays out its views. */
@Suppress("DEPRECATION")
internal class GestureBar {
    private val space = PanelSpace()
    private var adjusted = WeakReference<Window>(null)
    private var previousColor = 0
    private var previousContrast = false

    fun candidateBudget(full: View, limit: Int) = space.candidateBudget(full, limit)

    fun update(ime: InputMethodService, barId: Int) {
        val window = ime.window.window
        val bar = window?.findViewById<View>(barId)
        val panel = bar?.parent as? LinearLayout
        when {
            ime.isFullscreenMode -> {
                space.forget()
                return restoreWindow()
            }
            bar != null && panel != null -> space.update(panel, bar)
            else -> {
                space.release()
                return restoreWindow()
            }
        }
        if (bar !is ViewGroup || bar.childCount == 0 || bar.visibility != View.VISIBLE) return restoreWindow()
        val params = bar.layoutParams as? LinearLayout.LayoutParams ?: return restoreWindow()
        val insets = bar.rootWindowInsets ?: return
        val nav = insets.getInsets(WindowInsets.Type.navigationBars()).bottom
        if (nav == 0 || adjusted.get() !== window) restoreWindow()

        if (LayoutRules.removeExtraMargin(nav, params.bottomMargin, panel.height - bar.bottom)) {
            params.bottomMargin = 0
            bar.layoutParams = params
        }
        // HyperOS can reuse a bar whose extra margin has already been removed.
        if (adjusted.get() == null && ime.applicationInfo.targetSdkVersion < 35 &&
            LayoutRules.fitBehindHandle(nav, bar.height, params.bottomMargin, bar.rootView.height - panel.height)) {
            previousColor = window.navigationBarColor
            previousContrast = window.isNavigationBarContrastEnforced
            adjusted = WeakReference(window)
            window.setDecorFitsSystemWindows(false)
        }
        if (adjusted.get() === window) keepNavigationTransparent(window)
    }

    private fun keepNavigationTransparent(window: Window) {
        // A skin change can set a new color while the gesture handle is visible.
        val color = window.navigationBarColor
        if (color != Color.TRANSPARENT) {
            previousColor = color
            window.navigationBarColor = Color.TRANSPARENT
        }
        if (window.isNavigationBarContrastEnforced) window.isNavigationBarContrastEnforced = false
    }

    fun restore() {
        optional { space.release() }
        restoreWindow()
    }

    private fun restoreWindow() {
        val window = adjusted.get() ?: return
        adjusted.clear()
        optional {
            window.setDecorFitsSystemWindows(true)
            if (window.navigationBarColor == Color.TRANSPARENT) window.navigationBarColor = previousColor
            window.isNavigationBarContrastEnforced = previousContrast
        }
    }
}
