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
import kotlin.random.Random

/**
 * 铸铁机械保险柜三段错位声学与 Android 12+ 分级触感合成器（零外部音频文件）
 * 1) 金属击针 click (3.8-5.1kHz, 5ms @ t=0)
 * 2) 30ms 机械行程间隙
 * 3) 锁舌咔嗒 (1160Hz -> 410Hz, 25ms @ t=+30ms) + 重型门栓低频衰减 (110Hz -> 56Hz, 90ms @ t=+33ms)
 * 每次触发附加 ±4% 音高微扰与 ±6% 响度微扰，并叠加短金属腔体反射。
 */
object MechanicalFeedback {

    private const val SAMPLE_RATE = 24000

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
                val effect = if (vib.hasAmplitudeControl()) {
                    VibrationEffect.createWaveform(timings, amplitudes, -1)
                } else {
                    VibrationEffect.createWaveform(timings, -1)
                }
                vib.vibrate(effect)
            } else {
                @Suppress("DEPRECATION")
                vib.vibrate(timings, -1)
            }
        }
    }

    private fun vibrateBoltEngage(context: Context) {
        runCatching {
            val vib = vibrator(context) ?: return
            if (!vib.hasVibrator()) return
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S &&
                vib.areAllPrimitivesSupported(
                    VibrationEffect.Composition.PRIMITIVE_CLICK,
                    VibrationEffect.Composition.PRIMITIVE_THUD
                )
            ) {
                val composition = VibrationEffect.startComposition()
                    .addPrimitive(VibrationEffect.Composition.PRIMITIVE_CLICK, 0.85f)
                    .addPrimitive(VibrationEffect.Composition.PRIMITIVE_THUD, 1.0f, 32)
                    .compose()
                vib.vibrate(composition)
            } else {
                vibratePattern(
                    context,
                    longArrayOf(0, 12, 80, 14),
                    intArrayOf(0, 210, 0, 255)
                )
            }
        }
    }

    private fun vibrateUnlockRelease(context: Context) {
        runCatching {
            val vib = vibrator(context) ?: return
            if (!vib.hasVibrator()) return
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S &&
                vib.areAllPrimitivesSupported(
                    VibrationEffect.Composition.PRIMITIVE_TICK,
                    VibrationEffect.Composition.PRIMITIVE_CLICK
                )
            ) {
                val composition = VibrationEffect.startComposition()
                    .addPrimitive(VibrationEffect.Composition.PRIMITIVE_TICK, 0.7f)
                    .addPrimitive(VibrationEffect.Composition.PRIMITIVE_CLICK, 0.9f, 34)
                    .compose()
                vib.vibrate(composition)
            } else {
                vibratePattern(
                    context,
                    longArrayOf(0, 10, 34, 16),
                    intArrayOf(0, 165, 0, 225)
                )
            }
        }
    }

    /** 三段错位铸铁保险柜落锁声 + 同步分级触感（音震偏差 < 8ms） */
    fun playHeavyBoltLock(context: Context) {
        val appContext = context.applicationContext
        playSynchronizedPcm(mode = SynthMode.BOLT_LOCK) {
            vibrateBoltEngage(appContext)
        }
    }

    /** 双段弹子退栓开锁 + 黄铜簧片轻响 */
    fun playNfcUnlockSuccess(context: Context) {
        val appContext = context.applicationContext
        playSynchronizedPcm(mode = SynthMode.BOLT_UNLOCK) {
            vibrateUnlockRelease(appContext)
        }
    }

    /** 10 分钟歇口气：清脆双格暂缓卡榫 */
    fun playBreatherLatch(context: Context) {
        val appContext = context.applicationContext
        playSynchronizedPcm(mode = SynthMode.BREATHER_LATCH) {
            vibratePattern(
                appContext,
                longArrayOf(0, 10, 42, 12),
                intArrayOf(0, 145, 0, 195)
            )
        }
    }

    /** 违禁打开 / 试图关闭无障碍守护：沉重阻尼双震 */
    fun playInterceptWarning(context: Context) {
        vibratePattern(
            context,
            longArrayOf(0, 42, 48, 60),
            intArrayOf(0, 240, 0, 255)
        )
    }

    private enum class SynthMode {
        BOLT_LOCK,
        BOLT_UNLOCK,
        BREATHER_LATCH
    }

    private fun playSynchronizedPcm(mode: SynthMode, onTriggerHaptic: () -> Unit) {
        thread(name = "BrickLockSynth") {
            var hapticFired = false
            fun fireHapticOnce() {
                if (!hapticFired) {
                    hapticFired = true
                    onTriggerHaptic()
                }
            }
            var track: AudioTrack? = null
            try {
                val pcm = when (mode) {
                    SynthMode.BOLT_LOCK -> synthesizeBoltLockPcm()
                    SynthMode.BOLT_UNLOCK -> synthesizeUnlockPcm()
                    SynthMode.BREATHER_LATCH -> synthesizeBreatherPcm()
                }
                val bufferBytes = pcm.size * 2
                track = AudioTrack.Builder()
                    .setAudioAttributes(
                        AudioAttributes.Builder()
                            .setUsage(AudioAttributes.USAGE_ASSISTANCE_SONIFICATION)
                            .setContentType(AudioAttributes.CONTENT_TYPE_SONIFICATION)
                            .build()
                    )
                    .setAudioFormat(
                        AudioFormat.Builder()
                            .setEncoding(AudioFormat.ENCODING_PCM_16BIT)
                            .setSampleRate(SAMPLE_RATE)
                            .setChannelMask(AudioFormat.CHANNEL_OUT_MONO)
                            .build()
                    )
                    .setBufferSizeInBytes(bufferBytes)
                    .setTransferMode(AudioTrack.MODE_STATIC)
                    .build()

                if (track.state != AudioTrack.STATE_INITIALIZED) {
                    fireHapticOnce()
                    return@thread
                }
                val written = track.write(pcm, 0, pcm.size)
                if (written <= 0) {
                    fireHapticOnce()
                    return@thread
                }
                // 先完成缓冲再同步触发震动与播放，确保瞬态对齐
                fireHapticOnce()
                track.play()
                val sleepMs = (pcm.size * 1000L / SAMPLE_RATE) + 45L
                Thread.sleep(sleepMs)
                runCatching { track.stop() }
            } catch (_: Throwable) {
                fireHapticOnce()
            } finally {
                track?.let { runCatching { it.release() } }
            }
        }
    }

    private fun synthesizeBoltLockPcm(): ShortArray {
        val durationSec = 0.22
        val numSamples = (SAMPLE_RATE * durationSec).toInt()
        val dry = DoubleArray(numSamples)
        val pitchJitter = 1.0 + Random.nextDouble(-0.04, 0.04)
        val gainJitter = 1.0 + Random.nextDouble(-0.06, 0.06)

        var latchPhase = 0.0
        var boltPhase = 0.0
        val twoPi = 2.0 * PI

        for (i in 0 until numSamples) {
            val t = i.toDouble() / SAMPLE_RATE
            var sample = 0.0

            // Stage 1 (0..5ms): 高频金属击针 click (3.8kHz + 5.1kHz + 微噪)
            if (t <= 0.009) {
                val clickEnv = exp(-t * 680.0)
                val noise = (Random.nextDouble() * 2.0 - 1.0) * 0.42
                val metal = sin(twoPi * 3800.0 * pitchJitter * t) * 0.45 +
                    sin(twoPi * 5100.0 * pitchJitter * t) * 0.22
                sample += (metal + noise) * clickEnv * 0.72
            }

            // 5..30ms: 30ms 锁芯空程滑动微响
            if (t in 0.005..0.030) {
                val slideNoise = (Random.nextDouble() * 2.0 - 1.0) * 0.025
                sample += slideNoise
            }

            // Stage 2 (30..55ms): 锁舌咬合「咔」(1160Hz -> 410Hz, 25ms)
            if (t >= 0.030 && t <= 0.072) {
                val t2 = t - 0.030
                val env2 = exp(-t2 * 145.0)
                val latchFreq = (410.0 + 750.0 * exp(-t2 * 110.0)) * pitchJitter
                latchPhase += twoPi * latchFreq / SAMPLE_RATE
                val clickTransient = if (t2 < 0.008) {
                    (sin(twoPi * 2300.0 * pitchJitter * t2) * 0.4 +
                        (Random.nextDouble() * 2.0 - 1.0) * 0.35) * exp(-t2 * 420.0)
                } else 0.0
                sample += (sin(latchPhase) * 0.56 + clickTransient) * env2
            }

            // Stage 3 (33..140ms): 重型门栓低频衰减 (110Hz -> 56Hz, ~90ms)
            if (t >= 0.033) {
                val t3 = t - 0.033
                val env3 = exp(-t3 * 32.0)
                val boltFreq = (56.0 + 54.0 * exp(-t3 * 42.0)) * pitchJitter
                boltPhase += twoPi * boltFreq / SAMPLE_RATE
                val body = sin(boltPhase) * 0.78 + sin(boltPhase * 2.0) * 0.16
                sample += body * env3
            }

            dry[i] = sample * gainJitter
        }

        // 短金属腔体早期反射 (+11ms @ 0.20, +19ms @ 0.11)
        val tap1 = (0.011 * SAMPLE_RATE).toInt()
        val tap2 = (0.019 * SAMPLE_RATE).toInt()
        val pcm = ShortArray(numSamples)
        for (i in 0 until numSamples) {
            var v = dry[i]
            if (i >= tap1) v += dry[i - tap1] * 0.20
            if (i >= tap2) v += dry[i - tap2] * 0.11
            pcm[i] = (v.coerceIn(-1.0, 1.0) * Short.MAX_VALUE * 0.92).toInt().toShort()
        }
        return pcm
    }

    private fun synthesizeUnlockPcm(): ShortArray {
        val durationSec = 0.26
        val numSamples = (SAMPLE_RATE * durationSec).toInt()
        val pcm = ShortArray(numSamples)
        val jitter = 1.0 + Random.nextDouble(-0.04, 0.04)
        val twoPi = 2.0 * PI

        for (i in 0 until numSamples) {
            val t = i.toDouble() / SAMPLE_RATE
            var v = 0.0
            // 弹子 1 (0ms)
            if (t < 0.018) {
                v += (sin(twoPi * 2700.0 * jitter * t) * 0.42 +
                    (Random.nextDouble() * 2.0 - 1.0) * 0.2) * exp(-t * 360.0)
            }
            // 弹子 2 + 黄铜轻响 (34ms)
            if (t >= 0.034) {
                val t2 = t - 0.034
                val releaseClick = if (t2 < 0.018) {
                    sin(twoPi * 3400.0 * jitter * t2) * 0.35 * exp(-t2 * 300.0)
                } else 0.0
                val brassBell = (sin(twoPi * 587.33 * jitter * t2) * 0.28 +
                    sin(twoPi * 880.0 * jitter * t2) * 0.18) * exp(-t2 * 14.5)
                v += releaseClick + brassBell
            }
            pcm[i] = (v.coerceIn(-1.0, 1.0) * Short.MAX_VALUE * 0.88).toInt().toShort()
        }
        return pcm
    }

    private fun synthesizeBreatherPcm(): ShortArray {
        val durationSec = 0.16
        val numSamples = (SAMPLE_RATE * durationSec).toInt()
        val pcm = ShortArray(numSamples)
        val jitter = 1.0 + Random.nextDouble(-0.03, 0.03)
        val twoPi = 2.0 * PI

        for (i in 0 until numSamples) {
            val t = i.toDouble() / SAMPLE_RATE
            var v = 0.0
            if (t < 0.016) {
                v += sin(twoPi * 1650.0 * jitter * t) * 0.34 * exp(-t * 280.0)
            }
            if (t >= 0.045) {
                val t2 = t - 0.045
                v += sin(twoPi * 1120.0 * jitter * t2) * 0.42 * exp(-t2 * 95.0)
            }
            pcm[i] = (v.coerceIn(-1.0, 1.0) * Short.MAX_VALUE * 0.85).toInt().toShort()
        }
        return pcm
    }
}
