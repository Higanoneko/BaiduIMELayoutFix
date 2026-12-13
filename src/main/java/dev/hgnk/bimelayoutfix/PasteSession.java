package dev.hgnk.bimelayoutfix;

import android.content.ClipDescription;
import android.content.ClipboardManager;
import android.inputmethodservice.InputMethodService;
import android.os.Handler;
import android.os.Looper;
import android.os.SystemClock;
import android.view.inputmethod.EditorInfo;
import android.view.inputmethod.InputConnection;

import java.lang.ref.WeakReference;

/** Main-thread effects for one input view. Only clipboard notifications may enter off-main. */
final class PasteSession {
    private final Handler main = new Handler(Looper.getMainLooper());
    private final PasteBindings row;
    private final Runnable timeout = this::dismiss;
    private final Runnable change = this::changed;
    private WeakReference<InputMethodService> service = new WeakReference<>(null);
    private PasteState state = PasteState.EMPTY;
    private boolean checking;
    private boolean redispatching;

    PasteSession(PasteBindings row) {
        this.row = row;
    }

    private static PasteTime now() {
        return new PasteTime(System.currentTimeMillis(), SystemClock.elapsedRealtime());
    }

    static boolean isMain() {
        return Looper.myLooper() == Looper.getMainLooper();
    }

    PasteState current() {
        return isMain() ? state : PasteState.EMPTY;
    }

    void beginShow(InputMethodService owner) {
        main.removeCallbacks(change);
        if (service.get() != owner) {
            detach();
            service = new WeakReference<>(owner);
        }
        checking = true;
    }

    PasteState eligible() {
        if (!isMain()) return PasteState.EMPTY;
        // Baidu reaches this point only after its setting and mode checks.
        // Other eligibility queries (including redraws) use the existing state.
        if (checking) {
            checking = false;
            if (!redispatching) refresh(service.get());
        }
        return state;
    }

    void endShow() {
        if (checking) detach(); // The host skipped its eligibility check.
        checking = false;
    }

    void finish(Object owner) {
        if (isMain() && service.get() == owner) detach();
    }

    void clipboardChanged() {
        // Merge bursts. A native show on the same turn supersedes this task.
        if ((!isMain() || service.get() != null) && !main.hasCallbacks(change)) main.post(change);
    }

    private void changed() {
        InputMethodService ime = service.get();
        if (ime == null || !ime.isInputViewShown() || !refresh(ime)) return;
        try {
            redispatching = true;
            row.show.invoke(ime);
        } catch (ReflectiveOperationException | RuntimeException | LinkageError ignored) {
            detach();
        } finally {
            redispatching = false;
        }
    }

    private boolean allowed(InputMethodService ime) throws ReflectiveOperationException {
        return ime != null && ime.getCurrentInputStarted() && !ime.isFullscreenMode()
                && PasteOffer.allows(ime.getCurrentInputEditorInfo()) && row.privacyAgreed();
    }

    private boolean refresh(InputMethodService ime) {
        try {
            if (!allowed(ime)) {
                detach();
                return false;
            }
            EditorInfo editor = ime.getCurrentInputEditorInfo();
            ClipboardManager clipboard = ime.getSystemService(ClipboardManager.class);
            if (clipboard == null) return apply(state.detach());
            return apply(state.refresh(clipboard.getPrimaryClipDescription(), editor, now(),
                    () -> PasteOffer.create(clipboard.getPrimaryClip(), editor, now())));
        } catch (ReflectiveOperationException | RuntimeException | LinkageError ignored) {
            detach();
            return false;
        }
    }

    void submit(PasteOffer offer) {
        InputMethodService ime = service.get();
        dismiss();
        try {
            if (!allowed(ime) || !ime.isInputViewShown()) return;
            ClipboardManager clipboard = ime.getSystemService(ClipboardManager.class);
            if (clipboard != null) {
                paste(offer, clipboard.getPrimaryClipDescription(), ime.getCurrentInputEditorInfo(),
                        now(), ime.getCurrentInputConnection());
            }
        } catch (ReflectiveOperationException | RuntimeException | LinkageError ignored) {
            // A detached editor must not receive a fallback text commit.
        }
    }

    static boolean paste(PasteOffer offer, ClipDescription clip, EditorInfo editor, PasteTime now,
                         InputConnection connection) {
        // Only ask the current editor to paste. Never type the preview as a fallback.
        return connection != null && offer.matches(clip, editor, now)
                && connection.performContextMenuAction(android.R.id.paste);
    }

    void dismiss() {
        apply(state.dismiss());
    }

    private void detach() {
        main.removeCallbacks(change);
        service.clear();
        apply(state.detach());
    }

    /** Only a new preview should trigger another showPaste. */
    private boolean apply(PasteState next) {
        PasteOffer previous = state.offer;
        state = next;
        if (previous == next.offer) return false;
        if (previous != null) {
            main.removeCallbacks(timeout);
            row.clear(previous, service.get());
        }
        if (next.offer == null) return false;
        main.postDelayed(timeout, next.offer.remaining(now()));
        return true;
    }
}
