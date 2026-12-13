package dev.hgnk.bimelayoutfix;

import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

import org.junit.Test;

public class ClipboardSupportTest {
    private static final String KEY = "is_support_miui_super_clipboard";

    @Test public void standardBaiduOnly() {
        assertTrue(ImageHooks.supports("com.baidu.input", KEY));
        assertFalse(ImageHooks.supports("com.baidu.input_mi", KEY));
        assertFalse(ImageHooks.supports("com.miui.phrase", KEY));
        assertFalse(ImageHooks.supports(null, KEY));
    }

    @Test public void exactKeyOnly() {
        assertFalse(ImageHooks.supports("com.baidu.input", KEY + "_extra"));
        assertFalse(ImageHooks.supports("com.baidu.input", "other"));
        assertFalse(ImageHooks.supports("com.baidu.input", null));
    }
}
