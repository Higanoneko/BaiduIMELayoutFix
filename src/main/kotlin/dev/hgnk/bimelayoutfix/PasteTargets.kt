package dev.hgnk.bimelayoutfix

/** Only short DEX member names and a listener name, never DexKit or clipboard objects. */
internal data class PasteTargets(
    val dispatch: String, val bind: String, val label: String, val click: String, val enabled: String,
    val eligible: String, val timestamp: String, val dismiss: String, val lookup: String, val listener: String,
) {
    fun encode() = listOf(dispatch, bind, label, click, enabled, eligible, timestamp, dismiss, lookup, listener)
        .joinToString("\n")

    companion object {
        @JvmStatic
        fun decode(value: String): PasteTargets {
            val p = value.split('\n')
            require(p.size == 10) { "cache field count" }
            p.forEach(DexNames::member)
            return PasteTargets(p[0], p[1], p[2], p[3], p[4], p[5], p[6], p[7], p[8], p[9])
        }
    }
}
