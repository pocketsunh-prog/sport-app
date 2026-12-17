package com.example.sportapp.ui.area

import android.Manifest
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.provider.Settings
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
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
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.nativeCanvas
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalLifecycleOwner
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.viewmodel.compose.viewModel
import com.example.sportapp.area.AreaFormatter
import com.example.sportapp.area.AreaGeometry
import com.example.sportapp.area.AreaViewModel
import com.example.sportapp.area.GeoPoint
import com.example.sportapp.area.GpsAreaTracker
import java.util.Locale
import kotlin.math.log10
import kotlin.math.max
import kotlin.math.min
import kotlin.math.pow

@Composable
fun AreaMeasureScreen(
    onBack: () -> Unit,
    viewModel: AreaViewModel = viewModel()
) {
    val context = LocalContext.current
    val lifecycleOwner = LocalLifecycleOwner.current
    var permissionRequested by remember { mutableStateOf(viewModel.permissionPromptRequested) }

    val permissionLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.RequestMultiplePermissions()
    ) {
        permissionRequested = true
        viewModel.refreshEnvironment()
    }

    LaunchedEffect(Unit) {
        viewModel.refreshEnvironment()
        if (!viewModel.hasPrecisePermission && !viewModel.permissionPromptRequested) {
            viewModel.permissionPromptRequested = true
            permissionRequested = true
            permissionLauncher.launch(
                arrayOf(
                    Manifest.permission.ACCESS_FINE_LOCATION,
                    Manifest.permission.ACCESS_COARSE_LOCATION
                )
            )
        }
    }

    // Pause recording if the app goes to the background or the user leaves this screen.
    DisposableEffect(lifecycleOwner) {
        val observer = LifecycleEventObserver { _, event ->
            when (event) {
                Lifecycle.Event.ON_RESUME -> viewModel.refreshEnvironment()
                Lifecycle.Event.ON_PAUSE -> viewModel.pause()
                else -> Unit
            }
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose {
            lifecycleOwner.lifecycle.removeObserver(observer)
            viewModel.pause()
        }
    }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(16.dp)
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            IconButton(onClick = onBack) {
                Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "Back to dashboard")
            }
            Column(modifier = Modifier.padding(start = 4.dp)) {
                Text(
                    text = "Area Measure",
                    style = MaterialTheme.typography.titleLarge,
                    fontWeight = FontWeight.Bold
                )
                Text(
                    text = "GPS loop · automatic area, no distances to type",
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
        }
        Spacer(Modifier.height(12.dp))

        if (!viewModel.hasPrecisePermission) {
            PermissionCard(
                permissionRequested = permissionRequested,
                onRequest = {
                    permissionRequested = true
                    permissionLauncher.launch(
                        arrayOf(
                            Manifest.permission.ACCESS_FINE_LOCATION,
                            Manifest.permission.ACCESS_COARSE_LOCATION
                        )
                    )
                },
                onOpenSettings = { openAppSettings(context) }
            )
        } else {
            Text(
                text = "Walk or run once around the boundary. The app records GPS points and " +
                    "automatically calculates the enclosed area — there are no distances to type.",
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
            Spacer(Modifier.height(12.dp))

            StatsCard(viewModel)
            Spacer(Modifier.height(12.dp))

            PathCard(viewModel)
            Spacer(Modifier.height(12.dp))

            GuidanceCard(
                viewModel = viewModel,
                onOpenLocationSettings = { openLocationSettings(context) }
            )
            Spacer(Modifier.height(12.dp))

            ControlButtons(viewModel)
            Spacer(Modifier.height(8.dp))
            Text(
                text = "Tip: for the best area accuracy, wait for GPS ±5 m and close the loop " +
                    "right at the green start marker.",
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                textAlign = TextAlign.Center,
                modifier = Modifier.fillMaxWidth()
            )
        }
    }
}

@Composable
private fun PermissionCard(
    permissionRequested: Boolean,
    onRequest: () -> Unit,
    onOpenSettings: () -> Unit
) {
    Card(modifier = Modifier.fillMaxWidth()) {
        Column(modifier = Modifier.padding(20.dp)) {
            Text(
                text = "Precise location needed",
                style = MaterialTheme.typography.titleMedium,
                fontWeight = FontWeight.Bold
            )
            Spacer(Modifier.height(8.dp))
            Text(
                text = "Area Measure uses GPS to measure the boundary you walk. Location is only " +
                    "used while recording, and your measurements stay on this device.",
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
            Spacer(Modifier.height(16.dp))
            Button(
                onClick = onRequest,
                modifier = Modifier.fillMaxWidth().height(48.dp)
            ) {
                Text("Allow precise location")
            }
            if (permissionRequested) {
                TextButton(
                    onClick = onOpenSettings,
                    modifier = Modifier.align(Alignment.CenterHorizontally)
                ) {
                    Text("Open app settings")
                }
            }
        }
    }
}

@Composable
private fun StatsCard(viewModel: AreaViewModel) {
    Card(modifier = Modifier.fillMaxWidth()) {
        Column(modifier = Modifier.padding(16.dp)) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.Bottom
            ) {
                Column {
                    Text(
                        text = "AREA",
                        style = MaterialTheme.typography.labelMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    Text(
                        text = AreaFormatter.formatArea(viewModel.areaSquareMeters),
                        style = MaterialTheme.typography.headlineMedium,
                        fontWeight = FontWeight.Bold,
                        color = MaterialTheme.colorScheme.primary
                    )
                }
                if (viewModel.areaSquareMeters >= 10_000.0) {
                    Text(
                        text = AreaFormatter.formatSquareMeters(viewModel.areaSquareMeters),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }
            Spacer(Modifier.height(10.dp))
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Metric(label = "PERIMETER", value = AreaFormatter.formatDistance(viewModel.perimeterMeters))
                Metric(label = "WALKED", value = AreaFormatter.formatDistance(viewModel.walkedMeters))
                Metric(
                    label = "GPS ACCURACY",
                    value = AreaFormatter.formatAccuracy(viewModel.currentAccuracyMeters)
                )
            }
        }
    }
}

@Composable
private fun Metric(label: String, value: String) {
    Column {
        Text(
            text = label,
            style = MaterialTheme.typography.labelSmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant
        )
        Text(
            text = value,
            style = MaterialTheme.typography.bodyMedium,
            fontWeight = FontWeight.SemiBold
        )
    }
}

@Composable
private fun PathCard(viewModel: AreaViewModel) {
    Card(modifier = Modifier.fillMaxWidth()) {
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .height(260.dp)
                .background(Color(0xFF0F1E2E))
        ) {
            if (viewModel.points.isEmpty()) {
                Text(
                    text = "Your GPS path will be drawn here.\nStart at a corner and walk around the boundary.",
                    style = MaterialTheme.typography.bodySmall,
                    color = Color(0xFFB0BEC5),
                    textAlign = TextAlign.Center,
                    modifier = Modifier.align(Alignment.Center).padding(24.dp)
                )
            } else {
                AreaPathCanvas(
                    points = viewModel.points,
                    loopClosed = viewModel.loopClosed,
                    modifier = Modifier.fillMaxSize().padding(8.dp)
                )
            }
        }
    }
}

@Composable
private fun GuidanceCard(
    viewModel: AreaViewModel,
    onOpenLocationSettings: () -> Unit
) {
    val status = viewModel.status
    val accuracy = viewModel.currentAccuracyMeters
    val guidance: String
    val guidanceColor: Color
    when {
        !viewModel.isGpsEnabled -> {
            guidance = "Location is off. Turn on GPS to record your boundary."
            guidanceColor = Color(0xFFEF6C00)
        }
        status == AreaViewModel.Status.IDLE -> {
            guidance = "Stand at a corner of the boundary and tap Start measuring."
            guidanceColor = MaterialTheme.colorScheme.onSurfaceVariant
        }
        status == AreaViewModel.Status.TRACKING && accuracy == null -> {
            guidance = "Waiting for a GPS fix… keep the phone with a clear view of the sky."
            guidanceColor = MaterialTheme.colorScheme.onSurfaceVariant
        }
        status == AreaViewModel.Status.TRACKING &&
            accuracy!! > GpsAreaTracker.DEFAULT_MAX_ACCURACY_METERS -> {
            guidance = "GPS accuracy is weak (${AreaFormatter.formatAccuracy(accuracy)}). " +
                "Wait for a better fix or move to open sky."
            guidanceColor = Color(0xFFEF6C00)
        }
        status == AreaViewModel.Status.TRACKING && viewModel.loopClosed -> {
            guidance = "Loop closed! The area is calculated — tap Finish to lock in the result."
            guidanceColor = Color(0xFF2E7D32)
        }
        status == AreaViewModel.Status.TRACKING && viewModel.pointCount >= 3 -> {
            guidance = "Boundary recorded so far. Keep going back to the green start marker."
            guidanceColor = MaterialTheme.colorScheme.onSurfaceVariant
        }
        status == AreaViewModel.Status.TRACKING -> {
            guidance = "Recording the boundary… ${viewModel.pointCount} GPS points."
            guidanceColor = MaterialTheme.colorScheme.onSurfaceVariant
        }
        status == AreaViewModel.Status.PAUSED -> {
            guidance = "Recording is paused. Tap Resume to continue the same loop."
            guidanceColor = MaterialTheme.colorScheme.onSurfaceVariant
        }
        status == AreaViewModel.Status.FINISHED && viewModel.loopClosed -> {
            guidance = "Finished — area calculated from a closed GPS loop."
            guidanceColor = Color(0xFF2E7D32)
        }
        status == AreaViewModel.Status.FINISHED -> {
            guidance = "Finished, but the loop was not closed. The area closes straight " +
                "from the last point back to the start."
            guidanceColor = Color(0xFFEF6C00)
        }
        else -> {
            guidance = ""
            guidanceColor = MaterialTheme.colorScheme.onSurfaceVariant
        }
    }

    Card(modifier = Modifier.fillMaxWidth()) {
        Column(modifier = Modifier.padding(14.dp)) {
            Text(
                text = guidance,
                style = MaterialTheme.typography.bodySmall,
                color = guidanceColor
            )
            viewModel.message?.let { errorText ->
                Spacer(Modifier.height(6.dp))
                Text(
                    text = errorText,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.error
                )
            }
            if (!viewModel.isGpsEnabled) {
                Spacer(Modifier.height(8.dp))
                OutlinedButton(onClick = onOpenLocationSettings) {
                    Text("Open location settings")
                }
            }
        }
    }
}

@Composable
private fun ControlButtons(viewModel: AreaViewModel) {
    when (viewModel.status) {
        AreaViewModel.Status.IDLE -> {
            Button(
                onClick = { viewModel.start() },
                shape = RoundedCornerShape(14.dp),
                colors = ButtonDefaults.buttonColors(containerColor = Color(0xFF2E7D32)),
                modifier = Modifier.fillMaxWidth().height(56.dp)
            ) {
                Icon(Icons.Default.PlayArrow, contentDescription = null)
                Spacer(Modifier.width(6.dp))
                Text(
                    text = "Start measuring",
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.Bold
                )
            }
        }

        AreaViewModel.Status.TRACKING -> {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                OutlinedButton(
                    onClick = { viewModel.pause() },
                    modifier = Modifier.weight(1f).height(52.dp)
                ) {
                    Text("Pause")
                }
                Button(
                    onClick = { viewModel.finish() },
                    colors = ButtonDefaults.buttonColors(containerColor = Color(0xFF1565C0)),
                    modifier = Modifier.weight(1f).height(52.dp)
                ) {
                    Text("Finish")
                }
            }
        }

        AreaViewModel.Status.PAUSED -> {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                Button(
                    onClick = { viewModel.resume() },
                    modifier = Modifier.weight(1f).height(52.dp)
                ) {
                    Text("Resume")
                }
                OutlinedButton(
                    onClick = { viewModel.finish() },
                    modifier = Modifier.weight(1f).height(52.dp)
                ) {
                    Text("Finish")
                }
            }
            TextButton(
                onClick = { viewModel.reset() },
                modifier = Modifier.fillMaxWidth()
            ) {
                Text("Discard measurement")
            }
        }

        AreaViewModel.Status.FINISHED -> {
            Button(
                onClick = { viewModel.start() },
                shape = RoundedCornerShape(14.dp),
                modifier = Modifier.fillMaxWidth().height(54.dp)
            ) {
                Icon(Icons.Default.PlayArrow, contentDescription = null)
                Spacer(Modifier.width(6.dp))
                Text("Start new measurement")
            }
            TextButton(
                onClick = { viewModel.reset() },
                modifier = Modifier.fillMaxWidth()
            ) {
                Text("Clear result")
            }
        }
    }
}

@Composable
private fun AreaPathCanvas(
    points: List<GeoPoint>,
    loopClosed: Boolean,
    modifier: Modifier = Modifier
) {
    val labelPaint = remember {
        android.graphics.Paint(android.graphics.Paint.ANTI_ALIAS_FLAG).apply {
            color = android.graphics.Color.WHITE
        }
    }

    Canvas(modifier = modifier) {
        if (points.isEmpty() || size.width <= 0f || size.height <= 0f) return@Canvas

        val local = AreaGeometry.projectToLocalMeters(points)
        var minX = Double.POSITIVE_INFINITY
        var maxX = Double.NEGATIVE_INFINITY
        var minY = Double.POSITIVE_INFINITY
        var maxY = Double.NEGATIVE_INFINITY
        for (point in local) {
            minX = min(minX, point.xMeters)
            maxX = max(maxX, point.xMeters)
            minY = min(minY, point.yMeters)
            maxY = max(maxY, point.yMeters)
        }
        // Keep a minimum visible span so a few jittery points are not zoomed into giant lines.
        val spanX = max(maxX - minX, 10.0)
        val spanY = max(maxY - minY, 10.0)
        val padding = 26.dp.toPx()
        val availableWidth = size.width - padding * 2
        val availableHeight = size.height - padding * 2
        if (availableWidth <= 0f || availableHeight <= 0f) return@Canvas

        val scale = min(availableWidth / spanX.toFloat(), availableHeight / spanY.toFloat())
        val centerX = (minX + maxX) / 2.0
        val centerY = (minY + maxY) / 2.0
        val screenPoints = local.map { point ->
            Offset(
                x = (size.width / 2f + ((point.xMeters - centerX) * scale)).toFloat(),
                y = (size.height / 2f - ((point.yMeters - centerY) * scale)).toFloat()
            )
        }

        if (screenPoints.size >= 3) {
            val polygon = Path().apply {
                moveTo(screenPoints.first().x, screenPoints.first().y)
                for (index in 1 until screenPoints.size) {
                    lineTo(screenPoints[index].x, screenPoints[index].y)
                }
                close()
            }
            drawPath(polygon, color = Color(0xFF00E676).copy(alpha = 0.16f))
        }

        val path = Path().apply {
            moveTo(screenPoints.first().x, screenPoints.first().y)
            for (index in 1 until screenPoints.size) {
                lineTo(screenPoints[index].x, screenPoints[index].y)
            }
        }
        drawPath(
            path = path,
            color = Color(0xFF29B6F6),
            style = Stroke(
                width = 3.dp.toPx(),
                cap = StrokeCap.Round,
                join = StrokeJoin.Round
            )
        )

        if (screenPoints.size >= 2) {
            val closing = Path().apply {
                moveTo(screenPoints.last().x, screenPoints.last().y)
                lineTo(screenPoints.first().x, screenPoints.first().y)
            }
            drawPath(
                path = closing,
                color = if (loopClosed) Color(0xFF00E676) else Color.White.copy(alpha = 0.35f),
                style = Stroke(
                    width = 2.dp.toPx(),
                    pathEffect = PathEffect.dashPathEffect(floatArrayOf(10f, 8f), 0f)
                )
            )
        }

        val start = screenPoints.first()
        drawCircle(Color(0xFF00E676), radius = 7.dp.toPx(), center = start)
        drawCircle(
            color = Color.White,
            radius = 7.dp.toPx(),
            center = start,
            style = Stroke(width = 2.dp.toPx())
        )
        val current = screenPoints.last()
        drawCircle(Color(0xFFFFCA28), radius = 5.5.dp.toPx(), center = current)

        // Scale bar in the bottom-left corner.
        val niceMeters = niceScaleMeters((90.dp.toPx() / scale).toDouble())
        val barPixels = (niceMeters * scale).toFloat()
        val barY = size.height - padding * 0.6f
        val barStartX = padding
        val tick = 5.dp.toPx()
        drawLine(
            color = Color.White,
            start = Offset(barStartX, barY),
            end = Offset(barStartX + barPixels, barY),
            strokeWidth = 2.dp.toPx()
        )
        drawLine(
            color = Color.White,
            start = Offset(barStartX, barY - tick),
            end = Offset(barStartX, barY + tick),
            strokeWidth = 2.dp.toPx()
        )
        drawLine(
            color = Color.White,
            start = Offset(barStartX + barPixels, barY - tick),
            end = Offset(barStartX + barPixels, barY + tick),
            strokeWidth = 2.dp.toPx()
        )
        labelPaint.textAlign = android.graphics.Paint.Align.LEFT
        labelPaint.textSize = 12.sp.toPx()
        val scaleLabel = if (niceMeters >= 1000.0) {
            String.format(Locale.US, "%.1f km", niceMeters / 1000.0)
        } else {
            String.format(Locale.US, "%.0f m", niceMeters)
        }
        drawContext.canvas.nativeCanvas.drawText(
            scaleLabel,
            barStartX,
            barY - 8.dp.toPx(),
            labelPaint
        )

        // North indicator in the top-right corner.
        val northX = size.width - padding
        val northTop = padding + 4.dp.toPx()
        val northLength = 20.dp.toPx()
        drawLine(
            color = Color.White,
            start = Offset(northX, northTop + northLength),
            end = Offset(northX, northTop),
            strokeWidth = 2.dp.toPx()
        )
        drawLine(
            color = Color.White,
            start = Offset(northX, northTop),
            end = Offset(northX - 4.dp.toPx(), northTop + 7.dp.toPx()),
            strokeWidth = 2.dp.toPx()
        )
        drawLine(
            color = Color.White,
            start = Offset(northX, northTop),
            end = Offset(northX + 4.dp.toPx(), northTop + 7.dp.toPx()),
            strokeWidth = 2.dp.toPx()
        )
        labelPaint.textAlign = android.graphics.Paint.Align.CENTER
        labelPaint.textSize = 11.sp.toPx()
        drawContext.canvas.nativeCanvas.drawText(
            "N",
            northX,
            northTop + northLength + 13.dp.toPx(),
            labelPaint
        )
    }
}

/** Chooses a 1/2/5 × 10ⁿ metre length that is no longer than [rawMeters]. */
private fun niceScaleMeters(rawMeters: Double): Double {
    if (!rawMeters.isFinite() || rawMeters <= 0.0) return 1.0
    val exponent = kotlin.math.floor(log10(rawMeters))
    val base = 10.0.pow(exponent)
    val fraction = rawMeters / base
    val niceFraction = when {
        fraction >= 5.0 -> 5.0
        fraction >= 2.0 -> 2.0
        else -> 1.0
    }
    return niceFraction * base
}

private fun openAppSettings(context: Context) {
    val intent = Intent(
        Settings.ACTION_APPLICATION_DETAILS_SETTINGS,
        Uri.fromParts("package", context.packageName, null)
    ).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
    runCatching { context.startActivity(intent) }
}

private fun openLocationSettings(context: Context) {
    val intent = Intent(Settings.ACTION_LOCATION_SOURCE_SETTINGS)
        .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
    runCatching { context.startActivity(intent) }
}
