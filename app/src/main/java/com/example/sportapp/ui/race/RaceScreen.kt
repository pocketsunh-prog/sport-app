package com.example.sportapp.ui.race

import android.Manifest
import android.content.pm.PackageManager
import android.os.SystemClock
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.camera.view.PreviewView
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
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.FilterChip
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalLifecycleOwner
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.core.content.ContextCompat
import androidx.lifecycle.viewmodel.compose.viewModel
import com.example.sportapp.data.model.RaceRecord
import com.example.sportapp.ui.race.RaceViewModel.RaceMode
import com.example.sportapp.util.BitmapUtils
import kotlinx.coroutines.delay

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun RaceScreen(viewModel: RaceViewModel = viewModel()) {
    val context = LocalContext.current
    val lifecycleOwner = LocalLifecycleOwner.current
    val previewView = remember { PreviewView(context) }
    var hasPermission by remember {
        mutableStateOf(
            ContextCompat.checkSelfPermission(context, Manifest.permission.CAMERA) == PackageManager.PERMISSION_GRANTED
        )
    }
    val permissionLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.RequestPermission()
    ) { granted -> hasPermission = granted }

    var hasLocationPermission by remember {
        mutableStateOf(
            ContextCompat.checkSelfPermission(context, Manifest.permission.ACCESS_FINE_LOCATION) == PackageManager.PERMISSION_GRANTED
        )
    }
    val locationPermissionLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.RequestPermission()
    ) { granted -> hasLocationPermission = granted }

    LaunchedEffect(hasPermission) {
        if (hasPermission) {
            viewModel.cameraManager.start(lifecycleOwner, previewView.surfaceProvider)
        }
    }

    LaunchedEffect(hasPermission, hasLocationPermission) {
        if (hasPermission && !hasLocationPermission) {
            locationPermissionLauncher.launch(Manifest.permission.ACCESS_FINE_LOCATION)
        }
    }

    if (!hasPermission) {
        Column(
            modifier = Modifier.fillMaxSize().padding(32.dp),
            verticalArrangement = Arrangement.Center,
            horizontalAlignment = Alignment.CenterHorizontally
        ) {
            Text("Camera permission is required to time a race.")
            Spacer(Modifier.height(16.dp))
            Button(onClick = { permissionLauncher.launch(Manifest.permission.CAMERA) }) {
                Text("Grant permission")
            }
        }
        return
    }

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

        // Centre finish line.
        Box(
            modifier = Modifier
                .align(Alignment.Center)
                .width(3.dp)
                .fillMaxHeight()
                .background(Color(0xFFFFEB3B).copy(alpha = 0.8f))
        )

        // Timer overlay.
        Column(
            modifier = Modifier
                .align(Alignment.TopCenter)
                .padding(12.dp)
                .background(Color.Black.copy(alpha = 0.7f), RoundedCornerShape(12.dp))
                .padding(horizontal = 20.dp, vertical = 10.dp),
            horizontalAlignment = Alignment.CenterHorizontally
        ) {
            Text(
                text = viewModel.format(displayMs),
                style = androidx.compose.material3.MaterialTheme.typography.headlineMedium,
                fontWeight = FontWeight.Bold,
                color = Color.White
            )
            Text(
                text = "${viewModel.distance} m",
                style = androidx.compose.material3.MaterialTheme.typography.bodySmall,
                color = Color(0xFFCCCCCC)
            )
            if (viewModel.isSessionRunning) {
                Text(
                    text = "Segment ${viewModel.segmentCount + 1}",
                    style = androidx.compose.material3.MaterialTheme.typography.labelMedium,
                    color = Color(0xFF81D4FA),
                    fontWeight = FontWeight.Bold
                )
            }
            viewModel.lastRecord?.let { record ->
                Spacer(Modifier.height(8.dp))
                RecordHeader(record, format = viewModel::format)
            }
        }

        // Zoom controls.
        Column(
            modifier = Modifier
                .align(Alignment.CenterEnd)
                .padding(8.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            FilledTonalButton(onClick = { viewModel.zoomIn() }) { Text("+") }
            FilledTonalButton(onClick = { viewModel.zoomOut() }) { Text("−") }
        }

        // Controls.
        Column(
            modifier = Modifier
                .align(Alignment.BottomCenter)
                .fillMaxWidth()
                .background(Color.Black.copy(alpha = 0.8f))
                .padding(12.dp),
            horizontalAlignment = Alignment.CenterHorizontally
        ) {
            RaceControls(viewModel)
        }
    }

    viewModel.error?.let { msg ->
        AlertDialog(
            onDismissRequest = { viewModel.clearError() },
            title = { Text("Error") },
            text = { Text(msg) },
            confirmButton = { TextButton(onClick = { viewModel.clearError() }) { Text("OK") } }
        )
    }
}

@Composable
private fun RaceControls(viewModel: RaceViewModel) {
    // Record mode: AUTO (finish on line crossing) vs MANUAL (button only).
    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.Center
    ) {
        RaceMode.entries.forEach { m ->
            FilterChip(
                selected = viewModel.mode == m,
                onClick = { viewModel.selectMode(m) },
                label = { Text(if (m == RaceMode.AUTO) "Auto" else "Manual") },
                modifier = Modifier.weight(1f)
            )
            Spacer(Modifier.width(3.dp))
        }
    }
    Spacer(Modifier.height(8.dp))

    // Distance presets + custom input.
    Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.Center) {
        listOf(60, 100, 200, 400).forEachIndexed { index, m ->
            DistanceButton(
                meters = m,
                selected = viewModel.distance == m,
                onClick = { viewModel.selectDistance(m) },
                modifier = Modifier.weight(1f)
            )
            if (index < 4) Spacer(Modifier.width(3.dp))
        }
    }
    Spacer(Modifier.height(6.dp))
    var distanceText by remember(viewModel.distance) { mutableStateOf(viewModel.distance.toString()) }
    OutlinedTextField(
        value = distanceText,
        onValueChange = { distanceText = it; viewModel.setCustomDistance(it) },
        label = { Text("Distance (m)") },
        singleLine = true,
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
                modifier = Modifier.weight(1f).height(48.dp)
            ) {
                Text("Next record")
            }
            Button(
                onClick = { viewModel.stopAll() },
                colors = ButtonDefaults.buttonColors(containerColor = Color(0xFFF44336)),
                modifier = Modifier.weight(1f).height(48.dp)
            ) {
                Text("Stop all")
            }
        }
    } else {
        Button(
            onClick = { viewModel.start() },
            colors = ButtonDefaults.buttonColors(containerColor = Color(0xFF4CAF50)),
            modifier = Modifier.fillMaxWidth()
        ) {
            Text("Start")
        }
    }
}

@Composable
private fun DistanceButton(
    meters: Int,
    selected: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    Button(
        onClick = onClick,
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
                text = "Record: ${record.distanceMeters} m",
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
