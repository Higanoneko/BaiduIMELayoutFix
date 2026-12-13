package dev.hgnk.bimelayoutfix;

import android.content.pm.ApplicationInfo;
import android.os.SystemClock;
import android.system.Os;

import java.io.DataOutputStream;
import java.io.File;
import java.io.FileOutputStream;

/** Separate app_process with a private test cache. Never starts or loads the installed IME. */
public final class ScanCheck {
    private static long[] cacheFiles(String directory) throws Exception {
        String prefix = directory + "/code_cache/dev.hgnk.bimelayoutfix-";
        return new long[]{Os.stat(prefix + "frame").st_ino, Os.stat(prefix + "paste").st_ino,
                Os.stat(prefix + "plugin").st_ino};
    }

    public static void main(String[] args) {
        try {
            run(args);
        } catch (Throwable failure) {
            // app_process otherwise sends uncaught assertions to Android's crash log.
            failure.printStackTrace(System.err);
            System.exit(1);
        }
    }

    private static void run(String[] args) throws Exception {
        ApplicationInfo info = new ApplicationInfo();
        info.sourceDir = args[0];
        info.dataDir = args[2];
        long start = SystemClock.elapsedRealtime();
        TargetStore first = new TargetStore(info);
        first.resolveHost();
        String frame = first.frame.join();
        PasteTargets paste = first.paste.join();
        PluginTargets plugin = first.plugin(args[1]);
        if (frame == null || paste == null || plugin == null) {
            throw new AssertionError("Missing or ambiguous DEX target");
        }
        if (args.length > 4 && !args[4].equals(paste.getDispatch())) {
            throw new AssertionError("Unexpected dispatch for the reference APK: " + paste.getDispatch());
        }
        long cold = SystemClock.elapsedRealtime() - start;
        System.out.println("PASS " + frame + " " + paste + " " + plugin);

        // AtomicFile replaces the inode on a write. A cache hit must not
        // produce new files even if a repeated scan would find the same names.
        long[] before = cacheFiles(info.dataDir);
        start = SystemClock.elapsedRealtime();
        TargetStore second = new TargetStore(info);
        second.resolveHost();
        if (!frame.equals(second.frame.join()) || !paste.equals(second.paste.join())
                || !plugin.equals(second.plugin(args[1]))
                || !java.util.Arrays.equals(before, cacheFiles(info.dataDir))
                || !paste.equals(PasteTargets.decode(paste.encode()))
                || !plugin.equals(PluginTargets.decode(plugin.encode()))) {
            throw new AssertionError("Cache did not reproduce the scan");
        }
        System.out.println("PASS target names round-trip, cold=" + cold
                + "ms second=" + (SystemClock.elapsedRealtime() - start) + "ms");

        // Keep the plugin APK key valid but remove the cached Glide entry point.
        // Only this cache should be repaired, leaving host resolution intact.
        File cache = new File(info.dataDir, "code_cache/dev.hgnk.bimelayoutfix-plugin");
        try (DataOutputStream out = new DataOutputStream(new FileOutputStream(cache))) {
            out.writeUTF(TargetStore.identity(new File(args[1])));
            String names = plugin.encode();
            out.writeUTF(names.substring(0, names.lastIndexOf('\n') + 1));
        }
        TargetStore recovery = new TargetStore(info);
        recovery.resolveHost();
        if (!plugin.equals(recovery.plugin(args[1]))) throw new AssertionError("Invalid plugin cache reused");
        long[] after = cacheFiles(info.dataDir);
        if (before[0] != after[0] || before[1] != after[1] || before[2] == after[2]) {
            throw new AssertionError("Expected only plugin cache to be replaced");
        }
        System.out.println("PASS missing Glide entry invalidates only the plugin cache");

        // Swap the APK path while preserving the cache. The synthetic DEX has
        // a different dispatch name, decoys and no layout code.
        info.sourceDir = args[3];
        TargetStore renamed = new TargetStore(info);
        renamed.resolveHost();
        PasteTargets expected = new PasteTargets("forward87", "bind74", "caption91", "clicked47",
                "accept12", "allowed62", "time16", "dismiss94", "component31", "Observer56");
        if (renamed.frame.join() != null || !expected.equals(renamed.paste.join())) {
            throw new AssertionError("APK change or independent selector failed");
        }
        System.out.println("PASS new APK, 10 renamed targets, unrelated methods and no frame");
    }
}
