package com.example.sportapp.ui.history

import android.app.Application
import android.content.Context
import android.net.Uri
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.documentfile.provider.DocumentFile
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.example.sportapp.SportApp
import com.example.sportapp.data.model.RaceRecord
import com.example.sportapp.data.model.RecordType
import com.example.sportapp.location.LocationHelper
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.launch
import org.apache.poi.ss.usermodel.CellType
import org.apache.poi.xssf.usermodel.XSSFWorkbook
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

class HistoryViewModel(app: Application) : AndroidViewModel(app) {

    enum class Filter { ALL, AUTO, MANUAL }

    private val container = (app as SportApp).container
    private val locationHelper = LocationHelper(app)

    val records = MutableStateFlow<List<RaceRecord>>(emptyList())

    var filter by mutableStateOf(Filter.ALL)
        private set

    /** Current device position used to flag nearby records; null when permission is missing or no fix yet. */
    var currentLocation by mutableStateOf<Pair<Double, Double>?>(null)
        private set

    init {
        // Follow the session so records follow the logged-in user when accounts are switched.
        viewModelScope.launch {
            container.session
                .flatMapLatest { user ->
                    if (user == null) flowOf(emptyList())
                    else container.raceRepository.observeByUser(user.id)
                }
                .collect { records.value = it }
        }
        currentLocation = locationHelper.lastKnownLocation()
    }

    fun selectFilter(value: Filter) {
        filter = value
    }

    fun filteredRecords(): List<RaceRecord> = when (filter) {
        Filter.ALL -> records.value
        Filter.AUTO -> records.value.filter { it.recordType == RecordType.AUTO }
        Filter.MANUAL -> records.value.filter { it.recordType == RecordType.MANUAL }
    }

    fun delete(record: RaceRecord) {
        viewModelScope.launch {
            runCatching { container.raceRepository.delete(record) }
                .onFailure { error = it.message }
        }
    }

    /** Deletes every record of the current user (including their photos). */
    fun deleteAll() {
        val userId = container.session.value?.id ?: return
        viewModelScope.launch {
            runCatching { container.raceRepository.deleteAll(userId) }
                .onFailure { error = it.message }
        }
    }

    /** Result of the last export attempt — surfaced to the UI for confirmation. */
    var exportResult by mutableStateOf<String?>(null)
        private set

    fun clearExportResult() {
        exportResult = null
    }

    /** Exports all of the current user's records to an .xlsx file in the chosen directory. */
    fun exportToExcel(context: Context, directoryUri: Uri) {
        val userId = container.session.value?.id ?: return
        viewModelScope.launch {
            runCatching {
                val records = container.raceRepository.getByUser(userId)
                if (records.isEmpty()) {
                    exportResult = "No records to export."
                    return@launch
                }

                val workbook = XSSFWorkbook()
                val sheet = workbook.createSheet("Race History")

                // Header row.
                val header = sheet.createRow(0)
                listOf("Distance (m)", "Time (ms)", "Time", "Date", "Type", "Latitude", "Longitude")
                    .forEachIndexed { index, title ->
                        header.createCell(index, CellType.STRING).setCellValue(title)
                    }

                // Data rows.
                val dateFormat = SimpleDateFormat("yyyy-MM-dd HH:mm", Locale.getDefault())
                records.forEachIndexed { index, record ->
                    val row = sheet.createRow(index + 1)
                    row.createCell(0, CellType.NUMERIC).setCellValue(record.distanceMeters.toDouble())
                    row.createCell(1, CellType.NUMERIC).setCellValue(record.timeMs.toDouble())
                    row.createCell(2, CellType.STRING).setCellValue(formatTime(record.timeMs))
                    row.createCell(3, CellType.STRING).setCellValue(dateFormat.format(Date(record.timestamp)))
                    row.createCell(4, CellType.STRING).setCellValue(record.recordType.name)
                    record.latitude?.let { row.createCell(5, CellType.NUMERIC).setCellValue(it) }
                        ?: row.createCell(5, CellType.STRING).setCellValue("")
                    record.longitude?.let { row.createCell(6, CellType.NUMERIC).setCellValue(it) }
                        ?: row.createCell(6, CellType.STRING).setCellValue("")
                }

                // Set fixed column widths (autoSizeColumn requires AWT font rendering, unavailable on Android).
                listOf(14, 12, 14, 18, 10, 12, 12).forEachIndexed { index, width ->
                    sheet.setColumnWidth(index, width * 256)
                }

                // Write to the user-selected directory via SAF.
                val dir = DocumentFile.fromTreeUri(context, directoryUri)
                    ?: throw IllegalStateException("Could not access the selected directory.")
                val file = dir.createFile("application/vnd.openxmlformats-officedocument.spreadsheetml.sheet",
                    "race_history_${System.currentTimeMillis()}.xlsx")
                    ?: throw IllegalStateException("Could not create file in the selected directory.")
                context.contentResolver.openOutputStream(file.uri)?.use { outputStream ->
                    workbook.write(outputStream)
                } ?: throw IllegalStateException("Could not open file for writing.")

                exportResult = "Exported ${records.size} records to:\n${file.name}"
                workbook.close()
            }.onFailure {
                error = "Export failed: ${it.message}"
            }
        }
    }

    var error by mutableStateOf<String?>(null)
        private set

    fun clearError() {
        error = null
    }

    fun isNearby(record: RaceRecord): Boolean {
        val lat = record.latitude ?: return false
        val lon = record.longitude ?: return false
        val current = currentLocation ?: return false
        return distanceMeters(lat, lon, current.first, current.second) <= NEARBY_RADIUS_METERS
    }

    fun nearbyDistanceMeters(record: RaceRecord): Double? {
        val lat = record.latitude ?: return null
        val lon = record.longitude ?: return null
        val current = currentLocation ?: return null
        return distanceMeters(lat, lon, current.first, current.second)
    }

    private fun formatTime(ms: Long): String {
        val total = ms.coerceAtLeast(0L)
        val minutes = total / 60_000L
        val seconds = (total % 60_000L) / 1_000L
        val millis = total % 1_000L
        return "%02d:%02d.%03d".format(minutes, seconds, millis)
    }

    companion object {
        const val NEARBY_RADIUS_METERS = 2000.0

        /** Haversine distance in meters between two coordinates. */
        fun distanceMeters(lat1: Double, lon1: Double, lat2: Double, lon2: Double): Double {
            val r = 6371000.0
            val dLat = Math.toRadians(lat2 - lat1)
            val dLon = Math.toRadians(lon2 - lon1)
            val a = Math.sin(dLat / 2) * Math.sin(dLat / 2) +
                Math.cos(Math.toRadians(lat1)) * Math.cos(Math.toRadians(lat2)) *
                Math.sin(dLon / 2) * Math.sin(dLon / 2)
            return 2 * r * Math.asin(Math.sqrt(a))
        }
    }
}
