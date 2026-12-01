package com.chowdash.rider.feature.delivery

import android.Manifest
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.Chat
import androidx.compose.material.icons.outlined.CameraAlt
import androidx.compose.material.icons.outlined.CheckCircle
import androidx.compose.material.icons.outlined.Close
import androidx.compose.material.icons.outlined.DeliveryDining
import androidx.compose.material.icons.outlined.GpsFixed
import androidx.compose.material.icons.outlined.LocationOn
import androidx.compose.material.icons.outlined.Map
import androidx.compose.material.icons.outlined.Payments
import androidx.compose.material.icons.outlined.Phone
import androidx.compose.material.icons.outlined.PhotoLibrary
import androidx.compose.material.icons.outlined.Storefront
import androidx.compose.material.icons.outlined.WarningAmber
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.pulltorefresh.PullToRefreshBox
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import androidx.core.content.ContextCompat
import androidx.core.content.FileProvider
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import coil3.compose.AsyncImage
import com.chowdash.core.designsystem.components.ChowDashErrorBanner
import com.chowdash.core.designsystem.components.ChowDashPrimaryButton
import com.chowdash.core.designsystem.components.StatusPillBadge
import com.chowdash.core.designsystem.theme.ChowDashColors
import com.chowdash.core.designsystem.theme.ChowDashShapeTokens
import com.chowdash.core.model.Order
import com.chowdash.core.model.OrderItemWithOptions
import com.chowdash.core.model.OrderStatus
import com.chowdash.core.model.PaymentMethod
import com.chowdash.core.model.formatPesewas
import com.chowdash.rider.BuildConfig
import com.chowdash.rider.map.ACADEMIC_CITY_LAT
import com.chowdash.rider.map.ACADEMIC_CITY_LNG
import com.chowdash.rider.map.RiderDeliveryMap
import com.chowdash.rider.map.RiderMapPoint
import kotlinx.coroutines.delay
import java.io.File

private const val ACTIVE_DELIVERY_RECONCILE_INTERVAL_MS = 15_000L

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ActiveDeliveryScreen(
    viewModel: ActiveDeliveryViewModel,
    onNavigateToJobs: () -> Unit,
    onOpenChat: (orderId: Long, isChatWritable: Boolean) -> Unit,
) {
    val uiState by viewModel.uiState.collectAsStateWithLifecycle()
    val context = LocalContext.current
    val lifecycleOwner = LocalLifecycleOwner.current
    var skippedInitialResume by remember { mutableStateOf(false) }
    var showUnclaimDialog by remember { mutableStateOf(false) }
    var unclaimReason by remember { mutableStateOf("") }
    var pendingCameraUri by remember { mutableStateOf<Uri?>(null) }
    var locationPermissionRequested by remember { mutableStateOf(false) }

    val locationPermissionLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.RequestMultiplePermissions(),
    ) { grants ->
        val granted = grants[Manifest.permission.ACCESS_FINE_LOCATION] == true ||
            grants[Manifest.permission.ACCESS_COARSE_LOCATION] == true
        if (granted) {
            viewModel.startLocationTracking()
        }
    }

    val takePictureLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.TakePicture(),
    ) { captured ->
        val uri = pendingCameraUri
        pendingCameraUri = null
        if (captured && uri != null) {
            viewModel.uploadProofPhoto(uri.toString())
        }
    }

    val pickPhotoLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.PickVisualMedia(),
    ) { uri ->
        if (uri != null) {
            viewModel.uploadProofPhoto(uri.toString())
        }
    }

    LaunchedEffect(viewModel) {
        viewModel.events.collect { event ->
            when (event) {
                is ActiveDeliveryEvent.DialPhone -> {
                    val dialIntent = Intent(
                        Intent.ACTION_DIAL,
                        Uri.parse("tel:${Uri.encode(event.phone)}"),
                    )
                    runCatching { context.startActivity(dialIntent) }
                }
            }
        }
    }

    val activeOrderId = uiState.activeOrder?.id
    LaunchedEffect(activeOrderId) {
        if (activeOrderId != null) {
            if (hasLocationPermission(context)) {
                viewModel.startLocationTracking()
            } else if (!locationPermissionRequested) {
                locationPermissionRequested = true
                locationPermissionLauncher.launch(
                    arrayOf(
                        Manifest.permission.ACCESS_FINE_LOCATION,
                        Manifest.permission.ACCESS_COARSE_LOCATION,
                    ),
                )
            }
        } else {
            viewModel.stopLocationTracking()
        }
    }

    DisposableEffect(lifecycleOwner, viewModel) {
        val observer = LifecycleEventObserver { _, event ->
            if (event == Lifecycle.Event.ON_RESUME) {
                if (!skippedInitialResume && viewModel.uiState.value.isLoading) {
                    skippedInitialResume = true
                } else {
                    skippedInitialResume = true
                    viewModel.refresh(silent = true)
                }
            }
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose {
            lifecycleOwner.lifecycle.removeObserver(observer)
            viewModel.stopLocationTracking()
        }
    }

    LaunchedEffect(activeOrderId) {
        if (activeOrderId != null) {
            while (true) {
                delay(ACTIVE_DELIVERY_RECONCILE_INTERVAL_MS)
                viewModel.refresh(silent = true)
            }
        }
    }

    if (showUnclaimDialog) {
        UnclaimDeliveryDialog(
            reason = unclaimReason,
            onReasonChange = { unclaimReason = it },
            onDismiss = { showUnclaimDialog = false },
            onConfirm = {
                showUnclaimDialog = false
                viewModel.unclaimDelivery(unclaimReason)
                unclaimReason = ""
            },
        )
    }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(ChowDashColors.CreamBackground),
    ) {
        ActiveDeliveryTopBar(order = uiState.activeOrder)

        PullToRefreshBox(
            isRefreshing = uiState.isRefreshing,
            onRefresh = { viewModel.refresh(silent = false) },
            modifier = Modifier
                .fillMaxWidth()
                .weight(1f),
        ) {
            when {
                uiState.isLoading && uiState.activeOrder == null -> {
                    Box(
                        modifier = Modifier.fillMaxSize(),
                        contentAlignment = Alignment.Center,
                    ) {
                        Column(
                            horizontalAlignment = Alignment.CenterHorizontally,
                            verticalArrangement = Arrangement.spacedBy(12.dp),
                        ) {
                            CircularProgressIndicator(color = ChowDashColors.EmberPrimary)
                            Text(
                                text = "Loading active delivery...",
                                style = MaterialTheme.typography.bodyMedium,
                                color = ChowDashColors.MutedInk,
                            )
                        }
                    }
                }

                else -> {
                    LazyColumn(
                        modifier = Modifier.fillMaxSize(),
                        contentPadding = PaddingValues(horizontal = 16.dp, vertical = 14.dp),
                        verticalArrangement = Arrangement.spacedBy(12.dp),
                    ) {
                        val errorMessage = uiState.errorMessage
                        if (errorMessage != null) {
                            item(key = "error_banner") {
                                ChowDashErrorBanner(
                                    message = errorMessage,
                                    onRetry = { viewModel.refresh(silent = false) },
                                )
                            }
                        }

                        val actionError = uiState.actionErrorMessage
                        if (actionError != null) {
                            item(key = "action_error_banner") {
                                DismissibleNoticeBanner(
                                    message = actionError,
                                    isError = true,
                                    onDismiss = viewModel::dismissActionError,
                                )
                            }
                        }

                        val cancellationNotice = uiState.cancellationNotice
                        if (cancellationNotice != null && uiState.activeOrder == null) {
                            item(key = "cancellation_notice") {
                                CancellationNoticeCard(
                                    message = cancellationNotice,
                                    onBackToJobs = {
                                        viewModel.dismissCancellationNotice()
                                        onNavigateToJobs()
                                    },
                                )
                            }
                        }

                        val summary = uiState.completedSummary
                        if (summary != null && uiState.activeOrder == null) {
                            item(key = "completed_summary") {
                                CompletedDeliveryCard(
                                    summary = summary,
                                    onBackToJobs = {
                                        viewModel.dismissCompletedSummary()
                                        onNavigateToJobs()
                                    },
                                )
                            }
                        }

                        val order = uiState.activeOrder
                        if (order == null) {
                            if (summary == null && cancellationNotice == null) {
                                item(key = "empty_active") {
                                    NoActiveDeliveryCard(onNavigateToJobs = onNavigateToJobs)
                                }
                            }
                        } else {
                            item(key = "delivery_map") {
                                ActiveDeliveryMapCard(
                                    vendorCoordinate = uiState.vendorCoordinate,
                                    dropoffCoordinate = uiState.dropoffCoordinate,
                                    riderCoordinate = uiState.riderCoordinate?.let {
                                        RiderMapPoint(it.lat, it.lng)
                                    },
                                    isLocationStreaming = uiState.isLocationStreaming,
                                    onOpenExternalMaps = {
                                        val target = uiState.dropoffCoordinate
                                            ?: uiState.vendorCoordinate
                                            ?: RiderMapPoint(ACADEMIC_CITY_LAT, ACADEMIC_CITY_LNG)
                                        val label = uiState.dropoffName ?: "ChowDash Drop-off"
                                        openExternalMaps(context, target.lat, target.lng, label)
                                    },
                                    onSimulateStep = if (BuildConfig.DEBUG) {
                                        viewModel::simulateCampusStep
                                    } else {
                                        null
                                    },
                                )
                            }

                            if (order.paymentMethod == PaymentMethod.COD) {
                                item(key = "cod_banner") {
                                    CodCollectCashBanner(totalPesewas = order.totalPesewas)
                                }
                            }

                            item(key = "route_details") {
                                PickupAndDropoffCard(
                                    order = order,
                                    vendorName = uiState.vendorName ?: "Vendor #${order.vendorId}",
                                    vendorAddressNotes = uiState.vendorAddressNotes,
                                    dropoffName = uiState.dropoffName ?: "Campus Drop-off",
                                    dropoffLandmark = uiState.dropoffLandmark,
                                )
                            }

                            item(key = "communication_row") {
                                CommunicationActionsRow(
                                    canChat = uiState.canChat,
                                    onCallCustomer = viewModel::callCustomer,
                                    onOpenChat = { onOpenChat(order.id, uiState.canChat) },
                                )
                            }

                            if (uiState.orderItems.isNotEmpty()) {
                                item(key = "order_items") {
                                    OrderItemsCard(items = uiState.orderItems)
                                }
                            }

                            item(key = "stage_actions") {
                                StageActionsSection(
                                    uiState = uiState,
                                    onUnclaimClick = { showUnclaimDialog = true },
                                    onMarkPickedUp = viewModel::markPickedUp,
                                    onTakePhoto = {
                                        runCatching {
                                            val proofsDir = File(context.cacheDir, "delivery_proofs").apply {
                                                mkdirs()
                                            }
                                            val photoFile = File(
                                                proofsDir,
                                                "proof_${System.currentTimeMillis()}.jpg",
                                            )
                                            val contentUri = FileProvider.getUriForFile(
                                                context,
                                                "${context.packageName}.fileprovider",
                                                photoFile,
                                            )
                                            pendingCameraUri = contentUri
                                            takePictureLauncher.launch(contentUri)
                                        }.onFailure {
                                            pendingCameraUri = null
                                            viewModel.onPhotoCaptureError(
                                                "Camera unavailable — tap Choose Photo instead.",
                                            )
                                        }
                                    },
                                    onChoosePhoto = {
                                        pickPhotoLauncher.launch(
                                            PickVisualMediaRequest(
                                                ActivityResultContracts.PickVisualMedia.ImageOnly,
                                            ),
                                        )
                                    },
                                    onPinChange = viewModel::onPinChange,
                                    onConfirmDelivery = viewModel::confirmDelivery,
                                )
                            }
                        }
                    }
                }
            }
        }
    }
}

private fun hasLocationPermission(context: Context): Boolean {
    val fine = ContextCompat.checkSelfPermission(
        context,
        Manifest.permission.ACCESS_FINE_LOCATION,
    ) == PackageManager.PERMISSION_GRANTED
    val coarse = ContextCompat.checkSelfPermission(
        context,
        Manifest.permission.ACCESS_COARSE_LOCATION,
    ) == PackageManager.PERMISSION_GRANTED
    return fine || coarse
}

private fun openExternalMaps(
    context: Context,
    lat: Double,
    lng: Double,
    label: String,
) {
    val encodedLabel = Uri.encode(label)
    val geoUri = Uri.parse("geo:$lat,$lng?q=$lat,$lng($encodedLabel)")
    val intent = Intent(Intent.ACTION_VIEW, geoUri)
    runCatching { context.startActivity(intent) }
}

@Composable
private fun ActiveDeliveryTopBar(order: Order?) {
    Surface(
        color = ChowDashColors.CardSurface,
        shadowElevation = 2.dp,
        modifier = Modifier.fillMaxWidth(),
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 16.dp, vertical = 14.dp),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                Text(
                    text = "Active Delivery",
                    style = MaterialTheme.typography.titleLarge,
                    color = ChowDashColors.EspressoInk,
                    fontWeight = FontWeight.Bold,
                )
                Text(
                    text = order?.orderCode ?: "No job currently assigned",
                    style = MaterialTheme.typography.bodySmall,
                    color = ChowDashColors.MutedInk,
                )
            }

            if (order != null) {
                StatusPillBadge(
                    text = formatDeliveryStatusLabel(order.status),
                    containerColor = when (order.status) {
                        OrderStatus.PICKED_UP -> ChowDashColors.EmberPrimary.copy(alpha = 0.16f)
                        OrderStatus.READY_FOR_PICKUP -> ChowDashColors.SuccessGreen.copy(alpha = 0.16f)
                        else -> ChowDashColors.AmberBadgeBg
                    },
                    contentColor = when (order.status) {
                        OrderStatus.PICKED_UP -> ChowDashColors.EmberPrimary
                        OrderStatus.READY_FOR_PICKUP -> ChowDashColors.SuccessGreen
                        else -> ChowDashColors.EspressoInk
                    },
                )
            }
        }
    }
}

@Composable
private fun ActiveDeliveryMapCard(
    vendorCoordinate: RiderMapPoint?,
    dropoffCoordinate: RiderMapPoint?,
    riderCoordinate: RiderMapPoint?,
    isLocationStreaming: Boolean,
    onOpenExternalMaps: () -> Unit,
    onSimulateStep: (() -> Unit)?,
) {
    Surface(
        shape = ChowDashShapeTokens.Card,
        color = ChowDashColors.CardSurface,
        border = BorderStroke(1.dp, ChowDashColors.CreamSurfaceVariant),
        modifier = Modifier.fillMaxWidth(),
    ) {
        Column(modifier = Modifier.fillMaxWidth()) {
            RiderDeliveryMap(
                vendorCoordinate = vendorCoordinate,
                dropoffCoordinate = dropoffCoordinate,
                riderCoordinate = riderCoordinate,
                modifier = Modifier
                    .fillMaxWidth()
                    .height(220.dp),
            )
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 12.dp, vertical = 10.dp),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                ) {
                    Icon(
                        imageVector = Icons.Outlined.GpsFixed,
                        contentDescription = null,
                        tint = if (isLocationStreaming || riderCoordinate != null) {
                            ChowDashColors.SuccessGreen
                        } else {
                            ChowDashColors.MutedInk
                        },
                        modifier = Modifier.size(16.dp),
                    )
                    Text(
                        text = if (isLocationStreaming) "Live GPS streaming" else "Campus map",
                        style = MaterialTheme.typography.labelMedium,
                        color = ChowDashColors.EspressoInk,
                        fontWeight = FontWeight.Medium,
                    )
                }

                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    if (onSimulateStep != null) {
                        OutlinedButton(
                            onClick = onSimulateStep,
                            shape = ChowDashShapeTokens.Pill,
                            contentPadding = PaddingValues(horizontal = 10.dp, vertical = 6.dp),
                        ) {
                            Text(
                                text = "Simulate Move (Debug)",
                                style = MaterialTheme.typography.labelSmall,
                                color = ChowDashColors.EmberPrimary,
                            )
                        }
                    }
                    OutlinedButton(
                        onClick = onOpenExternalMaps,
                        shape = ChowDashShapeTokens.Pill,
                        contentPadding = PaddingValues(horizontal = 10.dp, vertical = 6.dp),
                    ) {
                        Icon(
                            imageVector = Icons.Outlined.Map,
                            contentDescription = null,
                            modifier = Modifier.size(16.dp),
                            tint = ChowDashColors.EspressoInk,
                        )
                        Spacer(modifier = Modifier.width(4.dp))
                        Text(
                            text = "Open in Maps",
                            style = MaterialTheme.typography.labelSmall,
                            color = ChowDashColors.EspressoInk,
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun CodCollectCashBanner(totalPesewas: Int) {
    Surface(
        shape = ChowDashShapeTokens.Card,
        color = ChowDashColors.AmberBadgeBg,
        border = BorderStroke(1.dp, ChowDashColors.EmberPrimary.copy(alpha = 0.45f)),
        modifier = Modifier.fillMaxWidth(),
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(14.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            Icon(
                imageVector = Icons.Outlined.Payments,
                contentDescription = null,
                tint = ChowDashColors.EmberDark,
                modifier = Modifier.size(22.dp),
            )
            Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                Text(
                    text = "Collect ${formatPesewas(totalPesewas)} Cash",
                    style = MaterialTheme.typography.titleSmall,
                    color = ChowDashColors.EspressoInk,
                    fontWeight = FontWeight.Bold,
                )
                Text(
                    text = "Cash on Delivery — verify cash before confirming handoff.",
                    style = MaterialTheme.typography.bodySmall,
                    color = ChowDashColors.EspressoInk,
                )
            }
        }
    }
}

@Composable
private fun PickupAndDropoffCard(
    order: Order,
    vendorName: String,
    vendorAddressNotes: String?,
    dropoffName: String,
    dropoffLandmark: String?,
) {
    Surface(
        shape = ChowDashShapeTokens.Card,
        color = ChowDashColors.CardSurface,
        border = BorderStroke(1.dp, ChowDashColors.CreamSurfaceVariant),
        modifier = Modifier.fillMaxWidth(),
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text(
                    text = "Delivery Route",
                    style = MaterialTheme.typography.titleMedium,
                    color = ChowDashColors.EspressoInk,
                    fontWeight = FontWeight.Bold,
                )
                Text(
                    text = "Payout ${formatPesewas(order.riderPayoutPesewas)}",
                    style = MaterialTheme.typography.labelLarge,
                    color = ChowDashColors.EmberPrimary,
                    fontWeight = FontWeight.Bold,
                )
            }

            HorizontalDivider(color = ChowDashColors.CreamSurfaceVariant)

            Row(
                horizontalArrangement = Arrangement.spacedBy(10.dp),
                verticalAlignment = Alignment.Top,
            ) {
                Icon(
                    imageVector = Icons.Outlined.Storefront,
                    contentDescription = null,
                    tint = ChowDashColors.EmberPrimary,
                    modifier = Modifier.size(20.dp),
                )
                Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                    Text(
                        text = "Pickup: $vendorName",
                        style = MaterialTheme.typography.bodyMedium,
                        color = ChowDashColors.EspressoInk,
                        fontWeight = FontWeight.SemiBold,
                    )
                    if (!vendorAddressNotes.isNullOrBlank()) {
                        Text(
                            text = vendorAddressNotes,
                            style = MaterialTheme.typography.bodySmall,
                            color = ChowDashColors.MutedInk,
                        )
                    }
                }
            }

            Row(
                horizontalArrangement = Arrangement.spacedBy(10.dp),
                verticalAlignment = Alignment.Top,
            ) {
                Icon(
                    imageVector = Icons.Outlined.LocationOn,
                    contentDescription = null,
                    tint = ChowDashColors.SuccessGreen,
                    modifier = Modifier.size(20.dp),
                )
                Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                    Text(
                        text = "Drop-off: $dropoffName",
                        style = MaterialTheme.typography.bodyMedium,
                        color = ChowDashColors.EspressoInk,
                        fontWeight = FontWeight.SemiBold,
                    )
                    if (!dropoffLandmark.isNullOrBlank()) {
                        Text(
                            text = dropoffLandmark,
                            style = MaterialTheme.typography.bodySmall,
                            color = ChowDashColors.MutedInk,
                        )
                    }
                    if (!order.deliveryNotes.isNullOrBlank() && order.deliveryNotes != dropoffLandmark) {
                        Text(
                            text = "Note: ${order.deliveryNotes}",
                            style = MaterialTheme.typography.bodySmall,
                            color = ChowDashColors.MutedInk,
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun CommunicationActionsRow(
    canChat: Boolean,
    onCallCustomer: () -> Unit,
    onOpenChat: () -> Unit,
) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        OutlinedButton(
            onClick = onCallCustomer,
            shape = ChowDashShapeTokens.Pill,
            modifier = Modifier
                .weight(1f)
                .defaultMinSize(minHeight = 48.dp),
        ) {
            Icon(
                imageVector = Icons.Outlined.Phone,
                contentDescription = null,
                tint = ChowDashColors.EspressoInk,
                modifier = Modifier.size(18.dp),
            )
            Spacer(modifier = Modifier.width(6.dp))
            Text(
                text = "Call Customer",
                color = ChowDashColors.EspressoInk,
                fontWeight = FontWeight.SemiBold,
            )
        }

        OutlinedButton(
            onClick = onOpenChat,
            shape = ChowDashShapeTokens.Pill,
            modifier = Modifier
                .weight(1f)
                .defaultMinSize(minHeight = 48.dp),
        ) {
            Icon(
                imageVector = Icons.AutoMirrored.Outlined.Chat,
                contentDescription = null,
                tint = ChowDashColors.EmberPrimary,
                modifier = Modifier.size(18.dp),
            )
            Spacer(modifier = Modifier.width(6.dp))
            Text(
                text = if (canChat) "Chat" else "Chat (View)",
                color = ChowDashColors.EmberPrimary,
                fontWeight = FontWeight.SemiBold,
            )
        }
    }
}

@Composable
private fun OrderItemsCard(items: List<OrderItemWithOptions>) {
    Surface(
        shape = ChowDashShapeTokens.Card,
        color = ChowDashColors.CardSurface,
        border = BorderStroke(1.dp, ChowDashColors.CreamSurfaceVariant),
        modifier = Modifier.fillMaxWidth(),
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            Text(
                text = "Order Items (${items.sumOf { it.item.quantity }})",
                style = MaterialTheme.typography.titleSmall,
                color = ChowDashColors.EspressoInk,
                fontWeight = FontWeight.Bold,
            )
            HorizontalDivider(color = ChowDashColors.CreamSurfaceVariant)
            items.forEach { entry ->
                Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                    Text(
                        text = "${entry.item.quantity}x ${entry.item.itemName}",
                        style = MaterialTheme.typography.bodyMedium,
                        color = ChowDashColors.EspressoInk,
                        fontWeight = FontWeight.Medium,
                    )
                    if (entry.options.isNotEmpty()) {
                        Text(
                            text = entry.options.joinToString(", ") { it.optionName },
                            style = MaterialTheme.typography.bodySmall,
                            color = ChowDashColors.MutedInk,
                        )
                    }
                    if (!entry.item.specialInstructions.isNullOrBlank()) {
                        Text(
                            text = "Note: ${entry.item.specialInstructions}",
                            style = MaterialTheme.typography.bodySmall,
                            color = ChowDashColors.MutedInk,
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun StageActionsSection(
    uiState: ActiveDeliveryUiState,
    onUnclaimClick: () -> Unit,
    onMarkPickedUp: () -> Unit,
    onTakePhoto: () -> Unit,
    onChoosePhoto: () -> Unit,
    onPinChange: (String) -> Unit,
    onConfirmDelivery: () -> Unit,
) {
    val order = uiState.activeOrder ?: return

    Surface(
        shape = ChowDashShapeTokens.Card,
        color = ChowDashColors.CardSurface,
        border = BorderStroke(1.dp, ChowDashColors.CreamSurfaceVariant),
        modifier = Modifier.fillMaxWidth(),
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            when (order.status) {
                OrderStatus.PLACED, OrderStatus.ACCEPTED -> {
                    Text(
                        text = "Waiting for vendor to finish preparing...",
                        style = MaterialTheme.typography.titleSmall,
                        color = ChowDashColors.EspressoInk,
                        fontWeight = FontWeight.Bold,
                    )
                    Text(
                        text = "This order was pre-assigned to you. Pickup and chat will open once the vendor starts preparing it.",
                        style = MaterialTheme.typography.bodySmall,
                        color = ChowDashColors.MutedInk,
                    )
                }

                OrderStatus.PREPARING -> {
                    Text(
                        text = "Vendor is preparing order",
                        style = MaterialTheme.typography.titleSmall,
                        color = ChowDashColors.EspressoInk,
                        fontWeight = FontWeight.Bold,
                    )
                    Text(
                        text = "Head toward the vendor pickup point. You can mark it picked up once it is ready.",
                        style = MaterialTheme.typography.bodySmall,
                        color = ChowDashColors.MutedInk,
                    )
                    OutlinedButton(
                        onClick = onUnclaimClick,
                        enabled = !uiState.isActionInFlight,
                        shape = ChowDashShapeTokens.Pill,
                        modifier = Modifier
                            .fillMaxWidth()
                            .defaultMinSize(minHeight = 48.dp),
                    ) {
                        Text(
                            text = "Unclaim Delivery",
                            color = ChowDashColors.ErrorRed,
                            fontWeight = FontWeight.SemiBold,
                        )
                    }
                }

                OrderStatus.READY_FOR_PICKUP -> {
                    Text(
                        text = "Ready for Pickup",
                        style = MaterialTheme.typography.titleSmall,
                        color = ChowDashColors.SuccessGreen,
                        fontWeight = FontWeight.Bold,
                    )
                    ChowDashPrimaryButton(
                        text = "Mark Picked Up",
                        onClick = onMarkPickedUp,
                        loading = uiState.isActionInFlight,
                        enabled = !uiState.isActionInFlight,
                        modifier = Modifier.fillMaxWidth(),
                    )
                    OutlinedButton(
                        onClick = onUnclaimClick,
                        enabled = !uiState.isActionInFlight,
                        shape = ChowDashShapeTokens.Pill,
                        modifier = Modifier
                            .fillMaxWidth()
                            .defaultMinSize(minHeight = 48.dp),
                    ) {
                        Text(
                            text = "Unclaim Delivery",
                            color = ChowDashColors.ErrorRed,
                            fontWeight = FontWeight.SemiBold,
                        )
                    }
                }

                OrderStatus.PICKED_UP -> {
                    CompleteDeliveryCardContent(
                        uiState = uiState,
                        onTakePhoto = onTakePhoto,
                        onChoosePhoto = onChoosePhoto,
                        onPinChange = onPinChange,
                        onConfirmDelivery = onConfirmDelivery,
                    )
                }

                else -> Unit
            }
        }
    }
}

@Composable
private fun CompleteDeliveryCardContent(
    uiState: ActiveDeliveryUiState,
    onTakePhoto: () -> Unit,
    onChoosePhoto: () -> Unit,
    onPinChange: (String) -> Unit,
    onConfirmDelivery: () -> Unit,
) {
    Text(
        text = "Complete Delivery",
        style = MaterialTheme.typography.titleMedium,
        color = ChowDashColors.EspressoInk,
        fontWeight = FontWeight.Bold,
    )
    Text(
        text = "1. Upload a proof-of-delivery photo, then 2. enter the customer's 4-digit delivery PIN.",
        style = MaterialTheme.typography.bodySmall,
        color = ChowDashColors.MutedInk,
    )

    // Proof Photo Section
    if (!uiState.localPhotoUri.isNullOrBlank()) {
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .height(160.dp)
                .clip(ChowDashShapeTokens.Card),
        ) {
            AsyncImage(
                model = uiState.localPhotoUri,
                contentDescription = "Proof of delivery photo",
                contentScale = ContentScale.Crop,
                modifier = Modifier.fillMaxSize(),
            )
            if (uiState.uploadedPhotoPath != null) {
                Surface(
                    shape = ChowDashShapeTokens.Pill,
                    color = ChowDashColors.SuccessGreen,
                    modifier = Modifier
                        .align(Alignment.TopEnd)
                        .padding(8.dp),
                ) {
                    Row(
                        modifier = Modifier.padding(horizontal = 10.dp, vertical = 4.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(4.dp),
                    ) {
                        Icon(
                            imageVector = Icons.Outlined.CheckCircle,
                            contentDescription = null,
                            tint = Color.White,
                            modifier = Modifier.size(14.dp),
                        )
                        Text(
                            text = "Uploaded",
                            style = MaterialTheme.typography.labelSmall,
                            color = Color.White,
                            fontWeight = FontWeight.Bold,
                        )
                    }
                }
            }
        }
    }

    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        OutlinedButton(
            onClick = onTakePhoto,
            enabled = !uiState.isUploadingPhoto && !uiState.isActionInFlight,
            shape = ChowDashShapeTokens.Pill,
            modifier = Modifier
                .weight(1f)
                .defaultMinSize(minHeight = 48.dp),
        ) {
            Icon(
                imageVector = Icons.Outlined.CameraAlt,
                contentDescription = null,
                tint = ChowDashColors.EmberPrimary,
                modifier = Modifier.size(18.dp),
            )
            Spacer(modifier = Modifier.width(6.dp))
            Text(
                text = "Take Photo",
                color = ChowDashColors.EmberPrimary,
                fontWeight = FontWeight.SemiBold,
            )
        }

        OutlinedButton(
            onClick = onChoosePhoto,
            enabled = !uiState.isUploadingPhoto && !uiState.isActionInFlight,
            shape = ChowDashShapeTokens.Pill,
            modifier = Modifier
                .weight(1f)
                .defaultMinSize(minHeight = 48.dp),
        ) {
            Icon(
                imageVector = Icons.Outlined.PhotoLibrary,
                contentDescription = null,
                tint = ChowDashColors.EspressoInk,
                modifier = Modifier.size(18.dp),
            )
            Spacer(modifier = Modifier.width(6.dp))
            Text(
                text = "Choose Photo",
                color = ChowDashColors.EspressoInk,
                fontWeight = FontWeight.SemiBold,
            )
        }
    }

    if (uiState.isUploadingPhoto) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            CircularProgressIndicator(
                modifier = Modifier.size(16.dp),
                strokeWidth = 2.dp,
                color = ChowDashColors.EmberPrimary,
            )
            Text(
                text = "Compressing & uploading proof photo...",
                style = MaterialTheme.typography.bodySmall,
                color = ChowDashColors.MutedInk,
            )
        }
    }

    // 4-Digit Customer PIN Input
    OutlinedTextField(
        value = uiState.pinInput,
        onValueChange = onPinChange,
        label = { Text("4-Digit Customer PIN") },
        placeholder = { Text("e.g. 4821") },
        singleLine = true,
        enabled = !uiState.isPinLocked && !uiState.isActionInFlight,
        isError = uiState.pinError != null,
        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
        shape = ChowDashShapeTokens.Card,
        modifier = Modifier.fillMaxWidth(),
    )

    if (!uiState.pinError.isNullOrBlank()) {
        Text(
            text = uiState.pinError,
            style = MaterialTheme.typography.bodySmall,
            color = ChowDashColors.ErrorRed,
            fontWeight = FontWeight.Medium,
        )
    }

    Button(
        onClick = onConfirmDelivery,
        enabled = uiState.canConfirmDelivery,
        shape = ChowDashShapeTokens.Pill,
        colors = ButtonDefaults.buttonColors(
            containerColor = ChowDashColors.EmberPrimary,
            contentColor = Color.White,
            disabledContainerColor = ChowDashColors.CreamSurfaceVariant,
            disabledContentColor = ChowDashColors.MutedInk,
        ),
        modifier = Modifier
            .fillMaxWidth()
            .defaultMinSize(minHeight = 50.dp),
    ) {
        if (uiState.isActionInFlight) {
            CircularProgressIndicator(
                modifier = Modifier.size(18.dp),
                strokeWidth = 2.dp,
                color = Color.White,
            )
            Spacer(modifier = Modifier.width(8.dp))
        }
        Text(
            text = if (uiState.isPinLocked) "PIN Locked — Contact Admin" else "Confirm Delivery",
            style = MaterialTheme.typography.labelLarge,
            fontWeight = FontWeight.Bold,
        )
    }
}

@Composable
private fun UnclaimDeliveryDialog(
    reason: String,
    onReasonChange: (String) -> Unit,
    onDismiss: () -> Unit,
    onConfirm: () -> Unit,
) {
    AlertDialog(
        onDismissRequest = onDismiss,
        title = {
            Text(
                text = "Unclaim Delivery?",
                fontWeight = FontWeight.Bold,
                color = ChowDashColors.EspressoInk,
            )
        },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Text(
                    text = "This returns the delivery to the open campus pool so another rider can pick it up.",
                    style = MaterialTheme.typography.bodySmall,
                    color = ChowDashColors.MutedInk,
                )
                OutlinedTextField(
                    value = reason,
                    onValueChange = onReasonChange,
                    label = { Text("Reason (optional)") },
                    singleLine = false,
                    maxLines = 3,
                    shape = ChowDashShapeTokens.Card,
                    modifier = Modifier.fillMaxWidth(),
                )
            }
        },
        confirmButton = {
            Button(
                onClick = onConfirm,
                shape = ChowDashShapeTokens.Pill,
                colors = ButtonDefaults.buttonColors(
                    containerColor = ChowDashColors.ErrorRed,
                    contentColor = Color.White,
                ),
            ) {
                Text("Unclaim")
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) {
                Text("Cancel", color = ChowDashColors.EspressoInk)
            }
        },
    )
}

@Composable
private fun DismissibleNoticeBanner(
    message: String,
    isError: Boolean,
    onDismiss: () -> Unit,
) {
    val bgColor = if (isError) ChowDashColors.ErrorRed.copy(alpha = 0.10f) else ChowDashColors.AmberBadgeBg
    val borderColor = if (isError) ChowDashColors.ErrorRed.copy(alpha = 0.4f) else ChowDashColors.EmberPrimary.copy(alpha = 0.35f)
    val textColor = if (isError) ChowDashColors.ErrorRed else ChowDashColors.EspressoInk

    Surface(
        shape = ChowDashShapeTokens.Card,
        color = bgColor,
        border = BorderStroke(1.dp, borderColor),
        modifier = Modifier.fillMaxWidth(),
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(start = 14.dp, top = 8.dp, bottom = 8.dp, end = 6.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween,
        ) {
            Text(
                text = message,
                style = MaterialTheme.typography.bodySmall,
                color = textColor,
                fontWeight = FontWeight.Medium,
                modifier = Modifier.weight(1f),
            )
            IconButton(onClick = onDismiss) {
                Icon(
                    imageVector = Icons.Outlined.Close,
                    contentDescription = "Dismiss",
                    tint = textColor,
                    modifier = Modifier.size(18.dp),
                )
            }
        }
    }
}

@Composable
private fun CancellationNoticeCard(
    message: String,
    onBackToJobs: () -> Unit,
) {
    Surface(
        shape = ChowDashShapeTokens.Card,
        color = ChowDashColors.AmberBadgeBg,
        border = BorderStroke(1.dp, ChowDashColors.EmberPrimary.copy(alpha = 0.45f)),
        modifier = Modifier.fillMaxWidth(),
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(20.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            Icon(
                imageVector = Icons.Outlined.WarningAmber,
                contentDescription = null,
                tint = ChowDashColors.EmberDark,
                modifier = Modifier.size(36.dp),
            )
            Text(
                text = message,
                style = MaterialTheme.typography.titleMedium,
                color = ChowDashColors.EspressoInk,
                fontWeight = FontWeight.Bold,
            )
            Text(
                text = "Your active delivery slot is now clear. You can claim another campus order.",
                style = MaterialTheme.typography.bodySmall,
                color = ChowDashColors.MutedInk,
            )
            ChowDashPrimaryButton(
                text = "Back to Available Jobs",
                onClick = onBackToJobs,
                modifier = Modifier.fillMaxWidth(),
            )
        }
    }
}

@Composable
private fun CompletedDeliveryCard(
    summary: CompletedDeliverySummary,
    onBackToJobs: () -> Unit,
) {
    Surface(
        shape = ChowDashShapeTokens.Card,
        color = ChowDashColors.CardSurface,
        border = BorderStroke(1.dp, ChowDashColors.SuccessGreen.copy(alpha = 0.45f)),
        modifier = Modifier.fillMaxWidth(),
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(20.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            Icon(
                imageVector = Icons.Outlined.CheckCircle,
                contentDescription = null,
                tint = ChowDashColors.SuccessGreen,
                modifier = Modifier.size(44.dp),
            )
            Text(
                text = "Delivery Completed!",
                style = MaterialTheme.typography.titleLarge,
                color = ChowDashColors.EspressoInk,
                fontWeight = FontWeight.Bold,
            )
            Text(
                text = summary.orderCode,
                style = MaterialTheme.typography.labelLarge,
                color = ChowDashColors.MutedInk,
            )
            HorizontalDivider(color = ChowDashColors.CreamSurfaceVariant)
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
            ) {
                Text(
                    text = "Rider Payout Earned",
                    style = MaterialTheme.typography.bodyMedium,
                    color = ChowDashColors.MutedInk,
                )
                Text(
                    text = formatPesewas(summary.earnedPayoutPesewas),
                    style = MaterialTheme.typography.titleSmall,
                    color = ChowDashColors.SuccessGreen,
                    fontWeight = FontWeight.Bold,
                )
            }
            if (summary.codCollectedPesewas != null) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                ) {
                    Text(
                        text = "COD Cash Collected",
                        style = MaterialTheme.typography.bodyMedium,
                        color = ChowDashColors.MutedInk,
                    )
                    Text(
                        text = formatPesewas(summary.codCollectedPesewas),
                        style = MaterialTheme.typography.titleSmall,
                        color = ChowDashColors.EmberPrimary,
                        fontWeight = FontWeight.Bold,
                    )
                }
            }
            Spacer(modifier = Modifier.height(4.dp))
            ChowDashPrimaryButton(
                text = "Find Next Delivery",
                onClick = onBackToJobs,
                modifier = Modifier.fillMaxWidth(),
            )
        }
    }
}

@Composable
private fun NoActiveDeliveryCard(onNavigateToJobs: () -> Unit) {
    Surface(
        shape = ChowDashShapeTokens.Card,
        color = ChowDashColors.CardSurface,
        border = BorderStroke(1.dp, ChowDashColors.CreamSurfaceVariant),
        modifier = Modifier.fillMaxWidth(),
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(24.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Icon(
                imageVector = Icons.Outlined.DeliveryDining,
                contentDescription = null,
                tint = ChowDashColors.EmberPrimary,
                modifier = Modifier.size(44.dp),
            )
            Text(
                text = "No active delivery",
                style = MaterialTheme.typography.titleMedium,
                color = ChowDashColors.EspressoInk,
                fontWeight = FontWeight.Bold,
            )
            Text(
                text = "Go online in the Jobs tab to claim an open campus delivery.",
                style = MaterialTheme.typography.bodyMedium,
                color = ChowDashColors.MutedInk,
            )
            ChowDashPrimaryButton(
                text = "Browse Available Jobs",
                onClick = onNavigateToJobs,
                modifier = Modifier.fillMaxWidth(),
            )
        }
    }
}

private fun formatDeliveryStatusLabel(status: OrderStatus): String = when (status) {
    OrderStatus.PLACED -> "Placed"
    OrderStatus.ACCEPTED -> "Accepted"
    OrderStatus.PREPARING -> "Preparing"
    OrderStatus.READY_FOR_PICKUP -> "Ready for Pickup"
    OrderStatus.PICKED_UP -> "Picked Up"
    OrderStatus.DELIVERED -> "Delivered"
    OrderStatus.CANCELLED -> "Cancelled"
    OrderStatus.PENDING_PAYMENT -> "Pending Payment"
    OrderStatus.PAYMENT_FAILED -> "Payment Failed"
}
