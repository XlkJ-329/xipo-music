package icu.xinbio.xipo.music.data

import android.content.Context
import icu.xinbio.xipo.music.model.AccentTheme
import icu.xinbio.xipo.music.model.AppSettings
import icu.xinbio.xipo.music.model.AudioEnhanceMode
import icu.xinbio.xipo.music.model.AudioQualityTier
import icu.xinbio.xipo.music.model.CatalogSourceMode
import icu.xinbio.xipo.music.model.HistoryEntry
import icu.xinbio.xipo.music.model.LyricsDisplayMode
import icu.xinbio.xipo.music.model.LyricsFontId
import icu.xinbio.xipo.music.model.LyricsPreset
import icu.xinbio.xipo.music.model.LyricsTemplateConfig
import icu.xinbio.xipo.music.model.Playlist
import icu.xinbio.xipo.music.model.RenderQuality
import icu.xinbio.xipo.music.model.RepeatMode
import icu.xinbio.xipo.music.model.StageMode
import icu.xinbio.xipo.music.model.defaultLyricsTemplates
import org.json.JSONArray
import org.json.JSONObject

class AppStateStore(context: Context) {
    private val prefs = context.getSharedPreferences("xipo_native_state_v1", Context.MODE_PRIVATE)
    private val defaultStageMode: StageMode =
        if (context.resources.configuration.smallestScreenWidthDp < 600) StageMode.STARFIELD
        else StageMode.TOPOGRAPHY

    private fun defaultSettings(): AppSettings = AppSettings(
        stageMode = defaultStageMode,
        lyricsPreset = LyricsPreset.CINEMA
    )

    fun loadSettings(): AppSettings {
        val raw = prefs.getString("settings", null) ?: return defaultSettings()
        return runCatching {
            val j = JSONObject(raw)
            AppSettings(
                autoPlayOnLaunch = j.optBoolean("autoPlayOnLaunch", false),
                skipSplash = j.optBoolean("skipSplash", true),
                resumeMode = j.optString("resumeMode", "progress"),
                fpsLimit = j.optInt("fpsLimit", 60),
                renderQuality = RenderQuality.fromId(j.optString("renderQuality", "high")),
                accentTheme = AccentTheme.fromId(j.optString("accentTheme", "white")),
                autoCheckUpdate = j.optBoolean("autoCheckUpdate", true),
                stageMode = StageMode.fromId(j.optString("stageMode", defaultStageMode.id)),
                cameraMotion = j.optBoolean("cameraMotion", true),
                bloomStrength = j.optDouble("bloomStrength", 0.45).toFloat(),
                lyricsPreset = LyricsPreset.fromId(j.optString("lyricsPreset", "cinema")),
                lyricsDisplayMode = LyricsDisplayMode.fromId(j.optString("lyricsDisplayMode", "immersive")),
                lyricsFont = LyricsFontId.fromId(j.optString("lyricsFont", "sans")),
                lyricsScale = j.optDouble("lyricsScale", 1.15).toFloat(),
                lyricsLetterSpacing = j.optDouble("lyricsLetterSpacing", 0.030).toFloat(),
                lyricsLineHeight = j.optDouble("lyricsLineHeight", 1.30).toFloat(),
                lyricsOpacity = j.optDouble("lyricsOpacity", 1.0).toFloat().coerceIn(0.25f, 1.0f),
                lyricsTemplates = parseTemplates(j.optJSONObject("lyricsTemplates")),
                lyricsOffsetMs = j.optInt("lyricsOffsetMs", 0),
                autoCache = j.optBoolean("autoCache", true),
                precacheNext = j.optBoolean("precacheNext", true),
                cacheMaxBytes = j.optLong("cacheMaxBytes", 5L * 1024 * 1024 * 1024),
                sourceMode = CatalogSourceMode.fromId(j.optString("sourceMode", "auto")),
                customCatalogUrl = j.optString("customCatalogUrl", ""),
                volume = j.optDouble("volume", 0.88).toFloat(),
                repeatMode = RepeatMode.fromId(j.optString("repeatMode", "sequence")),
                audioQuality = AudioQualityTier.fromId(j.optString("audioQuality", "lossless")),
                audioEnhance = AudioEnhanceMode.fromId(j.optString("audioEnhance", "pure"))
            )
        }.getOrElse { defaultSettings() }
    }

    fun saveSettings(s: AppSettings) {
        val j = JSONObject().apply {
            put("autoPlayOnLaunch", s.autoPlayOnLaunch)
            put("skipSplash", s.skipSplash)
            put("resumeMode", s.resumeMode)
            put("fpsLimit", s.fpsLimit)
            put("renderQuality", s.renderQuality.id)
            put("accentTheme", s.accentTheme.id)
            put("autoCheckUpdate", s.autoCheckUpdate)
            put("stageMode", s.stageMode.id)
            put("cameraMotion", s.cameraMotion)
            put("bloomStrength", s.bloomStrength.toDouble())
            put("lyricsPreset", s.lyricsPreset.id)
            put("lyricsDisplayMode", s.lyricsDisplayMode.id)
            put("lyricsFont", s.lyricsFont.id)
            put("lyricsScale", s.lyricsScale.toDouble())
            put("lyricsLetterSpacing", s.lyricsLetterSpacing.toDouble())
            put("lyricsLineHeight", s.lyricsLineHeight.toDouble())
            put("lyricsOpacity", s.lyricsOpacity.toDouble())
            put("lyricsTemplates", JSONObject().apply {
                s.lyricsTemplates.forEach { (preset, cfg) ->
                    put(preset.id, JSONObject().apply {
                        put("displayMode", cfg.displayMode.id)
                        put("font", cfg.font.id)
                        put("scale", cfg.scale.toDouble())
                        put("letterSpacing", cfg.letterSpacing.toDouble())
                        put("lineHeight", cfg.lineHeight.toDouble())
                        put("opacity", cfg.opacity.toDouble())
                    })
                }
            })
            put("lyricsOffsetMs", s.lyricsOffsetMs)
            put("autoCache", s.autoCache)
            put("precacheNext", s.precacheNext)
            put("cacheMaxBytes", s.cacheMaxBytes)
            put("sourceMode", s.sourceMode.id)
            put("customCatalogUrl", s.customCatalogUrl)
            put("volume", s.volume.toDouble())
            put("repeatMode", s.repeatMode.id)
            put("audioQuality", s.audioQuality.id)
            put("audioEnhance", s.audioEnhance.id)
        }
        prefs.edit().putString("settings", j.toString()).apply()
    }

    private fun parseTemplates(obj: JSONObject?): Map<LyricsPreset, LyricsTemplateConfig> {
        val base = defaultLyricsTemplates().toMutableMap()
        if (obj == null) return base
        LyricsPreset.entries.forEach { preset ->
            val t = obj.optJSONObject(preset.id) ?: return@forEach
            val def = base.getValue(preset)
            base[preset] = LyricsTemplateConfig(
                displayMode = LyricsDisplayMode.fromId(t.optString("displayMode", def.displayMode.id)),
                font = LyricsFontId.fromId(t.optString("font", def.font.id)),
                scale = t.optDouble("scale", def.scale.toDouble()).toFloat().coerceIn(0.75f, 1.45f),
                letterSpacing = t.optDouble("letterSpacing", def.letterSpacing.toDouble()).toFloat().coerceIn(0f, 0.12f),
                lineHeight = t.optDouble("lineHeight", def.lineHeight.toDouble()).toFloat().coerceIn(1.0f, 1.6f),
                opacity = t.optDouble("opacity", def.opacity.toDouble()).toFloat().coerceIn(0.25f, 1.0f)
            )
        }
        return base
    }

    fun loadFavorites(): List<String> = readStringList("favorites")
    fun saveFavorites(ids: List<String>) = writeStringList("favorites", ids)

    fun loadSearchHistory(): List<String> = readStringList("search_history")
    fun saveSearchHistory(terms: List<String>) = writeStringList("search_history", terms.take(20))

    fun loadTasteAutoMode(): Boolean = prefs.getBoolean("taste_auto_mode", true)
    fun saveTasteAutoMode(auto: Boolean) {
        prefs.edit().putBoolean("taste_auto_mode", auto).apply()
    }

    fun loadTasteMix(): TasteMixWeights {
        val raw = prefs.getString("taste_mix", null) ?: return TasteMixWeights()
        return runCatching {
            val j = JSONObject(raw)
            TasteMixWeights(
                mandarin = j.optDouble("mandarin", 0.45).toFloat().coerceIn(0f, 1f),
                cantonese = j.optDouble("cantonese", 0.15).toFloat().coerceIn(0f, 1f),
                english = j.optDouble("english", 0.25).toFloat().coerceIn(0f, 1f),
                jpkr = j.optDouble("jpkr", 0.08).toFloat().coerceIn(0f, 1f),
                instrumental = j.optDouble("instrumental", 0.07).toFloat().coerceIn(0f, 1f)
            )
        }.getOrElse { TasteMixWeights() }
    }

    fun saveTasteMix(mix: TasteMixWeights) {
        val j = JSONObject().apply {
            put("mandarin", mix.mandarin.toDouble())
            put("cantonese", mix.cantonese.toDouble())
            put("english", mix.english.toDouble())
            put("jpkr", mix.jpkr.toDouble())
            put("instrumental", mix.instrumental.toDouble())
        }
        prefs.edit().putString("taste_mix", j.toString()).apply()
    }

    fun loadPlaylists(): List<Playlist> {
        val raw = prefs.getString("playlists", null) ?: return emptyList()
        return runCatching {
            val arr = JSONArray(raw)
            (0 until arr.length()).mapNotNull { i ->
                val o = arr.optJSONObject(i) ?: return@mapNotNull null
                val idsArr = o.optJSONArray("trackIds") ?: JSONArray()
                val ids = (0 until idsArr.length()).mapNotNull { idsArr.optString(it).takeIf { s -> s.isNotEmpty() } }
                Playlist(
                    id = o.optString("id"),
                    name = o.optString("name"),
                    trackIds = ids,
                    createdAt = o.optLong("createdAt"),
                    updatedAt = o.optLong("updatedAt")
                )
            }
        }.getOrElse { emptyList() }
    }

    fun savePlaylists(lists: List<Playlist>) {
        val arr = JSONArray()
        for (p in lists) {
            arr.put(JSONObject().apply {
                put("id", p.id)
                put("name", p.name)
                put("trackIds", JSONArray(p.trackIds))
                put("createdAt", p.createdAt)
                put("updatedAt", p.updatedAt)
            })
        }
        prefs.edit().putString("playlists", arr.toString()).apply()
    }

    fun loadHistory(): List<HistoryEntry> {
        val raw = prefs.getString("history", null) ?: return emptyList()
        return runCatching {
            val arr = JSONArray(raw)
            (0 until arr.length()).mapNotNull { i ->
                val o = arr.optJSONObject(i) ?: return@mapNotNull null
                HistoryEntry(
                    trackId = o.optString("trackId"),
                    playedAt = o.optLong("playedAt"),
                    listenMs = o.optLong("listenMs")
                )
            }
        }.getOrElse { emptyList() }
    }

    fun saveHistory(list: List<HistoryEntry>) {
        val arr = JSONArray()
        for (h in list.take(500)) {
            arr.put(JSONObject().apply {
                put("trackId", h.trackId)
                put("playedAt", h.playedAt)
                put("listenMs", h.listenMs)
            })
        }
        prefs.edit().putString("history", arr.toString()).apply()
    }

    /** Persisted play queue so generated lists survive restarts until the user clears them. */
    data class SavedQueue(
        val ids: List<String> = emptyList(),
        val index: Int = -1,
        val sourceName: String? = null,
        val personalRadio: Boolean = false,
        val radarIds: List<String> = emptyList()
    )

    fun loadQueue(): SavedQueue {
        val raw = prefs.getString("queue_state", null) ?: return SavedQueue()
        return runCatching {
            val j = JSONObject(raw)
            fun arr(key: String): List<String> {
                val a = j.optJSONArray(key) ?: return emptyList()
                return (0 until a.length()).mapNotNull { a.optString(it).takeIf { s -> s.isNotEmpty() } }
            }
            SavedQueue(
                ids = arr("ids"),
                index = j.optInt("index", -1),
                sourceName = j.optString("source", "").ifBlank { null },
                personalRadio = j.optBoolean("radio", false),
                radarIds = arr("radar")
            )
        }.getOrElse { SavedQueue() }
    }

    fun saveQueue(q: SavedQueue) {
        val j = JSONObject().apply {
            put("ids", JSONArray(q.ids.take(2000)))
            put("index", q.index)
            put("source", q.sourceName ?: "")
            put("radio", q.personalRadio)
            put("radar", JSONArray(q.radarIds.take(2000)))
        }
        prefs.edit().putString("queue_state", j.toString()).apply()
    }

    private fun readStringList(key: String): List<String> {
        val raw = prefs.getString(key, null) ?: return emptyList()
        return runCatching {
            val arr = JSONArray(raw)
            (0 until arr.length()).mapNotNull { arr.optString(it).takeIf { s -> s.isNotEmpty() } }
        }.getOrElse { emptyList() }
    }

    private fun writeStringList(key: String, list: List<String>) {
        prefs.edit().putString(key, JSONArray(list).toString()).apply()
    }
}
