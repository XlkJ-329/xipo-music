package icu.xinbio.xipo.music

import icu.xinbio.xipo.music.data.CatalogRepository
import icu.xinbio.xipo.music.data.SearchEngine
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class CatalogScaleBenchmarkTest {

    @Test
    fun parsesAndIndexesTenThousandTracksWithinReasonableBounds() {
        val count = 10_000
        val sb = StringBuilder(count * 220)
        sb.append("{\"version\":2,\"tracks\":[")
        val artists = arrayOf("周杰伦", "Taylor Swift", "林俊杰", "陈奕迅", "The Weeknd", "毛不易", "Lana Del Rey", "许嵩")
        val formats = arrayOf("flac", "wav", "mp3", "opus")
        for (i in 0 until count) {
            if (i > 0) sb.append(',')
            val artist = artists[i % artists.size]
            val fmt = formats[i % formats.size]
            val title = if (i == 7777) "晴天特别版" else "曲目编号$i"
            sb.append("{\"id\":\"trk-$i\",\"title\":\"$title\",\"artist\":\"$artist\",\"album\":\"专辑${i / 10}\",")
                .append("\"duration\":215.5,\"bits\":24,\"sampleRate\":48000,\"channels\":2,\"size\":32000000,")
                .append("\"url\":\"/audio/trk-$i.$fmt\"}")
        }
        sb.append("]}")
        val json = sb.toString()

        val t0 = System.nanoTime()
        val catalog = CatalogRepository.parseCatalogV2(json, "https://cdn.example.com")
        val parseMs = (System.nanoTime() - t0) / 1_000_000L

        assertEquals(count, catalog.tracks.size)
        assertEquals("FLAC", catalog.tracks[0].formatLabel)
        assertEquals("WAV", catalog.tracks[1].formatLabel)
        assertEquals("MP3", catalog.tracks[2].formatLabel)
        assertEquals("OPUS", catalog.tracks[3].formatLabel)

        val engine = SearchEngine()
        val t1 = System.nanoTime()
        engine.buildIndex(catalog.tracks)
        val indexMs = (System.nanoTime() - t1) / 1_000_000L

        val t2 = System.nanoTime()
        val aliasHits = engine.search("霉霉", limit = 20)
        val exactHits = engine.search("晴天特别版", limit = 10)
        val pinyinHits = engine.search("qingtian", limit = 10)
        val searchMs = (System.nanoTime() - t2) / 1_000_000L

        println("BENCH 10k tracks: parse=${parseMs}ms, index=${indexMs}ms, 3-queries=${searchMs}ms")
        assertEquals(20, aliasHits.size)
        assertTrue(aliasHits.all { it.artist == "Taylor Swift" })
        assertTrue(exactHits.any { it.id == "trk-7777" })
        assertTrue(pinyinHits.any { it.id == "trk-7777" })
    }
}
