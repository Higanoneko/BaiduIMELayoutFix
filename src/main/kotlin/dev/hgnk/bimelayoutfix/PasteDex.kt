package dev.hgnk.bimelayoutfix

import dev.hgnk.bimelayoutfix.BaiduIme.API
import dev.hgnk.bimelayoutfix.BaiduIme.CLIPBOARD
import dev.hgnk.bimelayoutfix.BaiduIme.COCO
import dev.hgnk.bimelayoutfix.BaiduIme.CONTENT
import dev.hgnk.bimelayoutfix.BaiduIme.IMPLEMENTATION
import dev.hgnk.bimelayoutfix.BaiduIme.MANAGER
import dev.hgnk.bimelayoutfix.BaiduIme.SERVICE
import dev.hgnk.bimelayoutfix.BaiduIme.VIEWS
import dev.hgnk.bimelayoutfix.DexNames.only
import org.luckypray.dexkit.DexKitBridge
import org.luckypray.dexkit.result.FieldUsingType
import org.luckypray.dexkit.result.MethodData

/** Walk the host's paste flow once per APK, outside drawing and clipboard callbacks. */
internal class PasteDex(private val dex: DexKitBridge) {
    private companion object {
        const val VIEW_API = VIEWS + "IPasteView"
        const val SET_TEXT = "(Ljava/lang/String;)V"
        const val GET_TEXT = "()Ljava/lang/String;"
    }

    private fun method(owner: String, name: String, signature: String): MethodData {
        val type = owner.replace('.', '/')
        return checkNotNull(dex.getMethodData("L$type;->$name$signature")) { "missing $owner.$name" }
    }

    private fun Iterable<MethodData>.names(owner: String, signature: String) = mapNotNullTo(mutableSetOf()) {
        if (it.className == owner && it.descriptor.endsWith(signature) && !it.name.startsWith('<')) it.name else null
    }

    private fun MethodData.calls(owner: String, signature: String) = invokes.names(owner, signature)

    private fun declarations(owner: String, signature: String) =
        checkNotNull(dex.getClassData(owner)) { "missing $owner" }.methods.names(owner, signature)

    private fun MethodData.labels(access: FieldUsingType) = usingFields.mapNotNullTo(mutableSetOf()) {
        val field = it.field
        if (it.usingType == access && field.className == CONTENT && field.typeName == "java.lang.String") {
            field.name
        } else null
    }

    private fun listener(): String {
        val callbacks = dex.findMethod {
            searchPackages(CLIPBOARD.dropLast(1))
            matcher {
                name("onPrimaryClipChanged")
                paramCount(0)
            }
        }
        val listeners = mutableSetOf<String>()
        for (callback in callbacks) {
            val owner = callback.className
            if (!owner.startsWith(CLIPBOARD) || owner.indexOf('.', CLIPBOARD.length) != -1) continue
            if ("getPrimaryClip" in callback.calls("android.content.ClipboardManager", "()Landroid/content/ClipData;") &&
                "getText" in callback.calls("android.content.ClipData\$Item", "()Ljava/lang/CharSequence;") &&
                callback.calls(MANAGER, "(Ljava/lang/CharSequence;)V").isNotEmpty()) {
                listeners.add(owner.removePrefix(CLIPBOARD))
            }
        }
        return only("clipboard listener", listeners)
    }

    private fun dispatch(handler: MethodData): String {
        // Trace the interface into the real candidate wrapper. Several methods accept String.
        val matches = handler.calls(API, SET_TEXT).filterTo(mutableSetOf()) { name ->
            val impl = method(IMPLEMENTATION, name, SET_TEXT)
            impl.calls(VIEW_API, SET_TEXT).isNotEmpty() &&
                "getCandViewWrapper" in impl.calls(SERVICE, "()Lcom/baidu/input/CandViewWrapper;")
        }
        return only("paste dispatch", matches)
    }

    private fun click(read: String, dismissals: Set<String>): String {
        // Only the click handler reads the delayed text, submits it and dismisses the same row.
        val clicks = declarations(CONTENT, "()V").filterTo(mutableSetOf()) { name ->
            val action = method(CONTENT, name, "()V")
            read in action.calls(MANAGER, GET_TEXT) && action.calls(MANAGER, SET_TEXT).isNotEmpty() &&
                action.calls(MANAGER, "()V").any { it in dismissals }
        }
        return only("click", clicks)
    }

    fun resolve(): PasteTargets {
        val handler = method(SERVICE + "\$MainThreadHandler", "handleMessage", "(Landroid/os/Message;)V")
        val read = only("text getter", handler.calls(MANAGER, GET_TEXT))
        val dispatch = dispatch(handler)
        val bind = only("view binding", method(IMPLEMENTATION, dispatch, SET_TEXT).calls(VIEW_API, SET_TEXT))
        val writes = method(CONTENT, bind, SET_TEXT).labels(FieldUsingType.Write)
        val reads = method(CONTENT, "onDraw", "(Landroid/graphics/Canvas;)Z").labels(FieldUsingType.Read)
        val label = only("paste label", writes intersect reads)

        val show = method(SERVICE, "showPaste", "()V")
        val eligible = only("eligibility", show.calls(MANAGER, "()Z"))
        val times = method(MANAGER, eligible, "()Z").calls(MANAGER, "()J")
        val timestamp = only("copy timestamp", show.calls(MANAGER, "()J") intersect times)
        val lookup = only("component lookup", show.calls(COCO, "(Ljava/lang/Class;)Ljava/lang/Object;"))
        val dismissals = show.calls(MANAGER, "()V")
        val click = click(read, dismissals)
        val dismiss = only("dismissal", dismissals intersect method(CONTENT, click, "()V").calls(MANAGER, "()V"))
        val enabled = declarations(VIEW_API, "()Z")
        for (action in BaiduIme.TEXT_ACTIONS) enabled.retainAll(declarations(VIEWS + action, "()Z"))
        return PasteTargets(
            dispatch, bind, label, click, only("text actions", enabled),
            eligible, timestamp, dismiss, lookup, listener(),
        )
    }
}
