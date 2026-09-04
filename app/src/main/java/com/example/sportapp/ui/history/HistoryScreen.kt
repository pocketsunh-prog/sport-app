package com.example.sportapp.ui.history

import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectTransformGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Card
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.lifecycle.viewmodel.compose.viewModel
import com.example.sportapp.data.model.RaceRecord
import com.example.sportapp.data.model.RecordType
import com.example.sportapp.ui.history.HistoryViewModel.Filter
import com.example.sportapp.util.BitmapUtils
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

@Composable
fun HistoryScreen(viewModel: HistoryViewModel = viewModel()) {
    val context = LocalContext.current
    val records = viewModel.records.collectAsState().value
    val filtered = viewModel.filteredRecords()
    var recordToDelete by remember { mutableStateOf<RaceRecord?>(null) }
    var photoToView by remember { mutableStateOf<RaceRecord?>(null) }
    var confirmDeleteAll by remember { mutableStateOf(false) }

    // Directory picker for Excel export.
    val exportLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.OpenDocumentTree()
    ) { uri ->
        if (uri != null) viewModel.exportToExcel(context, uri)
    }

    Column(modifier = Modifier.fillMaxSize()) {
        // Filter bar.
        Row(
            modifier = Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 8.dp),
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            Filter.entries.forEach { f ->
                FilterChip(
                    selected = viewModel.filter == f,
                    onClick = { viewModel.selectFilter(f) },
                    label = { Text(f.name) }
                )
            }
            if (records.isNotEmpty()) {
                Spacer(Modifier.weight(1f))
                TextButton(onClick = { exportLauncher.launch(null) }) {
                    Text("Export Excel", color = MaterialTheme.colorScheme.primary)
                }
                TextButton(onClick = { confirmDeleteAll = true }) {
                    Text("Delete all", color = MaterialTheme.colorScheme.error)
                }
            }
        }

        when {
            records.isEmpty() -> {
                Box(
                    modifier = Modifier.fillMaxSize().padding(32.dp),
                    contentAlignment = Alignment.Center
                ) {
                    Text("No records yet. Finish a race to save your first history entry.")
                }
            }

            filtered.isEmpty() -> {
                Box(
                    modifier = Modifier.fillMaxSize().padding(32.dp),
                    contentAlignment = Alignment.Center
                ) {
                    Text("No ${viewModel.filter.name.lowercase()} records.")
                }
            }

            else -> LazyColumn(
                modifier = Modifier.fillMaxSize(),
                contentPadding = PaddingValues(12.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                items(filtered.asReversed(), key = { it.id }) { record ->
                    HistoryItem(
                        record = record,
                        viewModel = viewModel,
                        onDelete = { recordToDelete = record },
                        onPhotoClick = { photoToView = record }
                    )
                }
            }
        }
    }

    if (confirmDeleteAll) {
        AlertDialog(
            onDismissRequest = { confirmDeleteAll = false },
            title = { Text("Delete all history") },
            text = { Text("Delete all ${records.size} records and their photos? This cannot be undone.") },
            confirmButton = {
                TextButton(onClick = {
                    viewModel.deleteAll()
                    confirmDeleteAll = false
                }) { Text("Delete all") }
            },
            dismissButton = {
                TextButton(onClick = { confirmDeleteAll = false }) { Text("Cancel") }
            }
        )
    }

    recordToDelete?.let { record ->
        AlertDialog(
            onDismissRequest = { recordToDelete = null },
            title = { Text("Delete record") },
            text = { Text("Delete the ${record.distanceMeters} m record from ${formatDate(record.timestamp)}?") },
            confirmButton = {
                TextButton(onClick = {
                    viewModel.delete(record)
                    recordToDelete = null
                }) { Text("Delete") }
            },
            dismissButton = {
                TextButton(onClick = { recordToDelete = null }) { Text("Cancel") }
            }
        )
    }

    viewModel.error?.let { msg ->
        AlertDialog(
            onDismissRequest = { viewModel.clearError() },
            title = { Text("Error") },
            text = { Text(msg) },
            confirmButton = { TextButton(onClick = { viewModel.clearError() }) { Text("OK") } }
        )
    }

    viewModel.exportResult?.let { msg ->
        AlertDialog(
            onDismissRequest = { viewModel.clearExportResult() },
            title = { Text("Export") },
            text = { Text(msg) },
            confirmButton = { TextButton(onClick = { viewModel.clearExportResult() }) { Text("OK") } }
        )
    }

    photoToView?.let { record ->
        val bitmap = remember(record.photoPath) {
            record.photoPath?.let { BitmapUtils.decodeWithOrientation(it) }?.asImageBitmap()
        }
        if (bitmap != null) {
            PhotoZoomDialog(bitmap = bitmap, onDismiss = { photoToView = null })
        } else {
            photoToView = null
        }
    }
}

/** Full-screen photo viewer with pinch-zoom and pan. */
@Composable
private fun PhotoZoomDialog(bitmap: ImageBitmap, onDismiss: () -> Unit) {
    var scale by remember { mutableFloatStateOf(1f) }
    var offset by remember { mutableStateOf(Offset.Zero) }

    Dialog(onDismissRequest = onDismiss) {
        Box(
            modifier = Modifier
                .fillMaxSize()
                .background(Color.Black.copy(alpha = 0.95f))
                .pointerInput(Unit) {
                    detectTransformGestures { _, pan, zoom, _ ->
                        scale = (scale * zoom).coerceIn(1f, 6f)
                        offset = Offset(
                            x = (offset.x + pan.x).coerceIn(-1500f, 1500f),
                            y = (offset.y + pan.y).coerceIn(-1500f, 1500f)
                        )
                    }
                }
        ) {
            Image(
                bitmap = bitmap,
                contentDescription = "Zoomed finish photo",
                contentScale = ContentScale.Fit,
                modifier = Modifier
                    .fillMaxSize()
                    .graphicsLayer(
                        scaleX = scale,
                        scaleY = scale,
                        translationX = offset.x,
                        translationY = offset.y
                    )
            )
            IconButton(
                onClick = onDismiss,
                modifier = Modifier.align(Alignment.TopEnd).padding(8.dp)
            ) {
                Icon(
                    Icons.Default.Close,
                    contentDescription = "Close",
                    tint = Color.White
                )
            }
        }
    }
}

@Composable
private fun HistoryItem(
    record: RaceRecord,
    viewModel: HistoryViewModel,
    onDelete: () -> Unit,
    onPhotoClick: () -> Unit
) {
    val bitmap = remember(record.photoPath) {
        record.photoPath?.let { BitmapUtils.decodeWithOrientation(it) }
    }
    val dateText = remember(record.timestamp) { formatDate(record.timestamp) }
    val nearby = viewModel.isNearby(record)
    val nearbyDistance = viewModel.nearbyDistanceMeters(record)

    Card(modifier = Modifier.fillMaxWidth()) {
        Row(
            modifier = Modifier.padding(start = 12.dp, top = 12.dp, bottom = 12.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            if (bitmap != null) {
                Image(
                    bitmap = bitmap.asImageBitmap(),
                    contentDescription = "Finish photo",
                    contentScale = ContentScale.Crop,
                    modifier = Modifier
                        .size(64.dp)
                        .clip(RoundedCornerShape(8.dp))
                        .clickable(onClick = onPhotoClick)
                )
                Spacer(Modifier.width(12.dp))
            }
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = "${record.distanceMeters} m in ${formatMs(record.timeMs)}",
                    style = MaterialTheme.typography.bodyLarge,
                    fontWeight = FontWeight.Bold
                )
                Text(
                    text = dateText,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                Spacer(Modifier.height(4.dp))
                Text(
                    text = if (record.recordType == RecordType.AUTO) "Auto" else "Manual",
                    style = MaterialTheme.typography.labelMedium,
                    color = if (record.recordType == RecordType.AUTO) Color(0xFF1565C0) else Color(0xFF6A1B9A),
                    fontWeight = FontWeight.Bold
                )
                if (nearby) {
                    Spacer(Modifier.height(4.dp))
                    Text(
                        text = "Nearby (${nearbyDistance?.let { "${(it / 1000).toInt()}.${((it % 1000) / 100).toInt()} km" } ?: "?"})",
                        style = MaterialTheme.typography.labelMedium,
                        color = Color(0xFF2E7D32),
                        fontWeight = FontWeight.Bold
                    )
                }
            }
            IconButton(onClick = onDelete) {
                Icon(
                    Icons.Default.Delete,
                    contentDescription = "Delete record",
                    tint = MaterialTheme.colorScheme.error
                )
            }
        }
    }
}

private fun formatDate(timestamp: Long): String =
    SimpleDateFormat("yyyy-MM-dd HH:mm", Locale.getDefault()).format(Date(timestamp))

private fun formatMs(ms: Long): String {
    val total = ms.coerceAtLeast(0L)
    val minutes = total / 60_000L
    val seconds = (total % 60_000L) / 1_000L
    val millis = total % 1_000L
    return "%02d.%02d.%03d".format(minutes, seconds, millis)
}
