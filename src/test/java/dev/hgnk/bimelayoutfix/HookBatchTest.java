package dev.hgnk.bimelayoutfix;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertThrows;

import java.lang.reflect.Method;
import java.util.ArrayList;
import java.util.List;

import org.junit.Test;

import io.github.libxposed.api.XposedInterface.Chain;

public class HookBatchTest {
    @Test public void failedInstallReleasesOnlyThisFeatureInReverseOrder() throws Exception {
        List<String> removed = new ArrayList<>();
        Method first = String.class.getMethod("length");
        Method second = String.class.getMethod("isEmpty");
        Method third = String.class.getMethod("trim");
        HookBatch.Registrar registry = (method, callback) -> {
            if (method == third) throw new IllegalStateException("unavailable");
            return () -> removed.add(method.getName());
        };

        HookBatch.install(registry, hooks -> hooks.on(String.class.getMethod("strip"), Chain::proceed));
        assertThrows(IllegalStateException.class, () -> HookBatch.install(registry, hooks -> {
            hooks.on(first, Chain::proceed);
            hooks.on(second, Chain::proceed);
            hooks.on(third, Chain::proceed);
        }));
        assertEquals(List.of("isEmpty", "length"), removed);
    }

    @Test public void brokenUnhookCannotHideTheOriginalFailureOrStopCleanup() {
        List<String> removed = new ArrayList<>();
        HookBatch.Registrar registry = (method, callback) -> () -> {
            removed.add(method.getName());
            if ("isEmpty".equals(method.getName())) throw new LinkageError("detached");
        };
        NoSuchMethodException failure = assertThrows(NoSuchMethodException.class, () ->
                HookBatch.install(registry, hooks -> {
                    hooks.on(String.class.getMethod("length"), Chain::proceed);
                    hooks.on(String.class.getMethod("isEmpty"), Chain::proceed);
                    throw new NoSuchMethodException("missing entry");
                }));
        assertEquals("missing entry", failure.getMessage());
        assertEquals("detached", failure.getSuppressed()[0].getMessage());
        assertEquals(List.of("isEmpty", "length"), removed);
    }
}
