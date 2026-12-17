@file:androidx.annotation.OptIn(androidx.media3.common.util.UnstableApi::class)

package de.mm20.launcher2.ui.camera

import android.content.Context
import android.opengl.GLES20.*
import android.opengl.GLES30.GL_R8
import android.opengl.GLES30.GL_RED
import androidx.media3.common.VideoFrameProcessingException
import androidx.media3.common.util.GlProgram
import androidx.media3.common.util.GlRect
import androidx.media3.common.GlTextureInfo
import androidx.media3.common.util.GlUtil
import androidx.media3.common.util.Size
import androidx.media3.effect.BaseGlShaderProgram
import androidx.media3.effect.ByteBufferGlEffect
import androidx.media3.effect.GlEffect
import com.google.common.util.concurrent.Futures
import com.google.common.util.concurrent.ListenableFuture
import org.tensorflow.lite.Interpreter
import java.nio.ByteBuffer
import java.nio.ByteOrder
import kotlin.math.roundToInt

private const val VERTEX = """
    attribute vec4 aPosition;
    varying vec2 uv;
    void main() {
      gl_Position = aPosition;
      uv = aPosition.xy * 0.5 + 0.5;
    }
"""

private const val NIGHT = """
    precision mediump float;
    uniform sampler2D source;
    uniform vec2 stepSize;
    varying vec2 uv;
    float luma(vec3 c) { return dot(c, vec3(0.299, 0.587, 0.114)); }
    vec3 neighbor(vec2 offset, float center, inout float total) {
      vec3 value = texture2D(source, uv + offset * stepSize).rgb;
      float weight = 1.0 - smoothstep(0.02, 0.10, abs(luma(value) - center));
      total += weight;
      return value * weight;
    }
    void main() {
      vec3 color = texture2D(source, uv).rgb;
      float center = luma(color);
      float weight = 2.0;
      vec3 smoothColor = color * weight;
      smoothColor += neighbor(vec2(1.0, 0.0), center, weight);
      smoothColor += neighbor(vec2(-1.0, 0.0), center, weight);
      smoothColor += neighbor(vec2(0.0, 1.0), center, weight);
      smoothColor += neighbor(vec2(0.0, -1.0), center, weight);
      float shadows = 1.0 - smoothstep(0.12, 0.50, center);
      color = mix(color, smoothColor / weight, shadows * 0.85);
      float lifted = pow(luma(color), 0.68);
      float scale = mix(1.0, min(2.7, lifted / max(luma(color), 0.003)), shadows);
      gl_FragColor = vec4(clamp(color * scale, 0.0, 1.0), 1.0);
    }
"""

private const val PORTRAIT = """
    precision mediump float;
    uniform sampler2D source;
    uniform sampler2D person;
    uniform vec2 stepSize;
    varying vec2 uv;
    float foreground(vec2 p) { return smoothstep(0.24, 0.75, texture2D(person, p).r); }
    vec3 neighbor(vec2 offset, inout float total) {
      vec2 p = uv + offset * stepSize;
      float weight = 1.0 - foreground(p);
      total += weight;
      return texture2D(source, p).rgb * weight;
    }
    void main() {
      vec3 color = texture2D(source, uv).rgb;
      float sharp = foreground(uv);
      float weight = 1.0 - sharp;
      vec3 blur = color * weight;
      blur += neighbor(vec2(1.0, 0.0), weight);
      blur += neighbor(vec2(-1.0, 0.0), weight);
      blur += neighbor(vec2(0.0, 1.0), weight);
      blur += neighbor(vec2(0.0, -1.0), weight);
      blur += neighbor(vec2(0.72, 0.72), weight);
      blur += neighbor(vec2(-0.72, 0.72), weight);
      blur += neighbor(vec2(0.72, -0.72), weight);
      blur += neighbor(vec2(-0.72, -0.72), weight);
      blur += neighbor(vec2(0.44, 0.13), weight);
      blur += neighbor(vec2(-0.44, -0.13), weight);
      blur += neighbor(vec2(0.13, -0.44), weight);
      blur += neighbor(vec2(-0.13, 0.44), weight);
      gl_FragColor = vec4(mix(blur / max(weight, 0.001), color, sharp), 1.0);
    }
"""

private fun shader(fragment: String) = GlProgram(VERTEX, fragment).apply {
    setBufferAttribute("aPosition", GlUtil.getNormalizedCoordinateBounds(), 4)
}

private fun GlProgram.draw(texture: Int, stepX: Float, stepY: Float, mask: Int? = null) {
    use()
    setSamplerTexIdUniform("source", texture, 0)
    if (mask != null) setSamplerTexIdUniform("person", mask, 1)
    setFloatsUniform("stepSize", floatArrayOf(stepX, stepY))
    bindAttributesAndUniforms()
    glDrawArrays(GL_TRIANGLE_STRIP, 0, 4)
    GlUtil.checkGlError()
}

internal val cameraNightscapeEffect = GlEffect { _, useHdr ->
    val program = shader(NIGHT)
    object : BaseGlShaderProgram(useHdr, 1) {
        private var size = Size(1, 1)
        override fun configure(inputWidth: Int, inputHeight: Int): Size =
            Size(inputWidth, inputHeight).also { size = it }

        override fun drawFrame(inputTexId: Int, presentationTimeUs: Long) {
            program.draw(inputTexId, 1.25f / size.width, 1.25f / size.height)
        }

        override fun release() {
            try { program.delete() } finally { super.release() }
        }
    }
}

internal fun cameraPortraitEffect(context: Context): GlEffect =
    ByteBufferGlEffect(PortraitProcessor(context.applicationContext))

/** MediaPipe runs offline on a small, aspect-preserving input. Only the mask is transferred to the GPU. */
private class PortraitProcessor(private val context: Context) : ByteBufferGlEffect.Processor<ByteArray> {
    private var interpreter: Interpreter? = null
    private var program: GlProgram? = null
    private var sourceCopy = 0
    private var maskTexture = 0
    private var inputSize = Size(1, 1)
    private var scaled = Size(1, 1)
    private val input = direct(MODEL_SIZE * MODEL_SIZE * 3 * Float.SIZE_BYTES)
    private val output = direct(MODEL_SIZE * MODEL_SIZE * Float.SIZE_BYTES)
    private val probabilities = output.asFloatBuffer()
    private var maskUpload = direct(0)

    override fun configure(inputWidth: Int, inputHeight: Int): Size {
        try {
            if (interpreter == null) {
                val bytes = context.assets.open("camera/selfie_segmenter.tflite").use { it.readBytes() }
                val model = direct(bytes.size).apply { put(bytes); rewind() }
                interpreter = Interpreter(model, Interpreter.Options().setNumThreads(2))
            }
            if (program == null) program = shader(PORTRAIT)
            if (sourceCopy != 0) GlUtil.deleteTexture(sourceCopy)
            sourceCopy = 0
            if (maskTexture != 0) GlUtil.deleteTexture(maskTexture)
            maskTexture = 0
            inputSize = Size(inputWidth, inputHeight)
            val scale = MODEL_SIZE.toFloat() / maxOf(inputWidth, inputHeight)
            scaled = Size((inputWidth * scale).roundToInt().coerceIn(1, MODEL_SIZE),
                (inputHeight * scale).roundToInt().coerceIn(1, MODEL_SIZE))
            maskUpload = direct(scaled.width * scaled.height)
            sourceCopy = GlUtil.createTexture(inputWidth, inputHeight, false)
            val textures = IntArray(1)
            glGenTextures(1, textures, 0)
            maskTexture = textures.single()
            glBindTexture(GL_TEXTURE_2D, maskTexture)
            glTexParameteri(GL_TEXTURE_2D, GL_TEXTURE_MIN_FILTER, GL_LINEAR)
            glTexParameteri(GL_TEXTURE_2D, GL_TEXTURE_MAG_FILTER, GL_LINEAR)
            glTexParameteri(GL_TEXTURE_2D, GL_TEXTURE_WRAP_S, GL_CLAMP_TO_EDGE)
            glTexParameteri(GL_TEXTURE_2D, GL_TEXTURE_WRAP_T, GL_CLAMP_TO_EDGE)
            glTexImage2D(GL_TEXTURE_2D, 0, GL_R8, scaled.width, scaled.height, 0, GL_RED, GL_UNSIGNED_BYTE, null)
            GlUtil.checkGlError()
            return scaled
        } catch (e: Exception) {
            throw VideoFrameProcessingException(e)
        }
    }

    override fun getScaledRegion(presentationTimeUs: Long) = GlRect(inputSize.width, inputSize.height)

    override fun processImage(image: ByteBufferGlEffect.Image, presentationTimeUs: Long): ListenableFuture<ByteArray> {
        return try {
            val width = image.width
            val height = image.height
            val insetX = (MODEL_SIZE - width) / 2
            val insetY = (MODEL_SIZE - height) / 2
            // Pads with edge pixels to keep camera aspect and avoid an artificial border.
            input.rewind()
            for (y in 0 until MODEL_SIZE) {
                val sourceY = height - 1 - (y - insetY).coerceIn(0, height - 1)
                for (x in 0 until MODEL_SIZE) {
                    val pixel = (sourceY * width + (x - insetX).coerceIn(0, width - 1)) * 4
                    for (channel in 0..2) {
                        input.putFloat((image.pixelBuffer.get(pixel + channel).toInt() and 0xff) / 255f)
                    }
                }
            }
            input.rewind()
            output.rewind()
            checkNotNull(interpreter).run(input, output)

            // The model stores rows top down; OpenGL samples textures from the bottom.
            val mask = ByteArray(width * height)
            var foregroundPixels = 0
            for (y in 0 until height) {
                val row = (insetY + height - 1 - y) * MODEL_SIZE + insetX
                for (x in 0 until width) {
                    val confidence = probabilities.get(row + x).coerceIn(0f, 1f)
                    if (confidence >= .65f) foregroundPixels++
                    mask[y * width + x] = (confidence * 255f).roundToInt().toByte()
                }
            }
            Futures.immediateFuture(if (foregroundPixels >= maxOf(1, mask.size / 100)) mask else NO_PERSON)
        } catch (e: Exception) {
            Futures.immediateFailedFuture(e)
        }
    }

    override fun finishProcessingAndBlend(frame: GlTextureInfo, presentationTimeUs: Long, mask: ByteArray) {
        if (mask.isEmpty()) return
        try {
            GlUtil.focusFramebufferUsingCurrentContext(frame.fboId, frame.width, frame.height)
            glBindTexture(GL_TEXTURE_2D, sourceCopy)
            glCopyTexSubImage2D(GL_TEXTURE_2D, 0, 0, 0, 0, 0, frame.width, frame.height)
            maskUpload.clear()
            maskUpload.put(mask).flip()
            glBindTexture(GL_TEXTURE_2D, maskTexture)
            glPixelStorei(GL_UNPACK_ALIGNMENT, 1)
            try {
                glTexSubImage2D(GL_TEXTURE_2D, 0, 0, 0, scaled.width, scaled.height, GL_RED, GL_UNSIGNED_BYTE, maskUpload)
            } finally {
                glPixelStorei(GL_UNPACK_ALIGNMENT, 4)
            }
            val radius = minOf(frame.width, frame.height) * .015f
            checkNotNull(program).draw(sourceCopy, radius / frame.width, radius / frame.height, maskTexture)
        } catch (e: Exception) {
            throw VideoFrameProcessingException(e)
        }
    }

    override fun release() {
        interpreter?.close()
        try {
            program?.delete()
            if (sourceCopy != 0) GlUtil.deleteTexture(sourceCopy)
            if (maskTexture != 0) GlUtil.deleteTexture(maskTexture)
        } catch (e: GlUtil.GlException) {
            throw VideoFrameProcessingException(e)
        }
    }

    private companion object {
        const val MODEL_SIZE = 256
        val NO_PERSON = ByteArray(0)
        fun direct(size: Int): ByteBuffer = ByteBuffer.allocateDirect(size).order(ByteOrder.nativeOrder())
    }
}
