package icu.xinbio.xipo.music.data

import android.content.Context
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.LinearGradient
import android.graphics.Paint
import android.graphics.Shader
import icu.xinbio.xipo.music.model.Track
import java.io.File
import java.io.FileOutputStream
import java.nio.ByteBuffer
import java.nio.ByteOrder
import kotlin.math.PI
import kotlin.math.exp
import kotlin.math.sin

/**
 * Built-in Native Studio Demo Pack (5 synthesized stereo 44.1kHz WAV tracks + cover art + bilingual LRC)
 * so the OSS flavor and offline first-launch immediately showcase real Media3 PCM -> OpenGL ES 3.0 FFT!
 */
object DemoStudioPack {

    private data class Spec(
        val id: String,
        val title: String,
        val artist: String,
        val album: String,
        val baseFreq: Double,
        val bpm: Double,
        val c1: Int,
        val c2: Int,
        val c3: Int,
        val lrc: String
    )

    private val SPECS = listOf(
        Spec(
            id = "demo-shanhai",
            title = "山海潮汐 · Shanhai Tide",
            artist = "汐珀声景 / Xipo Lab",
            album = "纯原生声学演播室",
            baseFreq = 110.0,
            bpm = 104.0,
            c1 = 0xFF0A1D3D.toInt(), c2 = 0xFF0E7490.toInt(), c3 = 0xFFF5C36C.toInt(),
            lrc = """
                [00:00.20]当午夜的海浪漫过山脊与星河
                [00:00.20]When midnight waves wash over mountain ridges and stars
                [00:05.50]每一道声波都在黑暗里镀上流金
                [00:05.50]Every frequency paints liquid gold across the dark
                [00:11.00]一桶直连，零中继，无损原声触手可及
                [00:11.00]Direct from the bucket, lossless and unhurried
                [00:16.50]原生 OpenGL 3D 引擎，真实 PCM 频谱实时驱动
                [00:16.50]Pure native OpenGL 3D driven by live decoded PCM
                [00:22.00]拖动舞台 360° 环视，双指缩放，双击回正视角
                [00:22.00]Drag to orbit 360°, pinch to zoom, double-tap to reset
                [00:28.00]汐珀音乐 · 纯原生自研版 1.0
                [00:28.00]Xipo Music · Pure Native Edition
            """.trimIndent()
        ),
        Spec(
            id = "demo-topography",
            title = "音域回响 · Sonic Horizon",
            artist = "汐珀声景 / Ajin Tribute",
            album = "纯原生声学演播室",
            baseFreq = 98.0,
            bpm = 116.0,
            c1 = 0xFF050A18.toInt(), c2 = 0xFF0055E6.toInt(), c3 = 0xFFFF3C19.toInt(),
            lrc = """
                [00:00.20]万千微砖在暗夜星球上缓缓起伏
                [00:00.20]Thousands of dark micro-tiles breathe across the horizon
                [00:05.80]低频如深海蓝焰，高频似炽热赤霞
                [00:05.80]Bass burns cobalt blue while treble ignites crimson peaks
                [00:11.50]立体歌词悬浮在声浪山谷正上方
                [00:11.50]Spatial 3D lyrics float above the sonic valley
                [00:17.20]告别网页卡顿，释放手机每一帧原生算力
                [00:17.20]Zero WebView overhead, pure native GPU fluidity
                [00:23.00]双击舞台任意处，镜头丝滑回正
                [00:23.00]Double-tap anywhere to spring smoothly back to center
            """.trimIndent()
        ),
        Spec(
            id = "demo-amber",
            title = "琥珀星河 · Amber River",
            artist = "汐珀声景",
            album = "星河漫游集",
            baseFreq = 130.81,
            bpm = 96.0,
            c1 = 0xFF140D2E.toInt(), c2 = 0xFF4F46E5.toInt(), c3 = 0xFFFDE68A.toInt(),
            lrc = """
                [00:00.20]错过了落日余晖，还会有满天星辰
                [00:00.20]Even past sunset, a sky of stars still awaits
                [00:06.50]星河粒子在指尖与节拍间流淌
                [00:06.50]Starlight drifts effortlessly between touch and beat
                [00:13.00]独立渲染线程，九十帧丝滑如镜
                [00:13.00]Dedicated render thread, fluid as quiet water
                [00:19.50]静下来，只听无损原声的呼吸
                [00:19.50]Slow down and hear every lossless overtone
            """.trimIndent()
        ),
        Spec(
            id = "demo-obsidian",
            title = "黑曜唱片 · Obsidian Vinyl",
            artist = "墨潮 · MoChao",
            album = "午夜黑胶室",
            baseFreq = 146.83,
            bpm = 108.0,
            c1 = 0xFF0C101C.toInt(), c2 = 0xFF1E293B.toInt(), c3 = 0xFFF0D49C.toInt(),
            lrc = """
                [00:00.20]黑胶纹路折射出一束温润流金
                [00:00.20]Anisotropic grooves catch a ribbon of warm gold
                [00:07.00]唱针轻落，整个房间沉入无损声场
                [00:07.00]The needle drops into an unhurried studio soundstage
                [00:14.00]边听边缓存，离线也能随时回放
                [00:14.00]Cached cleanly on disk for effortless offline replay
            """.trimIndent()
        ),
        Spec(
            id = "demo-aurora",
            title = "极光潮汐 · Liquid Aurora",
            artist = "极境之声 · Polar",
            album = "北纬六十六度",
            baseFreq = 123.47,
            bpm = 112.0,
            c1 = 0xFF041C2C.toInt(), c2 = 0xFF0EA5E9.toInt(), c3 = 0xFF7EE0D6.toInt(),
            lrc = """
                [00:00.20]三百六十度极光幕布在苍穹缓缓铺开
                [00:00.20]A 360-degree aurora dome unfolds overhead
                [00:07.20]每一束微光都与无损鼓点同频共振
                [00:07.20]Every ribbon pulses in lockstep with live percussion
                [00:14.50]纯净模式一键收起冗余，只留声与光
                [00:14.50]Pure stage mode strips away noise, leaving only light and sound
            """.trimIndent()
        )
    )

    fun buildDemoTracks(context: Context): List<Track> {
        val dir = File(context.cacheDir, "xipo-demo-v1").apply { mkdirs() }
        return SPECS.mapIndexed { idx, spec ->
            val wavFile = File(dir, "${spec.id}.wav")
            if (!wavFile.isFile || wavFile.length() < 44_100) {
                writeSynthesizedWav(wavFile, spec.baseFreq, spec.bpm, durationSec = 36)
            }
            val coverFile = File(dir, "${spec.id}.png")
            if (!coverFile.isFile || coverFile.length() < 1024) {
                writeCoverPng(coverFile, spec.title, spec.c1, spec.c2, spec.c3)
            }
            val fakeSha = (spec.id + "0".repeat(64)).take(64).lowercase().map {
                if (it in '0'..'9' || it in 'a'..'f') it else 'a'
            }.joinToString("")
            Track(
                id = spec.id,
                title = spec.title,
                artist = spec.artist,
                album = spec.album,
                durationSec = 36.0,
                bits = 24,
                sampleRate = 44100,
                channels = 2,
                sizeBytes = wavFile.length(),
                sha256 = fakeSha,
                audioUrl = wavFile.toURI().toString(),
                coverUrl = coverFile.toURI().toString(),
                lyricsSynced = true,
                isDemo = true,
                demoSeed = idx + 1,
                demoLrc = spec.lrc,
                formatLabel = "STUDIO"
            )
        }
    }

    private fun writeCoverPng(file: File, title: String, c1: Int, c2: Int, c3: Int) {
        val size = 384
        val bmp = Bitmap.createBitmap(size, size, Bitmap.Config.ARGB_8888)
        val canvas = Canvas(bmp)
        val bgPaint = Paint(Paint.ANTI_ALIAS_FLAG)
        bgPaint.shader = LinearGradient(0f, 0f, size.toFloat(), size.toFloat(), intArrayOf(c1, c2, c1), floatArrayOf(0f, 0.55f, 1f), Shader.TileMode.CLAMP)
        canvas.drawRect(0f, 0f, size.toFloat(), size.toFloat(), bgPaint)

        // Glowing acoustic vinyl ring motif
        val ringPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            style = Paint.Style.STROKE
            color = c3
            alpha = 180
            strokeWidth = 3f
        }
        canvas.drawCircle(size * 0.5f, size * 0.48f, size * 0.30f, ringPaint)
        ringPaint.alpha = 85
        ringPaint.strokeWidth = 1.8f
        canvas.drawCircle(size * 0.5f, size * 0.48f, size * 0.37f, ringPaint)

        val orbPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = c3
            alpha = 215
        }
        canvas.drawCircle(size * 0.5f, size * 0.48f, size * 0.12f, orbPaint)

        val txtPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.WHITE
            textAlign = Paint.Align.CENTER
            textSize = 26f
            isFakeBoldText = true
            setShadowLayer(8f, 0f, 2f, Color.BLACK)
        }
        canvas.drawText(title.substringBefore(" ·"), size * 0.5f, size * 0.86f, txtPaint)

        FileOutputStream(file).use { out ->
            bmp.compress(Bitmap.CompressFormat.PNG, 92, out)
        }
        bmp.recycle()
    }

    private fun writeSynthesizedWav(file: File, baseFreq: Double, bpm: Double, durationSec: Int) {
        val sampleRate = 44100
        val totalFrames = sampleRate * durationSec
        val dataBytes = totalFrames * 4 // stereo 16-bit
        val beatSec = 60.0 / bpm
        val chords = doubleArrayOf(1.0, 1.1892, 1.4983, 1.3348) // i - III - v - iv

        FileOutputStream(file).use { out ->
            // 44-byte WAV header
            val header = ByteBuffer.allocate(44).order(ByteOrder.LITTLE_ENDIAN).apply {
                put("RIFF".toByteArray())
                putInt(36 + dataBytes)
                put("WAVE".toByteArray())
                put("fmt ".toByteArray())
                putInt(16)
                putShort(1) // PCM
                putShort(2) // stereo
                putInt(sampleRate)
                putInt(sampleRate * 4)
                putShort(4)
                putShort(16)
                put("data".toByteArray())
                putInt(dataBytes)
            }
            out.write(header.array())

            val chunkFrames = 4096
            val chunkBuf = ByteArray(chunkFrames * 4)
            val bb = ByteBuffer.wrap(chunkBuf).order(ByteOrder.LITTLE_ENDIAN)

            var frame = 0
            while (frame < totalFrames) {
                val n = minOf(chunkFrames, totalFrames - frame)
                bb.clear()
                for (i in 0 until n) {
                    val t = (frame + i).toDouble() / sampleRate
                    val barIdx = ((t / (beatSec * 4.0)).toInt()) % chords.size
                    val root = baseFreq * chords[barIdx]
                    val beatPhase = (t % beatSec) / beatSec
                    val kickEnv = exp(-beatPhase * 11.5)
                    val kick = sin(2.0 * PI * (46.0 + 70.0 * exp(-beatPhase * 28.0)) * beatPhase * beatSec) * kickEnv * 0.44

                    val padL = (sin(2.0 * PI * root * t) * 0.22 +
                        sin(2.0 * PI * root * 1.5 * t + 0.3) * 0.14 +
                        sin(2.0 * PI * root * 2.0 * t) * 0.10)
                    val padR = (sin(2.0 * PI * root * 1.003 * t + 0.7) * 0.22 +
                        sin(2.0 * PI * root * 1.502 * t) * 0.14 +
                        sin(2.0 * PI * root * 2.004 * t) * 0.10)

                    // Crisp 16th-note crystalline arpeggio for bright high-mid FFT ridges
                    val stepPhase = (t % (beatSec * 0.5)) / (beatSec * 0.5)
                    val arpStep = ((t / (beatSec * 0.5)).toInt()) % 4
                    val arpMul = when (arpStep) { 0 -> 2.0; 1 -> 3.0; 2 -> 4.0; else -> 3.0 }
                    val arpEnv = exp(-stepPhase * 8.5) * 0.16
                    val arp = sin(2.0 * PI * root * arpMul * t) * arpEnv

                    val fade = when {
                        t < 0.8 -> t / 0.8
                        t > durationSec - 1.2 -> ((durationSec - t) / 1.2).coerceAtLeast(0.0)
                        else -> 1.0
                    }

                    val sL = ((kick + padL + arp * 0.85) * fade * 26000.0).toInt().coerceIn(-32767, 32767).toShort()
                    val sR = ((kick + padR + arp * 1.15) * fade * 26000.0).toInt().coerceIn(-32767, 32767).toShort()
                    bb.putShort(sL)
                    bb.putShort(sR)
                }
                out.write(chunkBuf, 0, n * 4)
                frame += n
            }
        }
    }
}
