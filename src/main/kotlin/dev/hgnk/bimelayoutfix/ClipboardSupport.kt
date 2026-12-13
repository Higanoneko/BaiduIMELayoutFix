package dev.hgnk.bimelayoutfix

import android.annotation.SuppressLint
import android.content.Context
import android.content.pm.PackageManager
import android.util.Log
import io.github.libxposed.api.XposedInterface
import java.util.Collections
import java.util.WeakHashMap

/** Observe the MIUI loader once per process without pinning old plugin classes. */
internal class ClipboardSupport(private val api: XposedInterface, private val targets: TargetStore) {
    private val installed = Collections.newSetFromMap(WeakHashMap<ClassLoader, Boolean>())
    private var quickPasteStarted = false
    private var warming = false
    @Volatile private var verifiedPath: String? = null

    @SuppressLint("PrivateApi") // No SDK callback supplies the MIUI plugin loader.
    fun install(loader: ClassLoader) {
        val prefix = "android.inputmethodservice."
        val injector = loader.loadClass(prefix + "InputMethodServiceInjector")
        if (injector.getDeclaredMethod("getClipItemImgType").returnType != String::class.java) return
        val load = loader.loadClass(prefix + "InputMethodModuleManager")
            .getDeclaredMethod("loadDex", ClassLoader::class.java, String::class.java)
        api.hook(load).intercept { chain ->
            val result = chain.proceed()
            optional("MIUI image support") {
                val plugin = chain.getArg(0) as? ClassLoader
                val apk = chain.getArg(1) as? String
                if (plugin != null && !apk.isNullOrEmpty()) attach(plugin, loader, apk)
            }
            result
        }
        val create = loader.loadClass(BaiduIme.SERVICE).getDeclaredMethod("onCreate")
        api.hook(create).intercept { chain ->
            if (!warming) optional("Plugin prewarm") {
                val app = (chain.thisObject as? Context)?.applicationContext ?: return@optional
                warming = true
                Thread({ prewarm(app) }, "BimePluginDex").start()
            }
            chain.proceed()
        }
    }

    private fun prewarm(app: Context) {
        optional {
            val info = app.packageManager.getApplicationInfo(
                ThumbnailManifest.PLUGIN_PACKAGE, PackageManager.ApplicationInfoFlags.of(0),
            )
            if (info.packageName != ThumbnailManifest.PLUGIN_PACKAGE) return
            verifiedPath = info.sourceDir
            targets.plugin(info.sourceDir)
        }
    }

    @Synchronized
    private fun attach(loader: ClassLoader, host: ClassLoader, apk: String) {
        if (loader in installed) return
        if (!quickPasteStarted) {
            quickPasteStarted = true
            optional("Quick paste") { QuickPaste.installWhenReady(api, host, targets.paste) }
        }
        if (ImageHooks.install(api, loader, targets.plugin(apk), apk == verifiedPath)) {
            installed.add(loader)
            Log.i(TAG, "MIUI image hooks installed")
        }
    }
}
