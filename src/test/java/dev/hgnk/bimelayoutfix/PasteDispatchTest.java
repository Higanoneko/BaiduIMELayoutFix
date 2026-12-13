package dev.hgnk.bimelayoutfix;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertNotEquals;
import static org.junit.Assert.assertThrows;

import java.util.Set;
import java.nio.file.Files;
import java.nio.file.Path;

import org.junit.Test;

public class PasteDispatchTest {
    interface OldApi { void Wj(String value); }
    interface NewApi {
        void Oi(String value);
        void V1(String value);
        void i4(String value);
        void tk(String value);
    }
    interface Unknown { void renamed(String value); }
    interface DifferentReturn { boolean tk(String value); }

    static class Old implements OldApi {
        @Override public void Wj(String value) {}
    }
    static class Current implements NewApi {
        @Override public void Oi(String value) {}
        @Override public void V1(String value) {}
        @Override public void i4(String value) {}
        @Override public void tk(String value) {}
    }
    static class Future implements Unknown {
        @Override public void renamed(String value) {}
        public void Wj(String value) {}
    }
    static class Changed implements DifferentReturn {
        @Override public boolean tk(String value) { return true; }
    }

    @Test public void newNameCanBeSelectedWithoutAddingItToTheModule() throws Exception {
        assertEquals(Future.class.getDeclaredMethod("renamed", String.class),
                PasteBindings.pasteDispatch(Unknown.class, Future.class, "renamed"));
    }

    @Test public void preserves133Dispatch() throws Exception {
        assertEquals(Old.class.getDeclaredMethod("Wj", String.class),
                PasteBindings.pasteDispatch(OldApi.class, Old.class, "Wj"));
    }

    @Test public void selects134DispatchAmongOtherStringMethods() throws Exception {
        assertEquals(Current.class.getDeclaredMethod("tk", String.class),
                PasteBindings.pasteDispatch(NewApi.class, Current.class, "tk"));
    }

    @Test public void requiresOneMatchingCallPath() {
        assertThrows(IllegalStateException.class, () -> DexNames.only("dispatch", Set.of()));
        assertThrows(IllegalStateException.class, () -> DexNames.only("dispatch", Set.of("n", "z")));
        assertEquals("next", DexNames.only("dispatch", Set.of("next")));
    }

    @Test public void rejectsCorruptCachedNames() {
        PasteTargets names = new PasteTargets("newName", "bind", "label", "click", "enabled",
                "eligible", "time", "dismiss", "component", "listener");
        assertEquals(names, PasteTargets.decode(names.encode()));
        assertThrows(IllegalArgumentException.class, () -> PasteTargets.decode("invalid"));
        assertThrows(IllegalArgumentException.class, () -> PasteTargets.decode(
                names.encode().replace("listener", "other.package.Listener")));
    }

    @Test public void replacingApkInvalidatesCachedTargetNames() throws Exception {
        Path apk = Files.createTempFile("bime-fixture", ".apk");
        try {
            Files.write(apk, new byte[]{1});
            String before = TargetStore.identity(apk.toFile());
            assertEquals(before, TargetStore.identity(apk.toFile()));
            Files.write(apk, new byte[]{2, 3});
            assertNotEquals(before, TargetStore.identity(apk.toFile()));
        } finally {
            Files.deleteIfExists(apk);
        }
    }

    @Test public void unrelatedHelperCannotBeHooked() {
        assertThrows(NoSuchMethodException.class,
                () -> PasteBindings.pasteDispatch(Unknown.class, Future.class, "Wj"));
    }

    @Test public void rejectsChangedReturnType() {
        assertThrows(NoSuchMethodException.class,
                () -> PasteBindings.pasteDispatch(DifferentReturn.class, Changed.class, "tk"));
    }
}
