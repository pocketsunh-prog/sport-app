package com.example.sportapp.ar

import android.opengl.GLES11Ext
import android.opengl.GLES20
import android.opengl.GLSurfaceView
import android.opengl.Matrix
import com.example.sportapp.area.ArAreaGeometry
import com.example.sportapp.area.PolygonMetrics
import com.example.sportapp.area.ScreenPoint
import com.example.sportapp.area.Vec3
import com.google.ar.core.Anchor
import com.google.ar.core.Coordinates2d
import com.google.ar.core.Frame
import com.google.ar.core.Plane
import com.google.ar.core.Session
import com.google.ar.core.TrackingState
import com.google.ar.core.exceptions.CameraNotAvailableException
import java.nio.ByteBuffer
import java.nio.ByteOrder
import java.nio.FloatBuffer
import javax.microedition.khronos.egl.EGLConfig
import javax.microedition.khronos.opengles.GL10

/** Snapshot of what the AR renderer wants the UI overlay to draw. */
data class ArAreaUiState(
    val isTracking: Boolean = false,
    val planeReady: Boolean = false,
    /** Screen positions normalised to 0..1; null when the point is behind the camera. */
    val screenPoints: List<ScreenPoint?> = emptyList(),
    val metrics: PolygonMetrics? = null,
    val pointCount: Int = 0
)

/**
 * ARCore camera-background renderer. ARCore provides automatically scaled metric world
 * coordinates; the Compose overlay handles drawing the tapped polygon on top of this view.
 */
class ArAreaRenderer(
    private val session: Session,
    private val displayRotationProvider: () -> Int,
    private val onState: (ArAreaUiState) -> Unit,
    private val onHint: (String) -> Unit,
    private val onError: (String) -> Unit
) : GLSurfaceView.Renderer {

    private var viewWidth = 0
    private var viewHeight = 0
    private var textureId = 0
    private var program = 0
    private var positionAttrib = 0
    private var texCoordAttrib = 0
    private var textureUniform = 0
    private var lastDisplayRotation = -1
    private var geometrySet = false
    private var errorReported = false
    private var lastState: ArAreaUiState? = null

    private val anchors = mutableListOf<Anchor>()
    private val pendingTaps = ArrayDeque<Pair<Float, Float>>()

    private val quadCoords = floatArrayOf(-1f, -1f, 1f, -1f, -1f, 1f, 1f, 1f)
    private val texCoords = FloatArray(8)
    private val positionBuffer: FloatBuffer = ByteBuffer
        .allocateDirect(quadCoords.size * 4)
        .order(ByteOrder.nativeOrder())
        .asFloatBuffer()
        .apply {
            put(quadCoords)
            position(0)
        }
    private val texCoordBuffer: FloatBuffer = ByteBuffer
        .allocateDirect(texCoords.size * 4)
        .order(ByteOrder.nativeOrder())
        .asFloatBuffer()

    override fun onSurfaceCreated(gl: GL10?, config: EGLConfig?) {
        GLES20.glClearColor(0f, 0f, 0f, 1f)
        try {
            textureId = createExternalTexture()
            session.setCameraTextureName(textureId)
            program = createProgram(VERTEX_SHADER, FRAGMENT_SHADER)
            positionAttrib = GLES20.glGetAttribLocation(program, "a_Position")
            texCoordAttrib = GLES20.glGetAttribLocation(program, "a_TexCoord")
            textureUniform = GLES20.glGetUniformLocation(program, "sTexture")
            errorReported = false
            geometrySet = false
            lastDisplayRotation = -1
        } catch (t: Throwable) {
            reportError("Could not start the AR camera view: ${t.message ?: "graphics error"}")
        }
    }

    override fun onSurfaceChanged(gl: GL10?, width: Int, height: Int) {
        viewWidth = width
        viewHeight = height
        GLES20.glViewport(0, 0, width, height)
        applyDisplayGeometry(force = true, reportFailure = false)
    }

    override fun onDrawFrame(gl: GL10?) {
        GLES20.glClear(GLES20.GL_COLOR_BUFFER_BIT or GLES20.GL_DEPTH_BUFFER_BIT)
        if (program == 0) return

        val frame = try {
            session.update()
        } catch (e: CameraNotAvailableException) {
            // The view can draw once before the session has been resumed; the next frame works.
            return
        } catch (t: Throwable) {
            reportError("AR tracking failed: ${t.message ?: "please try again."}")
            return
        }

        applyDisplayGeometry(force = false, reportFailure = true)
        drawCameraBackground(frame)
        processPendingTaps(frame)
        publishState(frame)
    }

    /** Called on the GL thread through [GLSurfaceView.queueEvent]. */
    fun queueTap(x: Float, y: Float) {
        pendingTaps.addLast(x to y)
    }

    /** Called on the GL thread through [GLSurfaceView.queueEvent]. */
    fun undoLast() {
        val removed = synchronized(anchors) {
            if (anchors.isNotEmpty()) anchors.removeAt(anchors.size - 1) else null
        }
        if (removed != null) runCatching { removed.detach() }
        lastState = null
    }

    /** Called on the GL thread through [GLSurfaceView.queueEvent]. */
    fun clearAll() {
        val toDetach = synchronized(anchors) {
            val snapshot = anchors.toList()
            anchors.clear()
            snapshot
        }
        toDetach.forEach { runCatching { it.detach() } }
        pendingTaps.clear()
        lastState = null
    }

    /** Detaches all measurement anchors; safe to call while closing the controller. */
    fun detachAllAnchors() {
        val toDetach = synchronized(anchors) {
            val snapshot = anchors.toList()
            anchors.clear()
            snapshot
        }
        toDetach.forEach { runCatching { it.detach() } }
    }

    private fun applyDisplayGeometry(force: Boolean, reportFailure: Boolean) {
        if (viewWidth <= 0 || viewHeight <= 0) return
        val rotation = displayRotationProvider()
        if (!force && geometrySet && rotation == lastDisplayRotation) return
        try {
            session.setDisplayGeometry(rotation, viewWidth, viewHeight)
            lastDisplayRotation = rotation
            geometrySet = true
        } catch (t: Throwable) {
            geometrySet = false
            lastDisplayRotation = -1
            if (reportFailure) {
                reportError("Could not set the AR camera orientation: ${t.message ?: "graphics error"}")
            }
        }
    }

    private fun drawCameraBackground(frame: Frame) {
        frame.transformCoordinates2d(
            Coordinates2d.OPENGL_NORMALIZED_DEVICE_COORDINATES,
            quadCoords,
            Coordinates2d.TEXTURE_NORMALIZED,
            texCoords
        )
        texCoordBuffer.position(0)
        texCoordBuffer.put(texCoords)
        texCoordBuffer.position(0)
        positionBuffer.position(0)

        GLES20.glViewport(0, 0, viewWidth, viewHeight)
        GLES20.glDisable(GLES20.GL_DEPTH_TEST)
        GLES20.glDisable(GLES20.GL_CULL_FACE)
        GLES20.glDisable(GLES20.GL_BLEND)
        GLES20.glDepthMask(false)
        GLES20.glUseProgram(program)
        GLES20.glActiveTexture(GLES20.GL_TEXTURE0)
        GLES20.glBindTexture(GLES11Ext.GL_TEXTURE_EXTERNAL_OES, textureId)
        GLES20.glUniform1i(textureUniform, 0)

        GLES20.glVertexAttribPointer(
            positionAttrib, 2, GLES20.GL_FLOAT, false, 0, positionBuffer
        )
        GLES20.glEnableVertexAttribArray(positionAttrib)
        GLES20.glVertexAttribPointer(
            texCoordAttrib, 2, GLES20.GL_FLOAT, false, 0, texCoordBuffer
        )
        GLES20.glEnableVertexAttribArray(texCoordAttrib)
        GLES20.glDrawArrays(GLES20.GL_TRIANGLE_STRIP, 0, 4)
        GLES20.glDisableVertexAttribArray(positionAttrib)
        GLES20.glDisableVertexAttribArray(texCoordAttrib)
        GLES20.glDepthMask(true)
    }

    private fun processPendingTaps(frame: Frame) {
        while (pendingTaps.isNotEmpty()) {
            val (x, y) = pendingTaps.removeFirst()
            var placed = false
            val hits = runCatching { frame.hitTest(x, y) }.getOrDefault(emptyList())
            for (hit in hits) {
                val trackable = hit.trackable
                if (trackable is Plane &&
                    trackable.trackingState == TrackingState.TRACKING &&
                    trackable.isPoseInPolygon(hit.hitPose)
                ) {
                    val anchor = hit.createAnchor()
                    if (anchor != null) {
                        synchronized(anchors) { anchors.add(anchor) }
                        placed = true
                        break
                    }
                }
            }
            if (!placed) {
                onHint("No surface found there — point at the flat surface and tap again.")
            }
        }
    }

    private fun publishState(frame: Frame) {
        val anchorSnapshot = synchronized(anchors) { anchors.toList() }
        val worldPoints = anchorSnapshot.map { anchor ->
            val translation = anchor.pose.translation
            Vec3(
                translation[0].toDouble(),
                translation[1].toDouble(),
                translation[2].toDouble()
            )
        }

        val view = FloatArray(16)
        val projection = FloatArray(16)
        val viewProjection = FloatArray(16)
        frame.camera.getViewMatrix(view, 0)
        frame.camera.getProjectionMatrix(projection, 0, 0.1f, 100f)
        Matrix.multiplyMM(viewProjection, 0, projection, 0, view, 0)

        val screenPoints = worldPoints.map { ArAreaGeometry.projectToScreen(it, viewProjection) }
        val metrics = if (worldPoints.size >= 2) {
            val edges = ArAreaGeometry.polygonEdgeLengths(worldPoints)
            val extents = if (worldPoints.size >= 3) {
                ArAreaGeometry.boundingExtentsMeters(worldPoints)
            } else {
                null
            }
            PolygonMetrics(
                areaSquareMeters = ArAreaGeometry.areaSquareMeters(worldPoints),
                perimeterMeters = edges.sum(),
                edgeLengthsMeters = edges,
                extentA = extents?.first,
                extentB = extents?.second
            )
        } else {
            null
        }

        val planeReady = session.getAllTrackables(Plane::class.java).any { plane ->
            plane.trackingState == TrackingState.TRACKING && plane.subsumedBy == null
        }
        val state = ArAreaUiState(
            isTracking = frame.camera.trackingState == TrackingState.TRACKING,
            planeReady = planeReady,
            screenPoints = screenPoints,
            metrics = metrics,
            pointCount = worldPoints.size
        )
        if (state != lastState) {
            lastState = state
            onState(state)
        }
    }

    private fun reportError(message: String) {
        if (errorReported) return
        errorReported = true
        onError(message)
    }

    private fun createExternalTexture(): Int {
        val textures = IntArray(1)
        GLES20.glGenTextures(1, textures, 0)
        val id = textures[0]
        GLES20.glActiveTexture(GLES20.GL_TEXTURE0)
        GLES20.glBindTexture(GLES11Ext.GL_TEXTURE_EXTERNAL_OES, id)
        GLES20.glTexParameteri(
            GLES11Ext.GL_TEXTURE_EXTERNAL_OES,
            GLES20.GL_TEXTURE_WRAP_S,
            GLES20.GL_CLAMP_TO_EDGE
        )
        GLES20.glTexParameteri(
            GLES11Ext.GL_TEXTURE_EXTERNAL_OES,
            GLES20.GL_TEXTURE_WRAP_T,
            GLES20.GL_CLAMP_TO_EDGE
        )
        GLES20.glTexParameteri(
            GLES11Ext.GL_TEXTURE_EXTERNAL_OES,
            GLES20.GL_TEXTURE_MIN_FILTER,
            GLES20.GL_LINEAR
        )
        GLES20.glTexParameteri(
            GLES11Ext.GL_TEXTURE_EXTERNAL_OES,
            GLES20.GL_TEXTURE_MAG_FILTER,
            GLES20.GL_LINEAR
        )
        return id
    }

    private fun createProgram(vertexSource: String, fragmentSource: String): Int {
        val vertexShader = compileShader(GLES20.GL_VERTEX_SHADER, vertexSource)
        val fragmentShader = compileShader(GLES20.GL_FRAGMENT_SHADER, fragmentSource)
        val program = GLES20.glCreateProgram()
        GLES20.glAttachShader(program, vertexShader)
        GLES20.glAttachShader(program, fragmentShader)
        GLES20.glLinkProgram(program)
        val linkStatus = IntArray(1)
        GLES20.glGetProgramiv(program, GLES20.GL_LINK_STATUS, linkStatus, 0)
        if (linkStatus[0] == 0) {
            val log = GLES20.glGetProgramInfoLog(program)
            GLES20.glDeleteProgram(program)
            throw RuntimeException("Program link failed: $log")
        }
        return program
    }

    private fun compileShader(type: Int, source: String): Int {
        val shader = GLES20.glCreateShader(type)
        GLES20.glShaderSource(shader, source)
        GLES20.glCompileShader(shader)
        val compileStatus = IntArray(1)
        GLES20.glGetShaderiv(shader, GLES20.GL_COMPILE_STATUS, compileStatus, 0)
        if (compileStatus[0] == 0) {
            val log = GLES20.glGetShaderInfoLog(shader)
            GLES20.glDeleteShader(shader)
            throw RuntimeException("Shader compile failed: $log")
        }
        return shader
    }

    private companion object {
        const val VERTEX_SHADER = """
            attribute vec4 a_Position;
            attribute vec2 a_TexCoord;
            varying vec2 v_TexCoord;
            void main() {
                gl_Position = a_Position;
                v_TexCoord = a_TexCoord;
            }
        """
        const val FRAGMENT_SHADER = """
            #extension GL_OES_EGL_image_external : require
            precision mediump float;
            varying vec2 v_TexCoord;
            uniform samplerExternalOES sTexture;
            void main() {
                gl_FragColor = texture2D(sTexture, v_TexCoord);
            }
        """
    }
}
