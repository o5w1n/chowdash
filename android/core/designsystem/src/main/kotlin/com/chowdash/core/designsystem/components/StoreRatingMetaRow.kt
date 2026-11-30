package com.chowdash.core.designsystem.components

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.size
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Star
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.chowdash.core.designsystem.theme.ChowDashColors
import java.util.Locale

@Composable
fun StoreRatingMetaRow(
    ratingAvg: Double,
    ratingCount: Int,
    prepMin: Int,
    prepMax: Int,
    feeLabel: String,
    modifier: Modifier = Modifier,
) {
    val ratingText = if (ratingCount > 0) {
        String.format(Locale.US, "%.1f (%d)", ratingAvg, ratingCount)
    } else {
        "New"
    }

    Row(
        modifier = modifier,
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(4.dp),
    ) {
        Icon(
            imageVector = Icons.Rounded.Star,
            contentDescription = null,
            tint = ChowDashColors.EmberPrimary,
            modifier = Modifier.size(15.dp),
        )
        Text(
            text = ratingText,
            style = MaterialTheme.typography.bodySmall,
            fontWeight = FontWeight.SemiBold,
            color = ChowDashColors.EspressoInk,
            maxLines = 1,
        )
        Text(
            text = "·",
            style = MaterialTheme.typography.bodySmall,
            color = ChowDashColors.MutedInk,
        )
        Text(
            text = "$prepMin–$prepMax min",
            style = MaterialTheme.typography.bodySmall,
            color = ChowDashColors.MutedInk,
            maxLines = 1,
        )
        Text(
            text = "·",
            style = MaterialTheme.typography.bodySmall,
            color = ChowDashColors.MutedInk,
        )
        Text(
            text = feeLabel,
            style = MaterialTheme.typography.bodySmall,
            fontWeight = FontWeight.Medium,
            color = ChowDashColors.MutedInk,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
    }
}
