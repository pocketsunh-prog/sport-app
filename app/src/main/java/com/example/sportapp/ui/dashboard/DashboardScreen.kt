package com.example.sportapp.ui.dashboard

import androidx.compose.foundation.layout.Arrangement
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
import androidx.compose.material.icons.filled.Insights
import androidx.compose.material.icons.filled.CameraAlt
import androidx.compose.material.icons.filled.SquareFoot
import androidx.compose.material.icons.automirrored.filled.List
import androidx.compose.material.icons.filled.Person
import androidx.compose.material.icons.filled.Timer
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.lifecycle.viewmodel.compose.viewModel
import com.example.sportapp.data.model.User
import com.example.sportapp.ui.dashboard.DashboardViewModel.WeatherUiState
import com.example.sportapp.util.TimeFormat
@Composable
fun DashboardScreen(
    user: User,
    viewModel: DashboardViewModel = viewModel(),
    onRaceRecord: () -> Unit,
    onAnalysis: () -> Unit,
    onHistory: () -> Unit,
    onProfile: () -> Unit,
    onAreaMeasure: () -> Unit,
    onArAreaMeasure: () -> Unit
) {
    Column(
        modifier = Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(20.dp),
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        Text(
            text = "Welcome, ${user.username}",
            style = MaterialTheme.typography.headlineMedium,
            fontWeight = FontWeight.Bold,
            textAlign = TextAlign.Center
        )
        Spacer(Modifier.height(4.dp))
        Text(
            text = "Track your races, review history and manage your profile.",
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            textAlign = TextAlign.Center
        )
        Spacer(Modifier.height(20.dp))

        // Summary card.
        Card(modifier = Modifier.fillMaxWidth()) {
            Row(
                modifier = Modifier.fillMaxWidth().padding(16.dp),
                horizontalArrangement = Arrangement.SpaceEvenly
            ) {
                StatItem("Records", viewModel.recordCount.toString())
                StatItem("Total", "${viewModel.totalDistance} m")
                StatItem(
                    "Best",
                    viewModel.bestRecord?.let { "${it.distanceMeters} m / ${TimeFormat.format(it.timeMs)}" } ?: "—"
                )
            }
        }
        Spacer(Modifier.height(12.dp))

        // Hong Kong weather card (tap to refresh).
        WeatherCard(state = viewModel.weather, onRefresh = viewModel::refreshWeather)
        Spacer(Modifier.height(24.dp))

        // Primary action: go to race record.
        Button(
            onClick = onRaceRecord,
            modifier = Modifier.fillMaxWidth().height(64.dp),
            shape = RoundedCornerShape(16.dp)
        ) {
            Icon(Icons.Default.Timer, contentDescription = null)
            Spacer(Modifier.padding(6.dp))
            Text("Race Record", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
        }
        Spacer(Modifier.height(10.dp))

        // Camera AR area measurement: real-world scale from ARCore, results in mm/cm.
        OutlinedButton(
            onClick = onArAreaMeasure,
            modifier = Modifier.fillMaxWidth().height(52.dp),
            shape = RoundedCornerShape(16.dp)
        ) {
            Icon(Icons.Default.CameraAlt, contentDescription = null)
            Spacer(Modifier.width(8.dp))
            Text("Measure Area (camera · cm/mm)", style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.Bold)
        }
        Spacer(Modifier.height(8.dp))

        // GPS field area: walk a loop, no dimensions to type.
        OutlinedButton(
            onClick = onAreaMeasure,
            modifier = Modifier.fillMaxWidth().height(52.dp),
            shape = RoundedCornerShape(16.dp)
        ) {
            Icon(Icons.Default.SquareFoot, contentDescription = null)
            Spacer(Modifier.width(8.dp))
            Text("Measure Field Area (GPS loop)", style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.Bold)
        }
        Spacer(Modifier.height(16.dp))

        // Quick navigation.
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            QuickNavButton(icon = { Icon(Icons.Default.Insights, contentDescription = null) }, label = "Analysis", onClick = onAnalysis, modifier = Modifier.weight(1f))
            QuickNavButton(icon = { Icon(Icons.AutoMirrored.Filled.List, contentDescription = null) }, label = "History", onClick = onHistory, modifier = Modifier.weight(1f))
            QuickNavButton(icon = { Icon(Icons.Default.Person, contentDescription = null) }, label = "Profile", onClick = onProfile, modifier = Modifier.weight(1f))
        }
    }
}

@Composable
private fun StatItem(label: String, value: String) {
    Column(horizontalAlignment = Alignment.CenterHorizontally) {
        Text(
            text = value,
            style = MaterialTheme.typography.titleMedium,
            fontWeight = FontWeight.Bold,
            color = MaterialTheme.colorScheme.primary,
            textAlign = TextAlign.Center
        )
        Spacer(Modifier.height(2.dp))
        Text(
            text = label,
            style = MaterialTheme.typography.labelMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant
        )
    }
}

@Composable
private fun QuickNavButton(
    icon: @Composable () -> Unit,
    label: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    OutlinedButton(
        onClick = onClick,
        modifier = modifier.height(56.dp),
        shape = RoundedCornerShape(12.dp)
    ) {
        Column(horizontalAlignment = Alignment.CenterHorizontally) {
            icon()
            Spacer(Modifier.height(2.dp))
            Text(label, style = MaterialTheme.typography.labelMedium)
        }
    }
}

@Composable
private fun WeatherCard(state: WeatherUiState, onRefresh: () -> Unit) {
    Card(
        modifier = Modifier.fillMaxWidth().padding(vertical = 4.dp)
    ) {
        Row(
            modifier = Modifier.fillMaxWidth().padding(16.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            when (state) {
                WeatherUiState.Loading -> {
                    CircularProgressIndicator(modifier = Modifier.padding(end = 12.dp).height(24.dp))
                    Text("Loading Hong Kong weather…")
                }

                is WeatherUiState.Success -> {
                    Text(
                        text = if (state.weather.isRaining) "🌧" else "☀️",
                        style = MaterialTheme.typography.headlineMedium,
                        modifier = Modifier.padding(end = 12.dp)
                    )
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = "${state.weather.temperature}°C  ${if (state.weather.isRaining) "Raining" else "No rain"}",
                            style = MaterialTheme.typography.titleMedium,
                            fontWeight = FontWeight.Bold
                        )
                        Text(
                            text = "Humidity ${state.weather.humidity}% · Rainfall ${state.weather.rainfallMm} mm · ${state.weather.updateTime}",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }

                WeatherUiState.NotInHongKong -> {
                    Text(
                        text = "You are not in the Hong Kong area — weather unavailable.",
                        style = MaterialTheme.typography.bodyMedium,
                        modifier = Modifier.weight(1f)
                    )
                }

                WeatherUiState.NoLocation -> {
                    Text(
                        text = "Location unavailable — grant location permission to check Hong Kong weather.",
                        style = MaterialTheme.typography.bodyMedium,
                        modifier = Modifier.weight(1f)
                    )
                }

                is WeatherUiState.Error -> {
                    Text(
                        text = "Weather unavailable: ${state.message}",
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.error,
                        modifier = Modifier.weight(1f)
                    )
                }
            }
            TextButton(onClick = onRefresh) { Text("Refresh") }
        }
    }
}
