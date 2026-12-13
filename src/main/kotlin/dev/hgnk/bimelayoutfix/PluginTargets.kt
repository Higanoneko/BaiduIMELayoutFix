package dev.hgnk.bimelayoutfix

/** Class and method names from the bottom plugin, never from Baidu's copy of Glide. */
internal data class PluginTargets(
    val manager: String, val supportsUri: String, val commit: String, val util: String,
    val metadata: String, val glide: String, val initialize: String,
) {
    fun encode() = listOf(manager, supportsUri, commit, util, metadata, glide, initialize).joinToString("\n")

    companion object {
        @JvmStatic
        fun decode(text: String): PluginTargets {
            val p = text.split('\n')
            require(p.size == 7) { "plugin target cache" }
            return PluginTargets(
                DexNames.type(p[0], "com.miui.inputmethod."), DexNames.member(p[1]), DexNames.member(p[2]),
                DexNames.type(p[3], "com.miui.inputmethod."), DexNames.member(p[4]),
                DexNames.type(p[5], "com.bumptech.glide."), DexNames.member(p[6]),
            )
        }
    }
}
