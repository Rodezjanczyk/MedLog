package pl.medlog.ui

import android.Manifest
import android.os.Build
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.List
import androidx.compose.material.icons.filled.Home
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.navigation.NavDestination.Companion.hierarchy
import androidx.navigation.NavGraph.Companion.findStartDestination
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.currentBackStackEntryAsState
import androidx.navigation.compose.rememberNavController
import pl.medlog.ui.add.AddPlacementScreen
import pl.medlog.ui.detail.PlacementDetailScreen
import pl.medlog.ui.history.HistoryScreen
import pl.medlog.ui.scan.ScanScreen
import pl.medlog.ui.settings.SettingsScreen
import pl.medlog.ui.theme.MedlogTheme
import pl.medlog.ui.today.TodayScreen

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        setContent {
            MedlogTheme {
                MedlogRoot()
            }
        }
    }
}

private sealed class Dest(val route: String, val label: String) {
    data object Today : Dest("today", "Dziś")
    data object History : Dest("history", "Historia")
    data object Settings : Dest("settings", "Ustawienia")
}

private val bottomDests = listOf(Dest.Today, Dest.History, Dest.Settings)

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun MedlogRoot() {
    val nav = rememberNavController()
    val backStack by nav.currentBackStackEntryAsState()
    val currentRoute = backStack?.destination?.route

    val notifPermission = rememberLauncherForActivityResult(
        ActivityResultContracts.RequestPermission(),
    ) { }
    LaunchedEffect(Unit) {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            notifPermission.launch(Manifest.permission.POST_NOTIFICATIONS)
        }
    }

    val title = when {
        currentRoute == Dest.Today.route -> "MedLog"
        currentRoute == Dest.History.route -> "Historia"
        currentRoute == Dest.Settings.route -> "Ustawienia"
        currentRoute?.startsWith("add/") == true -> "Nowy wpis"
        currentRoute?.startsWith("detail/") == true -> "Szczegóły"
        currentRoute == "scan" -> "Skanowanie etykiety"
        else -> "MedLog"
    }
    val showBottomBar = currentRoute in bottomDests.map { it.route }

    Scaffold(
        modifier = Modifier.fillMaxSize(),
        topBar = { TopAppBar(title = { Text(title) }) },
        bottomBar = {
            if (showBottomBar) {
                NavigationBar {
                    val dest = backStack?.destination
                    bottomDests.forEach { d ->
                        NavigationBarItem(
                            selected = dest?.hierarchy?.any { it.route == d.route } == true,
                            onClick = {
                                nav.navigate(d.route) {
                                    popUpTo(nav.graph.findStartDestination().id) { saveState = true }
                                    launchSingleTop = true
                                    restoreState = true
                                }
                            },
                            icon = {
                                Icon(
                                    when (d) {
                                        Dest.Today -> Icons.Filled.Home
                                        Dest.History -> Icons.AutoMirrored.Filled.List
                                        Dest.Settings -> Icons.Filled.Settings
                                    },
                                    contentDescription = d.label,
                                )
                            },
                            label = { Text(d.label) },
                        )
                    }
                }
            }
        },
    ) { inner ->
        NavHost(
            navController = nav,
            startDestination = Dest.Today.route,
            modifier = Modifier.padding(inner),
        ) {
            composable(Dest.Today.route) {
                TodayScreen(
                    onAdd = { category -> nav.navigate("add/${category.name}") },
                    onOpenPlacement = { id -> nav.navigate("detail/$id") },
                )
            }
            composable(Dest.History.route) {
                HistoryScreen(onOpenPlacement = { id -> nav.navigate("detail/$id") })
            }
            composable(Dest.Settings.route) { SettingsScreen() }
            composable("add/{category}") { entry ->
                AddPlacementScreen(
                    categoryArg = entry.arguments?.getString("category").orEmpty(),
                    onSaved = { nav.popBackStack() },
                    onScan = { nav.navigate("scan") },
                )
            }
            composable("scan") {
                ScanScreen(
                    onClose = { nav.popBackStack() },
                    onAccepted = { nav.popBackStack() },
                )
            }
            composable("detail/{id}") { entry ->
                PlacementDetailScreen(placementId = entry.arguments?.getString("id").orEmpty())
            }
        }
    }
}
