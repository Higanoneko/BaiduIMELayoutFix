package dev.hgnk.bimelayoutfix

import android.inputmethodservice.InputMethodService
import android.os.Handler
import android.os.Looper
import android.util.Log
import android.view.View
import android.view.ViewGroup
import android.widget.FrameLayout
import android.widget.LinearLayout
import io.github.libxposed.api.XposedInterface
import io.github.libxposed.api.XposedInterface.HookHandle
import java.util.concurrent.CompletableFuture

/** Per-process layout hooks. A failed layout correction must release the window. */
internal class LayoutHooks(private val api: XposedInterface, private val barId: Int) {
    private val gestureBar = GestureBar()
    private val setMeasuredDimension = View::class.java
        .getDeclaredMethod("setMeasuredDimension", Integer.TYPE, Integer.TYPE).apply { isAccessible = true }
    private var failed = false
    private var measuredType: Class<*>? = null
    private var measureHook: HookHandle? = null

    fun install(loader: ClassLoader, frame: CompletableFuture<String?>) {
        val ime = loader.loadClass(BaiduIme.SERVICE)
        val insets = ime.getDeclaredMethod("onComputeInsets", InputMethodService.Insets::class.java)
        api.hook(insets).intercept { chain ->
            // Keep Baidu's completed insets and touch region intact.
            val result = chain.proceed()
            optional { GlassHook.afterLayout() }
            if (!failed) guarded(::disable) { gestureBar.update(chain.thisObject as InputMethodService, barId) }
            result
        }
        val bootstrap = observeCandidates(loader, ime)
        val main = Handler(Looper.getMainLooper())
        frame.thenAcceptAsync({ name ->
            if (name != null && !failed) optional("Candidate resolution") {
                hookCandidateMeasure(loader.loadClass(name))
                bootstrap?.unhook()
                Log.i(TAG, "Layout hooks installed")
            }
        }, main::post)
    }

    // On a cold start the first frame may be created while DexKit is still indexing.
    private fun observeCandidates(loader: ClassLoader, ime: Class<*>) = optional("Candidate bootstrap") {
        val setter = InputMethodService::class.java.getDeclaredMethod("setCandidatesView", View::class.java)
        api.hook(setter).intercept { chain ->
            val view = chain.getArg(0) as? FrameLayout
            if (!failed && view != null && ime.isInstance(chain.thisObject) && view.context === chain.thisObject &&
                view.javaClass.classLoader === loader && view.javaClass.name.startsWith(BaiduIme.HOST)) {
                optional { hookCandidateMeasure(view.javaClass) }
            }
            chain.proceed()
        }
    }

    @Synchronized
    private fun hookCandidateMeasure(type: Class<*>) {
        if (measuredType == type) return
        require(FrameLayout::class.java.isAssignableFrom(type)) { "candidate frame" }
        val measure = type.getDeclaredMethod("onMeasure", Integer.TYPE, Integer.TYPE)
        val next = api.hook(measure).intercept { chain ->
            val result = chain.proceed()
            if (!failed) guarded(::disable) { correctMeasure(chain.thisObject as View, chain.getArg(1) as Int) }
            result
        }
        measureHook?.unhook()
        measureHook = next
        measuredType = type
    }

    private fun disable(error: Throwable) {
        failed = true
        gestureBar.restore()
        Log.w(TAG, "Layout fix unavailable: " + error.javaClass.simpleName)
    }

    private fun correctMeasure(agent: View, heightSpec: Int) {
        val ime = agent.context as? InputMethodService ?: return
        val candidates = agent.parent as? View ?: return
        if (ime.isFullscreenMode || candidates.id != android.R.id.candidatesArea ||
            View.MeasureSpec.getMode(heightSpec) == View.MeasureSpec.UNSPECIFIED) return
        val full = candidates.parent as? LinearLayout ?: return
        val panel = full.parent as? LinearLayout ?: return
        val bar = panel.findViewById<View>(barId) as? ViewGroup ?: return
        val keys = panel.findViewById<View>(android.R.id.inputArea) ?: return
        if (bar.childCount == 0 || bar.parent !== panel || bar.visibility != View.VISIBLE ||
            keys.parent !== panel || keys.visibility != View.VISIBLE) return

        val limit = View.MeasureSpec.getSize(heightSpec)
        val budget = gestureBar.candidateBudget(full, limit)
        if (LayoutRules.restoreCandidateHeight(budget, limit, agent.measuredHeightAndState, keys.measuredHeight)) {
            setMeasuredDimension.invoke(agent, agent.measuredWidthAndState, limit)
        }
    }
}
