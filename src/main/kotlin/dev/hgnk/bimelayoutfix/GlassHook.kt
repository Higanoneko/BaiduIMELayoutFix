package dev.hgnk.bimelayoutfix

import android.graphics.drawable.Drawable
import android.inputmethodservice.InputMethodService
import android.util.Log
import android.view.View
import android.view.ViewGroup
import io.github.libxposed.api.XposedInterface
import java.lang.reflect.Method
import java.lang.reflect.Modifier

/** Intercept the outer pass once, never View.setBackgroundColor or the recursive tree walk. */
internal object GlassHook {
    private val tint = GlassTint()

    fun install(api: XposedInterface, loader: ClassLoader, barId: Int) {
        // Resolve before the first pre-draw, even when the background DEX scan is still running.
        val controller = optional { loader.loadClass(BaiduIme.GLASS) } ?: return
        val apply = findApply(controller, loader.loadClass(BaiduIme.SERVICE)) ?: return
        api.hook(apply).intercept { chain ->
            val pair = optional {
                val ime = chain.getArg(0) as? InputMethodService
                ime?.window?.window?.findViewById<ViewGroup>(barId)?.let(GlassButtons::from)
            }
            try {
                chain.proceed()
            } finally {
                optional { pair?.restore() }
            }
        }
        optional("Glass icon theme") { installTheme(api, controller, barId) }
        Log.i(TAG, "Glass hook installed")
    }

    // Both initial layout and theme-only refresh pass the chosen night flag to the carrier factory.
    // The IME can override the system theme. The transparent navigation color has no useful luminance.
    private fun installTheme(api: XposedInterface, controller: Class<*>, barId: Int) {
        val factory = findFactory(controller) ?: return
        api.hook(factory).intercept { chain ->
            val result = chain.proceed()
            optional {
                val carrier = chain.getArg(0) as? View ?: return@optional
                if (result !is Drawable || carrier.tag != GlassTint.CARRIER) return@optional
                val bar = carrier.rootView.findViewById<ViewGroup>(barId) ?: return@optional
                GlassButtons.withButtons(bar) { left, right ->
                    tint.rendered(carrier, chain.getArg(2) as Boolean, left, right)
                }
            }
            result
        }
    }

    fun afterLayout() = tint.afterLayout()

    fun findFactory(controller: Class<*>): Method? = controller.declaredMethods.singleOrNull {
        val args = it.parameterTypes
        Modifier.isStatic(it.modifiers) && it.returnType == Drawable::class.java &&
            args.size == 5 && args[0] == View::class.java && args[1].name == BaiduIme.HOST + "ime.glass.CornerRadii" &&
            args[2] == Boolean::class.javaPrimitiveType && args[3] == Boolean::class.javaPrimitiveType &&
            args[4] == Int::class.javaPrimitiveType
    }

    fun findApply(controller: Class<*>, ime: Class<*>): Method? {
        val signature = arrayOf(ime, Integer.TYPE, Integer.TYPE)
        return controller.declaredMethods.singleOrNull {
            Modifier.isStatic(it.modifiers) && it.returnType == Boolean::class.javaPrimitiveType &&
                it.parameterTypes.contentEquals(signature)
        }
    }
}
