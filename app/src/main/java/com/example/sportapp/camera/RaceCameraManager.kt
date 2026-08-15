package com.example.sportapp.camera

import android.content.Context
import android.view.Surface
import android.view.WindowManager
import androidx.camera.core.Camera
import androidx.camera.core.CameraSelector
import androidx.camera.core.ImageAnalysis
import androidx.camera.core.ImageCapture
import androidx.camera.core.ImageCaptureException
import androidx.camera.core.Preview
import androidx.camera.lifecycle.ProcessCameraProvider
import androidx.lifecycle.LifecycleOwner
import com.example.sportapp.processing.PoseDetector
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.guava.await
import kotlinx.coroutines.suspendCancellableCoroutine
import java.io.File
import java.util.concurrent.Executors
import kotlin.coroutines.resume

/** CameraX manager for the race timer: preview + pose analysis + finish-line photo capture. */
class RaceCameraManager(private val context: Context) {

    private val poseDetector = PoseDetector()
    private val analyzer = RaceFinishAnalyzer(poseDetector) { _torsoX.value = it }

    private val _torsoX = MutableStateFlow<PoseDetector.TorsoResult?>(null)
    val torsoX: StateFlow<PoseDetector.TorsoResult?> = _torsoX.asStateFlow()

    private var camera: Camera? = null
    private var cameraProvider: ProcessCameraProvider? = null
    private var preview: Preview? = null
    private var analysis: ImageAnalysis? = null
    private var imageCapture: ImageCapture? = null
    private var executor = Executors.newSingleThreadExecutor()

    suspend fun start(lifecycleOwner: LifecycleOwner, surfaceProvider: Preview.SurfaceProvider): Result<Unit> {
        return try {
            val provider = ProcessCameraProvider.getInstance(context).await()
            cameraProvider = provider
            if (executor.isShutdown) executor = Executors.newSingleThreadExecutor()

            val rotation = (context.getSystemService(Context.WINDOW_SERVICE) as WindowManager)
                .defaultDisplay.rotation

            preview = Preview.Builder().setTargetRotation(rotation).build()
                .also { it.setSurfaceProvider(surfaceProvider) }

            analysis = ImageAnalysis.Builder()
                .setBackpressureStrategy(ImageAnalysis.STRATEGY_KEEP_ONLY_LATEST)
                .setOutputImageFormat(ImageAnalysis.OUTPUT_IMAGE_FORMAT_YUV_420_888)
                .build()
                .also { it.setAnalyzer(executor, analyzer) }

            imageCapture = ImageCapture.Builder()
                .setTargetRotation(rotation)
                .build()

            provider.unbindAll()
            camera = provider.bindToLifecycle(
                lifecycleOwner,
                CameraSelector.DEFAULT_BACK_CAMERA,
                preview!!,
                analysis!!,
                imageCapture!!
            )
            Result.success(Unit)
        } catch (e: Exception) {
            Result.failure(e)
        }
    }

    /** Captures a still photo into filesDir/photos and resumes with the absolute path. */
    suspend fun takePhoto(): Result<String> {
        val capture = imageCapture
            ?: return Result.failure(IllegalStateException("Camera not started"))
        val dir = File(context.filesDir, "photos").apply { mkdirs() }
        val file = File(dir, "race_${System.currentTimeMillis()}.jpg")
        val options = ImageCapture.OutputFileOptions.Builder(file).build()
        return suspendCancellableCoroutine { cont ->
            capture.takePicture(
                options,
                executor,
                object : ImageCapture.OnImageSavedCallback {
                    override fun onImageSaved(output: ImageCapture.OutputFileResults) {
                        cont.resume(Result.success(file.absolutePath))
                    }

                    override fun onError(exception: ImageCaptureException) {
                        cont.resume(Result.failure(exception))
                    }
                }
            )
        }
    }

    fun setZoom(ratio: Float) {
        val max = camera?.cameraInfo?.zoomState?.value?.maxZoomRatio ?: 1f
        camera?.cameraControl?.setZoomRatio(ratio.coerceIn(1f, max))
    }

    fun maxZoom(): Float = camera?.cameraInfo?.zoomState?.value?.maxZoomRatio ?: 1f

    fun stop() {
        cameraProvider?.unbindAll()
        executor.shutdown()
    }
}
