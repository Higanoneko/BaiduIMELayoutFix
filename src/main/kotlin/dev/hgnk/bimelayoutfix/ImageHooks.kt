package dev.hgnk.bimelayoutfix

import android.content.Context
import android.net.Uri
import android.view.inputmethod.InputConnection
import io.github.libxposed.api.XposedInterface
import io.github.libxposed.api.XposedInterface.Chain

/** Expose the plugin's existing image path only together with its Glide fix. */
internal object ImageHooks {
    const val CAPABILITY = "is_support_miui_super_clipboard"

    fun install(api: XposedInterface, loader: ClassLoader, names: PluginTargets, verified: Boolean): Boolean {
        val util = loader.loadClass(names.util)
        val manager = loader.loadClass(names.manager)
        if (util.classLoader !== loader || manager.classLoader !== loader) return false
        val supportsUri = manager.getDeclaredMethod(names.supportsUri)
        val commit = manager.getDeclaredMethod(
            names.commit, InputConnection::class.java, Uri::class.java, String::class.java,
        )
        val metadata = util.getDeclaredMethod(names.metadata, Context::class.java, String::class.java)
        if (supportsUri.returnType != java.lang.Boolean.TYPE || commit.returnType != java.lang.Boolean.TYPE ||
            metadata.returnType != java.lang.Boolean.TYPE) return false

        val initialize = ThumbnailManifest.initializer(loader, names.glide, names.initialize)
        val visibility = ThumbnailManifest.Visibility(verified)
        HookBatch.install(api) { hooks ->
            hooks.on(initialize, ::initializeGlide)
            hooks.on(metadata) { chain -> capability(chain, visibility) }
        }
        return true
    }

    private fun initializeGlide(chain: Chain): Any? {
        val app = (chain.getArg(0) as? Context)?.applicationContext
        if (app == null || app.packageName != BaiduIme.PACKAGE) return chain.proceed()
        return ThumbnailManifest(app).use { scope -> chain.proceed(arrayOf(scope, chain.getArg(1))) }
    }

    private fun capability(chain: Chain, visibility: ThumbnailManifest.Visibility): Any? {
        val key = chain.getArg(1)
        val context = chain.getArg(0) as? Context
        if (key == CAPABILITY && context != null) {
            val allowed = optional("Plugin visibility") {
                supports(context.packageName, key) && visibility.check(context)
            }
            if (allowed == true) return true
        }
        return chain.proceed()
    }

    @JvmStatic
    fun supports(packageName: String?, key: Any?) = CAPABILITY == key && packageName == BaiduIme.PACKAGE
}
