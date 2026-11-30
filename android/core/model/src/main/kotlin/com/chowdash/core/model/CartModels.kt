package com.chowdash.core.model

import kotlinx.serialization.Serializable

@Serializable
data class SelectedOptionSnapshot(
    val optionId: Long,
    val optionGroupName: String,
    val optionName: String,
    val priceDeltaPesewas: Int,
)

@Serializable
data class CartLineItem(
    val lineKey: String,
    val menuItemId: Long,
    val vendorId: Long,
    val vendorName: String,
    val itemName: String,
    val basePricePesewas: Int,
    val quantity: Int,
    val options: List<SelectedOptionSnapshot> = emptyList(),
    val specialInstructions: String? = null,
) {
    val unitPricePesewas: Int
        get() = basePricePesewas + options.sumOf { it.priceDeltaPesewas }

    val lineTotalPesewas: Int
        get() = unitPricePesewas * quantity

    companion object {
        fun buildLineKey(
            menuItemId: Long,
            optionIds: List<Long>,
            specialInstructions: String?,
        ): String {
            val sortedOptions = optionIds.sorted().joinToString(",")
            val normalizedNotes = specialInstructions?.trim()?.takeIf { it.isNotEmpty() } ?: ""
            return "$menuItemId|$sortedOptions|$normalizedNotes"
        }
    }
}

@Serializable
data class CartState(
    val vendorId: Long? = null,
    val vendorName: String? = null,
    val items: List<CartLineItem> = emptyList(),
) {
    val totalItemCount: Int
        get() = items.sumOf { it.quantity }

    val subtotalPesewas: Int
        get() = items.sumOf { it.lineTotalPesewas }
}

data class CartPricingSummary(
    val subtotalPesewas: Int,
    val deliveryFeePesewas: Int,
    val serviceFeePesewas: Int,
    val totalPesewas: Int,
    val meetsMinOrder: Boolean,
    val minOrderGapPesewas: Int,
    val isCodEligible: Boolean,
)

data class OptionGroupValidationResult(
    val isValid: Boolean,
    val invalidGroupIds: Set<Long>,
    val message: String? = null,
)

sealed interface CartConflictResult {
    data class Updated(val cart: CartState) : CartConflictResult
    data class VendorConflict(
        val existingVendorId: Long,
        val existingVendorName: String,
    ) : CartConflictResult
}

/**
 * Validates option selections against each group's effective minimum and maximum bounds,
 * mirroring the Postgres `create_order` validation formula.
 */
fun validateOptionGroups(
    groups: List<ItemOptionGroup>,
    selectedOptionIdsByGroup: Map<Long, Set<Long>>,
): OptionGroupValidationResult {
    val invalidGroupIds = linkedSetOf<Long>()
    val invalidNames = mutableListOf<String>()

    for (group in groups) {
        val count = selectedOptionIdsByGroup[group.id]?.size ?: 0
        val effectiveMin = maxOf(group.minSelect, if (group.isRequired) 1 else 0)
        if (count !in effectiveMin..group.maxSelect) {
            invalidGroupIds.add(group.id)
            invalidNames.add(group.name)
        }
    }

    return if (invalidGroupIds.isEmpty()) {
        OptionGroupValidationResult(
            isValid = true,
            invalidGroupIds = emptySet(),
            message = null,
        )
    } else {
        OptionGroupValidationResult(
            isValid = false,
            invalidGroupIds = invalidGroupIds,
            message = "Please check selections for: ${invalidNames.joinToString(", ")}",
        )
    }
}

fun addOrUpdateCartItem(
    current: CartState,
    incoming: CartLineItem,
    forceReplaceVendor: Boolean = false,
): CartConflictResult {
    if (incoming.quantity <= 0) {
        return CartConflictResult.Updated(current)
    }

    val existingVendorId = current.vendorId
    if (existingVendorId != null &&
        existingVendorId != incoming.vendorId &&
        current.items.isNotEmpty()
    ) {
        if (!forceReplaceVendor) {
            return CartConflictResult.VendorConflict(
                existingVendorId = existingVendorId,
                existingVendorName = current.vendorName.orEmpty(),
            )
        }
        return CartConflictResult.Updated(
            CartState(
                vendorId = incoming.vendorId,
                vendorName = incoming.vendorName,
                items = listOf(incoming),
            ),
        )
    }

    val existingIndex = current.items.indexOfFirst { it.lineKey == incoming.lineKey }
    val updatedItems = if (existingIndex >= 0) {
        current.items.mapIndexed { index, item ->
            if (index == existingIndex) {
                item.copy(quantity = item.quantity + incoming.quantity)
            } else {
                item
            }
        }
    } else {
        current.items + incoming
    }

    return CartConflictResult.Updated(
        CartState(
            vendorId = incoming.vendorId,
            vendorName = incoming.vendorName,
            items = updatedItems,
        ),
    )
}

fun updateCartItemQuantity(
    current: CartState,
    lineKey: String,
    newQuantity: Int,
): CartState {
    val updatedItems = if (newQuantity <= 0) {
        current.items.filterNot { it.lineKey == lineKey }
    } else {
        current.items.map { item ->
            if (item.lineKey == lineKey) item.copy(quantity = newQuantity) else item
        }
    }

    return if (updatedItems.isEmpty()) {
        CartState()
    } else {
        current.copy(items = updatedItems)
    }
}

fun calculateCartSummary(
    cart: CartState,
    deliveryFeePesewas: Int,
    serviceFeePesewas: Int,
    minOrderPesewas: Int,
    maxCodOrderPesewas: Int,
    fulfillmentMode: FulfillmentMode,
): CartPricingSummary {
    val subtotal = cart.subtotalPesewas
    val appliedDeliveryFee = when (fulfillmentMode) {
        FulfillmentMode.PICKUP -> 0
        FulfillmentMode.DELIVERY -> deliveryFeePesewas
    }
    val total = subtotal + appliedDeliveryFee + serviceFeePesewas
    val meetsMinOrder = subtotal >= minOrderPesewas
    val minOrderGap = (minOrderPesewas - subtotal).coerceAtLeast(0)

    return CartPricingSummary(
        subtotalPesewas = subtotal,
        deliveryFeePesewas = appliedDeliveryFee,
        serviceFeePesewas = serviceFeePesewas,
        totalPesewas = total,
        meetsMinOrder = meetsMinOrder,
        minOrderGapPesewas = minOrderGap,
        isCodEligible = total <= maxCodOrderPesewas,
    )
}
