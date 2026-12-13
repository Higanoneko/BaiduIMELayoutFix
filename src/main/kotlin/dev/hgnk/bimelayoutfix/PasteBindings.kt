package dev.hgnk.bimelayoutfix

import android.inputmethodservice.InputMethodService
import java.lang.reflect.Method
import java.lang.reflect.Modifier
import java.util.Collections
import java.util.WeakHashMap

/** Reflection and view identity for Baidu's native candidate. No clipboard access. */
internal class PasteBindings(loader: ClassLoader, ime: Class<*>, item: Class<*>, names: PasteTargets) {
    private val privacy = loader.loadClass(BaiduIme.PRIVACY)
    private val agreed = method(privacy, "isPrivacyAgreed", java.lang.Boolean.TYPE)
    private val lookup = method(loader.loadClass(BaiduIme.COCO), names.lookup, Any::class.java, Class::class.java)
    val show = method(ime, "showPaste", Void.TYPE)
    private val wrapper = ime.getDeclaredMethod("getCandViewWrapper")
    private val invalidate = wrapper.returnType.getMethod("invalidate")
    private val content = item.getDeclaredField(names.label).apply {
        if (type != String::class.java) throw NoSuchFieldException("paste label")
        isAccessible = true
    }

    // Keep a stale-click guard until the view is rebound or collected. Never retain the preview.
    private val marked = Collections.newSetFromMap(WeakHashMap<Any, Boolean>())

    fun privacyAgreed() = agreed.invoke(lookup.invoke(null, privacy)) == true

    fun bind(view: Any, offer: PasteOffer?) {
        if (offer != null) marked.add(view) else marked.remove(view)
    }

    fun isMarked(view: Any) = view in marked

    // Ordinary text may contain exactly the same characters.
    fun matches(view: Any, offer: PasteOffer) = content.get(view) === offer.label

    fun clear(previous: PasteOffer, ime: InputMethodService?) {
        optional {
            for (view in marked) if (matches(view, previous)) content.set(view, null)
            if (ime?.isInputViewShown == true) wrapper.invoke(ime)?.let { invalidate.invoke(it) }
        }
    }

    companion object {
        @JvmStatic
        fun pasteDispatch(api: Class<*>, implementation: Class<*>, name: String): Method {
            if (!api.isInterface || !api.isAssignableFrom(implementation)) throw NoSuchMethodException("paste dependency")
            val declaration = api.getDeclaredMethod(name, String::class.java)
            val target = method(implementation, name, Void.TYPE, String::class.java)
            val modifiers = target.modifiers
            if (declaration.returnType != Void.TYPE || Modifier.isStatic(declaration.modifiers) ||
                !Modifier.isPublic(modifiers) || Modifier.isAbstract(modifiers) || Modifier.isStatic(modifiers)) {
                throw NoSuchMethodException("paste dispatch")
            }
            return target
        }

        fun method(type: Class<*>, name: String, result: Class<*>, vararg params: Class<*>): Method =
            type.getDeclaredMethod(name, *params).apply {
                if (returnType != result) throw NoSuchMethodException(name)
                isAccessible = true
            }
    }
}
