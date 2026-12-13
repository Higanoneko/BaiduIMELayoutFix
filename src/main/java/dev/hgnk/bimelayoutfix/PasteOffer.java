package dev.hgnk.bimelayoutfix;

import android.content.ClipData;
import android.content.ClipDescription;
import android.os.PersistableBundle;
import android.text.InputType;
import android.view.inputmethod.EditorInfo;

import java.lang.ref.WeakReference;

/** A short-lived preview. Never retain ClipData, a URI, spans, editor or connection. */
final class PasteOffer {
    private static final int MAX_PREVIEW = 7000; // Xiaomi BDClipboardManager.startProcess.

    enum Kind {
        IMAGE("【图片】"), FILE("【文件】"), HTML("");

        final String prefix;
        Kind(String prefix) { this.prefix = prefix; }
    }

    final Kind kind;
    final String label;
    final long timestamp;
    private final long deadline;
    private final WeakReference<EditorInfo> editor;

    private PasteOffer(Kind kind, String label, long timestamp, EditorInfo editor, long deadline) {
        this.kind = kind;
        // A unique reference ties each successful view bind to exactly one copy.
        // Literal text with the same characters should follow the ordinary text path.
        this.label = new String(label);
        this.timestamp = timestamp;
        this.deadline = deadline;
        this.editor = new WeakReference<>(editor);
    }

    static boolean allows(EditorInfo editor) {
        if (editor == null) return false;
        int type = editor.inputType;
        int variation = type & InputType.TYPE_MASK_VARIATION;
        return (type & InputType.TYPE_MASK_CLASS) == InputType.TYPE_CLASS_TEXT
                && variation != InputType.TYPE_TEXT_VARIATION_PASSWORD
                && variation != InputType.TYPE_TEXT_VARIATION_VISIBLE_PASSWORD
                && variation != InputType.TYPE_TEXT_VARIATION_WEB_PASSWORD;
    }

    private static boolean privateClip(ClipDescription clip) {
        PersistableBundle extras = clip.getExtras();
        return extras != null && (extras.getBoolean(ClipDescription.EXTRA_IS_SENSITIVE)
                || extras.getBoolean("mms_is_ververification_code"));
    }

    // Inspect metadata first. Leave ordinary text to the existing IME implementation.
    static boolean mayOffer(ClipDescription clip, PasteTime now) {
        if (clip == null || privateClip(clip)) return false;
        if (now.remaining(clip.getTimestamp()) == 0) return false;
        for (int i = 0; i < clip.getMimeTypeCount(); i++) {
            String type = clip.getMimeType(i);
            if (type != null && !ClipDescription.MIMETYPE_TEXT_PLAIN.equals(type)) return true;
        }
        return false;
    }

    private static boolean contains(ClipDescription clip, String prefix) {
        for (int i = 0; i < clip.getMimeTypeCount(); i++) {
            String type = clip.getMimeType(i);
            if (type != null && type.startsWith(prefix)) return true;
        }
        return false;
    }

    static PasteOffer create(ClipData data, EditorInfo editor, PasteTime now) {
        if (data == null || !allows(editor)) return null;
        ClipDescription clip = data.getDescription();
        if (!mayOffer(clip, now)) return null;
        // Xiaomi XiaoMiClipData.add: text wins within each individual item.
        // URI-only items share the description's image classification, even
        // if another item is text. Never resolve, open or stringify the URI.
        boolean uri = false;
        for (int i = 0; i < data.getItemCount(); i++) {
            ClipData.Item item = data.getItemAt(i);
            if (item.getText() == null && item.getUri() != null) {
                uri = true;
                break;
            }
        }
        Kind kind;
        if (uri) kind = contains(clip, "image/") ? Kind.IMAGE : Kind.FILE;
        else if (contains(clip, "text/html")) kind = Kind.HTML;
        else return null;

        StringBuilder preview = new StringBuilder(kind.prefix);
        for (int i = 0; i < data.getItemCount() && preview.length() < MAX_PREVIEW; i++) {
            CharSequence text = data.getItemAt(i).getText();
            if (text == null) continue;
            int end = Math.min(text.length(), MAX_PREVIEW - preview.length());
            preview.append(text, 0, end);
        }
        int length = preview.length();
        if (length > 0 && Character.isHighSurrogate(preview.charAt(length - 1))) {
            preview.setLength(length - 1);
        }
        if (preview.length() == 0) return null;
        long time = clip.getTimestamp();
        return new PasteOffer(kind, preview.toString(), time, editor, now.elapsed() + now.remaining(time));
    }

    boolean matches(ClipDescription clip, EditorInfo current, PasteTime now) {
        if (!allows(current) || editor.get() != current || !mayOffer(clip, now)
                || timestamp != clip.getTimestamp() || now.elapsed() >= deadline) {
            return false;
        }
        return switch (kind) {
            case IMAGE -> contains(clip, "image/");
            case FILE -> !contains(clip, "image/");
            case HTML -> contains(clip, "text/html");
        };
    }

    long remaining(PasteTime now) {
        return Math.max(0, Math.min(now.remaining(timestamp), deadline - now.elapsed()));
    }
}
