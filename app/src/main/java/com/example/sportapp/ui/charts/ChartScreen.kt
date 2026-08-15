package com.example.sportapp.ui.charts

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.lifecycle.viewmodel.compose.viewModel
import com.github.mikephil.charting.charts.LineChart
import com.github.mikephil.charting.components.XAxis
import com.github.mikephil.charting.data.Entry
import com.github.mikephil.charting.data.LineData
import com.github.mikephil.charting.data.LineDataSet

@Composable
fun ChartScreen(viewModel: ChartViewModel = viewModel()) {
    val context = LocalContext.current
    val records by viewModel.records.collectAsState()
    val chart = remember { LineChart(context) }

    androidx.compose.runtime.LaunchedEffect(records) {
        if (records.isEmpty()) {
            chart.clear()
            chart.invalidate()
            return@LaunchedEffect
        }
        val entries = records.mapIndexed { index, r ->
            Entry(index.toFloat(), r.timeMs / 1000f)
        }
        val dataSet = LineDataSet(entries, "Time (s)").apply {
            setDrawValues(true)
            valueTextSize = 10f
            circleRadius = 4f
        }
        chart.description.isEnabled = false
        chart.xAxis.position = XAxis.XAxisPosition.BOTTOM
        chart.xAxis.setDrawGridLines(false)
        chart.axisRight.isEnabled = false
        chart.data = LineData(dataSet)
        chart.invalidate()
    }

    if (records.isEmpty()) {
        Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
            Text("No races yet — run one to see the chart")
        }
    } else {
        AndroidView(
            factory = { chart },
            modifier = Modifier
                .fillMaxSize()
                .padding(16.dp)
        )
    }
}
