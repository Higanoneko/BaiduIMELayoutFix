package dev.hgnk.bimelayoutfix

import android.annotation.SuppressLint
import android.content.res.Resources
import io.github.libxposed.api.XposedModule
import io.github.libxposed.api.XposedModuleInterface.ModuleLoadedParam
import io.github.libxposed.api.XposedModuleInterface.PackageReadyParam

/** The module never enables the vendor bar. Each feature can fail independently. */
class BaiduLayout : XposedModule() {
    private var mainProcess = false

    override fun onModuleLoaded(param: ModuleLoadedParam) {
        mainProcess = param.processName == BaiduIme.PACKAGE
    }

    @SuppressLint("DiscouragedApi") // Vendor resource without an SDK constant.
    override fun onPackageReady(param: PackageReadyParam) {
        if (!mainProcess || !param.isFirstPackage || param.packageName != BaiduIme.PACKAGE) return
        val barId = Resources.getSystem().getIdentifier("miui_bottom_area", "id", "android")
        if (barId == 0) return

        val loader = param.classLoader
        optional("Glass hook") { GlassHook.install(this, loader, barId) }
        val targets = TargetStore(param.applicationInfo)
        targets.start()
        optional("MIUI image support") { ClipboardSupport(this, targets).install(loader) }
        optional("Layout") { LayoutHooks(this, barId).install(loader, targets.frame) }
    }
}
