package icu.xinbio.xipo.music.gl

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.RadialGradient
import android.graphics.Shader
import android.opengl.GLES30
import android.opengl.Matrix
import java.nio.ByteBuffer
import java.nio.ByteOrder
import kotlin.math.abs
import kotlin.math.max
import kotlin.math.min
import kotlin.random.Random

data class StageCameraConfig(
    val targetX: Float,
    val targetY: Float,
    val targetZ: Float,
    val defaultYaw: Float,
    val defaultPitch: Float,
    val defaultDistance: Float,
    val minPitch: Float,
    val maxPitch: Float,
    val minDistance: Float,
    val maxDistance: Float,
    val lyricsX: Float,
    val lyricsY: Float,
    val lyricsZ: Float,
    val lyricsScale: Float
)

data class StagePalette(
    val primaryR: Float = 1.0f, val primaryG: Float = 0.38f, val primaryB: Float = 0.42f,
    val accentR: Float = 0.14f, val accentG: Float = 0.72f, val accentB: Float = 1.0f,
    val deepR: Float = 0.02f, val deepG: Float = 0.01f, val deepB: Float = 0.02f,
    val highlightR: Float = 1.0f, val highlightG: Float = 0.62f, val highlightB: Float = 0.62f,
    val themeId: String = "coral-mirage"
)

data class FrameAudio(
    val bins: FloatArray,
    val bass: Float,
    val mid: Float,
    val treble: Float,
    val energy: Float,
    val beat: Float,
    val playing: Boolean
)

interface NativeGlStage {
    val cameraConfig: StageCameraConfig
    fun init()
    fun onCoverUpdated(bitmap: Bitmap?, palette: StagePalette)
    fun render(
        viewMat: FloatArray,
        projMat: FloatArray,
        viewProjMat: FloatArray,
        camPos: FloatArray,
        timeSec: Float,
        dt: Float,
        audio: FrameAudio
    )
    fun dispose()
}

/**
 * Pure Native OpenGL ES 3.0 Unified GPU Particle Stage.
 * Exact 1:1 native OpenGL port of the 5 open-source particle presets:
 *  - Preset 0: 封面粒子 (SILK — cover particle silk plane with beat ripples & Sobel edge depth)
 *  - Preset 1: 滚筒     (TUNNEL — rotating cover-colored particle cylinder tunnel)
 *  - Preset 2: 星球     (ORBIT — spinning 3D spherical cover-particle planet)
 *  - Preset 4: 唱片     (VINYL RECORD — circular cover core + grooved black vinyl + white rim)
 *  - Preset 5: 星河     (STAR RIVER — sweeping 3D aurora ribbons + deep twinkling stardust)
 * Plus the 1,400-star additive Background Star River layer behind presets 0/1/2/4.
 */
class OpenSourceParticleStage(
    private val presetIndex: Int,
    private val gridSize: Int = 152
) : NativeGlStage {

    companion object {
        private const val PLANE_SIZE = 4.8f
        private const val RIPPLE_MAX = 12
        private const val BG_STAR_COUNT = 1400
    }

    override val cameraConfig: StageCameraConfig = when (presetIndex) {
        // Subtle 3D tilt on Preset 0 (封面粒子) so silk wave ripples & depth relief are immediately vivid in 3D space
        0 -> StageCameraConfig(0f, 0f, 0f, 0.12f, 0.18f, 6.2f, -1.0f, 1.0f, 3.8f, 14.0f, 0f, 0f, 0f, 1f)
        1 -> StageCameraConfig(0f, 0f, 0f, 0f, 0.03f, 6.2f, -1.0f, 1.0f, 3.2f, 13.0f, 0f, 0f, 0f, 1f)
        2 -> StageCameraConfig(0f, 0f, 0f, 0f, 0.15f, 7.0f, -1.1f, 1.1f, 4.2f, 14.0f, 0f, 0f, 0f, 1f)
        4 -> StageCameraConfig(0f, 0f, 0f, 0f, 0.04f, 6.5f, -1.1f, 1.1f, 4.0f, 14.0f, 0f, 0f, 0f, 1f)
        else -> StageCameraConfig(0f, 0f, 0f, 0f, 0.08f, 6.6f, -1.0f, 1.0f, 4.0f, 16.0f, 0f, 0f, 0f, 1f)
    }

    private var mainProg = 0
    private var bloomProg = 0
    private var bgStarProg = 0

    private var mainVao = 0
    private var mainVbo = 0
    private var particleCount = 0

    private var bgStarVao = 0
    private var bgStarVbo = 0

    private var dotTex = 0
    private var coverTex = 0
    private var prevCoverTex = 0
    private var edgeTex = 0
    private var hasCover = 0f
    private var hasDepth = 0f
    private var colorMixT = 1f
    private var lastCoverBitmap: Bitmap? = null

    private var palette = StagePalette()
    private var vinylSpin = 0f
    private var tunnelFlow = 0f
    private var smoothBass = 0f
    private var smoothMid = 0f
    private var smoothTreble = 0f
    private var smoothBeat = 0f
    private var smoothEnergy = 0f
    private var burstAmt = 0.25f
    private var fadeAlpha = 0f

    // 12-slot beat-reactive ripple pool (x, y, age, strength)
    private val rippleBuf = FloatArray(RIPPLE_MAX * 4)
    private var rippleCursor = 0
    private var lastRippleTime = -10f
    private var avgBass = 0f
    private val regions = Array(9) { idx ->
        val rx = idx % 3
        val ry = idx / 3
        floatArrayOf((rx / 2f - 0.5f) * PLANE_SIZE * 0.72f, (ry / 2f - 0.5f) * PLANE_SIZE * 0.72f)
    }

    private val commonParticleVertBody = """
        #version 300 es
        precision highp float;
        layout(location = 0) in vec3 aPos;
        layout(location = 1) in vec2 aUv;
        layout(location = 2) in float aRand;

        uniform mat4 uView;
        uniform mat4 uProj;
        uniform float uTime, uBass, uMid, uTreble, uBeat, uEnergy, uBurstAmt;
        uniform float uPreset, uIntensity, uDepth, uPointScale, uSpeed, uVinylSpin, uTunnelFlow;
        uniform float uColorBoost, uCoverRes, uBgFade;
        uniform float uHasCover, uHasDepth, uEdgeEnabled;
        uniform float uPixel, uColorMixT, uBloomSize;
        uniform sampler2D uCoverTex, uPrevCoverTex, uEdgeTex;
        uniform vec4 uRipples[12];
        uniform int uRippleCount;

        out vec3 vColor;
        out float vBright, vRipple, vEdgeBoost, vAlpha, vSourceLum;

        #define PI 3.14159265359

        vec3 mod289(vec3 x){return x-floor(x*(1.0/289.0))*289.0;}
        vec4 mod289v(vec4 x){return x-floor(x*(1.0/289.0))*289.0;}
        vec4 perm(vec4 x){return mod289v(((x*34.0)+1.0)*x);}
        float snoise(vec3 v){
          const vec2 C=vec2(1.0/6.0,1.0/3.0);
          const vec4 D=vec4(0.0,0.5,1.0,2.0);
          vec3 i=floor(v+dot(v,C.yyy));
          vec3 x0=v-i+dot(i,C.xxx);
          vec3 g=step(x0.yzx,x0.xyz); vec3 l=1.0-g;
          vec3 i1=min(g.xyz,l.zxy); vec3 i2=max(g.xyz,l.zxy);
          vec3 x1=x0-i1+C.xxx;
          vec3 x2=x0-i2+C.yyy;
          vec3 x3=x0-D.yyy;
          i=mod289(i);
          vec4 p=perm(perm(perm(i.z+vec4(0.0,i1.z,i2.z,1.0))+i.y+vec4(0.0,i1.y,i2.y,1.0))+i.x+vec4(0.0,i1.x,i2.x,1.0));
          float n_=0.142857142857;
          vec3 ns=n_*D.wyz-D.xzx;
          vec4 j=p-49.0*floor(p*ns.z*ns.z);
          vec4 x_=floor(j*ns.z); vec4 y_=floor(j-7.0*x_);
          vec4 x=x_*ns.x+ns.yyyy; vec4 y=y_*ns.x+ns.yyyy;
          vec4 h=1.0-abs(x)-abs(y);
          vec4 b0=vec4(x.xy,y.xy); vec4 b1=vec4(x.zw,y.zw);
          vec4 s0=floor(b0)*2.0+1.0; vec4 s1=floor(b1)*2.0+1.0;
          vec4 sh=-step(h,vec4(0.0));
          vec4 a0=b0.xzyw+s0.xzyw*sh.xxyy; vec4 a1=b1.xzyw+s1.xzyw*sh.zzww;
          vec3 p0=vec3(a0.xy,h.x); vec3 p1=vec3(a0.zw,h.y); vec3 p2=vec3(a1.xy,h.z); vec3 p3=vec3(a1.zw,h.w);
          vec4 norm=inversesqrt(vec4(dot(p0,p0),dot(p1,p1),dot(p2,p2),dot(p3,p3)));
          p0*=norm.x; p1*=norm.y; p2*=norm.z; p3*=norm.w;
          vec4 m=max(0.6-vec4(dot(x0,x0),dot(x1,x1),dot(x2,x2),dot(x3,x3)),0.0);
          m=m*m;
          return 42.0*dot(m*m,vec4(dot(p0,x0),dot(p1,x1),dot(p2,x2),dot(p3,x3)));
        }

        float hash11(float p) { return fract(sin(p * 127.1) * 43758.5453123); }

        vec2 safeCoverUv(vec2 uv) {
          vec2 clamped = clamp(uv, vec2(0.0012), vec2(0.9988));
          // Android Bitmap upload has top row at v=0, so flip Y for right-side-up album art
          return vec2(clamped.x, 1.0 - clamped.y);
        }

        vec3 sampleNewCoverColor(vec2 uv) { return texture(uCoverTex, safeCoverUv(uv)).rgb; }
        vec3 samplePrevCoverColor(vec2 uv) { return texture(uPrevCoverTex, safeCoverUv(uv)).rgb; }
        vec4 sampleEdgeColor(vec2 uv) { return texture(uEdgeTex, safeCoverUv(uv)); }

        float rippleSumAt(vec2 p, out float maxAmp) {
          float sum = 0.0; maxAmp = 0.0;
          for (int ri = 0; ri < 12; ri++) {
            if (ri >= uRippleCount) break;
            vec4 rd = uRipples[ri];
            float age = rd.z; float str = rd.w;
            if (str < 0.005 || age < 0.0 || age > 2.0) continue;
            float dx = p.x - rd.x, dy = p.y - rd.y;
            float dist = sqrt(dx*dx + dy*dy);
            float lifeN = age / 2.0;
            float fadeIn  = smoothstep(0.0, 0.06, age);
            float fadeOut = 1.0 - smoothstep(0.7, 1.0, lifeN);
            float env = fadeIn * fadeOut;
            float bulgeW = 0.55 + age * 0.80;
            float bulge  = exp(-dist*dist / (2.0 * bulgeW * bulgeW)) * (1.0 - smoothstep(0.0, 0.55, lifeN));
            float waveR  = age * 2.10;
            float ringW  = 0.40 + age * 0.22;
            float ring   = exp(-pow((dist - waveR) / ringW, 2.0));
            float local  = (bulge * 2.4 + ring * 1.30) * env * str;
            sum += local;
            maxAmp = max(maxAmp, abs(local));
          }
          return sum;
        }

        void main() {
          float t = uTime * uSpeed;
          vec3 pos;
          vec3 newCol = sampleNewCoverColor(aUv);
          vec3 prevCol = samplePrevCoverColor(aUv);
          vec3 coverColor = mix(prevCol, newCol, clamp(uColorMixT, 0.0, 1.0));
          vec4 edge = sampleEdgeColor(aUv);
          float depthVal = edge.r;
          float edgeVal  = edge.g;
          float fgMask   = edge.b;
          float maxRippleAmp = 0.0;

          vec3 defaultColor = mix(
            vec3(0.36, 0.28, 0.72),
            mix(vec3(0.85, 0.55, 0.95), vec3(0.45, 0.78, 0.95), aUv.x),
            aUv.y
          );
          vColor = mix(defaultColor, coverColor, uHasCover);
          vAlpha = 1.0;

          float K = uIntensity * 1.6;

          // Preset 0: SILK (封面粒子) — vivid 3D silk cover waves + beat ripples + subtle XY fluid refraction
          if (uPreset < 0.5) {
            pos = aPos;
            float rippleZ = rippleSumAt(pos.xy, maxRippleAmp);
            float midN = snoise(vec3(pos.x*1.35, pos.y*1.35, t*0.62)) * 0.62
                       + snoise(vec3(pos.x*2.6+5.0, pos.y*2.6-3.0, t*0.95)) * 0.38;
            float midMask = 0.55 + 0.45 * snoise(vec3(pos.x*0.42, pos.y*0.42, t*0.22));
            float midDisp = midN * (0.14 + uMid * 0.72) * midMask * K;
            float trebleJ = snoise(vec3(pos.x*6.0, pos.y*6.0, t*3.2 + aRand*4.0)) * uTreble * 0.22 * K;
            float bassBreath = snoise(vec3(pos.x*0.38, pos.y*0.38, t*0.48)) * (0.10 + uBass * 0.56) * K;
            float depthZ = (depthVal - 0.5) * uDepth * 1.45 * uHasDepth;
            pos.z = rippleZ * 1.45 + midDisp + trebleJ + bassBreath + depthZ;
            // Subtle liquid silk XY wave drift so ripples & shimmer are vividly readable even head-on
            float xyDrift = (rippleZ * 0.14 + midN * (0.04 + uMid * 0.11));
            pos.x += xyDrift * sin(pos.y * 1.6 + t * 0.9);
            pos.y += xyDrift * cos(pos.x * 1.6 - t * 0.85);
          }
          // Preset 1: TUNNEL (滚筒) — rock-steady smooth forward glide, zero radial/vertical shaking
          else if (uPreset < 1.5) {
            float spin = t * 0.11;
            float angle = aUv.x * 2.0 * PI + spin;
            float flow = fract(aUv.y - uTunnelFlow);
            float zPos = (flow - 0.5) * 9.0;
            float baseR = 2.02;
            float ripG  = sin(angle * 4.0 + zPos * 1.1 + t * 1.3) * 0.035 * (uMid + uTreble);
            float r = baseR + ripG;
            pos.x = cos(angle) * r;
            pos.y = sin(angle) * r;
            pos.z = zPos;

            vec2 flowUv = vec2(aUv.x, flow);
            newCol = sampleNewCoverColor(flowUv);
            prevCol = samplePrevCoverColor(flowUv);
            coverColor = mix(prevCol, newCol, clamp(uColorMixT, 0.0, 1.0));
            vColor = mix(defaultColor, coverColor, uHasCover);
            float depthFade = smoothstep(-4.5, 4.5, zPos);
            vColor *= 0.45 + depthFade * 0.65;
          }
          // Preset 2: ORBIT (星球) — steady sculptural rotation, zero beat-throbbing or vertical jitter
          else if (uPreset < 2.5) {
            float theta = aUv.x * 2.0 * PI;
            float phi   = (aUv.y - 0.5) * PI;
            float baseR = 2.24;
            float trebFlare = snoise(vec3(theta * 1.4, phi * 1.4, t * 0.35)) * uTreble * 0.14;
            float r = baseR + trebFlare;
            pos.x = r * cos(phi) * cos(theta);
            pos.y = r * sin(phi);
            pos.z = r * cos(phi) * sin(theta);
            float yaw = t * 0.16;
            float cy = cos(yaw), sy = sin(yaw);
            pos.xz = mat2(cy, -sy, sy, cy) * pos.xz;
          }
          // Preset 4: VINYL RECORD (唱片) — locked turntable disc, zero vertical/radial bounce
          else if (uPreset < 4.5) {
            float bassDrive = smoothstep(0.08, 0.78, uBass);
            float highDrive = smoothstep(0.05, 0.46, uTreble);
            float hiResGuard = smoothstep(1.08, 1.55, uCoverRes);
            float edgeGuard = mix(1.0, 0.38, hiResGuard);
            float depthGuard = mix(1.0, 0.44, hiResGuard);
            float grooveGuard = mix(1.0, 0.48, hiResGuard);
            float beatGuard = mix(1.0, 0.36, hiResGuard);

            vec2 p = (aUv - 0.5) * 5.12;
            float spin = uVinylSpin;
            float cs = cos(spin), sn = sin(spin);
            vec2 rp = mat2(cs, -sn, sn, cs) * p;
            float d = length(p);
            float angle0 = atan(p.y, p.x);
            float recordR = 2.46;
            float coverR = 1.18;
            float recordAlpha = 1.0 - smoothstep(recordR - 0.02, recordR + 0.05, d);
            float coverMask = 1.0 - smoothstep(coverR - 0.012, coverR + 0.018, d);
            float border = exp(-pow((d - coverR) / 0.064, 2.0)) * edgeGuard;
            float outerRim = exp(-pow((d - (recordR - 0.050)) / 0.055, 2.0)) * edgeGuard;
            float vinylN = clamp((d - coverR) / max(0.001, recordR - coverR), 0.0, 1.0);

            pos = vec3(rp, 0.0);
            vAlpha = recordAlpha;

            if (coverMask > 0.02) {
              vec2 coverUv = p / (coverR * 2.0) + 0.5;
              newCol = sampleNewCoverColor(coverUv);
              prevCol = samplePrevCoverColor(coverUv);
              coverColor = mix(prevCol, newCol, clamp(uColorMixT, 0.0, 1.0));
              vColor = mix(defaultColor, coverColor, uHasCover);
              float coverShade = 1.02 + 0.10 * (1.0 - smoothstep(0.0, coverR, d));
              vColor *= coverShade;
              vColor = mix(vColor, vec3(1.0), border * 0.54);
              pos.z = 0.040 + border * 0.022 * depthGuard;
              maxRippleAmp = max(maxRippleAmp, border * 0.28 + bassDrive * 0.06 * beatGuard);
            } else {
              float groove = 0.5 + 0.5 * sin((d - coverR) * mix(98.0, 58.0, hiResGuard));
              float fineGroove = 0.5 + 0.5 * sin((d - coverR) * mix(170.0, 92.0, hiResGuard) + aRand * 3.0);
              float tick = smoothstep(0.82, 0.995, hash11(floor((angle0 + PI) * 38.0) + floor(d * 72.0) * 2.1));
              vec3 vinyl = vec3(0.052, 0.054, 0.058) + vec3(0.052 * grooveGuard) * groove + vec3(0.026 * grooveGuard) * fineGroove;
              vinyl = mix(vinyl, coverColor * 0.32, 0.18 * (1.0 - vinylN));
              float whiteRing = max(border * 0.92, outerRim * 0.26);
              vColor = mix(vinyl, vec3(0.92, 0.94, 0.94), whiteRing);
              vColor = mix(vColor, vec3(1.0), tick * highDrive * (0.06 + border * 0.12) * grooveGuard);
              pos.z = groove * 0.010 * grooveGuard + border * 0.020 * depthGuard;
              maxRippleAmp = max(maxRippleAmp, border * 0.30 + outerRim * 0.12 + bassDrive * vinylN * 0.10 * beatGuard + tick * highDrive * 0.09 * grooveGuard);
            }
          }
          // Preset 5: STAR RIVER (星河)
          else {
            float bassGlow = smoothstep(0.07, 0.78, uBass) * 0.34 + uBeat * 0.014;
            float midGlow = smoothstep(0.07, 0.62, uMid) * 0.42;
            float highGlow = smoothstep(0.04, 0.46, uTreble) * 0.46;
            float lane = aUv.y;
            float transition = clamp(uBurstAmt, 0.0, 1.0);

            if (lane < 0.80) {
              float laneWarp = snoise(vec3(aUv.x * 0.42, lane * 1.7, t * 0.026)) * 0.11 + (hash11(aRand * 73.1) - 0.5) * 0.045;
              float warpedLane = clamp(lane + laneWarp, 0.0, 0.80);
              float bandCoord = warpedLane / 0.80 * 5.65 + snoise(vec3(aUv.x * 0.82, lane * 2.25, t * 0.032)) * 0.62;
              float band = floor(bandCoord);
              float local = fract(bandCoord + hash11(band * 9.13 + aRand * 2.4) * 0.18);
              float bandN = clamp((band + 0.5) / 5.65, 0.0, 1.0);
              float seed = hash11(band * 19.17 + aRand * 31.0);
              float flow = fract(aUv.x + t * (0.0034 + bandN * 0.0038 + seed * 0.0022) + seed * 0.53);
              float arc = (flow - 0.5) * PI * (1.35 + bandN * 0.72 + seed * 0.24);
              float armCurve = sin(arc + bandN * 2.2 + seed * 5.3);
              float spiralRadius = 9.2 + bandN * 11.8 + seed * 6.0 + local * 2.9;
              float x = cos(arc * 0.72 + bandN * 0.92 + seed * 1.3) * spiralRadius + (flow - 0.5) * (13.5 + bandN * 9.5);
              float ribbonPhase = flow * PI * 2.0 * (0.55 + bandN * 0.24 + seed * 0.10) + t * (0.010 + bandN * 0.007) + seed * 5.7;
              float broadWave = sin(ribbonPhase) * 0.92;
              float fineWave = sin(ribbonPhase * (1.36 + seed * 0.62) - t * 0.044 + seed * 5.0) * 0.045;
              float yBase = (bandN - 0.5) * 13.2 + armCurve * (2.3 + bandN * 1.6) + (seed - 0.5) * 1.85 + snoise(vec3(bandN * 2.0, flow * 0.62, seed)) * 0.92;
              float ridgeCenter = 0.43 + (seed - 0.5) * 0.18;
              float ridge = exp(-pow((local - ridgeCenter) / (0.25 + seed * 0.04), 2.0));
              float softMask = smoothstep(0.010, 0.12, lane) * (1.0 - smoothstep(0.72, 0.81, lane));
              float ribbonNoise = snoise(vec3(flow * 1.18 + seed, bandN * 2.0, t * 0.018)) * 0.74;
              float zLayer = mix(-23.5, 15.5, bandN) + (seed - 0.5) * 6.0;

              pos.x = x + ribbonNoise * 1.40 + sin(t * 0.012 + seed * 8.0) * 0.22;
              pos.y = yBase + broadWave + fineWave + (local - 0.5) * (0.58 + ridge * 0.14);
              pos.z = zLayer + broadWave * 1.35 + ribbonNoise * 1.85;

              float pulseLine = 0.5 + 0.5 * sin(ribbonPhase * (1.7 + seed * 0.9) - t * 0.32 + seed * 6.0);
              vec3 aurora = mix(vec3(0.52, 0.86, 1.0), vec3(0.70, 0.58, 1.0), bandN);
              aurora = mix(aurora, vec3(0.96, 0.98, 0.92), bassGlow * 0.05);
              vAlpha = (0.18 + ridge * 0.78 + pulseLine * highGlow * 0.035 + bassGlow * 0.025) * softMask * (0.96 + transition * 0.02);
              vColor = mix(coverColor, aurora, 0.62 + ridge * 0.22) * (0.76 + ridge * 0.86 + pulseLine * highGlow * 0.05 + bassGlow * 0.04);
              maxRippleAmp = max(maxRippleAmp, ridge * (0.12 + midGlow * 0.05) + pulseLine * highGlow * 0.045 + bassGlow * 0.030);
            } else {
              float q = (lane - 0.80) / 0.20;
              float seed = hash11(aRand * 917.0 + floor(q * 130.0));
              float depth = mix(-32.0, 18.0, seed);
              float drift = fract(aUv.x + t * (0.0014 + seed * 0.0048) + seed * 0.63);
              float cluster = snoise(vec3(seed * 2.0, q * 3.2, t * 0.007));
              float x = (drift - 0.5) * (45.0 + seed * 22.0) + cluster * 3.4;
              float y = (hash11(aRand * 331.0 + seed * 5.0) - 0.5) * 22.0 + sin(t * (0.018 + seed * 0.028) + seed * 7.0) * 0.86;
              float z = depth + sin(t * (0.020 + seed * 0.032) + aRand * 8.0) * 1.05;
              float twinkle = pow(0.5 + 0.5 * sin(t * (0.24 + seed * 0.42) + aRand * 17.0), 5.0);
              float dust = smoothstep(0.22, 0.98, hash11(aRand * 661.0 + floor(q * 160.0)));

              pos = vec3(x, y, z);
              vAlpha = dust * (0.16 + twinkle * 0.46 + highGlow * 0.025 + bassGlow * 0.018) * (1.0 - q * 0.06);
              vColor = mix(coverColor, vec3(0.92, 0.97, 1.0), 0.62 + twinkle * 0.14) * (0.72 + twinkle * 0.62 + bassGlow * 0.025);
              maxRippleAmp = max(maxRippleAmp, twinkle * highGlow * 0.055 + dust * bassGlow * 0.030);
            }
          }

          // Color grading & edge highlight (1:1 open-source math)
          float vinylHiResGuard = smoothstep(1.08, 1.55, uCoverRes) * step(3.5, uPreset) * (1.0 - step(4.5, uPreset));
          float edgeBoost = uEdgeEnabled * edgeVal * mix(1.0, 0.42, vinylHiResGuard);
          vSourceLum = dot(max(vColor, vec3(0.0)), vec3(0.299, 0.587, 0.114));
          float blackParticleGuard = 1.0 - smoothstep(0.025, 0.115, vSourceLum);
          vEdgeBoost = edgeBoost * (uPreset > 3.5 ? 0.22 : 1.0) * (1.0 - blackParticleGuard);
          vColor = pow(max(vColor, vec3(0.0)), vec3(1.0 / max(0.35, uColorBoost)));
          float edgeColorMix = edgeBoost * (uPreset > 3.5 ? 0.20 : 0.50) * (1.0 - blackParticleGuard);
          vColor = mix(vColor, vColor + vec3(0.20), edgeColorMix);

          vBright = 0.82 + maxRippleAmp * 0.55 + uBass * 0.10 + edgeBoost * 0.30 + uEnergy * 0.05 + uBurstAmt * 0.35;
          if (uPreset > 4.5) {
            vBright = 0.94 + maxRippleAmp * 0.34 + uBass * 0.020 + uEnergy * 0.026 + uBurstAmt * 0.025;
          } else if (uPreset > 3.5) {
            vBright = 0.94 + maxRippleAmp * 0.64 + uBass * 0.08 + edgeBoost * 0.12 + uEnergy * 0.05 + uBeat * 0.16 + uBurstAmt * 0.16;
          }
          vRipple = clamp(maxRippleAmp * 1.5, 0.0, 1.0);
          if (uHasDepth > 0.5 && uPreset < 0.5) {
            float bgMul = mix(1.0, 0.55, uBgFade * (1.0 - fgMask));
            vBright *= bgMul;
          }

          vec4 mvPos = uView * vec4(pos, 1.0);
          float depthSize = 36.0 / max(0.5, -mvPos.z);
          float audioBoost = 1.0 + maxRippleAmp * 0.7 + edgeBoost * 0.55 + uBeat * 0.30 + uBurstAmt * 0.45;
          float sz = clamp(depthSize * audioBoost, 1.05, 4.95);
          if (uPreset > 4.5) {
            float flowDrive = uBass * 0.070 + uMid * 0.046 + uTreble * 0.060 + uBurstAmt * 0.090 + uBeat * 0.055;
            sz = clamp(depthSize * (1.05 + flowDrive), 1.00, 5.45);
          } else if (uPreset > 3.5) {
            float ringDrive = uBass * 0.30 + uMid * 0.18 + uTreble * 0.22 + uBeat * 0.30;
            sz = clamp(depthSize * (0.90 + ringDrive * 0.62), 1.05, 3.90);
          }
          gl_PointSize = sz * uPixel * uPointScale * uBloomSize;
          gl_Position = uProj * mvPos;
        }
    """.trimIndent()

    private val mainFragSrc = """
        #version 300 es
        precision highp float;
        uniform sampler2D uDotTex;
        uniform float uAlpha, uBackdropAdapt;
        in vec3 vColor;
        in float vBright, vRipple, vEdgeBoost, vAlpha, vSourceLum;
        out vec4 fragColor;
        void main() {
          vec4 tex = texture(uDotTex, gl_PointCoord);
          if (tex.a < 0.02) discard;
          vec3 col = vColor * vBright;
          col = mix(col, col * 1.3 + vec3(0.05), vEdgeBoost * 0.35);
          col = mix(col, col * 1.2, vRipple * 0.4);
          float keepBlack = 1.0 - smoothstep(0.025, 0.115, vSourceLum);
          float nonBlack = 1.0 - keepBlack;
          float dotDist = length(gl_PointCoord - vec2(0.5)) * 2.0;
          float readableRim = smoothstep(0.44, 0.94, dotDist) * (1.0 - smoothstep(0.94, 1.08, dotDist)) * tex.a;
          float outLum = dot(col, vec3(0.299, 0.587, 0.114));
          float lightParticle = smoothstep(0.50, 0.82, outLum) * nonBlack;
          float darkParticle = (1.0 - smoothstep(0.20, 0.50, outLum)) * nonBlack;
          float backdropAdapt = clamp(uBackdropAdapt, 0.0, 1.0);
          if (backdropAdapt > 0.001) {
            col = mix(col, vec3(0.0), readableRim * lightParticle * (0.38 + backdropAdapt * 0.30));
            col = mix(col, vec3(1.0), readableRim * darkParticle * (0.20 + backdropAdapt * 0.12));
          }
          col = clamp(col, vec3(0.0), vec3(1.55));
          fragColor = vec4(col, tex.a * uAlpha * vAlpha);
        }
    """.trimIndent()

    private val bloomFragSrc = """
        #version 300 es
        precision highp float;
        uniform sampler2D uDotTex;
        uniform float uAlpha, uBloomStrength, uBackdropAdapt;
        in vec3 vColor;
        in float vBright, vRipple, vEdgeBoost, vAlpha, vSourceLum;
        out vec4 fragColor;
        void main() {
          vec4 tex = texture(uDotTex, gl_PointCoord);
          if (tex.a < 0.01) discard;
          float soft = tex.a * tex.a;
          vec3 col = vColor * (0.55 + vBright * 0.62);
          col = mix(col, col + vec3(0.22, 0.18, 0.10), vEdgeBoost * 0.35);
          col = clamp(col, vec3(0.0), vec3(1.75));
          float pulse = 1.0 + vRipple * 0.65;
          float keepBlack = 1.0 - smoothstep(0.025, 0.115, vSourceLum);
          float bloomKeep = 1.0 - keepBlack * 0.92;
          float outLum = dot(col, vec3(0.299, 0.587, 0.114));
          float backdropAdapt = clamp(uBackdropAdapt, 0.0, 1.0);
          if (backdropAdapt > 0.001) {
            float brightAvoid = smoothstep(0.48, 0.84, outLum) * backdropAdapt;
            bloomKeep *= 1.0 - brightAvoid * 0.34;
          }
          fragColor = vec4(col, soft * uAlpha * uBloomStrength * pulse * 0.50 * vAlpha * bloomKeep);
        }
    """.trimIndent()

    private val bgStarVertSrc = """
        #version 300 es
        precision highp float;
        layout(location = 0) in float aSeed;
        layout(location = 1) in float aLane;
        layout(location = 2) in float aDepthSeed;
        uniform mat4 uView;
        uniform mat4 uProj;
        uniform float uTime, uBass, uTreble, uBeat, uEnergy, uPixel, uAlpha;
        uniform vec3 uTintColor;
        out vec3 vColor;
        out float vAlpha, vTwinkle;

        float hash11(float p){ return fract(sin(p * 127.1) * 43758.5453123); }

        void main() {
          float band = floor(aLane * 6.0);
          float local = fract(aLane * 6.0);
          float bandN = (band + 0.5) / 6.0;
          float seed = aSeed + band * 19.17;
          float flow = fract(hash11(seed * 2.13) + uTime * (0.0022 + bandN * 0.0028 + hash11(seed * 5.1) * 0.0034));
          float arc = (flow - 0.5) * 6.2831853 * (0.68 + bandN * 0.46) + bandN * 2.4 + hash11(seed) * 6.2831853;
          float wave = sin(arc * (1.18 + bandN * 0.28) + uTime * (0.014 + bandN * 0.012) + seed * 0.07);
          float radius = 7.2 + bandN * 15.8 + hash11(seed * 3.7) * 6.2 + local * 1.8;
          vec3 pos;
          pos.x = cos(arc * 0.76 + bandN * 0.84) * radius + (flow - 0.5) * (18.0 + bandN * 14.0);
          pos.y = (bandN - 0.5) * 13.2 + wave * (1.5 + bandN * 1.4) + (local - 0.5) * 1.2;
          pos.z = mix(-31.0, -4.8, aDepthSeed) + wave * 1.2 + sin(uTime * (0.018 + hash11(seed) * 0.032) + seed) * 1.0;

          float twinkle = pow(0.5 + 0.5 * sin(uTime * (0.22 + hash11(seed * 4.0) * 0.44) + seed * 9.0), 5.0);
          float ridge = exp(-pow((local - (0.42 + hash11(seed * 6.0) * 0.16)) / (0.22 + hash11(seed * 7.0) * 0.10), 2.0));
          float dust = smoothstep(0.20, 0.98, hash11(seed * 8.0 + band));
          vec3 cool = mix(vec3(0.34, 0.76, 1.0), vec3(0.60, 0.44, 1.0), bandN);
          vec3 warm = vec3(1.0, 0.78, 0.58);
          vec3 tint = max(uTintColor, vec3(0.08));
          vColor = mix(cool, warm, ridge * 0.35 + uBass * 0.06);
          vColor = mix(vColor, tint, 0.22);
          vTwinkle = twinkle;
          vAlpha = uAlpha * dust * (0.10 + ridge * 0.52 + twinkle * 0.32 + uBeat * 0.05) * (0.88 + uEnergy * 0.18);

          vec4 mv = uView * vec4(pos, 1.0);
          float depthSize = 30.0 / max(0.65, -mv.z);
          float size = 1.10 + ridge * 2.40 + twinkle * 2.80 + uTreble * 0.80 + uBeat * 0.50;
          gl_PointSize = clamp(size * depthSize * uPixel, 0.75, 5.60);
          gl_Position = uProj * mv;
        }
    """.trimIndent()

    private val bgStarFragSrc = """
        #version 300 es
        precision highp float;
        uniform sampler2D uDotTex;
        in vec3 vColor;
        in float vAlpha, vTwinkle;
        out vec4 fragColor;
        void main() {
          vec4 tex = texture(uDotTex, gl_PointCoord);
          if (tex.a < 0.02) discard;
          vec3 col = clamp(vColor * (0.66 + vTwinkle * 0.72), vec3(0.0), vec3(1.45));
          fragColor = vec4(col, tex.a * vAlpha);
        }
    """.trimIndent()

    override fun init() {
        mainProg = GlUtils.linkProgram(commonParticleVertBody, mainFragSrc)
        bloomProg = GlUtils.linkProgram(commonParticleVertBody, bloomFragSrc)
        bgStarProg = GlUtils.linkProgram(bgStarVertSrc, bgStarFragSrc)

        // Build gridSize x gridSize particle attributes: x, y, z, u, v, rand
        val g = gridSize.coerceIn(96, 184)
        particleCount = g * g
        val verts = FloatArray(particleCount * 6)
        val rng = Random(20261224)
        val texelStep = 1f / g
        var p = 0
        for (i in 0 until particleCount) {
            val gx = i % g
            val gy = i / g
            val u = (gx + 0.5f) * texelStep
            val v = (gy + 0.5f) * texelStep
            val px = gx.toFloat() / (g - 1)
            val py = gy.toFloat() / (g - 1)
            verts[p++] = (px - 0.5f) * PLANE_SIZE
            verts[p++] = (py - 0.5f) * PLANE_SIZE
            verts[p++] = 0f
            verts[p++] = u
            verts[p++] = v
            verts[p++] = rng.nextFloat()
        }
        val vaos = IntArray(2)
        GLES30.glGenVertexArrays(2, vaos, 0)
        mainVao = vaos[0]
        bgStarVao = vaos[1]

        GLES30.glBindVertexArray(mainVao)
        mainVbo = GlUtils.createVbo(verts)
        GLES30.glBindBuffer(GLES30.GL_ARRAY_BUFFER, mainVbo)
        GLES30.glEnableVertexAttribArray(0)
        GLES30.glVertexAttribPointer(0, 3, GLES30.GL_FLOAT, false, 24, 0)
        GLES30.glEnableVertexAttribArray(1)
        GLES30.glVertexAttribPointer(1, 2, GLES30.GL_FLOAT, false, 24, 12)
        GLES30.glEnableVertexAttribArray(2)
        GLES30.glVertexAttribPointer(2, 1, GLES30.GL_FLOAT, false, 24, 20)

        // Build 1,400-star background Star River
        val bgVerts = FloatArray(BG_STAR_COUNT * 3)
        var bp = 0
        for (i in 0 until BG_STAR_COUNT) {
            bgVerts[bp++] = rng.nextFloat() * 1000f + i * 0.37f
            bgVerts[bp++] = rng.nextFloat()
            bgVerts[bp++] = rng.nextFloat()
        }
        GLES30.glBindVertexArray(bgStarVao)
        bgStarVbo = GlUtils.createVbo(bgVerts)
        GLES30.glBindBuffer(GLES30.GL_ARRAY_BUFFER, bgStarVbo)
        GLES30.glEnableVertexAttribArray(0)
        GLES30.glVertexAttribPointer(0, 1, GLES30.GL_FLOAT, false, 12, 0)
        GLES30.glEnableVertexAttribArray(1)
        GLES30.glVertexAttribPointer(1, 1, GLES30.GL_FLOAT, false, 12, 4)
        GLES30.glEnableVertexAttribArray(2)
        GLES30.glVertexAttribPointer(2, 1, GLES30.GL_FLOAT, false, 12, 8)
        GLES30.glBindVertexArray(0)

        // Radial dot texture (exact 4-stop gradient)
        dotTex = GlUtils.createTexture2D(linear = true, clamp = true)
        val dotBmp = Bitmap.createBitmap(64, 64, Bitmap.Config.ARGB_8888)
        val dotCanvas = Canvas(dotBmp)
        val dotPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            shader = RadialGradient(
                32f, 32f, 31f,
                intArrayOf(
                    Color.argb(245, 255, 255, 255),
                    Color.argb(199, 255, 255, 255),
                    Color.argb(56, 255, 255, 255),
                    Color.argb(0, 255, 255, 255)
                ),
                floatArrayOf(0.0f, 0.42f, 0.72f, 1.0f),
                Shader.TileMode.CLAMP
            )
        }
        dotCanvas.drawRect(0f, 0f, 64f, 64f, dotPaint)
        GlUtils.uploadBitmap(dotTex, dotBmp)
        dotBmp.recycle()

        // Default fallback cover & edge textures
        coverTex = GlUtils.createTexture2D(linear = true, clamp = true)
        prevCoverTex = GlUtils.createTexture2D(linear = true, clamp = true)
        edgeTex = GlUtils.createTexture2D(linear = true, clamp = true)
        val fallback = Bitmap.createBitmap(4, 4, Bitmap.Config.ARGB_8888).apply { eraseColor(Color.rgb(28, 28, 40)) }
        GlUtils.uploadBitmap(coverTex, fallback)
        GlUtils.uploadBitmap(prevCoverTex, fallback)
        fallback.eraseColor(Color.argb(255, 128, 0, 128))
        GlUtils.uploadBitmap(edgeTex, fallback)
        fallback.recycle()
    }

    override fun onCoverUpdated(bitmap: Bitmap?, palette: StagePalette) {
        this.palette = palette
        if (bitmap == null || bitmap.isRecycled) {
            hasCover = 0f
            hasDepth = 0f
            return
        }
        // Shift old cover into prevCoverTex for smooth crossfade
        lastCoverBitmap?.let { old ->
            if (!old.isRecycled) GlUtils.uploadBitmap(prevCoverTex, old)
        }
        GlUtils.uploadBitmap(coverTex, bitmap)
        colorMixT = if (lastCoverBitmap == null) 1f else 0f
        lastCoverBitmap = bitmap
        hasCover = 1f
        burstAmt = max(burstAmt, 0.28f)

        // Generate 128x128 Sobel Edge + Luminance Depth + Foreground Mask texture
        val edgeBmp = buildEdgeDepthBitmap(bitmap)
        GlUtils.uploadBitmap(edgeTex, edgeBmp)
        edgeBmp.recycle()
        hasDepth = 1f
    }

    private fun buildEdgeDepthBitmap(src: Bitmap): Bitmap {
        val sz = 128
        val small = Bitmap.createScaledBitmap(src, sz, sz, true)
        val pixels = IntArray(sz * sz)
        small.getPixels(pixels, 0, sz, 0, 0, sz, sz)
        val lum = FloatArray(sz * sz)
        for (i in pixels.indices) {
            val c = pixels[i]
            lum[i] = (Color.red(c) * 0.299f + Color.green(c) * 0.587f + Color.blue(c) * 0.114f) / 255f
        }
        val outPx = IntArray(sz * sz)
        for (y in 0 until sz) {
            val ym = (y - 1).coerceAtLeast(0)
            val yp = (y + 1).coerceAtMost(sz - 1)
            val ny = (y / (sz - 1f)) * 2f - 1f
            for (x in 0 until sz) {
                val xm = (x - 1).coerceAtLeast(0)
                val xp = (x + 1).coerceAtMost(sz - 1)
                val nx = (x / (sz - 1f)) * 2f - 1f
                val gx = -lum[ym * sz + xm] + lum[ym * sz + xp] -
                    2f * lum[y * sz + xm] + 2f * lum[y * sz + xp] -
                    lum[yp * sz + xm] + lum[yp * sz + xp]
                val gy = -lum[ym * sz + xm] - 2f * lum[ym * sz + x] - lum[ym * sz + xp] +
                    lum[yp * sz + xm] + 2f * lum[yp * sz + x] + lum[yp * sz + xp]
                val edgeMag = min(1f, kotlin.math.sqrt(gx * gx + gy * gy) * 1.45f)
                val l = lum[y * sz + x]
                val centerWeight = (1f - min(1f, kotlin.math.sqrt(nx * nx + ny * ny) * 0.85f)).coerceIn(0f, 1f)
                val fg = (0.35f + centerWeight * 0.55f + edgeMag * 0.25f).coerceIn(0f, 1f)
                val r = (l * 255f).toInt().coerceIn(0, 255)
                val g = (edgeMag * 255f).toInt().coerceIn(0, 255)
                val b = (fg * 255f).toInt().coerceIn(0, 255)
                outPx[y * sz + x] = Color.argb(r, r, g, b)
            }
        }
        small.recycle()
        val out = Bitmap.createBitmap(sz, sz, Bitmap.Config.ARGB_8888)
        out.setPixels(outPx, 0, sz, 0, 0, sz, sz)
        return out
    }

    private fun updateRipples(timeSec: Float, dt: Float, bass: Float, beat: Float, energy: Float, playing: Boolean) {
        val bassAlpha = (1f - kotlin.math.exp(-2.6f * dt)).coerceIn(0.02f, 0.30f)
        val bassRise = bass - avgBass
        avgBass += bassRise * bassAlpha

        val elapsed = timeSec - lastRippleTime
        val isBeatHit = playing && (
            beat > 0.18f ||
                (bass > 0.20f && bassRise > 0.026f) ||
                (energy > 0.08f && elapsed > 0.85f)
            )
        if (isBeatHit && elapsed > 0.28f) {
            lastRippleTime = timeSec
            val count = if (beat > 0.35f || bass > 0.45f) 3 else 2
            val used = HashSet<Int>()
            for (k in 0 until count) {
                var idx = Random.nextInt(9)
                var tries = 0
                while (used.contains(idx) && tries < 10) {
                    idx = Random.nextInt(9)
                    tries++
                }
                used.add(idx)
                val reg = regions[idx]
                val off = rippleCursor * 4
                rippleBuf[off] = reg[0] + (Random.nextFloat() - 0.5f) * 0.7f
                rippleBuf[off + 1] = reg[1] + (Random.nextFloat() - 0.5f) * 0.7f
                rippleBuf[off + 2] = 0f
                rippleBuf[off + 3] = (0.58f + bass * 1.30f + beat * 0.65f + Random.nextFloat() * 0.20f).coerceIn(0.55f, 1.95f)
                rippleCursor = (rippleCursor + 1) % RIPPLE_MAX
            }
        }
        for (i in 0 until RIPPLE_MAX) {
            val off = i * 4
            if (rippleBuf[off + 3] > 0.005f) {
                rippleBuf[off + 2] += dt
                if (rippleBuf[off + 2] > 2.0f) {
                    rippleBuf[off + 3] = 0f
                    rippleBuf[off + 2] = -10f
                }
            }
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
        if (mainProg == 0) return

        // Exact 1:1 open-source per-preset audio gain shaping (11-main-loop.js)
        val intensity = 0.85f
        var shapedBass = min(0.90f, audio.bass * 1.05f + audio.beat * 0.18f) * intensity
        var shapedMid = min(0.72f, audio.mid * 1.12f) * intensity
        var shapedTreble = min(0.62f, audio.treble * 1.20f) * intensity
        var shapedBeat = audio.beat
        val shapedEnergy = max(audio.energy, audio.beat * 0.30f)
        if (presetIndex >= 4) {
            val isStarRiver = presetIndex == 5
            val rBassG = if (isStarRiver) 1.10f else 1.58f
            val rMidG = if (isStarRiver) 1.16f else 1.82f
            val rTrebG = if (isStarRiver) 1.34f else 2.28f
            val rBeatG = if (isStarRiver) 0.18f else 0.42f
            val rb = audio.bass * rBassG + audio.beat * rBeatG - audio.mid * 0.16f - audio.treble * 0.06f
            val rm = audio.mid * rMidG - audio.bass * 0.14f - audio.treble * 0.07f
            val rt = audio.treble * rTrebG - audio.mid * 0.10f - audio.bass * 0.05f
            shapedBass = Math.pow(((rb - 0.050f) / 0.58f).coerceIn(0f, 1f).toDouble(), 0.72).toFloat() * intensity
            shapedMid = Math.pow(((rm - 0.045f) / 0.46f).coerceIn(0f, 1f).toDouble(), 0.78).toFloat() * intensity
            shapedTreble = Math.pow(((rt - 0.030f) / 0.34f).coerceIn(0f, 1f).toDouble(), 0.84).toFloat() * intensity
            if (isStarRiver) {
                shapedBass = min(shapedBass, 0.46f * intensity)
                shapedMid = min(shapedMid, 0.40f * intensity)
                shapedTreble = min(shapedTreble, 0.36f * intensity)
                shapedBeat *= 0.34f
            }
        }
        val audioSmooth = (1f - kotlin.math.exp(-5.5f * dt)).coerceIn(0.02f, 0.35f)
        smoothBass += (shapedBass - smoothBass) * audioSmooth
        smoothMid += (shapedMid - smoothMid) * audioSmooth
        smoothTreble += (shapedTreble - smoothTreble) * audioSmooth
        smoothBeat += (shapedBeat - smoothBeat) * audioSmooth
        smoothEnergy += (shapedEnergy - smoothEnergy) * audioSmooth
        val shapedAudio = FrameAudio(audio.bins, smoothBass, smoothMid, smoothTreble, smoothEnergy, smoothBeat, audio.playing)

        fadeAlpha = min(1f, fadeAlpha + dt * 2.2f)
        colorMixT = min(1f, colorMixT + dt * 1.55f)
        burstAmt = max(0f, burstAmt - dt * 0.9f)
        if (audio.playing) {
            vinylSpin = (vinylSpin + dt * 0.42f) % 6.2831855f
            tunnelFlow = (tunnelFlow + dt * 0.075f) % 1.0f
        } else {
            tunnelFlow = (tunnelFlow + dt * 0.028f) % 1.0f
        }
        if (presetIndex == 0) {
            updateRipples(timeSec, dt, shapedBass, audio.beat, audio.energy, audio.playing)
        }

        // Compute adaptive DPR-like pixel scale from current GL viewport height & camera distance
        val vp = IntArray(4)
        GLES30.glGetIntegerv(GLES30.GL_VIEWPORT, vp, 0)
        val uPixel = (vp[3].toFloat() / 900f).coerceIn(1.25f, 2.5f)
        val camDist = kotlin.math.sqrt(camPos[0] * camPos[0] + camPos[1] * camPos[1] + camPos[2] * camPos[2])
        val distPointComp = if (presetIndex == 0) (camDist / 6.2f).coerceIn(1.0f, 1.38f) else 1.0f

        GLES30.glClearColor(0.008f, 0.011f, 0.020f, 1f)
        GLES30.glClear(GLES30.GL_COLOR_BUFFER_BIT or GLES30.GL_DEPTH_BUFFER_BIT)
        GLES30.glDisable(GLES30.GL_DEPTH_TEST)
        GLES30.glDepthMask(false)
        GLES30.glEnable(GLES30.GL_BLEND)

        // Pass 1: Background Star River (behind presets 0, 1, 2, 4; off for preset 5 星河)
        if (presetIndex != 5 && bgStarProg != 0) {
            GLES30.glBlendFunc(GLES30.GL_SRC_ALPHA, GLES30.GL_ONE)
            GLES30.glUseProgram(bgStarProg)
            GLES30.glActiveTexture(GLES30.GL_TEXTURE0)
            GLES30.glBindTexture(GLES30.GL_TEXTURE_2D, dotTex)
            GLES30.glUniform1i(GLES30.glGetUniformLocation(bgStarProg, "uDotTex"), 0)
            GLES30.glUniformMatrix4fv(GLES30.glGetUniformLocation(bgStarProg, "uView"), 1, false, viewMat, 0)
            GLES30.glUniformMatrix4fv(GLES30.glGetUniformLocation(bgStarProg, "uProj"), 1, false, projMat, 0)
            GLES30.glUniform1f(GLES30.glGetUniformLocation(bgStarProg, "uTime"), timeSec)
            GLES30.glUniform1f(GLES30.glGetUniformLocation(bgStarProg, "uBass"), audio.bass)
            GLES30.glUniform1f(GLES30.glGetUniformLocation(bgStarProg, "uTreble"), audio.treble)
            GLES30.glUniform1f(GLES30.glGetUniformLocation(bgStarProg, "uBeat"), audio.beat)
            GLES30.glUniform1f(GLES30.glGetUniformLocation(bgStarProg, "uEnergy"), audio.energy)
            GLES30.glUniform1f(GLES30.glGetUniformLocation(bgStarProg, "uPixel"), uPixel)
            GLES30.glUniform1f(GLES30.glGetUniformLocation(bgStarProg, "uAlpha"), 0.78f * fadeAlpha)
            GLES30.glUniform3f(
                GLES30.glGetUniformLocation(bgStarProg, "uTintColor"),
                palette.primaryR, palette.primaryG, palette.primaryB
            )
            GLES30.glBindVertexArray(bgStarVao)
            GLES30.glDrawArrays(GLES30.GL_POINTS, 0, BG_STAR_COUNT)
        }

        // Bind shared textures for particle passes
        GLES30.glActiveTexture(GLES30.GL_TEXTURE0)
        GLES30.glBindTexture(GLES30.GL_TEXTURE_2D, dotTex)
        GLES30.glActiveTexture(GLES30.GL_TEXTURE1)
        GLES30.glBindTexture(GLES30.GL_TEXTURE_2D, coverTex)
        GLES30.glActiveTexture(GLES30.GL_TEXTURE2)
        GLES30.glBindTexture(GLES30.GL_TEXTURE_2D, prevCoverTex)
        GLES30.glActiveTexture(GLES30.GL_TEXTURE3)
        GLES30.glBindTexture(GLES30.GL_TEXTURE_2D, edgeTex)
        GLES30.glBindVertexArray(mainVao)

        // Pass 2: Soft Additive Particle Bloom Halo (gentle luminous ripple highlight on Preset 0 封面粒子)
        if (bloomProg != 0) {
            GLES30.glBlendFunc(GLES30.GL_SRC_ALPHA, GLES30.GL_ONE)
            GLES30.glUseProgram(bloomProg)
            val bSize = if (presetIndex == 0) 1.85f else 2.65f
            val bStr = if (presetIndex == 0) 0.24f else 0.62f
            bindParticleUniforms(bloomProg, viewMat, projMat, timeSec, shapedAudio, uPixel, bloomSize = bSize, pointScale = distPointComp)
            GLES30.glUniform1f(GLES30.glGetUniformLocation(bloomProg, "uBloomStrength"), bStr)
            GLES30.glDrawArrays(GLES30.GL_POINTS, 0, particleCount)
        }

        // Pass 3: Main Crisp Particle Points (Normal Blending)
        GLES30.glBlendFunc(GLES30.GL_SRC_ALPHA, GLES30.GL_ONE_MINUS_SRC_ALPHA)
        GLES30.glUseProgram(mainProg)
        bindParticleUniforms(mainProg, viewMat, projMat, timeSec, shapedAudio, uPixel, bloomSize = 1.0f, pointScale = distPointComp)
        GLES30.glDrawArrays(GLES30.GL_POINTS, 0, particleCount)

        GLES30.glBindVertexArray(0)
        GLES30.glDepthMask(true)
    }

    private fun bindParticleUniforms(
        prog: Int,
        viewMat: FloatArray,
        projMat: FloatArray,
        timeSec: Float,
        audio: FrameAudio,
        uPixel: Float,
        bloomSize: Float,
        pointScale: Float = 1.0f
    ) {
        GLES30.glUniformMatrix4fv(GLES30.glGetUniformLocation(prog, "uView"), 1, false, viewMat, 0)
        GLES30.glUniformMatrix4fv(GLES30.glGetUniformLocation(prog, "uProj"), 1, false, projMat, 0)
        GLES30.glUniform1i(GLES30.glGetUniformLocation(prog, "uDotTex"), 0)
        GLES30.glUniform1i(GLES30.glGetUniformLocation(prog, "uCoverTex"), 1)
        GLES30.glUniform1i(GLES30.glGetUniformLocation(prog, "uPrevCoverTex"), 2)
        GLES30.glUniform1i(GLES30.glGetUniformLocation(prog, "uEdgeTex"), 3)
        GLES30.glUniform1f(GLES30.glGetUniformLocation(prog, "uTime"), timeSec)
        GLES30.glUniform1f(GLES30.glGetUniformLocation(prog, "uBass"), audio.bass)
        GLES30.glUniform1f(GLES30.glGetUniformLocation(prog, "uMid"), audio.mid)
        GLES30.glUniform1f(GLES30.glGetUniformLocation(prog, "uTreble"), audio.treble)
        GLES30.glUniform1f(GLES30.glGetUniformLocation(prog, "uBeat"), audio.beat)
        GLES30.glUniform1f(GLES30.glGetUniformLocation(prog, "uEnergy"), audio.energy)
        GLES30.glUniform1f(GLES30.glGetUniformLocation(prog, "uBurstAmt"), burstAmt)
        GLES30.glUniform1f(GLES30.glGetUniformLocation(prog, "uPreset"), presetIndex.toFloat())
        GLES30.glUniform1f(GLES30.glGetUniformLocation(prog, "uIntensity"), if (presetIndex == 0) 1.08f else 0.85f)
        GLES30.glUniform1f(GLES30.glGetUniformLocation(prog, "uDepth"), if (presetIndex == 0) 0.58f else 0.85f)
        GLES30.glUniform1f(GLES30.glGetUniformLocation(prog, "uPointScale"), pointScale)
        GLES30.glUniform1f(GLES30.glGetUniformLocation(prog, "uSpeed"), 1.0f)
        GLES30.glUniform1f(GLES30.glGetUniformLocation(prog, "uVinylSpin"), vinylSpin)
        GLES30.glUniform1f(GLES30.glGetUniformLocation(prog, "uTunnelFlow"), tunnelFlow)
        GLES30.glUniform1f(GLES30.glGetUniformLocation(prog, "uColorBoost"), 1.12f)
        GLES30.glUniform1f(GLES30.glGetUniformLocation(prog, "uCoverRes"), gridSize / 118f)
        GLES30.glUniform1f(GLES30.glGetUniformLocation(prog, "uBgFade"), 0.20f)
        GLES30.glUniform1f(GLES30.glGetUniformLocation(prog, "uHasCover"), hasCover)
        GLES30.glUniform1f(GLES30.glGetUniformLocation(prog, "uHasDepth"), hasDepth)
        GLES30.glUniform1f(GLES30.glGetUniformLocation(prog, "uEdgeEnabled"), if (presetIndex == 0) 0.35f else 1.0f)
        GLES30.glUniform1f(GLES30.glGetUniformLocation(prog, "uPixel"), uPixel)
        GLES30.glUniform1f(GLES30.glGetUniformLocation(prog, "uColorMixT"), colorMixT)
        GLES30.glUniform1f(GLES30.glGetUniformLocation(prog, "uBloomSize"), bloomSize)
        GLES30.glUniform1f(GLES30.glGetUniformLocation(prog, "uAlpha"), fadeAlpha)
        GLES30.glUniform1f(GLES30.glGetUniformLocation(prog, "uBackdropAdapt"), 0.0f)
        GLES30.glUniform4fv(GLES30.glGetUniformLocation(prog, "uRipples"), RIPPLE_MAX, rippleBuf, 0)
        GLES30.glUniform1i(GLES30.glGetUniformLocation(prog, "uRippleCount"), if (presetIndex == 0) RIPPLE_MAX else 0)
    }

    override fun dispose() {
        val texs = intArrayOf(dotTex, coverTex, prevCoverTex, edgeTex).filter { it != 0 }.toIntArray()
        if (texs.isNotEmpty()) GLES30.glDeleteTextures(texs.size, texs, 0)
        val vaos = intArrayOf(mainVao, bgStarVao).filter { it != 0 }.toIntArray()
        if (vaos.isNotEmpty()) GLES30.glDeleteVertexArrays(vaos.size, vaos, 0)
        val vbos = intArrayOf(mainVbo, bgStarVbo).filter { it != 0 }.toIntArray()
        if (vbos.isNotEmpty()) GLES30.glDeleteBuffers(vbos.size, vbos, 0)
        if (mainProg != 0) GLES30.glDeleteProgram(mainProg)
        if (bloomProg != 0) GLES30.glDeleteProgram(bloomProg)
        if (bgStarProg != 0) GLES30.glDeleteProgram(bgStarProg)
        lastCoverBitmap = null
    }
}
