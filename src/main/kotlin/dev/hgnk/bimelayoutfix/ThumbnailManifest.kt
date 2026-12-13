package dev.hgnk.bimelayoutfix

import android.content.Context
import android.content.ContextWrapper
import android.content.pm.PackageManager
import java.lang.reflect.Method
import java.lang.reflect.Modifier

/** One-shot manifest lookup for the plugin's private Glide. Only wrap the application context. */
internal class ThumbnailManifest(application: Context) : ContextWrapper(application), AutoCloseable {
    private var pending = true

    override fun getApplicationContext(): Context = if (pending) this else super.getApplicationContext()

    override fun getPackageName(): String {
        if (!pending) return super.getPackageName()
        pending = false
        return PLUGIN_PACKAGE
    }

    override fun close() {
        pending = false
    }

    /** Cache success per plugin, never the Context or ApplicationInfo. */
    class Visibility(verified: Boolean) {
        @Volatile private var visible = verified

        fun check(host: Context) = visible || resolve(host)

        @Synchronized
        private fun resolve(host: Context): Boolean {
            if (visible) return true
            return try {
                val info = host.packageManager.getApplicationInfo(PLUGIN_PACKAGE, PackageManager.ApplicationInfoFlags.of(0))
                visible = info.packageName == PLUGIN_PACKAGE
                visible
            } catch (_: PackageManager.NameNotFoundException) {
                false
            }
        }
    }

    companion object {
        const val PLUGIN_PACKAGE = "com.miui.phrase"

        @JvmStatic
        fun initializer(plugin: ClassLoader, owner: String, name: String): Method {
            val glide = plugin.loadClass(owner)
            val generated = plugin.loadClass("com.bumptech.glide.GeneratedAppGlideModule")
            val init = glide.getDeclaredMethod(name, Context::class.java, generated)
            if (glide.classLoader !== plugin || generated.classLoader !== plugin ||
                init.returnType != Void.TYPE || !Modifier.isStatic(init.modifiers)) {
                throw NoSuchMethodException("Unsupported plugin Glide initializer")
            }
            return init
        }
    }
}
