package dev.hgnk.bimelayoutfix

import android.content.pm.ApplicationInfo
import android.os.Process
import android.os.SystemClock
import android.util.AtomicFile
import android.util.Log
import org.luckypray.dexkit.DexKitBridge
import java.io.DataInputStream
import java.io.DataOutputStream
import java.io.File
import java.util.concurrent.CompletableFuture

/** APK-scoped results in the host's disposable code cache. Only validated names cross threads. */
internal class TargetStore(info: ApplicationInfo) {
    private val directory = File(info.dataDir, "code_cache")
    private val host = info.sourceDir
    @JvmField val frame = CompletableFuture<String?>()
    @JvmField val paste = CompletableFuture<PasteTargets?>()
    private var pluginCache: Pair<String, PluginTargets>? = null

    fun start() = Thread(::resolveHost, "BimeDex").start()

    fun resolveHost() {
        val start = SystemClock.uptimeMillis()
        try {
            optional("Host discovery") {
                Process.setThreadPriority(Process.THREAD_PRIORITY_BACKGROUND)
                val key = identity(File(host))
                read("frame", key, ::candidate)?.let(frame::complete)
                read("paste", key, PasteTargets::decode)?.let(paste::complete)
                if (frame.isDone && paste.isDone) {
                    Log.i(TAG, "Host targets cached")
                    return
                }
                System.loadLibrary("dexkit")
                DexKitBridge.create(host).use { dex ->
                    dex.setThreadNum(2)
                    if (!frame.isDone) optional("Frame discovery") {
                        val agent = candidate(PanelDex.candidate(dex))
                        frame.complete(agent)
                        write("frame", key, agent)
                    }
                    if (!paste.isDone) optional("Paste discovery") {
                        val actions = PasteDex(dex).resolve()
                        paste.complete(actions)
                        write("paste", key, actions.encode())
                    }
                }
                logScan("Host", start)
            }
        } finally {
            frame.complete(null)
            paste.complete(null)
        }
    }

    // loadDex needs the names before plugin initialization. Reuse the prewarm from ImeService.onCreate.
    @Synchronized
    fun plugin(apk: String): PluginTargets {
        val key = identity(File(apk))
        pluginCache?.let { (saved, names) -> if (key == saved) return names }
        val start = SystemClock.uptimeMillis()
        val cached = read("plugin", key, PluginTargets::decode)
        val names = if (cached == null) {
            PanelDex.plugin(apk).also {
                write("plugin", key, it.encode())
                logScan("Plugin", start)
            }
        } else {
            Log.i(TAG, "Plugin targets cached")
            cached
        }
        pluginCache = key to names
        return names
    }

    private fun logScan(area: String, start: Long) {
        val elapsed = SystemClock.uptimeMillis() - start
        Log.i(TAG, "$area targets scanned in $elapsed ms")
    }

    private fun candidate(name: String) = DexNames.type(name, BaiduIme.HOST)

    private fun file(role: String) = AtomicFile(File(directory, "dev.hgnk.bimelayoutfix-$role"))

    private fun <T> read(role: String, key: String, decode: (String) -> T): T? = optional {
        DataInputStream(file(role).openRead()).use { input ->
            if (input.readUTF() == key) decode(input.readUTF()) else null
        }
    }

    private fun write(role: String, key: String, names: String) {
        val cache = file(role)
        val stream = optional { cache.startWrite() } ?: return
        guarded({ optional { cache.failWrite(stream) } }) {
            val out = DataOutputStream(stream)
            out.writeUTF(key)
            out.writeUTF(names)
            out.flush()
            cache.finishWrite(stream)
        }
    }

    companion object {
        private const val SCHEMA = "1"

        @JvmStatic
        fun identity(apk: File): String {
            val length = apk.length()
            require(length > 0) { "missing APK" }
            return "$SCHEMA|$apk|$length|" + apk.lastModified()
        }
    }
}
