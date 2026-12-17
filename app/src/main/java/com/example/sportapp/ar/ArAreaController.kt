package com.example.sportapp.ar

import android.app.Activity
import android.content.Context
import android.opengl.GLSurfaceView
import android.os.Build
import android.os.Handler
import android.os.Looper
import android.view.Surface
import android.view.WindowManager
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import com.google.ar.core.ArCoreApk
import com.google.ar.core.Config
import com.google.ar.core.Session
import com.google.ar.core.exceptions.CameraNotAvailableException
import com.google.ar.core.exceptions.UnavailableApkTooOldException
import com.google.ar.core.exceptions.UnavailableArcoreNotInstalledException
import com.google.ar.core.exceptions.UnavailableDeviceNotCompatibleException
import com.google.ar.core.exceptions.UnavailableSdkTooOldException
import com.google.ar.core.exceptions.UnavailableUserDeclinedInstallationException

/**
 * Owns the ARCore session, its GLSurfaceView and the UI-facing measurement state for the
 * camera area-measure screen.
 */
class ArAreaController {

    private val mainHandler = Handler(Looper.getMainLooper())

    var isReady by mutableStateOf(false)
        private set
    var state by mutableStateOf(ArAreaUiState())
        private set
    var errorMessage by mutableStateOf<String?>(null)
        private set
    var hint by mutableStateOf<String?>(null)
        private set

    private var activity: Activity? = null
    private var session: Session? = null
    private var renderer: ArAreaRenderer? = null
    private var surfaceView: GLSurfaceView? = null
    private var lifecycleResumed = false
    private var viewAttached = false
    private var sessionResumed = false
    private var installRequested = false
    private var generation = 0
    private var hintToken = 0

    /**
     * Requests ARCore if needed and creates the camera measurement session. Returns true when
     * the session is ready; on failure [errorMessage] explains what the user can do.
     */
    fun start(activity: Activity): Boolean {
        if (session != null) return true
        this.activity = activity
        return try {
            val installStatus = ArCoreApk.getInstance().requestInstall(activity, !installRequested)
            if (installStatus == ArCoreApk.InstallStatus.INSTALL_REQUESTED) {
                installRequested = true
                errorMessage = "Install or update Google Play Services for AR, then tap Retry."
                return false
            }

            val newSession = Session(activity)
            val config = Config(newSession).apply {
                planeFindingMode = Config.PlaneFindingMode.HORIZONTAL_AND_VERTICAL
                focusMode = Config.FocusMode.AUTO
                updateMode = Config.UpdateMode.LATEST_CAMERA_IMAGE
                lightEstimationMode = Config.LightEstimationMode.DISABLED
            }
            newSession.configure(config)

            val currentGeneration = ++generation
            val newRenderer = ArAreaRenderer(
                session = newSession,
                displayRotationProvider = { currentDisplayRotation() },
                onState = { newState ->
                    mainHandler.post {
                        if (currentGeneration == generation) state = newState
                    }
                },
                onHint = { message ->
                    mainHandler.post {
                        if (currentGeneration == generation) showHint(message)
                    }
                },
                onError = { message ->
                    mainHandler.post {
                        if (currentGeneration == generation) handleRuntimeError(message)
                    }
                }
            )
            val view = GLSurfaceView(activity).apply {
                preserveEGLContextOnPause = true
                setEGLContextClientVersion(2)
                setEGLConfigChooser(8, 8, 8, 8, 16, 0)
                setRenderer(newRenderer)
                renderMode = GLSurfaceView.RENDERMODE_CONTINUOUSLY
            }

            session = newSession
            renderer = newRenderer
            surfaceView = view
            errorMessage = null
            sessionResumed = false
            isReady = true
            resumeIfReady()
            true
        } catch (e: UnavailableDeviceNotCompatibleException) {
            errorMessage = "This device does not support ARCore camera measurement. " +
                "GPS field area measurement is still available."
            false
        } catch (e: UnavailableUserDeclinedInstallationException) {
            errorMessage = "ARCore installation was cancelled. Tap Retry to use camera measurement."
            false
        } catch (e: UnavailableArcoreNotInstalledException) {
            errorMessage = "Google Play Services for AR is not installed. Tap Retry to install it."
            false
        } catch (e: UnavailableApkTooOldException) {
            errorMessage = "Google Play Services for AR needs an update. Tap Retry to update it."
            false
        } catch (e: UnavailableSdkTooOldException) {
            errorMessage = "This app's AR SDK is too old. Please update the app."
            false
        } catch (e: SecurityException) {
            errorMessage = "Camera permission is required for AR measurement."
            false
        } catch (e: Exception) {
            errorMessage = "AR camera could not start: ${e.message ?: "please try again."}"
            false
        }
    }

    /** Returns the GLSurfaceView for Compose's AndroidView and resumes it once attached. */
    fun surfaceViewForCompose(): GLSurfaceView? {
        val view = surfaceView ?: return null
        viewAttached = true
        view.post { resumeIfReady() }
        return view
    }

    fun onLifecycleResume() {
        lifecycleResumed = true
        resumeIfReady()
    }

    fun onLifecyclePause() {
        lifecycleResumed = false
        if (sessionResumed) {
            runCatching { surfaceView?.onPause() }
            runCatching { session?.pause() }
            sessionResumed = false
        }
    }

    fun retry(activity: Activity) {
        val wasResumed = lifecycleResumed
        close()
        lifecycleResumed = wasResumed
        start(activity)
    }

    fun addTap(x: Float, y: Float) {
        if (!isReady) return
        val view = surfaceView ?: return
        view.queueEvent { renderer?.queueTap(x, y) }
    }

    fun undo() {
        surfaceView?.queueEvent { renderer?.undoLast() }
    }

    fun clear() {
        surfaceView?.queueEvent { renderer?.clearAll() }
    }

    fun close() {
        generation += 1
        hintToken += 1
        lifecycleResumed = false
        viewAttached = false
        sessionResumed = false
        val view = surfaceView
        val oldRenderer = renderer
        val oldSession = session
        surfaceView = null
        renderer = null
        session = null
        activity = null
        isReady = false
        state = ArAreaUiState()
        hint = null
        errorMessage = null

        runCatching { view?.onPause() }
        runCatching { oldRenderer?.detachAllAnchors() }
        runCatching { oldSession?.pause() }
        runCatching { oldSession?.close() }
    }

    private fun resumeIfReady() {
        if (!lifecycleResumed || !viewAttached || sessionResumed) return
        val view = surfaceView ?: return
        val activeSession = session ?: return
        try {
            activeSession.resume()
            view.onResume()
            sessionResumed = true
            errorMessage = null
        } catch (e: CameraNotAvailableException) {
            errorMessage = "The camera is not available right now. Close other camera apps and tap Retry."
        } catch (e: Exception) {
            errorMessage = "AR camera could not resume: ${e.message ?: "please try again."}"
        }
    }

    private fun handleRuntimeError(message: String) {
        errorMessage = message
        isReady = false
        sessionResumed = false
        runCatching { surfaceView?.onPause() }
        runCatching { session?.pause() }
    }

    private fun showHint(message: String) {
        hint = message
        val token = ++hintToken
        mainHandler.postDelayed(
            { if (token == hintToken) hint = null },
            HINT_DURATION_MS
        )
    }

    @Suppress("DEPRECATION")
    private fun currentDisplayRotation(): Int {
        val act = activity ?: return Surface.ROTATION_0
        return try {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
                act.display?.rotation ?: Surface.ROTATION_0
            } else {
                val windowManager = act.getSystemService(Context.WINDOW_SERVICE) as WindowManager
                windowManager.defaultDisplay.rotation
            }
        } catch (e: Exception) {
            Surface.ROTATION_0
        }
    }

    private companion object {
        const val HINT_DURATION_MS = 2_500L
    }
}
