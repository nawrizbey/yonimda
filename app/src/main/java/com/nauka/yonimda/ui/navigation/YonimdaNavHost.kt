package com.nauka.yonimda.ui.navigation

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Bookmark
import androidx.compose.material.icons.filled.Home
import androidx.compose.material.icons.filled.Map
import androidx.compose.material.icons.filled.Person
import androidx.compose.material.icons.outlined.BookmarkBorder
import androidx.compose.material.icons.outlined.Home
import androidx.compose.material.icons.outlined.Map
import androidx.compose.material.icons.outlined.Person
import androidx.compose.material3.Scaffold
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.navigation.NavDestination.Companion.hasRoute
import androidx.navigation.NavGraph.Companion.findStartDestination
import androidx.navigation.NavHostController
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.currentBackStackEntryAsState
import androidx.navigation.compose.rememberNavController
import androidx.navigation.toRoute
import com.nauka.yonimda.LocalAppContainer
import com.nauka.yonimda.R
import com.nauka.yonimda.feature.auth.LoginScreen
import com.nauka.yonimda.feature.business.AddVenueScreen
import com.nauka.yonimda.feature.business.BusinessScreen
import com.nauka.yonimda.feature.business.ScanScreen
import com.nauka.yonimda.feature.category.CategoryScreen
import com.nauka.yonimda.feature.help.HelpScreen
import com.nauka.yonimda.feature.home.HomeScreen
import com.nauka.yonimda.feature.map.MapScreen
import com.nauka.yonimda.feature.map.RouteScreen
import com.nauka.yonimda.feature.onboarding.OnboardingScreen
import com.nauka.yonimda.feature.profile.ProfileScreen
import com.nauka.yonimda.feature.saved.SavedScreen
import com.nauka.yonimda.feature.search.BudgetScreen
import com.nauka.yonimda.feature.search.SearchScreen
import com.nauka.yonimda.feature.student.StudentScreen
import com.nauka.yonimda.feature.venue.VenueScreen
import com.nauka.yonimda.ui.components.BottomItem
import com.nauka.yonimda.ui.components.YonimdaBottomBar

private val tabs = listOf(Route.Home, Route.MapTab, Route.Saved, Route.Profile)

@Composable
fun YonimdaNavHost(nav: NavHostController = rememberNavController()) {
    val container = LocalAppContainer.current
    val onboardingDone by container.session.onboardingDone.collectAsState(initial = null)
    // Read the start screen once: changing NavHost's startDestination later would rebuild the graph.
    var startDone by remember { mutableStateOf<Boolean?>(null) }
    if (startDone == null && onboardingDone != null) startDone = onboardingDone
    val done = startDone ?: return  // wait for DataStore (a few ms) to avoid flashing onboarding

    val backStack by nav.currentBackStackEntryAsState()
    val dest = backStack?.destination
    val tabIndex = tabs.indexOfFirst { t -> dest?.hasRoute(t::class) == true }

    val items = listOf(
        BottomItem(stringResource(R.string.nav_home), Icons.Outlined.Home, Icons.Filled.Home),
        BottomItem(stringResource(R.string.nav_map), Icons.Outlined.Map, Icons.Filled.Map),
        BottomItem(stringResource(R.string.nav_saved), Icons.Outlined.BookmarkBorder, Icons.Filled.Bookmark),
        BottomItem(stringResource(R.string.nav_profile), Icons.Outlined.Person, Icons.Filled.Person),
    )

    Scaffold(
        contentWindowInsets = WindowInsets(0, 0, 0, 0),
        bottomBar = {
            if (tabIndex >= 0) {
                YonimdaBottomBar(items = items, selected = tabIndex, onSelect = { i -> nav.switchTab(tabs[i]) })
            }
        },
    ) { padding ->
        Box(Modifier.fillMaxSize().padding(bottom = padding.calculateBottomPadding())) {
            NavHost(navController = nav, startDestination = if (done) Route.Home else Route.Onboarding) {
                composable<Route.Onboarding> {
                    OnboardingScreen(
                        onDone = { nav.navigate(Route.Home) { popUpTo(Route.Onboarding) { inclusive = true } } },
                        onLogin = { nav.navigate(Route.Login) },
                    )
                }
                composable<Route.Login> {
                    LoginScreen(
                        onBack = { nav.popBackStack() },
                        onLoggedIn = {
                            if (!nav.popBackStack()) nav.navigate(Route.Home)
                            else if (nav.currentDestination?.hasRoute(Route.Onboarding::class) == true) {
                                nav.navigate(Route.Home) { popUpTo(Route.Onboarding) { inclusive = true } }
                            }
                        },
                    )
                }

                composable<Route.Home> {
                    HomeScreen(
                        onSearch = { nav.navigate(Route.Search) },
                        onCategory = { slug -> nav.navigate(Route.Category(slug)) },
                        onVenue = { id -> nav.navigate(Route.Venue(id)) },
                        onMap = { nav.switchTab(Route.MapTab) },
                        onAfisha = { venueId -> nav.navigate(Route.Venue(venueId, tab = "sessions")) },
                    )
                }
                composable<Route.MapTab> {
                    MapScreen(
                        onVenue = { id -> nav.navigate(Route.Venue(id)) },
                        onSearch = { nav.navigate(Route.Search) },
                        onRoute = { id -> nav.navigate(Route.Directions(id)) },
                    )
                }
                composable<Route.Saved> {
                    SavedScreen(onVenue = { id -> nav.navigate(Route.Venue(id)) }, onLogin = { nav.navigate(Route.Login) })
                }
                composable<Route.Profile> {
                    ProfileScreen(
                        onLogin = { nav.navigate(Route.Login) },
                        onStudent = { nav.navigate(Route.Student) },
                        onAddVenue = { nav.navigate(Route.AddVenue) },
                        onBusiness = { nav.navigate(Route.Business) },
                        onSaved = { nav.switchTab(Route.Saved) },
                        onHelp = { nav.navigate(Route.Help) },
                    )
                }

                composable<Route.Category> { entry ->
                    val r = entry.toRoute<Route.Category>()
                    CategoryScreen(
                        slug = r.slug,
                        onBack = { nav.popBackStack() },
                        onVenue = { id -> nav.navigate(Route.Venue(id)) },
                        onMap = { nav.switchTab(Route.MapTab) },
                    )
                }
                composable<Route.Search> {
                    SearchScreen(
                        onBack = { nav.popBackStack() },
                        onVenue = { id -> nav.navigate(Route.Venue(id)) },
                        onCategory = { slug -> nav.navigate(Route.Category(slug)) },
                        onBudget = { q -> nav.navigate(Route.Budget(q)) },
                    )
                }
                composable<Route.Budget> { entry ->
                    BudgetScreen(
                        query = entry.toRoute<Route.Budget>().query,
                        onBack = { nav.popBackStack() },
                        onVenue = { id -> nav.navigate(Route.Venue(id)) },
                    )
                }
                composable<Route.Venue> { entry ->
                    val r = entry.toRoute<Route.Venue>()
                    VenueScreen(
                        venueId = r.id,
                        initialTab = r.tab,
                        onBack = { nav.popBackStack() },
                        onRoute = { id -> nav.navigate(Route.Directions(id)) },
                        onLogin = { nav.navigate(Route.Login) },
                    )
                }
                composable<Route.Directions> { entry ->
                    RouteScreen(venueId = entry.toRoute<Route.Directions>().venueId, onBack = { nav.popBackStack() })
                }
                composable<Route.Student> {
                    StudentScreen(
                        onBack = { nav.popBackStack() },
                        onLogin = { nav.navigate(Route.Login) },
                        onVenue = { id -> nav.navigate(Route.Venue(id)) },
                    )
                }
                composable<Route.AddVenue> {
                    AddVenueScreen(onBack = { nav.popBackStack() }, onLogin = { nav.navigate(Route.Login) })
                }
                composable<Route.Business> {
                    BusinessScreen(
                        onBack = { nav.popBackStack() },
                        onScan = { nav.navigate(Route.Scan) },
                        onLogin = { nav.navigate(Route.Login) },
                    )
                }
                composable<Route.Scan> { ScanScreen(onBack = { nav.popBackStack() }) }
                composable<Route.Help> { HelpScreen(onBack = { nav.popBackStack() }) }
            }
        }
    }
}

/** Bottom-tab navigation: single copy of each tab, state saved/restored. */
fun NavHostController.switchTab(tab: Route) {
    navigate(tab) {
        popUpTo(graph.findStartDestination().id) { saveState = true }
        launchSingleTop = true
        restoreState = true
    }
}
