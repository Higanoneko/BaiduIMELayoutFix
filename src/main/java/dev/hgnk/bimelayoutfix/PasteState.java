package dev.hgnk.bimelayoutfix;

import android.content.ClipDescription;
import android.view.inputmethod.EditorInfo;

import java.util.function.Supplier;

/** Immutable row state. A dismissed rich clip must also suppress stale text dispatch. */
final class PasteState {
    static final PasteState EMPTY = new PasteState(null, 0, false);

    final PasteOffer offer;
    final boolean overridesText;
    private final long dismissedAt;

    private PasteState(PasteOffer offer, long dismissedAt, boolean overridesText) {
        this.offer = offer;
        this.dismissedAt = dismissedAt;
        this.overridesText = overridesText;
    }

    // Only an eligible, newly seen description may require a second binder call.
    PasteState refresh(ClipDescription clip, EditorInfo editor, PasteTime now, Supplier<PasteOffer> load) {
        if (offer != null && offer.matches(clip, editor, now)) return this;
        if (!PasteOffer.mayOffer(clip, now)) return detach();
        // Handler delays pause during sleep. A late wakeup must not grant a new lifetime.
        if (offer != null && clip.getTimestamp() == offer.timestamp && offer.remaining(now) == 0) {
            return dismiss();
        }
        if (clip.getTimestamp() == dismissedAt) {
            return overridesText && offer == null ? this : new PasteState(null, dismissedAt, true);
        }
        PasteOffer next = load.get();
        // A different clip may already have replaced the one described above.
        if (next == null || !next.matches(clip, editor, now)) return detach();
        return new PasteState(next, dismissedAt, true);
    }

    PasteState dismiss() {
        return offer == null ? this : new PasteState(null, offer.timestamp, true);
    }

    // Forget the preview and return control to Baidu. Keep only the last dismissal time.
    PasteState detach() {
        if (!overridesText) return this;
        return dismissedAt == 0 ? EMPTY : new PasteState(null, dismissedAt, false);
    }
}
