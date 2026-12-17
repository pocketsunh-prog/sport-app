package com.example.sportapp.ui.area

import android.Manifest
import android.app.Activity
import android.content.Context
import android.content.ContextWrapper
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.provider.Settings
import android.view.View
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.nativeCanvas
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalLifecycleOwner
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.core.content.ContextCompat
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import com.example.sportapp.ar.ArAreaController
import com.example.sportapp.ar.ArAreaUiState
import com.example.sportapp.area.ArAreaFormatter

private val ArHintColor = Color(0xFF69F0AE)

private tailrec fun Context.findActivity(): Activity? = when (this) {
    is Activity -> this
    is ContextWrapper -> baseContext.findActivity()
    else -> null
}

/**
 * Camera area measurement. ARCore derives real-world scale automatically from camera motion, so
 * no reference object or dimensions are entered; results are displayed in mm/cm/cm²/m².
 */
@Composable
fun ArAreaMeasureScreen(onBack: () -> Unit) {
    val context = LocalContext.current
    val lifecycleOwner = LocalLifecycleOwner.current
    val controller = remember { ArAreaController() }

    var hasCameraPermission by remember {
        mutableStateOf(
            ContextCompat.checkSelfPermission(context, Manifest.permission.CAMERA) ==
                PackageManager.PERMISSION_GRANTED
        )
    }
    var permissionRequested by remember { mutableStateOf(false) }
    val permissionLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.RequestPermission()
    ) { granted ->
        permissionRequested = true
        hasCameraPermission = granted
    }

    LaunchedEffect(Unit) {
        if (!hasCameraPermission && !permissionRequested) {
            permissionRequested = true
            permissionLauncher.launch(Manifest.permission.CAMERA)
        }
    }

    DisposableEffect(lifecycleOwner) {
        val observer = LifecycleEventObserver { _, event ->
            when (event) {
                Lifecycle.Event.ON_RESUME -> {
                    hasCameraPermission =
                        ContextCompat.checkSelfPermission(context, Manifest.permission.CAMERA) ==
                            PackageManager.PERMISSION_GRANTED
                    controller.onLifecycleResume()
                }
                Lifecycle.Event.ON_PAUSE -> controller.onLifecyclePause()
                else -> Unit
            }
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose {
            lifecycleOwner.lifecycle.removeObserver(observer)
            controller.close()
        }
    }

    LaunchedEffect(hasCameraPermission) {
        if (hasCameraPermission && !controller.isReady) {
            context.findActivity()?.let { activity -> controller.start(activity) }
        }
    }

    if (!hasCameraPermission) {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(24.dp),
            verticalArrangement = Arrangement.Center,
            horizontalAlignment = Alignment.CenterHorizontally
        ) {
            Text(
                text = "Camera access needed",
                style = MaterialTheme.typography.titleLarge,
                fontWeight = FontWeight.Bold,
                textAlign = TextAlign.Center
            )
            Spacer(Modifier.height(8.dp))
            Text(
                text = "AR Area Measure uses your phone's camera and ARCore to work out the " +
                    "real-world size of an area automatically. No reference object or " +
                    "dimensions to type — results are shown in mm, cm, cm² and m².",
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                textAlign = TextAlign.Center
            )
            Spacer(Modifier.height(20.dp))
            Button(
                onClick = {
                    permissionRequested = true
                    permissionLauncher.launch(Manifest.permission.CAMERA)
                },
                modifier = Modifier.height(48.dp)
            ) {
                Text(if (permissionRequested) "Try again" else "Allow camera")
            }
            if (permissionRequested) {
                TextButton(onClick = { openAppSettings(context) }) { Text("Open app settings") }
            }
            Spacer(Modifier.height(12.dp))
            TextButton(onClick = onBack) { Text("Back to dashboard") }
        }
        return
    }

    val state = controller.state
    val showArView = controller.isReady && controller.errorMessage == null

    Box(modifier = Modifier.fillMaxSize().background(Color.Black)) {
        if (showArView) {
            AndroidView(
                factory = { viewContext ->
                    controller.surfaceViewForCompose() ?: View(viewContext)
                },
                modifier = Modifier.fillMaxSize()
            )
            ArOverlay(
                controller = controller,
                state = state,
                modifier = Modifier.fillMaxSize()
            )
        }

        // Top bar with status.
        val statusText = when {
            controller.errorMessage != null -> "AR camera needs attention"
            !state.isTracking -> "Move the phone slowly so AR can start tracking."
            !state.planeReady -> "Point at a flat surface and move slowly until it is detected."
            state.pointCount == 0 -> "Surface ready — tap the corners around the area."
            state.pointCount < 3 -> "Tap ${3 - state.pointCount} more corner(s) to calculate the area."
            else -> "Tap more corners to refine the area, or use Undo."
        }
        Row(
            modifier = Modifier
                .align(Alignment.TopStart)
                .fillMaxWidth()
                .background(Color.Black.copy(alpha = 0.58f))
                .pointerInput(Unit) { detectTapGestures(onTap = { }) }
                .padding(horizontal = 4.dp, vertical = 4.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            IconButton(onClick = onBack) {
                Icon(
                    Icons.AutoMirrored.Filled.ArrowBack,
                    contentDescription = "Back to dashboard",
                    tint = Color.White
                )
            }
            Column(modifier = Modifier.padding(end = 12.dp)) {
                Text(
                    text = "AR Area Measure",
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.Bold,
                    color = Color.White
                )
                Text(
                    text = statusText,
                    style = MaterialTheme.typography.labelSmall,
                    color = Color(0xFFB0BEC5)
                )
            }
        }

        controller.hint?.let { hint ->
            Text(
                text = hint,
                style = MaterialTheme.typography.bodySmall,
                color = Color.White,
                textAlign = TextAlign.Center,
                modifier = Modifier
                    .align(Alignment.TopCenter)
                    .padding(top = 96.dp, start = 16.dp, end = 16.dp)
                    .background(Color(0xE6253238), RoundedCornerShape(10.dp))
                    .padding(horizontal = 12.dp, vertical = 8.dp)
            )
        }

        if (!showArView) {
            Box(
                modifier = Modifier.fillMaxSize().padding(24.dp),
                contentAlignment = Alignment.Center
            ) {
                Column(
                    horizontalAlignment = Alignment.CenterHorizontally,
                    modifier = Modifier
                        .background(Color(0xE60F1E2E), RoundedCornerShape(16.dp))
                        .padding(20.dp)
                ) {
                    val error = controller.errorMessage
                    if (error != null) {
                        Text(
                            text = error,
                            style = MaterialTheme.typography.bodyMedium,
                            color = Color.White,
                            textAlign = TextAlign.Center
                        )
                        Spacer(Modifier.height(12.dp))
                        Button(onClick = {
                            context.findActivity()?.let { controller.retry(it) }
                        }) {
                            Text("Retry")
                        }
                    } else {
                        CircularProgressIndicator(color = ArHintColor)
                        Spacer(Modifier.height(12.dp))
                        Text(
                            text = "Starting AR camera…",
                            style = MaterialTheme.typography.bodyMedium,
                            color = Color.White
                        )
                    }
                }
            }
        }

        // Bottom result + controls panel.
        if (showArView) {
            Column(
                modifier = Modifier
                    .align(Alignment.BottomCenter)
                    .fillMaxWidth()
                    .background(Color.Black.copy(alpha = 0.74f))
                    .pointerInput(Unit) { detectTapGestures(onTap = { }) }
                    .padding(horizontal = 16.dp, vertical = 12.dp)
            ) {
            val metrics = state.metrics
            val area = metrics?.areaSquareMeters ?: 0.0
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.Bottom
            ) {
                Column {
                    Text(
                        text = "AREA",
                        style = MaterialTheme.typography.labelSmall,
                        color = Color(0xFFB0BEC5)
                    )
                    Text(
                        text = ArAreaFormatter.formatArea(area),
                        style = MaterialTheme.typography.titleLarge,
                        fontWeight = FontWeight.Bold,
                        color = ArHintColor
                    )
                    if (area >= 1.0) {
                        Text(
                            text = "= ${ArAreaFormatter.formatAreaInSquareCentimeters(area)}",
                            style = MaterialTheme.typography.labelSmall,
                            color = Color(0xFFB0BEC5)
                        )
                    }
                }
                Column(horizontalAlignment = Alignment.End) {
                    val extentA = metrics?.extentA
                    val extentB = metrics?.extentB
                    if (extentA != null && extentB != null) {
                        Text(
                            text = "SIZE",
                            style = MaterialTheme.typography.labelSmall,
                            color = Color(0xFFB0BEC5)
                        )
                        Text(
                            text = ArAreaFormatter.formatExtents(extentA, extentB),
                            style = MaterialTheme.typography.bodyMedium,
                            fontWeight = FontWeight.SemiBold,
                            color = Color.White,
                            textAlign = TextAlign.End
                        )
                    }
                    if (metrics != null) {
                        Text(
                            text = "Perimeter ${ArAreaFormatter.formatLength(metrics.perimeterMeters)}",
                            style = MaterialTheme.typography.labelSmall,
                            color = Color(0xFFB0BEC5)
                        )
                    }
                    Text(
                        text = "Corners ${state.pointCount}",
                        style = MaterialTheme.typography.labelSmall,
                        color = Color(0xFFB0BEC5)
                    )
                }
            }
            Spacer(Modifier.height(8.dp))
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                OutlinedButton(
                    onClick = { controller.undo() },
                    enabled = state.pointCount > 0,
                    colors = ButtonDefaults.outlinedButtonColors(contentColor = Color.White),
                    modifier = Modifier.weight(1f).height(44.dp)
                ) {
                    Text("Undo")
                }
                OutlinedButton(
                    onClick = { controller.clear() },
                    enabled = state.pointCount > 0,
                    colors = ButtonDefaults.outlinedButtonColors(contentColor = Color.White),
                    modifier = Modifier.weight(1f).height(44.dp)
                ) {
                    Text("Clear")
                }
            }
            Spacer(Modifier.height(4.dp))
            Text(
                text = "ARCore supplies the real-world scale automatically — no reference object needed.",
                style = MaterialTheme.typography.labelSmall,
                color = Color(0xFF90A4AE),
                textAlign = TextAlign.Center,
                modifier = Modifier.fillMaxWidth()
            )
            }
        }
    }
}

@Composable
private fun ArOverlay(
    controller: ArAreaController,
    state: ArAreaUiState,
    modifier: Modifier = Modifier
) {
    val labelPaint = remember {
        android.graphics.Paint(android.graphics.Paint.ANTI_ALIAS_FLAG).apply {
            color = android.graphics.Color.WHITE
            textAlign = android.graphics.Paint.Align.CENTER
        }
    }

    Canvas(
        modifier = modifier.pointerInput(controller) {
            detectTapGestures { offset -> controller.addTap(offset.x, offset.y) }
        }
    ) {
        val count = state.screenPoints.size
        if (count == 0 || size.width <= 0f || size.height <= 0f) return@Canvas
        val points: List<Offset?> = state.screenPoints.map { point ->
            point?.let {
                Offset(it.x * size.width, it.y * size.height)
            }
        }
        val edges = state.metrics?.edgeLengthsMeters

        if (count >= 3 && points.all { it != null }) {
            val polygon = Path().apply {
                val first = points[0]!!
                moveTo(first.x, first.y)
                for (index in 1 until count) {
                    val point = points[index]!!
                    lineTo(point.x, point.y)
                }
                close()
            }
            drawPath(polygon, color = Color(0xFF00E676).copy(alpha = 0.20f))
        }

        fun drawSegment(start: Offset?, end: Offset?, edgeIndex: Int) {
            if (start == null || end == null) return
            drawLine(
                color = Color(0xFF69F0AE),
                start = start,
                end = end,
                strokeWidth = 3.dp.toPx(),
                cap = StrokeCap.Round
            )
            val length = edges?.getOrNull(edgeIndex)
            if (length != null) {
                labelPaint.textSize = 11.sp.toPx()
                labelPaint.setShadowLayer(4.dp.toPx(), 0f, 0f, android.graphics.Color.BLACK)
                drawContext.canvas.nativeCanvas.drawText(
                    ArAreaFormatter.formatLength(length),
                    (start.x + end.x) / 2f,
                    (start.y + end.y) / 2f - 8.dp.toPx(),
                    labelPaint
                )
            }
        }

        for (index in 0 until count - 1) {
            drawSegment(points[index], points[index + 1], index)
        }
        if (count >= 3) {
            drawSegment(points[count - 1], points[0], count - 1)
        }

        points.forEachIndexed { index, point ->
            if (point != null) {
                val isFirst = index == 0
                val radius = if (isFirst) 7.dp.toPx() else 6.dp.toPx()
                drawCircle(
                    color = if (isFirst) Color(0xFF00E676) else Color(0xFFFFCA28),
                    radius = radius,
                    center = point
                )
                drawCircle(
                    color = Color.White,
                    radius = radius,
                    center = point,
                    style = Stroke(width = 2.dp.toPx())
                )
                labelPaint.clearShadowLayer()
                labelPaint.textSize = 10.sp.toPx()
                drawContext.canvas.nativeCanvas.drawText(
                    (index + 1).toString(),
                    point.x,
                    point.y - 12.dp.toPx(),
                    labelPaint
                )
            }
        }
    }
}

private fun openAppSettings(context: Context) {
    val intent = Intent(
        Settings.ACTION_APPLICATION_DETAILS_SETTINGS,
        Uri.fromParts("package", context.packageName, null)
    ).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
    runCatching { context.startActivity(intent) }
}
