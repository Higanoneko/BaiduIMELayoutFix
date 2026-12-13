package dev.hgnk.bimelayoutfix

import android.inputmethodservice.InputMethodService
import android.util.Log
import android.view.ViewGroup
import io.github.libxposed.api.XposedInterface
import java.lang.reflect.Method
import java.lang.reflect.Modifier

/** Intercept the outer pass once, never View.setBackgroundColor or the recursive tree walk. */
internal object GlassHook {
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
        Log.i(TAG, "Glass hook installed")
    }

    fun findApply(controller: Class<*>, ime: Class<*>): Method? {
        val signature = arrayOf(ime, Integer.TYPE, Integer.TYPE)
        return controller.declaredMethods.singleOrNull {
            Modifier.isStatic(it.modifiers) && it.returnType == Boolean::class.javaPrimitiveType &&
                it.parameterTypes.contentEquals(signature)
        }
    }
}
