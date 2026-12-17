package com.example.sportapp

import android.os.Bundle
import androidx.activity.compose.BackHandler
import androidx.activity.compose.setContent
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.padding
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Insights
import androidx.compose.material.icons.automirrored.filled.List
import androidx.compose.material.icons.automirrored.filled.Logout
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material.icons.filled.Home
import androidx.compose.material.icons.filled.Person
import androidx.compose.material.icons.filled.Timer
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.fragment.app.FragmentActivity
import com.example.sportapp.data.model.User
import com.example.sportapp.ui.auth.AuthScreen
import com.example.sportapp.ui.area.AreaMeasureScreen
import com.example.sportapp.ui.area.ArAreaMeasureScreen
import com.example.sportapp.ui.charts.ChartScreen
import com.example.sportapp.ui.dashboard.DashboardScreen
import com.example.sportapp.ui.history.HistoryScreen
import com.example.sportapp.ui.manual.ManualEntryScreen
import com.example.sportapp.ui.profile.ProfileScreen
import com.example.sportapp.ui.race.RaceScreen

class MainActivity : FragmentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        val container = (application as SportApp).container
        setContent {
            MaterialTheme {
                var restored by remember { mutableStateOf(false) }
                LaunchedEffect(Unit) {
                    // Restore persisted login so returning users skip the auth screen.
                    container.session.value = container.restoreSession()
                    restored = true
                }
                val session by container.session.collectAsState()
                if (!restored) {
                    // Brief blank frame while restoring the session (local DB query).
                    return@MaterialTheme
                }
                if (session == null) {
                    AuthScreen()
                } else {
                    MainScreen(user = session!!, container = container)
                }
            }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun MainScreen(user: User, container: AppContainer) {
    var tab by remember { mutableIntStateOf(0) }
    BackHandler(enabled = tab == 6 || tab == 7) { tab = 0 }

    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text("Sport App — ${user.username}") },
                actions = {
                    IconButton(onClick = {
                        container.session.value = null
                        container.sessionStore.loggedInUserId = null
                    }) {
                        Icon(Icons.AutoMirrored.Filled.Logout, contentDescription = "Logout")
                    }
                }
            )
        },
        bottomBar = {
            NavigationBar {
                NavigationBarItem(
                    selected = tab == 0,
                    onClick = { tab = 0 },
                    icon = { Icon(Icons.Default.Home, contentDescription = "Dashboard") },
                    label = { Text("Dashboard") }
                )
                NavigationBarItem(
                    selected = tab == 1,
                    onClick = { tab = 1 },
                    icon = { Icon(Icons.Default.Timer, contentDescription = "Race") },
                    label = { Text("Race") }
                )
                NavigationBarItem(
                    selected = tab == 2,
                    onClick = { tab = 2 },
                    icon = { Icon(Icons.Default.Edit, contentDescription = "Manual Entry") },
                    label = { Text("Manual") }
                )
                NavigationBarItem(
                    selected = tab == 3,
                    onClick = { tab = 3 },
                    icon = { Icon(Icons.Default.Insights, contentDescription = "Analysis") },
                    label = { Text("Analysis") }
                )
                NavigationBarItem(
                    selected = tab == 4,
                    onClick = { tab = 4 },
                    icon = { Icon(Icons.AutoMirrored.Filled.List, contentDescription = "History") },
                    label = { Text("History") }
                )
                NavigationBarItem(
                    selected = tab == 5,
                    onClick = { tab = 5 },
                    icon = { Icon(Icons.Default.Person, contentDescription = "Profile") },
                    label = { Text("Profile") }
                )
            }
        }
    ) { padding ->
        Box(modifier = Modifier.padding(padding)) {
            when (tab) {
                0 -> DashboardScreen(
                    user = user,
                    onRaceRecord = { tab = 1 },
                    onAnalysis = { tab = 3 },
                    onHistory = { tab = 4 },
                    onProfile = { tab = 5 },
                    onAreaMeasure = { tab = 6 },
                    onArAreaMeasure = { tab = 7 }
                )
                1 -> RaceScreen()
                2 -> ManualEntryScreen()
                3 -> ChartScreen()
                4 -> HistoryScreen()
                5 -> ProfileScreen()
                6 -> AreaMeasureScreen(onBack = { tab = 0 })
                else -> ArAreaMeasureScreen(onBack = { tab = 0 })
            }
        }
    }
}
