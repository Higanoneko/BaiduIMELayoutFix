package dev.hgnk.bimelayoutfix;

import android.inputmethodservice.InputMethodService;

import java.lang.reflect.Field;
import java.lang.reflect.Method;
import java.lang.reflect.Modifier;
import java.util.WeakHashMap;

/** Reflection and view identity for Baidu's native candidate. No clipboard access. */
final class PasteBindings {
    final Method show;
    private final Method lookup, agreed, invalidate, wrapper;
    private final Class<?> privacy;
    private final Field content;

    // Retain a stale click guard until Baidu rebinds the view or it is collected.
    // The value must never reference the key or the preview.
    private final WeakHashMap<Object, Boolean> marked = new WeakHashMap<>();

    PasteBindings(ClassLoader loader, Class<?> ime, Class<?> item, PasteTargets names)
            throws ReflectiveOperationException {
        privacy = loader.loadClass(BaiduIme.PRIVACY);
        agreed = method(privacy, "isPrivacyAgreed", boolean.class);
        lookup = method(loader.loadClass(BaiduIme.COCO), names.lookup(), Object.class, Class.class);
        show = method(ime, "showPaste", void.class);
        wrapper = ime.getDeclaredMethod("getCandViewWrapper");
        invalidate = wrapper.getReturnType().getMethod("invalidate");
        content = item.getDeclaredField(names.label());
        if (content.getType() != String.class) throw new NoSuchFieldException("paste label");
        content.setAccessible(true);
    }

    boolean privacyAgreed() throws ReflectiveOperationException {
        return Boolean.TRUE.equals(agreed.invoke(lookup.invoke(null, privacy)));
    }

    void bind(Object view, PasteOffer offer) {
        if (offer != null) marked.put(view, Boolean.TRUE);
        else if (!marked.isEmpty()) marked.remove(view);
    }

    boolean isMarked(Object view) {
        return marked.containsKey(view);
    }

    boolean matches(Object view, PasteOffer offer) throws IllegalAccessException {
        // A literal text clip can have exactly the same characters.
        return offer != null && content.get(view) == offer.label;
    }

    void clear(PasteOffer previous, InputMethodService ime) {
        try {
            for (Object view : marked.keySet()) {
                if (matches(view, previous)) content.set(view, null);
            }
            if (ime == null || !ime.isInputViewShown()) return;
            Object row = wrapper.invoke(ime);
            if (row != null) invalidate.invoke(row);
        } catch (ReflectiveOperationException | RuntimeException | LinkageError ignored) {
            // The host will redraw its own row on the next input session.
        }
    }

    static Method pasteDispatch(Class<?> api, Class<?> implementation, String name) throws NoSuchMethodException {
        if (!api.isInterface() || !api.isAssignableFrom(implementation)) {
            throw new NoSuchMethodException("paste dependency");
        }
        Method declaration = api.getDeclaredMethod(name, String.class);
        Method target = method(implementation, name, void.class, String.class);
        int modifiers = target.getModifiers();
        if (declaration.getReturnType() != void.class || Modifier.isStatic(declaration.getModifiers())
                || !Modifier.isPublic(modifiers) || Modifier.isAbstract(modifiers)
                || Modifier.isStatic(modifiers)) throw new NoSuchMethodException("paste dispatch");
        return target;
    }

    static Method method(Class<?> type, String name, Class<?> result, Class<?>... params)
            throws NoSuchMethodException {
        Method method = type.getDeclaredMethod(name, params);
        if (method.getReturnType() != result) throw new NoSuchMethodException(name);
        method.setAccessible(true);
        return method;
    }
}
