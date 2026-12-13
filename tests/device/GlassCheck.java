package dev.hgnk.bimelayoutfix;

import android.content.Context;
import android.content.res.ColorStateList;
import android.graphics.Color;
import android.graphics.drawable.ColorDrawable;
import android.graphics.drawable.Drawable;
import android.graphics.drawable.GradientDrawable;
import android.widget.FrameLayout;
import android.widget.ImageView;

/** Reproduce the 13.4 glass pass with real Android backgrounds, without loading the IME. */
final class GlassCheck {
    static void run(Context context) {
        FrameLayout bar = new FrameLayout(context);
        ImageView left = new ImageView(context);
        ImageView right = new ImageView(context);
        ImageView other = new ImageView(context);
        int[] clicks = {0};
        for (ImageView icon : new ImageView[]{left, right, other}) {
            bar.addView(icon);
            icon.setOnClickListener(v -> clicks[0]++);
            icon.setBackground(new GradientDrawable());
            icon.setBackgroundTintList(ColorStateList.valueOf(0x99000000));
        }
        Drawable first = left.getBackground();
        Drawable second = right.getBackground();
        ColorStateList tint = left.getBackgroundTintList();
        GlassButtons pair = GlassButtons.capture(left, right);
        for (ImageView icon : new ImageView[]{left, right, other}) {
            icon.setBackgroundColor(Color.TRANSPARENT);
        }
        if (left.getBackground() == first || right.getBackground() == second) {
            throw new AssertionError("glass control did not replace the icons");
        }
        pair.restore();
        // Dispatch to the actual listeners without asking the shell process to start Autofill.
        if (left.getBackground() != first || right.getBackground() != second
                || !(other.getBackground() instanceof ColorDrawable)
                || left.getBackgroundTintList() != tint || !left.callOnClick() || !right.callOnClick()
                || clicks[0] != 2) throw new AssertionError("lost native drawable, tint or click");

        // A plugin can change the shortcut or detach the old view during the pass.
        pair = GlassButtons.capture(left, right);
        Drawable replacement = new GradientDrawable();
        left.setBackground(replacement);
        right.setBackgroundColor(Color.TRANSPARENT);
        bar.removeView(right);
        pair.restore();
        if (left.getBackground() != replacement || right.getBackground() == second) {
            throw new AssertionError("overrode a plugin update");
        }
        pair = GlassButtons.capture(left, null);
        left.setBackgroundColor(Color.RED);
        pair.restore();
        if (!(left.getBackground() instanceof ColorDrawable color) || color.getColor() != Color.RED) {
            throw new AssertionError("unexpected non-transparent background overwritten");
        }
        System.out.println("PASS glass icon pair, tint, clicks, unrelated view, replacement and detach");
    }
}
