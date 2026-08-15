package com.example.sportapp.camera

import android.annotation.SuppressLint
import androidx.camera.core.ExperimentalGetImage
import androidx.camera.core.ImageAnalysis
import androidx.camera.core.ImageProxy
import com.example.sportapp.processing.PoseDetector
import com.google.mlkit.vision.common.InputImage

class RaceFinishAnalyzer(
    private val poseDetector: PoseDetector,
    private val onResult: (PoseDetector.TorsoResult) -> Unit
) : ImageAnalysis.Analyzer {

    @SuppressLint("UnsafeOptInUsageError") // imageProxy.image is guarded by @OptIn below.
    @OptIn(ExperimentalGetImage::class)
    override fun analyze(image: ImageProxy) {
        try {
            val mediaImage = image.image ?: return
            val inputImage = InputImage.fromMediaImage(mediaImage, image.imageInfo.rotationDegrees)
            onResult(poseDetector.detectTorsoCenterX(inputImage))
        } finally {
            image.close()
        }
    }
}
