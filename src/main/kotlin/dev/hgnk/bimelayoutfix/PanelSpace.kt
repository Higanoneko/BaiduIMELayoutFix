package dev.hgnk.bimelayoutfix

import android.view.View
import android.view.ViewGroup
import android.view.ViewTreeObserver
import android.widget.LinearLayout
import android.widget.LinearLayout.LayoutParams
import java.lang.ref.WeakReference

/** Own only the reservation made by a docked MIUI bottom bar in this IME window. */
internal class PanelSpace {
    private var area = WeakReference<View>(null)
    private var weighted = WeakReference<LayoutParams>(null)
    private var fixedOnly = false

    fun candidateBudget(full: View, limit: Int): Int {
        val params = full.layoutParams as? LayoutParams ?: return 0
        // The first unconstrained pass may temporarily use WRAP_CONTENT.
        return when {
            owns(full, params) -> limit
            params.weight == 0f -> params.height
            else -> 0
        }
    }

    private fun owns(full: View, params: LayoutParams) =
        area.get() === full && weighted.get() === params && params.height == 0 && params.weight == 1f

    fun update(panel: LinearLayout, bar: View) {
        val full = panel.findViewById<View>(android.R.id.candidatesArea)?.parent as? LinearLayout
        val params = full?.layoutParams as? LayoutParams
        if (full == null || full.parent !== panel || params == null) return release()
        if (area.get() != null && area.get() !== full) release()
        val owned = owns(full, params)
        if (bar.visibility == View.GONE) {
            if (area.get() === full && params.height > 0 && params.weight == 0f) {
                params.height = LayoutParams.WRAP_CONTENT
                full.layoutParams = params
            }
            return release()
        }
        if (!owned && (params.height <= 0 || params.weight != 0f)) return forget()
        val bottom = bar.layoutParams as? LayoutParams
        if (bottom == null || !docked(panel, full, bar, bottom)) {
            if (owned) release()
            return
        }
        if (area.get() !== full) {
            area = WeakReference(full)
            fixedOnly = false
        }
        val height = full.height
        if (full.isLayoutRequested || height <= 0 || (!owned && params.height != height)) return

        val target = LayoutRules.reclaimPanelSpace(height, height, panel.height, bar.bottom, bottom.bottomMargin)
        if (owned) {
            if (target == height) return
            // This ROM left space after a weighted pass. Fall back once per reservation.
            fixedOnly = true
            weighted.clear()
        }
        if (!fixedOnly && !panel.isMeasureWithLargestChildEnabled &&
            (panel.weightSum <= 0f || panel.weightSum == 1f)) {
            // Leave the layout to LinearLayout when the keyboard or hint overlay changes size.
            weighted = WeakReference(params)
            params.height = 0
            params.weight = 1f
            full.layoutParams = params
        } else if (target != height) {
            params.height = target
            params.weight = 0f
            full.layoutParams = params
        }
        if (target != height) skipStaleFrame(full, params.height)
    }

    private fun docked(panel: LinearLayout, full: View, bar: View, bottom: LayoutParams): Boolean {
        if (panel.orientation != LinearLayout.VERTICAL || panel.paddingTop != 0 || panel.paddingBottom != 0 ||
            full.visibility != View.VISIBLE || full.top != 0 || bar.visibility != View.VISIBLE ||
            bar !is ViewGroup || bar.childCount == 0 || bar.height <= 0 ||
            bottom.weight != 0f || bottom.bottomMargin < 0) return false
        val keys = panel.findViewById<View>(android.R.id.inputArea) ?: return false
        if (keys.parent !== panel || keys.visibility != View.VISIBLE ||
            (keys.layoutParams as? LayoutParams)?.weight != 0f || keys.height <= 1 ||
            full.bottom != keys.top || keys.bottom != bar.top) return false
        for (i in 0 until panel.childCount) {
            val child = panel.getChildAt(i)
            if (child !== full && child !== keys && child !== bar && child.visibility != View.GONE) return false
        }
        return true
    }

    private fun skipStaleFrame(full: View, requested: Int) {
        val observer = full.viewTreeObserver
        if (!observer.isAlive) return
        observer.addOnPreDrawListener(object : ViewTreeObserver.OnPreDrawListener {
            override fun onPreDraw(): Boolean {
                observer.removeOnPreDrawListener(this)
                return !full.isLayoutRequested || full.height == requested || full.layoutParams.height != requested
            }
        })
    }

    fun release() {
        val full = area.get()
        val params = weighted.get()
        val reset = full != null && params != null && full.layoutParams === params && owns(full, params)
        forget()
        if (reset) {
            params.height = LayoutParams.WRAP_CONTENT
            params.weight = 0f
            full.layoutParams = params
        }
    }

    // Fullscreen extraction may intentionally install its own 0/1 pair.
    fun forget() {
        area.clear()
        weighted.clear()
        fixedOnly = false
    }
}
