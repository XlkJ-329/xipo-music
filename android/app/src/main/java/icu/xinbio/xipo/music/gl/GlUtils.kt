package icu.xinbio.xipo.music.gl

import android.graphics.Bitmap
import android.opengl.GLES30
import android.opengl.GLUtils
import android.util.Log
import java.nio.ByteBuffer
import java.nio.ByteOrder
import java.nio.FloatBuffer
import java.nio.IntBuffer

object GlUtils {
    private const val TAG = "XipoGL"

    fun createFloatBuffer(data: FloatArray): FloatBuffer {
        return ByteBuffer.allocateDirect(data.size * 4)
            .order(ByteOrder.nativeOrder())
            .asFloatBuffer()
            .apply {
                put(data)
                position(0)
            }
    }

    fun createIntBuffer(data: IntArray): IntBuffer {
        return ByteBuffer.allocateDirect(data.size * 4)
            .order(ByteOrder.nativeOrder())
            .asIntBuffer()
            .apply {
                put(data)
                position(0)
            }
    }

    fun compileShader(type: Int, source: String): Int {
        val shader = GLES30.glCreateShader(type)
        GLES30.glShaderSource(shader, source)
        GLES30.glCompileShader(shader)
        val status = IntArray(1)
        GLES30.glGetShaderiv(shader, GLES30.GL_COMPILE_STATUS, status, 0)
        if (status[0] == 0) {
            val log = GLES30.glGetShaderInfoLog(shader)
            Log.e(TAG, "Shader compile error:\n$log\n---SRC---\n${source.take(400)}")
            GLES30.glDeleteShader(shader)
            return 0
        }
        return shader
    }

    fun linkProgram(vertSrc: String, fragSrc: String): Int {
        val vs = compileShader(GLES30.GL_VERTEX_SHADER, vertSrc)
        val fs = compileShader(GLES30.GL_FRAGMENT_SHADER, fragSrc)
        if (vs == 0 || fs == 0) {
            if (vs != 0) GLES30.glDeleteShader(vs)
            if (fs != 0) GLES30.glDeleteShader(fs)
            return 0
        }
        val prog = GLES30.glCreateProgram()
        GLES30.glAttachShader(prog, vs)
        GLES30.glAttachShader(prog, fs)
        GLES30.glLinkProgram(prog)
        val status = IntArray(1)
        GLES30.glGetProgramiv(prog, GLES30.GL_LINK_STATUS, status, 0)
        GLES30.glDeleteShader(vs)
        GLES30.glDeleteShader(fs)
        if (status[0] == 0) {
            val log = GLES30.glGetProgramInfoLog(prog)
            Log.e(TAG, "Program link error:\n$log")
            GLES30.glDeleteProgram(prog)
            return 0
        }
        return prog
    }

    fun createTexture2D(linear: Boolean = true, clamp: Boolean = true): Int {
        val ids = IntArray(1)
        GLES30.glGenTextures(1, ids, 0)
        val tex = ids[0]
        GLES30.glBindTexture(GLES30.GL_TEXTURE_2D, tex)
        val filter = if (linear) GLES30.GL_LINEAR else GLES30.GL_NEAREST
        val wrap = if (clamp) GLES30.GL_CLAMP_TO_EDGE else GLES30.GL_REPEAT
        GLES30.glTexParameteri(GLES30.GL_TEXTURE_2D, GLES30.GL_TEXTURE_MIN_FILTER, filter)
        GLES30.glTexParameteri(GLES30.GL_TEXTURE_2D, GLES30.GL_TEXTURE_MAG_FILTER, filter)
        GLES30.glTexParameteri(GLES30.GL_TEXTURE_2D, GLES30.GL_TEXTURE_WRAP_S, wrap)
        GLES30.glTexParameteri(GLES30.GL_TEXTURE_2D, GLES30.GL_TEXTURE_WRAP_T, wrap)
        GLES30.glBindTexture(GLES30.GL_TEXTURE_2D, 0)
        return tex
    }

    fun uploadBitmap(texId: Int, bitmap: Bitmap) {
        GLES30.glBindTexture(GLES30.GL_TEXTURE_2D, texId)
        GLUtils.texImage2D(GLES30.GL_TEXTURE_2D, 0, bitmap, 0)
        GLES30.glBindTexture(GLES30.GL_TEXTURE_2D, 0)
    }

    fun createVbo(data: FloatArray, usage: Int = GLES30.GL_STATIC_DRAW): Int {
        val ids = IntArray(1)
        GLES30.glGenBuffers(1, ids, 0)
        GLES30.glBindBuffer(GLES30.GL_ARRAY_BUFFER, ids[0])
        val buf = createFloatBuffer(data)
        GLES30.glBufferData(GLES30.GL_ARRAY_BUFFER, data.size * 4, buf, usage)
        GLES30.glBindBuffer(GLES30.GL_ARRAY_BUFFER, 0)
        return ids[0]
    }

    fun createIbo(indices: IntArray): Int {
        val ids = IntArray(1)
        GLES30.glGenBuffers(1, ids, 0)
        GLES30.glBindBuffer(GLES30.GL_ELEMENT_ARRAY_BUFFER, ids[0])
        val buf = createIntBuffer(indices)
        GLES30.glBufferData(GLES30.GL_ELEMENT_ARRAY_BUFFER, indices.size * 4, buf, GLES30.GL_STATIC_DRAW)
        GLES30.glBindBuffer(GLES30.GL_ELEMENT_ARRAY_BUFFER, 0)
        return ids[0]
    }
}

/**
 * Multi-Pass Offscreen FBO + Separable Gaussian Bloom Post-Processing Pipeline (OpenGL ES 3.0).
 * Gives glowing sonic peaks, star rivers, and 3D spatial lyrics genuine cinema HDR glow.
 */
class BloomPipeline {
    private var sceneFbo = 0
    private var sceneColorTex = 0
    private var sceneDepthRbo = 0

    private var pingFbo = 0
    private var pingTex = 0
    private var pongFbo = 0
    private var pongTex = 0

    private var quadVao = 0
    private var quadVbo = 0

    private var extractProg = 0
    private var blurProg = 0
    private var compositeProg = 0

    private var fullW = 0
    private var fullH = 0
    private var bloomW = 0
    private var bloomH = 0

    private val quadVert = """
        #version 300 es
        layout(location = 0) in vec2 aPos;
        out vec2 vUv;
        void main() {
            vUv = aPos * 0.5 + 0.5;
            gl_Position = vec4(aPos, 0.0, 1.0);
        }
    """.trimIndent()

    private val extractFrag = """
        #version 300 es
        precision mediump float;
        in vec2 vUv;
        uniform sampler2D uScene;
        out vec4 fragColor;
        void main() {
            vec3 c = texture(uScene, vUv).rgb;
            float lum = dot(c, vec3(0.2126, 0.7152, 0.0722));
            float soft = smoothstep(0.76, 1.28, lum);
            fragColor = vec4(c * soft, 1.0);
        }
    """.trimIndent()

    private val blurFrag = """
        #version 300 es
        precision mediump float;
        in vec2 vUv;
        uniform sampler2D uTex;
        uniform vec2 uDir;
        out vec4 fragColor;
        void main() {
            vec3 res = texture(uTex, vUv).rgb * 0.227027;
            res += texture(uTex, vUv + uDir * 1.384615).rgb * 0.316216;
            res += texture(uTex, vUv - uDir * 1.384615).rgb * 0.316216;
            res += texture(uTex, vUv + uDir * 3.230769).rgb * 0.070270;
            res += texture(uTex, vUv - uDir * 3.230769).rgb * 0.070270;
            fragColor = vec4(res, 1.0);
        }
    """.trimIndent()

    private val compositeFrag = """
        #version 300 es
        precision mediump float;
        in vec2 vUv;
        uniform sampler2D uScene;
        uniform sampler2D uBloom;
        uniform float uStrength;
        out vec4 fragColor;
        void main() {
            vec3 base = texture(uScene, vUv).rgb;
            vec3 glow = texture(uBloom, vUv).rgb * uStrength;
            vec3 col = base + glow;
            // Subtle filmic highlight rolloff so incandescent peaks never clip harshly
            col = col / (vec3(1.0) + col * 0.16);
            fragColor = vec4(col, 1.0);
        }
    """.trimIndent()

    fun init() {
        extractProg = GlUtils.linkProgram(quadVert, extractFrag)
        blurProg = GlUtils.linkProgram(quadVert, blurFrag)
        compositeProg = GlUtils.linkProgram(quadVert, compositeFrag)

        val vaos = IntArray(1)
        GLES30.glGenVertexArrays(1, vaos, 0)
        quadVao = vaos[0]
        GLES30.glBindVertexArray(quadVao)
        quadVbo = GlUtils.createVbo(floatArrayOf(-1f, -1f, 1f, -1f, -1f, 1f, 1f, 1f))
        GLES30.glBindBuffer(GLES30.GL_ARRAY_BUFFER, quadVbo)
        GLES30.glEnableVertexAttribArray(0)
        GLES30.glVertexAttribPointer(0, 2, GLES30.GL_FLOAT, false, 8, 0)
        GLES30.glBindVertexArray(0)
    }

    fun resize(width: Int, height: Int) {
        if (width <= 0 || height <= 0) return
        if (width == fullW && height == fullH && sceneFbo != 0) return
        releaseFramebuffers()

        fullW = width
        fullH = height
        bloomW = (width / 4).coerceAtLeast(64)
        bloomH = (height / 4).coerceAtLeast(64)

        // Main offscreen FBO (color + depth)
        val fbos = IntArray(3)
        GLES30.glGenFramebuffers(3, fbos, 0)
        sceneFbo = fbos[0]
        pingFbo = fbos[1]
        pongFbo = fbos[2]

        sceneColorTex = createColorAttachment(fullW, fullH)
        val rbos = IntArray(1)
        GLES30.glGenRenderbuffers(1, rbos, 0)
        sceneDepthRbo = rbos[0]
        GLES30.glBindRenderbuffer(GLES30.GL_RENDERBUFFER, sceneDepthRbo)
        GLES30.glRenderbufferStorage(GLES30.GL_RENDERBUFFER, GLES30.GL_DEPTH_COMPONENT24, fullW, fullH)
        GLES30.glBindFramebuffer(GLES30.GL_FRAMEBUFFER, sceneFbo)
        GLES30.glFramebufferTexture2D(GLES30.GL_FRAMEBUFFER, GLES30.GL_COLOR_ATTACHMENT0, GLES30.GL_TEXTURE_2D, sceneColorTex, 0)
        GLES30.glFramebufferRenderbuffer(GLES30.GL_FRAMEBUFFER, GLES30.GL_DEPTH_ATTACHMENT, GLES30.GL_RENDERBUFFER, sceneDepthRbo)

        // Ping-pong quarter-res bloom FBOs
        pingTex = createColorAttachment(bloomW, bloomH)
        GLES30.glBindFramebuffer(GLES30.GL_FRAMEBUFFER, pingFbo)
        GLES30.glFramebufferTexture2D(GLES30.GL_FRAMEBUFFER, GLES30.GL_COLOR_ATTACHMENT0, GLES30.GL_TEXTURE_2D, pingTex, 0)

        pongTex = createColorAttachment(bloomW, bloomH)
        GLES30.glBindFramebuffer(GLES30.GL_FRAMEBUFFER, pongFbo)
        GLES30.glFramebufferTexture2D(GLES30.GL_FRAMEBUFFER, GLES30.GL_COLOR_ATTACHMENT0, GLES30.GL_TEXTURE_2D, pongTex, 0)

        GLES30.glBindFramebuffer(GLES30.GL_FRAMEBUFFER, 0)
    }

    private fun createColorAttachment(w: Int, h: Int): Int {
        val tex = GlUtils.createTexture2D(linear = true, clamp = true)
        GLES30.glBindTexture(GLES30.GL_TEXTURE_2D, tex)
        GLES30.glTexImage2D(GLES30.GL_TEXTURE_2D, 0, GLES30.GL_RGBA8, w, h, 0, GLES30.GL_RGBA, GLES30.GL_UNSIGNED_BYTE, null)
        GLES30.glBindTexture(GLES30.GL_TEXTURE_2D, 0)
        return tex
    }

    fun beginSceneCapture() {
        if (sceneFbo == 0) return
        GLES30.glBindFramebuffer(GLES30.GL_FRAMEBUFFER, sceneFbo)
        GLES30.glViewport(0, 0, fullW, fullH)
    }

    fun finishAndComposite(screenW: Int, screenH: Int, bloomStrength: Float) {
        if (sceneFbo == 0 || extractProg == 0 || blurProg == 0 || compositeProg == 0) return

        GLES30.glDisable(GLES30.GL_DEPTH_TEST)
        GLES30.glDisable(GLES30.GL_BLEND)
        GLES30.glBindVertexArray(quadVao)

        if (bloomStrength > 0.02f) {
            // 1. Bright-pass extract into pingFbo
            GLES30.glBindFramebuffer(GLES30.GL_FRAMEBUFFER, pingFbo)
            GLES30.glViewport(0, 0, bloomW, bloomH)
            GLES30.glUseProgram(extractProg)
            GLES30.glActiveTexture(GLES30.GL_TEXTURE0)
            GLES30.glBindTexture(GLES30.GL_TEXTURE_2D, sceneColorTex)
            GLES30.glUniform1i(GLES30.glGetUniformLocation(extractProg, "uScene"), 0)
            GLES30.glDrawArrays(GLES30.GL_TRIANGLE_STRIP, 0, 4)

            // 2. Separable Gaussian blur (2 iterations for wide velvety glow)
            GLES30.glUseProgram(blurProg)
            val uTex = GLES30.glGetUniformLocation(blurProg, "uTex")
            val uDir = GLES30.glGetUniformLocation(blurProg, "uDir")
            GLES30.glUniform1i(uTex, 0)
            for (pass in 0 until 2) {
                val spread = 1.0f + pass * 0.9f
                // Horizontal: ping -> pong
                GLES30.glBindFramebuffer(GLES30.GL_FRAMEBUFFER, pongFbo)
                GLES30.glBindTexture(GLES30.GL_TEXTURE_2D, pingTex)
                GLES30.glUniform2f(uDir, spread / bloomW, 0f)
                GLES30.glDrawArrays(GLES30.GL_TRIANGLE_STRIP, 0, 4)
                // Vertical: pong -> ping
                GLES30.glBindFramebuffer(GLES30.GL_FRAMEBUFFER, pingFbo)
                GLES30.glBindTexture(GLES30.GL_TEXTURE_2D, pongTex)
                GLES30.glUniform2f(uDir, 0f, spread / bloomH)
                GLES30.glDrawArrays(GLES30.GL_TRIANGLE_STRIP, 0, 4)
            }
        }

        // 3. Final composite onto default framebuffer
        GLES30.glBindFramebuffer(GLES30.GL_FRAMEBUFFER, 0)
        GLES30.glViewport(0, 0, screenW, screenH)
        GLES30.glUseProgram(compositeProg)
        GLES30.glActiveTexture(GLES30.GL_TEXTURE0)
        GLES30.glBindTexture(GLES30.GL_TEXTURE_2D, sceneColorTex)
        GLES30.glUniform1i(GLES30.glGetUniformLocation(compositeProg, "uScene"), 0)

        GLES30.glActiveTexture(GLES30.GL_TEXTURE1)
        GLES30.glBindTexture(GLES30.GL_TEXTURE_2D, pingTex)
        GLES30.glUniform1i(GLES30.glGetUniformLocation(compositeProg, "uBloom"), 1)
        GLES30.glUniform1f(GLES30.glGetUniformLocation(compositeProg, "uStrength"), bloomStrength)
        GLES30.glDrawArrays(GLES30.GL_TRIANGLE_STRIP, 0, 4)

        GLES30.glBindVertexArray(0)
        GLES30.glActiveTexture(GLES30.GL_TEXTURE0)
    }

    private fun releaseFramebuffers() {
        val fbos = intArrayOf(sceneFbo, pingFbo, pongFbo).filter { it != 0 }.toIntArray()
        if (fbos.isNotEmpty()) GLES30.glDeleteFramebuffers(fbos.size, fbos, 0)
        val texs = intArrayOf(sceneColorTex, pingTex, pongTex).filter { it != 0 }.toIntArray()
        if (texs.isNotEmpty()) GLES30.glDeleteTextures(texs.size, texs, 0)
        if (sceneDepthRbo != 0) GLES30.glDeleteRenderbuffers(1, intArrayOf(sceneDepthRbo), 0)
        sceneFbo = 0; pingFbo = 0; pongFbo = 0
        sceneColorTex = 0; pingTex = 0; pongTex = 0; sceneDepthRbo = 0
    }

    fun dispose() {
        releaseFramebuffers()
        if (quadVao != 0) GLES30.glDeleteVertexArrays(1, intArrayOf(quadVao), 0)
        if (quadVbo != 0) GLES30.glDeleteBuffers(1, intArrayOf(quadVbo), 0)
        if (extractProg != 0) GLES30.glDeleteProgram(extractProg)
        if (blurProg != 0) GLES30.glDeleteProgram(blurProg)
        if (compositeProg != 0) GLES30.glDeleteProgram(compositeProg)
        quadVao = 0; quadVbo = 0; extractProg = 0; blurProg = 0; compositeProg = 0
    }
}
