package dev.hgnk.bimelayoutfix;

import java.util.Set;

/** Structural matches must be unique. Cache entries must stay within the expected namespace. */
final class DexNames {
    private DexNames() {}

    static <T> T only(String role, Set<T> matches) {
        if (matches.size() != 1) throw new IllegalStateException(role + " matches=" + matches.size());
        return matches.iterator().next();
    }

    static String member(String name) {
        if (name.isEmpty() || name.length() > 160) throw new IllegalArgumentException("cache length");
        for (int i = 0; i < name.length(); i++) {
            if (!Character.isJavaIdentifierPart(name.charAt(i))) {
                throw new IllegalArgumentException("cache name");
            }
        }
        return name;
    }

    static String type(String name, String prefix) {
        if (!name.startsWith(prefix) || name.length() > 256) {
            throw new IllegalArgumentException("cache class");
        }
        for (String segment : name.substring(prefix.length()).split("\\.", -1)) member(segment);
        return name;
    }
}
