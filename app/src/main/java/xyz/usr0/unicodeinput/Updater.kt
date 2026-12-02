package xyz.usr0.unicodeinput

import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import org.json.JSONObject
import rikka.shizuku.Shizuku
import java.io.File
import java.io.IOException
import java.net.HttpURLConnection
import java.net.URL
import java.security.MessageDigest

enum class ShizukuState { NOT_RUNNING, NO_PERMISSION, READY }

/**
 * Self-update through Shizuku. Reads the update manifest (`latest.json`, written by
 * publish.sh) from `BuildConfig.UPDATE_MANIFEST_URL`; if it lists a newer build, downloads
 * the APK, checks its SHA-256, and installs it with a Shizuku-run `pm install`, then
 * reopens the app. Builds without a manifest URL have no update check ([enabled]).
 *
 * It never force-stops the app: Android turns off the accessibility service of a
 * force-stopped app, so the user would have to switch it back on after every update.
 * `pm install -r` replaces the app in place and the service stays enabled.
 *
 * Blocking: call off the main thread.
 */
class Updater(private val context: Context, private val onStatus: (String) -> Unit) {
    companion object {
        val MANIFEST_URL: String = BuildConfig.UPDATE_MANIFEST_URL

        /** Whether this build knows where to look for updates. */
        val enabled: Boolean get() = MANIFEST_URL.isNotEmpty()
        const val SHIZUKU_PERMISSION_REQ = 4101

        fun shizukuState(): ShizukuState = when {
            !runCatching { Shizuku.pingBinder() }.getOrDefault(false) -> ShizukuState.NOT_RUNNING
            runCatching { Shizuku.checkSelfPermission() == PackageManager.PERMISSION_GRANTED }
                .getOrDefault(false) -> ShizukuState.READY
            else -> ShizukuState.NO_PERMISSION
        }
    }

    private data class Manifest(val versionCode: Int, val versionName: String, val sha256: String, val apkUrl: String)

    /**
     * Checks for a newer build and installs it if Shizuku allows. [interactive] is true
     * when the user asked: only then does it ask Shizuku for permission or, without
     * Shizuku, open the APK link in the browser.
     */
    fun checkAndUpdate(interactive: Boolean) {
        try {
            status("Checking for updates…")
            val m = try {
                fetchManifest()
            } catch (e: IOException) {
                status("Can't reach the update server.")
                Diag.log("update", "result" to "unreachable", "what" to e.toString())
                return
            }
            val installed = BuildConfig.VERSION_CODE
            if (m.versionCode <= installed) {
                status("Up to date (${BuildConfig.VERSION_NAME}).")
                return
            }
            val label = m.versionName.ifEmpty { m.versionCode.toString() }

            when (shizukuState()) {
                ShizukuState.NOT_RUNNING -> {
                    status("Update available ($label). Start Shizuku to install it here" +
                        if (interactive) ", or install it from the browser." else ".")
                    if (interactive) openInBrowser(m.apkUrl)
                    return
                }
                ShizukuState.NO_PERMISSION -> {
                    status("Update available ($label). Allow Unicode Input in Shizuku, then check again.")
                    if (interactive) runCatching { Shizuku.requestPermission(SHIZUKU_PERMISSION_REQ) }
                    return
                }
                ShizukuState.READY -> Unit
            }

            status("Downloading $label…")
            val apk = File(context.cacheDir, "update-${m.versionCode}.apk")
            try {
                val got = downloadToFile(m.apkUrl, apk)
                if (!got.equals(m.sha256, ignoreCase = true)) {
                    status("Download was corrupted (checksum mismatch). Try again.")
                    Diag.log("update", "result" to "hash_mismatch", "vc" to m.versionCode)
                    return
                }
                status("Installing $label…")
                Diag.log("update", "result" to "installing", "from" to installed, "to" to m.versionCode)
                // If this works, the app is replaced and this process ends here.
                val (code, log) = installViaShizuku(apk)
                status("Install failed (exit $code): ${log.trim().take(200)}")
                Diag.log("update", "result" to "install_failed", "exit" to code, "log" to log.trim().take(300))
            } finally {
                apk.delete()
            }
        } catch (t: Throwable) {
            status("Update error: ${t.javaClass.simpleName}: ${t.message}")
            Diag.log("update", "result" to "error", "what" to t.toString())
        }
    }

    private fun status(s: String) = onStatus(s)

    private fun fetchManifest(): Manifest {
        val conn = (URL(MANIFEST_URL).openConnection() as HttpURLConnection).apply {
            connectTimeout = 10_000
            readTimeout = 20_000
            useCaches = false
        }
        try {
            if (conn.responseCode !in 200..299) throw IOException("HTTP ${conn.responseCode} for $MANIFEST_URL")
            val json = JSONObject(conn.inputStream.use { String(it.readBytes(), Charsets.UTF_8) })
            if (json.optString("applicationId") != context.packageName) {
                throw IOException("manifest is for ${json.optString("applicationId")}")
            }
            return Manifest(
                json.getInt("versionCode"),
                json.optString("versionName"),
                json.getString("sha256"),
                json.getString("url"),
            )
        } finally {
            conn.disconnect()
        }
    }

    /** Downloads [urlStr] to [file] and returns its SHA-256 as hex. */
    private fun downloadToFile(urlStr: String, file: File): String {
        val conn = (URL(urlStr).openConnection() as HttpURLConnection).apply {
            connectTimeout = 15_000
            readTimeout = 60_000
        }
        try {
            if (conn.responseCode !in 200..299) throw IOException("HTTP ${conn.responseCode} for $urlStr")
            val md = MessageDigest.getInstance("SHA-256")
            conn.inputStream.use { ins ->
                file.outputStream().use { out ->
                    val buf = ByteArray(64 * 1024)
                    while (true) {
                        val n = ins.read(buf)
                        if (n < 0) break
                        md.update(buf, 0, n)
                        out.write(buf, 0, n)
                    }
                }
            }
            return md.digest().joinToString("") { "%02x".format(it) }
        } finally {
            conn.disconnect()
        }
    }

    /**
     * Streams the APK into `pm install` run by Shizuku (as the shell user), then reopens
     * the app. The shell command outlives this process, which the install ends. Returns
     * the exit code and output, which only arrive if something failed.
     */
    private fun installViaShizuku(apk: File): Pair<Int, String> {
        val pkg = context.packageName
        val activity = MainActivity::class.java.name
        val cmd = arrayOf("sh", "-c", "pm install -r -S ${apk.length()} && am start -n $pkg/$activity")
        // Shizuku.newProcess is hidden in API 13 but still the simplest way to pipe stdin.
        val newProcess = Shizuku::class.java.getDeclaredMethod(
            "newProcess", Array<String>::class.java, Array<String>::class.java, String::class.java,
        ).apply { isAccessible = true }
        val process = newProcess.invoke(null, cmd, null, null) as Process
        val log = StringBuilder()
        val drain = { stream: java.io.InputStream ->
            Thread { runCatching { stream.bufferedReader().forEachLine { synchronized(log) { log.appendLine(it) } } } }
                .also { it.start() }
        }
        val out = drain(process.inputStream)
        val err = drain(process.errorStream)
        apk.inputStream().use { ins -> process.outputStream.use { ins.copyTo(it, 64 * 1024) } }
        val exit = process.waitFor()
        out.join(2_000)
        err.join(2_000)
        return exit to log.toString()
    }

    private fun openInBrowser(url: String) {
        runCatching {
            context.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(url)).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
        }
    }
}
