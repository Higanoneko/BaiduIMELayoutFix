package dev.hgnk.bimelayoutfix;

import android.content.Context;
import android.content.res.ColorStateList;
import android.content.res.Configuration;
import android.graphics.Color;
import android.graphics.drawable.ColorDrawable;
import android.graphics.drawable.GradientDrawable;
import android.view.View;
import android.widget.ImageView;
import android.widget.RelativeLayout;

import java.lang.reflect.Field;
import java.lang.reflect.Method;

/** Exercise the installed 5.7.8 color setter on a private copy of the plugin in app_process. */
final class GlassNightCheck {
    private static final String PLUGIN = "com.miui.phrase";

    private static void set(Class<?> type, String name, View view) throws Exception {
        Field field = type.getDeclaredField(name);
        field.setAccessible(true);
        field.set(null, view);
    }

    private static int id(Context c, String type, String name) {
        int id = c.getResources().getIdentifier(name, type, PLUGIN);
        if (id == 0) throw new AssertionError("missing plugin resource " + name);
        return id;
    }

    private static void expect(ImageView icon, Context context, boolean night) {
        Configuration config = new Configuration();
        config.uiMode = night ? Configuration.UI_MODE_NIGHT_YES : Configuration.UI_MODE_NIGHT_NO;
        Context themed = context.createConfigurationContext(config);
        int normal = themed.getColor(id(context, "color", "input_method_bottom_icon_color_unpressed"));
        int pressed = themed.getColor(id(context, "color", "input_method_bottom_icon_color_pressed"));
        ColorStateList tint = icon.getBackgroundTintList();
        int actual = tint.getColorForState(new int[0], 0);
        int down = tint.getColorForState(new int[]{android.R.attr.state_pressed}, 0);
        if (normal != actual || pressed != down) {
            throw new AssertionError(String.format("night=%s expected %08x/%08x got %08x/%08x",
                    night, normal, pressed, actual, down));
        }
    }

    static void run(Context base, ClassLoader plugin) throws Exception {
        Context context = base.createPackageContext(PLUGIN, 0);
        RelativeLayout bar = new RelativeLayout(context);
        ImageView left = new ImageView(context);
        ImageView right = new ImageView(context);
        left.setId(id(context, "id", "input_bottom_button_left"));
        right.setId(id(context, "id", "input_bottom_button_right"));
        for (ImageView icon : new ImageView[]{left, right}) {
            bar.addView(icon);
            icon.setBackground(new GradientDrawable());
        }
        Class<?> manager = plugin.loadClass("com.miui.inputmethod.InputMethodBottomManager");
        set(manager, "sBottomView", bar);
        set(manager, "sLeftButton", left);
        set(manager, "sRightButton", right);
        Method color = manager.getDeclaredMethod("customizeBottomViewColor",
                boolean.class, int.class, int.class, int.class);
        color.setAccessible(true);

        // A prior white navigation color produces black. Transparent navigation sends no reset.
        color.invoke(null, true, Color.WHITE, Color.BLACK, 0x66000000);
        ColorStateList stale = left.getBackgroundTintList();
        View carrier = new View(context);
        bar.addView(carrier);
        carrier.setTag("com.baidu.input.ime.glass.carrier");
        GlassButtons icons = GlassButtons.capture(left, right);
        left.setBackgroundColor(Color.TRANSPARENT);
        right.setBackgroundColor(Color.TRANSPARENT);
        GlassTint tint = new GlassTint();
        tint.rendered(carrier, true, left, right);
        carrier.setBackground(new ColorDrawable(0xff202020));
        icons.restore();
        expect(left, context, true);
        expect(right, context, true);
        ColorStateList fixed = left.getBackgroundTintList();
        for (int i = 0; i < 1000; i++) tint.afterLayout();
        if (left.getBackgroundTintList() != fixed || right.getBackgroundTintList() != fixed) {
            throw new AssertionError("recreated a stable palette");
        }
        ColorStateList custom = ColorStateList.valueOf(0xff48aade);
        right.setBackgroundTintList(custom);
        tint.afterLayout();
        carrier.setVisibility(View.GONE);
        tint.afterLayout();
        if (left.getBackgroundTintList() != stale || right.getBackgroundTintList() != custom) {
            throw new AssertionError("lost the original or the plugin's later change on exit");
        }

        carrier.setVisibility(View.VISIBLE);
        color.invoke(null, true, Color.BLACK, Color.WHITE, 0x66ffffff);
        ColorStateList valid = left.getBackgroundTintList();
        tint.rendered(carrier, true, left, right);
        if (left.getBackgroundTintList() != valid) throw new AssertionError("overrode valid night color");
        tint.rendered(carrier, false, left, right);
        expect(left, context, false);
        expect(right, context, false);
        tint.rendered(carrier, true, left, right);
        if (right.getBackgroundTintList() != valid) throw new AssertionError("theme switch did not release");
        color.invoke(null, true, Color.WHITE, Color.BLACK, 0x66000000);
        tint.afterLayout();
        expect(left, context, true);
        expect(right, context, true);
        right.setBackgroundTintList(ColorStateList.valueOf(Color.TRANSPARENT));
        tint.afterLayout();
        if (right.getBackgroundTintList().getDefaultColor() != Color.TRANSPARENT) {
            throw new AssertionError("overrode transparent state");
        }
        carrier.setBackground(null);
        tint.afterLayout();
        if (left.getBackgroundTintList().getDefaultColor() != Color.BLACK) {
            throw new AssertionError("retained glass colors after clearing the carrier");
        }
        System.out.println("PASS glass night/day, normal + pressed, late tint, 1000 stable passes and exit");
    }
}
