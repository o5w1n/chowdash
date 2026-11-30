package com.chowdash.customer.feature.orders

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Star
import androidx.compose.material.icons.rounded.StarOutline
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.chowdash.core.designsystem.components.ChowDashErrorBanner
import com.chowdash.core.designsystem.components.ChowDashPrimaryButton
import com.chowdash.core.designsystem.components.StatusPillBadge
import com.chowdash.core.designsystem.theme.ChowDashColors

private const val MAX_REVIEW_COMMENT_LENGTH = 300

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ReviewSheet(
    vendorName: String,
    orderCode: String,
    isSubmitting: Boolean,
    errorMessage: String?,
    onDismiss: () -> Unit,
    onSubmit: (rating: Int, comment: String?) -> Unit,
) {
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    var selectedRating by remember { mutableIntStateOf(0) }
    var comment by remember { mutableStateOf("") }

    ModalBottomSheet(
        onDismissRequest = { if (!isSubmitting) onDismiss() },
        sheetState = sheetState,
        containerColor = ChowDashColors.CardSurface,
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .navigationBarsPadding()
                .padding(horizontal = 20.dp, vertical = 12.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp),
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = "Rate your order",
                        style = MaterialTheme.typography.titleLarge,
                        fontWeight = FontWeight.Bold,
                        color = ChowDashColors.EspressoInk,
                    )
                    Text(
                        text = vendorName,
                        style = MaterialTheme.typography.bodyMedium,
                        color = ChowDashColors.MutedInk,
                    )
                }
                StatusPillBadge(text = orderCode)
            }

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.Center,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                (1..5).forEach { star ->
                    val filled = star <= selectedRating
                    IconButton(
                        onClick = { selectedRating = star },
                        enabled = !isSubmitting,
                        modifier = Modifier
                            .defaultMinSize(minWidth = 48.dp, minHeight = 48.dp)
                            .semantics {
                                contentDescription = "$star star${if (star > 1) "s" else ""}"
                            },
                    ) {
                        Icon(
                            imageVector = if (filled) Icons.Rounded.Star else Icons.Rounded.StarOutline,
                            contentDescription = null,
                            tint = if (filled) ChowDashColors.EmberPrimary else ChowDashColors.MutedInk,
                            modifier = Modifier.size(36.dp),
                        )
                    }
                }
            }

            if (selectedRating in 1..5) {
                Text(
                    text = ratingCaption(selectedRating),
                    style = MaterialTheme.typography.labelLarge,
                    fontWeight = FontWeight.SemiBold,
                    color = ChowDashColors.EmberDark,
                    modifier = Modifier.align(Alignment.CenterHorizontally),
                )
            }

            OutlinedTextField(
                value = comment,
                onValueChange = { next ->
                    if (next.length <= MAX_REVIEW_COMMENT_LENGTH) {
                        comment = next
                    }
                },
                enabled = !isSubmitting,
                label = { Text("Comment (optional)") },
                placeholder = { Text("How was the food and delivery?") },
                minLines = 3,
                maxLines = 4,
                supportingText = {
                    Text("${comment.length}/$MAX_REVIEW_COMMENT_LENGTH")
                },
                modifier = Modifier.fillMaxWidth(),
            )

            if (!errorMessage.isNullOrBlank()) {
                ChowDashErrorBanner(message = errorMessage)
            }

            ChowDashPrimaryButton(
                text = "Submit review",
                onClick = { onSubmit(selectedRating, comment.trim().takeIf { it.isNotEmpty() }) },
                enabled = selectedRating in 1..5,
                loading = isSubmitting,
            )

            Spacer(modifier = Modifier.height(8.dp))
        }
    }
}

private fun ratingCaption(rating: Int): String = when (rating) {
    1 -> "Poor"
    2 -> "Fair"
    3 -> "Good"
    4 -> "Great"
    else -> "Loved it!"
}
