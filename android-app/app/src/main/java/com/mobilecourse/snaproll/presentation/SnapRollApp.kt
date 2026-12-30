package com.mobilecourse.snaproll.presentation

import androidx.compose.foundation.layout.padding
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.CameraAlt
import androidx.compose.material.icons.filled.Explore
import androidx.compose.material.icons.filled.Gamepad
import androidx.compose.material.icons.filled.Speed
import androidx.compose.material3.Icon
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.currentBackStackEntryAsState
import androidx.navigation.compose.rememberNavController
import com.mobilecourse.snaproll.di.AppContainer
import com.mobilecourse.snaproll.domain.model.WeatherModifier
import com.mobilecourse.snaproll.presentation.screens.benchmark.BenchmarkScreen
import com.mobilecourse.snaproll.presentation.screens.benchmark.BenchmarkViewModel
import com.mobilecourse.snaproll.presentation.screens.explore.ExploreScreen
import com.mobilecourse.snaproll.presentation.screens.explore.ExploreViewModel
import com.mobilecourse.snaproll.presentation.screens.play.PlayScreen
import com.mobilecourse.snaproll.presentation.screens.play.PlayViewModel
import com.mobilecourse.snaproll.presentation.screens.scan.ScanScreen
import com.mobilecourse.snaproll.presentation.screens.scan.ScanViewModel

private sealed class Dest(val route: String, val label: String, val icon: ImageVector) {
    data object Explore : Dest("explore", "Explore", Icons.Default.Explore)
    data object Scan : Dest("scan", "Scan", Icons.Default.CameraAlt)
    data object Play : Dest("play", "Play", Icons.Default.Gamepad)
    data object Lab : Dest("lab", "Lab", Icons.Default.Speed)
}

private val destinations = listOf(Dest.Explore, Dest.Scan, Dest.Play, Dest.Lab)

@Composable
fun SnapRollApp(container: AppContainer) {
    val navController = rememberNavController()
    val exploreVm = remember { ExploreViewModel(container) }
    val scanVm = remember { ScanViewModel(container) }
    val playVm = remember { PlayViewModel(container) }
    val benchmarkVm = remember { BenchmarkViewModel(container) }

    val backStack by navController.currentBackStackEntryAsState()
    val currentRoute = backStack?.destination?.route

    Scaffold(
        bottomBar = {
            NavigationBar {
                destinations.forEach { dest ->
                    NavigationBarItem(
                        selected = currentRoute == dest.route,
                        onClick = {
                            navController.navigate(dest.route) {
                                popUpTo(Dest.Explore.route) { saveState = true }
                                launchSingleTop = true
                                restoreState = true
                            }
                        },
                        icon = { Icon(dest.icon, contentDescription = dest.label) },
                        label = { Text(dest.label) }
                    )
                }
            }
        }
    ) { innerPadding ->
        NavHost(
            navController = navController,
            startDestination = Dest.Explore.route,
            modifier = Modifier.padding(innerPadding)
        ) {
            composable(Dest.Explore.route) {
                ExploreScreen(
                    viewModel = exploreVm,
                    onPlayMaze = { maze, weather ->
                        playVm.loadMaze(maze, weather)
                        navController.navigate(Dest.Play.route) {
                            popUpTo(Dest.Explore.route) { saveState = true }
                            launchSingleTop = true
                        }
                    }
                )
            }
            composable(Dest.Scan.route) {
                ScanScreen(
                    viewModel = scanVm,
                    onMazeSavedAndPlay = { maze ->
                        playVm.loadMaze(maze, WeatherModifier())
                        navController.navigate(Dest.Play.route) {
                            popUpTo(Dest.Explore.route) { saveState = true }
                            launchSingleTop = true
                        }
                    }
                )
            }
            composable(Dest.Play.route) {
                PlayScreen(viewModel = playVm)
            }
            composable(Dest.Lab.route) {
                BenchmarkScreen(viewModel = benchmarkVm)
            }
        }
    }
}
