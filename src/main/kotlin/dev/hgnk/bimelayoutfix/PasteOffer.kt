package dev.hgnk.bimelayoutfix

import android.content.ClipData
import android.content.ClipDescription
import android.text.InputType
import android.view.inputmethod.EditorInfo
import java.lang.ref.WeakReference

/** Never retain a ClipData, URI, span, editor or connection in a candidate. */
internal class PasteOffer private constructor(
    @JvmField val kind: Kind,
    @JvmField val label: String,
    @JvmField val timestamp: Long,
    editor: EditorInfo,
    private val deadline: Long,
) {
    enum class Kind(val prefix: String) { IMAGE("【图片】"), FILE("【文件】"), HTML("") }

    private val editor = WeakReference(editor)

    fun matches(clip: ClipDescription?, current: EditorInfo?, now: PasteTime): Boolean {
        if (!allows(current) || editor.get() !== current || clip == null || !mayOffer(clip, now) ||
            timestamp != clip.timestamp || now.elapsed >= deadline) return false
        return when (kind) {
            Kind.IMAGE -> clip.containsType("image/")
            Kind.FILE -> !clip.containsType("image/")
            Kind.HTML -> clip.containsType("text/html")
        }
    }

    fun remaining(now: PasteTime) = minOf(now.remaining(timestamp), deadline - now.elapsed).coerceAtLeast(0)

    companion object {
        private const val MAX_PREVIEW = 7000 // Xiaomi BDClipboardManager.startProcess

        fun allows(editor: EditorInfo?): Boolean {
            val type = editor?.inputType ?: return false
            if (type and InputType.TYPE_MASK_CLASS != InputType.TYPE_CLASS_TEXT) return false
            return when (type and InputType.TYPE_MASK_VARIATION) {
                InputType.TYPE_TEXT_VARIATION_PASSWORD,
                InputType.TYPE_TEXT_VARIATION_VISIBLE_PASSWORD,
                InputType.TYPE_TEXT_VARIATION_WEB_PASSWORD -> false
                else -> true
            }
        }

        // Inspect metadata first. Leave ordinary text to Baidu.
        @JvmStatic
        fun mayOffer(clip: ClipDescription?, now: PasteTime): Boolean {
            if (clip == null || now.remaining(clip.timestamp) == 0L) return false
            clip.extras?.let {
                if (it.getBoolean(ClipDescription.EXTRA_IS_SENSITIVE) ||
                    it.getBoolean("mms_is_ververification_code")) return false
            }
            return (0 until clip.mimeTypeCount).any {
                val type = clip.getMimeType(it)
                type != null && type != ClipDescription.MIMETYPE_TEXT_PLAIN
            }
        }

        private fun ClipDescription.containsType(prefix: String) =
            (0 until mimeTypeCount).any { getMimeType(it)?.startsWith(prefix) == true }

        @JvmStatic
        fun create(data: ClipData?, editor: EditorInfo?, now: PasteTime): PasteOffer? {
            if (data == null || editor == null || !allows(editor)) return null
            val clip = data.description
            if (!mayOffer(clip, now)) return null

            // Xiaomi gives text precedence within each item. Never open or stringify a URI.
            val hasUri = (0 until data.itemCount).any {
                val item = data.getItemAt(it)
                item.text == null && item.uri != null
            }
            val kind = when {
                hasUri -> if (clip.containsType("image/")) Kind.IMAGE else Kind.FILE
                clip.containsType("text/html") -> Kind.HTML
                else -> return null
            }
            // A fresh StringBuilder.toString() gives every binding its own identity, even for a bare prefix.
            val label = buildString {
                append(kind.prefix)
                for (i in 0 until data.itemCount) {
                    if (length >= MAX_PREVIEW) break
                    val text = data.getItemAt(i).text ?: continue
                    append(text, 0, minOf(text.length, MAX_PREVIEW - length))
                }
                if (isNotEmpty() && last().isHighSurrogate()) setLength(length - 1)
            }
            if (label.isEmpty()) return null
            val time = clip.timestamp
            return PasteOffer(kind, label, time, editor, now.elapsed + now.remaining(time))
        }
    }
}
