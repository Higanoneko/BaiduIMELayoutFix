package com.baidu.input.ime.glass

import android.graphics.drawable.Drawable
import android.view.View
import dev.hgnk.bimelayoutfix.GlassHook
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

// Test-only placeholder for the named parameter in the glass factory signature.
private class CornerRadii

@Suppress("UNUSED_PARAMETER")
class GlassFactoryTest {
    private object Renamed {
        @JvmStatic fun create(v: View, r: CornerRadii, night: Boolean, overlay: Boolean, top: Int): Drawable? = null
        @JvmStatic fun other(v: View, r: Any, night: Boolean, overlay: Boolean, top: Int): Drawable? = null
        @JvmStatic fun moved(v: View, r: CornerRadii, top: Int, night: Boolean, overlay: Boolean): Drawable? = null
        fun instance(v: View, r: CornerRadii, night: Boolean, overlay: Boolean, top: Int): Drawable? = null
    }

    private object Ambiguous {
        @JvmStatic fun a(v: View, r: CornerRadii, night: Boolean, overlay: Boolean, top: Int): Drawable? = null
        @JvmStatic fun b(v: View, r: CornerRadii, night: Boolean, overlay: Boolean, top: Int): Drawable? = null
    }

    @Test fun matchesTheFactoryAfterRenaming() {
        assertEquals("create", GlassHook.findFactory(Renamed::class.java)?.name)
    }

    @Test fun skipsMissingOrAmbiguousFactories() {
        assertNull(GlassHook.findFactory(CornerRadii::class.java))
        assertNull(GlassHook.findFactory(Ambiguous::class.java))
    }
}
