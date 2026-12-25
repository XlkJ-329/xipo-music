package icu.xinbio.xipo.music.gl

import android.graphics.Bitmap
import android.opengl.GLES30
import android.opengl.Matrix
import java.nio.ByteBuffer
import java.nio.ByteOrder
import java.nio.FloatBuffer
import kotlin.math.cos
import kotlin.math.exp
import kotlin.math.max
import kotlin.math.min
import kotlin.math.pow
import kotlin.math.sin
import kotlin.random.Random

/**
 * Pure 1:1 Native OpenGL ES 3.0 Port of Ajin's "音域回响 · Sonic Topography"
 * with expanded wide bottom terrain coverage:
 *  1. Wide 228-unit GPU-instanced micro-pillar field with etched bevel top edges, Simplex noise flow,
 *     8-band frequency sculpting, presence/brilliance sparkles, and radial horizon fog.
 *  2. 10 simultaneous kick/snare/meteor expanding radial shockwave ripples (colored + white).
 *  3. 80 rotating 3D floating cubes drifting & pulsing above the terrain.
 *  4. 20 falling meteors + 200 glowing trail spark cubes triggering shockwaves on terrain impact.
 */
class SonicTopographyStage(private val qualityGrid: Int = 156) : NativeGlStage {

    override val cameraConfig = StageCameraConfig(
        targetX = 0f, targetY = -0.35f, targetZ = -6.2f,
        defaultYaw = 0f, defaultPitch = 0.28f, defaultDistance = 22.2f,
        minPitch = 0.05f, maxPitch = 1.25f,
        minDistance = 11.0f, maxDistance = 40.0f,
        lyricsX = 0f, lyricsY = 2.05f, lyricsZ = -6.2f, lyricsScale = 0.92f
    )

    companion object {
        private const val RIPPLE_MAX = 10
        private const val RIPPLE_LIFETIME = 4.8f
        private const val RIPPLE_FADE_START = 2.1f
        private const val FLOATING_COUNT = 80
        private const val METEOR_MAX = 20
        private const val TRAIL_MAX = 200
        private const val TERRAIN_SIZE = 228f
    }

    private val gridSize = qualityGrid.coerceIn(124, 176)
    private val terrainInstances = gridSize * gridSize
    private val spacing = TERRAIN_SIZE / gridSize
    private val boxWidth = spacing * (0.9f / 1.05f)

    private var terrainProg = 0
    private var cubeProg = 0
    private var starProg = 0

    private var cubeVao = 0
    private var cubeVbo = 0
    private var cubeIbo = 0
    private var starVao = 0
    private var starVbo = 0
    private val starCount = 1900

    private data class Ripple(var x: Float = 0f, var z: Float = 0f, var start: Float = -100f, var strength: Float = 0f, var white: Boolean = false)
    private data class FloatingCube(val x: Float, val y: Float, val z: Float, val baseScale: Float, val phase: Float, val rotSpeed: Float)
    private data class Meteor(var active: Boolean = false, var x: Float = 0f, var y: Float = -1000f, var z: Float = 0f, var speed: Float = 1f, var strength: Float = 0.5f)
    private data class Trail(var active: Boolean = false, var x: Float = 0f, var y: Float = -1000f, var z: Float = 0f, var vx: Float = 0f, var vy: Float = 0f, var vz: Float = 0f, var life: Float = 0f, var maxLife: Float = 1f, var scale: Float = 0.5f)

    private val ripples = Array(RIPPLE_MAX) { Ripple() }
    private var rippleIdx = 0
    private val rippleUniforms = FloatArray(RIPPLE_MAX * 4)

    private val floatingCubes = ArrayList<FloatingCube>(FLOATING_COUNT)
    private val meteors = Array(METEOR_MAX) { Meteor() }
    private var meteorIdx = 0
    private var lastMeteorAt = -10f
    private val trails = Array(TRAIL_MAX) { Trail() }
    private var trailIdx = 0

    private var sSubBass = 0f; private var sBass = 0f; private var sLowMid = 0f; private var sMid = 0f
    private var sHighMid = 0f; private var sPresence = 0f; private var sBrilliance = 0f; private var sAir = 0f
    private var sEnergy = 0f; private var sKickEnv = 0f; private var sFloatingPulse = 0f
    private var prevLowEnergy = 0f
    private var lastKickActive = false
    private var lastSnareActive = false
    private var wasPlaying = false
    private var playPresence = 0f
    private var sonicTime = 0f
    private var autoYawDeg = 0f

    // Exact Ajin default colors in linear space (#05070c / #0066ff / #ff3c19 / #33e6ff)
    private val base1 = floatArrayOf(0.012f, 0.018f, 0.036f)
    private val base2 = floatArrayOf(0.042f, 0.068f, 0.118f)
    private val coolCore = floatArrayOf(0.04f, 0.36f, 0.98f)
    private val coolEdge = floatArrayOf(0.02f, 0.18f, 0.54f)
    private val warmCore = floatArrayOf(0.98f, 0.25f, 0.09f)
    private val warmEdge = floatArrayOf(0.56f, 0.14f, 0.05f)
    private val rippleCol = floatArrayOf(0.20f, 0.90f, 1.0f)

    private val tgtBase1 = base1.copyOf()
    private val tgtBase2 = base2.copyOf()
    private val tgtCoolCore = coolCore.copyOf()
    private val tgtCoolEdge = coolEdge.copyOf()
    private val tgtWarmCore = warmCore.copyOf()
    private val tgtWarmEdge = warmEdge.copyOf()
    private val tgtRippleCol = rippleCol.copyOf()

    private val rootModelMat = FloatArray(16)
    private val tempModelMat = FloatArray(16)
    private val mvpMat = FloatArray(16)
    private val mvMat = FloatArray(16)

    private val dynVaoIds = IntArray(1)
    private var dynCubeVao = 0
    private var dynInstVbo = 0
    private val maxDynInstances = FLOATING_COUNT + METEOR_MAX + TRAIL_MAX
    private val dynData = FloatArray(maxDynInstances * 12)
    private val dynBuf: FloatBuffer = ByteBuffer.allocateDirect(dynData.size * 4).order(ByteOrder.nativeOrder()).asFloatBuffer()

    override fun init() {
        val rnd = Random(2026)
        floatingCubes.clear()
        for (i in 0 until FLOATING_COUNT) {
            val ring = i.toFloat() / FLOATING_COUNT
            val angle = ring * 6.28318f * 5.0f + sin(i * 12.9898f) * 0.7f
            val radius = 18f + ((i * 37) % 72)
            val height = 7f + ((i * 17) % 21)
            floatingCubes.add(
                FloatingCube(
                    x = cos(angle) * radius,
                    y = height.toFloat(),
                    z = sin(angle) * radius,
                    baseScale = 0.75f + ((i * 11) % 9) * 0.055f,
                    phase = i * 0.73f,
                    rotSpeed = 0.18f + ((i * 7) % 10) * 0.035f
                )
            )
        }

        val h = 0.5f
        val cubeVerts = floatArrayOf(
            // Top (+Y)
            -h,  h, -h,  0f,  1f,  0f,  0f, 0f,
             h,  h, -h,  0f,  1f,  0f,  1f, 0f,
             h,  h,  h,  0f,  1f,  0f,  1f, 1f,
            -h,  h,  h,  0f,  1f,  0f,  0f, 1f,
            // Bottom (-Y)
            -h, -h,  h,  0f, -1f,  0f,  0f, 0f,
             h, -h,  h,  0f, -1f,  0f,  1f, 0f,
             h, -h, -h,  0f, -1f,  0f,  1f, 1f,
            -h, -h, -h,  0f, -1f,  0f,  0f, 1f,
            // Front (+Z)
            -h, -h,  h,  0f,  0f,  1f,  0f, 0f,
             h, -h,  h,  0f,  0f,  1f,  1f, 0f,
             h,  h,  h,  0f,  0f,  1f,  1f, 1f,
            -h,  h,  h,  0f,  0f,  1f,  0f, 1f,
            // Back (-Z)
             h, -h, -h,  0f,  0f, -1f,  0f, 0f,
            -h, -h, -h,  0f,  0f, -1f,  1f, 0f,
            -h,  h, -h,  0f,  0f, -1f,  1f, 1f,
             h,  h, -h,  0f,  0f, -1f,  0f, 1f,
            // Right (+X)
             h, -h,  h,  1f,  0f,  0f,  0f, 0f,
             h, -h, -h,  1f,  0f,  0f,  1f, 0f,
             h,  h, -h,  1f,  0f,  0f,  1f, 1f,
             h,  h,  h,  1f,  0f,  0f,  0f, 1f,
            // Left (-X)
            -h, -h, -h, -1f,  0f,  0f,  0f, 0f,
            -h, -h,  h, -1f,  0f,  0f,  1f, 0f,
            -h,  h,  h, -1f,  0f,  0f,  1f, 1f,
            -h,  h, -h, -1f,  0f,  0f,  0f, 1f
        )
        val cubeIdx = IntArray(36)
        for (f in 0 until 6) {
            val base = f * 4
            cubeIdx[f * 6 + 0] = base
            cubeIdx[f * 6 + 1] = base + 2
            cubeIdx[f * 6 + 2] = base + 1
            cubeIdx[f * 6 + 3] = base
            cubeIdx[f * 6 + 4] = base + 3
            cubeIdx[f * 6 + 5] = base + 2
        }

        val vaos = IntArray(2)
        GLES30.glGenVertexArrays(2, vaos, 0)
        cubeVao = vaos[0]; starVao = vaos[1]

        cubeVbo = GlUtils.createVbo(cubeVerts)
        cubeIbo = GlUtils.createIbo(cubeIdx)

        GLES30.glBindVertexArray(cubeVao)
        GLES30.glBindBuffer(GLES30.GL_ARRAY_BUFFER, cubeVbo)
        GLES30.glBindBuffer(GLES30.GL_ELEMENT_ARRAY_BUFFER, cubeIbo)
        GLES30.glEnableVertexAttribArray(0); GLES30.glVertexAttribPointer(0, 3, GLES30.GL_FLOAT, false, 32, 0)
        GLES30.glEnableVertexAttribArray(1); GLES30.glVertexAttribPointer(1, 3, GLES30.GL_FLOAT, false, 32, 12)
        GLES30.glEnableVertexAttribArray(2); GLES30.glVertexAttribPointer(2, 2, GLES30.GL_FLOAT, false, 32, 24)
        GLES30.glBindVertexArray(0)

        GLES30.glGenVertexArrays(1, dynVaoIds, 0)
        dynCubeVao = dynVaoIds[0]
        val vboIds = IntArray(1)
        GLES30.glGenBuffers(1, vboIds, 0)
        dynInstVbo = vboIds[0]
        GLES30.glBindBuffer(GLES30.GL_ARRAY_BUFFER, dynInstVbo)
        GLES30.glBufferData(GLES30.GL_ARRAY_BUFFER, dynData.size * 4, null, GLES30.GL_DYNAMIC_DRAW)

        GLES30.glBindVertexArray(dynCubeVao)
        GLES30.glBindBuffer(GLES30.GL_ARRAY_BUFFER, cubeVbo)
        GLES30.glBindBuffer(GLES30.GL_ELEMENT_ARRAY_BUFFER, cubeIbo)
        GLES30.glEnableVertexAttribArray(0); GLES30.glVertexAttribPointer(0, 3, GLES30.GL_FLOAT, false, 32, 0)
        GLES30.glEnableVertexAttribArray(1); GLES30.glVertexAttribPointer(1, 3, GLES30.GL_FLOAT, false, 32, 12)
        GLES30.glEnableVertexAttribArray(2); GLES30.glVertexAttribPointer(2, 2, GLES30.GL_FLOAT, false, 32, 24)

        GLES30.glBindBuffer(GLES30.GL_ARRAY_BUFFER, dynInstVbo)
        GLES30.glEnableVertexAttribArray(3); GLES30.glVertexAttribPointer(3, 4, GLES30.GL_FLOAT, false, 48, 0); GLES30.glVertexAttribDivisor(3, 1)
        GLES30.glEnableVertexAttribArray(4); GLES30.glVertexAttribPointer(4, 4, GLES30.GL_FLOAT, false, 48, 16); GLES30.glVertexAttribDivisor(4, 1)
        GLES30.glEnableVertexAttribArray(5); GLES30.glVertexAttribPointer(5, 4, GLES30.GL_FLOAT, false, 48, 32); GLES30.glVertexAttribDivisor(5, 1)
        GLES30.glBindVertexArray(0)

        // Crisp cosmic starfield backdrop (pure deep-space stars, zero artificial sky wash)
        val sVerts = FloatArray(starCount * 5)
        var si = 0
        for (i in 0 until starCount) {
            val theta = rnd.nextFloat() * 6.28318f
            val rad = 14f + rnd.nextFloat() * 48f
            sVerts[si++] = cos(theta) * rad
            sVerts[si++] = -4f + rnd.nextFloat() * 32f
            sVerts[si++] = sin(theta) * rad - 4f
            sVerts[si++] = rnd.nextFloat() * 6.28318f
            sVerts[si++] = 0.65f + rnd.nextFloat() * 1.45f
        }
        GLES30.glBindVertexArray(starVao)
        starVbo = GlUtils.createVbo(sVerts)
        GLES30.glBindBuffer(GLES30.GL_ARRAY_BUFFER, starVbo)
        GLES30.glEnableVertexAttribArray(0); GLES30.glVertexAttribPointer(0, 3, GLES30.GL_FLOAT, false, 20, 0)
        GLES30.glEnableVertexAttribArray(1); GLES30.glVertexAttribPointer(1, 1, GLES30.GL_FLOAT, false, 20, 12)
        GLES30.glEnableVertexAttribArray(2); GLES30.glVertexAttribPointer(2, 1, GLES30.GL_FLOAT, false, 20, 16)
        GLES30.glBindVertexArray(0)

        // Shader 1: Exact Ajin Sonic Topography Terrain Shader (expanded wide 228-unit coverage)
        terrainProg = GlUtils.linkProgram(
            """
            #version 300 es
            layout(location = 0) in vec3 aPos;
            layout(location = 1) in vec3 aNormal;
            layout(location = 2) in vec2 aUv;

            uniform mat4 uMvp;
            uniform float uGridSize;
            uniform float uSpacing;
            uniform float uBoxWidth;
            uniform float uTime;
            uniform float uSubBass;
            uniform float uBass;
            uniform float uLowMid;
            uniform float uMid;
            uniform float uHighMid;
            uniform float uSmoothness;
            uniform float uDensity;
            uniform float uEnergy;
            uniform float uAmplitude;
            uniform vec4 uRipples[10];

            out vec2 vUv;
            out float vElevation;
            out float vDistance;
            out vec2 vRippleAnim;
            out vec3 vNormal;
            out float vRelativeY;
            out vec2 vInstancePos;

            vec3 mod289(vec3 x){ return x - floor(x * (1.0 / 289.0)) * 289.0; }
            vec2 mod289(vec2 x){ return x - floor(x * (1.0 / 289.0)) * 289.0; }
            vec3 permute(vec3 x){ return mod289(((x * 34.0) + 1.0) * x); }
            float snoise(vec2 v){
                const vec4 C = vec4(0.211324865405187, 0.366025403784439, -0.577350269189626, 0.024390243902439);
                vec2 i = floor(v + dot(v, C.yy));
                vec2 x0 = v - i + dot(i, C.xx);
                vec2 i1 = (x0.x > x0.y) ? vec2(1.0, 0.0) : vec2(0.0, 1.0);
                vec4 x12 = x0.xyxy + C.xxzz;
                x12.xy -= i1;
                i = mod289(i);
                vec3 p = permute(permute(i.y + vec3(0.0, i1.y, 1.0)) + i.x + vec3(0.0, i1.x, 1.0));
                vec3 m = max(0.5 - vec3(dot(x0, x0), dot(x12.xy, x12.xy), dot(x12.zw, x12.zw)), 0.0);
                m = m * m; m = m * m;
                vec3 x = 2.0 * fract(p * C.www) - 1.0;
                vec3 h = abs(x) - 0.5;
                vec3 ox = floor(x + 0.5);
                vec3 a0 = x - ox;
                m *= 1.79284291400159 - 0.85373472095314 * (a0 * a0 + h * h);
                vec3 g;
                g.x = a0.x * x0.x + h.x * x0.y;
                g.yz = a0.yz * x12.xz + h.yz * x12.yw;
                return 130.0 * dot(m, g);
            }
            float random(vec2 st){ return fract(sin(dot(st.xy, vec2(12.9898, 78.233))) * 43758.5453123); }

            void main() {
                int id = gl_InstanceID;
                int g = int(uGridSize);
                int ix = id / g;
                int iz = id % g;
                float halfSpan = (uGridSize * uSpacing) * 0.5;
                vec2 pos2D = vec2(float(ix) * uSpacing - halfSpan, float(iz) * uSpacing - halfSpan);

                vUv = aUv;
                vNormal = aNormal;
                vInstancePos = pos2D;
                float centerDist = length(pos2D);
                vDistance = centerDist;

                float rnd = random(pos2D);
                vec2 movingPos = pos2D * 0.042 + vec2(uTime * 0.1, uTime * 0.05);
                float baseNoise = (snoise(movingPos) + 1.0) * 0.5;
                float wave = sin(pos2D.x * 0.12 + pos2D.y * 0.08 - uTime * 0.6) * 0.5 + 0.5;
                float globalFalloff = smoothstep(106.0, 52.0, centerDist);
                // Pure Ajin sonic-topography formula scaled uniformly (1.36x) to match the 228-unit wide base
                float idleElevation = mix(baseNoise, wave, uSmoothness * 0.5 + 0.2) * 1.08 * globalFalloff;

                float subRegion = smoothstep(36.0, 0.0, centerDist);
                float subLift = uSubBass * subRegion * 6.8;
                float bassNoise = snoise(pos2D * 0.075 - vec2(0.0, uTime * 0.2));
                float bassRegion = smoothstep(50.0, 6.0, centerDist + bassNoise * 7.0);
                float bassLift = uBass * bassRegion * smoothstep(0.0, 1.0, rnd + uDensity * 0.5) * 5.4;
                float lowMidNoise = snoise(pos2D * 0.040 + vec2(uTime * 0.1, 0.0));
                float lowMidLift = uLowMid * (lowMidNoise * 0.5 + 0.5) * 3.4;
                float riverFlow = sin(pos2D.x * 0.15 + pos2D.y * 0.15 + snoise(pos2D * 0.075) * 2.0 - uTime * 2.0);
                float midLift = uMid * max(0.0, riverFlow) * 4.1;
                float highMidRegion = smoothstep(14.0, 64.0, centerDist);
                float highMidLift = (fract(rnd * 13.3) > 0.80) ? (uHighMid * highMidRegion * fract(rnd * 7.7) * 3.4) : 0.0;

                float audioElevation = subLift + bassLift + lowMidLift + midLift + highMidLift;
                if (rnd > 0.986) audioElevation += uEnergy * 5.0;
                audioElevation *= globalFalloff;
                audioElevation = max(0.0, audioElevation - 0.10) * uAmplitude;

                float elevation = idleElevation + audioElevation;
                float rippleElevation = 0.0;
                float rippleNormal = 0.0;
                float rippleWhite = 0.0;
                for (int i = 0; i < 10; i++) {
                    vec4 rd = uRipples[i];
                    if (rd.w != 0.0) {
                        float strength = abs(rd.w);
                        bool whiteRipple = rd.w < 0.0;
                        float dist = length(pos2D - rd.xy);
                        float timeSince = uTime - rd.z;
                        float curSpeed = whiteRipple ? 24.0 : 18.0;
                        float curWidth = whiteRipple ? 2.8 : 9.2;
                        float curFadeDist = whiteRipple ? 36.0 : 62.0;
                        float elevScale = whiteRipple ? 1.55 : 3.85;
                        float waveRadius = timeSince * curSpeed;
                        float d = dist - waveRadius;
                        float rippleWave = exp(-d * d / curWidth);
                        float fade = exp(-waveRadius / curFadeDist);
                        float lifeFade = 1.0 - smoothstep(2.10, 4.80, timeSince);
                        float rPulse = rippleWave * fade * lifeFade * strength;
                        rippleElevation += rPulse * elevScale;
                        if (whiteRipple) rippleWhite += rPulse; else rippleNormal += rPulse;
                    }
                }
                elevation += rippleElevation;
                vRippleAnim = vec2(clamp(rippleNormal, 0.0, 1.0), clamp(rippleWhite, 0.0, 1.0));
                vElevation = elevation;

                float yPos = aPos.y + 0.5;
                vRelativeY = yPos;
                float totalHeight = 1.0 + elevation;
                vec3 localPos = vec3(
                    pos2D.x + aPos.x * uBoxWidth,
                    yPos * totalHeight,
                    pos2D.y + aPos.z * uBoxWidth
                );
                gl_Position = uMvp * vec4(localPos, 1.0);
            }
            """.trimIndent(),
            """
            #version 300 es
            precision highp float;
            uniform float uTime;
            uniform float uPresence;
            uniform float uBrilliance;
            uniform float uAir;
            uniform float uWarmth;
            uniform float uBrightness;
            uniform float uSharpness;
            uniform vec3 uBaseColor1;
            uniform vec3 uBaseColor2;
            uniform vec3 uFogColor;
            uniform vec3 uCoolCore;
            uniform vec3 uCoolEdge;
            uniform vec3 uWarmCore;
            uniform vec3 uWarmEdge;
            uniform vec3 uRippleColor;
            uniform float uGlowIntensity;

            in vec2 vUv;
            in float vElevation;
            in float vDistance;
            in vec2 vRippleAnim;
            in vec3 vNormal;
            in float vRelativeY;
            in vec2 vInstancePos;
            out vec4 fragColor;

            float random(vec2 st){ return fract(sin(dot(st.xy, vec2(12.9898, 78.233))) * 43758.5453123); }

            void main() {
                float alphaFade = 1.0 - smoothstep(78.0, 108.0, vDistance);
                if (alphaFade < 0.01) discard;

                bool isTop = vNormal.y > 0.5;
                float distFromTop = 1.0 - vRelativeY;
                float rnd = random(vInstancePos);
                float centerDist = length(vInstancePos);
                float normElevation = clamp(vElevation / 10.8, 0.0, 1.0);

                // Exact Ajin color blending: obsidian base -> coolCore/coolEdge -> warmCore/warmEdge -> luminous ripple ring
                float warmBlend = smoothstep(0.0, 1.0, uWarmth * 1.45 + (0.48 - centerDist / 112.0));
                vec3 zoneCore = mix(uCoolCore, uWarmCore, warmBlend);
                vec3 zoneEdge = mix(uCoolEdge, uWarmEdge, warmBlend);
                vec3 targetGlow = mix(zoneCore, zoneEdge, fract(rnd * 11.0));
                float distFade = 1.0 - smoothstep(72.0, 110.0, centerDist);
                vec3 brightCool = mix(uCoolCore, vec3(1.0), 0.24);
                targetGlow = mix(targetGlow, brightCool, uBrightness * 0.55);

                vec3 currentGlow = mix(uBaseColor2, targetGlow, normElevation) * uGlowIntensity * distFade;
                currentGlow = mix(currentGlow, uRippleColor, clamp(vRippleAnim.x * 0.84, 0.0, 0.74));
                currentGlow = mix(currentGlow, vec3(1.0), vRippleAnim.y);
                vec3 bodyColor = mix(uBaseColor1, uBaseColor2, vRelativeY * distFade);

                vec3 finalColor;
                if (isTop) {
                    float topIntensity = smoothstep(0.0, 0.40, normElevation);
                    float twinkleDistFalloff = smoothstep(84.0, 42.0, centerDist);
                    float twinkleMul = mix(twinkleDistFalloff, 1.0, smoothstep(0.01, 0.1, normElevation));
                    if (fract(rnd * 31.0) > 0.95 && normElevation < 0.1) topIntensity += uAir * 2.0 * twinkleMul;
                    finalColor = mix(uBaseColor2, currentGlow, topIntensity);

                    float edgeX = smoothstep(0.055, 0.01, vUv.x) + smoothstep(0.945, 0.99, vUv.x);
                    float edgeY = smoothstep(0.055, 0.01, vUv.y) + smoothstep(0.945, 0.99, vUv.y);
                    float edge = min(edgeX + edgeY, 1.0);
                    finalColor += currentGlow * edge * 0.78 * (topIntensity + 0.30);

                    float flashChance = smoothstep(0.3, 1.0, uPresence);
                    if (fract(rnd * 53.0) > 0.98 - flashChance * 0.10) {
                        float flashSync = sin(uTime * 40.0 + rnd * 100.0) * 0.5 + 0.5;
                        finalColor += mix(vec3(1.0), vec3(0.5, 1.0, 1.0), rnd) * flashSync * uPresence * (1.0 + uSharpness * 1.8) * twinkleMul;
                    }
                    if (edge > 0.5 && fract(rnd * 89.0 + uTime * 2.0) > 0.982) {
                        finalColor += vec3(1.0) * uBrilliance * 2.6 * twinkleMul;
                    }
                } else {
                    float verticalFalloff = mix(1.0, 3.0, uSharpness);
                    float sideGlow = smoothstep(0.50 / verticalFalloff, 0.0, distFromTop) * normElevation;
                    if (normElevation < 0.02) sideGlow = 0.0;
                    finalColor = mix(bodyColor, currentGlow, sideGlow * 1.45);
                    float rimGlow = smoothstep(0.035, 0.0, distFromTop) * normElevation;
                    finalColor += currentGlow * rimGlow * 0.95;
                }

                finalColor += uRippleColor * vRippleAnim.x * 0.86;
                finalColor += vec3(1.0) * vRippleAnim.y * 1.15;

                float aerialFog = smoothstep(46.0, 96.0, vDistance);
                vec3 atm = mix(uBaseColor1, uBaseColor2, 0.40);
                finalColor = mix(finalColor, atm, aerialFog * 0.35);

                float alphaBlend = 1.0 - alphaFade;
                finalColor = mix(finalColor, uFogColor, alphaBlend * 0.45);
                float peakMax = max(finalColor.r, max(finalColor.g, finalColor.b));
                if (peakMax > 1.25) {
                    finalColor *= (1.25 / peakMax);
                }
                fragColor = vec4(finalColor, alphaFade);
            }
            """.trimIndent()
        )

        cubeProg = GlUtils.linkProgram(
            """
            #version 300 es
            layout(location = 0) in vec3 aPos;
            layout(location = 1) in vec3 aNormal;
            layout(location = 2) in vec2 aUv;
            layout(location = 3) in vec4 aInstPosScale;
            layout(location = 4) in vec4 aInstRotType;
            layout(location = 5) in vec4 aInstColor;
            uniform mat4 uMvp;
            out vec2 vUv;
            out vec3 vNormal;
            out vec4 vColor;
            out float vType;
            mat3 rotXYZ(vec3 r) {
                float cx = cos(r.x), sx = sin(r.x);
                float cy = cos(r.y), sy = sin(r.y);
                float cz = cos(r.z), sz = sin(r.z);
                mat3 rx = mat3(1,0,0, 0,cx,-sx, 0,sx,cx);
                mat3 ry = mat3(cy,0,sy, 0,1,0, -sy,0,cy);
                mat3 rz = mat3(cz,-sz,0, sz,cz,0, 0,0,1);
                return rz * ry * rx;
            }
            void main() {
                vUv = aUv;
                vColor = aInstColor;
                vType = aInstRotType.w;
                float sc = aInstPosScale.w;
                vec3 p = aPos * sc;
                if (vType > 0.5 && vType < 1.5) p.y *= 3.0;
                mat3 rot = rotXYZ(aInstRotType.xyz);
                vNormal = rot * aNormal;
                vec3 wp = aInstPosScale.xyz + rot * p;
                gl_Position = uMvp * vec4(wp, 1.0);
            }
            """.trimIndent(),
            """
            #version 300 es
            precision mediump float;
            in vec2 vUv;
            in vec3 vNormal;
            in vec4 vColor;
            in float vType;
            out vec4 fragColor;
            void main() {
                if (vColor.a < 0.01) discard;
                float edgeX = smoothstep(0.10, 0.01, vUv.x) + smoothstep(0.90, 0.99, vUv.x);
                float edgeY = smoothstep(0.10, 0.01, vUv.y) + smoothstep(0.90, 0.99, vUv.y);
                float edge = min(edgeX + edgeY, 1.0);
                float ndl = 0.55 + 0.45 * max(0.0, dot(normalize(vNormal), normalize(vec3(0.3, 0.9, 0.4))));
                vec3 col = vColor.rgb * ndl + vColor.rgb * edge * 0.75;
                if (vType > 0.5) col *= 1.35;
                fragColor = vec4(col, vColor.a);
            }
            """.trimIndent()
        )

        starProg = GlUtils.linkProgram(
            """
            #version 300 es
            layout(location = 0) in vec3 aPos;
            layout(location = 1) in float aPhase;
            layout(location = 2) in float aSize;
            uniform mat4 uMv;
            uniform mat4 uProj;
            uniform float uTime;
            out float vTw;
            void main() {
                vTw = 0.35 + 0.65 * sin(uTime * 1.4 + aPhase * 5.0);
                vec4 mv = uMv * vec4(aPos, 1.0);
                gl_PointSize = clamp(aSize * 26.0 / max(2.5, -mv.z), 1.4, 5.2);
                gl_Position = uProj * mv;
            }
            """.trimIndent(),
            """
            #version 300 es
            precision mediump float;
            in float vTw;
            out vec4 fragColor;
            void main() {
                vec2 uv = abs(gl_PointCoord - 0.5);
                float sq = max(uv.x, uv.y);
                float a = smoothstep(0.5, 0.16, sq) * vTw * 0.78;
                if (a < 0.01) discard;
                fragColor = vec4(vec3(0.90, 0.96, 1.0), a);
            }
            """.trimIndent()
        )
    }

    /**
     * Exact Ajin `lyricPaletteColorToHex(..., minL = 0.42)` + `sonicCoverGroundTheme` in linear space.
     */
    override fun onCoverUpdated(bitmap: Bitmap?, palette: StagePalette) {
        fun liftLightness(r: Float, g: Float, b: Float, minL: Float = 0.44f): FloatArray {
            val cr = r.coerceIn(0f, 1f); val cg = g.coerceIn(0f, 1f); val cb = b.coerceIn(0f, 1f)
            val mx = max(cr, max(cg, cb))
            val mn = min(cr, min(cg, cb))
            val l = (mx + mn) * 0.5f
            if (l >= minL) return floatArrayOf(cr, cg, cb)
            val boost = ((minL - l) / (1f - l).coerceAtLeast(0.05f)).coerceIn(0f, 0.72f)
            return floatArrayOf(
                cr + (1f - cr) * boost,
                cg + (1f - cg) * boost,
                cb + (1f - cb) * boost
            )
        }
        fun lin(v: Float): Float = v.coerceIn(0f, 1f).pow(2.0f)

        val p = liftLightness(palette.primaryR, palette.primaryG, palette.primaryB, 0.44f)
        val s = liftLightness(palette.accentR, palette.accentG, palette.accentB, 0.44f)
        val h = liftLightness(palette.highlightR, palette.highlightG, palette.highlightB, 0.52f)

        val pR = lin(p[0]); val pG = lin(p[1]); val pB = lin(p[2])
        val sR = lin(s[0]); val sG = lin(s[1]); val sB = lin(s[2])
        val hR = lin(h[0]); val hG = lin(h[1]); val hB = lin(h[2])

        // base1 = lerp(primary, #05070c, 0.84)
        tgtBase1[0] = pR * 0.16f + 0.005f * 0.84f
        tgtBase1[1] = pG * 0.16f + 0.009f * 0.84f
        tgtBase1[2] = pB * 0.16f + 0.020f * 0.84f

        // base2 = lerp(base1, highlight, 0.14)
        tgtBase2[0] = tgtBase1[0] * 0.86f + hR * 0.14f
        tgtBase2[1] = tgtBase1[1] * 0.86f + hG * 0.14f
        tgtBase2[2] = tgtBase1[2] * 0.86f + hB * 0.14f

        // coolCore = lerp(primary, #ffffff, 0.08)
        tgtCoolCore[0] = (pR * 0.92f + 0.08f).coerceIn(0f, 1f)
        tgtCoolCore[1] = (pG * 0.92f + 0.08f).coerceIn(0f, 1f)
        tgtCoolCore[2] = (pB * 0.92f + 0.08f).coerceIn(0f, 1f)

        // coolEdge = lerp(coolCore, base1, 0.34)
        tgtCoolEdge[0] = tgtCoolCore[0] * 0.66f + tgtBase1[0] * 0.34f
        tgtCoolEdge[1] = tgtCoolCore[1] * 0.66f + tgtBase1[1] * 0.34f
        tgtCoolEdge[2] = tgtCoolCore[2] * 0.66f + tgtBase1[2] * 0.34f

        // warmCore = lerp(secondary, #ffb15a, 0.18)
        tgtWarmCore[0] = (sR * 0.82f + 1.0f * 0.18f).coerceIn(0f, 1f)
        tgtWarmCore[1] = (sG * 0.82f + 0.48f * 0.18f).coerceIn(0f, 1f)
        tgtWarmCore[2] = (sB * 0.82f + 0.12f * 0.18f).coerceIn(0f, 1f)

        // warmEdge = lerp(warmCore, base1, 0.26)
        tgtWarmEdge[0] = tgtWarmCore[0] * 0.74f + tgtBase1[0] * 0.26f
        tgtWarmEdge[1] = tgtWarmCore[1] * 0.74f + tgtBase1[1] * 0.26f
        tgtWarmEdge[2] = tgtWarmCore[2] * 0.74f + tgtBase1[2] * 0.26f

        // ripple = lerp(highlight, #ffffff, 0.10)
        tgtRippleCol[0] = (hR * 0.90f + 0.10f).coerceIn(0f, 1f)
        tgtRippleCol[1] = (hG * 0.90f + 0.10f).coerceIn(0f, 1f)
        tgtRippleCol[2] = (hB * 0.90f + 0.10f).coerceIn(0f, 1f)
    }

    private fun addRipple(x: Float, z: Float, strength: Float, white: Boolean) {
        val r = ripples[rippleIdx]
        r.x = x; r.z = z; r.start = sonicTime
        r.strength = strength.coerceIn(0.15f, 3.0f)
        r.white = white
        rippleIdx = (rippleIdx + 1) % RIPPLE_MAX
    }

    private fun addMeteor(strength: Float) {
        if (sonicTime - lastMeteorAt < 0.55f) return
        lastMeteorAt = sonicTime
        val m = meteors[meteorIdx]
        val ang = Random.nextFloat() * 6.28318f
        val dist = Random.nextFloat() * 36f
        m.active = true
        m.x = cos(ang) * dist
        m.z = sin(ang) * dist
        m.y = 32f + Random.nextFloat() * 12f
        m.speed = 1.0f + Random.nextFloat() * 0.5f + strength * 1.4f
        m.strength = strength
        meteorIdx = (meteorIdx + 1) % METEOR_MAX
    }

    private fun spawnTrail(x: Float, y: Float, z: Float, speedMul: Float) {
        val p = trails[trailIdx]
        p.active = true
        p.x = x + (Random.nextFloat() - 0.5f) * 1.5f
        p.y = y + (Random.nextFloat() - 0.5f) * 1.5f
        p.z = z + (Random.nextFloat() - 0.5f) * 1.5f
        p.vx = (Random.nextFloat() - 0.5f) * 2.0f
        p.vy = Random.nextFloat() * 2.0f + speedMul * 9.0f
        p.vz = (Random.nextFloat() - 0.5f) * 2.0f
        p.life = 0f
        p.maxLife = 0.45f + Random.nextFloat() * 0.5f
        p.scale = Random.nextFloat() * 0.65f + 0.25f
        trailIdx = (trailIdx + 1) % TRAIL_MAX
    }

    private fun avgBins(bins: FloatArray, from: Int, to: Int): Float {
        if (bins.isEmpty()) return 0f
        val a = from.coerceIn(0, bins.lastIndex)
        val b = to.coerceIn(a, bins.lastIndex)
        var s = 0f
        for (i in a..b) s += bins[i]
        return s / (b - a + 1)
    }

    private fun lerpColor(cur: FloatArray, tgt: FloatArray, alpha: Float) {
        cur[0] += (tgt[0] - cur[0]) * alpha
        cur[1] += (tgt[1] - cur[1]) * alpha
        cur[2] += (tgt[2] - cur[2]) * alpha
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
        sonicTime += dt * 1.28f
        autoYawDeg = (autoYawDeg + dt * 7.5f) % 360f

        val bins = audio.bins
        val playing = audio.playing

        val presRate = if (playing) (1f - exp(-7.0f * dt)) else (1f - exp(-3.5f * dt))
        playPresence += ((if (playing) 1f else 0f) - playPresence) * presRate
        if (playing && !wasPlaying) {
            addRipple(0f, 0f, 1.55f, false)
        }
        wasPlaying = playing

        fun boost(v: Float, gain: Float, floor: Float): Float {
            if (!playing) return 0f
            val shaped = (v * gain).coerceIn(0f, 1.3f).pow(0.62f)
            return max(floor * playPresence, shaped)
        }
        // Exact Ajin default low-band EQ boost ([90, 92] -> ~2.4x, clamped to Ajin 1.20 / 1.15 ceiling)
        val breath = 0.5f + 0.5f * sin(sonicTime * 1.45f)
        val rawSub = boost(avgBins(bins, 0, 8), 2.35f, 0.36f + breath * 0.10f).coerceAtMost(1.20f)
        val rawBass = boost(avgBins(bins, 8, 22), 2.15f, 0.30f + (1f - breath) * 0.08f).coerceAtMost(1.15f)
        val rawLowMid = boost(avgBins(bins, 22, 42), 1.25f, 0.20f + breath * 0.05f)
        val rawMid = boost(avgBins(bins, 42, 64), 1.25f, 0.18f)
        val rawHighMid = boost(avgBins(bins, 64, 84), 1.20f, 0.14f)
        val rawPres = if (playing) avgBins(bins, 84, 102).coerceIn(0f, 1f).pow(0.75f) else 0f
        val rawBril = if (playing) avgBins(bins, 102, 118).coerceIn(0f, 1f).pow(0.75f) else 0f
        val rawAir = if (playing) avgBins(bins, 118, 127).coerceIn(0f, 1f).pow(0.75f) else 0f

        val att = 1f - exp(-14f * dt)
        val rel = 1f - exp(-5.0f * dt)
        fun sm(cur: Float, tgt: Float) = cur + (tgt - cur) * if (tgt > cur) att else rel

        sSubBass = sm(sSubBass, rawSub.coerceIn(0f, 1.25f))
        sBass = sm(sBass, rawBass.coerceIn(0f, 1.20f))
        sLowMid = sm(sLowMid, rawLowMid.coerceIn(0f, 1.05f))
        sMid = sm(sMid, rawMid.coerceIn(0f, 1.05f))
        sHighMid = sm(sHighMid, rawHighMid.coerceIn(0f, 1f))
        sPresence = sm(sPresence, rawPres.coerceIn(0f, 1f))
        sBrilliance = sm(sBrilliance, rawBril.coerceIn(0f, 1f))
        sAir = sm(sAir, rawAir.coerceIn(0f, 1f))
        sEnergy = sm(sEnergy, if (playing) max(0.32f * playPresence, audio.energy.pow(0.70f)) else 0f)

        val lowNow = (rawSub * 0.6f + rawBass * 0.4f)
        val kickDelta = max(0f, lowNow - prevLowEnergy) * 2.8f
        prevLowEnergy = prevLowEnergy * 0.80f + lowNow * 0.20f
        val targetKick = max(audio.beat, (kickDelta + lowNow * 0.55f)).coerceIn(0f, 1f)
        sKickEnv = sm(sKickEnv, if (playing) targetKick else 0f)

        if (playing) {
            val kickActive = sKickEnv > 0.50f
            if (kickActive && !lastKickActive) {
                val ang = Random.nextFloat() * 6.28318f
                val dist = Random.nextFloat() * 26f
                addRipple(cos(ang) * dist, sin(ang) * dist, min(sKickEnv * 2.2f, 2.8f), false)
            }
            lastKickActive = sKickEnv > 0.30f

            val snareActive = sPresence > 0.46f || sBrilliance > 0.50f
            if (snareActive && !lastSnareActive && Random.nextFloat() < 0.6f) {
                val ang = Random.nextFloat() * 6.28318f
                val dist = 12f + Random.nextFloat() * 44f
                addRipple(cos(ang) * dist, sin(ang) * dist, min((sPresence + sBrilliance) * 1.3f, 2.8f), true)
            }
            lastSnareActive = sPresence > 0.34f || sBrilliance > 0.38f

            if (sKickEnv > 0.56f && Random.nextFloat() < 0.06f) {
                addMeteor(sKickEnv.coerceIn(0.32f, 0.95f))
            }
        }

        val colAlpha = (3.0f * dt).coerceIn(0f, 1f)
        lerpColor(base1, tgtBase1, colAlpha)
        lerpColor(base2, tgtBase2, colAlpha)
        lerpColor(coolCore, tgtCoolCore, colAlpha)
        lerpColor(coolEdge, tgtCoolEdge, colAlpha)
        lerpColor(warmCore, tgtWarmCore, colAlpha)
        lerpColor(warmEdge, tgtWarmEdge, colAlpha)
        lerpColor(rippleCol, tgtRippleCol, colAlpha)

        for (i in 0 until RIPPLE_MAX) {
            val r = ripples[i]
            val age = sonicTime - r.start
            if (r.strength > 0.001f && age >= 0f && age < RIPPLE_LIFETIME) {
                val t = ((age - RIPPLE_FADE_START) / (RIPPLE_LIFETIME - RIPPLE_FADE_START)).coerceIn(0f, 1f)
                val fade = 1f - t * t * (3f - 2f * t)
                val str = r.strength * fade
                rippleUniforms[i * 4 + 0] = r.x
                rippleUniforms[i * 4 + 1] = r.z
                rippleUniforms[i * 4 + 2] = r.start
                rippleUniforms[i * 4 + 3] = if (r.white) -str else str
            } else {
                r.strength = 0f
                rippleUniforms[i * 4 + 0] = 0f
                rippleUniforms[i * 4 + 1] = 0f
                rippleUniforms[i * 4 + 2] = -100f
                rippleUniforms[i * 4 + 3] = 0f
            }
        }

        // Wide majestic Ajin bottom plane slightly lowered to frame the tall central peak below lyrics
        Matrix.setIdentityM(rootModelMat, 0)
        Matrix.translateM(rootModelMat, 0, 0f, -5.85f, -6.2f)
        Matrix.rotateM(rootModelMat, 0, autoYawDeg, 0f, 1f, 0f)
        Matrix.scaleM(rootModelMat, 0, 0.165f, 0.165f, 0.165f)
        Matrix.multiplyMM(mvpMat, 0, viewProjMat, 0, rootModelMat, 0)

        GLES30.glClearColor(0.0f, 0.0f, 0.004f, 1f)
        GLES30.glClear(GLES30.GL_COLOR_BUFFER_BIT or GLES30.GL_DEPTH_BUFFER_BIT)

        // 1. Crisp deep-space starfield dust
        GLES30.glDisable(GLES30.GL_DEPTH_TEST)
        GLES30.glEnable(GLES30.GL_BLEND)
        GLES30.glBlendFunc(GLES30.GL_SRC_ALPHA, GLES30.GL_ONE)
        Matrix.setIdentityM(tempModelMat, 0)
        Matrix.rotateM(tempModelMat, 0, timeSec * 0.45f, 0f, 1f, 0f)
        Matrix.multiplyMM(mvMat, 0, viewMat, 0, tempModelMat, 0)
        GLES30.glUseProgram(starProg)
        GLES30.glUniformMatrix4fv(GLES30.glGetUniformLocation(starProg, "uMv"), 1, false, mvMat, 0)
        GLES30.glUniformMatrix4fv(GLES30.glGetUniformLocation(starProg, "uProj"), 1, false, projMat, 0)
        GLES30.glUniform1f(GLES30.glGetUniformLocation(starProg, "uTime"), timeSec)
        GLES30.glBindVertexArray(starVao)
        GLES30.glDrawArrays(GLES30.GL_POINTS, 0, starCount)

        // 2. Wide Instanced Etched Micro-Pillars
        GLES30.glEnable(GLES30.GL_DEPTH_TEST)
        GLES30.glDepthMask(true)
        GLES30.glEnable(GLES30.GL_CULL_FACE)
        GLES30.glCullFace(GLES30.GL_BACK)
        GLES30.glBlendFunc(GLES30.GL_SRC_ALPHA, GLES30.GL_ONE_MINUS_SRC_ALPHA)

        val lowSum = sSubBass + sBass + sLowMid + sMid
        val highSum = sPresence + sBrilliance + sAir
        val totalSum = max(0.001f, lowSum + highSum)
        val warmth = (lowSum / totalSum).coerceIn(0f, 1f)
        val brightness = (highSum / totalSum).coerceIn(0f, 1f)

        GLES30.glUseProgram(terrainProg)
        GLES30.glUniformMatrix4fv(GLES30.glGetUniformLocation(terrainProg, "uMvp"), 1, false, mvpMat, 0)
        GLES30.glUniform1f(GLES30.glGetUniformLocation(terrainProg, "uGridSize"), gridSize.toFloat())
        GLES30.glUniform1f(GLES30.glGetUniformLocation(terrainProg, "uSpacing"), spacing)
        GLES30.glUniform1f(GLES30.glGetUniformLocation(terrainProg, "uBoxWidth"), boxWidth)
        GLES30.glUniform1f(GLES30.glGetUniformLocation(terrainProg, "uTime"), sonicTime)
        GLES30.glUniform1f(GLES30.glGetUniformLocation(terrainProg, "uSubBass"), sSubBass)
        GLES30.glUniform1f(GLES30.glGetUniformLocation(terrainProg, "uBass"), sBass)
        GLES30.glUniform1f(GLES30.glGetUniformLocation(terrainProg, "uLowMid"), sLowMid)
        GLES30.glUniform1f(GLES30.glGetUniformLocation(terrainProg, "uMid"), sMid)
        GLES30.glUniform1f(GLES30.glGetUniformLocation(terrainProg, "uHighMid"), sHighMid)
        GLES30.glUniform1f(GLES30.glGetUniformLocation(terrainProg, "uPresence"), sPresence)
        GLES30.glUniform1f(GLES30.glGetUniformLocation(terrainProg, "uBrilliance"), sBrilliance)
        GLES30.glUniform1f(GLES30.glGetUniformLocation(terrainProg, "uAir"), sAir)
        GLES30.glUniform1f(GLES30.glGetUniformLocation(terrainProg, "uWarmth"), warmth)
        GLES30.glUniform1f(GLES30.glGetUniformLocation(terrainProg, "uBrightness"), brightness)
        GLES30.glUniform1f(GLES30.glGetUniformLocation(terrainProg, "uSharpness"), 0.55f)
        GLES30.glUniform1f(GLES30.glGetUniformLocation(terrainProg, "uSmoothness"), 0.45f)
        GLES30.glUniform1f(GLES30.glGetUniformLocation(terrainProg, "uDensity"), 0.55f)
        GLES30.glUniform1f(GLES30.glGetUniformLocation(terrainProg, "uEnergy"), sEnergy)
        GLES30.glUniform1f(GLES30.glGetUniformLocation(terrainProg, "uAmplitude"), 1.0f)
        GLES30.glUniform4fv(GLES30.glGetUniformLocation(terrainProg, "uRipples"), RIPPLE_MAX, rippleUniforms, 0)
        GLES30.glUniform3fv(GLES30.glGetUniformLocation(terrainProg, "uBaseColor1"), 1, base1, 0)
        GLES30.glUniform3fv(GLES30.glGetUniformLocation(terrainProg, "uBaseColor2"), 1, base2, 0)
        GLES30.glUniform3fv(GLES30.glGetUniformLocation(terrainProg, "uFogColor"), 1, base1, 0)
        GLES30.glUniform3fv(GLES30.glGetUniformLocation(terrainProg, "uCoolCore"), 1, coolCore, 0)
        GLES30.glUniform3fv(GLES30.glGetUniformLocation(terrainProg, "uCoolEdge"), 1, coolEdge, 0)
        GLES30.glUniform3fv(GLES30.glGetUniformLocation(terrainProg, "uWarmCore"), 1, warmCore, 0)
        GLES30.glUniform3fv(GLES30.glGetUniformLocation(terrainProg, "uWarmEdge"), 1, warmEdge, 0)
        GLES30.glUniform3fv(GLES30.glGetUniformLocation(terrainProg, "uRippleColor"), 1, rippleCol, 0)
        GLES30.glUniform1f(GLES30.glGetUniformLocation(terrainProg, "uGlowIntensity"), 1.08f)

        GLES30.glBindVertexArray(cubeVao)
        GLES30.glDrawElementsInstanced(GLES30.GL_TRIANGLES, 36, GLES30.GL_UNSIGNED_INT, 0, terrainInstances)

        // 3. 80 Rotating Floating Cubes + 20 Meteors + 200 Spark Trails
        val pulseAlpha = 1f - exp(-22f * dt)
        sFloatingPulse += (sKickEnv - sFloatingPulse) * pulseAlpha
        val floatScale = 0.14f + sFloatingPulse * 0.44f

        var dynCount = 0
        fun pushDyn(
            x: Float, y: Float, z: Float, scale: Float,
            rx: Float, ry: Float, rz: Float, type: Float,
            r: Float, g: Float, b: Float, a: Float
        ) {
            if (dynCount >= maxDynInstances) return
            val o = dynCount * 12
            dynData[o + 0] = x; dynData[o + 1] = y; dynData[o + 2] = z; dynData[o + 3] = scale
            dynData[o + 4] = rx; dynData[o + 5] = ry; dynData[o + 6] = rz; dynData[o + 7] = type
            dynData[o + 8] = r; dynData[o + 9] = g; dynData[o + 10] = b; dynData[o + 11] = a
            dynCount++
        }

        for (fc in floatingCubes) {
            val bob = sin(sonicTime * (0.55f + fc.rotSpeed) + fc.phase) * 0.65f
            val y = fc.y + bob + sFloatingPulse * 1.4f
            val sc = fc.baseScale * floatScale
            val glowMix = (0.35f + sFloatingPulse * 0.65f).coerceIn(0f, 1f)
            pushDyn(
                fc.x, y, fc.z, sc,
                sonicTime * fc.rotSpeed + fc.phase,
                sonicTime * fc.rotSpeed * 0.7f + fc.phase,
                sonicTime * fc.rotSpeed * 0.45f,
                0f,
                coolCore[0] * glowMix + rippleCol[0] * (1f - glowMix),
                coolCore[1] * glowMix + rippleCol[1] * (1f - glowMix),
                coolCore[2] * glowMix + rippleCol[2] * (1f - glowMix),
                0.78f
            )
        }

        for (m in meteors) {
            if (!m.active) continue
            m.y -= m.speed * 58f * dt
            if (m.y <= 0f) {
                m.active = false
                addRipple(m.x, m.z, min(m.strength, 1.35f), true)
                for (t in 0 until 10) spawnTrail(m.x, 0.5f, m.z, m.speed * 1.5f)
            } else {
                if (Random.nextFloat() > 0.3f) spawnTrail(m.x, m.y, m.z, m.speed * 0.25f)
                pushDyn(m.x, m.y, m.z, 0.7f, 0f, 0f, 0f, 1f, 1f, 1f, 1f, 1f)
            }
        }

        for (p in trails) {
            if (!p.active) continue
            p.life += dt
            if (p.life >= p.maxLife) {
                p.active = false
            } else {
                p.x += p.vx * dt * 10f
                p.y += p.vy * dt * 10f
                p.z += p.vz * dt * 10f
                val sc = p.scale * (1f - p.life / p.maxLife)
                pushDyn(p.x, p.y, p.z, sc, p.life * 3f, p.life * 2f, 0f, 2f, rippleCol[0], rippleCol[1], rippleCol[2], 0.75f * (1f - p.life / p.maxLife))
            }
        }

        if (dynCount > 0) {
            dynBuf.position(0)
            dynBuf.put(dynData, 0, dynCount * 12)
            dynBuf.position(0)
            GLES30.glBindBuffer(GLES30.GL_ARRAY_BUFFER, dynInstVbo)
            GLES30.glBufferSubData(GLES30.GL_ARRAY_BUFFER, 0, dynCount * 12 * 4, dynBuf)
            GLES30.glBindBuffer(GLES30.GL_ARRAY_BUFFER, 0)

            GLES30.glDepthMask(false)
            GLES30.glBlendFunc(GLES30.GL_SRC_ALPHA, GLES30.GL_ONE)
            GLES30.glUseProgram(cubeProg)
            GLES30.glUniformMatrix4fv(GLES30.glGetUniformLocation(cubeProg, "uMvp"), 1, false, mvpMat, 0)
            GLES30.glBindVertexArray(dynCubeVao)
            GLES30.glDrawElementsInstanced(GLES30.GL_TRIANGLES, 36, GLES30.GL_UNSIGNED_INT, 0, dynCount)
        }

        GLES30.glBindVertexArray(0)
        GLES30.glDepthMask(true)
        GLES30.glDisable(GLES30.GL_CULL_FACE)
    }

    override fun dispose() {
        GLES30.glDeleteVertexArrays(2, intArrayOf(cubeVao, starVao), 0)
        GLES30.glDeleteVertexArrays(1, intArrayOf(dynCubeVao), 0)
        GLES30.glDeleteBuffers(4, intArrayOf(cubeVbo, cubeIbo, dynInstVbo, starVbo), 0)
        GLES30.glDeleteProgram(terrainProg)
        GLES30.glDeleteProgram(cubeProg)
        GLES30.glDeleteProgram(starProg)
    }
}
