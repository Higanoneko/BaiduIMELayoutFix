package dev.hgnk.bimelayoutfix

import android.inputmethodservice.InputMethodService
import android.os.Handler
import android.os.Looper
import android.os.SystemClock
import android.util.Log
import android.view.inputmethod.EditorInfo
import dev.hgnk.bimelayoutfix.PasteBindings.Companion.method
import dev.hgnk.bimelayoutfix.PasteSession.Companion.isMain
import io.github.libxposed.api.XposedInterface
import io.github.libxposed.api.XposedInterface.Chain
import java.lang.ref.WeakReference
import java.lang.reflect.Method
import java.util.concurrent.CompletableFuture

/** Wire Baidu's own paste flow. No separate clipboard listener, view or text buffer. */
internal class QuickPaste private constructor(private val row: PasteBindings) {
    private val session = PasteSession(row)

    private fun hookRow(hooks: HookBatch, loader: ClassLoader, item: Class<*>, names: PasteTargets) {
        val dispatch = PasteBindings.pasteDispatch(
            loader.loadClass(BaiduIme.API), loader.loadClass(BaiduIme.IMPLEMENTATION), names.dispatch,
        )
        hooks.on(method(item, names.click, Void.TYPE), ::click)
        hooks.on(method(item, names.bind, Void.TYPE, String::class.java), ::bind)
        hooks.on(dispatch) { chain ->
            val state = session.current()
            // Only the native view receives the full preview.
            when {
                state.offer != null -> chain.proceed(arrayOf(state.offer.kind.prefix))
                state.overridesText -> null
                else -> chain.proceed()
            }
        }
        for (name in BaiduIme.TEXT_ACTIONS) {
            val enabled = method(loader.loadClass(BaiduIme.VIEWS + name), names.enabled, java.lang.Boolean.TYPE)
            hooks.on(enabled) { chain -> if (session.current().offer == null) chain.proceed() else false }
        }
        val ai = loader.loadClass(BaiduIme.VIEWS + "PasteAIIntentView")
        hooks.on(method(ai, names.bind, Void.TYPE, String::class.java)) { chain ->
            if (session.current().offer == null) chain.proceed() else null
        }
    }

    private fun click(chain: Chain): Any? {
        if (!isMain()) return chain.proceed()
        val view = chain.thisObject ?: return chain.proceed()
        val state = session.current()
        if (!row.isMarked(view)) return if (state.overridesText) null else chain.proceed()
        state.offer?.let { if (row.matches(view, it)) session.submit(it) }
        return null
    }

    private fun bind(chain: Chain): Any? {
        if (!isMain()) return chain.proceed()
        val view = chain.thisObject ?: return chain.proceed()
        val offer = session.current().offer
        val result = if (offer == null) chain.proceed() else chain.proceed(arrayOf(offer.label))
        row.bind(view, offer)
        return result
    }

    private fun hookManager(hooks: HookBatch, manager: Class<*>, names: PasteTargets) {
        hooks.on(method(manager, names.dismiss, Void.TYPE)) { chain ->
            if (session.current().offer != null) session.dismiss()
            chain.proceed()
        }
        hooks.on(method(manager, names.timestamp, java.lang.Long.TYPE)) { chain ->
            session.current().offer?.timestamp ?: chain.proceed()
        }
        hooks.on(method(manager, names.eligible, java.lang.Boolean.TYPE)) { chain ->
            val state = session.eligible()
            if (state.overridesText) state.offer != null else chain.proceed()
        }
    }

    private fun hookInput(hooks: HookBatch, ime: Class<*>, listener: Class<*>) {
        hooks.on(method(ime, "onFinishInputView", Void.TYPE, java.lang.Boolean.TYPE)) { chain ->
            session.finish(chain.thisObject)
            chain.proceed()
        }
        hooks.on(method(listener, "onPrimaryClipChanged", Void.TYPE)) { chain ->
            chain.proceed().also { session.clipboardChanged() }
        }
        hooks.on(row.show) { chain ->
            if (!isMain()) return@on chain.proceed()
            session.beginShow(chain.thisObject as InputMethodService)
            try {
                chain.proceed()
            } finally {
                session.endShow()
            }
        }
    }

    // During a cold scan, remember a recent input session without delaying showPaste.
    private class Pending {
        private var ime = WeakReference<InputMethodService>(null)
        private var editor = WeakReference<EditorInfo>(null)
        private var shown = 0L

        fun observe(api: XposedInterface, loader: ClassLoader) = optional("Quick paste bootstrap") {
            val entry = method(loader.loadClass(BaiduIme.SERVICE), "showPaste", Void.TYPE)
            api.hook(entry).intercept { chain ->
                val owner = chain.thisObject as? InputMethodService
                if (isMain() && owner != null) {
                    ime = WeakReference(owner)
                    editor = WeakReference(owner.currentInputEditorInfo)
                    shown = SystemClock.elapsedRealtime()
                }
                chain.proceed()
            }
        }

        fun replay(show: Method) {
            val owner = ime.get() ?: return
            if (!owner.isInputViewShown || !owner.currentInputStarted || SystemClock.elapsedRealtime() - shown > 2000 ||
                editor.get() !== owner.currentInputEditorInfo) return
            optional { show.invoke(owner) }
        }
    }

    companion object {
        fun installWhenReady(api: XposedInterface, loader: ClassLoader, targets: CompletableFuture<PasteTargets?>) {
            if (targets.isDone) {
                install(api, loader, targets.getNow(null))
                return
            }
            val pending = Pending()
            val bootstrap = pending.observe(api, loader)
            val main = Handler(Looper.getMainLooper())
            targets.thenAcceptAsync({ names ->
                bootstrap?.unhook()
                install(api, loader, names)?.let { pending.replay(it.row.show) }
            }, main::post)
        }

        private fun install(api: XposedInterface, loader: ClassLoader, names: PasteTargets?): QuickPaste? {
            if (names == null) return null
            return optional("Native quick paste") {
                val ime = loader.loadClass(BaiduIme.SERVICE)
                val item = loader.loadClass(BaiduIme.CONTENT)
                val feature = QuickPaste(PasteBindings(loader, ime, item, names))
                HookBatch.install(api) { hooks ->
                    feature.hookRow(hooks, loader, item, names)
                    feature.hookManager(hooks, loader.loadClass(BaiduIme.MANAGER), names)
                    feature.hookInput(hooks, ime, loader.loadClass(BaiduIme.CLIPBOARD + names.listener))
                }
                Log.i(TAG, "Native quick paste installed")
                feature
            }
        }
    }
}
