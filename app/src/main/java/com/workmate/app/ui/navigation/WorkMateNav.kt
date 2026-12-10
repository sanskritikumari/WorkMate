package com.workmate.app.ui.navigation

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.widthIn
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
import androidx.compose.material3.NavigationRail
import androidx.compose.material3.NavigationRailItem
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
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
import com.workmate.app.R
import com.workmate.app.core.model.User
import com.workmate.app.data.TeamRepository
import com.workmate.app.ui.attendance.AttendanceScreen
import com.workmate.app.ui.attendance.RegularizeScreen
import com.workmate.app.ui.calendar.CalendarScreen
import com.workmate.app.ui.components.LocalSnackbar
import com.workmate.app.ui.directory.DirectoryScreen
import com.workmate.app.ui.expenses.ExpensesScreen
import com.workmate.app.ui.expenses.NewExpenseScreen
import com.workmate.app.ui.home.HomeNavigation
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
    const val REGULARIZE = "attendance/regularize?date={date}"
    const val EXPENSES = "expenses"
    const val NEW_EXPENSE = "expenses/new"
    const val DIRECTORY = "directory"
    const val CALENDAR = "calendar"
    fun newsDetail(id: String) = "news/$id"
    fun regularize(date: java.time.LocalDate?) = "attendance/regularize?date=${date ?: ""}"
}

private data class Tab(val route: String, val label: Int, val icon: ImageVector, val selectedIcon: ImageVector)

@HiltViewModel
class ScaffoldViewModel @Inject constructor(team: TeamRepository) : ViewModel() {
    val approvals = team.pendingCount
}

/** Wide windows (tablets, unfolded foldables, landscape) get a side rail and centred content. */
@Composable
private fun isWide() = LocalConfiguration.current.screenWidthDp >= 600

@Composable
fun MainScaffold(user: User, destination: String?, onDestinationConsumed: () -> Unit, vm: ScaffoldViewModel = hiltViewModel()) {
    val nav = rememberNavController()
    val snackbar = remember { SnackbarHostState() }
    val approvals by vm.approvals.collectAsStateWithLifecycle()
    var startCheckIn by rememberSaveable { mutableStateOf(false) }
    val wide = isWide()
    val tabs = buildList {
        add(Tab(Routes.HOME, R.string.nav_home, Icons.Outlined.Home, Icons.Filled.Home))
        add(Tab(Routes.ATTENDANCE, R.string.nav_attendance, Icons.Outlined.Schedule, Icons.Filled.Schedule))
        add(Tab(Routes.LEAVE, R.string.nav_leave, Icons.Outlined.BeachAccess, Icons.Filled.BeachAccess))
        if (user.isManager) add(Tab(Routes.TEAM, R.string.nav_team, Icons.Outlined.Groups, Icons.Filled.Groups))
        add(Tab(Routes.PROFILE, R.string.nav_profile, Icons.Outlined.Person, Icons.Filled.Person))
    }
    val backStack by nav.currentBackStackEntryAsState()
    val current = backStack?.destination
    val showNav = tabs.any { t -> current?.hierarchy?.any { it.route == t.route } == true }

    LaunchedEffect(destination) {
        when (destination) {
            "leave" -> nav.switchTab(Routes.LEAVE)
            "home" -> nav.switchTab(Routes.HOME)
            "attendance" -> nav.switchTab(Routes.ATTENDANCE)
            "checkin" -> { nav.switchTab(Routes.HOME); startCheckIn = true }
            "expenses" -> { nav.switchTab(Routes.HOME); nav.navigate(Routes.EXPENSES) }
        }
        if (destination != null) onDestinationConsumed()
    }

    @Composable
    fun TabIcon(t: Tab, selected: Boolean) {
        if (t.route == Routes.TEAM && approvals > 0) BadgedBox(badge = { Badge { Text("$approvals") } }) {
            Icon(if (selected) t.selectedIcon else t.icon, null)
        } else Icon(if (selected) t.selectedIcon else t.icon, null)
    }

    CompositionLocalProvider(LocalSnackbar provides snackbar) {
        Scaffold(
            snackbarHost = { SnackbarHost(snackbar) },
            bottomBar = {
                if (showNav && !wide) NavigationBar {
                    tabs.forEach { t ->
                        val selected = current?.hierarchy?.any { it.route == t.route } == true
                        NavigationBarItem(selected = selected, onClick = { nav.switchTab(t.route) }, icon = { TabIcon(t, selected) },
                            label = { Text(stringResource(t.label)) }, modifier = Modifier.testTag("nav_${t.route}"))
                    }
                }
            }
        ) { padding ->
            Row(Modifier.fillMaxSize().padding(padding)) {
                if (showNav && wide) NavigationRail(Modifier.fillMaxHeight().testTag("nav_rail")) {
                    tabs.forEach { t ->
                        val selected = current?.hierarchy?.any { it.route == t.route } == true
                        NavigationRailItem(selected = selected, onClick = { nav.switchTab(t.route) }, icon = { TabIcon(t, selected) },
                            label = { Text(stringResource(t.label)) }, modifier = Modifier.testTag("nav_${t.route}"))
                    }
                }
                Box(Modifier.weight(1f).fillMaxHeight(), contentAlignment = Alignment.TopCenter) {
                    Box(Modifier.widthIn(max = 840.dp).fillMaxSize()) {
                        WorkMateNavHost(nav, startCheckIn, onCheckInStarted = { startCheckIn = false })
                    }
                }
            }
        }
    }
}

@Composable
private fun WorkMateNavHost(nav: NavHostController, startCheckIn: Boolean, onCheckInStarted: () -> Unit) {
    NavHost(nav, startDestination = Routes.HOME) {
        composable(Routes.HOME) {
            HomeScreen(
                nav = HomeNavigation(
                    openLeave = { nav.switchTab(Routes.LEAVE) },
                    applyLeave = { nav.navigate(Routes.APPLY_LEAVE) },
                    openTeam = { nav.switchTab(Routes.TEAM) },
                    openNews = { id -> nav.navigate(if (id == null) Routes.NEWS else Routes.newsDetail(id)) },
                    openExpenses = { nav.navigate(Routes.EXPENSES) },
                    openDirectory = { nav.navigate(Routes.DIRECTORY) },
                    openCalendar = { nav.navigate(Routes.CALENDAR) },
                    openAttendance = { nav.navigate(Routes.regularize(null)) }
                ),
                startCheckIn = startCheckIn,
                onCheckInStarted = onCheckInStarted
            )
        }
        composable(Routes.ATTENDANCE) { AttendanceScreen(onFix = { nav.navigate(Routes.regularize(it)) }) }
        composable(Routes.REGULARIZE, arguments = listOf(navArgument("date") { type = NavType.StringType; defaultValue = "" })) {
            RegularizeScreen(onDone = { nav.popBackStack() })
        }
        composable(Routes.LEAVE) { LeaveScreen(onApply = { nav.navigate(Routes.APPLY_LEAVE) }) }
        composable(Routes.APPLY_LEAVE) { ApplyLeaveScreen(onDone = { nav.popBackStack() }) }
        composable(Routes.TEAM) { TeamScreen() }
        composable(Routes.PROFILE) { ProfileScreen() }
        composable(Routes.EXPENSES) { ExpensesScreen(onBack = { nav.popBackStack() }, onNew = { nav.navigate(Routes.NEW_EXPENSE) }) }
        composable(Routes.NEW_EXPENSE) { NewExpenseScreen(onDone = { nav.popBackStack() }) }
        composable(Routes.DIRECTORY) { DirectoryScreen(onBack = { nav.popBackStack() }) }
        composable(Routes.CALENDAR) { CalendarScreen(onBack = { nav.popBackStack() }) }
        composable(Routes.NEWS) { NewsListScreen(onBack = { nav.popBackStack() }, onOpen = { nav.navigate(Routes.newsDetail(it)) }) }
        composable(Routes.NEWS_DETAIL, arguments = listOf(navArgument("id") { type = NavType.StringType })) { entry ->
            NewsDetailScreen(entry.arguments?.getString("id").orEmpty(), onBack = { nav.popBackStack() })
        }
    }
}

/** Standard bottom-navigation behaviour: one copy of each tab, state restored when you come back. */
private fun NavHostController.switchTab(route: String) = navigate(route) {
    popUpTo(graph.findStartDestination().id) { saveState = true }
    launchSingleTop = true
    restoreState = true
}
