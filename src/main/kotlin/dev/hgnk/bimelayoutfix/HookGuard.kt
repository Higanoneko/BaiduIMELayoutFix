package dev.hgnk.bimelayoutfix

import android.util.Log

internal const val TAG = "BaiduIMELayoutFix"

/** Guard module work only. A host call (chain.proceed) must run exactly once and propagate failures. */
internal inline fun <T> guarded(onFailure: (Throwable) -> T, block: () -> T): T = try {
    block()
} catch (e: Exception) {
    onFailure(e)
} catch (e: LinkageError) {
    onFailure(e)
}

internal inline fun <T> optional(area: String? = null, block: () -> T): T? = guarded({
    if (area != null) Log.i(TAG, "$area unavailable: " + it.javaClass.simpleName)
    null
}, block)
