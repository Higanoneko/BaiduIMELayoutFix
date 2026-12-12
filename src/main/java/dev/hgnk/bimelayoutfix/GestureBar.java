package dev.hgnk.bimelayoutfix;

import android.graphics.Color;
import android.inputmethodservice.InputMethodService;
import android.view.View;
import android.view.ViewGroup;
import android.view.Window;
import android.view.WindowInsets;
import android.widget.LinearLayout;

import java.lang.ref.WeakReference;

/** Reconcile the system bottom bar and the gesture area after Baidu lays out its views. */
@SuppressWarnings("deprecation")
final class GestureBar {
    private WeakReference<Window> adjusted = new WeakReference<>(null);
    private WeakReference<View> reservedArea = new WeakReference<>(null);
    private int previousColor;
    private boolean previousContrast;

    void update(InputMethodService ime, int barId) {
        Window window = ime.getWindow().getWindow();
        View bar = window == null ? null : window.findViewById(barId);
        if (bar != null && !ime.isFullscreenMode() && bar.getParent() instanceof LinearLayout parent) {
            trackReservation(parent, bar);
        }
        if (ime.isFullscreenMode() || !(bar instanceof ViewGroup group)
                || group.getChildCount() == 0 || bar.getVisibility() != View.VISIBLE
                || !(bar.getParent() instanceof LinearLayout panel)
                || !(bar.getLayoutParams() instanceof LinearLayout.LayoutParams params)) {
            restore();
            return;
        }
        WindowInsets insets = bar.getRootWindowInsets();
        if (insets == null) return;
        int nav = insets.getInsets(WindowInsets.Type.navigationBars()).bottom;
        if (nav == 0 || adjusted.get() != window) restore();

        int gap = panel.getHeight() - bar.getBottom();
        if (LayoutRules.removeExtraMargin(nav, params.bottomMargin, gap)) {
            params.bottomMargin = 0;
            bar.setLayoutParams(params);
        }
        // HyperOS can reuse a bar whose extra margin has already been removed.
        // Only take over a window that still reserves the whole navigation inset.
        if (adjusted.get() == null && ime.getApplicationInfo().targetSdkVersion < 35
                && LayoutRules.fitBehindHandle(nav, bar.getHeight(), params.bottomMargin,
                bar.getRootView().getHeight() - panel.getHeight())) {
            previousColor = window.getNavigationBarColor();
            previousContrast = window.isNavigationBarContrastEnforced();
            adjusted = new WeakReference<>(window);
            window.setDecorFitsSystemWindows(false);
        }
        if (adjusted.get() == window) keepNavigationTransparent(window);
    }

    private void keepNavigationTransparent(Window window) {
        // A skin change can set a new color while the gesture handle is visible.
        int color = window.getNavigationBarColor();
        if (color != Color.TRANSPARENT) {
            previousColor = color;
            window.setNavigationBarColor(Color.TRANSPARENT);
        }
        if (window.isNavigationBarContrastEnforced()) {
            window.setNavigationBarContrastEnforced(false);
        }
    }

    private void trackReservation(LinearLayout panel, View bar) {
        View candidates = panel.findViewById(android.R.id.candidatesArea);
        if (candidates == null || !(candidates.getParent() instanceof View full)
                || full.getParent() != panel
                || !(full.getLayoutParams() instanceof LinearLayout.LayoutParams params)) return;
        if (bar.getVisibility() == View.VISIBLE) {
            if (params.height > 0 && params.weight == 0 && reservedArea.get() != full) {
                reservedArea = new WeakReference<>(full);
            }
        } else if (bar.getVisibility() == View.GONE && reservedArea.get() == full) {
            // The MIUI plugin only shrinks this view. Without releasing its fixed
            // height every subsequent activation subtracts another bar.
            reservedArea.clear();
            if (params.height > 0 && params.weight == 0) {
                params.height = ViewGroup.LayoutParams.WRAP_CONTENT;
                full.setLayoutParams(params);
            }
        }
    }

    void restore() {
        Window window = adjusted.get();
        if (window == null) return;
        adjusted.clear();
        try {
            window.setDecorFitsSystemWindows(true);
            if (window.getNavigationBarColor() == Color.TRANSPARENT) {
                window.setNavigationBarColor(previousColor);
            }
            window.setNavigationBarContrastEnforced(previousContrast);
        } catch (RuntimeException | LinkageError ignored) {
            // A detached window may already have been destroyed.
        }
    }
}
