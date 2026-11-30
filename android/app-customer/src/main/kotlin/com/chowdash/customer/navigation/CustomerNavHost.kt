package com.chowdash.customer.navigation

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.Explore
import androidx.compose.material.icons.filled.Home
import androidx.compose.material.icons.filled.Person
import androidx.compose.material.icons.filled.ShoppingBag
import androidx.compose.material.icons.outlined.Explore
import androidx.compose.material.icons.outlined.Home
import androidx.compose.material.icons.outlined.Person
import androidx.compose.material.icons.outlined.ShoppingBag
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.NavigationBarItemDefaults
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import androidx.navigation.NavDestination.Companion.hasRoute
import androidx.navigation.NavDestination.Companion.hierarchy
import androidx.navigation.NavGraph.Companion.findStartDestination
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.currentBackStackEntryAsState
import androidx.navigation.compose.rememberNavController
import androidx.navigation.toRoute
import com.chowdash.core.designsystem.components.FloatingCartBar
import com.chowdash.core.designsystem.theme.ChowDashColors
import com.chowdash.core.designsystem.theme.ChowDashShapeTokens
import com.chowdash.customer.data.CustomerLocalPreferences
import com.chowdash.customer.di.CustomerAppContainer
import com.chowdash.customer.feature.account.AccountScreen
import com.chowdash.customer.feature.account.AccountViewModel
import com.chowdash.customer.feature.auth.AuthScreen
import com.chowdash.customer.feature.auth.AuthViewModel
import com.chowdash.customer.feature.browse.BrowseScreen
import com.chowdash.customer.feature.browse.BrowseViewModel
import com.chowdash.customer.feature.checkout.CheckoutScreen
import com.chowdash.customer.feature.checkout.CheckoutViewModel
import com.chowdash.customer.feature.home.HomeScreen
import com.chowdash.customer.feature.home.HomeViewModel
import com.chowdash.customer.feature.store.ItemOptionSheet
import com.chowdash.customer.feature.store.ItemOptionViewModel
import com.chowdash.customer.feature.store.StoreScreen
import com.chowdash.customer.feature.store.StoreViewModel

private data class TopLevelTab(
    val label: String,
    val selectedIcon: ImageVector,
    val unselectedIcon: ImageVector,
    val route: Any,
    val matches: (androidx.navigation.NavDestination) -> Boolean,
)

private val topLevelTabs = listOf(
    TopLevelTab(
        label = "Home",
        selectedIcon = Icons.Filled.Home,
        unselectedIcon = Icons.Outlined.Home,
        route = Home,
        matches = { it.hasRoute<Home>() },
    ),
    TopLevelTab(
        label = "Browse",
        selectedIcon = Icons.Filled.Explore,
        unselectedIcon = Icons.Outlined.Explore,
        route = Browse(),
        matches = { it.hasRoute<Browse>() },
    ),
    TopLevelTab(
        label = "Orders",
        selectedIcon = Icons.Filled.ShoppingBag,
        unselectedIcon = Icons.Outlined.ShoppingBag,
        route = Orders,
        matches = { it.hasRoute<Orders>() },
    ),
    TopLevelTab(
        label = "Account",
        selectedIcon = Icons.Filled.Person,
        unselectedIcon = Icons.Outlined.Person,
        route = Account,
        matches = { it.hasRoute<Account>() },
    ),
)

@Composable
fun CustomerNavHost(
    container: CustomerAppContainer,
    modifier: Modifier = Modifier,
) {
    val navController = rememberNavController()
    val backStackEntry by navController.currentBackStackEntryAsState()
    val currentDestination = backStackEntry?.destination
    val preferences by container.preferencesStore.preferences.collectAsStateWithLifecycle(
        initialValue = CustomerLocalPreferences(),
    )

    LaunchedEffect(container) {
        container.paystackCallbackReferences.collect {
            val destination = navController.currentBackStackEntry?.destination
            val isOnCheckout = destination?.hasRoute<Checkout>() == true
            val isOnTracking = destination?.hasRoute<OrderTracking>() == true
            when {
                isOnTracking && !isOnCheckout -> container.consumePaystackCallbackReference()
                !isOnCheckout && !isOnTracking -> {
                    navController.navigate(Checkout) {
                        launchSingleTop = true
                    }
                }
            }
        }
    }

    val showBottomBar = currentDestination?.hierarchy?.any { destination ->
        topLevelTabs.any { tab -> tab.matches(destination) }
    } == true

    Scaffold(
        modifier = modifier.fillMaxSize(),
        containerColor = ChowDashColors.CreamBackground,
        bottomBar = {
            if (showBottomBar) {
                Column(modifier = Modifier.fillMaxWidth()) {
                    AnimatedVisibility(visible = preferences.cart.totalItemCount > 0) {
                        FloatingCartBar(
                            itemCount = preferences.cart.totalItemCount,
                            subtotalPesewas = preferences.cart.subtotalPesewas,
                            onClick = { navController.navigate(Checkout) },
                            modifier = Modifier.padding(horizontal = 16.dp, vertical = 8.dp),
                        )
                    }
                    NavigationBar(
                        containerColor = ChowDashColors.CardSurface,
                        tonalElevation = 2.dp,
                    ) {
                        topLevelTabs.forEach { tab ->
                            val selected = currentDestination?.hierarchy?.any { tab.matches(it) } == true
                            NavigationBarItem(
                                selected = selected,
                                onClick = {
                                    navController.navigate(tab.route) {
                                        popUpTo(navController.graph.findStartDestination().id) {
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
            }
        },
    ) { innerPadding ->
        NavHost(
            navController = navController,
            startDestination = Home,
            modifier = Modifier
                .fillMaxSize()
                .padding(innerPadding),
        ) {
            composable<Home> {
                val viewModel: HomeViewModel = viewModel(
                    factory = container.viewModelFactory {
                        HomeViewModel(
                            catalogRepository = container.catalogRepository,
                            authRepository = container.authRepository,
                            preferencesStore = container.preferencesStore,
                        )
                    },
                )
                HomeScreen(
                    viewModel = viewModel,
                    onOpenBrowse = {
                        navController.navigate(Browse()) {
                            popUpTo(navController.graph.findStartDestination().id) {
                                saveState = true
                            }
                            launchSingleTop = true
                            restoreState = true
                        }
                    },
                    onOpenVendor = { vendorId ->
                        navController.navigate(Store(vendorId = vendorId))
                    },
                    onNavigateToAuth = {
                        navController.navigate(Auth(returnToCheckout = false))
                    },
                )
            }

            composable<Browse> { backStack ->
                val route = backStack.toRoute<Browse>()
                val viewModel: BrowseViewModel = viewModel(
                    key = "browse_${route.initialCategory ?: "all"}",
                    factory = container.viewModelFactory {
                        BrowseViewModel(
                            catalogRepository = container.catalogRepository,
                            preferencesStore = container.preferencesStore,
                            initialCategory = route.initialCategory,
                        )
                    },
                )
                BrowseScreen(
                    viewModel = viewModel,
                    onOpenVendor = { vendorId ->
                        navController.navigate(Store(vendorId = vendorId))
                    },
                )
            }

            composable<Orders> {
                PlaceholderFeatureScreen(
                    title = "Orders",
                    subtitle = "Active and past orders will appear here.",
                )
            }

            composable<Account> {
                val viewModel: AccountViewModel = viewModel(
                    factory = container.viewModelFactory {
                        AccountViewModel(
                            authRepository = container.authRepository,
                            catalogRepository = container.catalogRepository,
                            preferencesStore = container.preferencesStore,
                        )
                    },
                )
                AccountScreen(
                    viewModel = viewModel,
                    onNavigateToAuth = {
                        navController.navigate(Auth(returnToCheckout = false))
                    },
                    onOpenVendor = { vendorId ->
                        navController.navigate(Store(vendorId = vendorId))
                    },
                )
            }

            composable<Store> { backStack ->
                val route = backStack.toRoute<Store>()
                val storeViewModel: StoreViewModel = viewModel(
                    key = "store_${route.vendorId}",
                    factory = container.viewModelFactory {
                        StoreViewModel(
                            vendorId = route.vendorId,
                            catalogRepository = container.catalogRepository,
                            authRepository = container.authRepository,
                            preferencesStore = container.preferencesStore,
                        )
                    },
                )
                val storeUiState by storeViewModel.uiState.collectAsStateWithLifecycle()

                StoreScreen(
                    viewModel = storeViewModel,
                    onBack = { navController.popBackStack() },
                    onOpenCheckout = { navController.navigate(Checkout) },
                    onNavigateToAuth = {
                        navController.navigate(Auth(returnToCheckout = false))
                    },
                )

                storeUiState.selectedItemSession?.let { session ->
                    val optionViewModel: ItemOptionViewModel = viewModel(
                        key = "item_option_${session.sessionId}",
                        factory = container.viewModelFactory {
                            ItemOptionViewModel(
                                vendor = session.vendor,
                                menuItem = session.item,
                                optionGroups = session.optionGroups,
                                optionsByGroupId = session.optionsByGroupId,
                                preferencesStore = container.preferencesStore,
                            )
                        },
                    )
                    ItemOptionSheet(
                        viewModel = optionViewModel,
                        onDismiss = storeViewModel::dismissItemSheet,
                    )
                }
            }

            composable<Checkout> {
                val viewModel: CheckoutViewModel = viewModel(
                    factory = container.viewModelFactory {
                        CheckoutViewModel(
                            catalogRepository = container.catalogRepository,
                            authRepository = container.authRepository,
                            orderRepository = container.orderRepository,
                            paymentRepository = container.paymentRepository,
                            preferencesStore = container.preferencesStore,
                        )
                    },
                )
                LaunchedEffect(container, viewModel) {
                    container.paystackCallbackReferences.collect { reference ->
                        viewModel.onPaystackCallbackReference(reference)
                        container.consumePaystackCallbackReference()
                    }
                }
                CheckoutScreen(
                    viewModel = viewModel,
                    onBack = { navController.popBackStack() },
                    onNavigateToAuth = {
                        navController.navigate(Auth(returnToCheckout = true))
                    },
                    onNavigateToTracking = { orderId ->
                        navController.navigate(OrderTracking(orderId = orderId)) {
                            popUpTo<Checkout> { inclusive = true }
                        }
                    },
                )
            }

            composable<OrderTracking> { backStack ->
                val route = backStack.toRoute<OrderTracking>()
                PlaceholderFeatureScreen(
                    title = "Order #${route.orderId}",
                    subtitle = "Live order tracking, PIN, and rider map coming next.",
                    onBack = { navController.popBackStack() },
                )
            }

            composable<OrderChat> { backStack ->
                val route = backStack.toRoute<OrderChat>()
                PlaceholderFeatureScreen(
                    title = "Order Chat #${route.orderId}",
                    subtitle = "Live customer-rider messaging coming next.",
                    onBack = { navController.popBackStack() },
                )
            }

            composable<Auth> { backStack ->
                val route = backStack.toRoute<Auth>()
                val viewModel: AuthViewModel = viewModel(
                    factory = container.viewModelFactory {
                        AuthViewModel(
                            authRepository = container.authRepository,
                            returnToCheckout = route.returnToCheckout,
                        )
                    },
                )
                AuthScreen(
                    viewModel = viewModel,
                    onBack = { navController.popBackStack() },
                    onAuthSuccess = { returnToCheckout ->
                        if (returnToCheckout) {
                            if (!navController.popBackStack<Checkout>(inclusive = false)) {
                                navController.navigate(Checkout) {
                                    popUpTo<Auth> { inclusive = true }
                                    launchSingleTop = true
                                }
                            }
                        } else {
                            navController.popBackStack()
                        }
                    },
                )
            }
        }
    }
}

@Composable
private fun PlaceholderFeatureScreen(
    title: String,
    subtitle: String,
    onBack: (() -> Unit)? = null,
) {
    Column(
        modifier = Modifier
            .fillMaxSize()
            .padding(20.dp),
        verticalArrangement = Arrangement.spacedBy(16.dp),
    ) {
        if (onBack != null) {
            IconButton(
                onClick = onBack,
                modifier = Modifier.defaultMinSize(minWidth = 48.dp, minHeight = 48.dp),
            ) {
                Icon(
                    imageVector = Icons.AutoMirrored.Filled.ArrowBack,
                    contentDescription = "Back",
                    tint = ChowDashColors.EspressoInk,
                )
            }
        }
        Box(
            modifier = Modifier.fillMaxSize(),
            contentAlignment = Alignment.Center,
        ) {
            Surface(
                shape = ChowDashShapeTokens.Card,
                color = ChowDashColors.CardSurface,
                border = BorderStroke(1.dp, ChowDashColors.CreamSurfaceVariant),
                modifier = Modifier.fillMaxWidth(),
            ) {
                Column(
                    modifier = Modifier.padding(24.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    Text(
                        text = title,
                        style = MaterialTheme.typography.headlineSmall,
                        color = ChowDashColors.EspressoInk,
                    )
                    Text(
                        text = subtitle,
                        style = MaterialTheme.typography.bodyMedium,
                        color = ChowDashColors.MutedInk,
                    )
                }
            }
        }
    }
}
