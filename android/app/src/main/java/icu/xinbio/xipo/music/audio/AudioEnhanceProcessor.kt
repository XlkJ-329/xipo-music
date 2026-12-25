package icu.xinbio.xipo.music.audio

import androidx.annotation.OptIn
import androidx.media3.common.C
import androidx.media3.common.audio.AudioProcessor
import androidx.media3.common.audio.BaseAudioProcessor
import androidx.media3.common.util.UnstableApi
import icu.xinbio.xipo.music.model.AudioEnhanceMode
import java.nio.ByteBuffer
import java.nio.ByteOrder
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.exp
import kotlin.math.max
import kotlin.math.min
import kotlin.math.pow
import kotlin.math.sin
import kotlin.math.sqrt
import kotlin.math.tanh

/**
 * Pure Native Real-Time Streaming 32-bit Float DSP Engine for Media3 ExoPlayer.
 * Processes decoded PCM frames on the fly (zero full-file download required, preserves original FLAC files untouched):
 * - PURE: Bit-exact zero-DSP bypass
 * - MASTER (臻品母带): 4-band RBJ stereo biquad EQ + subtle analog harmonic sheen + gentle bus dynamics + soft limiter
 * - SPATIAL (全景立体声): 150Hz bass mono-anchor crossover + M/S stereo widening + damped concert early reflections + soft limiter
 */
@OptIn(UnstableApi::class)
class AudioEnhanceProcessor : BaseAudioProcessor() {

    private class Biquad {
        var b0 = 1.0; var b1 = 0.0; var b2 = 0.0
        var a1 = 0.0; var a2 = 0.0
        var z1 = 0.0; var z2 = 0.0

        fun reset() { z1 = 0.0; z2 = 0.0 }

        fun setLowShelf(sr: Double, freq: Double, gainDb: Double, slope: Double = 0.72) {
            val a = 10.0.pow(gainDb / 40.0)
            val w0 = 2.0 * PI * (freq.coerceIn(20.0, sr * 0.45)) / sr
            val cw = cos(w0)
            val sw = sin(w0)
            val alpha = sw / 2.0 * sqrt((a + 1.0 / a) * (1.0 / slope - 1.0) + 2.0)
            val twoSqrtAAlpha = 2.0 * sqrt(a) * alpha
            val a0 = (a + 1.0) + (a - 1.0) * cw + twoSqrtAAlpha
            b0 = (a * ((a + 1.0) - (a - 1.0) * cw + twoSqrtAAlpha)) / a0
            b1 = (2.0 * a * ((a - 1.0) - (a + 1.0) * cw)) / a0
            b2 = (a * ((a + 1.0) - (a - 1.0) * cw - twoSqrtAAlpha)) / a0
            a1 = (-2.0 * ((a - 1.0) + (a + 1.0) * cw)) / a0
            a2 = ((a + 1.0) + (a - 1.0) * cw - twoSqrtAAlpha) / a0
        }

        fun setHighShelf(sr: Double, freq: Double, gainDb: Double, slope: Double = 0.70) {
            val a = 10.0.pow(gainDb / 40.0)
            val w0 = 2.0 * PI * (freq.coerceIn(20.0, sr * 0.45)) / sr
            val cw = cos(w0)
            val sw = sin(w0)
            val alpha = sw / 2.0 * sqrt((a + 1.0 / a) * (1.0 / slope - 1.0) + 2.0)
            val twoSqrtAAlpha = 2.0 * sqrt(a) * alpha
            val a0 = (a + 1.0) - (a - 1.0) * cw + twoSqrtAAlpha
            b0 = (a * ((a + 1.0) + (a - 1.0) * cw + twoSqrtAAlpha)) / a0
            b1 = (-2.0 * a * ((a - 1.0) + (a + 1.0) * cw)) / a0
            b2 = (a * ((a + 1.0) + (a - 1.0) * cw - twoSqrtAAlpha)) / a0
            a1 = (2.0 * ((a - 1.0) - (a + 1.0) * cw)) / a0
            a2 = ((a + 1.0) - (a - 1.0) * cw - twoSqrtAAlpha) / a0
        }

        fun setPeaking(sr: Double, freq: Double, gainDb: Double, q: Double) {
            val a = 10.0.pow(gainDb / 40.0)
            val w0 = 2.0 * PI * (freq.coerceIn(20.0, sr * 0.45)) / sr
            val cw = cos(w0)
            val alpha = sin(w0) / (2.0 * q)
            val a0 = 1.0 + alpha / a
            b0 = (1.0 + alpha * a) / a0
            b1 = (-2.0 * cw) / a0
            b2 = (1.0 - alpha * a) / a0
            a1 = (-2.0 * cw) / a0
            a2 = (1.0 - alpha / a) / a0
        }

        fun setLowPass(sr: Double, freq: Double, q: Double = 0.7071) {
            val w0 = 2.0 * PI * (freq.coerceIn(20.0, sr * 0.45)) / sr
            val cw = cos(w0)
            val alpha = sin(w0) / (2.0 * q)
            val a0 = 1.0 + alpha
            b0 = ((1.0 - cw) * 0.5) / a0
            b1 = (1.0 - cw) / a0
            b2 = ((1.0 - cw) * 0.5) / a0
            a1 = (-2.0 * cw) / a0
            a2 = (1.0 - alpha) / a0
        }

        inline fun process(x: Double): Double {
            val y = b0 * x + z1
            z1 = b1 * x - a1 * y + z2
            z2 = b2 * x - a2 * y
            return y
        }
    }

    /**
     * Reusable pure-Kotlin stereo DSP kernel (also directly unit-tested without Android runtime).
     */
    class StereoDspKernel {
        private var sampleRate = 48000.0

        // Master 4-band EQ (L/R)
        private val mSubL = Biquad(); private val mSubR = Biquad()
        private val mMudL = Biquad(); private val mMudR = Biquad()
        private val mPresL = Biquad(); private val mPresR = Biquad()
        private val mAirL = Biquad(); private val mAirR = Biquad()
        private var compEnv = 0.0
        private var compAttack = 0.0015
        private var compRelease = 0.00018

        // Spatial crossover + air + early reflection delay lines
        private val sBassLpL = Biquad(); private val sBassLpR = Biquad()
        private val sAirL = Biquad(); private val sAirR = Biquad()
        private var delayMask = 4095
        private var delayL = FloatArray(4096)
        private var delayR = FloatArray(4096)
        private var delayPos = 0
        private var tap1L = 550; private var tap2L = 1100
        private var tap1R = 670; private var tap2R = 1320
        private var dampL = 0.0; private var dampR = 0.0
        private var dampAlpha = 0.42

        // Click-free mode crossfade state & zero-allocation output registers
        private var curMode = AudioEnhanceMode.PURE
        private var prevMode = AudioEnhanceMode.PURE
        private var fadeRem = 0
        private var fadeTotal = 960
        private var outL = 0.0
        private var outR = 0.0

        fun isPureSettled(): Boolean = curMode == AudioEnhanceMode.PURE && fadeRem == 0

        fun configure(srHz: Int) {
            val sr = srHz.coerceIn(8000, 384000).toDouble()
            sampleRate = sr

            // Master EQ tuning: tight sub weight, clean low-mid separation, vivid vocals, silky studio air
            mSubL.setLowShelf(sr, 68.0, 2.6, 0.72); mSubR.setLowShelf(sr, 68.0, 2.6, 0.72)
            mMudL.setPeaking(sr, 260.0, -1.6, 1.15); mMudR.setPeaking(sr, 260.0, -1.6, 1.15)
            mPresL.setPeaking(sr, 3200.0, 2.1, 0.90); mPresR.setPeaking(sr, 3200.0, 2.1, 0.90)
            mAirL.setHighShelf(sr, 11500.0, 3.2, 0.68); mAirR.setHighShelf(sr, 11500.0, 3.2, 0.68)
            compAttack = 1.0 - exp(-1.0 / (sr * 0.014))
            compRelease = 1.0 - exp(-1.0 / (sr * 0.120))

            // Spatial tuning: 150Hz sub-bass mono-anchor + warm air shelf + early reflection taps
            sBassLpL.setLowPass(sr, 150.0, 0.7071); sBassLpR.setLowPass(sr, 150.0, 0.7071)
            sAirL.setHighShelf(sr, 9500.0, 2.2, 0.70); sAirR.setHighShelf(sr, 9500.0, 2.2, 0.70)

            var pow2 = 2048
            val needed = (sr * 0.040).toInt() + 16
            while (pow2 < needed) pow2 = pow2 shl 1
            if (delayL.size != pow2) {
                delayL = FloatArray(pow2)
                delayR = FloatArray(pow2)
                delayMask = pow2 - 1
            }
            tap1L = (sr * 0.0115).toInt().coerceIn(32, delayMask - 1)
            tap2L = (sr * 0.0230).toInt().coerceIn(64, delayMask - 1)
            tap1R = (sr * 0.0140).toInt().coerceIn(32, delayMask - 1)
            tap2R = (sr * 0.0275).toInt().coerceIn(64, delayMask - 1)
            dampAlpha = 1.0 - exp(-2.0 * PI * 4500.0 / sr)
            fadeTotal = (sr * 0.020).toInt().coerceAtLeast(128)
            resetState()
        }

        fun resetState() {
            mSubL.reset(); mSubR.reset()
            mMudL.reset(); mMudR.reset()
            mPresL.reset(); mPresR.reset()
            mAirL.reset(); mAirR.reset()
            sBassLpL.reset(); sBassLpR.reset()
            sAirL.reset(); sAirR.reset()
            delayL.fill(0f); delayR.fill(0f)
            delayPos = 0
            compEnv = 0.0
            dampL = 0.0; dampR = 0.0
            fadeRem = 0
        }

        private fun softLimit(x: Double): Double {
            val ceiling = 0.94
            return if (abs(x) <= 0.72) x else ceiling * tanh(x / ceiling)
        }

        private fun processMaster(inL: Double, inR: Double) {
            var l = mAirL.process(mPresL.process(mMudL.process(mSubL.process(inL))))
            var r = mAirR.process(mPresR.process(mMudR.process(mSubR.process(inR))))

            // Subtle stereo openness (1.14x Side lift)
            val mid = (l + r) * 0.5
            val side = (l - r) * 0.5 * 1.14
            l = mid + side
            r = mid - side

            // Gentle mastering bus dynamics (threshold -14dBFS ≈ 0.20, ratio 2.2:1)
            val peak = max(abs(l), abs(r))
            val coeff = if (peak > compEnv) compAttack else compRelease
            compEnv += (peak - compEnv) * coeff
            val thresh = 0.20
            val gain = if (compEnv > thresh) {
                val over = compEnv / thresh
                over.pow(-0.52) * 1.16
            } else {
                1.16
            }
            l *= gain
            r *= gain

            // Subtle even-harmonic analog warmth + true-peak soft ceiling
            outL = softLimit(l + 0.032 * l * l * (if (l >= 0.0) 1.0 else -1.0))
            outR = softLimit(r + 0.032 * r * r * (if (r >= 0.0) 1.0 else -1.0))
        }

        private fun processSpatial(inL: Double, inR: Double) {
            // Split sub-bass (<150Hz) vs mid/high (>=150Hz)
            val lowL = sBassLpL.process(inL)
            val lowR = sBassLpR.process(inR)
            val hiL = inL - lowL
            val hiR = inR - lowR

            // Keep low-end focused & punchy in center; widen mid/high stereo stage dramatically
            val lowMid = (lowL + lowR) * 0.5 * 1.08
            val lowSide = (lowL - lowR) * 0.5 * 0.35
            val hiMid = (hiL + hiR) * 0.5 * 0.94
            val hiSide = (hiL - hiR) * 0.5 * 1.64

            var l = (lowMid + lowSide) + (hiMid + hiSide)
            var r = (lowMid - lowSide) + (hiMid - hiSide)

            // Warm damped early-reflection depth taps (cross-fed for natural acoustic space)
            delayL[delayPos] = hiL.toFloat()
            delayR[delayPos] = hiR.toFloat()
            val refL = delayR[(delayPos - tap1L) and delayMask] * 0.13 +
                delayL[(delayPos - tap2L) and delayMask] * 0.065
            val refR = delayL[(delayPos - tap1R) and delayMask] * 0.13 +
                delayR[(delayPos - tap2R) and delayMask] * 0.065
            delayPos = (delayPos + 1) and delayMask

            dampL += (refL - dampL) * dampAlpha
            dampR += (refR - dampR) * dampAlpha

            l = sAirL.process(l + dampL)
            r = sAirR.process(r + dampR)
            outL = softLimit(l * 1.02)
            outR = softLimit(r * 1.02)
        }

        private fun evalMode(mode: AudioEnhanceMode, l: Double, r: Double) {
            when (mode) {
                AudioEnhanceMode.PURE -> { outL = l; outR = r }
                AudioEnhanceMode.MASTER -> processMaster(l, r)
                AudioEnhanceMode.SPATIAL -> processSpatial(l, r)
            }
        }

        fun processStereo(
            left: FloatArray,
            right: FloatArray,
            count: Int,
            targetMode: AudioEnhanceMode
        ) {
            if (targetMode != curMode) {
                prevMode = curMode
                curMode = targetMode
                fadeRem = fadeTotal
            }
            if (curMode == AudioEnhanceMode.PURE && fadeRem == 0) return

            for (i in 0 until count) {
                val inL = left[i].toDouble()
                val inR = right[i].toDouble()
                if (fadeRem > 0) {
                    val t = 1.0 - (fadeRem.toDouble() / fadeTotal.toDouble())
                    fadeRem--
                    evalMode(prevMode, inL, inR)
                    val pL = outL
                    val pR = outR
                    evalMode(curMode, inL, inR)
                    left[i] = (pL * (1.0 - t) + outL * t).toFloat()
                    right[i] = (pR * (1.0 - t) + outR * t).toFloat()
                } else {
                    evalMode(curMode, inL, inR)
                    left[i] = outL.toFloat()
                    right[i] = outR.toFloat()
                }
            }
        }
    }

    @Volatile
    private var desiredMode: AudioEnhanceMode = AudioEnhanceMode.PURE
    private val kernel = StereoDspKernel()
    private var scratchL = FloatArray(1024)
    private var scratchR = FloatArray(1024)

    fun setMode(mode: AudioEnhanceMode) {
        desiredMode = mode
    }

    override fun onConfigure(inputAudioFormat: AudioProcessor.AudioFormat): AudioProcessor.AudioFormat {
        val okEncoding = when (inputAudioFormat.encoding) {
            C.ENCODING_PCM_16BIT,
            C.ENCODING_PCM_24BIT,
            C.ENCODING_PCM_32BIT,
            C.ENCODING_PCM_FLOAT -> true
            else -> false
        }
        if (!okEncoding || inputAudioFormat.channelCount <= 0) return AudioProcessor.AudioFormat.NOT_SET
        kernel.configure(inputAudioFormat.sampleRate)
        return inputAudioFormat
    }

    override fun queueInput(inputBuffer: ByteBuffer) {
        val remaining = inputBuffer.remaining()
        if (remaining <= 0) return

        val mode = desiredMode
        val channels = inputAudioFormat.channelCount
        // Fast bit-exact PCM pass-through for non-stereo or settled PURE mode (copies buffer per BaseAudioProcessor contract; no DSP filtering/gain)
        if (channels != 2 || (mode == AudioEnhanceMode.PURE && kernel.isPureSettled())) {
            val out = replaceOutputBuffer(remaining)
            out.put(inputBuffer)
            out.flip()
            return
        }

        val enc = inputAudioFormat.encoding
        val bytesPerSample = when (enc) {
            C.ENCODING_PCM_16BIT -> 2
            C.ENCODING_PCM_24BIT -> 3
            C.ENCODING_PCM_32BIT, C.ENCODING_PCM_FLOAT -> 4
            else -> {
                val out = replaceOutputBuffer(remaining)
                out.put(inputBuffer)
                out.flip()
                return
            }
        }
        val frameBytes = bytesPerSample * 2
        val frames = remaining / frameBytes
        if (frames <= 0) {
            val out = replaceOutputBuffer(remaining)
            out.put(inputBuffer)
            out.flip()
            return
        }

        if (scratchL.size < frames) {
            scratchL = FloatArray(frames)
            scratchR = FloatArray(frames)
        }

        val inBuf = inputBuffer.order(ByteOrder.LITTLE_ENDIAN)
        when (enc) {
            C.ENCODING_PCM_16BIT -> {
                for (i in 0 until frames) {
                    scratchL[i] = inBuf.short / 32768f
                    scratchR[i] = inBuf.short / 32768f
                }
            }
            C.ENCODING_PCM_24BIT -> {
                for (i in 0 until frames) {
                    val l0 = inBuf.get().toInt() and 0xFF
                    val l1 = inBuf.get().toInt() and 0xFF
                    val l2 = inBuf.get().toInt()
                    scratchL[i] = ((l2 shl 16) or (l1 shl 8) or l0) / 8388608f

                    val r0 = inBuf.get().toInt() and 0xFF
                    val r1 = inBuf.get().toInt() and 0xFF
                    val r2 = inBuf.get().toInt()
                    scratchR[i] = ((r2 shl 16) or (r1 shl 8) or r0) / 8388608f
                }
            }
            C.ENCODING_PCM_32BIT -> {
                for (i in 0 until frames) {
                    scratchL[i] = inBuf.int / 2147483648f
                    scratchR[i] = inBuf.int / 2147483648f
                }
            }
            C.ENCODING_PCM_FLOAT -> {
                for (i in 0 until frames) {
                    scratchL[i] = inBuf.float
                    scratchR[i] = inBuf.float
                }
            }
        }

        kernel.processStereo(scratchL, scratchR, frames, mode)

        val out = replaceOutputBuffer(frames * frameBytes).order(ByteOrder.LITTLE_ENDIAN)
        when (enc) {
            C.ENCODING_PCM_16BIT -> {
                for (i in 0 until frames) {
                    out.putShort((scratchL[i].coerceIn(-1f, 0.999969f) * 32767f).toInt().toShort())
                    out.putShort((scratchR[i].coerceIn(-1f, 0.999969f) * 32767f).toInt().toShort())
                }
            }
            C.ENCODING_PCM_24BIT -> {
                for (i in 0 until frames) {
                    val lv = (scratchL[i].coerceIn(-1f, 0.999999f) * 8388607f).toInt()
                    out.put((lv and 0xFF).toByte())
                    out.put(((lv ushr 8) and 0xFF).toByte())
                    out.put(((lv ushr 16) and 0xFF).toByte())

                    val rv = (scratchR[i].coerceIn(-1f, 0.999999f) * 8388607f).toInt()
                    out.put((rv and 0xFF).toByte())
                    out.put(((rv ushr 8) and 0xFF).toByte())
                    out.put(((rv ushr 16) and 0xFF).toByte())
                }
            }
            C.ENCODING_PCM_32BIT -> {
                for (i in 0 until frames) {
                    out.putInt((scratchL[i].coerceIn(-1f, 0.999999f) * 2147483647.0).toInt())
                    out.putInt((scratchR[i].coerceIn(-1f, 0.999999f) * 2147483647.0).toInt())
                }
            }
            C.ENCODING_PCM_FLOAT -> {
                for (i in 0 until frames) {
                    out.putFloat(scratchL[i].coerceIn(-1f, 1f))
                    out.putFloat(scratchR[i].coerceIn(-1f, 1f))
                }
            }
        }
        out.flip()
    }

    override fun onFlush() {
        kernel.resetState()
    }

    override fun onReset() {
        kernel.resetState()
    }
}
