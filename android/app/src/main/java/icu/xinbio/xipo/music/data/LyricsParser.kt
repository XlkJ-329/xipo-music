package icu.xinbio.xipo.music.data

import icu.xinbio.xipo.music.model.LyricLine
import icu.xinbio.xipo.music.model.LyricWord
import icu.xinbio.xipo.music.model.ParsedLyrics
import icu.xinbio.xipo.music.model.Track
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.json.JSONObject
import java.io.File
import java.net.HttpURLConnection
import java.net.URL
import java.util.concurrent.ConcurrentHashMap
import kotlin.math.abs
import kotlin.math.max
import kotlin.math.pow

object LyricsParser {
    private val TIME_TAG = Regex("""\[(\d{1,3}):(\d{2})(?:[.:](\d{1,3}))?]""")
    private val ENHANCED_WORD_TAG = Regex("""<(\d{1,3}):(\d{2})(?:[.:](\d{1,3}))?>""")
    private val YRC_LINE_TAG = Regex("""^\[(\d+),(\d+)](.*)$""")
    private val YRC_WORD_BEFORE = Regex("""\((\d+),(\d+)(?:,\d+)?\)([^(]+)""")
    private val QRC_WORD_AFTER = Regex("""([^()]+)\((\d+),(\d+)(?:,\d+)?\)""")
    private val OFFSET_TAG = Regex("""^\[offset:\s*([+-]?\d+)\s*]$""", RegexOption.IGNORE_CASE)
    private val META_TAG = Regex("""^\[(ti|ar|al|by|au|re|ve|length):""", RegexOption.IGNORE_CASE)

    private val cache = ConcurrentHashMap<String, ParsedLyrics>()

    private fun parseTagSec(minStr: String, secStr: String, fracRaw: String, offsetSec: Double): Double {
        val min = minStr.toDoubleOrNull() ?: 0.0
        val sec = secStr.toDoubleOrNull() ?: 0.0
        val frac = if (fracRaw.isEmpty()) 0.0
        else if (fracRaw.length == 3) (fracRaw.toDoubleOrNull() ?: 0.0) / 1000.0
        else (fracRaw.toDoubleOrNull() ?: 0.0) / 10.0.pow(fracRaw.length.toDouble())
        return max(0.0, min * 60.0 + sec + frac + offsetSec)
    }

    private fun parseEnhancedWords(rawBody: String, lineStart: Double, offsetSec: Double): Pair<String, List<LyricWord>> {
        val matches = ENHANCED_WORD_TAG.findAll(rawBody).toList()
        if (matches.isEmpty()) return rawBody.trim() to emptyList()
        val words = ArrayList<LyricWord>(matches.size)
        val sb = StringBuilder()
        // Any prefix text before the first <mm:ss.xx> tag starts at lineStart
        val prefix = rawBody.substring(0, matches.first().range.first)
        if (prefix.isNotEmpty()) {
            val firstTagT = parseTagSec(matches[0].groupValues[1], matches[0].groupValues[2], matches[0].groupValues[3], offsetSec)
            sb.append(prefix)
            words.add(LyricWord(lineStart, max(lineStart + 0.05, firstTagT), prefix))
        }
        for (i in matches.indices) {
            val m = matches[i]
            val startT = parseTagSec(m.groupValues[1], m.groupValues[2], m.groupValues[3], offsetSec)
            val segStart = m.range.last + 1
            val segEnd = if (i + 1 < matches.size) matches[i + 1].range.first else rawBody.length
            val seg = rawBody.substring(segStart, segEnd)
            val endT = if (i + 1 < matches.size) {
                parseTagSec(matches[i + 1].groupValues[1], matches[i + 1].groupValues[2], matches[i + 1].groupValues[3], offsetSec)
            } else {
                startT + 0.35
            }
            if (seg.isNotEmpty()) {
                sb.append(seg)
                words.add(LyricWord(startT, max(startT + 0.03, endT), seg))
            } else if (i == matches.lastIndex && words.isNotEmpty()) {
                // Trailing closing tag <mm:ss.xx> marks exact end of the previous word!
                val last = words.last()
                words[words.lastIndex] = last.copy(endSec = max(last.startSec + 0.03, startT))
            }
        }
        return sb.toString().trim() to words
    }

    fun parseLrc(raw: String): ParsedLyrics {
        if (raw.isBlank()) return ParsedLyrics()
        var offsetSec = 0.0
        val timed = ArrayList<LyricLine>()
        val plain = ArrayList<LyricLine>()

        for (rawLine in raw.replace("\r\n", "\n").replace('\r', '\n').split('\n')) {
            val trimmed = rawLine.trim()
            if (trimmed.isEmpty()) continue

            val offsetMatch = OFFSET_TAG.find(trimmed)
            if (offsetMatch != null) {
                offsetSec = (offsetMatch.groupValues[1].toDoubleOrNull() ?: 0.0) / 1000.0
                continue
            }
            if (META_TAG.containsMatchIn(trimmed)) continue

            // Format 1: Word-timed YRC / QRC line: [startMs,durMs]...
            val yrcMatch = YRC_LINE_TAG.find(trimmed)
            if (yrcMatch != null) {
                val lineStart = max(0.0, (yrcMatch.groupValues[1].toDoubleOrNull() ?: 0.0) / 1000.0 + offsetSec)
                val lineDur = (yrcMatch.groupValues[2].toDoubleOrNull() ?: 0.0) / 1000.0
                val lineEnd = if (lineDur > 0.0) lineStart + lineDur else null
                val body = yrcMatch.groupValues[3]
                val yrcWords = YRC_WORD_BEFORE.findAll(body).toList()
                val qrcWords = if (yrcWords.isEmpty()) QRC_WORD_AFTER.findAll(body).toList() else emptyList()
                val words = ArrayList<LyricWord>()
                val sb = StringBuilder()
                if (yrcWords.isNotEmpty()) {
                    for (wm in yrcWords) {
                        val wStart = max(0.0, (wm.groupValues[1].toDoubleOrNull() ?: 0.0) / 1000.0 + offsetSec)
                        val wDur = (wm.groupValues[2].toDoubleOrNull() ?: 0.0) / 1000.0
                        val txt = wm.groupValues[3]
                        sb.append(txt)
                        words.add(LyricWord(wStart, max(wStart + 0.02, wStart + wDur), txt))
                    }
                } else if (qrcWords.isNotEmpty()) {
                    for (wm in qrcWords) {
                        val txt = wm.groupValues[1]
                        val wStart = max(0.0, (wm.groupValues[2].toDoubleOrNull() ?: 0.0) / 1000.0 + offsetSec)
                        val wDur = (wm.groupValues[3].toDoubleOrNull() ?: 0.0) / 1000.0
                        sb.append(txt)
                        words.add(LyricWord(wStart, max(wStart + 0.02, wStart + wDur), txt))
                    }
                }
                val cleanText = (if (sb.isNotEmpty()) sb.toString() else body).trim()
                if (cleanText.isNotEmpty()) {
                    timed.add(LyricLine(timeSec = lineStart, text = cleanText, endSec = lineEnd, words = words))
                }
                continue
            }

            // Format 2 & 3: Standard LRC [mm:ss.xx] or Enhanced LRC [mm:ss.xx]<mm:ss.xx>word...
            val times = ArrayList<Double>()
            for (m in TIME_TAG.findAll(trimmed)) {
                times.add(parseTagSec(m.groupValues[1], m.groupValues[2], m.groupValues[3], offsetSec))
            }

            val body = trimmed.replace(TIME_TAG, "")
            if (times.isNotEmpty()) {
                val hasEnhanced = ENHANCED_WORD_TAG.containsMatchIn(body)
                if (hasEnhanced) {
                    for (t in times) {
                        val (clean, words) = parseEnhancedWords(body, t, offsetSec)
                        if (clean.isEmpty()) continue
                        val endT = words.lastOrNull()?.endSec
                        timed.add(LyricLine(timeSec = t, text = clean, endSec = endT, words = words))
                    }
                } else {
                    val text = body.trim()
                    if (text.isEmpty()) continue
                    for (t in times) timed.add(LyricLine(timeSec = t, text = text))
                }
            } else {
                val text = body.trim()
                if (text.isNotEmpty()) plain.add(LyricLine(-1.0, text))
            }
        }

        if (timed.isEmpty()) return ParsedLyrics(synced = false, lines = plain)
        timed.sortBy { it.timeSec }

        // Merge bilingual lines sharing timestamp within 60ms
        val merged = ArrayList<LyricLine>(timed.size)
        for (line in timed) {
            val prev = merged.lastOrNull()
            if (prev != null && abs(prev.timeSec - line.timeSec) <= 0.06 && prev.subText == null && prev.text != line.text) {
                merged[merged.lastIndex] = prev.copy(subText = line.text)
            } else {
                merged.add(line)
            }
        }
        return ParsedLyrics(synced = true, lines = merged)
    }

    /**
     * Parses structured word-by-word lyric JSON (`schemaVersion = 1`):
     * `{ meta?: { offset? }, lines: [{ start, end, text, translation?, words: [{ start, end, text }] }] }`.
     * Preserves exact millisecond native timestamps (including zero-duration punctuation tokens)
     * and optional bilingual translations.
     */
    fun parseWordJson(raw: String): ParsedLyrics {
        if (raw.isBlank()) return ParsedLyrics()
        return runCatching {
            val root = JSONObject(raw)
            val meta = root.optJSONObject("meta")
            val offsetMs = meta?.opt("offset")?.toString()?.trim()?.toDoubleOrNull() ?: 0.0
            val offsetSec = offsetMs / 1000.0
            val arr = root.optJSONArray("lines") ?: return ParsedLyrics()
            val out = ArrayList<LyricLine>(arr.length())
            for (i in 0 until arr.length()) {
                val obj = arr.optJSONObject(i) ?: continue
                val startMs = obj.optDouble("start", Double.NaN)
                if (startMs.isNaN() || startMs < 0.0) continue
                val lineStart = max(0.0, startMs / 1000.0 + offsetSec)
                val endMs = obj.optDouble("end", Double.NaN)
                val lineEnd = if (!endMs.isNaN() && endMs >= startMs) max(lineStart, endMs / 1000.0 + offsetSec) else null

                val wordsArr = obj.optJSONArray("words")
                val words = ArrayList<LyricWord>(wordsArr?.length() ?: 0)
                val joined = StringBuilder()
                if (wordsArr != null) {
                    for (j in 0 until wordsArr.length()) {
                        val wObj = wordsArr.optJSONObject(j) ?: continue
                        val wText = wObj.optString("text", "")
                        if (wText.isEmpty()) continue
                        val wStartMs = wObj.optDouble("start", startMs)
                        val wEndMs = wObj.optDouble("end", wStartMs)
                        val wStart = max(0.0, wStartMs / 1000.0 + offsetSec)
                        val wEnd = max(wStart, wEndMs / 1000.0 + offsetSec)
                        joined.append(wText)
                        words.add(LyricWord(wStart, wEnd, wText))
                    }
                }
                val rawText = obj.optString("text", "").ifEmpty { joined.toString() }.trim()
                if (rawText.isEmpty()) continue
                val trans = obj.optString("translation", "").trim().ifBlank { null }
                val effectiveEnd = lineEnd ?: words.lastOrNull()?.endSec
                out.add(
                    LyricLine(
                        timeSec = lineStart,
                        text = rawText,
                        subText = trans,
                        endSec = effectiveEnd,
                        words = words
                    )
                )
            }
            if (out.isEmpty()) return ParsedLyrics()
            out.sortBy { it.timeSec }
            ParsedLyrics(synced = true, lines = out)
        }.getOrElse { ParsedLyrics() }
    }

    fun parseAuto(raw: String): ParsedLyrics {
        val trimmed = raw.trimStart()
        if (trimmed.startsWith("{")) {
            val wordParsed = parseWordJson(raw)
            if (wordParsed.lines.isNotEmpty()) return wordParsed
        }
        return parseLrc(raw)
    }

    fun findActiveIndex(lines: List<LyricLine>, timeSec: Double): Int {
        if (lines.isEmpty()) return -1
        var lo = 0
        var hi = lines.lastIndex
        var ans = -1
        while (lo <= hi) {
            val mid = (lo + hi) ushr 1
            if (lines[mid].timeSec <= timeSec + 0.04) {
                ans = mid
                lo = mid + 1
            } else {
                hi = mid - 1
            }
        }
        return ans
    }

    private fun fetchUrlText(urlStr: String): String? {
        if (urlStr.isBlank()) return null
        return try {
            val conn = (URL(urlStr).openConnection() as HttpURLConnection).apply {
                connectTimeout = 8000
                readTimeout = 8000
                instanceFollowRedirects = true
            }
            try {
                if (conn.responseCode in 200..299) {
                    conn.inputStream.bufferedReader(Charsets.UTF_8).use { it.readText() }
                } else null
            } finally {
                conn.disconnect()
            }
        } catch (_: Exception) {
            null
        }
    }

    suspend fun loadForTrack(
        track: Track?,
        localFile: File? = null,
        localWordFile: File? = null,
        onFetchedRaw: ((String) -> Unit)? = null,
        onFetchedWordRaw: ((String) -> Unit)? = null
    ): ParsedLyrics {
        if (track == null) return ParsedLyrics()
        val cacheKey = "${track.id}|${track.wordLyricsUrl}"
        cache[cacheKey]?.let { return it }

        if (track.demoLrc.isNotBlank()) {
            val parsed = parseAuto(track.demoLrc)
            cache[cacheKey] = parsed
            return parsed
        }

        // Priority 1: Native word-by-word lyric JSON (offline cache first, then direct bucket fetch)
        if (track.wordLyricsUrl.isNotBlank() || (localWordFile != null && localWordFile.isFile && localWordFile.length() > 0)) {
            if (localWordFile != null && localWordFile.isFile && localWordFile.length() > 0) {
                val localWord = withContext(Dispatchers.IO) {
                    runCatching { parseWordJson(localWordFile.readText(Charsets.UTF_8)) }.getOrNull()
                }
                if (localWord != null && localWord.lines.isNotEmpty()) {
                    if (cache.size > 80) cache.clear()
                    cache[cacheKey] = localWord
                    return localWord
                }
            }
            if (track.wordLyricsUrl.isNotBlank()) {
                val wordParsed = withContext(Dispatchers.IO) {
                    val raw = fetchUrlText(track.wordLyricsUrl) ?: return@withContext null
                    val parsed = parseWordJson(raw)
                    if (parsed.lines.isNotEmpty()) {
                        onFetchedWordRaw?.invoke(raw)
                        parsed
                    } else null
                }
                if (wordParsed != null) {
                    if (cache.size > 80) cache.clear()
                    cache[cacheKey] = wordParsed
                    return wordParsed
                }
            }
        }

        // Priority 2: Fallback to cached or remote LRC
        if (localFile != null && localFile.isFile && localFile.length() > 0) {
            val localParsed = withContext(Dispatchers.IO) {
                runCatching { parseAuto(localFile.readText(Charsets.UTF_8)) }.getOrNull()
            }
            if (localParsed != null && localParsed.lines.isNotEmpty()) {
                if (cache.size > 80) cache.clear()
                cache[cacheKey] = localParsed
                return localParsed
            }
        }
        if (track.lyricsUrl.isBlank()) return ParsedLyrics()

        return withContext(Dispatchers.IO) {
            val text = fetchUrlText(track.lyricsUrl) ?: return@withContext ParsedLyrics()
            onFetchedRaw?.invoke(text)
            val parsed = parseAuto(text)
            if (cache.size > 80) cache.clear()
            cache[cacheKey] = parsed
            parsed
        }
    }
}
