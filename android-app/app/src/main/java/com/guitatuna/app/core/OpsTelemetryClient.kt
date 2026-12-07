package com.guitatuna.app.core

import android.os.Build
import com.guitatuna.app.BuildConfig
import org.json.JSONArray
import org.json.JSONObject
import java.io.OutputStreamWriter
import java.net.HttpURLConnection
import java.net.URL
import java.util.UUID
import java.util.concurrent.Executors

/**
 * 轻量统一运营平台埋点客户端（纯 HttpURLConnection + 单线程队列）：
 * - Debug 构建默认上报至 http://192.168.124.2:8000
 * - Release 构建在未配置 HTTPS opsHubUrl 时静默不发网
 * - 严格不采集或上传任何音频数据
 */
object OpsTelemetryClient {

    private const val PRODUCT_ID = "daishu_tuner"
    private val sessionId: String = "and_${UUID.randomUUID().toString().replace("-", "").take(12)}"
    private val executor = Executors.newSingleThreadExecutor { r ->
        Thread(r, "Daishu-Telemetry").apply { isDaemon = true }
    }

    fun track(eventName: String, props: Map<String, Any?> = emptyMap()) {
        val baseUrl = BuildConfig.OPS_HUB_URL.trim().trimEnd('/')
        if (baseUrl.isEmpty()) return

        val nowMs = System.currentTimeMillis()
        val eventId = "ev_${nowMs}_${UUID.randomUUID().toString().replace("-", "").take(8)}"

        executor.execute {
            try {
                val propsJson = JSONObject()
                props.forEach { (k, v) ->
                    if (v != null) propsJson.put(k, v)
                }

                val ev = JSONObject().apply {
                    put("event_id", eventId)
                    put("event_name", eventName)
                    put("ts", nowMs)
                    put("app", PRODUCT_ID)
                    put("product_id", PRODUCT_ID)
                    put("app_version", BuildConfig.VERSION_NAME)
                    put("platform", "android")
                    put("os_version", "Android ${Build.VERSION.RELEASE}")
                    put("device_model", "${Build.MANUFACTURER} ${Build.MODEL}".take(64))
                    put("session_id", sessionId)
                    put("channel_hint", if (BuildConfig.DEBUG) "internal_debug" else "google_play_beta")
                    put("props", propsJson)
                }

                val body = JSONObject().put("batch", JSONArray().put(ev)).toString()
                postJson("$baseUrl/events", body)
            } catch (_: Throwable) {
            }
        }
    }

    fun submitFeedback(category: String, message: String, rating: Int? = null, contextMap: Map<String, Any?> = emptyMap()) {
        val baseUrl = BuildConfig.OPS_HUB_URL.trim().trimEnd('/')
        if (baseUrl.isEmpty()) return

        val nowMs = System.currentTimeMillis()
        val feedbackId = "fb_${nowMs}_${UUID.randomUUID().toString().replace("-", "").take(8)}"

        executor.execute {
            try {
                val ctxJson = JSONObject()
                contextMap.forEach { (k, v) ->
                    if (v != null) ctxJson.put(k, v)
                }
                val payload = JSONObject().apply {
                    put("feedback_id", feedbackId)
                    put("ts", nowMs)
                    put("app", PRODUCT_ID)
                    put("app_version", BuildConfig.VERSION_NAME)
                    put("platform", "android")
                    put("session_id", sessionId)
                    put("game_id", PRODUCT_ID)
                    put("category", category)
                    put("message", message)
                    if (rating != null) put("rating", rating)
                    put("context", ctxJson)
                }.toString()
                postJson("$baseUrl/feedback", payload)
            } catch (_: Throwable) {
            }
        }
    }

    private fun postJson(urlStr: String, jsonBody: String) {
        val conn = (URL(urlStr).openConnection() as HttpURLConnection).apply {
            requestMethod = "POST"
            connectTimeout = 3500
            readTimeout = 3500
            doOutput = true
            setRequestProperty("Content-Type", "application/json; charset=utf-8")
        }
        try {
            OutputStreamWriter(conn.outputStream, Charsets.UTF_8).use { it.write(jsonBody) }
            conn.responseCode
        } finally {
            conn.disconnect()
        }
    }
}
