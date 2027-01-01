package com.tomer.ontheway

import android.view.HapticFeedbackConstants
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.IntentSenderRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.AnimatedContentTransitionScope
import androidx.compose.animation.EnterTransition
import androidx.compose.animation.ExitTransition
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.foundation.Image
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Archive
import androidx.compose.material.icons.filled.Inbox
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material3.Badge
import androidx.compose.material3.BadgedBox
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.NavigationBarItemDefaults
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.blur
import androidx.compose.ui.layout.layout
import androidx.compose.ui.platform.LocalResources
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.navigation.NavDestination.Companion.hierarchy
import androidx.navigation.NavGraph.Companion.findStartDestination
import androidx.navigation.NavHostController
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.currentBackStackEntryAsState
import androidx.navigation.compose.rememberNavController
import com.tomer.ontheway.core.data.datastore.ThemeMode
import com.tomer.ontheway.core.data.notification.NotificationDeepLink
import com.tomer.ontheway.core.ui.pkg.showToast
import com.tomer.ontheway.core.ui.theme.OnTheWayTheme
import com.tomer.ontheway.feature.archive.ArchiveRoute
import com.tomer.ontheway.feature.archive.ArchiveScreen
import com.tomer.ontheway.feature.details.DetailsScreen
import com.tomer.ontheway.feature.onboarding.OnboardingRoute
import com.tomer.ontheway.feature.onboarding.OnboardingScreen
import com.tomer.ontheway.feature.packages.PackagesRoute
import com.tomer.ontheway.feature.packages.PackagesScreen
import com.tomer.ontheway.feature.packages.R as PackagesR
import com.tomer.ontheway.feature.packages.ScanUiState
import com.tomer.ontheway.feature.settings.NotificationSettingsRoute
import com.tomer.ontheway.feature.settings.NotificationSettingsScreen
import com.tomer.ontheway.feature.settings.SettingsRoute
import com.tomer.ontheway.feature.settings.SettingsScreen
import com.tomer.ontheway.feature.settings.TrackingSettingsRoute
import com.tomer.ontheway.feature.settings.TrackingSettingsScreen
import com.tomer.ontheway.feature.suggestions.SuggestionsRoute
import com.tomer.ontheway.feature.suggestions.SuggestionsScreen

private data class BottomNavTab(
    /** The route *pattern*, for matching the current destination (NavDestination.route is always the template, e.g. with `{highlightId}`, never a resolved path). */
    val route: String,
    /** The actual path to navigate to on tap - differs from [route] when the pattern has arguments (SuggestionsRoute). */
    val navigateRoute: String,
    val labelRes: Int,
    /** Null for the Packages tab, which uses [iconRes] instead - the app's own multi-color icon
     * must never be tinted the way [Icon] tints an [androidx.compose.ui.graphics.vector.ImageVector]. */
    val icon: androidx.compose.ui.graphics.vector.ImageVector? = null,
    val iconRes: Int? = null,
)

private val bottomNavTabs = listOf(
    BottomNavTab(PackagesRoute.ROUTE, PackagesRoute.ROUTE, R.string.nav_packages, iconRes = R.drawable.ic_on_the_way_icon),
    BottomNavTab(SuggestionsRoute.ROUTE, SuggestionsRoute.createRoute(), R.string.nav_suggestions, icon = Icons.Filled.Inbox),
    BottomNavTab(ArchiveRoute.ROUTE, ArchiveRoute.ROUTE, R.string.nav_archive, icon = Icons.Filled.Archive),
    BottomNavTab(SettingsRoute.ROUTE, SettingsRoute.ROUTE, R.string.nav_settings, icon = Icons.Filled.Settings),
)

private val bottomNavRoutes = bottomNavTabs.map { it.route }.toSet()

private val settingsSubScreenRoutes = setOf(NotificationSettingsRoute.ROUTE, TrackingSettingsRoute.ROUTE)

private const val SETTINGS_FADE_MILLIS = 700
private const val DEFAULT_FADE_MILLIS = 700

/** True when both sides of this transition are bottom-nav tabs - a tab switch, not a push/pop onto a sub-screen. */
private fun AnimatedContentTransitionScope<androidx.navigation.NavBackStackEntry>.isTabToTabSwitch(): Boolean =
    initialState.destination.route in bottomNavRoutes && targetState.destination.route in bottomNavRoutes

/** Entering or leaving a Settings sub-screen gets a quick fade; anything else keeps the library's default length. */
private fun AnimatedContentTransitionScope<androidx.navigation.NavBackStackEntry>.fadeMillis(): Int =
    if (initialState.destination.route in settingsSubScreenRoutes || targetState.destination.route in settingsSubScreenRoutes) {
        SETTINGS_FADE_MILLIS
    } else {
        DEFAULT_FADE_MILLIS
    }

/**
 * The only way to open a bottom-nav tab, from the bar or from a notification.
 *
 * [restoreTab] brings a tab back as it was left. It must stay false for Packages: that tab sits at the
 * bottom of the back stack and is never popped, so popping down to it is enough. Navigation files the
 * screens popped above it under Packages' own id, so "restoring" Packages could bring back the very
 * screen the user is trying to leave. It is also false for a notification, which opens a specific item.
 */
private fun NavHostController.navigateToTab(route: String, restoreTab: Boolean) {
    navigate(route) {
        popUpTo(graph.findStartDestination().id) { saveState = true }
        launchSingleTop = true
        restoreState = restoreTab
    }
}

@Composable
fun OnTheWayApp(
    navController: NavHostController = rememberNavController(),
    pendingDeepLink: PendingDeepLink? = null,
    appViewModel: AppViewModel = hiltViewModel(),
) {
    val onboardingCompleted by appViewModel.onboardingCompleted.collectAsStateWithLifecycle()
    val resolvedOnboardingCompleted = onboardingCompleted
    val themeMode by appViewModel.themeMode.collectAsStateWithLifecycle()
    val darkTheme = when (themeMode) {
        ThemeMode.LIGHT -> false
        ThemeMode.DARK -> true
        ThemeMode.SYSTEM -> isSystemInDarkTheme()
    }

    OnTheWayTheme(darkTheme = darkTheme) {
        // Unresolved until the DataStore read returns - composing a NavHost with the wrong start
        // destination (even briefly) would make a returning user flash through the onboarding screen on
        // every cold start, which is exactly what this whole screen exists to avoid.
        if (resolvedOnboardingCompleted == null) {
            Scaffold { innerPadding ->
                Box(
                    modifier = Modifier.fillMaxSize().padding(innerPadding),
                    contentAlignment = Alignment.Center,
                ) {
                    CircularProgressIndicator()
                }
            }
        } else {
            OnTheWayAppContent(navController, pendingDeepLink, appViewModel, resolvedOnboardingCompleted)
        }
    }
}

/**
 * Gives a Settings sub-screen one shared back action for both its own arrow and Android's system back.
 * Without the [BackHandler], NavHost handles the system back gesture itself as predictive back, driving
 * the pop transition by finger position instead of playing the same timed fade the arrow gets.
 * Pops by [route] so a second back during the fade is a no-op rather than also popping Settings.
 */
@Composable
private fun SettingsSubScreen(
    navController: NavHostController,
    route: String,
    content: @Composable (onBack: () -> Unit) -> Unit,
) {
    val onBack: () -> Unit = { navController.popBackStack(route, inclusive = true) }
    BackHandler(onBack = onBack)
    content(onBack)
}

/**
 * Keeps [content] at the height it had while the app bars were showing, even once [barsVisible] turns
 * false. Opening a Settings sub-screen hides both bars at once, while Settings itself is still fading
 * out; letting it grow into the freed space would clamp a list scrolled near its end, and that clamped
 * position is what gets saved and restored on the way back.
 */
@Composable
private fun KeepHeightWhileBarsHidden(barsVisible: Boolean, content: @Composable () -> Unit) {
    var heightWithBars by rememberSaveable { mutableIntStateOf(0) }
    Box(
        modifier = Modifier.layout { measurable, constraints ->
            val placeable = if (!barsVisible && heightWithBars > 0) {
                measurable.measure(constraints.copy(minHeight = heightWithBars, maxHeight = heightWithBars))
            } else {
                measurable.measure(constraints).also { if (barsVisible) heightWithBars = it.height }
            }
            layout(placeable.width, placeable.height) { placeable.place(0, 0) }
        },
    ) {
        content()
    }
}

@Composable
private fun OnTheWayAppContent(
    navController: NavHostController,
    pendingDeepLink: PendingDeepLink?,
    appViewModel: AppViewModel,
    resolvedOnboardingCompleted: Boolean,
) {
    val backStackEntry by navController.currentBackStackEntryAsState()
    val currentRoute = backStackEntry?.destination
    val showBottomBar = bottomNavTabs.any { tab -> currentRoute?.hierarchy?.any { it.route == tab.route } == true }
    val view = LocalView.current

    // The Details sheet is an overlay (see DetailsOverlay below), not a nav destination, so opening
    // it from a deep link means navigating to the packages list underneath *and* setting this.
    var selectedPackageId by rememberSaveable { mutableStateOf<Long?>(null) }

    LaunchedEffect(pendingDeepLink) {
        when (val target = pendingDeepLink?.target) {
            is NotificationDeepLink.OpenPackage -> {
                navController.navigateToTab(PackagesRoute.ROUTE, restoreTab = false)
                selectedPackageId = target.packageId
            }
            is NotificationDeepLink.OpenSuggestion ->
                navController.navigateToTab(SuggestionsRoute.createRoute(target.suggestionId), restoreTab = false)
            is NotificationDeepLink.OpenSuggestionsScreen ->
                navController.navigateToTab(SuggestionsRoute.createRoute(), restoreTab = false)
            is NotificationDeepLink.OpenPackagesScreen ->
                navController.navigateToTab(PackagesRoute.ROUTE, restoreTab = false)
            null -> Unit
        }
    }

    val scanState by appViewModel.scanState.collectAsStateWithLifecycle()
    val lastSyncAtEpochMillis by appViewModel.lastSyncAtEpochMillis.collectAsStateWithLifecycle()
    val signInMessage by appViewModel.signInMessage.collectAsStateWithLifecycle()
    val reconsentIntent by appViewModel.reconsentIntent.collectAsStateWithLifecycle()
    val pendingSuggestionsCount by appViewModel.pendingSuggestionsCount.collectAsStateWithLifecycle()

    val reconsentLauncher = rememberLauncherForActivityResult(ActivityResultContracts.StartIntentSenderForResult()) { result ->
        appViewModel.onReconsentResult(result.data)
    }

    val scanSnackbarHostState = remember { SnackbarHostState() }
    val resources = LocalResources.current
    LaunchedEffect(scanState) {
        when (val state = scanState) {
            is ScanUiState.Succeeded -> if (appViewModel.shouldShowScanResultToast()) {
                appViewModel.consumeScanResult()
                scanSnackbarHostState.showToast(
                    message = state.emailsScanned?.let {
                        resources.getString(R.string.app_scan_result_summary, it, state.packagesCreated, state.packagesUpdated)
                    } ?: resources.getString(R.string.app_scan_result_summary_no_gmail, state.packagesCreated, state.packagesUpdated),
                    type = com.tomer.ontheway.core.ui.pkg.ToastType.SUCCESS,
                )
            }
            is ScanUiState.Failed -> if (appViewModel.shouldShowScanResultToast()) {
                appViewModel.consumeScanResult()
                scanSnackbarHostState.showToast(
                    message = state.message?.let { resources.getString(R.string.app_scan_failed_with_message, it) }
                        ?: resources.getString(R.string.app_scan_failed),
                    type = com.tomer.ontheway.core.ui.pkg.ToastType.ERROR,
                )
            }
            else -> Unit
        }
    }

    Scaffold(
        snackbarHost = { com.tomer.ontheway.core.ui.pkg.OnTheWayToastHost(scanSnackbarHostState) },
        topBar = {
            if (showBottomBar) {
                OnTheWayTopBar(
                    lastSyncAtEpochMillis = lastSyncAtEpochMillis,
                    scanState = scanState,
                    onScanClick = appViewModel::scanNow,
                )
            }
        },
        bottomBar = {
            if (showBottomBar) {
                NavigationBar(containerColor = MaterialTheme.colorScheme.surface) {
                    bottomNavTabs.forEach { tab ->
                        val selected = currentRoute?.hierarchy?.any { it.route == tab.route } == true
                        NavigationBarItem(
                            selected = selected,
                            onClick = {
                                view.performHapticFeedback(HapticFeedbackConstants.CLOCK_TICK)
                                navController.navigateToTab(tab.navigateRoute, restoreTab = tab.route != PackagesRoute.ROUTE)
                            },
                            icon = {
                                val tabIcon: @Composable () -> Unit = {
                                    if (tab.iconRes != null) {
                                        // The custom icon's own artwork sits well inside its 400x380
                                        // viewBox (unlike a Material glyph, which fills close to its
                                        // full canvas), so it needs a noticeably larger box than 24dp
                                        // to read as the same visual size as the other tabs' icons.
                                        Image(
                                            painter = painterResource(tab.iconRes),
                                            contentDescription = null,
                                            modifier = Modifier.size(32.dp),
                                        )
                                    } else {
                                        Icon(tab.icon!!, contentDescription = null)
                                    }
                                }
                                if (tab.route == SuggestionsRoute.ROUTE && pendingSuggestionsCount > 0) {
                                    BadgedBox(badge = { Badge { Text(pendingSuggestionsCount.toString()) } }) { tabIcon() }
                                } else {
                                    tabIcon()
                                }
                            },
                            label = { Text(stringResource(tab.labelRes)) },
                            colors = NavigationBarItemDefaults.colors(
                                selectedIconColor = MaterialTheme.colorScheme.primary,
                                selectedTextColor = MaterialTheme.colorScheme.primary,
                                indicatorColor = MaterialTheme.colorScheme.primaryContainer,
                            ),
                        )
                    }
                }
            }
        },
    ) { innerPadding ->
        Box(modifier = Modifier.fillMaxSize()) {
            Column(
                modifier = Modifier
                    .padding(innerPadding)
                    // No-op below API 31 (RenderEffect isn't available there) - the sheet's own
                    // scrim still dims the list behind it on those devices, just without the blur.
                    .blur(radius = if (selectedPackageId != null) 14.dp else 0.dp),
            ) {
            if (showBottomBar) {
                signInMessage?.let {
                    AppMessageBanner(message = it.arg?.let { arg -> stringResource(it.textRes, arg) } ?: stringResource(it.textRes))
                }
                reconsentIntent?.let { pendingIntent ->
                    AppFixItBanner(
                        message = stringResource(PackagesR.string.packages_gmail_reconsent_banner),
                        actionLabel = stringResource(PackagesR.string.packages_gmail_reconsent_fix),
                        onAction = { reconsentLauncher.launch(IntentSenderRequest.Builder(pendingIntent.intentSender).build()) },
                    )
                }
            }
            NavHost(
                navController = navController,
                startDestination = if (resolvedOnboardingCompleted) PackagesRoute.ROUTE else OnboardingRoute.ROUTE,
                // Bottom-nav tab switches are instant (no fade); Settings' sub-screens get a quick fade, and
                // onboarding finishing keeps the library's default crossfade.
                enterTransition = { if (isTabToTabSwitch()) EnterTransition.None else fadeIn(animationSpec = tween(fadeMillis())) },
                exitTransition = { if (isTabToTabSwitch()) ExitTransition.None else fadeOut(animationSpec = tween(fadeMillis())) },
                popEnterTransition = { if (isTabToTabSwitch()) EnterTransition.None else fadeIn(animationSpec = tween(fadeMillis())) },
                popExitTransition = { if (isTabToTabSwitch()) ExitTransition.None else fadeOut(animationSpec = tween(fadeMillis())) },
            ) {
                composable(OnboardingRoute.ROUTE) {
                    OnboardingScreen(
                        onFinished = {
                            navController.navigate(PackagesRoute.ROUTE) {
                                popUpTo(OnboardingRoute.ROUTE) { inclusive = true }
                            }
                        },
                    )
                }
                composable(PackagesRoute.ROUTE) {
                    PackagesScreen(
                        onPackageClick = { packageId -> selectedPackageId = packageId },
                        isRefreshing = scanState is ScanUiState.Running,
                        onRefresh = appViewModel::scanNow,
                    )
                }
                composable(route = SuggestionsRoute.ROUTE, arguments = SuggestionsRoute.arguments) {
                    SuggestionsScreen(
                        isRefreshing = scanState is ScanUiState.Running,
                        onRefresh = appViewModel::scanNow,
                    )
                }
                composable(ArchiveRoute.ROUTE) {
                    ArchiveScreen(onPackageClick = { packageId -> selectedPackageId = packageId })
                }
                composable(SettingsRoute.ROUTE) {
                    KeepHeightWhileBarsHidden(barsVisible = showBottomBar) {
                        SettingsScreen(
                            onNavigateToNotificationSettings = { navController.navigate(NotificationSettingsRoute.ROUTE) },
                            onNavigateToTrackingSettings = { navController.navigate(TrackingSettingsRoute.ROUTE) },
                        )
                    }
                }
                composable(NotificationSettingsRoute.ROUTE) {
                    SettingsSubScreen(navController, NotificationSettingsRoute.ROUTE) { onBack -> NotificationSettingsScreen(onBack = onBack) }
                }
                composable(TrackingSettingsRoute.ROUTE) {
                    SettingsSubScreen(navController, TrackingSettingsRoute.ROUTE) { onBack -> TrackingSettingsScreen(onBack = onBack) }
                }
            }
            }
            selectedPackageId?.let { id ->
                DetailsScreen(packageId = id, onBack = { selectedPackageId = null })
            }
        }
    }
}
