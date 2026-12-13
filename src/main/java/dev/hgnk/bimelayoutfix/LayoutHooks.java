package dev.hgnk.bimelayoutfix;

import android.inputmethodservice.InputMethodService;
import android.os.Handler;
import android.os.Looper;
import android.util.Log;
import android.view.View;
import android.view.ViewGroup;
import android.widget.FrameLayout;
import android.widget.LinearLayout;

import java.lang.reflect.Method;
import java.util.concurrent.CompletableFuture;

import io.github.libxposed.api.XposedInterface;
import io.github.libxposed.api.XposedInterface.HookHandle;

/** Per-process layout hooks. A failed layout correction must release the window. */
final class LayoutHooks {
    private final XposedInterface api;
    private final int barId;
    private final GestureBar gestureBar = new GestureBar();
    private final Method setMeasuredDimension;
    private boolean failed;
    private Class<?> measuredType;
    private HookHandle measureHook;

    LayoutHooks(XposedInterface api, int barId) throws NoSuchMethodException {
        this.api = api;
        this.barId = barId;
        setMeasuredDimension = View.class.getDeclaredMethod("setMeasuredDimension", int.class, int.class);
        setMeasuredDimension.setAccessible(true);
    }

    void install(ClassLoader loader, CompletableFuture<String> frame) throws ReflectiveOperationException {
        Class<?> ime = loader.loadClass(BaiduIme.SERVICE);
        Method insets = ime.getDeclaredMethod("onComputeInsets", InputMethodService.Insets.class);
        hookWindowInsets(insets);
        // On a cold start the first frame can be created before DEX indexing
        // finishes. Observe only the host's actual candidates view in that gap.
        HookHandle bootstrap = observeCandidates(loader, ime);
        Handler main = new Handler(Looper.getMainLooper());
        frame.thenAcceptAsync(name -> {
            if (name == null || failed) return;
            try {
                hookCandidateMeasure(loader.loadClass(name));
                if (bootstrap != null) bootstrap.unhook();
                Log.i("BaiduIMELayoutFix", "Layout hooks installed");
            } catch (ReflectiveOperationException | RuntimeException | LinkageError ex) {
                Log.i("BaiduIMELayoutFix", "Candidate resolution unavailable: " + ex.getClass().getSimpleName());
            }
        }, main::post);
    }

    private HookHandle observeCandidates(ClassLoader loader, Class<?> ime) {
        try {
            Method setter = InputMethodService.class.getDeclaredMethod("setCandidatesView", View.class);
            return api.hook(setter).intercept(chain -> {
                if (!failed && ime.isInstance(chain.getThisObject())
                        && chain.getArg(0) instanceof FrameLayout view
                        && view.getContext() == chain.getThisObject()
                        && view.getClass().getClassLoader() == loader
                        && view.getClass().getName().startsWith(BaiduIme.HOST)) {
                    try {
                        hookCandidateMeasure(view.getClass());
                    } catch (ReflectiveOperationException | RuntimeException | LinkageError ignored) {
                        // The structural result may still provide a valid target.
                    }
                }
                return chain.proceed();
            });
        } catch (ReflectiveOperationException | RuntimeException | LinkageError ex) {
            Log.i("BaiduIMELayoutFix", "Candidate bootstrap unavailable: " + ex.getClass().getSimpleName());
            return null;
        }
    }

    private synchronized void hookCandidateMeasure(Class<?> type) throws NoSuchMethodException {
        if (measuredType == type) return;
        if (!FrameLayout.class.isAssignableFrom(type)) throw new NoSuchMethodException("candidate frame");
        Method measure = type.getDeclaredMethod("onMeasure", int.class, int.class);
        HookHandle next = api.hook(measure).intercept(chain -> {
            Object result = chain.proceed();
            if (failed) return result;
            try {
                correctMeasure((View) chain.getThisObject(), (int) chain.getArg(1));
            } catch (ReflectiveOperationException | RuntimeException | LinkageError ex) {
                disable(ex);
            }
            return result;
        });
        if (measureHook != null) measureHook.unhook();
        measureHook = next;
        measuredType = type;
    }

    private void hookWindowInsets(Method insets) {
        api.hook(insets).intercept(chain -> {
            // Use the completed layout. Keep Baidu's insets and touch region intact.
            Object result = chain.proceed();
            if (failed) return result;
            try {
                gestureBar.update((InputMethodService) chain.getThisObject(), barId);
            } catch (RuntimeException | LinkageError ex) {
                disable(ex);
            }
            return result;
        });
    }

    private void disable(Throwable error) {
        failed = true;
        gestureBar.restore();
        Log.w("BaiduIMELayoutFix", "Layout fix unavailable: " + error.getClass().getSimpleName());
    }

    private void correctMeasure(View agent, int heightSpec) throws ReflectiveOperationException {
        if (!(agent.getContext() instanceof InputMethodService ime) || ime.isFullscreenMode()
                || !(agent.getParent() instanceof View candidates)
                || candidates.getId() != android.R.id.candidatesArea
                || !(candidates.getParent() instanceof LinearLayout full)
                || !(full.getParent() instanceof LinearLayout panel)
                || View.MeasureSpec.getMode(heightSpec) == View.MeasureSpec.UNSPECIFIED) return;

        View bar = panel.findViewById(barId);
        View keys = panel.findViewById(android.R.id.inputArea);
        if (!(bar instanceof ViewGroup group) || group.getChildCount() == 0
                || bar.getParent() != panel || bar.getVisibility() != View.VISIBLE
                || keys == null || keys.getParent() != panel || keys.getVisibility() != View.VISIBLE) return;

        int limit = View.MeasureSpec.getSize(heightSpec);
        if (LayoutRules.restoreCandidateHeight(gestureBar.candidateBudget(full, limit), limit,
                agent.getMeasuredHeightAndState(), keys.getMeasuredHeight())) {
            // Keep Baidu's own child measurement. Its onLayout recomputes the
            // visible and touchable insets from the corrected frame.
            setMeasuredDimension.invoke(agent, agent.getMeasuredWidthAndState(), limit);
        }
    }
}
