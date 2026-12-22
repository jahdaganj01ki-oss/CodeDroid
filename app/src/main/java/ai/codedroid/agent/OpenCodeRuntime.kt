package ai.codedroid.agent

import android.content.Context
import java.io.File
import java.net.HttpURLConnection
import java.net.URL
import java.util.Base64

/**
 * Runs the embedded OpenCode runtime (libopencode.so, an aarch64 Bionic
 * build of OpenCode) as a local server on this phone. The Zen free models
 * only run inside OpenCode itself, so CodeDroid ships OpenCode and talks
 * to it over localhost — no PC, no Termux, no API key.
 */
object OpenCodeRuntime {

    const val BASE_URL = "http://127.0.0.1:4097"

    /** Local-only server password, set via OPENCODE_SERVER_PASSWORD. */
    const val PASSWORD = "codedroid-local"

    @Volatile
    private var process: Process? = null

    fun isRunning(): Boolean = process?.isAlive == true

    fun logFile(context: Context): File = File(context.filesDir, "opencode.log")

    fun logTail(context: Context, maxChars: Int = 2000): String =
        runCatching { logFile(context).readText().takeLast(maxChars) }.getOrDefault("")

    /** HTTP status of a local endpoint, or -1 on connection failure. */
    fun probe(path: String): Int = try {
        val connection = URL(BASE_URL + path).openConnection() as HttpURLConnection
        connection.connectTimeout = 2000
        connection.readTimeout = 5000
        val credentials = Base64.getEncoder()
            .encodeToString("opencode:$PASSWORD".toByteArray(Charsets.UTF_8))
        connection.setRequestProperty("Authorization", "Basic $credentials")
        val code = connection.responseCode
        runCatching { connection.inputStream?.close() }
        runCatching { connection.errorStream?.close() }
        connection.disconnect()
        code
    } catch (e: Exception) {
        -1
    }

    /** True if the local OpenCode server answers its health endpoint. */
    fun isHealthy(): Boolean =
        probe("/api/model") in 200..299 || probe("/api/health") in 200..299

    fun diagnostics(): String =
        "Health=${probe("/api/health")}, Root=${probe("/")}, Modelle=${probe("/api/model")}" 

    /**
     * Starts the embedded server if needed and waits until it answers.
     * Must be called from a background dispatcher. Returns a status text.
     */
    @Synchronized
    fun ensureStarted(context: Context): String {
        if (isHealthy()) return "OpenCode läuft bereits auf dem Handy."
        if (isRunning()) {
            val deadline = System.currentTimeMillis() + 30_000
            while (System.currentTimeMillis() < deadline) {
                if (isHealthy()) return "OpenCode läuft auf dem Handy (Port 4097)."
                if (!isRunning()) break
                Thread.sleep(500)
            }
            if (isRunning()) {
                return "OpenCode-Prozess läuft, antwortet aber nicht wie erwartet " +
                    "(${diagnostics()}). Log: ${logTail(context, 800).trim()}"
            }
        }
        val binary = File(context.applicationInfo.nativeLibraryDir, "libopencode.so")
        if (!binary.exists()) {
            return "Eingebettete OpenCode-Runtime fehlt in dieser APK " +
                "(nativeLibraryDir=${context.applicationInfo.nativeLibraryDir})."
        }
        val home = File(context.filesDir, "opencode-home").apply { mkdirs() }
        val config = File(home, ".config").apply { mkdirs() }
        val data = File(home, ".local/share").apply { mkdirs() }
        val cache = File(context.cacheDir, "opencode").apply { mkdirs() }
        val work = File(home, "workspace").apply { mkdirs() }
        return try {
            val builder = ProcessBuilder(
                binary.absolutePath,
                "serve", "--hostname", "127.0.0.1", "--port", "4097"
            )
            builder.directory(work)
            builder.redirectErrorStream(true)
            builder.redirectOutput(ProcessBuilder.Redirect.appendTo(logFile(context)))
            builder.environment().apply {
                put("HOME", home.absolutePath)
                put("XDG_CONFIG_HOME", config.absolutePath)
                put("XDG_DATA_HOME", data.absolutePath)
                put("XDG_CACHE_HOME", cache.absolutePath)
                put("TMPDIR", cache.absolutePath)
                put("PATH", "/system/bin:/system/xbin")
                put("TERM", "dumb")
                put("OPENCODE_DISABLE_AUTOUPDATE", "1")
                put("OPENCODE_SERVER_PASSWORD", PASSWORD)
                put("OPENCODE_PASSWORD", PASSWORD)
                put("OPENCODE_SERVER_USERNAME", "opencode")
            }
            process = builder.start()
            val deadline = System.currentTimeMillis() + 45_000
            while (System.currentTimeMillis() < deadline) {
                if (isHealthy()) return "OpenCode läuft auf dem Handy (Port 4097)."
                if (process?.isAlive != true) break
                Thread.sleep(500)
            }
            val tail = logTail(context, 600).trim()
            "OpenCode-Server antwortet noch nicht (${diagnostics()})." +
                if (tail.isNotBlank()) " Log: $tail" else ""
        } catch (e: Exception) {
            "OpenCode konnte nicht gestartet werden: ${e.message ?: e.javaClass.simpleName}"
        }
    }

    fun stop() {
        process?.destroy()
        process = null
    }
}
