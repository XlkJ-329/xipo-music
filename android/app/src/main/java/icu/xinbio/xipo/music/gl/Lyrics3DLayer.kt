package icu.xinbio.xipo.music.gl

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.PorterDuff
import android.graphics.Typeface
import android.opengl.GLES30
import android.opengl.Matrix
import android.os.Build
import icu.xinbio.xipo.music.model.LyricLine
import icu.xinbio.xipo.music.model.LyricsDisplayMode
import icu.xinbio.xipo.music.model.LyricsFontId
import icu.xinbio.xipo.music.model.LyricsPreset
import kotlin.math.abs
import kotlin.math.exp
import kotlin.math.max
import kotlin.math.sin

data class SpatialLyricsState(
    val lines: List<LyricLine> = emptyList(),
    val activeIndex: Int = -1,
    val currentTimeSec: Double = 0.0,
    val playing: Boolean = false,
    val fallbackTitle: String = "汐珀音乐",
    val preset: LyricsPreset = LyricsPreset.CINEMA,
    val displayMode: LyricsDisplayMode = LyricsDisplayMode.IMMERSIVE,
    val font: LyricsFontId = LyricsFontId.SANS,
    val scale: Float = 1.15f,
    val letterSpacing: Float = 0.030f,
    val lineHeight: Float = 1.30f,
    val opacity: Float = 1.0f,
    val accentArgb: Int = 0xFF7EE0D6.toInt(),
    val visible: Boolean = true
)

/**
 * Pure Native OpenGL ES 3.0 Dynamic Spatial Lyrics Engine.
 * Renders crisp high-DPI pure-white text planes with real-time word-by-word kinetic sweep
 * (progressive brightness + delicate vertex wave lift) and zero underline clutter.
 */
class Lyrics3DLayer {

    companion object {
        private const val TEX_W = 1600
        private const val TEX_H = 288
        private const val PLANE_W = 12.6f
        private const val PLANE_H = PLANE_W * TEX_H / TEX_W
        private const val SLOT_COUNT = 7
        private const val MESH_SEGMENTS = 32
        private const val VERTEX_COUNT = (MESH_SEGMENTS + 1) * 2
    }

    private class Slot(val texId: Int) {
        var assignedKey = ""
        var renderedActive = false
        var renderedStyleSig = ""
        var textMinU = 0.12f
        var textMaxU = 0.88f
        var wordStartU = FloatArray(0)
        var wordEndU = FloatArray(0)
        var curY = 0f
        var curZ = -2f
        var curRotX = 0f
        var curScale = 0.9f
        var curOpacity = 0f
        var initialized = false
    }

    private var program = 0
    private var vao = 0
    private var vbo = 0
    private val slots = ArrayList<Slot>(SLOT_COUNT)
    private val slotByLine = HashMap<Int, Slot>()

    private var scratchBitmap: Bitmap? = null
    private var scratchCanvas: Canvas? = null
    private val mainPaint = Paint(Paint.ANTI_ALIAS_FLAG or Paint.SUBPIXEL_TEXT_FLAG)
    private val subPaint = Paint(Paint.ANTI_ALIAS_FLAG or Paint.SUBPIXEL_TEXT_FLAG)

    private val modelMat = FloatArray(16)
    private val mvpMat = FloatArray(16)

    @Volatile
    private var state = SpatialLyricsState()
    private var lastLinesRef: List<LyricLine>? = null
    private var lastFallback = ""
    private var smoothSongTime = 0.0
    private var lastReportedSongTime = -1.0
    private var curSweepU = 0f
    private var lastActiveLineIdx = -999
    private var activeLineAge = 1.0f

    private val vertSrc = """
        #version 300 es
        precision highp float;
        layout(location = 0) in vec3 aPos;
        layout(location = 1) in vec2 aUv;
        uniform mat4 uMvp;
        out vec2 vUv;
        void main() {
            vUv = aUv;
            // Rock-steady baseline: zero vertical bobbing, floating, or screen-shake distortion
            gl_Position = uMvp * vec4(aPos, 1.0);
        }
    """.trimIndent()

    private val fragSrc = """
        #version 300 es
        precision highp float;
        in vec2 vUv;
        uniform sampler2D uTex;
        uniform vec3 uTint;
        uniform vec3 uDyeColor;
        uniform float uOpacity;
        uniform float uIsActive;
        uniform float uMotionStyle;
        uniform float uSweepU;
        uniform float uLineAge;
        uniform float uTime;
        out vec4 fragColor;
        void main() {
            vec4 tex = texture(uTex, vUv);
            float baseA = tex.a * uOpacity;
            if (baseA < 0.006) discard;
            if (uIsActive > 0.5) {
                if (uMotionStyle < 0.5) {
                    // Style 0 (默认 · 逐字染色): crisp pixel-exact progressive color dye onto each sung word, rock-steady
                    float sung = smoothstep(uSweepU + 0.014, uSweepU - 0.010, vUv.x);
                    float dist = vUv.x - uSweepU;
                    float edgeGlow = exp(-(dist * dist) / (2.0 * 0.022 * 0.022));
                    vec3 unsungCol = tex.rgb * vec3(0.74, 0.78, 0.86);
                    vec3 dyedCol = tex.rgb * mix(uDyeColor, vec3(0.95, 0.99, 1.0), 0.24) * (1.0 + edgeGlow * 0.24);
                    float dynAlpha = mix(0.42, 1.0, sung);
                    fragColor = vec4(mix(unsungCol, dyedCol, sung) * uTint, baseA * dynAlpha);
                } else if (uMotionStyle < 1.5) {
                    // Style 1 (流光渐染 · 经典暖黄扫字): restored v1.0.3 silky feathered warm-yellow pearl karaoke sweep
                    float sung = smoothstep(uSweepU + 0.052, uSweepU - 0.036, vUv.x);
                    float dist = vUv.x - uSweepU;
                    float sheen = exp(-(dist * dist) / (2.0 * 0.050 * 0.050));
                    vec3 unsungCol = tex.rgb * vec3(0.74, 0.78, 0.85);
                    vec3 warmPearl = mix(vec3(1.0, 0.95, 0.82), uDyeColor, 0.28);
                    vec3 sungCol = tex.rgb * warmPearl * (1.0 + sheen * 0.22);
                    float dynAlpha = mix(0.40, 1.0, sung);
                    fragColor = vec4(mix(unsungCol, sungCol, sung) * uTint, baseA * dynAlpha);
                } else if (uMotionStyle < 2.5) {
                    // Style 2 (水墨轻晕): restored v1.0.3 refined center-outward ink opacity reveal
                    float radius = smoothstep(0.0, 0.72, uLineAge) * 0.62 + 0.04;
                    float distC = abs(vUv.x - 0.5);
                    float inkMask = 1.0 - smoothstep(radius - 0.14, radius + 0.08, distC);
                    vec3 inkCol = mix(vec3(0.96, 0.98, 1.0), uDyeColor, 0.32);
                    fragColor = vec4(tex.rgb * inkCol * uTint, baseA * max(0.06, inkMask));
                } else {
                    // Style 3 (影院聚光 · 全新第四套): razor-sharp concert stage spotlight entrance
                    // + vertical champagne-crown to glacier-silver metallic dual-tone typography (ZERO double-vision, ZERO sweep, ZERO vertical bobbing!)
                    float reveal = smoothstep(0.0, 0.42, uLineAge);
                    float spotCenter = exp(-pow((vUv.x - 0.5) / 0.38, 2.0));
                    float breath = 0.5 + 0.5 * sin(uTime * 1.8);
                    float vertT = smoothstep(0.30, 0.72, vUv.y);
                    vec3 crownGold = mix(vec3(1.00, 0.94, 0.76), vec3(1.00, 0.98, 0.90), breath * 0.35);
                    vec3 baseSilver = mix(vec3(0.68, 0.88, 1.00), uDyeColor, 0.35);
                    vec3 dualTone = mix(crownGold, baseSilver, vertT);
                    float spotBoost = 0.92 + spotCenter * (0.24 + breath * 0.10);
                    fragColor = vec4(tex.rgb * dualTone * spotBoost * uTint, baseA * mix(0.15, 1.0, reveal));
                }
            } else {
                fragColor = vec4(tex.rgb * uTint, baseA);
            }
        }
    """.trimIndent()

    fun updateState(next: SpatialLyricsState) {
        state = next
    }

    fun init() {
        program = GlUtils.linkProgram(vertSrc, fragSrc)

        val hw = PLANE_W * 0.5f
        val hh = PLANE_H * 0.5f
        // Subdivided horizontal strip (MESH_SEGMENTS columns) for fluid per-word wave motion
        val verts = FloatArray(VERTEX_COUNT * 5)
        var ptr = 0
        for (i in 0..MESH_SEGMENTS) {
            val u = i.toFloat() / MESH_SEGMENTS.toFloat()
            val x = -hw + PLANE_W * u
            // bottom vertex (v = 1)
            verts[ptr++] = x; verts[ptr++] = -hh; verts[ptr++] = 0f; verts[ptr++] = u; verts[ptr++] = 1f
            // top vertex (v = 0)
            verts[ptr++] = x; verts[ptr++] =  hh; verts[ptr++] = 0f; verts[ptr++] = u; verts[ptr++] = 0f
        }
        val vaos = IntArray(1)
        GLES30.glGenVertexArrays(1, vaos, 0)
        vao = vaos[0]
        GLES30.glBindVertexArray(vao)
        vbo = GlUtils.createVbo(verts)
        GLES30.glBindBuffer(GLES30.GL_ARRAY_BUFFER, vbo)
        GLES30.glEnableVertexAttribArray(0)
        GLES30.glVertexAttribPointer(0, 3, GLES30.GL_FLOAT, false, 20, 0)
        GLES30.glEnableVertexAttribArray(1)
        GLES30.glVertexAttribPointer(1, 2, GLES30.GL_FLOAT, false, 20, 12)
        GLES30.glBindVertexArray(0)

        slots.clear()
        for (i in 0 until SLOT_COUNT) {
            slots.add(Slot(GlUtils.createTexture2D(linear = true, clamp = true)))
        }

        scratchBitmap = Bitmap.createBitmap(TEX_W, TEX_H, Bitmap.Config.ARGB_8888)
        scratchCanvas = Canvas(scratchBitmap!!)
    }

    private fun typefaceFor(font: LyricsFontId, bold: Boolean): Typeface {
        val style = if (bold) Typeface.BOLD else Typeface.NORMAL
        fun weighted(base: Typeface, weight: Int, italic: Boolean = false): Typeface {
            return if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
                Typeface.create(base, weight, italic)
            } else {
                Typeface.create(base, if (italic) (if (weight >= 600) Typeface.BOLD_ITALIC else Typeface.ITALIC) else if (weight >= 600) Typeface.BOLD else Typeface.NORMAL)
            }
        }
        return when (font) {
            LyricsFontId.SANS -> weighted(Typeface.SANS_SERIF, if (bold) 600 else 400)
            LyricsFontId.HEI -> weighted(Typeface.SANS_SERIF, if (bold) 900 else 700)
            LyricsFontId.LIGHT -> weighted(Typeface.SANS_SERIF, if (bold) 400 else 300)
            LyricsFontId.CONDENSED -> Typeface.create("sans-serif-condensed", style)
            LyricsFontId.SONG -> weighted(Typeface.SERIF, if (bold) 600 else 400)
            LyricsFontId.BOLD_SONG -> weighted(Typeface.SERIF, if (bold) 900 else 700)
            LyricsFontId.ITALIC_SERIF -> weighted(Typeface.SERIF, if (bold) 600 else 400, italic = true)
            LyricsFontId.KAI -> Typeface.create("cursive", style)
            LyricsFontId.CASUAL -> Typeface.create("casual", style)
            LyricsFontId.MONO -> Typeface.create(Typeface.MONOSPACE, style)
        }
    }

    private fun renderTextToTexture(
        slot: Slot,
        line: LyricLine,
        isActive: Boolean,
        font: LyricsFontId,
        letterSpacing: Float,
        accentArgb: Int,
        isPortrait: Boolean
    ) {
        val text = line.text
        val subText = line.subText
        val bmp = scratchBitmap ?: return
        val canvas = scratchCanvas ?: return
        canvas.drawColor(Color.TRANSPARENT, PorterDuff.Mode.CLEAR)
        if (text.isBlank()) {
            slot.wordStartU = FloatArray(0)
            slot.wordEndU = FloatArray(0)
            GlUtils.uploadBitmap(slot.texId, bmp)
            return
        }

        val hasSub = !subText.isNullOrBlank()
        var mainPx = if (isPortrait) {
            if (isActive) (if (hasSub) 118f else 146f) else (if (hasSub) 82f else 98f)
        } else {
            if (isActive) (if (hasSub) 70f else 84f) else (if (hasSub) 52f else 62f)
        }
        val mainY = if (isPortrait) {
            if (hasSub) 134f else 182f
        } else {
            if (hasSub) 122f else 160f
        }

        mainPaint.reset()
        mainPaint.isAntiAlias = true
        mainPaint.isSubpixelText = true
        mainPaint.textAlign = Paint.Align.CENTER
        mainPaint.typeface = typefaceFor(font, isActive)
        mainPaint.textSize = mainPx
        mainPaint.letterSpacing = letterSpacing

        // Auto-fit wide lines gracefully so text never clips horizontally
        val maxW = TEX_W - 140f
        val measured = mainPaint.measureText(text)
        if (measured > maxW && measured > 1f) {
            mainPx *= (maxW / measured)
            mainPaint.textSize = mainPx
        }
        val finalW = mainPaint.measureText(text).coerceAtMost(maxW)
        val cx = TEX_W * 0.5f
        val leftX = cx - finalW * 0.5f
        slot.textMinU = (leftX / TEX_W).coerceIn(0.02f, 0.48f)
        slot.textMaxU = ((cx + finalW * 0.5f) / TEX_W).coerceIn(0.52f, 0.98f)

        // Precompute pixel-exact rendered [startU, endU] for every word using mainPaint.measureText
        if (line.words.isNotEmpty()) {
            val wCount = line.words.size
            val starts = FloatArray(wCount)
            val ends = FloatArray(wCount)
            var cursor = 0
            val textLen = text.length
            for (i in 0 until wCount) {
                val wt = line.words[i].text
                var cStart = cursor
                var cEnd = cursor
                if (wt.isNotEmpty() && cursor < textLen) {
                    if (text.startsWith(wt, cursor)) {
                        cStart = cursor
                        cEnd = (cursor + wt.length).coerceAtMost(textLen)
                    } else {
                        val trimmedWt = wt.trim()
                        val idx = if (trimmedWt.isNotEmpty()) text.indexOf(trimmedWt, cursor) else -1
                        if (idx >= 0 && idx - cursor <= 4) {
                            cStart = idx
                            cEnd = (idx + trimmedWt.length).coerceAtMost(textLen)
                        } else {
                            cStart = cursor
                            cEnd = (cursor + wt.length).coerceAtMost(textLen)
                        }
                    }
                    cursor = cEnd
                }
                val pxStart = if (cStart > 0) mainPaint.measureText(text, 0, cStart) else 0f
                val pxEnd = if (cEnd > 0) mainPaint.measureText(text, 0, cEnd) else pxStart
                starts[i] = ((leftX + pxStart) / TEX_W).coerceIn(slot.textMinU, slot.textMaxU)
                ends[i] = ((leftX + pxEnd) / TEX_W).coerceIn(starts[i], slot.textMaxU)
            }
            slot.wordStartU = starts
            slot.wordEndU = ends
        } else {
            slot.wordStartU = FloatArray(0)
            slot.wordEndU = FloatArray(0)
        }

        if (isActive) {
            // Pass 1: subtle dark contrast shadow so dynamic pure-white lyrics stay razor-sharp over bright blooms
            mainPaint.shader = null
            mainPaint.color = Color.argb(235, 6, 10, 18)
            mainPaint.setShadowLayer(16f, 0f, 4f, Color.argb(240, 2, 5, 14))
            canvas.drawText(text, cx, mainY, mainPaint)

            // Pass 2: clean luminous pure white text (real-time progressive sweep & wave lift happen in GLSL)
            mainPaint.color = Color.WHITE
            mainPaint.setShadowLayer(20f, 0f, 0f, Color.argb(180, 225, 240, 255))
            canvas.drawText(text, cx, mainY, mainPaint)
        } else {
            // Calm cool silver-gray for inactive lines
            mainPaint.shader = null
            mainPaint.color = Color.argb(220, 198, 210, 226)
            mainPaint.setShadowLayer(12f, 0f, 3f, Color.argb(220, 2, 5, 14))
            canvas.drawText(text, cx, mainY, mainPaint)
        }

        if (hasSub && subText != null) {
            var subPx = if (isPortrait) {
                if (isActive) 44f else 34f
            } else {
                if (isActive) 30f else 24f
            }
            subPaint.reset()
            subPaint.isAntiAlias = true
            subPaint.textAlign = Paint.Align.CENTER
            subPaint.typeface = typefaceFor(font, false)
            subPaint.textSize = subPx
            subPaint.letterSpacing = letterSpacing * 0.7f
            val sm = subPaint.measureText(subText)
            if (sm > TEX_W - 160f && sm > 1f) {
                subPx *= ((TEX_W - 160f) / sm)
                subPaint.textSize = subPx
            }
            subPaint.color = if (isActive) Color.argb(235, 232, 240, 250) else Color.argb(170, 168, 188, 212)
            subPaint.setShadowLayer(10f, 0f, 2f, Color.argb(220, 2, 5, 14))
            canvas.drawText(subText, cx, if (isPortrait) 216f else 186f, subPaint)
        }

        GlUtils.uploadBitmap(slot.texId, bmp)
    }

    /**
     * Computes exact karaoke frontier UV strictly from native lyric timestamps:
     * - When word-by-word timestamps (`LyricLine.words`) exist, interpolates across each word's
     *   exact pixel-measured `[wordStartU, wordEndU]` using its native `[startSec, endSec]`.
     * - Otherwise maps the native line timestamp span (`lineStart` -> `nextStart`) linearly.
     */
    private fun computeExactSweepU(
        slot: Slot,
        curLine: LyricLine,
        nextStartSec: Double?,
        nowSec: Double
    ): Float {
        val words = curLine.words
        if (words.isNotEmpty() && slot.wordStartU.size == words.size && slot.wordEndU.size == words.size) {
            for (i in words.indices) {
                val w = words[i]
                if (nowSec < w.startSec) {
                    return if (i == 0) slot.wordStartU[0] - 0.012f else slot.wordStartU[i]
                }
                val wDur = w.endSec - w.startSec
                if (wDur <= 0.001) continue
                if (nowSec < w.endSec) {
                    val frac = ((nowSec - w.startSec) / wDur).toFloat().coerceIn(0f, 1f)
                    return slot.wordStartU[i] + (slot.wordEndU[i] - slot.wordStartU[i]) * frac
                }
            }
            return slot.textMaxU + 0.032f
        }
        val lineStart = curLine.timeSec
        val lineEnd = curLine.endSec ?: nextStartSec ?: (lineStart + 5.0)
        val lineDur = (lineEnd - lineStart).coerceAtLeast(0.25)
        val progress = ((nowSec - lineStart) / lineDur).toFloat().coerceIn(0f, 1f)
        val span = (slot.textMaxU - slot.textMinU).coerceAtLeast(0.08f)
        return slot.textMinU - 0.012f + (span + 0.044f) * progress
    }

    fun render(
        viewProjMat: FloatArray,
        anchorX: Float,
        anchorY: Float,
        anchorZ: Float,
        anchorScale: Float,
        cameraYawRad: Float,
        timeSec: Float,
        dt: Float,
        beat: Float,
        energy: Float,
        isPortrait: Boolean = false,
        isPanorama: Boolean = false
    ) {
        val st = state
        if (!st.visible || program == 0) return

        // Lyrics always stay straight, level, and directly facing the audience;
        // only the 3D stage & starfield background below rotate with touch orbit.
        val facingYawDeg = 0f

        if (st.lines !== lastLinesRef || st.fallbackTitle != lastFallback) {
            lastLinesRef = st.lines
            lastFallback = st.fallbackTitle
            slotByLine.clear()
            for (s in slots) {
                s.assignedKey = ""
                s.initialized = false
            }
        }

        val effectiveLines = if (st.lines.isNotEmpty()) {
            st.lines
        } else {
            listOf(LyricLine(0.0, st.fallbackTitle.ifBlank { "汐珀音乐" }, null))
        }

        val centerIdx = if (st.lines.isNotEmpty()) {
            st.activeIndex.coerceIn(0, effectiveLines.lastIndex)
        } else 0

        val offsets = when {
            isPanorama -> intArrayOf(-1, 0, 1)
            st.displayMode == LyricsDisplayMode.SINGLE || st.displayMode == LyricsDisplayMode.DUAL -> intArrayOf(0, 1)
            st.displayMode == LyricsDisplayMode.TRIPLE -> intArrayOf(-1, 0, 1)
            else -> intArrayOf(-2, -1, 0, 1, 2)
        }

        val wanted = HashSet<Int>()
        val targets = ArrayList<Pair<Int, Int>>(offsets.size)
        for (rel in offsets) {
            val li = centerIdx + rel
            if (li in effectiveLines.indices) {
                wanted.add(li)
                targets.add(li to rel)
            }
        }

        val iter = slotByLine.entries.iterator()
        while (iter.hasNext()) {
            val entry = iter.next()
            if (entry.key !in wanted) {
                entry.value.assignedKey = ""
                entry.value.initialized = false
                iter.remove()
            }
        }
        val used = slotByLine.values.toHashSet()
        val free = slots.filter { it !in used }.toMutableList()

        val styleSig = "${st.font.id}|${String.format("%.3f", st.letterSpacing)}|${st.accentArgb}|$isPortrait"
        val smooth = 1f - exp(-9.5f * dt)
        val hasAnyBilingual = targets.any { (li, _) -> !effectiveLines[li].subText.isNullOrBlank() }
        val bilingualMul = if (hasAnyBilingual) 1.24f else 1.0f
        val portraitSpaceMul = if (isPortrait) 1.40f else 1.0f
        val spacingY = 0.94f * max(0.88f, st.lineHeight * 0.78f) * max(0.84f, st.scale * 0.90f) * bilingualMul * portraitSpaceMul

        var activeSlot: Slot? = null
        val visibleDraw = ArrayList<Slot>(targets.size)

        for ((li, rel) in targets) {
            var slot = slotByLine[li]
            if (slot == null) {
                if (free.isEmpty()) continue
                slot = free.removeAt(free.lastIndex)
                slotByLine[li] = slot
            }
            val line = effectiveLines[li]
            val isActive = rel == 0
            val key = "$li:${line.text}|${line.subText ?: ""}|${line.words.size}"
            if (slot.assignedKey != key || slot.renderedActive != isActive || slot.renderedStyleSig != styleSig) {
                renderTextToTexture(slot, line, isActive, st.font, st.letterSpacing, st.accentArgb, isPortrait)
                slot.assignedKey = key
                slot.renderedActive = isActive
                slot.renderedStyleSig = styleSig
            }

            val absRel = abs(rel)
            // Rock-steady layout: zero vertical bobbing or beat-driven shake
            val targetY = -rel * spacingY
            val targetZ = if (isActive) 0.30f else -absRel * 0.25f
            val targetRotX = 0f
            val targetScale = (if (isActive) 1.06f else max(0.74f, 0.88f - absRel * 0.06f)) * st.scale
            val targetOpacity = when {
                isActive -> 1.0f
                absRel == 1 -> 0.50f
                absRel == 2 -> 0.24f
                else -> 0.0f
            }

            if (!slot.initialized) {
                slot.curY = targetY + if (rel > 0) -0.35f else 0.35f
                slot.curZ = targetZ - 0.5f
                slot.curRotX = targetRotX
                slot.curScale = targetScale * 0.92f
                slot.curOpacity = 0f
                slot.initialized = true
            }

            slot.curY += (targetY - slot.curY) * smooth
            slot.curZ += (targetZ - slot.curZ) * smooth
            slot.curRotX += (targetRotX - slot.curRotX) * smooth
            slot.curScale += (targetScale - slot.curScale) * smooth
            slot.curOpacity += (targetOpacity - slot.curOpacity) * smooth

            if (slot.curOpacity > 0.015f) {
                visibleDraw.add(slot)
                if (isActive) activeSlot = slot
            }
        }

        if (visibleDraw.isEmpty()) return

        // Render straight-on lyrics cleanly ABOVE every 3D stage (never occluded by foreground particles/terrain)
        GLES30.glDisable(GLES30.GL_DEPTH_TEST)
        GLES30.glEnable(GLES30.GL_BLEND)
        GLES30.glDepthMask(false)
        GLES30.glDisable(GLES30.GL_CULL_FACE)
        GLES30.glBindVertexArray(vao)

        // Smooth 60–120fps song-clock interpolation locked tightly to ExoPlayer audio time
        if (abs(st.currentTimeSec - lastReportedSongTime) > 0.001) {
            val drift = st.currentTimeSec - smoothSongTime
            if (abs(drift) > 0.25 || !st.playing) {
                smoothSongTime = st.currentTimeSec
            } else {
                smoothSongTime += drift * 0.55
            }
            lastReportedSongTime = st.currentTimeSec
        } else if (st.playing) {
            smoothSongTime += dt.toDouble()
        }

        val uMvp = GLES30.glGetUniformLocation(program, "uMvp")
        val uTex = GLES30.glGetUniformLocation(program, "uTex")
        val uTint = GLES30.glGetUniformLocation(program, "uTint")
        val uDyeColor = GLES30.glGetUniformLocation(program, "uDyeColor")
        val uOpacity = GLES30.glGetUniformLocation(program, "uOpacity")
        val uIsActive = GLES30.glGetUniformLocation(program, "uIsActive")
        val uMotionStyle = GLES30.glGetUniformLocation(program, "uMotionStyle")
        val uSweepU = GLES30.glGetUniformLocation(program, "uSweepU")
        val uLineAge = GLES30.glGetUniformLocation(program, "uLineAge")
        val uTime = GLES30.glGetUniformLocation(program, "uTime")

        val dyeR = (Color.red(st.accentArgb) / 255f).coerceIn(0.35f, 1f)
        val dyeG = (Color.green(st.accentArgb) / 255f).coerceIn(0.35f, 1f)
        val dyeB = (Color.blue(st.accentArgb) / 255f).coerceIn(0.35f, 1f)

        val motionStyleIdx = when (st.preset) {
            LyricsPreset.CINEMA -> 0f
            LyricsPreset.MINIMAL -> 1f
            LyricsPreset.POETIC -> 2f
            LyricsPreset.VINTAGE -> 3f
        }
        val userAlpha = st.opacity.coerceIn(0.20f, 1.0f)

        // Track active-line entry age & pixel-exact native timestamp karaoke sweep
        if (activeSlot != null) {
            val activeLine = if (st.lines.isNotEmpty() && centerIdx in st.lines.indices) st.lines[centerIdx] else null
            val targetSweepU = if (activeLine != null) {
                val nextStart = st.lines.getOrNull(centerIdx + 1)?.timeSec
                computeExactSweepU(activeSlot, activeLine, nextStart, smoothSongTime)
            } else {
                activeSlot.textMaxU + 0.06f
            }
            if (centerIdx != lastActiveLineIdx) {
                lastActiveLineIdx = centerIdx
                curSweepU = targetSweepU.coerceAtMost(activeSlot.textMinU + 0.02f)
                activeLineAge = 0f
            } else {
                val followRate = if (activeLine != null && activeLine.words.isNotEmpty()) 42f else 22f
                curSweepU += (targetSweepU - curSweepU) * (1f - exp(-followRate * dt))
                activeLineAge = (activeLineAge + dt).coerceAtMost(10f)
            }

            // Soft additive luminous halo behind active line (steady, zero beat-flicker)
            GLES30.glBlendFunc(GLES30.GL_SRC_ALPHA, GLES30.GL_ONE)
            GLES30.glUseProgram(program)
            GLES30.glActiveTexture(GLES30.GL_TEXTURE0)
            GLES30.glBindTexture(GLES30.GL_TEXTURE_2D, activeSlot.texId)
            GLES30.glUniform1i(uTex, 0)
            GLES30.glUniform3f(uTint, 0.92f, 0.96f, 1.0f)
            GLES30.glUniform3f(uDyeColor, dyeR, dyeG, dyeB)
            GLES30.glUniform1f(uOpacity, activeSlot.curOpacity * userAlpha * 0.16f)
            GLES30.glUniform1f(uIsActive, 1f)
            GLES30.glUniform1f(uMotionStyle, motionStyleIdx)
            GLES30.glUniform1f(uSweepU, curSweepU)
            GLES30.glUniform1f(uLineAge, activeLineAge)
            GLES30.glUniform1f(uTime, timeSec)

            buildPlaneMatrix(
                anchorX, anchorY, anchorZ, anchorScale, facingYawDeg,
                activeSlot.curY, activeSlot.curZ - 0.14f,
                0f, activeSlot.curScale * 1.012f, 1f
            )
            Matrix.multiplyMM(mvpMat, 0, viewProjMat, 0, modelMat, 0)
            GLES30.glUniformMatrix4fv(uMvp, 1, false, mvpMat, 0)
            GLES30.glDrawArrays(GLES30.GL_TRIANGLE_STRIP, 0, VERTEX_COUNT)
        }

        // Draw main 3D lyric planes back-to-front (sorted by curZ ascending)
        visibleDraw.sortBy { it.curZ }
        GLES30.glBlendFunc(GLES30.GL_SRC_ALPHA, GLES30.GL_ONE_MINUS_SRC_ALPHA)
        GLES30.glUseProgram(program)
        GLES30.glUniform1i(uTex, 0)
        GLES30.glUniform3f(uTint, 1f, 1f, 1f)
        GLES30.glUniform3f(uDyeColor, dyeR, dyeG, dyeB)
        GLES30.glUniform1f(uMotionStyle, motionStyleIdx)
        GLES30.glUniform1f(uLineAge, activeLineAge)
        GLES30.glUniform1f(uTime, timeSec)

        for (slot in visibleDraw) {
            val isAct = slot === activeSlot
            GLES30.glActiveTexture(GLES30.GL_TEXTURE0)
            GLES30.glBindTexture(GLES30.GL_TEXTURE_2D, slot.texId)
            GLES30.glUniform1f(uOpacity, slot.curOpacity * userAlpha)
            GLES30.glUniform1f(uIsActive, if (isAct) 1f else 0f)
            GLES30.glUniform1f(uSweepU, curSweepU)
            buildPlaneMatrix(
                anchorX, anchorY, anchorZ, anchorScale, facingYawDeg,
                slot.curY, slot.curZ, slot.curRotX, slot.curScale, 1f
            )
            Matrix.multiplyMM(mvpMat, 0, viewProjMat, 0, modelMat, 0)
            GLES30.glUniformMatrix4fv(uMvp, 1, false, mvpMat, 0)
            GLES30.glDrawArrays(GLES30.GL_TRIANGLE_STRIP, 0, VERTEX_COUNT)
        }

        GLES30.glBindVertexArray(0)
        GLES30.glDepthMask(true)
    }

    private fun buildPlaneMatrix(
        ax: Float, ay: Float, az: Float, aScale: Float, facingYawDeg: Float,
        localY: Float, localZ: Float, rotXDeg: Float, sx: Float, syMul: Float
    ) {
        Matrix.setIdentityM(modelMat, 0)
        Matrix.translateM(modelMat, 0, ax, ay, az)
        if (abs(facingYawDeg) > 0.01f) {
            Matrix.rotateM(modelMat, 0, facingYawDeg, 0f, 1f, 0f)
        }
        Matrix.translateM(modelMat, 0, 0f, localY * aScale, localZ * aScale)
        if (abs(rotXDeg) > 0.01f) {
            Matrix.rotateM(modelMat, 0, rotXDeg, 1f, 0f, 0f)
        }
        Matrix.scaleM(modelMat, 0, sx * aScale, sx * syMul * aScale, 1f)
    }

    fun dispose() {
        val texIds = slots.map { it.texId }.filter { it != 0 }.toIntArray()
        if (texIds.isNotEmpty()) GLES30.glDeleteTextures(texIds.size, texIds, 0)
        slots.clear()
        if (vao != 0) GLES30.glDeleteVertexArrays(1, intArrayOf(vao), 0)
        if (vbo != 0) GLES30.glDeleteBuffers(1, intArrayOf(vbo), 0)
        if (program != 0) GLES30.glDeleteProgram(program)
        scratchBitmap?.recycle()
        scratchBitmap = null
        scratchCanvas = null
    }
}
