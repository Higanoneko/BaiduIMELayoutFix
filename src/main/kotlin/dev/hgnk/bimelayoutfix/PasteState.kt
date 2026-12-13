package dev.hgnk.bimelayoutfix

import android.content.ClipDescription
import android.view.inputmethod.EditorInfo
import java.util.function.Supplier

/** Immutable row state. Dismissal also suppresses delayed text dispatch for the same clip. */
internal class PasteState private constructor(
    @JvmField val offer: PasteOffer?,
    private val dismissedAt: Long,
    @JvmField val overridesText: Boolean,
) {
    companion object {
        @JvmField val EMPTY = PasteState(null, 0, false)
    }

    // Only a newly eligible description can require a second binder call.
    fun refresh(clip: ClipDescription?, editor: EditorInfo?, now: PasteTime, load: Supplier<PasteOffer?>): PasteState {
        if (offer?.matches(clip, editor, now) == true) return this
        if (clip == null || !PasteOffer.mayOffer(clip, now)) return detach()
        // Handler delays pause during sleep. A late wakeup must not grant a new lifetime.
        if (clip.timestamp == offer?.timestamp && offer.remaining(now) == 0L) return dismiss()
        if (clip.timestamp == dismissedAt) {
            return if (overridesText && offer == null) this else PasteState(null, dismissedAt, true)
        }
        val next = load.get() ?: return detach()
        // The clip can change between reading its description and reading the items.
        return if (next.matches(clip, editor, now)) PasteState(next, dismissedAt, true) else detach()
    }

    fun dismiss() = if (offer == null) this else PasteState(null, offer.timestamp, true)

    fun detach() = when {
        !overridesText -> this
        dismissedAt == 0L -> EMPTY
        else -> PasteState(null, dismissedAt, false)
    }
}
