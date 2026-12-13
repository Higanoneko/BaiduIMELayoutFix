package dev.hgnk.bimelayoutfix;

import android.content.Context;
import android.content.res.Resources;
import android.os.Looper;
import android.view.ContextThemeWrapper;
import android.view.LayoutInflater;
import android.view.View;
import android.widget.FrameLayout;
import android.widget.LinearLayout;

import dalvik.system.PathClassLoader;

/** Standalone Android framework checks. This class is never packaged in the APK. */
public final class DeviceChecks {
    private static final int MATCH = -1;
    private static final int WRAP = -2;

    @SuppressWarnings("deprecation")
    public static void main(String[] args) {
        try {
            Looper.prepareMainLooper();
            Class<?> thread = Class.forName("android.app.ActivityThread");
            Object vm = thread.getMethod("systemMain").invoke(null);
            Context root = (Context) thread.getMethod("getSystemContext").invoke(vm);
            Context ctx = new ContextThemeWrapper(root, android.R.style.Theme_Material_Light_NoActionBar);
            checkPanel(ctx);
            GlassCheck.run(ctx);
            PasteCheck.run(ctx);
            if (args.length == 1) {
                ClassLoader plugin = new PathClassLoader(args[0], ClassLoader.getSystemClassLoader());
                GlassNightCheck.run(ctx, plugin);
                ImageCheck.run(ctx, plugin);
            }
            System.exit(0);
        } catch (Throwable t) {
            t.printStackTrace();
            System.exit(1);
        }
    }

    static final class Scene {
        final FrameLayout root;
        final LinearLayout panel, full;
        final FrameLayout keys, bar, candidates;
        final View keyContent, barContent, hint, agent;
        final LinearLayout.LayoutParams params;
        final PanelSpace space = new PanelSpace();
        int keyHeight;

        Scene(Context c) {
            root = new FrameLayout(c);
            int layout = Resources.getSystem().getIdentifier("input_method", "layout", "android");
            panel = (LinearLayout) LayoutInflater.from(c).inflate(layout, root, false);
            root.addView(panel, MATCH, MATCH);
            candidates = panel.findViewById(android.R.id.candidatesArea);
            full = (LinearLayout) candidates.getParent();
            keys = panel.findViewById(android.R.id.inputArea);
            bar = panel.findViewById(Resources.getSystem().getIdentifier("miui_bottom_area", "id", "android"));
            params = (LinearLayout.LayoutParams) full.getLayoutParams();
            candidates.setVisibility(View.VISIBLE);
            keys.setVisibility(View.VISIBLE);
            bar.setVisibility(View.VISIBLE);
            keyContent = new View(c);
            barContent = new View(c);
            keys.addView(keyContent, MATCH, 718);
            bar.addView(barContent, MATCH, 165);
            agent = new View(c) {
                @Override protected void onMeasure(int w, int h) {
                    int cap = MeasureSpec.getSize(h);
                    // Simulate the standard IME subtracting the keymap a second time.
                    int result = cap - keyHeight;
                    if (LayoutRules.restoreCandidateHeight(space.candidateBudget(full, cap),
                            cap, result, keys.getMeasuredHeight())) result = cap;
                    setMeasuredDimension(MeasureSpec.getSize(w), result);
                }
            };
            candidates.addView(agent, MATCH, WRAP);
            FrameLayout popup = new FrameLayout(c);
            root.addView(popup, MATCH, MATCH);
            hint = new View(c);
            popup.addView(hint, MATCH, 0);
            params.height = 1339;
            params.weight = 0;
            full.setLayoutParams(params);
        }

        void measure(int h, int key, int b, int margin, int overlay, boolean exact) {
            keyHeight = key;
            keyContent.getLayoutParams().height = key;
            barContent.getLayoutParams().height = b;
            ((LinearLayout.LayoutParams) bar.getLayoutParams()).bottomMargin = margin;
            hint.getLayoutParams().height = overlay;
            keyContent.requestLayout();
            barContent.requestLayout();
            hint.requestLayout();
            agent.requestLayout();
            int mode = exact ? View.MeasureSpec.EXACTLY : View.MeasureSpec.AT_MOST;
            root.measure(View.MeasureSpec.makeMeasureSpec(1208, View.MeasureSpec.EXACTLY),
                    View.MeasureSpec.makeMeasureSpec(h, mode));
            root.layout(0, 0, root.getMeasuredWidth(), root.getMeasuredHeight());
        }

        void reconcile() {
            space.update(panel, bar);
        }

        int gap() { return panel.getHeight() - bar.getBottom(); }

        void check(boolean ok, String label) {
            if (!ok) throw new AssertionError(label + " panel=" + panel.getHeight()
                    + " full=" + full.getHeight() + " agent=" + agent.getHeight()
                    + " keys=" + keys.getHeight() + " bar=" + bar.getHeight() + " gap=" + gap()
                    + " height=" + params.height + " weight=" + params.weight);
        }
    }

    static void checkPanel(Context ctx) {
        Scene s = new Scene(ctx);
        s.measure(2480, 718, 165, 0, 2480, false);
        s.check(s.gap() == 258, "fixed-height control");
        s.measure(2480, 718, 165, 0, 0, false);
        s.reconcile();
        s.check(s.params.height == 0 && s.params.weight == 1f, "adopt docked stack");
        int count = 0;
        for (int h : new int[]{1555, 2136, 2480, 2880})
        for (int k : new int[]{480, 571, 699, 718, 789, 931, 1194, 1239, 1432})
        for (int b : new int[]{96, 165, 199})
        for (int m : new int[]{0, 127})
        for (boolean exact : new boolean[]{false, true})
        for (int overlay : new int[]{0, 128, h - 200, h}) {
            if (h < k + b + m + 2) continue;
            s.measure(h, k, b, m, overlay, exact);
            // Assert before the next insets callback could mask a stale frame.
            s.check(s.panel.getHeight() == s.root.getHeight() && s.gap() == m
                    && s.full.getHeight() == s.agent.getHeight() && s.full.getBottom() == s.keys.getTop()
                    && s.keys.getHeight() == k && s.keys.getBottom() == s.bar.getTop()
                    && s.bar.getHeight() == b, "case " + count);
            s.reconcile();
            s.check(s.params.height == 0 && s.params.weight == 1f && !s.full.isLayoutRequested(),
                    "unnecessary re-layout");
            count++;
        }
        System.out.println("PASS fixed control + " + count + " panel combinations");

        s.bar.setVisibility(View.GONE);
        s.reconcile();
        s.check(s.params.height == WRAP && s.params.weight == 0, "hide");
        s.bar.setVisibility(View.VISIBLE);
        s.params.height = 1339;
        s.measure(2480, 789, 165, 0, 0, false);
        s.reconcile();
        s.check(s.params.weight == 1f, "show");
        s.measure(2480, 1, 165, 0, 0, true);
        s.reconcile();
        s.check(s.params.height == WRAP && s.params.weight == 0, "floating sentinel");

        Scene foreign = new Scene(ctx);
        foreign.params.height = 0;
        foreign.params.weight = 1;
        foreign.reconcile();
        foreign.check(foreign.space.candidateBudget(foreign.full, 1339) != 1339, "foreign weight");
        foreign.space.release();
        foreign.check(foreign.params.weight == 1f, "leave framework weight alone");

        Scene fallback = new Scene(ctx);
        fallback.panel.setWeightSum(2);
        fallback.measure(2480, 789, 165, 0, 2480, false);
        fallback.reconcile();
        fallback.check(fallback.params.height == 1526 && fallback.params.weight == 0, "fixed fallback");
        fallback.measure(2480, 789, 165, 0, 2480, false);
        fallback.reconcile();
        fallback.check(!fallback.full.isLayoutRequested() && fallback.gap() == 0, "stable fallback");

        Scene changed = new Scene(ctx);
        changed.measure(2480, 789, 165, 0, 0, false);
        changed.reconcile();
        changed.panel.setWeightSum(2);
        changed.measure(2480, 789, 165, 0, 2480, true);
        changed.check(changed.gap() > 0, "partial allocation control");
        changed.reconcile();
        changed.check(changed.params.height == 1526 && changed.params.weight == 0,
                "recover from partial allocation");
        changed.panel.setWeightSum(1);
        changed.measure(2480, 789, 165, 0, 2480, true);
        changed.reconcile();
        changed.check(changed.gap() == 0 && changed.params.weight == 0
                && !changed.full.isLayoutRequested(), "do not retry failed weight");
        changed.bar.setVisibility(View.GONE);
        changed.reconcile();
        changed.check(changed.params.height == WRAP, "release fixed fallback");

        Scene other = new Scene(ctx);
        other.panel.addView(new View(ctx), MATCH, 32);
        other.measure(2480, 789, 165, 0, 2480, false);
        other.reconcile();
        other.check(other.params.height == 1339 && other.params.weight == 0, "extra child");
        System.out.println("PASS hide, re-enable, floating, foreign weight, fallback, extra child");
    }
}
