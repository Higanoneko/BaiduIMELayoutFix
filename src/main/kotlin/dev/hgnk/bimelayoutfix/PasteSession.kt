package dev.hgnk.bimelayoutfix

import android.content.ClipDescription
import android.content.ClipboardManager
import android.inputmethodservice.InputMethodService
import android.os.Handler
import android.os.Looper
import android.os.SystemClock
import android.view.inputmethod.EditorInfo
import android.view.inputmethod.InputConnection
import java.lang.ref.WeakReference

/** Main-thread effects for one input view. Only clipboard notifications may enter off-main. */
internal class PasteSession(private val row: PasteBindings) {
    private val main = Handler(Looper.getMainLooper())
    private val timeout = Runnable(::dismiss)
    private val change = Runnable(::changed)
    private var service = WeakReference<InputMethodService>(null)
    private var state = PasteState.EMPTY
    private var checking = false
    private var redispatching = false

    fun current() = if (isMain()) state else PasteState.EMPTY

    fun beginShow(owner: InputMethodService) {
        main.removeCallbacks(change)
        if (service.get() !== owner) {
            detach()
            service = WeakReference(owner)
        }
        checking = true
    }

    fun eligible(): PasteState {
        if (!isMain()) return PasteState.EMPTY
        // Baidu reaches this point after its setting and mode checks. Redraws reuse the state.
        if (checking) {
            checking = false
            if (!redispatching) refresh(service.get())
        }
        return state
    }

    fun endShow() {
        if (checking) detach() // The host skipped its eligibility check.
        checking = false
    }

    fun finish(owner: Any?) {
        if (isMain() && service.get() === owner) detach()
    }

    fun clipboardChanged() {
        // Coalesce bursts. A native show on the same turn supersedes this task.
        if ((!isMain() || service.get() != null) && !main.hasCallbacks(change)) main.post(change)
    }

    private fun changed() {
        val ime = service.get() ?: return
        if (!ime.isInputViewShown || !refresh(ime)) return
        redispatching = true
        try {
            guarded({ detach() }) { row.show.invoke(ime) }
        } finally {
            redispatching = false
        }
    }

    private fun InputMethodService.allowed() = currentInputStarted && !isFullscreenMode &&
        PasteOffer.allows(currentInputEditorInfo) && row.privacyAgreed()

    private fun refresh(ime: InputMethodService?): Boolean = guarded({
        detach()
        false
    }) {
        if (ime == null || !ime.allowed()) {
            detach()
            return false
        }
        val editor = ime.currentInputEditorInfo
        val clipboard = ime.getSystemService(ClipboardManager::class.java) ?: return transition(state.detach())
        val next = state.refresh(clipboard.primaryClipDescription, editor, now()) {
            PasteOffer.create(clipboard.primaryClip, editor, now())
        }
        transition(next)
    }

    fun submit(offer: PasteOffer) {
        val ime = service.get()
        dismiss()
        optional {
            if (ime == null || !ime.allowed() || !ime.isInputViewShown) return
            val clipboard = ime.getSystemService(ClipboardManager::class.java) ?: return
            paste(offer, clipboard.primaryClipDescription, ime.currentInputEditorInfo, now(), ime.currentInputConnection)
        }
    }

    fun dismiss() {
        transition(state.dismiss())
    }

    private fun detach() {
        main.removeCallbacks(change)
        service.clear()
        transition(state.detach())
    }

    /** Only a new preview should trigger another showPaste. */
    private fun transition(next: PasteState): Boolean {
        val previous = state.offer
        state = next
        if (previous === next.offer) return false
        if (previous != null) {
            main.removeCallbacks(timeout)
            row.clear(previous, service.get())
        }
        val offer = next.offer ?: return false
        main.postDelayed(timeout, offer.remaining(now()))
        return true
    }

    companion object {
        private fun now() = PasteTime(System.currentTimeMillis(), SystemClock.elapsedRealtime())
        fun isMain() = Looper.myLooper() === Looper.getMainLooper()

        /** Ask only the current editor to paste. The preview must never become fallback text. */
        @JvmStatic
        fun paste(
            offer: PasteOffer, clip: ClipDescription?, editor: EditorInfo?, now: PasteTime, connection: InputConnection?,
        ) = connection != null && offer.matches(clip, editor, now) &&
            connection.performContextMenuAction(android.R.id.paste)
    }
}
