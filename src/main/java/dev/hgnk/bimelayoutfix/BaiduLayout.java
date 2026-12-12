package dev.hgnk.bimelayoutfix;

import android.annotation.SuppressLint;
import android.content.res.Resources;
import android.inputmethodservice.InputMethodService;
import android.util.Log;
import android.view.View;
import android.view.ViewGroup;
import android.widget.LinearLayout;

import java.lang.reflect.Method;

import io.github.libxposed.api.XposedModule;

/** Companion for an already enabled MIUI keyboard bar. Only hooks Baidu's UI. */
public final class BaiduLayout extends XposedModule {
    private static final String IME_PACKAGE = "com.baidu.input";
    private final GestureBar gestureBar = new GestureBar();
    private boolean mainProcess;
    private boolean failed;
    private int barId;
    private Method setMeasuredDimension;

    @Override
    public void onModuleLoaded(ModuleLoadedParam param) {
        mainProcess = IME_PACKAGE.equals(param.getProcessName());
    }

    // This private framework ID exists only on supported ROMs. It has no SDK constant.
    @SuppressLint("DiscouragedApi")
    private static int findSystemBarId() {
        return Resources.getSystem().getIdentifier("miui_bottom_area", "id", "android");
    }

    @Override
    public void onPackageReady(PackageReadyParam param) {
        if (!mainProcess || !param.isFirstPackage() || !IME_PACKAGE.equals(param.getPackageName())) {
            return;
        }
        try {
            barId = findSystemBarId();
            if (barId == 0) return;
            ClassLoader loader = param.getClassLoader();
            Method measure = loader.loadClass(IME_PACKAGE + ".ime.keymap.CandFrameAgent")
                    .getDeclaredMethod("onMeasure", int.class, int.class);
            Method insets = loader.loadClass(IME_PACKAGE + ".ImeService")
                    .getDeclaredMethod("onComputeInsets", InputMethodService.Insets.class);
            setMeasuredDimension = View.class.getDeclaredMethod(
                    "setMeasuredDimension", int.class, int.class);
            setMeasuredDimension.setAccessible(true);
            hookCandidateMeasure(measure);
            hookWindowInsets(insets);
        } catch (ReflectiveOperationException | RuntimeException | LinkageError ex) {
            disable(ex);
        }
    }

    private void hookCandidateMeasure(Method measure) {
        hook(measure).intercept(chain -> {
            Object result = chain.proceed();
            if (failed) return result;
            try {
                correctMeasure((View) chain.getThisObject(), (int) chain.getArg(1));
            } catch (ReflectiveOperationException | RuntimeException | LinkageError ex) {
                disable(ex);
            }
            return result;
        });
    }

    private void hookWindowInsets(Method insets) {
        hook(insets).intercept(chain -> {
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
        if (LayoutRules.restoreCandidateHeight(full.getLayoutParams().height, limit,
                agent.getMeasuredHeightAndState(), keys.getMeasuredHeight())) {
            // Keep Baidu's own child measurement. Its onLayout recomputes the
            // visible and touchable insets from the corrected frame.
            setMeasuredDimension.invoke(agent, agent.getMeasuredWidthAndState(), limit);
        }
    }
}
