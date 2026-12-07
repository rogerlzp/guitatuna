package com.indiematrix.bricklock.audio

import android.content.Context
import android.media.AudioAttributes
import android.media.AudioFormat
import android.media.AudioTrack
import android.os.Build
import android.os.VibrationEffect
import android.os.Vibrator
import android.os.VibratorManager
import kotlin.concurrent.thread
import kotlin.math.PI
import kotlin.math.exp
import kotlin.math.sin

object MechanicalFeedback {

    private fun vibrator(context: Context): Vibrator? {
        return if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
            val vm = context.getSystemService(Context.VIBRATOR_MANAGER_SERVICE) as? VibratorManager
            vm?.defaultVibrator
        } else {
            @Suppress("DEPRECATION")
            context.getSystemService(Context.VIBRATOR_SERVICE) as? Vibrator
        }
    }

    private fun vibratePattern(context: Context, timings: LongArray, amplitudes: IntArray) {
        runCatching {
            val vib = vibrator(context) ?: return
            if (!vib.hasVibrator()) return
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                vib.vibrate(VibrationEffect.createWaveform(timings, amplitudes, -1))
            } else {
                @Suppress("DEPRECATION")
                vib.vibrate(timings, -1)
            }
        }
    }

    /** 重型机械钢栓落锁触觉与音效 ("KA-CHUNK") */
    fun playHeavyBoltLock(context: Context) {
        vibratePattern(
            context,
            longArrayOf(0, 35, 55, 90),
            intArrayOf(0, 220, 0, 255)
        )
        playSynthesizedTone(isUnlock = false)
    }

    /** 物理 NFC 信物核验通过清脆开锁音效 */
    fun playNfcUnlockSuccess(context: Context) {
        vibratePattern(
            context,
            longArrayOf(0, 28, 45, 55),
            intArrayOf(0, 180, 0, 240)
        )
        playSynthesizedTone(isUnlock = true)
    }

    /** 黑洞应用违禁启动拦截警告震动 */
    fun playInterceptWarning(context: Context) {
        vibratePattern(
            context,
            longArrayOf(0, 65, 50, 85),
            intArrayOf(0, 255, 0, 255)
        )
    }

    private fun playSynthesizedTone(isUnlock: Boolean) {
        thread(name = "BrickLockSynth") {
            runCatching {
                val sampleRate = 22050
                val durationSec = 0.24
                val numSamples = (sampleRate * durationSec).toInt()
                val pcm = ShortArray(numSamples)

                for (i in 0 until numSamples) {
                    val t = i.toDouble() / sampleRate
                    val sample = if (!isUnlock) {
                        // 低沉重型钢栓撞击声 (160Hz -> 48Hz 衰减 + 0.08s 二段锁舌咬合)
                        val env1 = exp(-t * 24.0)
                        val thud1 = sin(2.0 * PI * (150.0 - 320.0 * t).coerceAtLeast(42.0) * t) * env1
                        val t2 = (t - 0.085).coerceAtLeast(0.0)
                        val env2 = if (t >= 0.085) exp(-t2 * 30.0) else 0.0
                        val click2 = sin(2.0 * PI * 420.0 * t2) * env2 * 0.75
                        (thud1 * 0.65 + click2 * 0.55).coerceIn(-1.0, 1.0)
                    } else {
                        // 清脆双音阶电磁锁弹开声 (520Hz -> 880Hz)
                        val freq = if (t < 0.09) 523.25 else 880.0
                        val localT = if (t < 0.09) t else (t - 0.09)
                        val env = exp(-localT * 20.0)
                        (sin(2.0 * PI * freq * localT) * env * 0.55).coerceIn(-1.0, 1.0)
                    }
                    pcm[i] = (sample * Short.MAX_VALUE).toInt().toShort()
                }

                val bufferBytes = pcm.size * 2
                val track = AudioTrack.Builder()
                    .setAudioAttributes(
                        AudioAttributes.Builder()
                            .setUsage(AudioAttributes.USAGE_ASSISTANCE_SONIFICATION)
                            .setContentType(AudioAttributes.CONTENT_TYPE_SONIFICATION)
                            .build()
                    )
                    .setAudioFormat(
                        AudioFormat.Builder()
                            .setEncoding(AudioFormat.ENCODING_PCM_16BIT)
                            .setSampleRate(sampleRate)
                            .setChannelMask(AudioFormat.CHANNEL_OUT_MONO)
                            .build()
                    )
                    .setBufferSizeInBytes(bufferBytes)
                    .setTransferMode(AudioTrack.MODE_STATIC)
                    .build()

                track.write(pcm, 0, pcm.size)
                track.play()
                Thread.sleep(280)
                track.stop()
                track.release()
            }
        }
    }
}
