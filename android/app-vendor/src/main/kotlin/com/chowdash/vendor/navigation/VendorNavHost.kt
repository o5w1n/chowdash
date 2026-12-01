package com.chowdash.vendor.navigation

import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ReceiptLong
import androidx.compose.material.icons.automirrored.outlined.ReceiptLong
import androidx.compose.material.icons.filled.AccountBalanceWallet
import androidx.compose.material.icons.filled.RestaurantMenu
import androidx.compose.material.icons.filled.Storefront
import androidx.compose.material.icons.outlined.AccountBalanceWallet
import androidx.compose.material.icons.outlined.RestaurantMenu
import androidx.compose.material.icons.outlined.Storefront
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
import com.chowdash.core.model.ManagedVendor
import com.chowdash.core.supabase.AuthSessionState
import com.chowdash.core.supabase.SupabaseConfig
import com.chowdash.vendor.di.VendorAppContainer
import com.chowdash.vendor.feature.auth.VendorAuthScreen
import com.chowdash.vendor.feature.auth.VendorAuthViewModel
import com.chowdash.vendor.feature.earnings.VendorEarningsScreen
import com.chowdash.vendor.feature.earnings.VendorEarningsViewModel
import com.chowdash.vendor.feature.menu.MenuItemEditorScreen
import com.chowdash.vendor.feature.menu.MenuItemEditorViewModel
import com.chowdash.vendor.feature.menu.OptionGroupsEditorScreen
import com.chowdash.vendor.feature.menu.OptionGroupsEditorViewModel
import com.chowdash.vendor.feature.menu.VendorMenuScreen
import com.chowdash.vendor.feature.menu.VendorMenuViewModel
import com.chowdash.vendor.feature.onboarding.VendorApplicationScreen
import com.chowdash.vendor.feature.onboarding.VendorApplicationViewModel
import com.chowdash.vendor.feature.onboarding.VendorGateScreen
import com.chowdash.vendor.feature.onboarding.VendorGateViewModel
import com.chowdash.vendor.feature.orders.VendorOrderDetailScreen
import com.chowdash.vendor.feature.orders.VendorOrderDetailViewModel
import com.chowdash.vendor.feature.orders.VendorOrdersScreen
import com.chowdash.vendor.feature.orders.VendorOrdersViewModel
import com.chowdash.vendor.feature.settings.VendorStoreSettingsScreen
import com.chowdash.vendor.feature.settings.VendorStoreSettingsViewModel

private val ManagedVendorSaver = Saver<ManagedVendor?, String>(
    save = { vendor ->
        vendor?.let {
            SupabaseConfig.ChowDashJson.encodeToString(ManagedVendor.serializer(), it)
        }
    },
    restore = { encoded ->
        runCatching {
            SupabaseConfig.ChowDashJson.decodeFromString(ManagedVendor.serializer(), encoded)
        }.getOrNull()
    },
)

private data class VendorConsoleTab(
    val label: String,
    val selectedIcon: ImageVector,
    val unselectedIcon: ImageVector,
    val route: Any,
    val matches: (NavDestination) -> Boolean,
)

private val vendorConsoleTabs = listOf(
    VendorConsoleTab(
        label = "Orders",
        selectedIcon = Icons.AutoMirrored.Filled.ReceiptLong,
        unselectedIcon = Icons.AutoMirrored.Outlined.ReceiptLong,
        route = Orders,
        matches = { it.hasRoute<Orders>() },
    ),
    VendorConsoleTab(
        label = "Menu",
        selectedIcon = Icons.Filled.RestaurantMenu,
        unselectedIcon = Icons.Outlined.RestaurantMenu,
        route = Menu,
        matches = { it.hasRoute<Menu>() },
    ),
    VendorConsoleTab(
        label = "Earnings",
        selectedIcon = Icons.Filled.AccountBalanceWallet,
        unselectedIcon = Icons.Outlined.AccountBalanceWallet,
        route = Earnings,
        matches = { it.hasRoute<Earnings>() },
    ),
    VendorConsoleTab(
        label = "Store",
        selectedIcon = Icons.Filled.Storefront,
        unselectedIcon = Icons.Outlined.Storefront,
        route = StoreSettings,
        matches = { it.hasRoute<StoreSettings>() },
    ),
)

@Composable
fun VendorNavHost(
    container: VendorAppContainer,
    modifier: Modifier = Modifier,
) {
    val navController = rememberNavController()
    val backStackEntry by navController.currentBackStackEntryAsState()
    val currentDestination = backStackEntry?.destination
    var activeVendor by rememberSaveable(stateSaver = ManagedVendorSaver) {
        mutableStateOf<ManagedVendor?>(null)
    }

    val sessionState by container.authRepository.sessionStatus.collectAsStateWithLifecycle(
        initialValue = AuthSessionState.INITIALIZING,
    )

    LaunchedEffect(sessionState) {
        if (sessionState == AuthSessionState.UNAUTHENTICATED) {
            activeVendor = null
            val isOnAuth = navController.currentBackStackEntry?.destination?.hasRoute<Auth>() == true
            if (!isOnAuth) {
                navController.navigate(Auth) {
                    popUpTo(0) { inclusive = true }
                    launchSingleTop = true
                }
            }
        }
    }

    val showBottomBar = activeVendor != null && currentDestination?.hierarchy?.any { destination ->
        vendorConsoleTabs.any { tab -> tab.matches(destination) }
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
                    vendorConsoleTabs.forEach { tab ->
                        val selected = currentDestination?.hierarchy?.any { tab.matches(it) } == true
                        NavigationBarItem(
                            selected = selected,
                            onClick = {
                                navController.navigate(tab.route) {
                                    popUpTo<Orders> {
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
                val viewModel: VendorAuthViewModel = viewModel(
                    factory = container.viewModelFactory {
                        VendorAuthViewModel(authRepository = container.authRepository)
                    },
                )
                VendorAuthScreen(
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
                val viewModel: VendorGateViewModel = viewModel(
                    factory = container.viewModelFactory {
                        VendorGateViewModel(
                            authRepository = container.authRepository,
                            vendorRepository = container.vendorRepository,
                            catalogRepository = container.catalogRepository,
                        )
                    },
                )
                VendorGateScreen(
                    viewModel = viewModel,
                    onSignedOut = {
                        activeVendor = null
                        navController.navigate(Auth) {
                            popUpTo(0) { inclusive = true }
                            launchSingleTop = true
                        }
                    },
                    onNoStore = {
                        activeVendor = null
                        navController.navigate(Application(prefillVendorId = null)) {
                            popUpTo<Gate> { inclusive = true }
                            launchSingleTop = true
                        }
                    },
                    onReapply = { vendorId ->
                        activeVendor = null
                        navController.navigate(Application(prefillVendorId = vendorId)) {
                            launchSingleTop = true
                        }
                    },
                    onApproved = { vendor ->
                        activeVendor = vendor
                        navController.navigate(Orders) {
                            popUpTo<Gate> { inclusive = true }
                            launchSingleTop = true
                        }
                    },
                )
            }

            composable<Application> { backStack ->
                val route = backStack.toRoute<Application>()
                val viewModel: VendorApplicationViewModel = viewModel(
                    factory = container.viewModelFactory {
                        VendorApplicationViewModel(
                            authRepository = container.authRepository,
                            catalogRepository = container.catalogRepository,
                            vendorRepository = container.vendorRepository,
                            prefillVendorId = route.prefillVendorId,
                        )
                    },
                )
                VendorApplicationScreen(
                    viewModel = viewModel,
                    onNavigateToGate = {
                        navController.navigate(Gate) {
                            popUpTo(0) { inclusive = true }
                            launchSingleTop = true
                        }
                    },
                    onNavigateBack = if (route.prefillVendorId != null) {
                        { navController.popBackStack() }
                    } else {
                        null
                    },
                )
            }

            composable<Orders> {
                val vendor = activeVendor
                if (vendor == null) {
                    LaunchedEffect(Unit) {
                        navController.navigate(Gate) {
                            popUpTo(0) { inclusive = true }
                            launchSingleTop = true
                        }
                    }
                } else {
                    val viewModel: VendorOrdersViewModel = viewModel(
                        key = "vendor_orders_${vendor.id}",
                        factory = container.viewModelFactory {
                            VendorOrdersViewModel(
                                initialVendor = vendor,
                                vendorRepository = container.vendorRepository,
                                onVendorUpdated = { updated -> activeVendor = updated },
                            )
                        },
                    )
                    LaunchedEffect(vendor) {
                        viewModel.updateVendor(vendor)
                    }
                    VendorOrdersScreen(
                        viewModel = viewModel,
                        onOrderClick = { orderId ->
                            navController.navigate(OrderDetail(orderId = orderId))
                        },
                    )
                }
            }

            composable<OrderDetail> { backStack ->
                val route = backStack.toRoute<OrderDetail>()
                val viewModel: VendorOrderDetailViewModel = viewModel(
                    key = "vendor_order_detail_${route.orderId}",
                    factory = container.viewModelFactory {
                        VendorOrderDetailViewModel(
                            orderId = route.orderId,
                            vendorRepository = container.vendorRepository,
                        )
                    },
                )
                VendorOrderDetailScreen(
                    viewModel = viewModel,
                    onNavigateBack = { navController.popBackStack() },
                )
            }

            composable<Menu> {
                val vendor = activeVendor
                if (vendor == null) {
                    LaunchedEffect(Unit) {
                        navController.navigate(Gate) {
                            popUpTo(0) { inclusive = true }
                            launchSingleTop = true
                        }
                    }
                } else {
                    val viewModel: VendorMenuViewModel = viewModel(
                        key = "vendor_menu_${vendor.id}",
                        factory = container.viewModelFactory {
                            VendorMenuViewModel(
                                vendorId = vendor.id,
                                vendorRepository = container.vendorRepository,
                            )
                        },
                    )
                    VendorMenuScreen(
                        viewModel = viewModel,
                        storeName = vendor.name,
                        onAddDish = {
                            navController.navigate(
                                MenuItemEditor(vendorId = vendor.id, itemId = null),
                            )
                        },
                        onEditDish = { itemId ->
                            navController.navigate(
                                MenuItemEditor(vendorId = vendor.id, itemId = itemId),
                            )
                        },
                        onManageOptions = { menuItemId, itemName ->
                            navController.navigate(
                                OptionGroupsEditor(
                                    vendorId = vendor.id,
                                    menuItemId = menuItemId,
                                    itemName = itemName,
                                ),
                            )
                        },
                    )
                }
            }

            composable<MenuItemEditor> { backStack ->
                val route = backStack.toRoute<MenuItemEditor>()
                val viewModel: MenuItemEditorViewModel = viewModel(
                    key = "menu_item_editor_${route.vendorId}_${route.itemId ?: "new"}",
                    factory = container.viewModelFactory {
                        MenuItemEditorViewModel(
                            vendorId = route.vendorId,
                            itemId = route.itemId,
                            vendorRepository = container.vendorRepository,
                            storageRepository = container.storageRepository,
                            imageCompressor = container.imageCompressor,
                        )
                    },
                )
                MenuItemEditorScreen(
                    viewModel = viewModel,
                    onNavigateBack = { navController.popBackStack() },
                )
            }

            composable<OptionGroupsEditor> { backStack ->
                val route = backStack.toRoute<OptionGroupsEditor>()
                val viewModel: OptionGroupsEditorViewModel = viewModel(
                    key = "option_groups_editor_${route.vendorId}_${route.menuItemId}",
                    factory = container.viewModelFactory {
                        OptionGroupsEditorViewModel(
                            vendorId = route.vendorId,
                            menuItemId = route.menuItemId,
                            itemName = route.itemName,
                            vendorRepository = container.vendorRepository,
                        )
                    },
                )
                OptionGroupsEditorScreen(
                    viewModel = viewModel,
                    onNavigateBack = { navController.popBackStack() },
                )
            }

            composable<Earnings> {
                val vendor = activeVendor
                if (vendor == null) {
                    LaunchedEffect(Unit) {
                        navController.navigate(Gate) {
                            popUpTo(0) { inclusive = true }
                            launchSingleTop = true
                        }
                    }
                } else {
                    val viewModel: VendorEarningsViewModel = viewModel(
                        key = "vendor_earnings_${vendor.id}",
                        factory = container.viewModelFactory {
                            VendorEarningsViewModel(
                                vendorId = vendor.id,
                                storeName = vendor.name,
                                vendorRepository = container.vendorRepository,
                            )
                        },
                    )
                    LaunchedEffect(vendor.name) {
                        viewModel.updateStoreName(vendor.name)
                    }
                    VendorEarningsScreen(viewModel = viewModel)
                }
            }

            composable<StoreSettings> {
                val vendor = activeVendor
                if (vendor == null) {
                    LaunchedEffect(Unit) {
                        navController.navigate(Gate) {
                            popUpTo(0) { inclusive = true }
                            launchSingleTop = true
                        }
                    }
                } else {
                    val viewModel: VendorStoreSettingsViewModel = viewModel(
                        key = "vendor_store_settings_${vendor.id}",
                        factory = container.viewModelFactory {
                            VendorStoreSettingsViewModel(
                                initialVendor = vendor,
                                vendorRepository = container.vendorRepository,
                                catalogRepository = container.catalogRepository,
                                storageRepository = container.storageRepository,
                                imageCompressor = container.imageCompressor,
                                authRepository = container.authRepository,
                                onVendorUpdated = { updated -> activeVendor = updated },
                            )
                        },
                    )
                    LaunchedEffect(vendor) {
                        viewModel.updateVendor(vendor)
                    }
                    VendorStoreSettingsScreen(
                        viewModel = viewModel,
                        onSignedOut = {
                            activeVendor = null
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
