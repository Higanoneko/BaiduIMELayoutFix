package dev.hgnk.bimelayoutfix;

/** Class and method names from the bottom plugin, never from Baidu's copy of Glide. */
record PluginTargets(String manager, String supportsUri, String commit, String util, String metadata,
                     String glide, String initialize) {
    String encode() {
        return String.join("\n", manager, supportsUri, commit, util, metadata, glide, initialize);
    }

    static PluginTargets decode(String text) {
        String[] p = text.split("\n", -1);
        if (p.length != 7) throw new IllegalArgumentException("plugin target cache");
        return new PluginTargets(DexNames.type(p[0], "com.miui.inputmethod."),
                DexNames.member(p[1]), DexNames.member(p[2]),
                DexNames.type(p[3], "com.miui.inputmethod."), DexNames.member(p[4]),
                DexNames.type(p[5], "com.bumptech.glide."), DexNames.member(p[6]));
    }
}
