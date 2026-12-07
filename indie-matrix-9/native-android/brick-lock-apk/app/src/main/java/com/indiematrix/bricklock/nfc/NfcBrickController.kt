package com.indiematrix.bricklock.nfc

import android.app.Activity
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.nfc.NfcAdapter
import android.nfc.Tag
import android.os.Build
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.provider.Settings
import java.util.Locale

data class ScannedNfcTag(
    val uidHex: String,
    val techSummary: String,
    val scannedAtMs: Long = System.currentTimeMillis()
)

class NfcBrickController(
    private val activity: Activity,
    private val onTagScanned: (ScannedNfcTag) -> Unit
) {
    private val mainHandler = Handler(Looper.getMainLooper())
    private val nfcAdapter: NfcAdapter? = runCatching {
        NfcAdapter.getDefaultAdapter(activity)
    }.getOrNull()

    val isHardwareSupported: Boolean
        get() = nfcAdapter != null

    val isNfcEnabled: Boolean
        get() = nfcAdapter?.isEnabled == true

    private val readerCallback = NfcAdapter.ReaderCallback { tag ->
        val parsed = parseTag(tag) ?: return@ReaderCallback
        mainHandler.post {
            onTagScanned(parsed)
        }
    }

    fun startListening() {
        val adapter = nfcAdapter ?: return
        if (!adapter.isEnabled) return

        val flags = NfcAdapter.FLAG_READER_NFC_A or
            NfcAdapter.FLAG_READER_NFC_B or
            NfcAdapter.FLAG_READER_NFC_F or
            NfcAdapter.FLAG_READER_NFC_V or
            NfcAdapter.FLAG_READER_SKIP_NDEF_CHECK or
            NfcAdapter.FLAG_READER_NO_PLATFORM_SOUNDS

        val extras = Bundle().apply {
            putInt(NfcAdapter.EXTRA_READER_PRESENCE_CHECK_DELAY, 250)
        }

        runCatching {
            adapter.enableReaderMode(activity, readerCallback, flags, extras)
        }.onFailure {
            // 兼容部分定制 ROM 回退至 enableForegroundDispatch
            runCatching {
                val intent = Intent(activity, activity.javaClass).apply {
                    addFlags(Intent.FLAG_ACTIVITY_SINGLE_TOP)
                }
                val piFlags = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
                    PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_MUTABLE
                } else {
                    PendingIntent.FLAG_UPDATE_CURRENT
                }
                val pendingIntent = PendingIntent.getActivity(activity, 0, intent, piFlags)
                adapter.enableForegroundDispatch(activity, pendingIntent, null, null)
            }
        }
    }

    fun stopListening() {
        val adapter = nfcAdapter ?: return
        runCatching { adapter.disableReaderMode(activity) }
        runCatching { adapter.disableForegroundDispatch(activity) }
    }

    fun handleIntent(intent: Intent?): Boolean {
        if (intent == null) return false
        val action = intent.action ?: return false
        if (
            action != NfcAdapter.ACTION_TAG_DISCOVERED &&
            action != NfcAdapter.ACTION_TECH_DISCOVERED &&
            action != NfcAdapter.ACTION_NDEF_DISCOVERED
        ) {
            return false
        }
        val tag: Tag? = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            intent.getParcelableExtra(NfcAdapter.EXTRA_TAG, Tag::class.java)
        } else {
            @Suppress("DEPRECATION")
            intent.getParcelableExtra(NfcAdapter.EXTRA_TAG)
        }
        val parsed = tag?.let { parseTag(it) } ?: return false
        onTagScanned(parsed)
        return true
    }

    companion object {
        fun parseTag(tag: Tag): ScannedNfcTag? {
            val idBytes = tag.id ?: return null
            if (idBytes.isEmpty()) return null
            val uidHex = idBytes.joinToString(":") { byte ->
                String.format(Locale.US, "%02X", byte.toInt() and 0xFF)
            }
            val techs = tag.techList
                ?.map { it.substringAfterLast('.') }
                ?.distinct()
                ?.take(3)
                ?.joinToString(" / ")
                .orEmpty()
                .ifBlank { "NFC Raw Tag" }

            return ScannedNfcTag(
                uidHex = uidHex,
                techSummary = techs
            )
        }

        fun openNfcSettings(context: Context) {
            val nfcIntent = Intent(Settings.ACTION_NFC_SETTINGS).apply {
                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            }
            val wirelessIntent = Intent(Settings.ACTION_WIRELESS_SETTINGS).apply {
                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            }
            runCatching { context.startActivity(nfcIntent) }
                .onFailure { runCatching { context.startActivity(wirelessIntent) } }
        }
    }
}
