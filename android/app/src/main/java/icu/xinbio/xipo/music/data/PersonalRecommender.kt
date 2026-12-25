package icu.xinbio.xipo.music.data

import icu.xinbio.xipo.music.model.HistoryEntry
import icu.xinbio.xipo.music.model.Playlist
import icu.xinbio.xipo.music.model.Track
import kotlin.math.max
import kotlin.random.Random

enum class MusicCategory(val id: String, val label: String) {
    MANDARIN("mandarin", "国语"),
    CANTONESE("cantonese", "粤语"),
    ENGLISH("english", "英语"),
    JPKR("jpkr", "日韩"),
    INSTRUMENTAL("instrumental", "纯音乐");

    companion object {
        fun fromId(id: String): MusicCategory? = entries.firstOrNull { it.id == id }
    }
}

data class TasteMixWeights(
    val mandarin: Float = 0.45f,
    val cantonese: Float = 0.15f,
    val english: Float = 0.25f,
    val jpkr: Float = 0.08f,
    val instrumental: Float = 0.07f
) {
    fun weightOf(cat: MusicCategory): Float = when (cat) {
        MusicCategory.MANDARIN -> mandarin
        MusicCategory.CANTONESE -> cantonese
        MusicCategory.ENGLISH -> english
        MusicCategory.JPKR -> jpkr
        MusicCategory.INSTRUMENTAL -> instrumental
    }.coerceIn(0f, 1f)

    fun withWeight(cat: MusicCategory, value: Float): TasteMixWeights {
        val v = value.coerceIn(0f, 1f)
        return when (cat) {
            MusicCategory.MANDARIN -> copy(mandarin = v)
            MusicCategory.CANTONESE -> copy(cantonese = v)
            MusicCategory.ENGLISH -> copy(english = v)
            MusicCategory.JPKR -> copy(jpkr = v)
            MusicCategory.INSTRUMENTAL -> copy(instrumental = v)
        }
    }

    fun normalizedPercent(cat: MusicCategory): Int {
        val sum = mandarin + cantonese + english + jpkr + instrumental
        if (sum <= 0.001f) return 20
        return ((weightOf(cat) / sum) * 100f).toInt()
    }
}

/**
 * Adaptive habit-weighted recommendation engine with infinite continuation.
 * - Learns artist/album/category affinity from user's favorites, play history, and playlists.
 * - Respects user-adjusted category ratios (国语 / 粤语 / 英语 / 日韩 / 纯音乐).
 * - Generates non-repeating paginated batches for infinite scroll & auto-extending playback queues.
 */
object PersonalRecommender {

    private val CANTONESE_ARTISTS = setOf(
        "陈奕迅", "张国荣", "陈慧娴", "陈百强", "beyond", "容祖儿", "杨千嬅", "林子祥",
        "谭咏麟", "张学友", "李克勤", "陈小春", "古巨基", "谢安琪", "卫兰", "周柏豪",
        "陈柏宇", "张敬轩", "侧田", "林峰", "郑秀文", "许冠杰", "梅艳芳", "卢冠廷",
        "郑中基", "林忆莲", "关淑怡", "草蜢", "达明一派", "叶倩文", "黎明", "刘德华",
        "郭富城", "邓紫棋", "莫文蔚", "twins", "dear jane", "rubberband", "mirror"
    )

    private val INSTRUMENTAL_KEYWORDS = listOf(
        "纯音乐", "钢琴", "轻音乐", "伴奏", "器乐", "交响", "弦乐", "吉他曲", "古筝", "笛子",
        "instrumental", "piano", "orchestra", "symphony", "ambient", "ost", "bgm",
        "lofi", "lo-fi", "interlude", "overture", "nocturne", "sonata", "etude", "prelude",
        "waltz", "concerto", "acoustic guitar", "soundtrack"
    )

    private val categoryCache = HashMap<String, MusicCategory>()

    fun classify(track: Track): MusicCategory {
        categoryCache[track.id]?.let { return it }
        val text = "${track.title} ${track.album}".lowercase()
        val artistLow = track.artist.lowercase()

        val cat = when {
            INSTRUMENTAL_KEYWORDS.any { text.contains(it) } ||
                (!track.lyricsSynced && track.lyricsUrl.isBlank() && track.durationSec > 45.0 &&
                    (text.contains("theme") || text.contains("suite") || text.contains("demo"))) ->
                MusicCategory.INSTRUMENTAL

            containsJpKr(track.title) || containsJpKr(track.artist) ->
                MusicCategory.JPKR

            text.contains("粤语") || text.contains("粤") ||
                CANTONESE_ARTISTS.any { artistLow.contains(it) } ->
                MusicCategory.CANTONESE

            containsCjk(track.title) || containsCjk(track.artist) ->
                MusicCategory.MANDARIN

            else -> MusicCategory.ENGLISH
        }
        categoryCache[track.id] = cat
        return cat
    }

    private fun containsCjk(s: String): Boolean {
        for (ch in s) {
            if (ch in '\u4E00'..'\u9FFF') return true
        }
        return false
    }

    private fun containsJpKr(s: String): Boolean {
        for (ch in s) {
            if (ch in '\u3040'..'\u30FF' || ch in '\uAC00'..'\uD7AF') return true
        }
        return false
    }

    /**
     * Infers a personalized TasteMixWeights baseline directly from the user's real listening history & likes.
     */
    fun inferAutoMix(
        tracks: List<Track>,
        favorites: Set<String>,
        history: List<HistoryEntry>,
        playlists: List<Playlist>
    ): TasteMixWeights {
        if (tracks.isEmpty()) return TasteMixWeights()
        val map = tracks.associateBy { it.id }
        val counts = HashMap<MusicCategory, Float>()
        MusicCategory.entries.forEach { counts[it] = 0.25f } // gentle smoothing prior

        favorites.forEach { id ->
            map[id]?.let { t -> counts[classify(t)] = (counts[classify(t)] ?: 0f) + 3.0f }
        }
        history.take(60).forEachIndexed { idx, h ->
            val recency = 1.6f - (idx / 60f) * 0.9f
            map[h.trackId]?.let { t -> counts[classify(t)] = (counts[classify(t)] ?: 0f) + recency }
        }
        playlists.forEach { pl ->
            pl.trackIds.forEach { id ->
                map[id]?.let { t -> counts[classify(t)] = (counts[classify(t)] ?: 0f) + 1.5f }
            }
        }
        val total = counts.values.sum().coerceAtLeast(1f)
        return TasteMixWeights(
            mandarin = ((counts[MusicCategory.MANDARIN] ?: 0f) / total).coerceIn(0.05f, 0.95f),
            cantonese = ((counts[MusicCategory.CANTONESE] ?: 0f) / total).coerceIn(0.03f, 0.95f),
            english = ((counts[MusicCategory.ENGLISH] ?: 0f) / total).coerceIn(0.05f, 0.95f),
            jpkr = ((counts[MusicCategory.JPKR] ?: 0f) / total).coerceIn(0.02f, 0.95f),
            instrumental = ((counts[MusicCategory.INSTRUMENTAL] ?: 0f) / total).coerceIn(0.02f, 0.95f)
        )
    }

    /**
     * Generates the next batch of personalized tracks matching user habits + category mix ratios,
     * excluding already-shown IDs so infinite scroll and live playback queues seamlessly continue.
     */
    fun nextBatch(
        catalog: List<Track>,
        favorites: Set<String>,
        history: List<HistoryEntry>,
        playlists: List<Playlist>,
        mix: TasteMixWeights,
        excludeIds: Set<String>,
        batchSize: Int = 25
    ): List<Track> {
        if (catalog.isEmpty()) return emptyList()
        val map = catalog.associateBy { it.id }

        // 1. Build artist & album habit affinity scores
        val artistScore = HashMap<String, Float>()
        val albumScore = HashMap<String, Float>()
        fun addAffinity(t: Track, w: Float) {
            t.artist.split("/", "、", "&").forEach { raw ->
                val a = raw.trim().lowercase()
                if (a.isNotEmpty()) artistScore[a] = (artistScore[a] ?: 0f) + w
            }
            val alb = t.album.trim().lowercase()
            if (alb.isNotEmpty()) albumScore[alb] = (albumScore[alb] ?: 0f) + w * 0.6f
        }
        favorites.forEach { id -> map[id]?.let { addAffinity(it, 3.2f) } }
        history.take(50).forEachIndexed { idx, h ->
            val decay = 2.0f - (idx / 50f) * 1.2f
            map[h.trackId]?.let { addAffinity(it, decay) }
        }
        playlists.forEach { pl ->
            pl.trackIds.forEach { id -> map[id]?.let { addAffinity(it, 1.8f) } }
        }
        val recentSet = history.take(15).map { it.trackId }.toHashSet()

        // 2. Partition eligible tracks by category and rank each bucket by habit + discovery jitter
        val pool = catalog.filter { it.id !in excludeIds }.ifEmpty { catalog }
        val rng = Random(System.nanoTime())
        val byCat = HashMap<MusicCategory, MutableList<Pair<Track, Float>>>()
        MusicCategory.entries.forEach { byCat[it] = ArrayList() }

        for (t in pool) {
            val cat = classify(t)
            var aff = 0f
            t.artist.split("/", "、", "&").forEach { raw ->
                aff = max(aff, artistScore[raw.trim().lowercase()] ?: 0f)
            }
            aff += albumScore[t.album.trim().lowercase()] ?: 0f
            val favBonus = if (favorites.contains(t.id)) 1.15f else 0f
            val recentPenalty = if (recentSet.contains(t.id)) -2.2f else 0f
            // Blend habit familiarity with fresh discovery so recommendations stay exciting
            val score = (aff.coerceAtMost(8f) * 0.42f) + favBonus + recentPenalty + rng.nextFloat() * 3.4f
            byCat[cat]!!.add(t to score)
        }
        byCat.values.forEach { list -> list.sortByDescending { it.second } }

        // 3. Allocate slots strictly proportional to user's category mix weights
        val activeCats = MusicCategory.entries.filter { byCat[it]!!.isNotEmpty() }
        if (activeCats.isEmpty()) return emptyList()
        val weightSum = activeCats.sumOf { mix.weightOf(it).toDouble() }.toFloat()

        val result = ArrayList<Track>(batchSize)
        val cursors = HashMap<MusicCategory, Int>()
        activeCats.forEach { cursors[it] = 0 }

        // Weighted round-robin / quota draw so categories interleave naturally like QQ Music!
        val quotas = HashMap<MusicCategory, Double>()
        activeCats.forEach { cat ->
            val share = if (weightSum > 0.001f) mix.weightOf(cat) / weightSum else (1f / activeCats.size)
            quotas[cat] = (share * batchSize).toDouble()
        }

        val pickedIds = HashSet<String>()
        // Pick from categories proportionally with smooth interleaving
        val bucketsToPick = ArrayList<MusicCategory>(batchSize)
        for (cat in activeCats) {
            val n = quotas[cat]!!.toInt()
            repeat(n) { bucketsToPick.add(cat) }
        }
        // Fill remainder by largest fractional part
        val sortedByFrac = activeCats.sortedByDescending { (quotas[it]!! - quotas[it]!!.toInt()) }
        var remIdx = 0
        while (bucketsToPick.size < batchSize && sortedByFrac.isNotEmpty()) {
            bucketsToPick.add(sortedByFrac[remIdx % sortedByFrac.size])
            remIdx++
        }
        bucketsToPick.shuffle(rng)

        for (cat in bucketsToPick) {
            val list = byCat[cat]!!
            var cur = cursors[cat] ?: 0
            while (cur < list.size && list[cur].first.id in pickedIds) cur++
            if (cur < list.size) {
                val track = list[cur].first
                pickedIds.add(track.id)
                result.add(track)
                cursors[cat] = cur + 1
            }
        }

        // Backfill if any category ran dry
        if (result.size < batchSize) {
            val leftovers = activeCats.flatMap { cat ->
                val list = byCat[cat]!!
                val cur = cursors[cat] ?: 0
                if (cur < list.size) list.subList(cur, list.size) else emptyList()
            }.sortedByDescending { it.second }
            for ((t, _) in leftovers) {
                if (result.size >= batchSize) break
                if (pickedIds.add(t.id)) result.add(t)
            }
        }
        return result
    }

    fun topArtist(tracks: List<Track>, favorites: Set<String>, history: List<HistoryEntry>): String? {
        val map = tracks.associateBy { it.id }
        val counts = HashMap<String, Int>()
        history.take(60).forEach { h ->
            val a = map[h.trackId]?.artist?.substringBefore("/")?.trim()
            if (!a.isNullOrBlank()) counts[a] = (counts[a] ?: 0) + 2
        }
        favorites.forEach { id ->
            val a = map[id]?.artist?.substringBefore("/")?.trim()
            if (!a.isNullOrBlank()) counts[a] = (counts[a] ?: 0) + 3
        }
        return counts.maxByOrNull { it.value }?.key
    }
}
