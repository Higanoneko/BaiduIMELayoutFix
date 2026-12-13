package dev.hgnk.bimelayoutfix

import io.github.libxposed.api.XposedInterface
import io.github.libxposed.api.XposedInterface.Hooker
import java.lang.reflect.Method

/** Roll back only the current feature, in reverse order, even if an unhook fails. */
internal fun interface HookBatch {
    fun on(target: Method, callback: Hooker)

    fun interface Registrar {
        fun bind(target: Method, callback: Hooker): Runnable
    }

    fun interface Plan {
        @Throws(ReflectiveOperationException::class)
        fun register(hooks: HookBatch)
    }

    companion object {
        fun install(api: XposedInterface, plan: Plan) = install(Registrar { method, callback ->
            val handle = api.hook(method).intercept(callback)
            Runnable { handle.unhook() }
        }, plan)

        @JvmStatic
        @Throws(ReflectiveOperationException::class)
        fun install(registry: Registrar, plan: Plan) {
            val rollback = ArrayDeque<Runnable>()
            guarded({ failure ->
                for (undo in rollback) {
                    guarded({ if (it !== failure) failure.addSuppressed(it) }) { undo.run() }
                }
                throw failure
            }) {
                plan.register { target, callback -> rollback.addFirst(registry.bind(target, callback)) }
            }
        }
    }
}
