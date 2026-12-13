package dev.hgnk.bimelayoutfix;

import android.view.View;
import android.view.ViewGroup;
import android.view.ViewTreeObserver;
import android.widget.LinearLayout;
import android.widget.LinearLayout.LayoutParams;

import java.lang.ref.WeakReference;

/** Own only the reservation made by a docked MIUI bottom bar in this IME window. */
final class PanelSpace {
    private WeakReference<View> area = new WeakReference<>(null);
    private WeakReference<LayoutParams> weighted = new WeakReference<>(null);
    private boolean fixedOnly;

    int candidateBudget(View full, int limit) {
        ViewGroup.LayoutParams lp = full.getLayoutParams();
        // LinearLayout temporarily uses WRAP_CONTENT for its first, unconstrained
        // pass. Only the zero-height pass has the final share after keys and bar.
        if (owns(full, lp)) return limit;
        return lp instanceof LayoutParams p && p.weight == 0 ? p.height : 0;
    }

    private boolean owns(View full, ViewGroup.LayoutParams lp) {
        return area.get() == full && lp instanceof LayoutParams p && weighted.get() == p
                && p.height == 0 && p.weight == 1f;
    }

    void update(LinearLayout panel, View bar) {
        View candidates = panel.findViewById(android.R.id.candidatesArea);
        if (candidates == null || !(candidates.getParent() instanceof LinearLayout full)
                || full.getParent() != panel || !(full.getLayoutParams() instanceof LayoutParams p)) {
            release();
            return;
        }
        if (area.get() != null && area.get() != full) release();
        boolean owned = owns(full, p);
        if (bar.getVisibility() == View.GONE) {
            // The plugin does not undo its own positive fixed height on hide.
            if (area.get() == full && p.height > 0 && p.weight == 0) {
                p.height = LayoutParams.WRAP_CONTENT;
                full.setLayoutParams(p);
            }
            release();
            return;
        }
        if (!owned && (p.height <= 0 || p.weight != 0)) {
            forget();
            return;
        }
        if (!(bar.getLayoutParams() instanceof LayoutParams bottom)
                || !docked(panel, full, bar, bottom)) {
            if (owned) release();
            return;
        }
        if (area.get() != full) {
            area = new WeakReference<>(full);
            fixedOnly = false;
        }
        if (full.isLayoutRequested() || full.getHeight() <= 0
                || (!owned && p.height != full.getHeight())) return;

        int height = full.getHeight();
        int target = LayoutRules.reclaimPanelSpace(owned ? height : p.height, height, panel.getHeight(),
                bar.getBottom(), bottom.bottomMargin);
        if (owned) {
            if (target == height) return;
            // This ROM left space even after a weighted pass. Do not retry the
            // same negotiation every frame for the lifetime of this reservation.
            fixedOnly = true;
            weighted.clear();
        }
        if (!fixedOnly && !panel.isMeasureWithLargestChildEnabled()
                && (panel.getWeightSum() <= 0 || panel.getWeightSum() == 1f)) {
            // Let measureVertical account for the hint overlay and the current
            // keyboard together, including growth and shrinkage of tall panels.
            weighted = new WeakReference<>(p);
            p.height = 0;
            p.weight = 1f;
            full.setLayoutParams(p);
        } else if (target != height) {
            p.height = target;
            p.weight = 0;
            full.setLayoutParams(p);
        }
        if (target != height) skipStaleFrame(full, p.height);
    }

    private static boolean docked(LinearLayout panel, View full, View bar, LayoutParams bottom) {
        if (panel.getOrientation() != LinearLayout.VERTICAL || panel.getPaddingTop() != 0
                || panel.getPaddingBottom() != 0
                || full.getVisibility() != View.VISIBLE || full.getTop() != 0
                || bar.getVisibility() != View.VISIBLE || !(bar instanceof ViewGroup group)
                || group.getChildCount() == 0 || bar.getHeight() <= 0
                || bottom.weight != 0 || bottom.bottomMargin < 0) return false;
        View keys = panel.findViewById(android.R.id.inputArea);
        if (keys == null || keys.getParent() != panel || keys.getVisibility() != View.VISIBLE
                || !(keys.getLayoutParams() instanceof LayoutParams k) || k.weight != 0
                || keys.getHeight() <= 1 || full.getBottom() != keys.getTop()
                || keys.getBottom() != bar.getTop()) return false;
        for (int i = 0; i < panel.getChildCount(); i++) {
            View child = panel.getChildAt(i);
            if (child != full && child != keys && child != bar
                    && child.getVisibility() != View.GONE) return false;
        }
        return true;
    }

    // Only a transition or the fixed-size fallback can have stale coordinates.
    private static void skipStaleFrame(View full, int requested) {
        ViewTreeObserver observer = full.getViewTreeObserver();
        if (!observer.isAlive()) return;
        observer.addOnPreDrawListener(new ViewTreeObserver.OnPreDrawListener() {
            @Override public boolean onPreDraw() {
                observer.removeOnPreDrawListener(this);
                return !full.isLayoutRequested() || full.getHeight() == requested
                        || full.getLayoutParams().height != requested;
            }
        });
    }

    void release() {
        View full = area.get();
        LayoutParams p = weighted.get();
        boolean reset = full != null && p != null && full.getLayoutParams() == p && owns(full, p);
        forget();
        if (reset) {
            p.height = LayoutParams.WRAP_CONTENT;
            p.weight = 0;
            full.setLayoutParams(p);
        }
    }

    // Fullscreen text extraction may intentionally install its own 0/1 pair.
    void forget() {
        area.clear();
        weighted.clear();
        fixedOnly = false;
    }
}
