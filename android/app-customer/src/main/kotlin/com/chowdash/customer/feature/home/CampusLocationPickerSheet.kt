package com.chowdash.customer.feature.home

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.outlined.LocationOn
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.chowdash.core.designsystem.components.StatusPillBadge
import com.chowdash.core.designsystem.theme.ChowDashColors
import com.chowdash.core.designsystem.theme.ChowDashShapeTokens
import com.chowdash.core.model.CampusLocation
import com.chowdash.core.model.DeliveryZone
import com.chowdash.core.model.FulfillmentMode
import com.chowdash.core.model.formatPesewas

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun CampusLocationPickerSheet(
    zones: List<DeliveryZone>,
    locationsByZone: Map<DeliveryZone, List<CampusLocation>>,
    selectedLocationId: Long?,
    fulfillmentMode: FulfillmentMode,
    onSelectLocation: (CampusLocation) -> Unit,
    onDismiss: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)

    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = sheetState,
        modifier = modifier,
        shape = ChowDashShapeTokens.BottomSheet,
        containerColor = ChowDashColors.CreamBackground,
        contentColor = ChowDashColors.EspressoInk,
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .navigationBarsPadding(),
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 20.dp),
                verticalArrangement = Arrangement.spacedBy(4.dp),
            ) {
                Text(
                    text = "Choose campus drop-off point",
                    style = MaterialTheme.typography.titleLarge,
                    fontWeight = FontWeight.Bold,
                    color = ChowDashColors.EspressoInk,
                )
                Text(
                    text = if (fulfillmentMode == FulfillmentMode.PICKUP) {
                        "Pickup mode active — no delivery fee applies."
                    } else {
                        "Delivery fee is set by your selected campus zone."
                    },
                    style = MaterialTheme.typography.bodyMedium,
                    color = ChowDashColors.MutedInk,
                )
            }

            Spacer(modifier = Modifier.height(12.dp))

            if (locationsByZone.isEmpty()) {
                Surface(
                    shape = ChowDashShapeTokens.Card,
                    color = ChowDashColors.CardSurface,
                    border = BorderStroke(1.dp, ChowDashColors.CreamSurfaceVariant),
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 20.dp, vertical = 12.dp),
                ) {
                    Text(
                        text = "No active campus locations available right now.",
                        style = MaterialTheme.typography.bodyMedium,
                        color = ChowDashColors.MutedInk,
                        modifier = Modifier.padding(16.dp),
                    )
                }
            } else {
                LazyColumn(
                    modifier = Modifier.fillMaxWidth(),
                    contentPadding = PaddingValues(horizontal = 20.dp, vertical = 8.dp),
                    verticalArrangement = Arrangement.spacedBy(10.dp),
                ) {
                    zones.forEach { zone ->
                        val zoneLocations = locationsByZone[zone].orEmpty()
                        if (zoneLocations.isNotEmpty()) {
                            item(key = "zone_${zone.id}") {
                                ZoneHeaderRow(
                                    zone = zone,
                                    fulfillmentMode = fulfillmentMode,
                                )
                            }
                            items(
                                items = zoneLocations,
                                key = { location -> location.id },
                            ) { location ->
                                CampusLocationRow(
                                    location = location,
                                    isSelected = location.id == selectedLocationId,
                                    onClick = { onSelectLocation(location) },
                                )
                            }
                            item(key = "spacer_${zone.id}") {
                                Spacer(modifier = Modifier.height(4.dp))
                            }
                        }
                    }
                }
            }

            Spacer(modifier = Modifier.height(12.dp))
        }
    }
}

@Composable
private fun ZoneHeaderRow(
    zone: DeliveryZone,
    fulfillmentMode: FulfillmentMode,
) {
    val isFree = fulfillmentMode == FulfillmentMode.PICKUP || zone.deliveryFeePesewas == 0
    val feeLabel = if (isFree) "Free" else formatPesewas(zone.deliveryFeePesewas)

    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(top = 6.dp, bottom = 2.dp),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(
            text = zone.name,
            style = MaterialTheme.typography.titleSmall,
            fontWeight = FontWeight.Bold,
            color = ChowDashColors.EspressoInk,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.weight(1f),
        )
        StatusPillBadge(
            text = feeLabel,
            containerColor = if (isFree) {
                ChowDashColors.SuccessGreen.copy(alpha = 0.14f)
            } else {
                ChowDashColors.AmberBadgeBg
            },
            contentColor = if (isFree) {
                ChowDashColors.SuccessGreen
            } else {
                ChowDashColors.EspressoInk
            },
        )
    }
}

@Composable
private fun CampusLocationRow(
    location: CampusLocation,
    isSelected: Boolean,
    onClick: () -> Unit,
) {
    Surface(
        onClick = onClick,
        shape = ChowDashShapeTokens.Card,
        color = ChowDashColors.CardSurface,
        border = BorderStroke(
            width = if (isSelected) 1.5.dp else 1.dp,
            color = if (isSelected) ChowDashColors.EmberPrimary else ChowDashColors.CreamSurfaceVariant,
        ),
        modifier = Modifier
            .fillMaxWidth()
            .defaultMinSize(minHeight = 56.dp),
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 14.dp, vertical = 12.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Icon(
                imageVector = Icons.Outlined.LocationOn,
                contentDescription = null,
                tint = if (isSelected) ChowDashColors.EmberPrimary else ChowDashColors.MutedInk,
                modifier = Modifier.size(20.dp),
            )
            Column(
                modifier = Modifier.weight(1f),
                verticalArrangement = Arrangement.spacedBy(2.dp),
            ) {
                Text(
                    text = location.name,
                    style = MaterialTheme.typography.bodyLarge,
                    fontWeight = if (isSelected) FontWeight.Bold else FontWeight.Medium,
                    color = ChowDashColors.EspressoInk,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                val landmark = location.landmarkNotes?.takeIf { it.isNotBlank() }
                if (landmark != null) {
                    Text(
                        text = landmark,
                        style = MaterialTheme.typography.bodySmall,
                        color = ChowDashColors.MutedInk,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
            }
            if (isSelected) {
                Icon(
                    imageVector = Icons.Filled.CheckCircle,
                    contentDescription = "Selected location",
                    tint = ChowDashColors.EmberPrimary,
                    modifier = Modifier.size(22.dp),
                )
            }
        }
    }
}
