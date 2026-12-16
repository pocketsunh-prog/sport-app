package com.example.sportapp.camera

import android.content.Context
import android.graphics.Canvas
import android.graphics.Paint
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
import com.example.sportapp.util.BitmapUtils
import kotlinx.coroutines.CancellationException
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
    private val analyzer = RaceFinishAnalyzer(poseDetector) { frame ->
        if (analysisActive) _pose.value = frame
    }

    private val _pose = MutableStateFlow<PoseFrame?>(null)
    val pose: StateFlow<PoseFrame?> = _pose.asStateFlow()

    @Volatile
    private var analysisActive = false
    private var camera: Camera? = null
    private var cameraProvider: ProcessCameraProvider? = null
    private var preview: Preview? = null
    private var analysis: ImageAnalysis? = null
    private var imageCapture: ImageCapture? = null
    private var executor = Executors.newSingleThreadExecutor()
    /** Separate thread so photo post-processing never stalls pose analysis. */
    private var captureExecutor = Executors.newSingleThreadExecutor()

    suspend fun start(lifecycleOwner: LifecycleOwner, surfaceProvider: Preview.SurfaceProvider): Result<Unit> {
        return try {
            val provider = ProcessCameraProvider.getInstance(context).await()
            cameraProvider = provider
            if (executor.isShutdown) executor = Executors.newSingleThreadExecutor()
            if (captureExecutor.isShutdown) captureExecutor = Executors.newSingleThreadExecutor()
            _pose.value = null

            val rotation = (context.getSystemService(Context.WINDOW_SERVICE) as WindowManager)
                .defaultDisplay.rotation

            preview = Preview.Builder().setTargetRotation(rotation).build()
                .also { it.setSurfaceProvider(surfaceProvider) }

            analysis = ImageAnalysis.Builder()
                .setTargetRotation(rotation)
                .setBackpressureStrategy(ImageAnalysis.STRATEGY_KEEP_ONLY_LATEST)
                .setOutputImageFormat(ImageAnalysis.OUTPUT_IMAGE_FORMAT_YUV_420_888)
                .build()
                .also { it.setAnalyzer(executor, analyzer) }

            imageCapture = ImageCapture.Builder()
                .setTargetRotation(rotation)
                .build()

            provider.unbindAll()
            analysisActive = true
            camera = provider.bindToLifecycle(
                lifecycleOwner,
                CameraSelector.DEFAULT_BACK_CAMERA,
                preview!!,
                analysis!!,
                imageCapture!!
            )
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            analysisActive = false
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
            runCatching {
                capture.takePicture(
                    options,
                    captureExecutor,
                    object : ImageCapture.OnImageSavedCallback {
                        override fun onImageSaved(output: ImageCapture.OutputFileResults) {
                            // Runs on the capture executor: overlay the finish line, then hand back the path.
                            val result = runCatching { drawFinishLine(file) }
                                .map { file.absolutePath }
                                .onFailure { file.delete() }
                            if (cont.isActive) cont.resume(result)
                        }

                        override fun onError(exception: ImageCaptureException) {
                            if (cont.isActive) cont.resume(Result.failure(exception))
                        }
                    }
                )
            }.onFailure { error ->
                if (cont.isActive) cont.resume(Result.failure(error))
            }
        }
    }

    /**
     * Applies the EXIF orientation first so the photo is upright, then draws a vertical
     * yellow finish line down the horizontal centre. The re-encoded JPEG carries no EXIF
     * tag, so every display path shows it upright with the line aligned vertically.
     */
    private fun drawFinishLine(file: File) {
        val upright = BitmapUtils.decodeWithOrientation(file.absolutePath)
            ?: throw IllegalStateException("Cannot decode captured photo")

        val canvas = Canvas(upright)
        val paint = Paint().apply {
            color = android.graphics.Color.argb(204, 255, 235, 59) // semi-transparent yellow
            strokeWidth = (upright.width * 0.01f).coerceAtLeast(6f)
            style = Paint.Style.STROKE
        }
        val centerX = upright.width / 2f
        canvas.drawLine(centerX, 0f, centerX, upright.height.toFloat(), paint)

        file.outputStream().use { out ->
            upright.compress(android.graphics.Bitmap.CompressFormat.JPEG, 90, out)
        }
        upright.recycle()
    }

    fun setZoom(ratio: Float) {
        val max = camera?.cameraInfo?.zoomState?.value?.maxZoomRatio ?: 1f
        camera?.cameraControl?.setZoomRatio(ratio.coerceIn(1f, max))
    }

    fun maxZoom(): Float = camera?.cameraInfo?.zoomState?.value?.maxZoomRatio ?: 1f

    /** Unbinds the camera but keeps the pose detector reusable for a later [start]. */
    fun stop() {
        analysisActive = false
        runCatching { cameraProvider?.unbindAll() }
        runCatching { analysis?.clearAnalyzer() }
        camera = null
        analysis = null
        preview = null
        imageCapture = null
        _pose.value = null
        if (!executor.isShutdown) executor.shutdown()
        if (!captureExecutor.isShutdown) captureExecutor.shutdown()
    }

    /** Permanently releases camera resources (called when the view model is cleared). */
    fun release() {
        stop()
        poseDetector.close()
    }
}
