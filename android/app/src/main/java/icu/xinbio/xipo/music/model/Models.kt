package icu.xinbio.xipo.music.model

enum class StageMode(val id: String, val title: String, val subtitle: String) {
    TOPOGRAPHY("topography", "音域回响", "声浪地形 · 冲击波"),
    STARFIELD("starfield", "星河", "极光流带 · 星尘"),
    PARTICLES("particles", "封面粒子", "丝绸封面 · 涟漪"),
    PANORAMA("panorama", "全景沉浸", "流体声环 · 漫彩光影");

    companion object {
        fun fromId(id: String?): StageMode = when (id) {
            "shanhai", "aurora", "vinyl", "planet", "tunnel" -> PANORAMA
            else -> entries.firstOrNull { it.id == id } ?: TOPOGRAPHY
        }
    }
}

enum class LyricsPreset(val id: String, val title: String, val subtitle: String) {
    CINEMA("cinema", "逐字染色", "精准踩点 · 主题染色"),
    MINIMAL("minimal", "流光渐染", "暖黄微光 · 丝滑推进"),
    POETIC("poetic", "水墨轻晕", "中心向外 · 柔墨显影"),
    VINTAGE("vintage", "影院聚光", "舞台追光 · 双色鎏金");

    companion object {
        fun fromId(id: String?): LyricsPreset = entries.firstOrNull { it.id == id } ?: CINEMA
    }
}

enum class LyricsDisplayMode(val id: String, val label: String) {
    SINGLE("single", "单行"),
    DUAL("dual", "双行"),
    TRIPLE("triple", "三行"),
    IMMERSIVE("immersive", "沉浸");

    companion object {
        // Minimum 2 lines across all templates (upgrade legacy "single" to DUAL)
        fun fromId(id: String?): LyricsDisplayMode = when (id) {
            "single" -> DUAL
            else -> entries.firstOrNull { it.id == id } ?: IMMERSIVE
        }
    }
}

enum class LyricsFontId(val id: String, val label: String) {
    SANS("sans", "默认"),
    HEI("hei", "粗黑"),
    LIGHT("light", "细黑"),
    CONDENSED("condensed", "窄黑"),
    SONG("song", "宋体"),
    BOLD_SONG("bold_song", "粗宋"),
    ITALIC_SERIF("italic_serif", "斜体宋"),
    KAI("kai", "手写楷"),
    CASUAL("casual", "圆体"),
    MONO("mono", "等宽");

    companion object {
        fun fromId(id: String?): LyricsFontId = entries.firstOrNull { it.id == id } ?: SANS
    }
}

data class LyricsTemplateConfig(
    val displayMode: LyricsDisplayMode = LyricsDisplayMode.IMMERSIVE,
    val font: LyricsFontId = LyricsFontId.SANS,
    val scale: Float = 1.15f,
    val letterSpacing: Float = 0.030f,
    val lineHeight: Float = 1.30f,
    val opacity: Float = 1.0f
)

fun defaultLyricsTemplates(): Map<LyricsPreset, LyricsTemplateConfig> = mapOf(
    LyricsPreset.CINEMA to LyricsTemplateConfig(LyricsDisplayMode.IMMERSIVE, LyricsFontId.SANS, 1.15f, 0.030f, 1.30f, 1.0f),
    LyricsPreset.MINIMAL to LyricsTemplateConfig(LyricsDisplayMode.DUAL, LyricsFontId.HEI, 1.20f, 0.030f, 1.26f, 1.0f),
    LyricsPreset.POETIC to LyricsTemplateConfig(LyricsDisplayMode.TRIPLE, LyricsFontId.KAI, 1.15f, 0.045f, 1.34f, 1.0f),
    LyricsPreset.VINTAGE to LyricsTemplateConfig(LyricsDisplayMode.TRIPLE, LyricsFontId.SONG, 1.15f, 0.030f, 1.30f, 1.0f)
)

enum class AudioQualityTier(val id: String, val shortLabel: String, val title: String, val subtitle: String) {
    LOSSLESS("lossless", "无损 SQ", "SQ 无损品质", "原声母带 · FLAC"),
    HIGH("high", "高品质 HQ", "HQ 高品质", "高码率 · 省流直连");

    companion object {
        fun fromId(id: String?): AudioQualityTier = when (id) {
            "standard" -> HIGH
            else -> entries.firstOrNull { it.id == id } ?: LOSSLESS
        }
    }
}

enum class AudioEnhanceMode(val id: String, val shortLabel: String, val title: String, val subtitle: String) {
    PURE("pure", "原声无损", "原声无损", "纯净直通 · 零染色"),
    MASTER("master", "臻品母带", "臻品母带", "低频凝聚 · 空气感动态"),
    SPATIAL("spatial", "全景立体", "全景立体声", "分频展宽 · 空间纵深");

    companion object {
        fun fromId(id: String?): AudioEnhanceMode = entries.firstOrNull { it.id == id } ?: PURE
    }
}

enum class RepeatMode(val id: String, val label: String) {
    SEQUENCE("sequence", "列表循环"),
    SHUFFLE("shuffle", "随机播放"),
    ONE("one", "单曲循环");

    companion object {
        fun fromId(id: String?): RepeatMode = entries.firstOrNull { it.id == id } ?: SEQUENCE
    }
}

enum class CatalogSourceMode(val id: String, val label: String) {
    AUTO("auto", "自动"),
    CUSTOM("custom", "自定义桶"),
    DEMO("demo", "Demo");

    companion object {
        fun fromId(id: String?): CatalogSourceMode = entries.firstOrNull { it.id == id } ?: AUTO
    }
}

enum class RenderQuality(val id: String, val label: String, val scale: Float, val gridDiv: Int) {
    LOW("low", "低", 0.75f, 88),
    MEDIUM("medium", "中", 1.0f, 112),
    HIGH("high", "高", 1.0f, 136),
    ULTRA("ultra", "超高", 1.0f, 160);

    companion object {
        fun fromId(id: String?): RenderQuality = entries.firstOrNull { it.id == id } ?: HIGH
    }
}

enum class AccentTheme(val id: String, val label: String, val argb: Long, val hex: String) {
    WHITE("white", "极光白", 0xFFFFFFFF, "#FFFFFF"),
    CHAMPAGNE("champagne", "流金香槟", 0xFFF0D49C, "#F0D49C"),
    CYAN("cyan", "潮汐青", 0xFF7EE0D6, "#7EE0D6"),
    ROSE("rose", "绯樱粉", 0xFFFDA4AF, "#FDA4AF");

    companion object {
        fun fromId(id: String?): AccentTheme = entries.firstOrNull { it.id == id } ?: WHITE
    }
}

data class Track(
    val id: String,
    val title: String,
    val artist: String,
    val album: String,
    val durationSec: Double,
    val bits: Int = 24,
    val sampleRate: Int = 48000,
    val channels: Int = 2,
    val sizeBytes: Long = 0L,
    val sha256: String,
    val audioUrl: String,
    val hqAudioUrl: String = "",
    val coverUrl: String = "",
    val lyricsUrl: String = "",
    val wordLyricsUrl: String = "",
    val lyricsSynced: Boolean = false,
    val isDemo: Boolean = false,
    val demoSeed: Int = 0,
    val demoLrc: String = "",
    val formatLabel: String = "FLAC",
    val hasContentHash: Boolean = true
) {
    val specBadge: String
        get() {
            val khz = sampleRate / 1000.0
            val khzStr = if (khz == khz.toInt().toDouble()) "${khz.toInt()}" else String.format("%.1f", khz)
            return "$bits bit / $khzStr kHz"
        }
}

data class Playlist(
    val id: String,
    val name: String,
    val trackIds: List<String>,
    val createdAt: Long = System.currentTimeMillis(),
    val updatedAt: Long = System.currentTimeMillis()
)

data class HistoryEntry(
    val trackId: String,
    val playedAt: Long,
    val listenMs: Long = 0L
)

data class LyricWord(
    val startSec: Double,
    val endSec: Double,
    val text: String
)

data class LyricLine(
    val timeSec: Double,
    val text: String,
    val subText: String? = null,
    val endSec: Double? = null,
    val words: List<LyricWord> = emptyList()
)

data class ParsedLyrics(
    val synced: Boolean = false,
    val lines: List<LyricLine> = emptyList()
)

data class UserProfile(
    val uid: String,
    val username: String,
    val expires: Long,
    /** Server-assigned sequential 6-digit display number (100001..999999). Null until first /me refresh. */
    val numericUid: String? = null,
    /** Unix ms of the latest cloud avatar; null when the account has no cloud avatar. */
    val avatarUpdatedAt: Long? = null
) {
    /** Display-only 6-digit UID from the server. Empty when not yet known (offline legacy session). */
    val shortNumericUid: String
        get() = numericUid?.takeIf { it.matches(Regex("^\\d{6}$")) } ?: ""
}

data class CacheStats(
    val count: Int = 0,
    val bytes: Long = 0L,
    val maxBytes: Long = 5L * 1024 * 1024 * 1024,
    val downloadCount: Int = 0,
    val downloadBytes: Long = 0L,
    val downloadedHashes: Set<String> = emptySet(),
    val cachedHashes: Set<String> = emptySet()
)

data class AppSettings(
    val autoPlayOnLaunch: Boolean = false,
    val skipSplash: Boolean = true,
    val resumeMode: String = "progress",
    val fpsLimit: Int = 60,
    val renderQuality: RenderQuality = RenderQuality.HIGH,
    val accentTheme: AccentTheme = AccentTheme.WHITE,
    val autoCheckUpdate: Boolean = true,
    val stageMode: StageMode = StageMode.TOPOGRAPHY,
    val cameraMotion: Boolean = true,
    val bloomStrength: Float = 0.45f,
    val lyricsPreset: LyricsPreset = LyricsPreset.CINEMA,
    val lyricsDisplayMode: LyricsDisplayMode = LyricsDisplayMode.IMMERSIVE,
    val lyricsFont: LyricsFontId = LyricsFontId.SANS,
    val lyricsScale: Float = 1.15f,
    val lyricsLetterSpacing: Float = 0.030f,
    val lyricsLineHeight: Float = 1.30f,
    val lyricsOpacity: Float = 1.0f,
    val lyricsTemplates: Map<LyricsPreset, LyricsTemplateConfig> = defaultLyricsTemplates(),
    val lyricsOffsetMs: Int = 0,
    val autoCache: Boolean = true,
    val precacheNext: Boolean = true,
    val cacheMaxBytes: Long = 5L * 1024 * 1024 * 1024,
    val sourceMode: CatalogSourceMode = CatalogSourceMode.AUTO,
    val customCatalogUrl: String = "",
    val volume: Float = 0.88f,
    val repeatMode: RepeatMode = RepeatMode.SEQUENCE,
    val audioQuality: AudioQualityTier = AudioQualityTier.LOSSLESS,
    val audioEnhance: AudioEnhanceMode = AudioEnhanceMode.PURE
) {
    fun withLyricChange(
        displayMode: LyricsDisplayMode = lyricsDisplayMode,
        font: LyricsFontId = lyricsFont,
        scale: Float = lyricsScale,
        letterSpacing: Float = lyricsLetterSpacing,
        lineHeight: Float = lyricsLineHeight,
        opacity: Float = lyricsOpacity
    ): AppSettings {
        val updatedCfg = LyricsTemplateConfig(displayMode, font, scale, letterSpacing, lineHeight, opacity)
        val nextMap = lyricsTemplates.toMutableMap().apply { put(lyricsPreset, updatedCfg) }
        return copy(
            lyricsDisplayMode = displayMode,
            lyricsFont = font,
            lyricsScale = scale,
            lyricsLetterSpacing = letterSpacing,
            lyricsLineHeight = lineHeight,
            lyricsOpacity = opacity,
            lyricsTemplates = nextMap
        )
    }

    fun switchLyricsPreset(target: LyricsPreset): AppSettings {
        val savedCur = LyricsTemplateConfig(
            lyricsDisplayMode, lyricsFont, lyricsScale, lyricsLetterSpacing, lyricsLineHeight, lyricsOpacity
        )
        val nextMap = lyricsTemplates.toMutableMap().apply { put(lyricsPreset, savedCur) }
        val cfg = nextMap[target] ?: defaultLyricsTemplates().getValue(target)
        return copy(
            lyricsPreset = target,
            lyricsDisplayMode = cfg.displayMode,
            lyricsFont = cfg.font,
            lyricsScale = cfg.scale,
            lyricsLetterSpacing = cfg.letterSpacing,
            lyricsLineHeight = cfg.lineHeight,
            lyricsOpacity = cfg.opacity,
            lyricsTemplates = nextMap
        )
    }
}

data class PlaybackSnapshot(
    val playing: Boolean = false,
    val loading: Boolean = false,
    val currentTimeSec: Double = 0.0,
    val durationSec: Double = 0.0,
    val error: String? = null
)
