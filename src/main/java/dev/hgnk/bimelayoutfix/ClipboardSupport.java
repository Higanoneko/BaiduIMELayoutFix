package dev.hgnk.bimelayoutfix;

import android.annotation.SuppressLint;
import android.content.Context;
import android.content.pm.ApplicationInfo;
import android.content.pm.PackageManager;
import android.util.Log;

import java.lang.reflect.Method;
import java.util.Collections;
import java.util.Set;
import java.util.WeakHashMap;

import io.github.libxposed.api.XposedInterface;

/** Observe the MIUI loader once per process and prepare each plugin instance. */
final class ClipboardSupport {
    private static final String PREFIX = "android.inputmethodservice.";
    private final XposedInterface module;
    private final TargetStore targets;
    // The framework can replace the plugin loader. Never pin old plugin classes here.
    private final Set<ClassLoader> installed = Collections.newSetFromMap(new WeakHashMap<>());
    private boolean quickPasteStarted;
    private boolean warming;
    private volatile String verifiedPath;

    ClipboardSupport(XposedInterface module, TargetStore targets) {
        this.module = module;
        this.targets = targets;
    }

    // Vendor-only entry points. No public SDK callback supplies this plugin loader.
    // Missing or inaccessible APIs leave the layout hooks independent.
    @SuppressLint("PrivateApi")
    void install(ClassLoader loader) {
        try {
            if (loader.loadClass(PREFIX + "InputMethodServiceInjector")
                    .getDeclaredMethod("getClipItemImgType").getReturnType() != String.class) return;
            Method load = loader.loadClass(PREFIX + "InputMethodModuleManager")
                    .getDeclaredMethod("loadDex", ClassLoader.class, String.class);
            module.hook(load).intercept(chain -> {
                // The framework has already chosen to load the bottom plugin.
                // Wait for its own loader, before addMiuiBottomView initializes it.
                Object result = chain.proceed();
                try {
                    if (chain.getArg(0) instanceof ClassLoader plugin
                            && chain.getArg(1) instanceof String apk && !apk.isEmpty()) {
                        attach(plugin, loader, apk);
                    }
                } catch (ReflectiveOperationException | RuntimeException | LinkageError ex) {
                    unavailable(ex);
                }
                return result;
            });
            Method create = loader.loadClass(BaiduIme.SERVICE)
                    .getDeclaredMethod("onCreate");
            module.hook(create).intercept(chain -> {
                if (!warming && chain.getThisObject() instanceof Context ime) {
                    warming = true;
                    Context app = ime.getApplicationContext();
                    if (app != null) new Thread(() -> prewarm(app), "BimePluginDex").start();
                }
                return chain.proceed();
            });
        } catch (ReflectiveOperationException | RuntimeException | LinkageError ex) {
            unavailable(ex);
        }
    }

    private void prewarm(Context app) {
        try {
            ApplicationInfo info = app.getPackageManager().getApplicationInfo(ThumbnailManifest.PLUGIN_PACKAGE,
                    PackageManager.ApplicationInfoFlags.of(0));
            if (!ThumbnailManifest.PLUGIN_PACKAGE.equals(info.packageName)) return;
            verifiedPath = info.sourceDir;
            targets.plugin(info.sourceDir);
        } catch (PackageManager.NameNotFoundException | RuntimeException | LinkageError ignored) {
            // loadDex supplies the actual plugin path even if prewarming is unavailable.
        }
    }

    private synchronized void attach(ClassLoader loader, ClassLoader host, String apk)
            throws ReflectiveOperationException {
        if (installed.contains(loader)) return;
        if (!quickPasteStarted) {
            quickPasteStarted = true;
            try {
                QuickPaste.installWhenReady(module, host, targets.paste);
            } catch (RuntimeException | LinkageError ex) {
                Log.i("BaiduIMELayoutFix", "Quick paste unavailable: " + ex.getClass().getSimpleName());
            }
        }
        if (ImageHooks.install(module, loader, targets.plugin(apk), apk.equals(verifiedPath))) {
            installed.add(loader);
            Log.i("BaiduIMELayoutFix", "MIUI image hooks installed");
        }
    }

    private static void unavailable(Throwable ex) {
        Log.i("BaiduIMELayoutFix", "MIUI image support unavailable: " + ex.getClass().getSimpleName());
    }
}
