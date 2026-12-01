package com.chowdash.rider.navigation

import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ListAlt
import androidx.compose.material.icons.automirrored.outlined.ListAlt
import androidx.compose.material.icons.filled.AccountBalanceWallet
import androidx.compose.material.icons.filled.DeliveryDining
import androidx.compose.material.icons.filled.Person
import androidx.compose.material.icons.outlined.AccountBalanceWallet
import androidx.compose.material.icons.outlined.DeliveryDining
import androidx.compose.material.icons.outlined.Person
import androidx.compose.material3.Icon
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.NavigationBarItemDefaults
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.Saver
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import androidx.navigation.NavDestination
import androidx.navigation.NavDestination.Companion.hasRoute
import androidx.navigation.NavDestination.Companion.hierarchy
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.currentBackStackEntryAsState
import androidx.navigation.compose.rememberNavController
import androidx.navigation.toRoute
import com.chowdash.core.designsystem.theme.ChowDashColors
import com.chowdash.core.model.RiderProfile
import com.chowdash.core.model.UserProfile
import com.chowdash.core.supabase.AuthSessionState
import com.chowdash.core.supabase.SupabaseConfig
import com.chowdash.rider.di.RiderAppContainer
import com.chowdash.rider.feature.auth.RiderAuthScreen
import com.chowdash.rider.feature.auth.RiderAuthViewModel
import com.chowdash.rider.feature.delivery.ActiveDeliveryScreen
import com.chowdash.rider.feature.delivery.ActiveDeliveryViewModel
import com.chowdash.rider.feature.delivery.RiderOrderChatScreen
import com.chowdash.rider.feature.delivery.RiderOrderChatViewModel
import com.chowdash.rider.feature.earnings.RiderEarningsScreen
import com.chowdash.rider.feature.earnings.RiderEarningsViewModel
import com.chowdash.rider.feature.jobs.RiderJobsScreen
import com.chowdash.rider.feature.jobs.RiderJobsViewModel
import com.chowdash.rider.feature.onboarding.RiderApplicationScreen
import com.chowdash.rider.feature.onboarding.RiderApplicationViewModel
import com.chowdash.rider.feature.onboarding.RiderGateScreen
import com.chowdash.rider.feature.onboarding.RiderGateViewModel
import com.chowdash.rider.feature.profile.RiderProfileScreen
import com.chowdash.rider.feature.profile.RiderProfileViewModel

private val RiderProfileSaver = Saver<RiderProfile?, String>(
    save = { profile ->
        profile?.let {
            SupabaseConfig.ChowDashJson.encodeToString(RiderProfile.serializer(), it)
        }
    },
    restore = { encoded ->
        runCatching {
            SupabaseConfig.ChowDashJson.decodeFromString(RiderProfile.serializer(), encoded)
        }.getOrNull()
    },
)

private val UserProfileSaver = Saver<UserProfile?, String>(
    save = { profile ->
        profile?.let {
            SupabaseConfig.ChowDashJson.encodeToString(UserProfile.serializer(), it)
        }
    },
    restore = { encoded ->
        runCatching {
            SupabaseConfig.ChowDashJson.decodeFromString(UserProfile.serializer(), encoded)
        }.getOrNull()
    },
)

private data class RiderConsoleTab(
    val label: String,
    val selectedIcon: ImageVector,
    val unselectedIcon: ImageVector,
    val route: Any,
    val matches: (NavDestination) -> Boolean,
)

private val riderConsoleTabs = listOf(
    RiderConsoleTab(
        label = "Jobs",
        selectedIcon = Icons.AutoMirrored.Filled.ListAlt,
        unselectedIcon = Icons.AutoMirrored.Outlined.ListAlt,
        route = Jobs,
        matches = { it.hasRoute<Jobs>() },
    ),
    RiderConsoleTab(
        label = "Active",
        selectedIcon = Icons.Filled.DeliveryDining,
        unselectedIcon = Icons.Outlined.DeliveryDining,
        route = ActiveDelivery,
        matches = { it.hasRoute<ActiveDelivery>() },
    ),
    RiderConsoleTab(
        label = "Earnings",
        selectedIcon = Icons.Filled.AccountBalanceWallet,
        unselectedIcon = Icons.Outlined.AccountBalanceWallet,
        route = Earnings,
        matches = { it.hasRoute<Earnings>() },
    ),
    RiderConsoleTab(
        label = "Profile",
        selectedIcon = Icons.Filled.Person,
        unselectedIcon = Icons.Outlined.Person,
        route = Profile,
        matches = { it.hasRoute<Profile>() },
    ),
)

@Composable
fun RiderNavHost(
    container: RiderAppContainer,
    modifier: Modifier = Modifier,
) {
    val navController = rememberNavController()
    val backStackEntry by navController.currentBackStackEntryAsState()
    val currentDestination = backStackEntry?.destination
    var activeRiderProfile by rememberSaveable(stateSaver = RiderProfileSaver) {
        mutableStateOf<RiderProfile?>(null)
    }
    var activeUserProfile by rememberSaveable(stateSaver = UserProfileSaver) {
        mutableStateOf<UserProfile?>(null)
    }

    val sessionState by container.authRepository.sessionStatus.collectAsStateWithLifecycle(
        initialValue = AuthSessionState.INITIALIZING,
    )

    LaunchedEffect(sessionState) {
        if (sessionState == AuthSessionState.UNAUTHENTICATED) {
            activeRiderProfile = null
            activeUserProfile = null
            val isOnAuth = navController.currentBackStackEntry?.destination?.hasRoute<Auth>() == true
            if (!isOnAuth) {
                navController.navigate(Auth) {
                    popUpTo(0) { inclusive = true }
                    launchSingleTop = true
                }
            }
        }
    }

    val showBottomBar = activeRiderProfile != null &&
        currentDestination?.hierarchy?.any { destination ->
            riderConsoleTabs.any { tab -> tab.matches(destination) }
        } == true

    Scaffold(
        modifier = modifier.fillMaxSize(),
        containerColor = ChowDashColors.CreamBackground,
        bottomBar = {
            if (showBottomBar) {
                NavigationBar(
                    containerColor = ChowDashColors.CardSurface,
                    tonalElevation = 2.dp,
                ) {
                    riderConsoleTabs.forEach { tab ->
                        val selected = currentDestination?.hierarchy?.any { tab.matches(it) } == true
                        NavigationBarItem(
                            selected = selected,
                            onClick = {
                                navController.navigate(tab.route) {
                                    popUpTo<Jobs> {
                                        saveState = true
                                    }
                                    launchSingleTop = true
                                    restoreState = true
                                }
                            },
                            icon = {
                                Icon(
                                    imageVector = if (selected) tab.selectedIcon else tab.unselectedIcon,
                                    contentDescription = tab.label,
                                )
                            },
                            label = {
                                Text(
                                    text = tab.label,
                                    fontWeight = if (selected) FontWeight.Bold else FontWeight.Medium,
                                )
                            },
                            colors = NavigationBarItemDefaults.colors(
                                selectedIconColor = ChowDashColors.EmberPrimary,
                                selectedTextColor = ChowDashColors.EmberPrimary,
                                indicatorColor = ChowDashColors.EmberPrimary.copy(alpha = 0.14f),
                                unselectedIconColor = ChowDashColors.MutedInk,
                                unselectedTextColor = ChowDashColors.MutedInk,
                            ),
                        )
                    }
                }
            }
        },
    ) { innerPadding ->
        NavHost(
            navController = navController,
            startDestination = Gate,
            modifier = Modifier
                .fillMaxSize()
                .padding(innerPadding),
        ) {
            composable<Auth> {
                val viewModel: RiderAuthViewModel = viewModel(
                    factory = container.viewModelFactory {
                        RiderAuthViewModel(authRepository = container.authRepository)
                    },
                )
                RiderAuthScreen(
                    viewModel = viewModel,
                    onNavigateToGate = {
                        navController.navigate(Gate) {
                            popUpTo<Auth> { inclusive = true }
                            launchSingleTop = true
                        }
                    },
                )
            }

            composable<Gate> {
                val viewModel: RiderGateViewModel = viewModel(
                    factory = container.viewModelFactory {
                        RiderGateViewModel(
                            authRepository = container.authRepository,
                            riderRepository = container.riderRepository,
                        )
                    },
                )
                RiderGateScreen(
                    viewModel = viewModel,
                    onSignedOut = {
                        activeRiderProfile = null
                        activeUserProfile = null
                        navController.navigate(Auth) {
                            popUpTo(0) { inclusive = true }
                            launchSingleTop = true
                        }
                    },
                    onNoProfile = {
                        navController.navigate(Application(prefillExisting = false)) {
                            popUpTo<Gate> { inclusive = true }
                            launchSingleTop = true
                        }
                    },
                    onReapply = {
                        navController.navigate(Application(prefillExisting = true)) {
                            launchSingleTop = true
                        }
                    },
                    onApproved = { riderProfile, userProfile ->
                        activeRiderProfile = riderProfile
                        activeUserProfile = userProfile
                        navController.navigate(Jobs) {
                            popUpTo<Gate> { inclusive = true }
                            launchSingleTop = true
                        }
                    },
                )
            }

            composable<Application> { backStack ->
                val route = backStack.toRoute<Application>()
                val viewModel: RiderApplicationViewModel = viewModel(
                    factory = container.viewModelFactory {
                        RiderApplicationViewModel(
                            authRepository = container.authRepository,
                            riderRepository = container.riderRepository,
                            prefillExisting = route.prefillExisting,
                        )
                    },
                )
                RiderApplicationScreen(
                    viewModel = viewModel,
                    onNavigateToGate = {
                        navController.navigate(Gate) {
                            popUpTo(0) { inclusive = true }
                            launchSingleTop = true
                        }
                    },
                    onNavigateBack = if (route.prefillExisting) {
                        { navController.popBackStack() }
                    } else {
                        null
                    },
                )
            }

            composable<Jobs> {
                val riderProfile = activeRiderProfile
                if (riderProfile == null) {
                    LaunchedEffect(Unit) {
                        navController.navigate(Gate) {
                            popUpTo(0) { inclusive = true }
                            launchSingleTop = true
                        }
                    }
                } else {
                    val viewModel: RiderJobsViewModel = viewModel(
                        key = "rider-jobs-${riderProfile.userId}",
                        factory = container.viewModelFactory {
                            RiderJobsViewModel(
                                initialRiderProfile = riderProfile,
                                initialUserProfile = activeUserProfile,
                                riderRepository = container.riderRepository,
                                catalogRepository = container.catalogRepository,
                                onRiderProfileUpdated = { updated ->
                                    activeRiderProfile = updated
                                },
                            )
                        },
                    )
                    LaunchedEffect(riderProfile, activeUserProfile) {
                        viewModel.syncProfiles(
                            riderProfile = riderProfile,
                            userProfile = activeUserProfile,
                        )
                    }
                    RiderJobsScreen(
                        viewModel = viewModel,
                        onNavigateToActiveDelivery = {
                            navController.navigate(ActiveDelivery) {
                                popUpTo<Jobs> {
                                    saveState = true
                                }
                                launchSingleTop = true
                                restoreState = true
                            }
                        },
                    )
                }
            }

            composable<ActiveDelivery> {
                val riderProfile = activeRiderProfile
                if (riderProfile == null) {
                    LaunchedEffect(Unit) {
                        navController.navigate(Gate) {
                            popUpTo(0) { inclusive = true }
                            launchSingleTop = true
                        }
                    }
                } else {
                    val viewModel: ActiveDeliveryViewModel = viewModel(
                        key = "active-delivery-${riderProfile.userId}",
                        factory = container.viewModelFactory {
                            ActiveDeliveryViewModel(
                                riderRepository = container.riderRepository,
                                orderRepository = container.orderRepository,
                                catalogRepository = container.catalogRepository,
                                storageRepository = container.storageRepository,
                                imageCompressor = container.imageCompressor,
                                locationTracker = container.locationTracker,
                                onRiderProfileUpdated = { updated ->
                                    activeRiderProfile = updated
                                },
                            )
                        },
                    )
                    ActiveDeliveryScreen(
                        viewModel = viewModel,
                        onNavigateToJobs = {
                            navController.navigate(Jobs) {
                                popUpTo<Jobs> {
                                    saveState = true
                                }
                                launchSingleTop = true
                                restoreState = true
                            }
                        },
                        onOpenChat = { orderId, isChatWritable ->
                            navController.navigate(
                                OrderChat(
                                    orderId = orderId,
                                    isChatWritable = isChatWritable,
                                ),
                            ) {
                                launchSingleTop = true
                            }
                        },
                    )
                }
            }

            composable<OrderChat> { backStack ->
                val route = backStack.toRoute<OrderChat>()
                val viewModel: RiderOrderChatViewModel = viewModel(
                    key = "rider-order-chat-${route.orderId}-${route.isChatWritable}",
                    factory = container.viewModelFactory {
                        RiderOrderChatViewModel(
                            orderId = route.orderId,
                            isChatWritable = route.isChatWritable,
                            chatRepository = container.chatRepository,
                        )
                    },
                )
                RiderOrderChatScreen(
                    viewModel = viewModel,
                    onBack = { navController.popBackStack() },
                )
            }

            composable<Earnings> {
                val riderProfile = activeRiderProfile
                if (riderProfile == null) {
                    LaunchedEffect(Unit) {
                        navController.navigate(Gate) {
                            popUpTo(0) { inclusive = true }
                            launchSingleTop = true
                        }
                    }
                } else {
                    val viewModel: RiderEarningsViewModel = viewModel(
                        key = "rider-earnings-${riderProfile.userId}",
                        factory = container.viewModelFactory {
                            RiderEarningsViewModel(
                                riderRepository = container.riderRepository,
                                catalogRepository = container.catalogRepository,
                                onRiderProfileUpdated = { updated ->
                                    activeRiderProfile = updated
                                },
                            )
                        },
                    )
                    RiderEarningsScreen(viewModel = viewModel)
                }
            }

            composable<Profile> {
                val riderProfile = activeRiderProfile
                if (riderProfile == null) {
                    LaunchedEffect(Unit) {
                        navController.navigate(Gate) {
                            popUpTo(0) { inclusive = true }
                            launchSingleTop = true
                        }
                    }
                } else {
                    val viewModel: RiderProfileViewModel = viewModel(
                        key = "rider-profile-${riderProfile.userId}",
                        factory = container.viewModelFactory {
                            RiderProfileViewModel(
                                initialRiderProfile = riderProfile,
                                initialUserProfile = activeUserProfile,
                                riderRepository = container.riderRepository,
                                catalogRepository = container.catalogRepository,
                                authRepository = container.authRepository,
                                onRiderProfileUpdated = { updated ->
                                    activeRiderProfile = updated
                                },
                            )
                        },
                    )
                    LaunchedEffect(riderProfile, activeUserProfile) {
                        viewModel.syncProfiles(
                            riderProfile = riderProfile,
                            userProfile = activeUserProfile,
                        )
                    }
                    RiderProfileScreen(
                        viewModel = viewModel,
                        onSignedOut = {
                            activeRiderProfile = null
                            activeUserProfile = null
                            navController.navigate(Auth) {
                                popUpTo(0) { inclusive = true }
                                launchSingleTop = true
                            }
                        },
                    )
                }
            }
        }
    }
}
