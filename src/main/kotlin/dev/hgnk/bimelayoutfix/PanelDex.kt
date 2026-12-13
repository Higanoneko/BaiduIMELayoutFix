package dev.hgnk.bimelayoutfix

import dev.hgnk.bimelayoutfix.DexNames.only
import org.luckypray.dexkit.DexKitBridge
import org.luckypray.dexkit.result.MethodData
import java.lang.reflect.Modifier

/** Cross-check Android entry points and call sites, including the plugin's private Glide. */
internal object PanelDex {
    private const val SET_CANDIDATES =
        "Landroid/inputmethodservice/InputMethodService;->setCandidatesView(Landroid/view/View;)V"
    private const val PLUGIN = "com.miui.inputmethod"
    private const val COMMIT = "(Landroid/view/inputmethod/InputConnection;Landroid/net/Uri;Ljava/lang/String;)Z"
    private const val INIT = "(Landroid/content/Context;Lcom/bumptech/glide/GeneratedAppGlideModule;)V"
    private const val APPLICATION_INFO =
        "Landroid/content/pm/PackageManager;->getApplicationInfo(Ljava/lang/String;I)Landroid/content/pm/ApplicationInfo;"
    private const val PACKAGE_NAME = "Landroid/content/Context;->getPackageName()Ljava/lang/String;"

    fun candidate(dex: DexKitBridge): String {
        val factories = dex.findMethod {
            matcher {
                declaredClass(BaiduIme.SERVICE)
                addInvoke(SET_CANDIDATES)
            }
        }
        val matches = mutableSetOf<String>()
        for (factory in factories) {
            for (call in factory.invokes) {
                if (!call.descriptor.endsWith("-><init>(Lcom/baidu/input/ImeService;)V") ||
                    !call.className.startsWith(BaiduIme.HOST)) continue
                val owner = call.className.replace('.', '/')
                val measure = dex.getMethodData("L$owner;->onMeasure(II)V") ?: continue
                if (measure.calls("Landroid/widget/FrameLayout;->onMeasure(II)V") &&
                    measure.calls("Landroid/view/View;->setMeasuredDimension(II)V") &&
                    measure.calls("Landroid/inputmethodservice/InputMethodService;->isFullscreenMode()Z")) {
                    matches.add(call.className)
                }
            }
        }
        return only("candidate frame", matches)
    }

    private fun MethodData.calls(target: String) = invokes.any { it.descriptor == target }

    // A call may reference a definition in a different DEX.
    private fun DexKitBridge.definition(call: MethodData) =
        checkNotNull(getMethodData(call.descriptor)) { "missing plugin method" }

    fun plugin(apk: String): PluginTargets {
        System.loadLibrary("dexkit")
        return DexKitBridge.create(apk).use { dex ->
            dex.setThreadNum(2)
            plugin(dex)
        }
    }

    private fun plugin(dex: DexKitBridge): PluginTargets {
        val producers = dex.findMethod {
            searchPackages(PLUGIN)
            matcher { usingStrings(ImageHooks.CAPABILITY) }
        }
        val owner = only("clipboard initialization", producers.toSet())
        val manager = owner.className
        val capabilities = mutableSetOf<MethodData>()
        val uri = mutableSetOf<MethodData>()
        for (call in owner.invokes) {
            if (call.className.startsWith("$PLUGIN.") &&
                call.descriptor.endsWith("(Landroid/content/Context;Ljava/lang/String;)Z")) {
                val test = dex.definition(call)
                if (test.calls(APPLICATION_INFO)) capabilities.add(test)
            }
            if (call.className != manager || !call.descriptor.endsWith("()Z")) continue
            val test = dex.definition(call)
            if (test.invokes.any { next ->
                    next.className == manager && next.descriptor.endsWith("()Z") &&
                        "getClipItemImgType" in dex.definition(next).usingStrings
                }) uri.add(test)
        }
        val commits = checkNotNull(dex.getClassData(manager)).methods.filterTo(mutableSetOf()) {
            it.descriptor.endsWith(COMMIT) && it.calls(
                "Landroid/view/inputmethod/InputConnection;->commitContent" +
                    "(Landroid/view/inputmethod/InputContentInfo;ILandroid/os/Bundle;)Z"
            )
        }
        val meta = only("capability", capabilities)
        val glide = glide(dex)
        return PluginTargets(
            manager, only("URI support", uri).name, only("file submission", commits).name,
            meta.className, meta.name, glide.className, glide.name,
        )
    }

    private fun glide(dex: DexKitBridge): MethodData {
        val methods = dex.findMethod {
            searchPackages("com.bumptech.glide")
            matcher { usingStrings("ManifestParser", "GlideModule") }
        }
        val hits = methods.filterTo(mutableSetOf()) {
            Modifier.isStatic(it.modifiers) && it.descriptor.endsWith(INIT) && it.readsManifestFirst()
        }
        return only("Glide manifest", hits)
    }

    // The one-shot wrapper is safe only if the first package name goes straight to the manifest read.
    private fun MethodData.readsManifestFirst(): Boolean {
        val calls = invokes
        val index = calls.indexOfFirst { it.descriptor == PACKAGE_NAME || it.descriptor == APPLICATION_INFO }
        return index >= 0 && calls[index].descriptor == PACKAGE_NAME &&
            calls.getOrNull(index + 1)?.descriptor == APPLICATION_INFO
    }
}
