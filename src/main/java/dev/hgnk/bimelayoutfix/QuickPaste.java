package dev.hgnk.bimelayoutfix;

import static dev.hgnk.bimelayoutfix.PasteBindings.method;
import static dev.hgnk.bimelayoutfix.PasteSession.isMain;

import android.inputmethodservice.InputMethodService;
import android.os.Handler;
import android.os.Looper;
import android.os.SystemClock;
import android.util.Log;
import android.view.inputmethod.EditorInfo;

import java.lang.ref.WeakReference;
import java.lang.reflect.Method;
import java.util.concurrent.CompletableFuture;

import io.github.libxposed.api.XposedInterface;
import io.github.libxposed.api.XposedInterface.Chain;
import io.github.libxposed.api.XposedInterface.HookHandle;

/** Wire Baidu's own paste flow. No separate clipboard listener, view or text buffer. */
final class QuickPaste {
    private static final String TAG = "BaiduIMELayoutFix";
    private final PasteBindings row;
    private final PasteSession session;

    private QuickPaste(PasteBindings row) {
        this.row = row;
        this.session = new PasteSession(row);
    }

    static void installWhenReady(XposedInterface api, ClassLoader loader,
                                 CompletableFuture<PasteTargets> targets) {
        if (targets.isDone()) {
            install(api, loader, targets.getNow(null));
            return;
        }
        Pending pending = new Pending();
        HookHandle bootstrap = pending.observe(api, loader);
        Handler main = new Handler(Looper.getMainLooper());
        targets.thenAcceptAsync(names -> {
            if (bootstrap != null) bootstrap.unhook();
            QuickPaste installed = install(api, loader, names);
            if (installed != null) pending.replay(installed.row.show);
        }, main::post);
    }

    private static QuickPaste install(XposedInterface api, ClassLoader loader, PasteTargets names) {
        if (names == null) return null;
        try {
            Class<?> ime = loader.loadClass(BaiduIme.SERVICE);
            Class<?> item = loader.loadClass(BaiduIme.CONTENT);
            QuickPaste feature = new QuickPaste(new PasteBindings(loader, ime, item, names));
            HookBatch.install(api, hooks -> {
                feature.hookRow(hooks, loader, item, names);
                feature.hookManager(hooks, loader.loadClass(BaiduIme.MANAGER), names);
                feature.hookInput(hooks, ime, loader.loadClass(BaiduIme.CLIPBOARD + names.listener()));
            });
            Log.i(TAG, "Native quick paste installed");
            return feature;
        } catch (ReflectiveOperationException | RuntimeException | LinkageError ex) {
            Log.i(TAG, "Native quick paste unavailable: " + ex.getClass().getSimpleName());
            return null;
        }
    }

    private void hookRow(HookBatch hooks, ClassLoader loader, Class<?> item, PasteTargets names)
            throws ReflectiveOperationException {
        Method dispatch = PasteBindings.pasteDispatch(loader.loadClass(BaiduIme.API),
                loader.loadClass(BaiduIme.IMPLEMENTATION), names.dispatch());
        hooks.on(method(item, names.click(), void.class), this::click);
        hooks.on(method(item, names.bind(), void.class, String.class), this::bind);
        hooks.on(dispatch, chain -> {
            PasteState state = session.current();
            // Only the bound native view receives the full preview.
            if (state.offer != null) return chain.proceed(new Object[]{state.offer.kind.prefix});
            return state.overridesText ? null : chain.proceed();
        });
        for (String name : BaiduIme.TEXT_ACTIONS) {
            Method enabled = method(loader.loadClass(BaiduIme.VIEWS + name), names.enabled(), boolean.class);
            hooks.on(enabled, chain -> session.current().offer == null ? chain.proceed() : false);
        }
        Class<?> ai = loader.loadClass(BaiduIme.VIEWS + "PasteAIIntentView");
        hooks.on(method(ai, names.bind(), void.class, String.class),
                chain -> session.current().offer == null ? chain.proceed() : null);
    }

    private Object click(Chain chain) throws Throwable {
        if (!isMain()) return chain.proceed();
        Object view = chain.getThisObject();
        PasteState state = session.current();
        if (!row.isMarked(view)) return state.overridesText ? null : chain.proceed();
        if (row.matches(view, state.offer)) session.submit(state.offer);
        return null;
    }

    private Object bind(Chain chain) throws Throwable {
        if (!isMain()) return chain.proceed();
        PasteOffer offer = session.current().offer;
        Object result = offer == null ? chain.proceed() : chain.proceed(new Object[]{offer.label});
        row.bind(chain.getThisObject(), offer);
        return result;
    }

    private void hookManager(HookBatch hooks, Class<?> manager, PasteTargets names)
            throws NoSuchMethodException {
        hooks.on(method(manager, names.dismiss(), void.class), chain -> {
            if (session.current().offer != null) session.dismiss();
            return chain.proceed();
        });
        hooks.on(method(manager, names.timestamp(), long.class), chain -> {
            PasteOffer offer = session.current().offer;
            return offer == null ? chain.proceed() : offer.timestamp;
        });
        hooks.on(method(manager, names.eligible(), boolean.class), chain -> {
            PasteState state = session.eligible();
            return state.overridesText ? state.offer != null : chain.proceed();
        });
    }

    private void hookInput(HookBatch hooks, Class<?> ime, Class<?> listener) throws NoSuchMethodException {
        hooks.on(method(ime, "onFinishInputView", void.class, boolean.class), chain -> {
            session.finish(chain.getThisObject());
            return chain.proceed();
        });
        hooks.on(method(listener, "onPrimaryClipChanged", void.class), chain -> {
            Object result = chain.proceed();
            session.clipboardChanged();
            return result;
        });
        hooks.on(row.show, chain -> {
            if (!isMain()) return chain.proceed();
            session.beginShow((InputMethodService) chain.getThisObject());
            try {
                return chain.proceed();
            } finally {
                session.endShow();
            }
        });
    }

    // During a cold scan, remember a recent input session without delaying showPaste.
    private static final class Pending {
        private WeakReference<InputMethodService> ime = new WeakReference<>(null);
        private WeakReference<EditorInfo> editor = new WeakReference<>(null);
        private long shown;

        HookHandle observe(XposedInterface api, ClassLoader loader) {
            try {
                Method entry = method(loader.loadClass(BaiduIme.SERVICE), "showPaste", void.class);
                return api.hook(entry).intercept(chain -> {
                    if (isMain() && chain.getThisObject() instanceof InputMethodService owner) {
                        ime = new WeakReference<>(owner);
                        editor = new WeakReference<>(owner.getCurrentInputEditorInfo());
                        shown = SystemClock.elapsedRealtime();
                    }
                    return chain.proceed();
                });
            } catch (ReflectiveOperationException | RuntimeException | LinkageError ex) {
                Log.i(TAG, "Quick paste bootstrap unavailable: " + ex.getClass().getSimpleName());
                return null; // Still install the full feature when the scan finishes.
            }
        }

        void replay(Method show) {
            InputMethodService owner = ime.get();
            if (owner == null || !owner.isInputViewShown() || !owner.getCurrentInputStarted()
                    || SystemClock.elapsedRealtime() - shown > 2000
                    || editor.get() != owner.getCurrentInputEditorInfo()) return;
            try {
                show.invoke(owner);
            } catch (ReflectiveOperationException | RuntimeException | LinkageError ignored) {
                // The next normal showPaste will use the installed hooks.
            }
        }
    }
}
