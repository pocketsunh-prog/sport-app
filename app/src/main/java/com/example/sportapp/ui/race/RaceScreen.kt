package com.example.sportapp.ui.race

import android.Manifest
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.os.SystemClock
import android.provider.Settings
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.camera.view.PreviewView
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Remove
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilledTonalIconButton
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalLifecycleOwner
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.core.content.ContextCompat
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.viewmodel.compose.viewModel
import com.example.sportapp.camera.PoseFrame
import com.example.sportapp.data.model.RaceRecord
import com.example.sportapp.ui.race.RaceViewModel.RaceMode
import com.example.sportapp.util.BitmapUtils
import kotlinx.coroutines.delay
import java.util.Locale

private val TRACK_COLOR = Color(0xFF00E676)
private val FINISH_LINE_COLOR = Color(0xFFFFEB3B)
private const val CAMERA_ERROR_PREFIX = "Camera could not start"

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun RaceScreen(viewModel: RaceViewModel = viewModel()) {
    val context = LocalContext.current
    val lifecycleOwner = LocalLifecycleOwner.current
    val previewView = remember {
        PreviewView(context).apply { scaleType = PreviewView.ScaleType.FIT_CENTER }
    }

    var hasPermission by remember {
        mutableStateOf(
            ContextCompat.checkSelfPermission(context, Manifest.permission.CAMERA) ==
                PackageManager.PERMISSION_GRANTED
        )
    }
    var cameraPermissionRequested by remember { mutableStateOf(false) }
    val permissionLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.RequestPermission()
    ) { granted ->
        cameraPermissionRequested = true
        hasPermission = granted
    }

    fun hasLocationAccess(): Boolean =
        ContextCompat.checkSelfPermission(context, Manifest.permission.ACCESS_FINE_LOCATION) ==
            PackageManager.PERMISSION_GRANTED ||
            ContextCompat.checkSelfPermission(context, Manifest.permission.ACCESS_COARSE_LOCATION) ==
            PackageManager.PERMISSION_GRANTED

    var hasLocationPermission by remember { mutableStateOf(hasLocationAccess()) }
    val locationPermissionLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.RequestMultiplePermissions()
    ) { result ->
        hasLocationPermission =
            result[Manifest.permission.ACCESS_FINE_LOCATION] == true ||
                result[Manifest.permission.ACCESS_COARSE_LOCATION] == true
    }

    // Refresh permission state when returning from the system settings screen.
    DisposableEffect(lifecycleOwner) {
        val observer = LifecycleEventObserver { _, event ->
            if (event == Lifecycle.Event.ON_RESUME) {
                hasPermission =
                    ContextCompat.checkSelfPermission(context, Manifest.permission.CAMERA) ==
                        PackageManager.PERMISSION_GRANTED
                hasLocationPermission = hasLocationPermission || hasLocationAccess()
            }
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose { lifecycleOwner.lifecycle.removeObserver(observer) }
    }

    if (!hasPermission) {
        CameraPermissionContent(
            cameraPermissionRequested = cameraPermissionRequested,
            onRequest = { permissionLauncher.launch(Manifest.permission.CAMERA) },
            onOpenSettings = { openAppSettings(context) }
        )
        return
    }

    var cameraRestartKey by remember { mutableIntStateOf(0) }
    LaunchedEffect(hasPermission, cameraRestartKey) {
        if (hasPermission) {
            viewModel.cameraManager
                .start(lifecycleOwner, previewView.surfaceProvider)
                .onFailure { viewModel.reportCameraError(it) }
        }
    }

    LaunchedEffect(hasPermission, hasLocationPermission, viewModel.locationPromptShown) {
        // Location is optional (used to tag records); ask once, then respect the answer.
        if (hasPermission && !hasLocationPermission && !viewModel.locationPromptShown) {
            viewModel.locationPromptShown = true
            locationPermissionLauncher.launch(
                arrayOf(
                    Manifest.permission.ACCESS_FINE_LOCATION,
                    Manifest.permission.ACCESS_COARSE_LOCATION
                )
            )
        }
    }

    DisposableEffect(Unit) {
        onDispose {
            // Free the camera when leaving the tab, unless a session still needs live detection.
            if (!viewModel.isSessionRunning) viewModel.cameraManager.stop()
        }
    }

    val pose by viewModel.cameraManager.pose.collectAsState()
    val tracking = pose?.hasPose == true

    var now by remember { mutableLongStateOf(SystemClock.elapsedRealtime()) }
    LaunchedEffect(viewModel.isRunning) {
        while (viewModel.isRunning) {
            now = SystemClock.elapsedRealtime()
            delay(16)
        }
    }
    val displayMs = when {
        viewModel.isRunning -> now - viewModel.startedAt
        viewModel.finalMs != null -> viewModel.finalMs!!
        else -> 0L
    }

    Box(modifier = Modifier.fillMaxSize()) {
        AndroidView(factory = { previewView }, modifier = Modifier.fillMaxSize())

        // Live torso marker, mapped onto the FIT_CENTER preview.
        PoseMarker(pose = pose, modifier = Modifier.fillMaxSize())

        // Centre finish line: green while the runner is being tracked in auto mode.
        val lineColor = if (viewModel.isSessionRunning && viewModel.mode == RaceMode.AUTO && tracking) {
            TRACK_COLOR
        } else {
            FINISH_LINE_COLOR
        }
        Box(
            modifier = Modifier
                .align(Alignment.Center)
                .width(3.dp)
                .fillMaxHeight()
                .background(lineColor.copy(alpha = 0.85f))
        )

        // Timer + live detection status.
        TimerCard(
            viewModel = viewModel,
            displayMs = displayMs,
            tracking = tracking,
            modifier = Modifier
                .align(Alignment.TopCenter)
                .padding(12.dp)
        )

        // Zoom controls.
        Column(
            modifier = Modifier
                .align(Alignment.CenterEnd)
                .padding(8.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            FilledTonalIconButton(onClick = { viewModel.zoomIn() }) {
                Icon(Icons.Default.Add, contentDescription = "Zoom in")
            }
            Text(
                text = String.format(Locale.US, "%.1f×", viewModel.zoom),
                style = MaterialTheme.typography.labelSmall,
                color = Color.White,
                modifier = Modifier
                    .background(Color.Black.copy(alpha = 0.55f), RoundedCornerShape(6.dp))
                    .padding(horizontal = 6.dp, vertical = 2.dp)
            )
            FilledTonalIconButton(onClick = { viewModel.zoomOut() }) {
                Icon(Icons.Default.Remove, contentDescription = "Zoom out")
            }
        }

        // Controls.
        Column(
            modifier = Modifier
                .align(Alignment.BottomCenter)
                .fillMaxWidth()
                .background(Color.Black.copy(alpha = 0.82f))
                .padding(horizontal = 12.dp, vertical = 10.dp),
            horizontalAlignment = Alignment.CenterHorizontally
        ) {
            RaceControls(viewModel)
        }
    }

    viewModel.error?.let { msg ->
        val isCameraError = msg.startsWith(CAMERA_ERROR_PREFIX)
        AlertDialog(
            onDismissRequest = { viewModel.clearError() },
            title = { Text(if (isCameraError) "Camera unavailable" else "Error") },
            text = { Text(msg) },
            confirmButton = {
                TextButton(onClick = {
                    viewModel.clearError()
                    if (isCameraError) cameraRestartKey += 1
                }) { Text(if (isCameraError) "Retry" else "OK") }
            },
            dismissButton = if (isCameraError) {
                {
                    TextButton(onClick = { viewModel.clearError() }) { Text("Close") }
                }
            } else {
                null
            }
        )
    }
}

@Composable
private fun CameraPermissionContent(
    cameraPermissionRequested: Boolean,
    onRequest: () -> Unit,
    onOpenSettings: () -> Unit
) {
    Column(
        modifier = Modifier
            .fillMaxSize()
            .padding(32.dp),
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
            text = "Race uses the on-device camera to follow the runner and stop the timer at the " +
                "yellow finish line. Footage stays on your phone.",
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            textAlign = TextAlign.Center
        )
        Spacer(Modifier.height(20.dp))
        Button(
            onClick = onRequest,
            modifier = Modifier.height(48.dp)
        ) {
            Text(if (cameraPermissionRequested) "Try again" else "Allow camera")
        }
        if (cameraPermissionRequested) {
            TextButton(onClick = onOpenSettings) { Text("Open app settings") }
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

/** Draws a ring around the detected torso centre, aligned with PreviewView's FIT_CENTER scaling. */
@Composable
private fun PoseMarker(pose: PoseFrame?, modifier: Modifier = Modifier) {
    if (pose == null || !pose.hasPose) return
    val x = pose.centerXNormalized ?: return
    val y = pose.centerYNormalized ?: return
    if (pose.uprightWidth <= 0 || pose.uprightHeight <= 0) return

    Canvas(modifier = modifier) {
        if (size.width <= 0f || size.height <= 0f) return@Canvas
        val imageAspect = pose.uprightWidth.toFloat() / pose.uprightHeight.toFloat()
        val viewAspect = size.width / size.height
        val contentWidth: Float
        val contentHeight: Float
        if (viewAspect > imageAspect) {
            contentHeight = size.height
            contentWidth = contentHeight * imageAspect
        } else {
            contentWidth = size.width
            contentHeight = contentWidth / imageAspect
        }
        val center = Offset(
            x = (size.width - contentWidth) / 2f + x * contentWidth,
            y = (size.height - contentHeight) / 2f + y * contentHeight
        )
        drawCircle(color = TRACK_COLOR.copy(alpha = 0.22f), radius = 22.dp.toPx(), center = center)
        drawCircle(
            color = TRACK_COLOR,
            radius = 22.dp.toPx(),
            center = center,
            style = Stroke(width = 3.dp.toPx())
        )
        drawCircle(color = Color.White, radius = 5.dp.toPx(), center = center)
    }
}

@Composable
private fun TimerCard(
    viewModel: RaceViewModel,
    displayMs: Long,
    tracking: Boolean,
    modifier: Modifier = Modifier
) {
    val statusText: String
    val statusColor: Color
    when {
        !viewModel.isSessionRunning && tracking -> {
            statusText = "Runner detected — ready to start"
            statusColor = Color(0xFF69F0AE)
        }
        !viewModel.isSessionRunning -> {
            statusText = "Keep the runner fully in frame, then tap Start"
            statusColor = Color(0xFFCCCCCC)
        }
        viewModel.mode == RaceMode.MANUAL -> {
            statusText = "Manual mode — save each finish with the button"
            statusColor = Color(0xFFCCCCCC)
        }
        viewModel.isRunning && tracking -> {
            statusText = "Tracking runner — timer stops at the line"
            statusColor = Color(0xFF69F0AE)
        }
        else -> {
            statusText = "Searching for the runner… keep them in frame"
            statusColor = Color(0xFFFFC107)
        }
    }

    Column(
        modifier = modifier
            .background(Color.Black.copy(alpha = 0.72f), RoundedCornerShape(14.dp))
            .padding(horizontal = 20.dp, vertical = 10.dp),
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        Text(
            text = viewModel.format(displayMs),
            style = MaterialTheme.typography.headlineMedium,
            fontWeight = FontWeight.Bold,
            fontFamily = FontFamily.Monospace,
            color = Color.White
        )
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text(
                text = "${viewModel.distance} m",
                style = MaterialTheme.typography.bodySmall,
                color = Color(0xFFCCCCCC)
            )
            if (viewModel.isSessionRunning) {
                Text(
                    text = "  ·  Split ${viewModel.segmentCount + 1}",
                    style = MaterialTheme.typography.labelMedium,
                    color = Color(0xFF81D4FA),
                    fontWeight = FontWeight.Bold
                )
            }
        }
        Spacer(Modifier.height(3.dp))
        Text(
            text = statusText,
            style = MaterialTheme.typography.labelSmall,
            color = statusColor,
            textAlign = TextAlign.Center
        )
        viewModel.lastRecord?.let { record ->
            Spacer(Modifier.height(8.dp))
            RecordHeader(record, format = viewModel::format)
        }
    }
}

@Composable
private fun RaceControls(viewModel: RaceViewModel) {
    val locked = viewModel.isSessionRunning

    // Record mode: AUTO (finish on line crossing) vs MANUAL (button only).
    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.Center
    ) {
        RaceMode.entries.forEachIndexed { index, m ->
            FilterChip(
                selected = viewModel.mode == m,
                onClick = { viewModel.selectMode(m) },
                enabled = !locked,
                label = { Text(if (m == RaceMode.AUTO) "Auto" else "Manual") },
                modifier = Modifier.weight(1f)
            )
            if (index < RaceMode.entries.lastIndex) Spacer(Modifier.width(6.dp))
        }
    }
    Spacer(Modifier.height(8.dp))

    // Distance presets + custom input (locked while a session is running).
    Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.Center) {
        listOf(60, 100, 200, 400).forEachIndexed { index, m ->
            DistanceButton(
                meters = m,
                selected = viewModel.distance == m,
                enabled = !locked,
                onClick = { viewModel.selectDistance(m) },
                modifier = Modifier.weight(1f)
            )
            if (index < 3) Spacer(Modifier.width(4.dp))
        }
    }
    Spacer(Modifier.height(6.dp))
    var distanceText by remember(viewModel.distance) { mutableStateOf(viewModel.distance.toString()) }
    OutlinedTextField(
        value = distanceText,
        onValueChange = { raw ->
            val digits = raw.filter { it.isDigit() }.take(5)
            distanceText = digits
            viewModel.setCustomDistance(digits)
        },
        label = { Text("Custom distance (m)") },
        singleLine = true,
        enabled = !locked,
        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
        modifier = Modifier.fillMaxWidth()
    )
    Spacer(Modifier.height(10.dp))

    if (viewModel.isSessionRunning) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            Button(
                onClick = { viewModel.nextRecord() },
                modifier = Modifier.weight(1f).height(52.dp)
            ) {
                Text("Save & next")
            }
            Button(
                onClick = { viewModel.stopAll() },
                colors = ButtonDefaults.buttonColors(containerColor = Color(0xFFD32F2F)),
                modifier = Modifier.weight(1f).height(52.dp)
            ) {
                Text(if (viewModel.mode == RaceMode.AUTO) "End session" else "Stop & save")
            }
        }
    } else {
        Button(
            onClick = { viewModel.start() },
            colors = ButtonDefaults.buttonColors(containerColor = Color(0xFF2E7D32)),
            modifier = Modifier.fillMaxWidth().height(52.dp)
        ) {
            Icon(Icons.Default.PlayArrow, contentDescription = null)
            Spacer(Modifier.width(6.dp))
            Text("Start", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
        }
    }
    Spacer(Modifier.height(4.dp))
    Text(
        text = if (viewModel.isSessionRunning) {
            if (viewModel.mode == RaceMode.AUTO) {
                "Auto splits save at the line; End session leaves the unfinished lap out."
            } else {
                "Manual mode: save each finish with the button."
            }
        } else {
            "Keep the phone steady and the runner fully in view. " +
                "Auto saves at the line; Manual saves on tap. Fields lock while timing."
        },
        style = MaterialTheme.typography.labelSmall,
        color = Color(0xFF9E9E9E),
        textAlign = TextAlign.Center
    )
}

@Composable
private fun DistanceButton(
    meters: Int,
    selected: Boolean,
    enabled: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    Button(
        onClick = onClick,
        enabled = enabled,
        modifier = modifier.height(40.dp),
        colors = if (selected) ButtonDefaults.buttonColors() else ButtonDefaults.outlinedButtonColors(),
        border = if (selected) null else ButtonDefaults.outlinedButtonBorder
    ) {
        Text("$meters")
    }
}

@Composable
private fun RecordHeader(record: RaceRecord, format: (Long) -> String) {
    val bitmap = remember(record.photoPath) {
        record.photoPath?.let { BitmapUtils.decodeWithOrientation(it) }
    }
    Row(verticalAlignment = Alignment.CenterVertically) {
        if (bitmap != null) {
            Image(
                bitmap = bitmap.asImageBitmap(),
                contentDescription = "Finish photo",
                contentScale = ContentScale.Crop,
                modifier = Modifier
                    .size(56.dp)
                    .clip(RoundedCornerShape(8.dp))
            )
            Spacer(Modifier.width(10.dp))
        }
        Column {
            Text(
                text = "Last split: ${record.distanceMeters} m",
                style = MaterialTheme.typography.bodyMedium,
                fontWeight = FontWeight.Bold,
                color = Color.White
            )
            Text(
                text = format(record.timeMs),
                style = MaterialTheme.typography.bodySmall,
                color = Color(0xFFCCCCCC)
            )
        }
    }
}
