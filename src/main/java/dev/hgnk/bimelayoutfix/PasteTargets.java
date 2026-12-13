package dev.hgnk.bimelayoutfix;

/** Only short DEX member names and a listener name, never DexKit or clipboard objects. */
record PasteTargets(String dispatch, String bind, String label, String click, String enabled,
                    String eligible, String timestamp, String dismiss, String lookup, String listener) {
    String encode() {
        return String.join("\n", dispatch, bind, label, click, enabled, eligible, timestamp, dismiss,
                lookup, listener);
    }

    static PasteTargets decode(String value) {
        String[] parts = value.split("\n", -1);
        if (parts.length != 10) throw new IllegalArgumentException("cache field count");
        for (String part : parts) DexNames.member(part);
        return new PasteTargets(parts[0], parts[1], parts[2], parts[3], parts[4], parts[5],
                parts[6], parts[7], parts[8], parts[9]);
    }
}
