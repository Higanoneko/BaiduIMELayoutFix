package dev.hgnk.bimelayoutfix;

import android.content.Context;
import android.net.Uri;
import android.util.Log;
import android.view.inputmethod.InputConnection;

import java.lang.reflect.Method;

import io.github.libxposed.api.XposedInterface;
import io.github.libxposed.api.XposedInterface.Chain;

/** Expose the plugin's existing image path only together with its Glide fix. */
final class ImageHooks {
    static final String CAPABILITY = "is_support_miui_super_clipboard";

    private ImageHooks() {}

    static boolean install(XposedInterface api, ClassLoader loader, PluginTargets names, boolean verified)
            throws ReflectiveOperationException {
        Class<?> util = loader.loadClass(names.util());
        Class<?> manager = loader.loadClass(names.manager());
        if (util.getClassLoader() != loader || manager.getClassLoader() != loader) return false;
        Method supportsUri = manager.getDeclaredMethod(names.supportsUri());
        Method commit = manager.getDeclaredMethod(names.commit(),
                InputConnection.class, Uri.class, String.class);
        Method metadata = util.getDeclaredMethod(names.metadata(), Context.class, String.class);
        if (supportsUri.getReturnType() != boolean.class || commit.getReturnType() != boolean.class
                || metadata.getReturnType() != boolean.class) return false;

        Method initializeGlide = ThumbnailManifest.initializer(loader, names.glide(), names.initialize());
        ThumbnailManifest.Visibility visibility = new ThumbnailManifest.Visibility(verified);
        HookBatch.install(api, hooks -> {
            hooks.on(initializeGlide, ImageHooks::initialize);
            hooks.on(metadata, chain -> capability(chain, visibility));
        });
        return true;
    }

    private static Object initialize(Chain chain) throws Throwable {
        if (!(chain.getArg(0) instanceof Context context)) return chain.proceed();
        Context app = context.getApplicationContext();
        if (app == null || !BaiduIme.PACKAGE.equals(app.getPackageName())) return chain.proceed();
        try (ThumbnailManifest scope = new ThumbnailManifest(app)) {
            return chain.proceed(new Object[]{scope, chain.getArg(1)});
        }
    }

    private static Object capability(Chain chain, ThumbnailManifest.Visibility visibility) throws Throwable {
        Object key = chain.getArg(1);
        if (CAPABILITY.equals(key) && chain.getArg(0) instanceof Context context) {
            try {
                if (supports(context.getPackageName(), key) && visibility.check(context)) return true;
            } catch (RuntimeException | LinkageError ex) {
                Log.i("BaiduIMELayoutFix", "Plugin visibility unavailable: " + ex.getClass().getSimpleName());
            }
        }
        return chain.proceed();
    }

    static boolean supports(String packageName, Object key) {
        return CAPABILITY.equals(key) && BaiduIme.PACKAGE.equals(packageName);
    }
}
