package dev.hgnk.bimelayoutfix;


import android.content.Context;
import android.content.ContextWrapper;
import android.content.pm.PackageManager;

import java.lang.reflect.Method;
import java.lang.reflect.Modifier;

/** Keep the bottom plugin's Glide manifest discovery separate from Baidu's Glide. */
final class ThumbnailManifest extends ContextWrapper implements AutoCloseable {
    static final String PLUGIN_PACKAGE = "com.miui.phrase";
    private boolean pending = true;

    static Method initializer(ClassLoader plugin, String owner, String name) throws ReflectiveOperationException {
        Class<?> glide = plugin.loadClass(owner);
        Class<?> generated = plugin.loadClass("com.bumptech.glide.GeneratedAppGlideModule");
        Method init = glide.getDeclaredMethod(name, Context.class, generated);
        if (glide.getClassLoader() != plugin || generated.getClassLoader() != plugin
                || init.getReturnType() != void.class || !Modifier.isStatic(init.getModifiers())) {
            throw new NoSuchMethodException("Unsupported plugin Glide initializer");
        }
        return init;
    }

    // Cache a successful package lookup per plugin, never a Context or ApplicationInfo.
    static final class Visibility {
        private volatile boolean visible;

        Visibility(boolean verified) {
            visible = verified;
        }

        boolean check(Context host) {
            return visible || resolve(host);
        }

        private synchronized boolean resolve(Context host) {
            if (visible) return true;
            try {
                PackageManager pm = host.getPackageManager();
                visible = PLUGIN_PACKAGE.equals(pm.getApplicationInfo(PLUGIN_PACKAGE,
                        PackageManager.ApplicationInfoFlags.of(0)).packageName);
                return visible;
            } catch (PackageManager.NameNotFoundException ignored) {
                return false;
            }
        }
    }

    ThumbnailManifest(Context application) {
        super(application);
    }

    @Override public Context getApplicationContext() {
        return pending ? this : super.getApplicationContext();
    }

    @Override public String getPackageName() {
        // In this initializer the first package name is used exclusively for
        // getApplicationInfo(GET_META_DATA). Drop the override before any cache,
        // resource, callback or content request can retain the initialization context.
        if (pending) {
            pending = false;
            return PLUGIN_PACKAGE;
        }
        return super.getPackageName();
    }

    @Override public void close() {
        pending = false;
    }
}
