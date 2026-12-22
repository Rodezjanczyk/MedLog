package pl.medlog.ui

import android.Manifest
import android.os.Build
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.List
import androidx.compose.material.icons.filled.Home
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.NavigationRail
import androidx.compose.material3.NavigationRailItem
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.dp
import androidx.navigation.NavDestination.Companion.hierarchy
import androidx.navigation.NavGraph.Companion.findStartDestination
import androidx.navigation.NavHostController
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.currentBackStackEntryAsState
import androidx.navigation.compose.rememberNavController
import kotlinx.coroutines.flow.first
import pl.medlog.ui.add.AddPlacementScreen
import pl.medlog.ui.detail.PlacementDetailScreen
import pl.medlog.ui.edit.EditPlacementScreen
import pl.medlog.ui.history.HistoryScreen
import pl.medlog.ui.scan.ScanScreen
import pl.medlog.ui.settings.SettingsScreen
import pl.medlog.ui.setup.SetupScreen
import pl.medlog.ui.stats.StatsIcon
import pl.medlog.ui.stats.StatsScreen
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

private sealed class Dest(val route: String, val label: String, val icon: ImageVector) {
    data object Today : Dest("today", "Dziś", Icons.Filled.Home)
    data object History : Dest("history", "Historia", Icons.AutoMirrored.Filled.List)
    data object Stats : Dest("stats", "Statystyki", StatsIcon)
    data object Settings : Dest("settings", "Ustawienia", Icons.Filled.Settings)
}

private val bottomDests = listOf(Dest.Today, Dest.History, Dest.Stats, Dest.Settings)

/** Content never stretches wider than this on tablets / landscape (readable line length). */
private val MaxContentWidth = 720.dp

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun MedlogRoot() {
    val nav = rememberNavController()
    val backStack by nav.currentBackStackEntryAsState()
    val currentRoute = backStack?.destination?.route
    val container = rememberContainer()

    // First run (no setup and nothing logged yet) starts with "Mój sprzęt"; existing installs go straight to Today.
    var start by remember { mutableStateOf<String?>(null) }
    LaunchedEffect(Unit) {
        val s = container.settingsStore.settings.first()
        val fresh = !s.setupDone && container.repository.allPlacements.first().isEmpty()
        start = if (fresh) "setup?first=true" else Dest.Today.route
    }

    // Ask for notifications once per launch, when the user first reaches Today (not over the first-run setup).
    val notifPermission = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { }
    var notifAsked by androidx.compose.runtime.saveable.rememberSaveable { mutableStateOf(false) }
    val onToday = currentRoute == Dest.Today.route
    LaunchedEffect(onToday) {
        if (onToday && !notifAsked && Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            notifAsked = true
            notifPermission.launch(Manifest.permission.POST_NOTIFICATIONS)
        }
    }

    val title = when {
        currentRoute == Dest.Today.route -> "MedLog"
        currentRoute == Dest.History.route -> "Historia"
        currentRoute == Dest.Stats.route -> "Statystyki"
        currentRoute == Dest.Settings.route -> "Ustawienia"
        currentRoute?.startsWith("setup") == true -> "Mój sprzęt"
        currentRoute?.startsWith("add/") == true -> "Nowy wpis"
        currentRoute?.startsWith("detail/") == true -> "Szczegóły"
        currentRoute?.startsWith("edit/") == true -> "Popraw wpis"
        currentRoute == "scan" -> "Skanowanie etykiety"
        else -> "MedLog"
    }
    val showNav = currentRoute in bottomDests.map { it.route }
    val wide = LocalConfiguration.current.screenWidthDp >= 600

    Scaffold(
        modifier = Modifier.fillMaxSize(),
        topBar = { TopAppBar(title = { Text(title) }) },
        bottomBar = {
            if (showNav && !wide) {
                NavigationBar {
                    bottomDests.forEach { d ->
                        NavigationBarItem(
                            selected = backStack?.destination?.hierarchy?.any { it.route == d.route } == true,
                            onClick = { nav.goTo(d) },
                            icon = { Icon(d.icon, contentDescription = null) },
                            label = { NavLabel(d.label) },
                        )
                    }
                }
            }
        },
    ) { inner ->
        Row(Modifier.fillMaxSize().padding(inner)) {
            if (showNav && wide) {
                NavigationRail {
                    bottomDests.forEach { d ->
                        NavigationRailItem(
                            selected = backStack?.destination?.hierarchy?.any { it.route == d.route } == true,
                            onClick = { nav.goTo(d) },
                            icon = { Icon(d.icon, contentDescription = null) },
                            label = { NavLabel(d.label) },
                        )
                    }
                }
            }
            Box(Modifier.weight(1f).fillMaxSize(), contentAlignment = Alignment.TopCenter) {
                val startRoute = start ?: return@Box
                NavHost(
                    navController = nav,
                    startDestination = startRoute,
                    modifier = Modifier.widthIn(max = MaxContentWidth).fillMaxWidth(),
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
                    composable(Dest.Stats.route) { StatsScreen() }
                    composable(Dest.Settings.route) {
                        SettingsScreen(onOpenSetup = { nav.navigate("setup?first=false") })
                    }
                    composable("setup?first={first}") { entry ->
                        val first = entry.arguments?.getString("first") == "true"
                        SetupScreen(
                            firstRun = first,
                            onDone = {
                                if (first) {
                                    // New graph with Today as start: back stack and tab state start clean.
                                    start = Dest.Today.route
                                } else {
                                    nav.popBackStack()
                                }
                            },
                        )
                    }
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
                        PlacementDetailScreen(
                            placementId = entry.arguments?.getString("id").orEmpty(),
                            onEdit = { id -> nav.navigate("edit/$id") { launchSingleTop = true } },
                        )
                    }
                    composable("edit/{id}") { entry ->
                        EditPlacementScreen(
                            placementId = entry.arguments?.getString("id").orEmpty(),
                            onSaved = { nav.popBackStack() },
                        )
                    }
                }
            }
        }
    }
}

/** Four tabs do not fit at 200% font (words broke in half), so tab labels grow only up to 130%. */
@Composable
private fun NavLabel(text: String) {
    val density = LocalDensity.current
    CompositionLocalProvider(
        LocalDensity provides Density(density.density, density.fontScale.coerceAtMost(1.3f)),
    ) {
        Text(text, maxLines = 1, softWrap = false)
    }
}

private fun NavHostController.goTo(d: Dest) = navigate(d.route) {
    popUpTo(graph.findStartDestination().id) { saveState = true }
    launchSingleTop = true
    restoreState = true
}
