package dev.hgnk.bimelayoutfix

/** Fail closed on ambiguous structural matches or cache names outside the expected namespace. */
internal object DexNames {
    @JvmStatic
    fun <T> only(role: String, matches: Set<T>): T {
        check(matches.size == 1) { "$role matches=" + matches.size }
        return matches.single()
    }

    fun member(name: String): String {
        require(name.length in 1..160 && name.all(Character::isJavaIdentifierPart)) { "cache name" }
        return name
    }

    fun type(name: String, prefix: String): String {
        require(name.startsWith(prefix) && name.length <= 256) { "cache class" }
        name.removePrefix(prefix).split('.').forEach(::member)
        return name
    }
}
