package com.daishu.makamtuner.telemetry

import android.content.Context
import android.os.Build
import com.daishu.makamtuner.BuildConfig
import org.json.JSONArray
import org.json.JSONObject
import java.io.OutputStreamWriter
import java.net.HttpURLConnection
import java.net.URL
import java.util.UUID
import java.util.concurrent.Executors
import java.util.concurrent.atomic.AtomicBoolean

object MakamTelemetryClient {

    private const val PRODUCT_ID = "makam_tuner"
    private const val PREFS_NAME = "makam_prefs"
    private const val KEY_ANALYTICS_OPT_IN = "analytics_opt_in"
    private const val KEY_ANON_ID = "anon_id"
    private const val KEY_NOMINATIONS = "instrument_nominations"

    private val executor = Executors.newSingleThreadExecutor { r ->
        Thread(r, "Makam-Telemetry").apply { isDaemon = true }
    }
    private val optInFlag = AtomicBoolean(false)

    @Volatile
    private var appContext: Context? = null

    @Volatile
    private var anonId: String = ""

    fun init(context: Context) {
        val ctx = context.applicationContext
        appContext = ctx
        val prefs = ctx.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
        optInFlag.set(prefs.getBoolean(KEY_ANALYTICS_OPT_IN, false))
        var id = prefs.getString(KEY_ANON_ID, null)
        if (id.isNullOrBlank()) {
            id = "mk_${UUID.randomUUID().toString().replace("-", "").take(12)}"
            prefs.edit().putString(KEY_ANON_ID, id).apply()
        }
        anonId = id
    }

    fun isAnalyticsOptIn(): Boolean = optInFlag.get()

    fun setAnalyticsOptIn(enabled: Boolean) {
        optInFlag.set(enabled)
        appContext?.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
            ?.edit()?.putBoolean(KEY_ANALYTICS_OPT_IN, enabled)?.apply()
    }

    fun saveLocalNomination(instrumentName: String, note: String, presetId: String) {
        val ctx = appContext ?: return
        runCatching {
            val prefs = ctx.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
            val arr = JSONArray(prefs.getString(KEY_NOMINATIONS, "[]") ?: "[]")
            arr.put(
                JSONObject().apply {
                    put("instrument_name", instrumentName)
                    put("note", note)
                    put("preset_id", presetId)
                    put("ts_ms", System.currentTimeMillis())
                }
            )
            prefs.edit().putString(KEY_NOMINATIONS, arr.toString()).apply()
        }
    }

    fun track(eventName: String, props: Map<String, Any?> = emptyMap()) {
        if (!optInFlag.get()) return
        val baseUrl = BuildConfig.OPS_HUB_URL.trim().trimEnd('/')
        if (baseUrl.isEmpty() || !baseUrl.startsWith("https://")) return

        val payload = JSONObject().apply {
            put("product_id", PRODUCT_ID)
            put("event", eventName)
            put("ts_ms", System.currentTimeMillis())
            put("anon_id", anonId)
            put("app_version", BuildConfig.VERSION_NAME)
            put("sdk_int", Build.VERSION.SDK_INT)
            val propsObj = JSONObject()
            for ((k, v) in props) {
                if (v != null) propsObj.put(k, v)
            }
            put("props", propsObj)
        }

        executor.execute {
            runCatching {
                val conn = (URL("$baseUrl/api/telemetry/events").openConnection() as HttpURLConnection).apply {
                    requestMethod = "POST"
                    connectTimeout = 5000
                    readTimeout = 5000
                    doOutput = true
                    setRequestProperty("Content-Type", "application/json; charset=utf-8")
                }
                OutputStreamWriter(conn.outputStream, Charsets.UTF_8).use { w ->
                    w.write(JSONObject().put("events", JSONArray().put(payload)).toString())
                }
                conn.responseCode
                conn.disconnect()
            }
        }
    }
}
