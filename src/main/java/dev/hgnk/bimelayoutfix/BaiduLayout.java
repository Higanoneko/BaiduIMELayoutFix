package dev.hgnk.bimelayoutfix;

import android.annotation.SuppressLint;
import android.content.res.Resources;
import android.util.Log;

import io.github.libxposed.api.XposedModule;

/** Process gate and feature wiring. The system bar must already be enabled. */
public final class BaiduLayout extends XposedModule {
    private boolean mainProcess;

    @Override
    public void onModuleLoaded(ModuleLoadedParam param) {
        mainProcess = BaiduIme.PACKAGE.equals(param.getProcessName());
    }

    @Override
    @SuppressLint("DiscouragedApi") // Vendor resource without an SDK constant.
    public void onPackageReady(PackageReadyParam param) {
        if (!mainProcess || !param.isFirstPackage() || !BaiduIme.PACKAGE.equals(param.getPackageName())) {
            return;
        }
        try {
            int barId = Resources.getSystem().getIdentifier("miui_bottom_area", "id", "android");
            if (barId == 0) return;
            ClassLoader loader = param.getClassLoader();
            TargetStore targets = new TargetStore(param.getApplicationInfo());
            targets.start();
            new ClipboardSupport(this, targets).install(loader);
            new LayoutHooks(this, barId).install(loader, targets.frame);
        } catch (ReflectiveOperationException | RuntimeException | LinkageError ex) {
            Log.w("BaiduIMELayoutFix", "Module setup incomplete: " + ex.getClass().getSimpleName());
        }
    }
}
