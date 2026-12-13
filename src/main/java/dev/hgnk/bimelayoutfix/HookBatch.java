package dev.hgnk.bimelayoutfix;

import java.lang.reflect.Method;
import java.util.ArrayDeque;
import java.util.Deque;

import io.github.libxposed.api.XposedInterface;
import io.github.libxposed.api.XposedInterface.Hooker;

/** Roll back partial registration within one feature, in reverse install order. */
@FunctionalInterface
interface HookBatch {
    void on(Method target, Hooker callback);

    @FunctionalInterface
    interface Plan {
        void register(HookBatch hooks) throws ReflectiveOperationException;
    }

    @FunctionalInterface
    interface Registrar {
        Runnable bind(Method target, Hooker callback);
    }

    static void install(XposedInterface api, Plan plan) throws ReflectiveOperationException {
        install((target, callback) -> api.hook(target).intercept(callback)::unhook, plan);
    }

    static void install(Registrar registry, Plan plan) throws ReflectiveOperationException {
        Deque<Runnable> rollback = new ArrayDeque<>();
        try {
            plan.register((target, callback) -> rollback.push(registry.bind(target, callback)));
        } catch (ReflectiveOperationException | RuntimeException | LinkageError failure) {
            for (Runnable undo : rollback) {
                try {
                    undo.run();
                } catch (RuntimeException | LinkageError cleanup) {
                    if (cleanup != failure) failure.addSuppressed(cleanup);
                }
            }
            throw failure;
        }
    }
}
