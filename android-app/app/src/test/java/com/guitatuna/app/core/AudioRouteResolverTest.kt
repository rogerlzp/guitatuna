package com.guitatuna.app.core

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class AudioRouteResolverTest {

    private val builtInSpeaker = OutputDeviceCandidate(
        id = 1,
        type = AudioRouteResolver.TYPE_BUILTIN_SPEAKER,
        productName = "Phone Speaker"
    )
    private val wiredHeadset = OutputDeviceCandidate(
        id = 7,
        type = AudioRouteResolver.TYPE_WIRED_HEADSET,
        productName = "3.5mm Headset"
    )
    private val usbDac = OutputDeviceCandidate(
        id = 14,
        type = AudioRouteResolver.TYPE_USB_DEVICE,
        productName = "Focusrite Scarlett"
    )
    private val btHeadphones = OutputDeviceCandidate(
        id = 21,
        type = AudioRouteResolver.TYPE_BLUETOOTH_A2DP,
        productName = "WH-1000XM5"
    )

    @Test
    fun confirmedBuiltInSpeakerEnablesSpeakerOpt() {
        val resolved = AudioRouteResolver.resolve(
            candidates = listOf(builtInSpeaker, usbDac),
            activeStreamDeviceId = 1
        )
        assertEquals(RouteConfirmationSource.OBOE_STREAM_CONFIRMED, resolved.source)
        assertEquals(1, resolved.confirmedDeviceId)
        assertTrue(resolved.speakerOptRecommended)
        assertTrue(resolved.label.contains("Built-in Speaker"))
    }

    @Test
    fun confirmedUsbDacDisablesSpeakerOpt() {
        val resolved = AudioRouteResolver.resolve(
            candidates = listOf(builtInSpeaker, usbDac),
            activeStreamDeviceId = 14
        )
        assertEquals(RouteConfirmationSource.OBOE_STREAM_CONFIRMED, resolved.source)
        assertEquals(14, resolved.confirmedDeviceId)
        assertFalse(resolved.speakerOptRecommended)
        assertTrue(resolved.label.contains("USB DAC"))
        assertTrue(resolved.label.contains("Focusrite Scarlett"))
    }

    @Test
    fun confirmedWiredHeadsetAndBluetoothDisableSpeakerOpt() {
        val wired = AudioRouteResolver.resolve(
            candidates = listOf(builtInSpeaker, wiredHeadset),
            activeStreamDeviceId = 7
        )
        assertEquals(RouteConfirmationSource.OBOE_STREAM_CONFIRMED, wired.source)
        assertFalse(wired.speakerOptRecommended)
        assertTrue(wired.label.contains("Wired Headset"))

        val bt = AudioRouteResolver.resolve(
            candidates = listOf(builtInSpeaker, btHeadphones),
            activeStreamDeviceId = 21
        )
        assertEquals(RouteConfirmationSource.OBOE_STREAM_CONFIRMED, bt.source)
        assertFalse(bt.speakerOptRecommended)
        assertTrue(bt.label.contains("Bluetooth Audio"))
    }

    @Test
    fun ambiguousExternalDevicesWithoutStreamIdStayConservative() {
        // USB DAC plugged in, but Oboe stream hasn't opened or didn't report deviceId yet:
        // Must NOT falsely claim USB is active and must NOT force SpeakerOpt onto external output.
        val resolved = AudioRouteResolver.resolve(
            candidates = listOf(builtInSpeaker, usbDac),
            activeStreamDeviceId = 0
        )
        assertEquals(RouteConfirmationSource.UNCONFIRMED_CONSERVATIVE, resolved.source)
        assertEquals(0, resolved.confirmedDeviceId)
        assertFalse(resolved.speakerOptRecommended)
        assertFalse(resolved.label.contains("USB DAC"))
    }

    @Test
    fun singleBuiltInSpeakerWithoutStreamAllowsPendingSpeakerOptAndUnplugFallback() {
        val pending = AudioRouteResolver.resolve(
            candidates = listOf(builtInSpeaker),
            activeStreamDeviceId = 0
        )
        assertEquals(RouteConfirmationSource.AUDIOMANAGER_SINGLE_BUILT_IN, pending.source)
        assertTrue(pending.speakerOptRecommended)

        // Simulate hot-plug USB confirmed, then unplugged -> back to Built-in Speaker confirmed
        val withUsb = AudioRouteResolver.resolve(
            candidates = listOf(builtInSpeaker, usbDac),
            activeStreamDeviceId = 14
        )
        assertFalse(withUsb.speakerOptRecommended)

        val afterUnplug = AudioRouteResolver.resolve(
            candidates = listOf(builtInSpeaker),
            activeStreamDeviceId = 1
        )
        assertEquals(RouteConfirmationSource.OBOE_STREAM_CONFIRMED, afterUnplug.source)
        assertTrue(afterUnplug.speakerOptRecommended)
    }

    @Test
    fun unknownStreamDeviceIdEntersConservativeFallback() {
        val resolved = AudioRouteResolver.resolve(
            candidates = listOf(builtInSpeaker),
            activeStreamDeviceId = 99
        )
        assertEquals(RouteConfirmationSource.UNCONFIRMED_CONSERVATIVE, resolved.source)
        assertEquals(99, resolved.confirmedDeviceId)
        assertFalse(resolved.speakerOptRecommended)
    }

    @Test
    fun canonicalRouteKeyAndHelpersMatchResolverLabels() {
        assertEquals("speaker", AudioRouteResolver.canonicalRouteKey("Built-in Speaker"))
        assertEquals("speaker", AudioRouteResolver.canonicalRouteKey("Built-in Speaker (待流确认)"))
        assertEquals("speaker", AudioRouteResolver.canonicalRouteKey("Built-in Speaker (Phone Speaker)"))
        assertEquals("wired", AudioRouteResolver.canonicalRouteKey("Wired Headset (3.5mm)"))
        assertEquals("bluetooth", AudioRouteResolver.canonicalRouteKey("Bluetooth Audio (WH-1000XM5)"))
        assertEquals("usb", AudioRouteResolver.canonicalRouteKey("USB DAC / Audio Interface (Focusrite)"))
        assertEquals("unknown", AudioRouteResolver.canonicalRouteKey("待确认输出路由（保守直通）"))

        assertFalse(AudioRouteResolver.isExternalRouteLabel("Built-in Speaker (待流确认)"))
        assertTrue(AudioRouteResolver.isExternalRouteLabel("Wired Headset (3.5mm)"))
        assertTrue(AudioRouteResolver.isExternalRouteLabel("Bluetooth Audio (WH-1000XM5)"))
        assertTrue(AudioRouteResolver.isExternalRouteLabel("USB DAC / Audio Interface (Focusrite)"))
        assertFalse(AudioRouteResolver.isExternalRouteLabel("待确认输出路由（保守直通）"))

        assertTrue(AudioRouteResolver.isSpeakerRouteLabel("Built-in Speaker"))
        assertTrue(AudioRouteResolver.isSpeakerRouteLabel("Built-in Speaker (待流确认)"))
        assertTrue(AudioRouteResolver.isSpeakerRouteLabel("Built-in Speaker (Phone Speaker)"))
        assertFalse(AudioRouteResolver.isSpeakerRouteLabel("Wired Headset (3.5mm)"))
        assertFalse(AudioRouteResolver.isSpeakerRouteLabel("Bluetooth Audio (WH-1000XM5)"))
        assertFalse(AudioRouteResolver.isSpeakerRouteLabel("USB DAC / Audio Interface (Focusrite)"))
        assertFalse(
            AudioRouteResolver.isSpeakerRouteLabel(
                "待确认输出路由（保守直通）",
                treatUnconfirmedAsSpeaker = false
            )
        )
        assertTrue(
            AudioRouteResolver.isSpeakerRouteLabel(
                "待确认输出路由（保守直通）",
                treatUnconfirmedAsSpeaker = true
            )
        )
    }
}
