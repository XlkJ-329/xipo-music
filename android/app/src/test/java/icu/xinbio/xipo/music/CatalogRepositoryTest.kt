package icu.xinbio.xipo.music

import icu.xinbio.xipo.music.data.CatalogRepository
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.IOException

class CatalogRepositoryTest {

    @get:Rule
    val tmp = TemporaryFolder()

    private fun sampleCatalogJson(title: String = "月光奏鸣曲"): String = """
        {
          "version": 2,
          "tracks": [
            {
              "id": "t1",
              "sha256": "${"a".repeat(64)}",
              "title": "$title",
              "artist": "贝多芬",
              "album": "古典精选",
              "duration": 210.5,
              "bits": 24,
              "sampleRate": 96000,
              "channels": 2,
              "size": 45000000,
              "url": "/audio/t1.flac",
              "hq": { "url": "/hq/t1.opus" },
              "cover": { "url": "/covers/classic.jpg" },
              "lyrics": {
                "url": "/lyrics/t1.lrc",
                "synced": true,
                "word": { "url": "/word/t1.json" }
              }
            },
            {
              "id": "t1-dup",
              "sha256": "${"a".repeat(64)}",
              "title": "重复曲目应被去重",
              "artist": "贝多芬",
              "album": "古典精选",
              "url": "/audio/t1-dup.flac"
            },
            {
              "id": "t2",
              "sha256": "${"b".repeat(64)}",
              "title": "致爱丽丝",
              "artist": "贝多芬",
              "album": "古典精选",
              "url": "/audio/t2.flac"
            }
          ]
        }
    """.trimIndent()

    @Test
    fun customUrlFetchesCachesAndParsesRelativeUrlsAndAlbumCoverFallback() {
        val cacheDir = tmp.newFolder("cache-basic")
        val url = "https://music.example.com/lib/library.json"
        var calls = 0

        val res = CatalogRepository.loadCustomCatalog(url, cacheDir, forceNetwork = false) {
            calls++
            sampleCatalogJson()
        }

        assertNotNull(res)
        assertEquals(1, calls)
        assertEquals(2, res!!.tracks.size) // duplicate sha256 removed
        assertFalse(res.fromCache)
        assertTrue(res.isLiveBucket)
        assertEquals("https://music.example.com/audio/t1.flac", res.tracks[0].audioUrl)
        assertEquals("https://music.example.com/hq/t1.opus", res.tracks[0].hqAudioUrl)
        assertEquals("https://music.example.com/word/t1.json", res.tracks[0].wordLyricsUrl)
        // Sibling track inherits album cover
        assertEquals("https://music.example.com/covers/classic.jpg", res.tracks[1].coverUrl)
        assertTrue(CatalogRepository.customCacheFile(cacheDir, url).isFile)
    }

    @Test
    fun customUrlPrefersDiskCacheWhenNotForcingNetwork() {
        val cacheDir = tmp.newFolder("cache-prefer")
        val url = "https://cdn.example.org/library.json"

        CatalogRepository.loadCustomCatalog(url, cacheDir, forceNetwork = true) { sampleCatalogJson("首版曲目") }

        var networkCalls = 0
        val cached = CatalogRepository.loadCustomCatalog(url, cacheDir, forceNetwork = false) {
            networkCalls++
            sampleCatalogJson("远端新曲目")
        }

        assertNotNull(cached)
        assertEquals(0, networkCalls)
        assertTrue(cached!!.fromCache)
        assertEquals("首版曲目", cached.tracks[0].title)
    }

    @Test
    fun customUrlFallsBackToDiskCacheWhenNetworkThrows() {
        val cacheDir = tmp.newFolder("cache-offline")
        val url = "https://cdn.example.org/library.json"

        CatalogRepository.loadCustomCatalog(url, cacheDir, forceNetwork = true) { sampleCatalogJson("离线保留曲目") }

        val fallback = CatalogRepository.loadCustomCatalog(url, cacheDir, forceNetwork = true) {
            throw IOException("Network unreachable")
        }

        assertNotNull(fallback)
        assertTrue(fallback!!.fromCache)
        assertTrue(fallback.isLiveBucket)
        assertEquals("离线保留曲目", fallback.tracks[0].title)
    }

    @Test
    fun customUrlFallsBackToDiskCacheWhenResponseIsMalformedJson() {
        val cacheDir = tmp.newFolder("cache-malformed")
        val url = "https://cdn.example.org/library.json"

        CatalogRepository.loadCustomCatalog(url, cacheDir, forceNetwork = true) { sampleCatalogJson("健康缓存曲目") }

        val fallback = CatalogRepository.loadCustomCatalog(url, cacheDir, forceNetwork = true) {
            "<html>502 Bad Gateway</html>"
        }

        assertNotNull(fallback)
        assertTrue(fallback!!.fromCache)
        assertEquals("健康缓存曲目", fallback.tracks[0].title)
    }

    @Test
    fun customUrlIsolatesCacheFilesPerUrl() {
        val cacheDir = tmp.newFolder("cache-isolate")
        val urlA = "https://bucket-a.example.com/library.json"
        val urlB = "https://bucket-b.example.com/library.json"

        assertNotEquals(
            CatalogRepository.customCacheFile(cacheDir, urlA).name,
            CatalogRepository.customCacheFile(cacheDir, urlB).name
        )

        CatalogRepository.loadCustomCatalog(urlA, cacheDir, forceNetwork = true) { sampleCatalogJson("桶A曲目") }
        CatalogRepository.loadCustomCatalog(urlB, cacheDir, forceNetwork = true) { sampleCatalogJson("桶B曲目") }

        val readA = CatalogRepository.loadCustomCatalog(urlA, cacheDir, forceNetwork = false) { throw IOException() }
        val readB = CatalogRepository.loadCustomCatalog(urlB, cacheDir, forceNetwork = false) { throw IOException() }

        assertEquals("桶A曲目", readA!!.tracks[0].title)
        assertEquals("桶B曲目", readB!!.tracks[0].title)
    }

    @Test
    fun customUrlReturnsNullGracefullyWhenOfflineWithoutCache() {
        val cacheDir = tmp.newFolder("cache-empty")
        val url = "https://offline.example.com/library.json"

        val res = CatalogRepository.loadCustomCatalog(url, cacheDir, forceNetwork = true) {
            throw IllegalStateException("HTTP 503")
        }

        assertNull(res)
    }

    @Test
    fun infersTrueAudioFormatsAndPreservesLowSampleRatesAndBitDepths() {
        val json = """
            {
              "version": 2,
              "tracks": [
                {
                  "id": "w1",
                  "title": "Demo WAV",
                  "artist": "Studio",
                  "bits": 8,
                  "sampleRate": 22050,
                  "url": "/audio/voice.wav"
                },
                {
                  "id": "m1",
                  "title": "Podcast MP3",
                  "artist": "Host",
                  "sampleRate": 32000,
                  "url": "/audio/talk.mp3?token=abc"
                },
                {
                  "id": "o1",
                  "title": "Explicit Opus",
                  "artist": "Artist",
                  "format": "opus",
                  "sampleRate": 48000,
                  "url": "/stream/12345"
                }
              ]
            }
        """.trimIndent()

        val parsed = CatalogRepository.parseCatalogV2(json, "https://cdn.example.com")
        assertEquals(3, parsed.tracks.size)
        assertEquals("WAV", parsed.tracks[0].formatLabel)
        assertEquals(8, parsed.tracks[0].bits)
        assertEquals(22050, parsed.tracks[0].sampleRate)

        assertEquals("MP3", parsed.tracks[1].formatLabel)
        assertEquals(32000, parsed.tracks[1].sampleRate)

        assertEquals("OPUS", parsed.tracks[2].formatLabel)
    }

    @Test
    fun missingSha256GeneratesUniquePerUrlKeysAndFlagsHasContentHashFalse() {
        val json = """
            {
              "version": 2,
              "tracks": [
                { "id": "s1", "title": "Song 1", "artist": "A", "url": "/a.wav" },
                { "id": "s2", "title": "Song 2", "artist": "A", "url": "/b.wav" }
              ]
            }
        """.trimIndent()

        val parsed = CatalogRepository.parseCatalogV2(json, "https://cdn.example.com")
        assertEquals(2, parsed.tracks.size)
        assertFalse(parsed.tracks[0].hasContentHash)
        assertFalse(parsed.tracks[1].hasContentHash)
        assertNotEquals("0".repeat(64), parsed.tracks[0].sha256)
        assertNotEquals(parsed.tracks[0].sha256, parsed.tracks[1].sha256)
    }
}
