package xyz.usr0.unicodeinput

import android.content.Context
import android.os.Build
import android.os.Handler
import android.os.Looper
import android.util.Log
import org.json.JSONObject
import java.net.HttpURLConnection
import java.net.URL
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.UUID
import java.util.concurrent.Executors

/**
 * Diagnostics. Every event goes to logcat (tag [TAG]) and to an in-memory list the settings
 * screen shows. If the build sets a device-log endpoint (`BuildConfig.DEVLOG_URL`, see
 * app/build.gradle.kts), each event is also POSTed there as one JSON line, fire-and-forget.
 * Events carry the app package, the command and the outcome, never the field's text.
 * Never throws.
 */
object Diag {
    const val TAG = "USIDIAG"
    private val ENDPOINT: String = BuildConfig.DEVLOG_URL
    private const val KEEP = 40

    private val io = Executors.newSingleThreadExecutor()
    private val main = Handler(Looper.getMainLooper())
    private val session = Integer.toHexString((System.nanoTime() xor 0x5bd1e995L).toInt())
    private val time = SimpleDateFormat("HH:mm:ss", Locale.US)

    @Volatile private var deviceId = "?"
    private val recent = ArrayDeque<String>()
    /** Called on the main thread after each event (the settings screen's live list). */
    var listener: (() -> Unit)? = null

    @Synchronized
    fun init(context: Context) {
        if (deviceId != "?") return
        deviceId = runCatching {
            val prefs = context.applicationContext.getSharedPreferences("diag", Context.MODE_PRIVATE)
            prefs.getString("device_id", null) ?: UUID.randomUUID().toString().replace("-", "").take(12)
                .also { prefs.edit().putString("device_id", it).apply() }
        }.getOrDefault("?")
    }

    fun recent(): List<String> = synchronized(recent) { recent.toList() }

    fun log(event: String, vararg pairs: Pair<String, Any?>) {
        val o = JSONObject()
        runCatching {
            o.put("app", "unicodeinput")
            o.put("event", event)
            o.put("sess", session)
            o.put("did", deviceId)
            o.put("vc", BuildConfig.VERSION_CODE)
            o.put("sha", BuildConfig.BUILD_SHA)
            o.put("dev", "${Build.MANUFACTURER} ${Build.MODEL} sdk${Build.VERSION.SDK_INT}")
            for ((k, v) in pairs) o.put(k, v ?: JSONObject.NULL)
        }
        Log.i(TAG, o.toString())
        val line = "${time.format(Date())}  $event  " + pairs.joinToString("  ") { "${it.first}=${it.second}" }
        synchronized(recent) {
            recent.addFirst(line)
            while (recent.size > KEEP) recent.removeLast()
        }
        main.post { listener?.invoke() }
        post(o.toString())
    }

    private fun post(body: String) {
        if (ENDPOINT.isEmpty()) return
        io.execute {
            runCatching {
                val conn = (URL(ENDPOINT).openConnection() as HttpURLConnection).apply {
                    requestMethod = "POST"
                    connectTimeout = 4000
                    readTimeout = 4000
                    doOutput = true
                    setRequestProperty("Content-Type", "application/json; charset=utf-8")
                }
                conn.outputStream.use { it.write(body.toByteArray(Charsets.UTF_8)) }
                conn.responseCode
                conn.disconnect()
            }
        }
    }
}
