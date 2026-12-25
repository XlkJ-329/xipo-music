package icu.xinbio.xipo.music.gl

import android.graphics.Bitmap
import android.graphics.BlurMaskFilter
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.PorterDuff
import android.graphics.Typeface
import android.opengl.GLES30
import kotlin.math.exp
import kotlin.math.max
import kotlin.math.min

/**
 * Pure Native OpenGL ES 3.0 Full-Bleed Immersive Panorama Stage (全景沉浸).
 * Faithful 1:1 visual aesthetic:
 * - Rich monochromatic cover-derived velvet satin backdrop (deep recessed left cove -> luminous right orb)
 * - Broad, sculpted 3D-embossed concentric sound-wave troughs & crests visibly rolling outward with the beat
 * - Tasteful ultra-delicate hairline concentric speaker filaments (subtle, never harsh laser lines)
 * - Iconic giant softly-blurred first-character lyric watermark breathing in & gently dissolving behind center lyrics
 */
class PanoramaStage : NativeGlStage {

    companion object {
        private const val PULSE_SLOTS = 6
        private const val WM_TEX_SIZE = 384
    }

    override val cameraConfig: StageCameraConfig = StageCameraConfig(
        targetX = 0f, targetY = 0f, targetZ = 0f,
        defaultYaw = 0f, defaultPitch = 0f, defaultDistance = 8.0f,
        minPitch = -0.35f, maxPitch = 0.35f,
        minDistance = 6.0f, maxDistance = 10.0f,
        lyricsX = 0f, lyricsY = 0f, lyricsZ = 0f, lyricsScale = 1f
    )

    private var program = 0
    private var vao = 0
    private var vbo = 0
    private var watermarkTex = 0
    private var wmBitmap: Bitmap? = null
    private var wmCanvas: Canvas? = null
    private val wmPaint = Paint(Paint.ANTI_ALIAS_FLAG)
    private var lastWatermarkKey = ""
    private var watermarkAge = 10f
    private var hasWatermark = 0f

    // Smoothly interpolated rich monochromatic velvet palette (defaults to deep royal indigo-violet)
    private var curDarkR = 0.07f; private var curDarkG = 0.06f; private var curDarkB = 0.18f
    private var curMidR = 0.19f; private var curMidG = 0.17f; private var curMidB = 0.45f
    private var curLitR = 0.38f; private var curLitG = 0.36f; private var curLitB = 0.78f

    private var tgtDarkR = 0.07f; private var tgtDarkG = 0.06f; private var tgtDarkB = 0.18f
    private var tgtMidR = 0.19f; private var tgtMidG = 0.17f; private var tgtMidB = 0.45f
    private var tgtLitR = 0.38f; private var tgtLitG = 0.36f; private var tgtLitB = 0.78f

    private var smoothBass = 0f
    private var smoothMid = 0f
    private var smoothTreble = 0f
    private var smoothEnergy = 0f
    private var smoothBeat = 0f
    private var smoothPlayMix = 0f
    private var leftKick = 0f
    private var rightKick = 0f
    private var flowPhase = 0f
    private var wavePhase = 0f

    // 6-slot propagating 8D drum-beat acoustic wave pulses: (age, strength, side[-1=L, 0=Both, 1=R], unused)
    private val pulseData = FloatArray(PULSE_SLOTS * 4) { idx -> if (idx % 4 == 0) 99f else 0f }
    private var pulseCursor = 0
    private var lastPulseTime = -10f
    private var prevBass = 0f
    private var sideToggle = 1f

    private val vertSrc = """
        #version 300 es
        precision highp float;
        layout(location = 0) in vec2 aPos;
        out vec2 vUv;
        void main() {
            vUv = aPos * 0.5 + 0.5;
            gl_Position = vec4(aPos, 0.0, 1.0);
        }
    """.trimIndent()

    private val fragSrc = """
        #version 300 es
        precision highp float;
        in vec2 vUv;
        uniform vec2 uRes;
        uniform float uTime;
        uniform float uFlow;
        uniform float uWavePhase;
        uniform float uBass;
        uniform float uMid;
        uniform float uTreble;
        uniform float uEnergy;
        uniform float uBeat;
        uniform float uPlayMix;
        uniform float uLeftKick;
        uniform float uRightKick;
        uniform vec2 uParallax;
        uniform vec3 uDarkCol;
        uniform vec3 uMidCol;
        uniform vec3 uLitCol;
        uniform vec4 uPulses[6];
        uniform sampler2D uWatermarkTex;
        uniform float uWatermarkAlpha;
        uniform float uWatermarkScale;
        out vec4 fragColor;

        float hash21(vec2 p) {
            p = fract(p * vec2(123.34, 456.21));
            p += dot(p, p + 45.32);
            return fract(p.x * p.y);
        }

        float vnoise(vec2 p) {
            vec2 i = floor(p);
            vec2 f = fract(p);
            vec2 u = f * f * (3.0 - 2.0 * f);
            float a = hash21(i);
            float b = hash21(i + vec2(1.0, 0.0));
            float c = hash21(i + vec2(0.0, 1.0));
            float d = hash21(i + vec2(1.0, 1.0));
            return mix(mix(a, b, u.x), mix(c, d, u.x), u.y);
        }

        float fbm(vec2 p) {
            float v = 0.0;
            float a = 0.52;
            mat2 rot = mat2(0.80, -0.60, 0.60, 0.80);
            for (int i = 0; i < 3; i++) {
                v += a * vnoise(p);
                p = rot * p * 1.90 + vec2(1.7, 9.2);
                a *= 0.50;
            }
            return v;
        }

        // Ultra-delicate thin acoustic contour filament
        float fineRing(float d, float r, float halfWidth) {
            float diff = abs(d - r);
            float line = 1.0 - smoothstep(0.0, halfWidth, diff);
            float halo = exp(-(diff * diff) / (2.0 * (halfWidth * 7.0) * (halfWidth * 7.0))) * 0.16;
            return line + halo;
        }

        void main() {
            float aspect = uRes.x / max(1.0, uRes.y);
            float xScale = max(aspect, 0.82);
            vec2 p = (vUv - 0.5) * vec2(xScale, 1.0) + uParallax * 0.05;

            float t = uFlow;
            float wp = uWavePhase;

            // 1. Broad, velvety satin base sweep (deep dark recessed left -> rich body -> warm luminous right)
            float subtleNoise = fbm(p * 1.05 + vec2(t * 0.08, -t * 0.06)) - 0.5;
            float dirSweep = smoothstep(-0.76 * xScale, 0.72 * xScale, p.x + subtleNoise * 0.22);

            // 2. Left & right 8D speaker emitters positioned strictly on the left & right wings
            vec2 leftCenter = vec2(-0.56 * xScale, 0.0) + vec2(sin(t * 0.18) * 0.012, cos(t * 0.15) * 0.010);
            vec2 rightCenter = vec2(0.56 * xScale, 0.0) + vec2(cos(t * 0.17) * 0.012, sin(t * 0.14) * 0.010);

            // Strict spatial isolation masks: left rings fade to 0 BEFORE center, right rings fade to 0 BEFORE center!
            // Guarantees ZERO crossing / overlapping arcs in the center lyric zone on both phone & tablet!
            float leftZone = smoothstep(0.02 * xScale, -0.24 * xScale, p.x);
            float rightZone = smoothstep(-0.02 * xScale, 0.24 * xScale, p.x);

            vec2 vL = p - leftCenter;
            vec2 vR = p - rightCenter;
            float angL = atan(vL.y, vL.x);
            float angR = atan(vR.y, vR.x);

            // Gentle rhythmic membrane breath (almost still when paused)
            float playBoost = uPlayMix;
            float flexL = sin(angL * 2.0 + wp * 0.7) * 0.005 * (0.15 + uMid * 0.65) * playBoost;
            float flexR = sin(angR * 2.0 - wp * 0.75) * 0.005 * (0.15 + uMid * 0.65) * playBoost;

            float dLeft = length(vL * vec2(0.95, 1.03)) + flexL;
            float dRight = length(vR * vec2(0.95, 1.02)) + flexR;

            // 3. Tactile 8D stereo drum-beat speaker waves:
            //    - Subtle low-opacity contour ridges locked 1:1 to broad sculpted velvet crests
            //    - Strictly bounded within each wing (rMax = 0.56 * xScale) so rings NEVER cross in the center
            //    - Ultra-quiet when paused (scaled by uPlayMix), waking up with punchy L/R drum kicks on playback!
            float px = 1.25 / max(400.0, uRes.y);
            float rMax = 0.56 * xScale;
            float envL = exp(-dLeft * 1.15) * leftZone;
            float envR = exp(-dRight * 1.10) * rightZone;

            // Tactile drum-kick speaker cone thump right at the left & right speaker rims
            float coneL = exp(-pow((dLeft - (0.14 + uLeftKick * 0.055)) / 0.11, 2.0)) * leftZone * uLeftKick * playBoost;
            float coneR = exp(-pow((dRight - (0.14 + uRightKick * 0.055)) / 0.11, 2.0)) * rightZone * uRightKick * playBoost;

            float waveEmboss = 0.0;
            float waveBloom = 0.0;
            float waveLines = 0.0;
            float crestW = 0.044 + uBass * 0.012;
            float troughW = 0.056;
            float activityVis = 0.12 + 0.88 * playBoost;
            float lineVis = 0.08 + 0.92 * playBoost;

            for (int k = 0; k < 4; k++) {
                float fk = float(k) / 4.0;

                // Left speaker wing (strictly masked by leftZone)
                float uL = fract(wp * 0.34 + fk);
                float rL = mix(0.06, rMax, pow(uL, 0.92)) + uLeftKick * 0.032 * (0.4 + 0.6 * uL);
                float lifeL = smoothstep(0.0, 0.14, uL) * (1.0 - smoothstep(0.58, 1.0, uL)) * leftZone;
                float diffL = dLeft - rL;

                float crestL = exp(-(diffL * diffL) / (2.0 * crestW * crestW));
                float troughL = exp(-((diffL + 0.058) * (diffL + 0.058)) / (2.0 * troughW * troughW));
                float ampL = (0.14 + uBass * 0.22 + uLeftKick * 0.24) * activityVis;
                waveEmboss += (crestL * 0.90 - troughL * 0.78) * lifeL * ampL;
                waveBloom += crestL * lifeL * (0.04 + uLeftKick * 0.14) * playBoost;

                float lineL = fineRing(dLeft, rL, px * 1.05);
                waveLines += lineL * lifeL * (0.045 + uBass * 0.055 + uLeftKick * 0.065) * lineVis;

                // Right speaker wing (strictly masked by rightZone)
                float uR = fract(wp * 0.36 + fk + 0.42);
                float rR = mix(0.06, rMax, pow(uR, 0.92)) + uRightKick * 0.035 * (0.4 + 0.6 * uR);
                float lifeR = smoothstep(0.0, 0.14, uR) * (1.0 - smoothstep(0.58, 1.0, uR)) * rightZone;
                float diffR = dRight - rR;

                float crestR = exp(-(diffR * diffR) / (2.0 * (crestW * 1.06) * (crestW * 1.06)));
                float troughR = exp(-((diffR + 0.062) * (diffR + 0.062)) / (2.0 * troughW * troughW));
                float ampR = (0.16 + uBass * 0.24 + uRightKick * 0.26) * activityVis;
                waveEmboss += (crestR * 1.00 - troughR * 0.70) * lifeR * ampR;
                waveBloom += crestR * lifeR * (0.08 + uRightKick * 0.20) * playBoost;

                float lineR = fineRing(dRight, rR, px * 1.08);
                waveLines += lineR * lifeR * (0.055 + uBass * 0.060 + uRightKick * 0.075) * lineVis;
            }

            // 4. Drum-beat triggered 8D left/right stereo shockwaves (never crossing center!)
            float pulseEmboss = 0.0;
            float pulseBloom = 0.0;
            float pulseFine = 0.0;
            for (int i = 0; i < 6; i++) {
                vec4 pd = uPulses[i];
                float age = pd.x;
                float amp = pd.y * playBoost;
                float side = pd.z; // -1.0 = Left drum, 0.0 = Stereo drop, +1.0 = Right drum
                if (amp < 0.01 || age < 0.0 || age > 1.65) continue;
                float life = age / 1.65;
                float fade = smoothstep(0.0, 0.06, age) * (1.0 - smoothstep(0.40, 1.0, life));
                float rWave = 0.06 + life * (rMax - 0.06);

                float wL = (side <= 0.1) ? ((side < -0.5) ? 1.0 : 0.85) : 0.18;
                float wR = (side >= -0.1) ? ((side > 0.5) ? 1.0 : 0.85) : 0.18;

                float dl = dLeft - rWave;
                float dr = dRight - rWave;
                float pCrestL = exp(-dl * dl / 0.0085) * leftZone * wL;
                float pCrestR = exp(-dr * dr / 0.0095) * rightZone * wR;
                float pTroughL = exp(-(dl + 0.062) * (dl + 0.062) / 0.011) * leftZone * wL;
                float pTroughR = exp(-(dr + 0.065) * (dr + 0.065) / 0.011) * rightZone * wR;

                pulseEmboss += (pCrestL - 0.70 * pTroughL) * fade * amp * 0.36;
                pulseEmboss += (pCrestR - 0.65 * pTroughR) * fade * amp * 0.40;
                pulseBloom += (pCrestL * 0.16 + pCrestR * 0.24) * fade * amp;

                pulseFine += fineRing(dLeft, rWave, px * 1.1) * leftZone * wL * fade * amp * 0.085;
                pulseFine += fineRing(dRight, rWave, px * 1.12) * rightZone * wR * fade * amp * 0.100;
            }

            float tonal = clamp(
                0.22 + dirSweep * 0.38 + subtleNoise * 0.10 +
                envR * (0.18 + uRightKick * 0.14 * playBoost) -
                envL * (0.20 - uLeftKick * 0.06 * playBoost) +
                (coneR * 0.22 - coneL * 0.14) +
                waveEmboss + pulseEmboss,
                0.0, 1.0
            );

            vec3 col = mix(uDarkCol, uMidCol, smoothstep(0.06, 0.58, tonal));
            col = mix(col, uLitCol, smoothstep(0.50, 0.96, tonal));

            // Soft 8D satin bloom surging gently on left & right drum kicks (muted when paused)
            float rightBloom = exp(-dRight * dRight * 1.85) * rightZone * (0.06 + (uBass * 0.12 + uRightKick * 0.18) * playBoost);
            float leftBloom = exp(-dLeft * dLeft * 2.0) * leftZone * (0.03 + uLeftKick * 0.14 * playBoost);
            col += uLitCol * (rightBloom * 0.48 + leftBloom * 0.38 + (coneL * 0.18 + coneR * 0.24) + waveBloom * 0.50 + pulseBloom * 0.55);

            // 5. Whisper-soft tonal contour filaments locked 1:1 to moving wave crests (low opacity, zero center overlap!)
            vec3 ringTint = mix(uLitCol, vec3(0.92, 0.95, 1.0), 0.18);
            col += ringTint * (waveLines + pulseFine);

            // 6. Iconic giant softly-blurred first-character lyric watermark centered behind active lyrics!
            if (uWatermarkAlpha > 0.004) {
                vec2 wmSpan = vec2(0.46 * uWatermarkScale, 0.46 * uWatermarkScale);
                vec2 wmUv = vec2(
                    (p.x / wmSpan.x) + 0.5,
                    0.5 - (p.y / wmSpan.y)
                );
                if (wmUv.x > 0.0 && wmUv.x < 1.0 && wmUv.y > 0.0 && wmUv.y < 1.0) {
                    float glyphA = texture(uWatermarkTex, wmUv).a;
                    vec3 wmDark = uDarkCol * 0.38;
                    col = mix(col, wmDark, glyphA * uWatermarkAlpha * 0.44);
                }
            }

            // Ultra-fine film dither to eliminate 8-bit gradient banding
            float dither = (hash21(gl_FragCoord.xy + fract(uTime)) - 0.5) / 255.0;
            col = clamp(col + dither, 0.0, 1.0);

            fragColor = vec4(col, 1.0);
        }
    """.trimIndent()

    override fun init() {
        program = GlUtils.linkProgram(vertSrc, fragSrc)
        val quad = floatArrayOf(
            -1f, -1f,
             1f, -1f,
            -1f,  1f,
             1f,  1f
        )
        val vaos = IntArray(1)
        GLES30.glGenVertexArrays(1, vaos, 0)
        vao = vaos[0]
        GLES30.glBindVertexArray(vao)
        vbo = GlUtils.createVbo(quad)
        GLES30.glBindBuffer(GLES30.GL_ARRAY_BUFFER, vbo)
        GLES30.glEnableVertexAttribArray(0)
        GLES30.glVertexAttribPointer(0, 2, GLES30.GL_FLOAT, false, 8, 0)
        GLES30.glBindVertexArray(0)

        watermarkTex = GlUtils.createTexture2D(linear = true, clamp = true)
        wmBitmap = Bitmap.createBitmap(WM_TEX_SIZE, WM_TEX_SIZE, Bitmap.Config.ARGB_8888)
        wmCanvas = Canvas(wmBitmap!!)
        GlUtils.uploadBitmap(watermarkTex, wmBitmap!!)
    }

    /**
     * Updates the giant softly-blurred center watermark glyph whenever the active lyric line changes.
     */
    fun updateLyricWatermark(lineKey: String, lineText: String) {
        if (lineKey == lastWatermarkKey) return
        lastWatermarkKey = lineKey
        val trimmed = lineText.trim()
        val firstCh = trimmed.firstOrNull { !it.isWhitespace() }?.toString()
        if (firstCh.isNullOrEmpty()) {
            hasWatermark = 0f
            return
        }
        val bmp = wmBitmap ?: return
        val canvas = wmCanvas ?: return
        canvas.drawColor(Color.TRANSPARENT, PorterDuff.Mode.CLEAR)

        wmPaint.reset()
        wmPaint.isAntiAlias = true
        wmPaint.color = Color.WHITE
        wmPaint.textAlign = Paint.Align.CENTER
        wmPaint.typeface = Typeface.create(Typeface.SERIF, Typeface.BOLD)
        wmPaint.textSize = 250f
        wmPaint.maskFilter = BlurMaskFilter(9.5f, BlurMaskFilter.Blur.NORMAL)

        val fm = wmPaint.fontMetrics
        val baseline = WM_TEX_SIZE * 0.5f - (fm.ascent + fm.descent) * 0.5f
        canvas.drawText(firstCh, WM_TEX_SIZE * 0.5f, baseline, wmPaint)
        GlUtils.uploadBitmap(watermarkTex, bmp)

        watermarkAge = 0f
        hasWatermark = 1f
    }

    override fun onCoverUpdated(bitmap: Bitmap?, palette: StagePalette) {
        val pr = palette.primaryR.coerceIn(0.05f, 1f)
        val pg = palette.primaryG.coerceIn(0.05f, 1f)
        val pb = palette.primaryB.coerceIn(0.05f, 1f)
        val ar = palette.accentR.coerceIn(0.05f, 1f)
        val ag = palette.accentG.coerceIn(0.05f, 1f)
        val ab = palette.accentB.coerceIn(0.05f, 1f)

        val pMax = max(pr, max(pg, pb))
        val pMin = min(pr, min(pg, pb))
        val sat = if (pMax > 0.01f) (pMax - pMin) / pMax else 0f

        val baseR: Float; val baseG: Float; val baseB: Float
        val hiR: Float; val hiG: Float; val hiB: Float
        if (sat < 0.15f) {
            // Signature rich royal indigo-violet for monochrome covers
            baseR = 0.21f; baseG = 0.19f; baseB = 0.50f
            hiR = 0.42f; hiG = 0.39f; hiB = 0.84f
        } else {
            // Monochromatic velvet saturation boost so every album cover yields deep, luscious color
            val avg = (pr + pg + pb) / 3f
            val sr = (avg + (pr - avg) * 1.42f).coerceIn(0.03f, 1f)
            val sg = (avg + (pg - avg) * 1.42f).coerceIn(0.03f, 1f)
            val sb = (avg + (pb - avg) * 1.42f).coerceIn(0.03f, 1f)
            val sMax = max(sr, max(sg, sb))
            val norm = 0.52f / max(0.24f, sMax)
            baseR = (sr * norm).coerceIn(0.06f, 0.64f)
            baseG = (sg * norm).coerceIn(0.06f, 0.56f)
            baseB = (sb * norm).coerceIn(0.08f, 0.66f)
            hiR = (baseR * 1.42f + ar * 0.18f + 0.05f).coerceIn(0.18f, 0.90f)
            hiG = (baseG * 1.38f + ag * 0.16f + 0.04f).coerceIn(0.16f, 0.82f)
            hiB = (baseB * 1.36f + ab * 0.16f + 0.05f).coerceIn(0.20f, 0.92f)
        }

        tgtDarkR = (baseR * 0.24f).coerceIn(0.025f, 0.16f)
        tgtDarkG = (baseG * 0.22f).coerceIn(0.025f, 0.14f)
        tgtDarkB = (baseB * 0.26f).coerceIn(0.04f, 0.20f)

        tgtMidR = baseR
        tgtMidG = baseG
        tgtMidB = baseB

        tgtLitR = hiR
        tgtLitG = hiG
        tgtLitB = hiB
    }

    private fun updatePulses(timeSec: Float, dt: Float, audio: FrameAudio) {
        for (i in 0 until PULSE_SLOTS) {
            val off = i * 4
            if (pulseData[off + 1] > 0.005f) {
                pulseData[off] += dt
                if (pulseData[off] > 1.65f) {
                    pulseData[off] = 99f
                    pulseData[off + 1] = 0f
                }
            }
        }
        val bassRise = audio.bass - prevBass
        prevBass = prevBass * 0.76f + audio.bass * 0.24f
        val hit = audio.playing && ((audio.beat > 0.20f) || (audio.bass > 0.22f && bassRise > 0.025f))
        val cooldown = if (audio.bass > 0.48f) 0.26f else 0.38f
        if (hit && (timeSec - lastPulseTime) > cooldown) {
            lastPulseTime = timeSec
            val off = pulseCursor * 4
            val strongDrop = audio.beat > 0.46f || (audio.bass > 0.58f && bassRise > 0.05f)
            val chosenSide = if (strongDrop) 0f else {
                sideToggle = -sideToggle
                sideToggle
            }
            val kickAmp = (0.55f + audio.bass * 0.75f + audio.beat * 0.50f).coerceIn(0.50f, 1.50f)
            pulseData[off] = 0f
            pulseData[off + 1] = kickAmp
            pulseData[off + 2] = chosenSide
            pulseData[off + 3] = 0f
            pulseCursor = (pulseCursor + 1) % PULSE_SLOTS

            // Tactile immediate speaker drum kick on the hit side(s)
            if (chosenSide <= 0.1f) leftKick = max(leftKick, (kickAmp * 0.85f).coerceIn(0f, 1.25f))
            if (chosenSide >= -0.1f) rightKick = max(rightKick, (kickAmp * 0.85f).coerceIn(0f, 1.25f))
        }
    }

    override fun render(
        viewMat: FloatArray,
        projMat: FloatArray,
        viewProjMat: FloatArray,
        camPos: FloatArray,
        timeSec: Float,
        dt: Float,
        audio: FrameAudio
    ) {
        if (program == 0) return

        val palLerp = (1f - exp(-2.8f * dt)).coerceIn(0.01f, 0.35f)
        curDarkR += (tgtDarkR - curDarkR) * palLerp
        curDarkG += (tgtDarkG - curDarkG) * palLerp
        curDarkB += (tgtDarkB - curDarkB) * palLerp
        curMidR += (tgtMidR - curMidR) * palLerp
        curMidG += (tgtMidG - curMidG) * palLerp
        curMidB += (tgtMidB - curMidB) * palLerp
        curLitR += (tgtLitR - curLitR) * palLerp
        curLitG += (tgtLitG - curLitG) * palLerp
        curLitB += (tgtLitB - curLitB) * palLerp

        // Fast rhythmic attack, velvety decay so concentric bands visibly groove with the beat
        val attack = (1f - exp(-15.0f * dt)).coerceIn(0.06f, 0.70f)
        val decay = (1f - exp(-5.0f * dt)).coerceIn(0.02f, 0.35f)
        smoothBass += (audio.bass - smoothBass) * (if (audio.bass > smoothBass) attack else decay)
        smoothMid += (audio.mid - smoothMid) * (if (audio.mid > smoothMid) attack else decay)
        smoothTreble += (audio.treble - smoothTreble) * (if (audio.treble > smoothTreble) attack else decay)
        smoothEnergy += (audio.energy - smoothEnergy) * decay
        smoothBeat += (audio.beat - smoothBeat) * (if (audio.beat > smoothBeat) attack else decay)

        // Smooth playback activity gate (very quiet & calm when paused, punchy L/R drum kicks when playing)
        val playTarget = if (audio.playing) 1f else 0f
        smoothPlayMix += (playTarget - smoothPlayMix) * (1f - exp(-4.2f * dt)).coerceIn(0.02f, 0.35f)

        val kickDecay = exp(-7.2f * dt)
        leftKick *= kickDecay
        rightKick *= kickDecay
        if (audio.playing) {
            val stereoPan = kotlin.math.sin(timeSec * 0.48f)
            val lTarget = (smoothBass * 0.42f + smoothBeat * 0.52f) * (0.62f + 0.38f * (0.5f - 0.5f * stereoPan))
            val rTarget = (smoothBass * 0.42f + smoothBeat * 0.52f) * (0.62f + 0.38f * (0.5f + 0.5f * stereoPan))
            if (lTarget > leftKick) leftKick += (lTarget - leftKick) * 0.55f
            if (rTarget > rightKick) rightKick += (rTarget - rightKick) * 0.55f
        }

        updatePulses(timeSec, dt, audio)

        flowPhase += dt * (if (audio.playing) (0.62f + smoothEnergy * 0.52f) else 0.08f)
        wavePhase += dt * (if (audio.playing) (0.58f + smoothBass * 1.15f + smoothBeat * 0.95f + smoothMid * 0.28f) else 0.04f)

        // Smooth fade-in then gradual atmospheric dissolve for the giant center lyric watermark
        if (hasWatermark > 0.5f) {
            watermarkAge = (watermarkAge + dt).coerceAtMost(12f)
        }
        val wmFadeIn = (watermarkAge / 0.32f).coerceIn(0f, 1f)
        val wmFadeOut = (1f - ((watermarkAge - 1.1f) / 3.4f).coerceIn(0f, 1f))
        val wmAlpha = hasWatermark * wmFadeIn * (0.28f + 0.72f * wmFadeOut)
        val wmScale = 0.94f + (1f - wmFadeOut) * 0.14f + smoothBass * 0.04f

        val vp = IntArray(4)
        GLES30.glGetIntegerv(GLES30.GL_VIEWPORT, vp, 0)

        GLES30.glDisable(GLES30.GL_DEPTH_TEST)
        GLES30.glDepthMask(false)
        GLES30.glDisable(GLES30.GL_BLEND)

        GLES30.glUseProgram(program)
        GLES30.glUniform2f(GLES30.glGetUniformLocation(program, "uRes"), max(1, vp[2]).toFloat(), max(1, vp[3]).toFloat())
        GLES30.glUniform1f(GLES30.glGetUniformLocation(program, "uTime"), timeSec)
        GLES30.glUniform1f(GLES30.glGetUniformLocation(program, "uFlow"), flowPhase)
        GLES30.glUniform1f(GLES30.glGetUniformLocation(program, "uWavePhase"), wavePhase)
        GLES30.glUniform1f(GLES30.glGetUniformLocation(program, "uBass"), smoothBass)
        GLES30.glUniform1f(GLES30.glGetUniformLocation(program, "uMid"), smoothMid)
        GLES30.glUniform1f(GLES30.glGetUniformLocation(program, "uTreble"), smoothTreble)
        GLES30.glUniform1f(GLES30.glGetUniformLocation(program, "uEnergy"), smoothEnergy)
        GLES30.glUniform1f(GLES30.glGetUniformLocation(program, "uBeat"), smoothBeat)
        GLES30.glUniform1f(GLES30.glGetUniformLocation(program, "uPlayMix"), smoothPlayMix)
        GLES30.glUniform1f(GLES30.glGetUniformLocation(program, "uLeftKick"), leftKick)
        GLES30.glUniform1f(GLES30.glGetUniformLocation(program, "uRightKick"), rightKick)
        GLES30.glUniform2f(
            GLES30.glGetUniformLocation(program, "uParallax"),
            (camPos[0] / 8.0f).coerceIn(-1f, 1f),
            (camPos[1] / 8.0f).coerceIn(-1f, 1f)
        )
        GLES30.glUniform3f(GLES30.glGetUniformLocation(program, "uDarkCol"), curDarkR, curDarkG, curDarkB)
        GLES30.glUniform3f(GLES30.glGetUniformLocation(program, "uMidCol"), curMidR, curMidG, curMidB)
        GLES30.glUniform3f(GLES30.glGetUniformLocation(program, "uLitCol"), curLitR, curLitG, curLitB)
        GLES30.glUniform4fv(GLES30.glGetUniformLocation(program, "uPulses"), PULSE_SLOTS, pulseData, 0)
        GLES30.glActiveTexture(GLES30.GL_TEXTURE0)
        GLES30.glBindTexture(GLES30.GL_TEXTURE_2D, watermarkTex)
        GLES30.glUniform1i(GLES30.glGetUniformLocation(program, "uWatermarkTex"), 0)
        GLES30.glUniform1f(GLES30.glGetUniformLocation(program, "uWatermarkAlpha"), wmAlpha)
        GLES30.glUniform1f(GLES30.glGetUniformLocation(program, "uWatermarkScale"), wmScale)

        GLES30.glBindVertexArray(vao)
        GLES30.glDrawArrays(GLES30.GL_TRIANGLE_STRIP, 0, 4)
        GLES30.glBindVertexArray(0)
        GLES30.glDepthMask(true)
    }

    override fun dispose() {
        if (watermarkTex != 0) GLES30.glDeleteTextures(1, intArrayOf(watermarkTex), 0)
        if (vao != 0) GLES30.glDeleteVertexArrays(1, intArrayOf(vao), 0)
        if (vbo != 0) GLES30.glDeleteBuffers(1, intArrayOf(vbo), 0)
        if (program != 0) GLES30.glDeleteProgram(program)
        wmBitmap?.recycle()
        wmBitmap = null
        wmCanvas = null
    }
}
