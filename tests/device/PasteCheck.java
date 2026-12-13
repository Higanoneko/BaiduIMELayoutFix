package dev.hgnk.bimelayoutfix;

import android.content.ClipData;
import android.content.ClipDescription;
import android.net.Uri;
import android.content.Context;
import android.os.PersistableBundle;
import android.text.InputType;
import android.view.View;
import android.view.inputmethod.BaseInputConnection;
import android.view.inputmethod.EditorInfo;

/** No clipboard manager, application editor, saved images or real paste targets. */
final class PasteCheck {
    private static final long NOW = 1000000L;

    private static PasteTime time(long wall) {
        return new PasteTime(wall, 5000);
    }

    private static EditorInfo field(int type) {
        EditorInfo editor = new EditorInfo();
        editor.inputType = type;
        return editor;
    }

    private static ClipDescription sample(long time, String... types) throws Exception {
        ClipDescription clip = new ClipDescription("fixture", types);
        ClipDescription.class.getMethod("setTimestamp", long.class).invoke(clip, time);
        return clip;
    }

    private static final Uri URI = Uri.parse("content://fixture/unread");

    private static ClipData attachment(ClipDescription description) {
        return new ClipData(description, new ClipData.Item(URI));
    }

    private static final class Target extends BaseInputConnection {
        int count;
        boolean accept = true;
        Target(Context context) { super(new View(context), true); }

        @Override public boolean performContextMenuAction(int id) {
            if (id != android.R.id.paste) throw new AssertionError("unexpected action");
            count++;
            return accept;
        }

        @Override public boolean commitText(CharSequence text, int position) {
            throw new AssertionError("shortcut label must never be typed");
        }
    }

    private static void check(boolean condition, String name) {
        if (!condition) throw new AssertionError(name);
    }

    private static void lifecycle(EditorInfo editor, ClipDescription picture, PasteOffer photo)
            throws Exception {
        PasteState visible = PasteState.EMPTY.refresh(picture, editor, time(NOW), () -> photo);
        check(visible.offer == photo && visible.overridesText, "show native rich candidate");
        check(visible.refresh(picture, editor, time(NOW + 1), () -> {
            throw new AssertionError("re-read unchanged item");
        }) == visible, "keep current binding");
        PasteState hidden = visible.dismiss();
        check(hidden.offer == null && hidden.overridesText, "dismiss prevents delayed text dispatch");
        PasteState idle = hidden.detach();
        check(idle.offer == null && !idle.overridesText, "release input view");
        PasteState reopened = idle.refresh(picture, editor, time(NOW + 2), () -> {
            throw new AssertionError("re-read dismissed item");
        });
        check(reopened.overridesText && reopened.offer == null, "stay dismissed after reopen");
        ClipDescription fresh = sample(NOW + 3, "image/png");
        PasteOffer next = PasteOffer.create(attachment(fresh), editor, time(NOW + 3));
        check(reopened.refresh(fresh, editor, time(NOW + 3), () -> next).offer == next,
                "new copy can be offered");
        PasteState expired = visible.refresh(picture, editor, time(NOW + 120000), () -> {
            throw new AssertionError("read expired image");
        });
        check(!expired.overridesText && expired.offer == null, "expired offer releases the row");
        System.out.println("PASS native paste row show, reuse, dismiss, reopen, replace and expire");
    }

    private static void replacedDuringRead(EditorInfo editor, ClipDescription original)
            throws Exception {
        ClipDescription changed = sample(NOW + 1, "image/jpeg");
        PasteState result = PasteState.EMPTY.refresh(original, editor, time(NOW + 2),
                () -> PasteOffer.create(attachment(changed), editor, time(NOW + 2)));
        check(result.offer == null && !result.overridesText, "clipboard changed during read");
        System.out.println("PASS stale description rejected between metadata and item reads");
    }

    private static void monotonicExpiry(EditorInfo editor, ClipData photo) {
        // Simulate a stalled wall clock with one second left in the display window.
        PasteTime shown = new PasteTime(NOW + 119000, 5000);
        PasteOffer offer = PasteOffer.create(photo, editor, shown);
        check(offer.remaining(shown) == 1000, "age at show");
        PasteTime expired = new PasteTime(NOW + 119000, 6000);
        check(offer.remaining(expired) == 0, "elapsed deadline");
        check(!offer.matches(photo.getDescription(), editor, expired), "no tap after elapsed deadline");
        PasteState visible = PasteState.EMPTY.refresh(photo.getDescription(), editor, shown, () -> offer);
        PasteState afterWake = visible.refresh(photo.getDescription(), editor, expired, () -> {
            throw new AssertionError("stalled clock renewed a timed-out candidate");
        });
        check(afterWake.offer == null && afterWake.overridesText, "no delayed text on wake");
        System.out.println("PASS 120 s lifetime with a stalled wall clock");
    }

    static void run(Context context) throws Exception {
        EditorInfo normal = field(InputType.TYPE_CLASS_TEXT);
        ClipDescription picture = sample(NOW, "image/png");
        ClipDescription file = sample(NOW, "application/pdf");
        ClipData photo = attachment(picture);
        PasteOffer offer = PasteOffer.create(photo, normal, time(NOW));
        check(offer.kind == PasteOffer.Kind.IMAGE && "【图片】".equals(offer.label), "image");
        lifecycle(normal, picture, offer);
        replacedDuringRead(normal, picture);
        monotonicExpiry(normal, photo);
        PasteOffer next = PasteOffer.create(attachment(sample(NOW + 1, "image/png")), normal, time(NOW + 1));
        check(offer.label != "【图片】" && offer.label != next.label, "distinct bindings");
        check("【文件】".equals(PasteOffer.create(attachment(file), normal, time(NOW)).label), "file");
        for (String mime : new String[]{"video/mp4", "audio/mpeg", "text/uri-list", "text/csv", "custom/x"}) {
            check(PasteOffer.create(attachment(sample(NOW, mime)), normal, time(NOW)).kind
                    == PasteOffer.Kind.FILE, "non-image URI");
        }
        ClipDescription plain = sample(NOW, "text/plain");
        check(!PasteOffer.mayOffer(plain, time(NOW)), "no item lookup on plain text");
        check(PasteOffer.create(new ClipData(plain, new ClipData.Item("【图片】")), normal, time(NOW))
                == null, "ordinary text");
        ClipDescription multiple = sample(NOW, "text/plain", "image/jpeg", "text/uri-list");
        ClipData mixed = new ClipData(multiple, new ClipData.Item("first"));
        mixed.addItem(new ClipData.Item(URI));
        mixed.addItem(new ClipData.Item("second"));
        mixed.addItem(new ClipData.Item(URI));
        check("【图片】firstsecond".equals(PasteOffer.create(mixed, normal, time(NOW)).label),
                "aggregate image and text items");
        ClipData one = new ClipData(multiple, new ClipData.Item("caption", null, URI));
        check(PasteOffer.create(one, normal, time(NOW)) == null, "same-item text beats URI");
        ClipData html = new ClipData(sample(NOW, "text/plain", "text/html"),
                new ClipData.Item("example", "<b>example</b>"));
        PasteOffer web = PasteOffer.create(html, normal, time(NOW));
        check(web.kind == PasteOffer.Kind.HTML && web.label.equals("example"), "HTML plain preview");
        ClipData longText = new ClipData(sample(NOW, "text/html"),
                new ClipData.Item("a".repeat(6999) + "😀"));
        check(PasteOffer.create(longText, normal, time(NOW)).label.length() == 6999, "surrogate pair limit");
        check(PasteOffer.create(null, normal, time(NOW)) == null, "no clip");
        check(PasteOffer.create(attachment(sample(0, "image/jpeg")), normal, time(NOW)) == null, "missing time");
        check(PasteOffer.create(photo, normal, time(NOW - 1)) == null, "clock changed");
        check(PasteOffer.create(photo, normal, time(NOW + 120_000)) == null, "expired");
        check(PasteOffer.create(photo, normal, time(NOW + 120_000 - 1)) != null, "fresh");
        EditorInfo password = field(InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_VARIATION_WEB_PASSWORD);
        check(PasteOffer.create(photo, password, time(NOW)) == null, "password");
        for (int variation : new int[]{InputType.TYPE_TEXT_VARIATION_VISIBLE_PASSWORD,
                InputType.TYPE_TEXT_VARIATION_PASSWORD}) {
            check(PasteOffer.create(photo, field(InputType.TYPE_CLASS_TEXT | variation), time(NOW)) == null,
                    "password variant");
        }
        check(PasteOffer.create(photo, field(InputType.TYPE_CLASS_NUMBER), time(NOW)) == null, "numeric");
        EditorInfo privateField = field(InputType.TYPE_CLASS_TEXT);
        privateField.imeOptions = EditorInfo.IME_FLAG_NO_PERSONALIZED_LEARNING;
        check(PasteOffer.create(photo, privateField, time(NOW)) != null, "no-learning flag permits local preview");
        Target receiver = new Target(context);
        check(PasteSession.paste(offer, picture, normal, time(NOW), receiver), "paste action");
        check(!PasteSession.paste(offer, picture, field(InputType.TYPE_CLASS_TEXT), time(NOW), receiver), "editor replaced");
        check(!PasteSession.paste(offer, picture, normal, time(NOW - 1), receiver), "clock moved back on tap");
        normal.inputType |= InputType.TYPE_TEXT_VARIATION_PASSWORD;
        check(!PasteSession.paste(offer, picture, normal, time(NOW), receiver), "editor became private");
        normal.inputType = InputType.TYPE_CLASS_TEXT;
        check(!PasteSession.paste(offer, picture, normal, time(NOW + 120_000), receiver), "expired on tap");
        check(!PasteSession.paste(offer, file, normal, time(NOW), receiver), "MIME changed");
        check(!PasteSession.paste(offer, sample(NOW + 1, "image/png"), normal, time(NOW + 2), receiver), "newer clip");
        check(!PasteSession.paste(offer, null, normal, time(NOW), receiver), "cleared");
        check(!PasteSession.paste(offer, picture, normal, time(NOW), null), "no connection");
        check(PasteSession.paste(web, html.getDescription(), normal, time(NOW), receiver), "paste HTML via editor");
        check(!PasteSession.paste(web, picture, normal, time(NOW), receiver), "HTML changed");
        receiver.accept = false;
        check(!PasteSession.paste(offer, picture, normal, time(NOW), receiver), "editor rejected");
        check(receiver.count == 3, "no fallback or repeated submission");
        PersistableBundle extras = new PersistableBundle();
        extras.putBoolean(ClipDescription.EXTRA_IS_SENSITIVE, true);
        picture.setExtras(extras);
        check(PasteOffer.create(photo, normal, time(NOW)) == null, "sensitive");
        check(!PasteSession.paste(offer, picture, normal, time(NOW), receiver) && receiver.count == 3, "sensitive on tap");
        extras = new PersistableBundle();
        extras.putBoolean("mms_is_ververification_code", true);
        picture.setExtras(extras);
        check(!PasteOffer.mayOffer(picture, time(NOW)), "MIUI verification code");
        System.out.println("PASS quick paste image/file/HTML, mixed items, bindings, expiry and privacy");
    }
}
