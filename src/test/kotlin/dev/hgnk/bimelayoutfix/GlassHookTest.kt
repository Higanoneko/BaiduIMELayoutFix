package dev.hgnk.bimelayoutfix

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

@Suppress("UNUSED_PARAMETER")
class GlassHookTest {
    private class Ime

    private object Renamed {
        @JvmStatic fun futureName(ime: Ime, width: Int, height: Int) = true
        @JvmStatic fun wrongOwner(ime: Any, width: Int, height: Int) = true
        @JvmStatic fun wrongResult(ime: Ime, width: Int, height: Int) = Unit
        @JvmStatic fun otherPass(ime: Ime, width: Int) = true
        fun instanceOnly(ime: Ime, width: Int, height: Int) = true
    }

    private object Ambiguous {
        @JvmStatic fun first(ime: Ime, width: Int, height: Int) = true
        @JvmStatic fun second(ime: Ime, width: Int, height: Int) = false
    }

    @Test fun acceptsOnlyTheStaticOuterPassRegardlessOfName() {
        assertEquals("futureName", GlassHook.findApply(Renamed::class.java, Ime::class.java)?.name)
    }

    @Test fun leavesUnknownAndAmbiguousVersionsAlone() {
        assertNull(GlassHook.findApply(Ime::class.java, Ime::class.java))
        assertNull(GlassHook.findApply(Ambiguous::class.java, Ime::class.java))
    }
}
