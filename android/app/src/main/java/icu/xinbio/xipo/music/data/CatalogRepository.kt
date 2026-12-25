package icu.xinbio.xipo.music.data

import android.content.Context
import icu.xinbio.xipo.music.BuildConfig
import icu.xinbio.xipo.music.CatalogSigner
import icu.xinbio.xipo.music.model.CatalogSourceMode
import icu.xinbio.xipo.music.model.Track
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.json.JSONObject
import java.io.BufferedReader
import java.io.File
import java.io.InputStreamReader
import java.net.HttpURLConnection
import java.net.URL
import java.time.Instant

data class CatalogResult(
    val tracks: List<Track>,
    val rawFileCount: Int,
    val sourceLabel: String,
    val isLiveBucket: Boolean,
    val fromCache: Boolean = false
)

/**
 * Pure Native B2 Direct Catalog Repository.
 * - In `personal` flavor: signs `library.json` straight via GPT's CatalogSigner.java (1 bucket + 1 App, zero relay!)
 * - Caches the raw catalog JSON on local disk for instant <150ms cold launches across 3,535+ tracks
 * - Supports custom `library.json` URL and built-in Native Demo Studio Pack in `oss` flavor
 */
class CatalogRepository(private val context: Context) {

    private val cacheFile = File(context.filesDir, "xipo-catalog-v2.json")

    fun hasPrivateBucket(): Boolean {
        if (BuildConfig.FLAVOR != "personal") return false
        return readPrivateCredentials() != null
    }

    private fun readPrivateCredentials(): Pair<String, String>? {
        if (BuildConfig.FLAVOR != "personal") return null
        if (BuildConfig.ORIGIN.isBlank() || BuildConfig.REGION.isBlank() || BuildConfig.CATALOG.isBlank()) return null
        return try {
            context.assets.open("xipo-b2-read").use { stream ->
                BufferedReader(InputStreamReader(stream, Charsets.UTF_8)).use { br ->
                    val id = br.readLine()?.trim()
                    val key = br.readLine()?.trim()
                    if (id.isNullOrEmpty() || key.isNullOrEmpty() || br.readLine() != null) null
                    else id to key
                }
            }
        } catch (_: Exception) {
            null
        }
    }

    suspend fun loadCatalog(
        mode: CatalogSourceMode,
        customUrl: String,
        forceNetwork: Boolean = false
    ): CatalogResult = withContext(Dispatchers.IO) {
        if (mode == CatalogSourceMode.DEMO) {
            val demo = DemoStudioPack.buildDemoTracks(context)
            return@withContext CatalogResult(demo, demo.size, "内置原生演播室 Demo", false)
        }

        // Custom URL mode
        if (mode == CatalogSourceMode.CUSTOM && customUrl.isNotBlank()) {
            val rawJson = fetchText(customUrl.trim())
            val parsed = parseCatalogV2(rawJson, extractOrigin(customUrl.trim()))
            if (parsed.tracks.isNotEmpty()) {
                cacheFile.writeText(rawJson)
                return@withContext parsed.copy(sourceLabel = "自定义直连桶", isLiveBucket = true)
            }
        }

        // Auto mode -> Personal private B2 direct bucket if configured
        val creds = readPrivateCredentials()
        if (creds != null) {
            // If disk cache exists and not forcing refresh, return cached immediately when offline
            val signedUrl = try {
                CatalogSigner.sign(
                    BuildConfig.ORIGIN,
                    BuildConfig.REGION,
                    BuildConfig.CATALOG,
                    creds.first,
                    creds.second,
                    Instant.now()
                )
            } catch (_: Exception) {
                null
            }

            if (signedUrl != null) {
                if (!forceNetwork && cacheFile.isFile && cacheFile.length() > 1000) {
                    val cached = runCatching {
                        parseCatalogV2(cacheFile.readText(), BuildConfig.ORIGIN)
                    }.getOrNull()
                    if (cached != null && cached.tracks.isNotEmpty()) {
                        return@withContext cached.copy(
                            sourceLabel = "B2 私人无损直连 (本地缓存)",
                            isLiveBucket = true,
                            fromCache = true
                        )
                    }
                }
                val liveJson = runCatching { fetchText(signedUrl) }.getOrNull()
                if (!liveJson.isNullOrBlank()) {
                    val parsed = parseCatalogV2(liveJson, BuildConfig.ORIGIN)
                    if (parsed.tracks.isNotEmpty()) {
                        runCatching { cacheFile.writeText(liveJson) }
                        return@withContext parsed.copy(sourceLabel = "B2 私人无损直连", isLiveBucket = true)
                    }
                }
            }

            if (cacheFile.isFile && cacheFile.length() > 1000) {
                val cached = runCatching { parseCatalogV2(cacheFile.readText(), BuildConfig.ORIGIN) }.getOrNull()
                if (cached != null && cached.tracks.isNotEmpty()) {
                    return@withContext cached.copy(sourceLabel = "B2 离线索引", isLiveBucket = true)
                }
            }
        }

        // Fallback: Native Studio Demo Pack
        val demo = DemoStudioPack.buildDemoTracks(context)
        CatalogResult(demo, demo.size, "内置原生演播室 Demo", false)
    }

    private fun fetchText(urlStr: String): String {
        val conn = (URL(urlStr).openConnection() as HttpURLConnection).apply {
            connectTimeout = 15000
            readTimeout = 30000
            instanceFollowRedirects = true
            setRequestProperty("Accept", "application/json")
        }
        try {
            val code = conn.responseCode
            if (code !in 200..299) throw IllegalStateException("HTTP $code")
            return conn.inputStream.bufferedReader(Charsets.UTF_8).use { it.readText() }
        } finally {
            conn.disconnect()
        }
    }

    private fun extractOrigin(urlStr: String): String {
        return try {
            val u = URL(urlStr)
            "${u.protocol}://${u.host}${if (u.port > 0) ":${u.port}" else ""}"
        } catch (_: Exception) {
            ""
        }
    }

    private fun resolveUrl(raw: String?, origin: String): String {
        if (raw.isNullOrBlank()) return ""
        val trimmed = raw.trim()
        if (trimmed.startsWith("http://") || trimmed.startsWith("https://")) return trimmed
        if (origin.isBlank()) return trimmed
        return if (trimmed.startsWith("/")) "$origin$trimmed" else "$origin/$trimmed"
    }

    private fun parseCatalogV2(rawJson: String, origin: String): CatalogResult {
        val root = JSONObject(rawJson)
        val arr = root.optJSONArray("tracks") ?: return CatalogResult(emptyList(), 0, "", false)
        val rawCount = arr.length()
        val dedup = LinkedHashMap<String, Track>(rawCount)

        for (i in 0 until rawCount) {
            val obj = arr.optJSONObject(i) ?: continue
            val sha = obj.optString("sha256", "").lowercase()
            val id = obj.optString("id", "").ifBlank { sha.ifBlank { "track-$i" } }
            val key = sha.ifBlank { id }
            if (dedup.containsKey(key)) continue

            val audioUrl = resolveUrl(obj.optString("url", ""), origin)
            if (audioUrl.isBlank()) continue
            val hqObj = obj.optJSONObject("hq")
            val rawHq = hqObj?.optString("url", "")?.ifBlank { hqObj.optString("key", "") }
                ?: obj.optString("hqUrl", "")
            val hqAudioUrl = resolveUrl(rawHq, origin)

            val coverObj = obj.optJSONObject("cover")
            val rawCover = coverObj?.optString("url", "")
                ?.ifBlank { obj.optString("coverUrl", "") }
                ?: obj.optString("cover", "").takeIf { it.startsWith("http") || it.startsWith("/") }.orEmpty()
            val coverUrl = resolveUrl(rawCover, origin)
            val lrcObj = obj.optJSONObject("lyrics")
            val lrcUrl = resolveUrl(lrcObj?.optString("url", ""), origin)
            val wordObj = lrcObj?.optJSONObject("word")
            val rawWordUrl = wordObj?.optString("url", "")
                ?.ifBlank { wordObj.optString("key", "") }
                .orEmpty()
            val wordLyricsUrl = resolveUrl(rawWordUrl, origin)
            val lrcSynced = (lrcObj?.optBoolean("synced", false) ?: false) || wordLyricsUrl.isNotBlank()

            val track = Track(
                id = id,
                title = obj.optString("title", "未知曲目").ifBlank { "未知曲目" },
                artist = obj.optString("artist", "未知歌手").ifBlank { "未知歌手" },
                album = obj.optString("album", "").ifBlank { "单曲" },
                durationSec = obj.optDouble("duration", 0.0).coerceAtLeast(0.0),
                bits = obj.optInt("bits", 16).coerceAtLeast(16),
                sampleRate = obj.optInt("sampleRate", 44100).coerceAtLeast(44100),
                channels = obj.optInt("channels", 2).coerceAtLeast(1),
                sizeBytes = obj.optLong("size", 0L),
                sha256 = sha.ifBlank { "0".repeat(64) },
                audioUrl = audioUrl,
                hqAudioUrl = hqAudioUrl,
                coverUrl = coverUrl,
                lyricsUrl = lrcUrl,
                wordLyricsUrl = wordLyricsUrl,
                lyricsSynced = lrcSynced,
                isDemo = false,
                formatLabel = "FLAC"
            )
            dedup[key] = track
        }

        // Backfill missing track covers from sibling tracks in the same album
        val list = dedup.values.toList()
        val albumCoverMap = HashMap<String, String>()
        for (t in list) {
            val albKey = t.album.trim().lowercase()
            if (albKey.isNotBlank() && albKey != "单曲" && t.coverUrl.isNotBlank() && !albumCoverMap.containsKey(albKey)) {
                albumCoverMap[albKey] = t.coverUrl
            }
        }
        val enriched = list.map { t ->
            if (t.coverUrl.isBlank()) {
                val fallback = albumCoverMap[t.album.trim().lowercase()]
                if (!fallback.isNullOrBlank()) t.copy(coverUrl = fallback) else t
            } else t
        }
        return CatalogResult(enriched, rawCount, "", true)
    }
}
