package com.guitatuna.app.core

import android.content.Context
import android.os.Build
import com.guitatuna.app.BuildConfig
import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import java.io.OutputStreamWriter
import java.net.HttpURLConnection
import java.net.URL
import java.util.UUID
import java.util.concurrent.Executors
import java.util.concurrent.atomic.AtomicBoolean

/**
 * 轻量统一运营平台埋点客户端（纯 HttpURLConnection + 单线程队列 + 本地离线环形缓冲）：
 * - Debug 构建默认上报至 http://192.168.124.2:8000
 * - Release 构建在未配置 HTTPS opsHubUrl 时静默不发网
 * - 支持用户隐私开关（analyticsOptIn），关闭后立即停止上报并清空本地待发队列
 * - 严格不采集或上传任何音频数据
 */
object OpsTelemetryClient {

    private const val PRODUCT_ID = "daishu_tuner"
    private const val QUEUE_FILENAME = "daishu_telemetry_queue.json"
    private const val MAX_QUEUE_SIZE = 100
    private const val DAY_MS = 86_400_000L

    private val sessionId: String = "and_${UUID.randomUUID().toString().replace("-", "").take(12)}"
    private val executor = Executors.newSingleThreadExecutor { r ->
        Thread(r, "Daishu-Telemetry").apply { isDaemon = true }
    }

    private val queueLock = Any()
    private val pendingQueue = ArrayList<JSONObject>()

    @Volatile
    private var appFilesDir: File? = null

    @Volatile
    private var learnerId: String = ""

    @Volatile
    private var createdAtMs: Long = 0L

    @Volatile
    private var sessionIndex: Int = 1

    @Volatile
    private var launchWallMs: Long = System.currentTimeMillis()

    private val analyticsOptInFlag = AtomicBoolean(false)
    private val firstSoundTracked = AtomicBoolean(false)
    private val firstMeaningfulActionTracked = AtomicBoolean(false)

    @Volatile
    private var allowLocalQueueWithoutEndpointForTest: Boolean = false

    fun isRemoteEndpointConfigured(): Boolean = BuildConfig.OPS_HUB_URL.trim().isNotEmpty()

    fun computeDaysSinceInstall(createdAtMs: Long, nowMs: Long): Int {
        if (createdAtMs <= 0L || nowMs <= createdAtMs) return 0
        return ((nowMs - createdAtMs) / DAY_MS).toInt().coerceAtLeast(0)
    }

    fun buildRetentionBaseProps(
        learnerId: String,
        createdAtMs: Long,
        sessionIndex: Int,
        nowMs: Long = System.currentTimeMillis()
    ): Map<String, Any> {
        val out = LinkedHashMap<String, Any>(3)
        if (learnerId.isNotBlank()) {
            out["learner_id"] = learnerId
        }
        out["days_since_install"] = computeDaysSinceInstall(createdAtMs, nowMs)
        out["session_index"] = sessionIndex.coerceAtLeast(1)
        return out
    }

    fun init(
        context: Context,
        learnerId: String,
        createdAtMs: Long,
        sessionIndex: Int,
        analyticsOptIn: Boolean
    ) {
        this.appFilesDir = context.applicationContext.filesDir
        this.learnerId = learnerId
        this.createdAtMs = createdAtMs
        this.sessionIndex = sessionIndex.coerceAtLeast(1)
        this.launchWallMs = System.currentTimeMillis()
        firstSoundTracked.set(false)
        firstMeaningfulActionTracked.set(false)
        setAnalyticsOptIn(analyticsOptIn)
        if (!isRemoteEndpointConfigured() && !allowLocalQueueWithoutEndpointForTest) {
            synchronized(queueLock) {
                pendingQueue.clear()
                deleteQueueFileLocked()
            }
            return
        }
        if (analyticsOptIn) {
            loadPersistedQueueLocked()
        }
    }

    fun setAnalyticsOptIn(enabled: Boolean) {
        analyticsOptInFlag.set(enabled)
        if (!enabled) {
            synchronized(queueLock) {
                pendingQueue.clear()
                deleteQueueFileLocked()
            }
        }
    }

    fun isAnalyticsOptIn(): Boolean = analyticsOptInFlag.get()

    fun getPendingQueueCount(): Int {
        synchronized(queueLock) {
            return pendingQueue.size
        }
    }

    internal fun resetForTest(optIn: Boolean = true, allowLocalQueueWithoutEndpoint: Boolean = true) {
        synchronized(queueLock) {
            pendingQueue.clear()
            appFilesDir = null
        }
        allowLocalQueueWithoutEndpointForTest = allowLocalQueueWithoutEndpoint
        learnerId = "ds_test"
        createdAtMs = System.currentTimeMillis()
        sessionIndex = 1
        launchWallMs = System.currentTimeMillis()
        firstSoundTracked.set(false)
        firstMeaningfulActionTracked.set(false)
        analyticsOptInFlag.set(optIn)
    }

    fun trackSessionStart(entrySource: String, initialTab: String) {
        track(
            "session_start",
            mapOf(
                "entry_source" to entrySource,
                "initial_tab" to initialTab
            )
        )
    }

    fun trackSessionEnd(activeDurationSec: Int, lastTab: String, tabsVisitedCount: Int) {
        track(
            "session_end",
            mapOf(
                "active_duration_sec" to activeDurationSec.coerceAtLeast(0),
                "last_tab" to lastTab,
                "tabs_visited_count" to tabsVisitedCount.coerceAtLeast(1)
            )
        )
    }

    fun trackFirstSoundIfNeeded(source: String) {
        if (firstSoundTracked.compareAndSet(false, true)) {
            val delta = (System.currentTimeMillis() - launchWallMs).coerceAtLeast(0L)
            track(
                "first_sound_played",
                mapOf(
                    "source" to source,
                    "time_to_first_sound_ms" to delta
                )
            )
        }
    }

    fun trackFirstMeaningfulActionIfNeeded(actionType: String, extra: Map<String, Any?> = emptyMap()) {
        if (firstMeaningfulActionTracked.compareAndSet(false, true)) {
            val elapsedSec = ((System.currentTimeMillis() - launchWallMs) / 1000L).toInt().coerceAtLeast(0)
            val merged = LinkedHashMap<String, Any?>(extra.size + 2)
            merged["action_type"] = actionType
            merged["elapsed_sec"] = elapsedSec
            extra.forEach { (k, v) -> merged[k] = v }
            track("first_meaningful_action", merged)
        }
    }

    fun trackTunerSafetyWarning(
        level: String,
        tuningId: String,
        stringNum: Int,
        semitonesAbove: Double,
        isNewStringMode: Boolean
    ) {
        val safeSemitones = ((semitonesAbove * 100.0).toInt() / 100.0)
        track(
            "tuner_over_tighten_warning",
            mapOf(
                "safety_level" to level,
                "tuning_id" to tuningId,
                "string_num" to stringNum,
                "semitones_above_target" to safeSemitones,
                "is_new_string_mode" to isNewStringMode
            )
        )
    }

    fun track(eventName: String, props: Map<String, Any?> = emptyMap()) {
        if (!analyticsOptInFlag.get()) return
        if (!isRemoteEndpointConfigured() && !allowLocalQueueWithoutEndpointForTest) return

        val nowMs = System.currentTimeMillis()
        val eventId = "ev_${nowMs}_${UUID.randomUUID().toString().replace("-", "").take(8)}"

        val propsJson = JSONObject()
        val retentionBase = buildRetentionBaseProps(
            learnerId = learnerId,
            createdAtMs = createdAtMs,
            sessionIndex = sessionIndex,
            nowMs = nowMs
        )
        retentionBase.forEach { (k, v) -> propsJson.put(k, v) }
        props.forEach { (k, v) ->
            if (v != null) propsJson.put(k, v)
        }

        val (osVer, devModel) = safeDeviceStrings()
        val ev = JSONObject().apply {
            put("event_id", eventId)
            put("event_name", eventName)
            put("ts", nowMs)
            put("app", PRODUCT_ID)
            put("product_id", PRODUCT_ID)
            put("app_version", BuildConfig.VERSION_NAME)
            put("platform", "android")
            put("os_version", osVer)
            put("device_model", devModel)
            put("session_id", sessionId)
            put("channel_hint", if (BuildConfig.DEBUG) "internal_debug" else "google_play_beta")
            put("props", propsJson)
        }

        synchronized(queueLock) {
            if (!analyticsOptInFlag.get()) return
            pendingQueue.add(ev)
            while (pendingQueue.size > MAX_QUEUE_SIZE) {
                pendingQueue.removeAt(0)
            }
            persistQueueLocked()
        }

        val baseUrl = BuildConfig.OPS_HUB_URL.trim().trimEnd('/')
        if (baseUrl.isEmpty()) return

        executor.execute {
            flushQueue(baseUrl)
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
                if (learnerId.isNotBlank()) ctxJson.put("learner_id", learnerId)
                ctxJson.put("days_since_install", computeDaysSinceInstall(createdAtMs, nowMs))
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

    private fun flushQueue(baseUrl: String) {
        if (!analyticsOptInFlag.get()) return
        val snapshot: List<JSONObject>
        synchronized(queueLock) {
            if (pendingQueue.isEmpty() || !analyticsOptInFlag.get()) return
            snapshot = ArrayList(pendingQueue)
        }
        try {
            val batchArr = JSONArray()
            val flushedIds = HashSet<String>(snapshot.size)
            snapshot.forEach { ev ->
                batchArr.put(ev)
                val id = ev.optString("event_id", "")
                if (id.isNotEmpty()) flushedIds.add(id)
            }
            val body = JSONObject().put("batch", batchArr).toString()
            val code = postJson("$baseUrl/events", body)
            if (code in 200..299) {
                synchronized(queueLock) {
                    pendingQueue.removeAll { ev -> ev.optString("event_id", "") in flushedIds }
                    persistQueueLocked()
                }
            }
        } catch (_: Throwable) {
            // Keep events in bounded local queue for next opportunistic flush
        }
    }

    private fun loadPersistedQueueLocked() {
        val dir = appFilesDir ?: return
        val file = File(dir, QUEUE_FILENAME)
        if (!file.exists()) return
        try {
            val arr = JSONArray(file.readText(Charsets.UTF_8))
            synchronized(queueLock) {
                if (pendingQueue.isEmpty()) {
                    for (i in 0 until arr.length()) {
                        val o = arr.optJSONObject(i) ?: continue
                        pendingQueue.add(o)
                    }
                    while (pendingQueue.size > MAX_QUEUE_SIZE) {
                        pendingQueue.removeAt(0)
                    }
                }
            }
        } catch (_: Throwable) {
        }
    }

    private fun persistQueueLocked() {
        val dir = appFilesDir ?: return
        try {
            val file = File(dir, QUEUE_FILENAME)
            val tmp = File(dir, "$QUEUE_FILENAME.tmp")
            val arr = JSONArray()
            pendingQueue.forEach { arr.put(it) }
            tmp.writeText(arr.toString(), Charsets.UTF_8)
            if (!tmp.renameTo(file)) {
                file.writeText(arr.toString(), Charsets.UTF_8)
                tmp.delete()
            }
        } catch (_: Throwable) {
        }
    }

    private fun deleteQueueFileLocked() {
        val dir = appFilesDir ?: return
        try {
            File(dir, QUEUE_FILENAME).delete()
            File(dir, "$QUEUE_FILENAME.tmp").delete()
        } catch (_: Throwable) {
        }
    }

    private fun safeDeviceStrings(): Pair<String, String> {
        return try {
            val rel = Build.VERSION.RELEASE ?: "unknown"
            val mfg = Build.MANUFACTURER ?: "unknown"
            val mod = Build.MODEL ?: "device"
            "Android $rel" to "$mfg $mod".take(64)
        } catch (_: Throwable) {
            "Android jvm" to "JVM Test"
        }
    }

    private fun postJson(urlStr: String, jsonBody: String): Int {
        val conn = (URL(urlStr).openConnection() as HttpURLConnection).apply {
            requestMethod = "POST"
            connectTimeout = 3500
            readTimeout = 3500
            doOutput = true
            setRequestProperty("Content-Type", "application/json; charset=utf-8")
        }
        try {
            OutputStreamWriter(conn.outputStream, Charsets.UTF_8).use { it.write(jsonBody) }
            return conn.responseCode
        } finally {
            conn.disconnect()
        }
    }
}
