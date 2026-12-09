package com.workmate.app.ui.navigation

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.BeachAccess
import androidx.compose.material.icons.filled.Groups
import androidx.compose.material.icons.filled.Home
import androidx.compose.material.icons.filled.Person
import androidx.compose.material.icons.filled.Schedule
import androidx.compose.material.icons.outlined.BeachAccess
import androidx.compose.material.icons.outlined.Groups
import androidx.compose.material.icons.outlined.Home
import androidx.compose.material.icons.outlined.Person
import androidx.compose.material.icons.outlined.Schedule
import androidx.compose.material3.Badge
import androidx.compose.material3.BadgedBox
import androidx.compose.material3.Icon
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.testTag
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.ViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.navigation.NavDestination.Companion.hierarchy
import androidx.navigation.NavGraph.Companion.findStartDestination
import androidx.navigation.NavHostController
import androidx.navigation.NavType
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.currentBackStackEntryAsState
import androidx.navigation.compose.rememberNavController
import androidx.navigation.navArgument
import com.workmate.app.core.model.User
import com.workmate.app.data.TeamRepository
import com.workmate.app.ui.attendance.AttendanceScreen
import com.workmate.app.ui.components.LocalSnackbar
import com.workmate.app.ui.home.HomeScreen
import com.workmate.app.ui.leave.ApplyLeaveScreen
import com.workmate.app.ui.leave.LeaveScreen
import com.workmate.app.ui.manager.TeamScreen
import com.workmate.app.ui.news.NewsDetailScreen
import com.workmate.app.ui.news.NewsListScreen
import com.workmate.app.ui.profile.ProfileScreen
import dagger.hilt.android.lifecycle.HiltViewModel
import javax.inject.Inject

object Routes {
    const val HOME = "home"
    const val ATTENDANCE = "attendance"
    const val LEAVE = "leave"
    const val APPLY_LEAVE = "leave/apply"
    const val TEAM = "team"
    const val PROFILE = "profile"
    const val NEWS = "news"
    const val NEWS_DETAIL = "news/{id}"
    fun newsDetail(id: String) = "news/$id"
}

private data class Tab(val route: String, val label: String, val icon: ImageVector, val selectedIcon: ImageVector)

@HiltViewModel
class ScaffoldViewModel @Inject constructor(team: TeamRepository) : ViewModel() {
    val approvals = team.pendingCount
}

@Composable
fun MainScaffold(user: User, destination: String?, onDestinationConsumed: () -> Unit, vm: ScaffoldViewModel = hiltViewModel()) {
    val nav = rememberNavController()
    val snackbar = remember { SnackbarHostState() }
    val approvals by vm.approvals.collectAsStateWithLifecycle()
    val tabs = buildList {
        add(Tab(Routes.HOME, "Home", Icons.Outlined.Home, Icons.Filled.Home))
        add(Tab(Routes.ATTENDANCE, "Attendance", Icons.Outlined.Schedule, Icons.Filled.Schedule))
        add(Tab(Routes.LEAVE, "Leave", Icons.Outlined.BeachAccess, Icons.Filled.BeachAccess))
        if (user.isManager) add(Tab(Routes.TEAM, "Team", Icons.Outlined.Groups, Icons.Filled.Groups))
        add(Tab(Routes.PROFILE, "Profile", Icons.Outlined.Person, Icons.Filled.Person))
    }
    val backStack by nav.currentBackStackEntryAsState()
    val current = backStack?.destination
    val showBar = tabs.any { t -> current?.hierarchy?.any { it.route == t.route } == true }

    LaunchedEffect(destination) {
        when (destination) {
            "leave" -> nav.switchTab(Routes.LEAVE)
            "home" -> nav.switchTab(Routes.HOME)
        }
        if (destination != null) onDestinationConsumed()
    }

    CompositionLocalProvider(LocalSnackbar provides snackbar) {
        Scaffold(
            snackbarHost = { SnackbarHost(snackbar) },
            bottomBar = {
                if (showBar) NavigationBar {
                    tabs.forEach { t ->
                        val selected = current?.hierarchy?.any { it.route == t.route } == true
                        NavigationBarItem(
                            selected = selected,
                            onClick = { nav.switchTab(t.route) },
                            icon = {
                                if (t.route == Routes.TEAM && approvals > 0) BadgedBox(badge = { Badge { Text("$approvals") } }) {
                                    Icon(if (selected) t.selectedIcon else t.icon, null)
                                } else Icon(if (selected) t.selectedIcon else t.icon, null)
                            },
                            label = { Text(t.label) },
                            modifier = Modifier.testTag("nav_${t.route}")
                        )
                    }
                }
            }
        ) { padding ->
            Box(Modifier.fillMaxSize().padding(padding)) {
                NavHost(nav, startDestination = Routes.HOME) {
                    composable(Routes.HOME) {
                        HomeScreen(
                            onOpenLeave = { nav.switchTab(Routes.LEAVE) },
                            onApplyLeave = { nav.navigate(Routes.APPLY_LEAVE) },
                            onOpenTeam = { nav.switchTab(Routes.TEAM) },
                            onOpenNews = { id -> nav.navigate(if (id == null) Routes.NEWS else Routes.newsDetail(id)) }
                        )
                    }
                    composable(Routes.ATTENDANCE) { AttendanceScreen() }
                    composable(Routes.LEAVE) { LeaveScreen(onApply = { nav.navigate(Routes.APPLY_LEAVE) }) }
                    composable(Routes.APPLY_LEAVE) { ApplyLeaveScreen(onDone = { nav.popBackStack() }) }
                    composable(Routes.TEAM) { TeamScreen() }
                    composable(Routes.PROFILE) { ProfileScreen() }
                    composable(Routes.NEWS) { NewsListScreen(onBack = { nav.popBackStack() }, onOpen = { nav.navigate(Routes.newsDetail(it)) }) }
                    composable(Routes.NEWS_DETAIL, arguments = listOf(navArgument("id") { type = NavType.StringType })) { entry ->
                        NewsDetailScreen(entry.arguments?.getString("id").orEmpty(), onBack = { nav.popBackStack() })
                    }
                }
            }
        }
    }
}

/** Standard bottom-navigation behaviour: one copy of each tab, state restored when you come back. */
private fun NavHostController.switchTab(route: String) = navigate(route) {
    popUpTo(graph.findStartDestination().id) { saveState = true }
    launchSingleTop = true
    restoreState = true
}
