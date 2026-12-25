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
import java.security.MessageDigest
import java.time.Instant

data class CatalogResult(
    val tracks: List<Track>,
    val rawFileCount: Int,
    val sourceLabel: String,
    val isLiveBucket: Boolean,
    val fromCache: Boolean = false
)

/**
 * Pure Native Direct Catalog Repository.
 * - Supports custom `library.json` HTTPS URL with per-URL disk caching, stale-while-revalidate,
 *   and resilient offline fallback when the network or origin is unavailable.
 * - In `personal` flavor: signs private S3/B2 `library.json` via CatalogSigner.java.
 * - Falls back safely to built-in Native Studio Demo Pack when no live or cached catalog is available.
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

        // Custom URL mode: per-URL isolated cache + resilient network error & offline fallback
        if (mode == CatalogSourceMode.CUSTOM && customUrl.isNotBlank()) {
            val customResult = loadCustomCatalog(
                url = customUrl,
                cacheDir = context.filesDir,
                forceNetwork = forceNetwork,
                fetcher = ::fetchText
            )
            if (customResult != null) {
                return@withContext customResult
            }
        }

        // Auto mode -> Personal private B2 direct bucket if configured
        val creds = readPrivateCredentials()
        if (creds != null) {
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
                        parseCatalogV2(cacheFile.readText(Charsets.UTF_8), BuildConfig.ORIGIN)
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
                    val parsed = runCatching { parseCatalogV2(liveJson, BuildConfig.ORIGIN) }.getOrNull()
                    if (parsed != null && parsed.tracks.isNotEmpty()) {
                        runCatching { writeTextAtomically(cacheFile, liveJson) }
                        return@withContext parsed.copy(sourceLabel = "B2 私人无损直连", isLiveBucket = true, fromCache = false)
                    }
                }
            }

            if (cacheFile.isFile && cacheFile.length() > 1000) {
                val cached = runCatching { parseCatalogV2(cacheFile.readText(Charsets.UTF_8), BuildConfig.ORIGIN) }.getOrNull()
                if (cached != null && cached.tracks.isNotEmpty()) {
                    return@withContext cached.copy(sourceLabel = "B2 离线索引", isLiveBucket = true, fromCache = true)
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

    companion object {
        internal fun customCacheFile(cacheDir: File, url: String): File {
            val digest = MessageDigest.getInstance("SHA-256")
                .digest(url.trim().toByteArray(Charsets.UTF_8))
                .take(8)
                .joinToString("") { "%02x".format(it) }
            return File(cacheDir, "xipo-catalog-custom-$digest.json")
        }

        private fun writeTextAtomically(target: File, content: String) {
            target.parentFile?.mkdirs()
            val tmp = File(target.parentFile, "${target.name}.tmp")
            tmp.writeText(content, Charsets.UTF_8)
            if (!tmp.renameTo(target)) {
                target.writeText(content, Charsets.UTF_8)
                tmp.delete()
            }
        }

        internal fun loadCustomCatalog(
            url: String,
            cacheDir: File,
            forceNetwork: Boolean,
            fetcher: (String) -> String
        ): CatalogResult? {
            val cleanUrl = url.trim()
            if (cleanUrl.isBlank()) return null

            val origin = extractOrigin(cleanUrl)
            val cache = customCacheFile(cacheDir, cleanUrl)

            fun readCached(label: String): CatalogResult? {
                if (!cache.isFile || cache.length() <= 2L) return null
                val parsed = runCatching {
                    parseCatalogV2(cache.readText(Charsets.UTF_8), origin)
                }.getOrNull()
                return if (parsed != null && parsed.tracks.isNotEmpty()) {
                    parsed.copy(sourceLabel = label, isLiveBucket = true, fromCache = true)
                } else {
                    null
                }
            }

            if (!forceNetwork) {
                readCached("自定义直连桶 (本地缓存)")?.let { return it }
            }

            val liveJson = runCatching { fetcher(cleanUrl) }.getOrNull()
            if (!liveJson.isNullOrBlank()) {
                val parsed = runCatching { parseCatalogV2(liveJson, origin) }.getOrNull()
                if (parsed != null && parsed.tracks.isNotEmpty()) {
                    runCatching { writeTextAtomically(cache, liveJson) }
                    return parsed.copy(sourceLabel = "自定义直连桶", isLiveBucket = true, fromCache = false)
                }
            }

            return readCached("自定义直连桶 (离线索引)")
        }

        internal fun extractOrigin(urlStr: String): String {
            return try {
                val u = URL(urlStr)
                "${u.protocol}://${u.host}${if (u.port > 0) ":${u.port}" else ""}"
            } catch (_: Exception) {
                ""
            }
        }

        internal fun resolveUrl(raw: String?, origin: String): String {
            if (raw.isNullOrBlank()) return ""
            val trimmed = raw.trim()
            if (trimmed.startsWith("http://") || trimmed.startsWith("https://")) return trimmed
            if (origin.isBlank()) return trimmed
            return if (trimmed.startsWith("/")) "$origin$trimmed" else "$origin/$trimmed"
        }

        internal fun sha256Hex(input: String): String =
            MessageDigest.getInstance("SHA-256")
                .digest(input.toByteArray(Charsets.UTF_8))
                .joinToString("") { "%02x".format(it) }

        internal fun inferFormatLabel(explicitFormat: String?, audioUrl: String): String {
            val cleanExplicit = explicitFormat?.trim()?.uppercase().orEmpty()
            if (cleanExplicit.isNotBlank() && cleanExplicit.length <= 12) return cleanExplicit
            val pathPart = audioUrl.substringBefore('?').substringBefore('#')
            val ext = pathPart.substringAfterLast('.', "").lowercase()
            return when (ext) {
                "flac" -> "FLAC"
                "wav" -> "WAV"
                "mp3" -> "MP3"
                "m4a" -> "M4A"
                "aac" -> "AAC"
                "opus" -> "OPUS"
                "ogg", "oga" -> "OGG"
                "alac" -> "ALAC"
                "aiff", "aif" -> "AIFF"
                else -> "AUDIO"
            }
        }

        internal fun parseCatalogV2(rawJson: String, origin: String): CatalogResult {
            val root = JSONObject(rawJson)
            val arr = root.optJSONArray("tracks") ?: return CatalogResult(emptyList(), 0, "", false)
            val rawCount = arr.length()
            val dedup = LinkedHashMap<String, Track>(rawCount)
            val zeroHash = "0".repeat(64)

            for (i in 0 until rawCount) {
                val obj = arr.optJSONObject(i) ?: continue
                val audioUrl = resolveUrl(obj.optString("url", ""), origin)
                if (audioUrl.isBlank()) continue

                val rawSha = obj.optString("sha256", "").trim().lowercase()
                val validContentHash = rawSha.length == 64 && rawSha != zeroHash && rawSha.all { it in '0'..'9' || it in 'a'..'f' }
                val effectiveHash = if (validContentHash) rawSha else sha256Hex("xipo-url:$audioUrl")
                val id = obj.optString("id", "").ifBlank { if (validContentHash) rawSha else effectiveHash.take(16) }
                val key = if (validContentHash) rawSha else id
                if (dedup.containsKey(key)) continue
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

                val parsedBits = obj.optInt("bits", 0).let { if (it > 0) it else 16 }
                val parsedSampleRate = obj.optInt("sampleRate", 0).let { if (it > 0) it else 44100 }
                val explicitFormat = obj.optString("format", "").ifBlank { obj.optString("codec", "") }

                val track = Track(
                    id = id,
                    title = obj.optString("title", "未知曲目").ifBlank { "未知曲目" },
                    artist = obj.optString("artist", "未知歌手").ifBlank { "未知歌手" },
                    album = obj.optString("album", "").ifBlank { "单曲" },
                    durationSec = obj.optDouble("duration", 0.0).coerceAtLeast(0.0),
                    bits = parsedBits,
                    sampleRate = parsedSampleRate,
                    channels = obj.optInt("channels", 2).coerceAtLeast(1),
                    sizeBytes = obj.optLong("size", 0L),
                    sha256 = effectiveHash,
                    audioUrl = audioUrl,
                    hqAudioUrl = hqAudioUrl,
                    coverUrl = coverUrl,
                    lyricsUrl = lrcUrl,
                    wordLyricsUrl = wordLyricsUrl,
                    lyricsSynced = lrcSynced,
                    isDemo = false,
                    formatLabel = inferFormatLabel(explicitFormat, audioUrl),
                    hasContentHash = validContentHash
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
}
