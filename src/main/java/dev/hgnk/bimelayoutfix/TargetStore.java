package dev.hgnk.bimelayoutfix;

import android.content.pm.ApplicationInfo;
import android.os.Process;
import android.os.SystemClock;
import android.util.AtomicFile;
import android.util.Log;

import org.luckypray.dexkit.DexKitBridge;

import java.io.DataInputStream;
import java.io.DataOutputStream;
import java.io.File;
import java.io.FileOutputStream;
import java.io.IOException;
import java.util.concurrent.CompletableFuture;
import java.util.function.Function;

/** APK-scoped results in Android's disposable code cache. Only validated names cross threads. */
final class TargetStore {
    private static final String TAG = "BaiduIMELayoutFix";
    private static final String SCHEMA = "1";
    private final File directory;
    private final String host;
    final CompletableFuture<String> frame = new CompletableFuture<>();
    final CompletableFuture<PasteTargets> paste = new CompletableFuture<>();
    private String pluginKey;
    private PluginTargets plugin;

    TargetStore(ApplicationInfo info) {
        host = info.sourceDir;
        directory = new File(info.dataDir, "code_cache");
    }

    void start() {
        new Thread(this::resolveHost, "BimeDex").start();
    }

    void resolveHost() {
        long start = SystemClock.uptimeMillis();
        try {
            Process.setThreadPriority(Process.THREAD_PRIORITY_BACKGROUND);
            String key = identity(new File(host));
            String agent = read("frame", key, TargetStore::candidate);
            PasteTargets actions = read("paste", key, PasteTargets::decode);
            if (agent != null) frame.complete(agent);
            if (actions != null) paste.complete(actions);
            if (agent != null && actions != null) {
                Log.i(TAG, "Host targets cached");
                return;
            }
            System.loadLibrary("dexkit");
            try (DexKitBridge dex = DexKitBridge.create(host)) {
                dex.setThreadNum(2);
                if (agent == null) {
                    try {
                        agent = candidate(PanelDex.candidate(dex));
                        frame.complete(agent);
                        write("frame", key, agent);
                    } catch (RuntimeException | LinkageError e) {
                        unavailable("Frame", e);
                    }
                }
                if (actions == null) {
                    actions = PasteDex.scan(dex);
                    paste.complete(actions);
                    write("paste", key, actions.encode());
                }
            }
            Log.i(TAG, "Host targets scanned in " + (SystemClock.uptimeMillis() - start) + "ms");
        } catch (RuntimeException | LinkageError e) {
            unavailable("Host", e);
        } finally {
            frame.complete(null);
            paste.complete(null);
        }
    }

    // Prefer the prewarm from ImeService.onCreate. loadDex must have the names
    // before the plugin initializes its static capabilities. Never scan twice.
    synchronized PluginTargets plugin(String apk) {
        String key = identity(new File(apk));
        if (key.equals(pluginKey)) return plugin;
        long start = SystemClock.uptimeMillis();
        PluginTargets result = read("plugin", key, PluginTargets::decode);
        if (result == null) {
            result = PanelDex.plugin(apk);
            write("plugin", key, result.encode());
            Log.i(TAG, "Plugin targets scanned in " + (SystemClock.uptimeMillis() - start) + "ms");
        } else {
            Log.i(TAG, "Plugin targets cached");
        }
        plugin = result;
        pluginKey = key;
        return result;
    }

    static String identity(File apk) {
        long length = apk.length();
        if (length == 0) throw new IllegalArgumentException("missing APK");
        return SCHEMA + "|" + apk.getPath() + "|" + length + "|" + apk.lastModified();
    }

    private static String candidate(String name) {
        return DexNames.type(name, BaiduIme.HOST);
    }

    private AtomicFile file(String role) {
        return new AtomicFile(new File(directory, "dev.hgnk.bimelayoutfix-" + role));
    }

    private <T> T read(String role, String key, Function<String, T> parse) {
        try (DataInputStream in = new DataInputStream(file(role).openRead())) {
            if (key.equals(in.readUTF())) return parse.apply(in.readUTF());
        } catch (IOException | RuntimeException ignored) {
            // A new, cleared or invalid cache is just a miss.
        }
        return null;
    }

    private void write(String role, String key, String names) {
        AtomicFile cache = file(role);
        FileOutputStream stream = null;
        try {
            stream = cache.startWrite();
            DataOutputStream out = new DataOutputStream(stream);
            out.writeUTF(key);
            out.writeUTF(names);
            out.flush();
            cache.finishWrite(stream);
        } catch (IOException | RuntimeException ignored) {
            if (stream != null) cache.failWrite(stream);
        }
    }

    private static void unavailable(String area, Throwable ex) {
        Log.i(TAG, area + " discovery unavailable: " + ex.getClass().getSimpleName());
    }
}
