package icu.xinbio.xipo.music.audio

import androidx.annotation.OptIn
import androidx.media3.common.C
import androidx.media3.common.audio.AudioProcessor
import androidx.media3.common.audio.BaseAudioProcessor
import androidx.media3.common.util.UnstableApi
import java.nio.ByteBuffer
import java.nio.ByteOrder
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.ln
import kotlin.math.max
import kotlin.math.min
import kotlin.math.pow
import kotlin.math.sin
import kotlin.math.sqrt

/**
 * Lock-free spectrum bus transferring real-time decoded PCM FFT bands
 * from Media3 ExoPlayer's audio thread directly to the OpenGL ES 3.0 render thread.
 */
object AudioSpectrumBus {
    const val BAND_COUNT = 128

    @Volatile var bass: Float = 0f
    @Volatile var mid: Float = 0f
    @Volatile var treble: Float = 0f
    @Volatile var energy: Float = 0f
    @Volatile var beat: Float = 0f
    @Volatile var lastAudioFrameMs: Long = 0L

    private val frontBins = FloatArray(BAND_COUNT)
    private val backBins = FloatArray(BAND_COUNT)
    @Volatile private var readFront = true

    fun publish(
        bins: FloatArray,
        bassVal: Float,
        midVal: Float,
        trebleVal: Float,
        energyVal: Float,
        beatVal: Float
    ) {
        val target = if (readFront) backBins else frontBins
        System.arraycopy(bins, 0, target, 0, BAND_COUNT)
        bass = bassVal
        mid = midVal
        treble = trebleVal
        energy = energyVal
        beat = beatVal
        lastAudioFrameMs = System.nanoTime() / 1_000_000L
        readFront = !readFront
    }

    fun copyBinsInto(dest: FloatArray) {
        val src = if (readFront) frontBins else backBins
        val n = min(dest.size, BAND_COUNT)
        System.arraycopy(src, 0, dest, 0, n)
    }

    fun reset() {
        frontBins.fill(0f)
        backBins.fill(0f)
        bass = 0f
        mid = 0f
        treble = 0f
        energy = 0f
        beat = 0f
    }
}

/**
 * Real-time zero-allocation Radix-2 FFT AudioProcessor attached directly to Media3 ExoPlayer.
 * Intercepts decoded PCM samples (16-bit, 24-bit, 32-bit, or float) straight out of the FLAC/WAV/AAC
 * decoder and computes 128 logarithmic spectrum bands + bass/mid/treble/beat impulse at ~86Hz.
 */
@OptIn(UnstableApi::class)
class FftAudioProcessor : BaseAudioProcessor() {

    companion object {
        private const val FFT_SIZE = 1024
        private const val HOP_SIZE = 512
        private const val HALF_FFT = FFT_SIZE / 2
    }

    private val ring = FloatArray(FFT_SIZE)
    private var ringWritePos = 0
    private var samplesSinceFft = 0

    private val real = FloatArray(FFT_SIZE)
    private val imag = FloatArray(FFT_SIZE)
    private val hann = FloatArray(FFT_SIZE) { i ->
        (0.5 * (1.0 - cos(2.0 * PI * i / (FFT_SIZE - 1)))).toFloat()
    }
    private val bitRev = IntArray(FFT_SIZE)
    private val cosTable = FloatArray(HALF_FFT)
    private val sinTable = FloatArray(HALF_FFT)

    private val smoothedBands = FloatArray(AudioSpectrumBus.BAND_COUNT)
    private var prevBass = 0f
    private var beatEnvelope = 0f

    init {
        val bits = 10 // log2(1024)
        for (i in 0 until FFT_SIZE) {
            var rev = 0
            var x = i
            for (b in 0 until bits) {
                rev = (rev shl 1) or (x and 1)
                x = x ushr 1
            }
            bitRev[i] = rev
        }
        for (i in 0 until HALF_FFT) {
            val angle = -2.0 * PI * i / FFT_SIZE
            cosTable[i] = cos(angle).toFloat()
            sinTable[i] = sin(angle).toFloat()
        }
    }

    override fun onConfigure(inputAudioFormat: AudioProcessor.AudioFormat): AudioProcessor.AudioFormat {
        // Pass through unaltered; support 16-bit, 24-bit, 32-bit, and float PCM seamlessly
        return when (inputAudioFormat.encoding) {
            C.ENCODING_PCM_16BIT,
            C.ENCODING_PCM_24BIT,
            C.ENCODING_PCM_32BIT,
            C.ENCODING_PCM_FLOAT -> inputAudioFormat
            else -> AudioProcessor.AudioFormat.NOT_SET
        }
    }

    override fun queueInput(inputBuffer: ByteBuffer) {
        val remaining = inputBuffer.remaining()
        if (remaining <= 0) return

        val dup = inputBuffer.asReadOnlyBuffer().order(ByteOrder.LITTLE_ENDIAN)
        extractSamplesAndRunFft(dup)

        val out = replaceOutputBuffer(remaining)
        out.put(inputBuffer)
        out.flip()
    }

    private fun extractSamplesAndRunFft(buf: ByteBuffer) {
        val channels = max(1, inputAudioFormat.channelCount)
        val encoding = inputAudioFormat.encoding

        when (encoding) {
            C.ENCODING_PCM_16BIT -> {
                val frameBytes = channels * 2
                while (buf.remaining() >= frameBytes) {
                    var sum = 0f
                    for (c in 0 until channels) {
                        sum += buf.short / 32768f
                    }
                    pushSample(sum / channels)
                }
            }
            C.ENCODING_PCM_24BIT -> {
                val frameBytes = channels * 3
                while (buf.remaining() >= frameBytes) {
                    var sum = 0f
                    for (c in 0 until channels) {
                        val b0 = buf.get().toInt() and 0xFF
                        val b1 = buf.get().toInt() and 0xFF
                        val b2 = buf.get().toInt()
                        val sample24 = (b2 shl 16) or (b1 shl 8) or b0
                        sum += sample24 / 8388608f
                    }
                    pushSample(sum / channels)
                }
            }
            C.ENCODING_PCM_32BIT -> {
                val frameBytes = channels * 4
                while (buf.remaining() >= frameBytes) {
                    var sum = 0f
                    for (c in 0 until channels) {
                        sum += buf.int / 2147483648f
                    }
                    pushSample(sum / channels)
                }
            }
            C.ENCODING_PCM_FLOAT -> {
                val frameBytes = channels * 4
                while (buf.remaining() >= frameBytes) {
                    var sum = 0f
                    for (c in 0 until channels) {
                        sum += buf.float
                    }
                    pushSample(sum / channels)
                }
            }
        }
    }

    private fun pushSample(mono: Float) {
        ring[ringWritePos] = mono
        ringWritePos = (ringWritePos + 1) and (FFT_SIZE - 1)
        samplesSinceFft++
        if (samplesSinceFft >= HOP_SIZE) {
            samplesSinceFft = 0
            computeFft()
        }
    }

    private fun computeFft() {
        // Copy windowed samples in bit-reversed order
        var idx = ringWritePos
        for (i in 0 until FFT_SIZE) {
            val v = ring[idx] * hann[i]
            val dst = bitRev[i]
            real[dst] = v
            imag[dst] = 0f
            idx = (idx + 1) and (FFT_SIZE - 1)
        }

        // Iterative Cooley-Tukey Radix-2 FFT
        var size = 2
        while (size <= FFT_SIZE) {
            val half = size ushr 1
            val tableStep = FFT_SIZE / size
            var start = 0
            while (start < FFT_SIZE) {
                var k = 0
                for (j in start until start + half) {
                    val wr = cosTable[k]
                    val wi = sinTable[k]
                    val l = j + half
                    val tr = wr * real[l] - wi * imag[l]
                    val ti = wr * imag[l] + wi * real[l]
                    real[l] = real[j] - tr
                    imag[l] = imag[j] - ti
                    real[j] += tr
                    imag[j] += ti
                    k += tableStep
                }
                start += size
            }
            size = size shl 1
        }

        // Map 512 FFT bins logarithmically into 128 visual bands (24 Hz .. ~16 kHz)
        val sr = max(22050, inputAudioFormat.sampleRate).toFloat()
        val binHz = sr / FFT_SIZE
        val minFreq = 28f
        val maxFreq = min(16500f, sr * 0.45f)
        val freqRatio = (maxFreq / minFreq).toDouble()

        var bassSum = 0f; var bassCount = 0
        var midSum = 0f; var midCount = 0
        var trebleSum = 0f; var trebleCount = 0

        for (b in 0 until AudioSpectrumBus.BAND_COUNT) {
            val f0 = minFreq * freqRatio.pow(b.toDouble() / AudioSpectrumBus.BAND_COUNT).toFloat()
            val f1 = minFreq * freqRatio.pow((b + 1).toDouble() / AudioSpectrumBus.BAND_COUNT).toFloat()
            val i0 = max(1, min(HALF_FFT - 1, (f0 / binHz).toInt()))
            val i1 = max(i0, min(HALF_FFT - 1, (f1 / binHz).toInt()))

            var peakMag = 0f
            for (k in i0..i1) {
                val mag = sqrt(real[k] * real[k] + imag[k] * imag[k]) / (FFT_SIZE * 0.25f)
                if (mag > peakMag) peakMag = mag
            }
            // Perceptual dB compression + gentle high-frequency lift so treble dances cleanly
            val freqTilt = 1f + (b.toFloat() / AudioSpectrumBus.BAND_COUNT) * 0.72f
            val norm = (ln(1f + peakMag * 18f * freqTilt) / ln(19f)).coerceIn(0f, 1f)
            val prev = smoothedBands[b]
            val smooth = if (norm > prev) prev + (norm - prev) * 0.68f else prev + (norm - prev) * 0.24f
            smoothedBands[b] = smooth

            when {
                b < 24 -> { bassSum += smooth; bassCount++ }
                b < 76 -> { midSum += smooth; midCount++ }
                else -> { trebleSum += smooth; trebleCount++ }
            }
        }

        val bass = if (bassCount > 0) (bassSum / bassCount).coerceIn(0f, 1f) else 0f
        val mid = if (midCount > 0) (midSum / midCount).coerceIn(0f, 1f) else 0f
        val treble = if (trebleCount > 0) (trebleSum / trebleCount).coerceIn(0f, 1f) else 0f
        val energy = (bass * 0.45f + mid * 0.35f + treble * 0.20f).coerceIn(0f, 1f)

        val deltaBass = max(0f, bass - prevBass)
        prevBass = prevBass * 0.82f + bass * 0.18f
        beatEnvelope = max(beatEnvelope * 0.84f, (deltaBass * 3.8f).coerceIn(0f, 1f))

        AudioSpectrumBus.publish(smoothedBands, bass, mid, treble, energy, beatEnvelope)
    }

    override fun onFlush() {
        ring.fill(0f)
        ringWritePos = 0
        samplesSinceFft = 0
    }

    override fun onReset() {
        onFlush()
        smoothedBands.fill(0f)
        AudioSpectrumBus.reset()
    }
}
