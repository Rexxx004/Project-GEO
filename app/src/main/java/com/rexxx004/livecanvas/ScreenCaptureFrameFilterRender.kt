package com.geozen.live

import android.content.Context
import android.opengl.GLES20
import android.opengl.Matrix
import com.pedro.encoder.R
import com.pedro.encoder.input.gl.render.filters.BaseFilterRender
import com.pedro.encoder.utils.gl.GlUtil
import org.json.JSONArray
import java.nio.ByteBuffer
import java.nio.ByteOrder
import java.nio.FloatBuffer

/**
 * Places the MediaProjection texture inside the active Screen/Game Capture frame.
 * The input is the single RootEncoder ScreenSource, so this does not create a
 * second MediaProjection VirtualDisplay.
 */
internal class ScreenCaptureFrameFilterRender(outputPresetJson: String) : BaseFilterRender() {

    private data class Frame(
        val x: Float = 0f,
        val y: Float = 0f,
        val width: Float = 1f,
        val height: Float = 1f,
        val scale: Float = 1f,
        val rotation: Float = 0f,
        val fit: Boolean = false,
        val visible: Boolean = true
    )

    @Volatile private var frame = Frame()
    private var program = -1
    private var positionHandle = -1
    private var textureHandle = -1
    private var mvpHandle = -1
    private var stHandle = -1
    private var samplerHandle = -1

    private val vertexData = floatArrayOf(
        -1f, -1f, 0f, 0f, 0f,
         1f, -1f, 0f, 1f, 0f,
        -1f,  1f, 0f, 0f, 1f,
         1f,  1f, 0f, 1f, 1f
    )
    private val vertexBuffer: FloatBuffer = ByteBuffer
        .allocateDirect(vertexData.size * Float.SIZE_BYTES)
        .order(ByteOrder.nativeOrder())
        .asFloatBuffer()
        .apply { put(vertexData); position(0) }

    init {
        updatePreset(outputPresetJson)
        Matrix.setIdentityM(MVPMatrix, 0)
        Matrix.setIdentityM(STMatrix, 0)
    }

    fun updatePreset(json: String) {
        val next = runCatching {
            val array = JSONArray(json)
            val preset = array.optJSONObject(0) ?: return@runCatching Frame()
            val layers = preset.optJSONArray("layers") ?: return@runCatching Frame()
            var capture = (0 until layers.length())
                .asSequence()
                .mapNotNull { layers.optJSONObject(it) }
                .firstOrNull {
                    val type = it.optString("type")
                    type == "Screen Capture" || type == "Game Capture"
                } ?: return@runCatching Frame()
            val width = capture.optDouble("width", 1.0).toFloat().coerceIn(0.01f, 1f)
            val height = capture.optDouble("height", 1.0).toFloat().coerceIn(0.01f, 1f)
            val scale = capture.optDouble("scale", 1.0).toFloat().coerceIn(0.1f, 4f)
            val visible = capture.optBoolean("visible", true)
            val scaledWidth = (width * scale).coerceIn(0.01f, 1f)
            val scaledHeight = (height * scale).coerceIn(0.01f, 1f)
            val x = capture.optDouble("x", 0.0).toFloat().coerceIn(0f, 1f - scaledWidth)
            val y = capture.optDouble("y", 0.0).toFloat().coerceIn(0f, 1f - scaledHeight)
            Frame(
                x = x,
                y = y,
                width = scaledWidth,
                height = scaledHeight,
                scale = 1f,
                rotation = capture.optDouble("rotation", 0.0).toFloat(),
                // Keep the output framing in sync with the editor's Fit/Crop choice.
                fit = capture.optString("imageFit", "Crop").equals("Fit", true),
                visible = visible
            )
        }.getOrDefault(Frame())
        frame = next
    }

    override fun initGlFilter(context: Context) {
        val vertexShader = GlUtil.getStringFromRaw(context, R.raw.simple_vertex)
        val fragmentShader = GlUtil.getStringFromRaw(context, R.raw.simple_fragment)
        program = GlUtil.createProgram(vertexShader, fragmentShader)
        positionHandle = GLES20.glGetAttribLocation(program, "aPosition")
        textureHandle = GLES20.glGetAttribLocation(program, "aTextureCoord")
        mvpHandle = GLES20.glGetUniformLocation(program, "uMVPMatrix")
        stHandle = GLES20.glGetUniformLocation(program, "uSTMatrix")
        samplerHandle = GLES20.glGetUniformLocation(program, "uSampler")
    }

    override fun drawFilter() {
        GLES20.glClearColor(0f, 0f, 0f, 1f)
        GLES20.glClear(GLES20.GL_COLOR_BUFFER_BIT)

        val rect = frame
        if (!rect.visible || getPreviewWidth() <= 0 || getPreviewHeight() <= 0) return

        var drawWidth = rect.width
        var drawHeight = rect.height
        val sourceAspect = getPreviewWidth().toFloat() / getPreviewHeight().toFloat()
        val frameAspect = (rect.width * getPreviewWidth()) / (rect.height * getPreviewHeight())
        if (rect.fit) {
            if (sourceAspect > frameAspect) drawWidth *= frameAspect / sourceAspect
            else drawHeight *= sourceAspect / frameAspect
        }

        // Crop the source texture to fill the configured frame, matching the Editor preview.
        val u0: Float
        val u1: Float
        val v0: Float
        val v1: Float
        if (rect.fit) {
            // Fit shows the complete source; the reduced draw rectangle provides letterboxing.
            u0 = 0f
            u1 = 1f
            v0 = 0f
            v1 = 1f
        } else if (sourceAspect > frameAspect) {
            val visibleU = (frameAspect / sourceAspect).coerceIn(0.01f, 1f)
            u0 = (1f - visibleU) / 2f
            u1 = u0 + visibleU
            v0 = 0f
            v1 = 1f
        } else {
            val visibleV = (sourceAspect / frameAspect).coerceIn(0.01f, 1f)
            u0 = 0f
            u1 = 1f
            v0 = (1f - visibleV) / 2f
            v1 = v0 + visibleV
        }

        vertexBuffer.position(0)
        val vertices = floatArrayOf(
            -1f, -1f, 0f, u0, v0,
             1f, -1f, 0f, u1, v0,
            -1f,  1f, 0f, u0, v1,
             1f,  1f, 0f, u1, v1
        )
        vertexBuffer.put(vertices).position(0)

        val centerX = rect.x + rect.width / 2f
        val centerY = rect.y + rect.height / 2f
        Matrix.setIdentityM(MVPMatrix, 0)
        Matrix.translateM(MVPMatrix, 0, centerX * 2f - 1f, 1f - centerY * 2f, 0f)
        if (rect.rotation != 0f) Matrix.rotateM(MVPMatrix, 0, rect.rotation, 0f, 0f, 1f)
        Matrix.scaleM(MVPMatrix, 0, drawWidth, drawHeight, 1f)
        Matrix.setIdentityM(STMatrix, 0)

        GLES20.glUseProgram(program)
        vertexBuffer.position(0)
        GLES20.glVertexAttribPointer(
            positionHandle, 3, GLES20.GL_FLOAT, false,
            SQUARE_VERTEX_DATA_STRIDE_BYTES, vertexBuffer
        )
        GLES20.glEnableVertexAttribArray(positionHandle)
        vertexBuffer.position(SQUARE_VERTEX_DATA_UV_OFFSET)
        GLES20.glVertexAttribPointer(
            textureHandle, 2, GLES20.GL_FLOAT, false,
            SQUARE_VERTEX_DATA_STRIDE_BYTES, vertexBuffer
        )
        GLES20.glEnableVertexAttribArray(textureHandle)
        GLES20.glUniformMatrix4fv(mvpHandle, 1, false, MVPMatrix, 0)
        GLES20.glUniformMatrix4fv(stHandle, 1, false, STMatrix, 0)
        GLES20.glUniform1i(samplerHandle, 0)
        GLES20.glActiveTexture(GLES20.GL_TEXTURE0)
        GLES20.glBindTexture(GLES20.GL_TEXTURE_2D, previousTexId)
    }

    override fun disableResources() {
        GlUtil.disableResources(textureHandle, positionHandle)
    }

    override fun release() {
        if (program >= 0) GLES20.glDeleteProgram(program)
        program = -1
    }
}
