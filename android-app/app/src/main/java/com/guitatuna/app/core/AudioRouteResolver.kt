package com.guitatuna.app.core

import java.util.Locale

enum class RouteConfirmationSource(val displayLabel: String) {
    OBOE_STREAM_CONFIRMED("Oboe Stream ID 已确认"),
    AUDIOMANAGER_SINGLE_BUILT_IN("仅内置扬声器（待流确认）"),
    UNCONFIRMED_CONSERVATIVE("未确认路由（保守直通）")
}

data class OutputDeviceCandidate(
    val id: Int,
    val type: Int,
    val productName: String = ""
)

data class ResolvedAudioRoute(
    val label: String,
    val source: RouteConfirmationSource,
    val confirmedDeviceId: Int,
    val speakerOptRecommended: Boolean,
    val candidateSummary: String
)

/**
 * W1-01 输出路由确认器：
 * - 不把 AudioManager 候选设备列表直接当作正在输出的流路由；
 * - 优先使用活动 Oboe AudioStream 返回的 deviceId 精确匹配设备；
 * - 当流未打开或多外设并存且无确认 deviceId 时，进入保守直通状态（不误开启扬声器优化，也不假报外接声卡已接管）。
 */
object AudioRouteResolver {
    const val TYPE_BUILTIN_EARPIECE = 1
    const val TYPE_BUILTIN_SPEAKER = 2
    const val TYPE_WIRED_HEADSET = 3
    const val TYPE_WIRED_HEADPHONES = 4
    const val TYPE_LINE_ANALOG = 5
    const val TYPE_LINE_DIGITAL = 6
    const val TYPE_BLUETOOTH_SCO = 7
    const val TYPE_BLUETOOTH_A2DP = 8
    const val TYPE_HDMI = 9
    const val TYPE_USB_DEVICE = 11
    const val TYPE_USB_ACCESSORY = 12
    const val TYPE_USB_HEADSET = 22
    const val TYPE_BLE_HEADSET = 26
    const val TYPE_BLE_SPEAKER = 27
    const val TYPE_HEARING_AID = 23

    fun resolve(
        candidates: List<OutputDeviceCandidate>,
        activeStreamDeviceId: Int
    ): ResolvedAudioRoute {
        val summary = if (candidates.isEmpty()) {
            "none"
        } else {
            candidates.joinToString(", ") { c -> "${typeLabel(c.type)}#${c.id}" }
        }

        if (activeStreamDeviceId > 0) {
            val matched = candidates.firstOrNull { it.id == activeStreamDeviceId }
            if (matched != null) {
                val base = typeLabel(matched.type)
                val suffix = matched.productName.trim().takeIf { it.isNotEmpty() }?.let { " ($it)" } ?: ""
                val isBuiltInSpeaker = matched.type == TYPE_BUILTIN_SPEAKER
                return ResolvedAudioRoute(
                    label = "$base$suffix",
                    source = RouteConfirmationSource.OBOE_STREAM_CONFIRMED,
                    confirmedDeviceId = activeStreamDeviceId,
                    speakerOptRecommended = isBuiltInSpeaker,
                    candidateSummary = summary
                )
            }
            // Active stream reported a device ID not in current AudioManager snapshot (hot-plug race).
            return ResolvedAudioRoute(
                label = "待确认输出路由 #$activeStreamDeviceId（保守直通）",
                source = RouteConfirmationSource.UNCONFIRMED_CONSERVATIVE,
                confirmedDeviceId = activeStreamDeviceId,
                speakerOptRecommended = false,
                candidateSummary = summary
            )
        }

        val hasExternalCandidate = candidates.any { isExternalOutputType(it.type) }
        val hasBuiltInSpeaker = candidates.any { it.type == TYPE_BUILTIN_SPEAKER }

        if (!hasExternalCandidate && hasBuiltInSpeaker) {
            return ResolvedAudioRoute(
                label = "Built-in Speaker (待流确认)",
                source = RouteConfirmationSource.AUDIOMANAGER_SINGLE_BUILT_IN,
                confirmedDeviceId = 0,
                speakerOptRecommended = true,
                candidateSummary = summary
            )
        }

        return ResolvedAudioRoute(
            label = "待确认输出路由（保守直通）",
            source = RouteConfirmationSource.UNCONFIRMED_CONSERVATIVE,
            confirmedDeviceId = 0,
            speakerOptRecommended = false,
            candidateSummary = summary
        )
    }

    fun isExternalOutputType(type: Int): Boolean {
        return when (type) {
            TYPE_WIRED_HEADSET,
            TYPE_WIRED_HEADPHONES,
            TYPE_LINE_ANALOG,
            TYPE_LINE_DIGITAL,
            TYPE_BLUETOOTH_SCO,
            TYPE_BLUETOOTH_A2DP,
            TYPE_HDMI,
            TYPE_USB_DEVICE,
            TYPE_USB_ACCESSORY,
            TYPE_USB_HEADSET,
            TYPE_BLE_HEADSET,
            TYPE_BLE_SPEAKER,
            TYPE_HEARING_AID -> true
            else -> false
        }
    }

    fun typeLabel(type: Int): String {
        return when (type) {
            TYPE_USB_DEVICE, TYPE_USB_ACCESSORY, TYPE_USB_HEADSET -> "USB DAC / Audio Interface"
            TYPE_WIRED_HEADSET, TYPE_WIRED_HEADPHONES -> "Wired Headset"
            TYPE_BLUETOOTH_A2DP, TYPE_BLUETOOTH_SCO, TYPE_BLE_HEADSET, TYPE_BLE_SPEAKER -> "Bluetooth Audio"
            TYPE_LINE_ANALOG, TYPE_LINE_DIGITAL, TYPE_HDMI -> "Line / HDMI Audio"
            TYPE_BUILTIN_SPEAKER -> "Built-in Speaker"
            TYPE_BUILTIN_EARPIECE -> "Earpiece"
            else -> "Audio Output ($type)"
        }
    }

    fun canonicalRouteKey(outputRouteLabel: String?): String {
        val norm = outputRouteLabel?.trim()?.lowercase(Locale.US).orEmpty()
        if (norm.isEmpty()) return "unknown"
        return when {
            norm.contains("bluetooth") ||
                norm.contains("蓝牙") ||
                norm.contains("a2dp") ||
                norm.contains("sco") ||
                norm.contains("ble") -> "bluetooth"
            norm.contains("usb") ||
                norm.contains("dac") ||
                norm.contains("audio interface") -> "usb"
            norm.contains("wired") ||
                norm.contains("headset") ||
                norm.contains("headphone") ||
                norm.contains("line") ||
                norm.contains("hdmi") ||
                norm.contains("external") ||
                norm.contains("有线") ||
                norm.contains("耳机") -> "wired"
            norm.contains("speaker") ||
                norm.contains("扬声器") ||
                norm.contains("earpiece") -> "speaker"
            else -> "unknown"
        }
    }

    fun isExternalRouteLabel(outputRouteLabel: String?): Boolean {
        return canonicalRouteKey(outputRouteLabel) in setOf("wired", "bluetooth", "usb")
    }

    fun isSpeakerRouteLabel(
        outputRouteLabel: String?,
        treatUnconfirmedAsSpeaker: Boolean = false
    ): Boolean {
        val key = canonicalRouteKey(outputRouteLabel)
        return key == "speaker" || (key == "unknown" && treatUnconfirmedAsSpeaker)
    }
}
