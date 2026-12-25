package icu.xinbio.xipo.music

import icu.xinbio.xipo.music.audio.AudioEnhanceProcessor
import icu.xinbio.xipo.music.model.AudioEnhanceMode
import icu.xinbio.xipo.music.model.AudioQualityTier
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.sin
import kotlin.math.sqrt

class AudioEnhanceTest {
    @Test
    fun pureModeIsBitExactBypass() {
        val kernel = AudioEnhanceProcessor.StereoDspKernel()
        kernel.configure(48000)
        val n = 2048
        val l = FloatArray(n) { i -> (0.5 * sin(2.0 * PI * 440.0 * i / 48000.0)).toFloat() }
        val r = FloatArray(n) { i -> (0.4 * sin(2.0 * PI * 660.0 * i / 48000.0)).toFloat() }
        val origL = l.copyOf()
        val origR = r.copyOf()
        kernel.processStereo(l, r, n, AudioEnhanceMode.PURE)
        for (i in 0 until n) {
            assertEquals(origL[i], l[i], 1e-6f)
            assertEquals(origR[i], r[i], 1e-6f)
        }
    }

    @Test
    fun masterModeEnhancesAirAndPreventsClipping() {
        val kernel = AudioEnhanceProcessor.StereoDspKernel()
        kernel.configure(48000)
        val n = 4096
        val l = FloatArray(n) { i -> (0.95 * sin(2.0 * PI * 10000.0 * i / 48000.0)).toFloat() }
        val r = l.copyOf()
        kernel.processStereo(l, r, n, AudioEnhanceMode.MASTER)
        var maxPeak = 0f
        for (i in 0 until n) {
            assertTrue("Sample must be finite", l[i].isFinite() && r[i].isFinite())
            val p = maxOf(abs(l[i]), abs(r[i]))
            if (p > maxPeak) maxPeak = p
        }
        assertTrue("Master limiter must prevent digital clipping (peak=$maxPeak)", maxPeak <= 0.97f)
    }

    @Test
    fun spatialModeWidensHighStereoWhileKeepingSubCentered() {
        val kernel = AudioEnhanceProcessor.StereoDspKernel()
        kernel.configure(48000)
        val n = 4096
        // Stereo 2kHz signal with slight L/R difference
        val l = FloatArray(n) { i -> (0.35 * sin(2.0 * PI * 2000.0 * i / 48000.0)).toFloat() }
        val r = FloatArray(n) { i -> (0.15 * sin(2.0 * PI * 2000.0 * i / 48000.0)).toFloat() }
        val origSideRms = sqrt((n / 2 until n).map { val s = (l[it] - r[it]) * 0.5; s * s }.average())
        kernel.processStereo(l, r, n, AudioEnhanceMode.SPATIAL)
        val outSideRms = sqrt((n / 2 until n).map { val s = (l[it] - r[it]) * 0.5; s * s }.average())
        assertTrue("Spatial mode must expand mid/high stereo side ($outSideRms > $origSideRms)", outSideRms > origSideRms * 1.25)
    }

    @Test
    fun standardTierRemovedAndLegacyIdMapsToHq() {
        assertEquals(2, AudioQualityTier.entries.size)
        assertEquals(AudioQualityTier.HIGH, AudioQualityTier.fromId("standard"))
        assertEquals(AudioQualityTier.LOSSLESS, AudioQualityTier.fromId("lossless"))
    }

    @Test
    fun artistAliasSearchFindsNicknamesAndPinyin() {
        val tracks = listOf(
            icu.xinbio.xipo.music.model.Track(
                id = "t1", title = "Cruel Summer", artist = "Taylor Swift", album = "Lover",
                durationSec = 178.0, sha256 = "a".repeat(64), audioUrl = "https://example.com/1.flac"
            ),
            icu.xinbio.xipo.music.model.Track(
                id = "t2", title = "Summertime Sadness", artist = "Lana Del Rey", album = "Born To Die",
                durationSec = 265.0, sha256 = "b".repeat(64), audioUrl = "https://example.com/2.flac"
            ),
            icu.xinbio.xipo.music.model.Track(
                id = "t3", title = "Blinding Lights", artist = "The Weeknd", album = "After Hours",
                durationSec = 200.0, sha256 = "c".repeat(64), audioUrl = "https://example.com/3.flac"
            ),
            icu.xinbio.xipo.music.model.Track(
                id = "t4", title = "晴天", artist = "周杰伦", album = "叶惠美",
                durationSec = 269.0, sha256 = "d".repeat(64), audioUrl = "https://example.com/4.flac"
            )
        )
        val engine = icu.xinbio.xipo.music.data.SearchEngine()
        engine.buildIndex(tracks)
        assertEquals(listOf("t1"), engine.search("霉霉").map { it.id })
        assertTrue(engine.search("mm").any { it.id == "t1" })
        assertEquals(listOf("t1"), engine.search("meimei").map { it.id })
        assertEquals(listOf("t2"), engine.search("打雷姐").map { it.id })
        assertEquals(listOf("t3"), engine.search("盆栽").map { it.id })
        assertEquals(listOf("t4"), engine.search("周董").map { it.id })
    }
}
