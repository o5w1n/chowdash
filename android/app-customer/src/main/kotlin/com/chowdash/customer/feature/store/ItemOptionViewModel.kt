package com.chowdash.customer.feature.store

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.chowdash.core.model.CartConflictResult
import com.chowdash.core.model.CartLineItem
import com.chowdash.core.model.ItemOption
import com.chowdash.core.model.ItemOptionGroup
import com.chowdash.core.model.MenuItem
import com.chowdash.core.model.SelectedOptionSnapshot
import com.chowdash.core.model.VendorSummary
import com.chowdash.core.model.addOrUpdateCartItem
import com.chowdash.core.model.formatPesewas
import com.chowdash.core.model.validateOptionGroups
import com.chowdash.customer.data.CustomerPreferencesStore
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.receiveAsFlow
import kotlinx.coroutines.launch

const val MAX_SPECIAL_INSTRUCTIONS_LENGTH = 200

data class OptionGroupUiModel(
    val group: ItemOptionGroup,
    val options: List<ItemOption>,
    val isRequiredEffective: Boolean,
    val isSingleSelect: Boolean,
)

data class VendorReplaceConflict(
    val existingVendorId: Long,
    val existingVendorName: String,
    val newVendorName: String,
)

data class ItemOptionUiState(
    val vendor: VendorSummary,
    val menuItem: MenuItem,
    val groups: List<OptionGroupUiModel>,
    val selectedOptionIdsByGroup: Map<Long, Set<Long>>,
    val invalidGroupIds: Set<Long>,
    val validationMessage: String? = null,
    val quantity: Int = 1,
    val specialInstructions: String = "",
    val unitPricePesewas: Int = 0,
    val totalPricePesewas: Int = 0,
    val addToOrderLabel: String = "",
    val isAddEnabled: Boolean = false,
    val isSubmitting: Boolean = false,
    val vendorConflict: VendorReplaceConflict? = null,
)

sealed interface ItemOptionEffect {
    data object AddedToCart : ItemOptionEffect
    data class ShowMessage(val message: String) : ItemOptionEffect
}

class ItemOptionViewModel(
    private val vendor: VendorSummary,
    private val menuItem: MenuItem,
    optionGroups: List<ItemOptionGroup>,
    optionsByGroupId: Map<Long, List<ItemOption>>,
    private val preferencesStore: CustomerPreferencesStore,
) : ViewModel() {

    private val orderedGroups: List<OptionGroupUiModel> = optionGroups
        .sortedWith(compareBy<ItemOptionGroup> { it.sortOrder }.thenBy { it.id })
        .map { group ->
            val sortedOptions = optionsByGroupId[group.id]
                .orEmpty()
                .sortedWith(compareBy<ItemOption> { it.sortOrder }.thenBy { it.id })
            OptionGroupUiModel(
                group = group,
                options = sortedOptions,
                isRequiredEffective = group.isRequired || group.minSelect > 0,
                isSingleSelect = group.maxSelect <= 1,
            )
        }

    private var selectedByGroup: Map<Long, Set<Long>> = buildInitialSelections(orderedGroups)
    private var quantity: Int = 1
    private var specialInstructions: String = ""
    private var isSubmitting: Boolean = false
    private var pendingConflict: VendorReplaceConflict? = null
    private var pendingLineItem: CartLineItem? = null

    private val _uiState = MutableStateFlow(buildUiState())
    val uiState: StateFlow<ItemOptionUiState> = _uiState.asStateFlow()

    private val _effects = Channel<ItemOptionEffect>(Channel.BUFFERED)
    val effects: Flow<ItemOptionEffect> = _effects.receiveAsFlow()

    fun toggleOption(groupId: Long, optionId: Long) {
        val groupModel = orderedGroups.firstOrNull { it.group.id == groupId } ?: return
        val option = groupModel.options.firstOrNull { it.id == optionId } ?: return
        if (!option.isAvailable) return

        val currentSelection = selectedByGroup[groupId].orEmpty()
        val updatedGroupSelection = if (groupModel.isSingleSelect) {
            if (optionId in currentSelection && !groupModel.isRequiredEffective) {
                emptySet()
            } else {
                setOf(optionId)
            }
        } else {
            if (optionId in currentSelection) {
                currentSelection - optionId
            } else if (currentSelection.size < groupModel.group.maxSelect) {
                currentSelection + optionId
            } else {
                return
            }
        }

        selectedByGroup = selectedByGroup.toMutableMap().apply {
            put(groupId, updatedGroupSelection)
        }
        publishUiState()
    }

    fun incrementQuantity() {
        quantity += 1
        publishUiState()
    }

    fun decrementQuantity() {
        if (quantity <= 1) return
        quantity -= 1
        publishUiState()
    }

    fun onSpecialInstructionsChange(value: String) {
        val capped = value.take(MAX_SPECIAL_INSTRUCTIONS_LENGTH)
        if (capped == specialInstructions) return
        specialInstructions = capped
        publishUiState()
    }

    fun addToCart() {
        if (isSubmitting || !vendor.isOpen || !menuItem.isAvailable) return

        val validation = validateOptionGroups(
            groups = orderedGroups.map { it.group },
            selectedOptionIdsByGroup = selectedByGroup,
        )
        if (!validation.isValid) {
            publishUiState()
            return
        }

        val lineItem = buildLineItem()
        viewModelScope.launch {
            isSubmitting = true
            publishUiState()

            val currentCart = preferencesStore.preferences.first().cart
            when (val result = addOrUpdateCartItem(currentCart, lineItem, forceReplaceVendor = false)) {
                is CartConflictResult.Updated -> {
                    preferencesStore.saveCart(result.cart)
                    isSubmitting = false
                    publishUiState()
                    _effects.send(ItemOptionEffect.AddedToCart)
                }
                is CartConflictResult.VendorConflict -> {
                    pendingLineItem = lineItem
                    pendingConflict = VendorReplaceConflict(
                        existingVendorId = result.existingVendorId,
                        existingVendorName = result.existingVendorName,
                        newVendorName = vendor.name,
                    )
                    isSubmitting = false
                    publishUiState()
                }
            }
        }
    }

    fun dismissVendorConflict() {
        pendingLineItem = null
        pendingConflict = null
        publishUiState()
    }

    fun confirmVendorConflict() {
        val lineItem = pendingLineItem ?: return
        if (isSubmitting) return

        viewModelScope.launch {
            isSubmitting = true
            publishUiState()

            val currentCart = preferencesStore.preferences.first().cart
            when (val result = addOrUpdateCartItem(currentCart, lineItem, forceReplaceVendor = true)) {
                is CartConflictResult.Updated -> {
                    preferencesStore.saveCart(result.cart)
                    pendingLineItem = null
                    pendingConflict = null
                    isSubmitting = false
                    publishUiState()
                    _effects.send(ItemOptionEffect.AddedToCart)
                }
                is CartConflictResult.VendorConflict -> {
                    isSubmitting = false
                    publishUiState()
                    _effects.send(ItemOptionEffect.ShowMessage("Could not replace cart."))
                }
            }
        }
    }

    private fun buildLineItem(): CartLineItem {
        val selectedSnapshots = orderedGroups.flatMap { groupModel ->
            val selectedIds = selectedByGroup[groupModel.group.id].orEmpty()
            groupModel.options
                .filter { it.id in selectedIds }
                .map { option ->
                    SelectedOptionSnapshot(
                        optionId = option.id,
                        optionGroupName = groupModel.group.name,
                        optionName = option.name,
                        priceDeltaPesewas = option.priceDeltaPesewas,
                    )
                }
        }
        val normalizedNotes = specialInstructions.trim().takeIf { it.isNotEmpty() }
        return CartLineItem(
            lineKey = CartLineItem.buildLineKey(
                menuItemId = menuItem.id,
                optionIds = selectedSnapshots.map { it.optionId },
                specialInstructions = normalizedNotes,
            ),
            menuItemId = menuItem.id,
            vendorId = vendor.id,
            vendorName = vendor.name,
            itemName = menuItem.name,
            basePricePesewas = menuItem.pricePesewas,
            quantity = quantity,
            options = selectedSnapshots,
            specialInstructions = normalizedNotes,
        )
    }

    private fun publishUiState() {
        _uiState.value = buildUiState()
    }

    private fun buildUiState(): ItemOptionUiState {
        val validation = validateOptionGroups(
            groups = orderedGroups.map { it.group },
            selectedOptionIdsByGroup = selectedByGroup,
        )

        val optionsDelta = orderedGroups.sumOf { groupModel ->
            val selectedIds = selectedByGroup[groupModel.group.id].orEmpty()
            groupModel.options
                .filter { it.id in selectedIds }
                .sumOf { it.priceDeltaPesewas }
        }
        val unitPrice = menuItem.pricePesewas + optionsDelta
        val totalPrice = unitPrice * quantity

        return ItemOptionUiState(
            vendor = vendor,
            menuItem = menuItem,
            groups = orderedGroups,
            selectedOptionIdsByGroup = selectedByGroup,
            invalidGroupIds = validation.invalidGroupIds,
            validationMessage = validation.message,
            quantity = quantity,
            specialInstructions = specialInstructions,
            unitPricePesewas = unitPrice,
            totalPricePesewas = totalPrice,
            addToOrderLabel = "Add to order · ${formatPesewas(totalPrice)}",
            isAddEnabled = validation.isValid && vendor.isOpen && menuItem.isAvailable && !isSubmitting,
            isSubmitting = isSubmitting,
            vendorConflict = pendingConflict,
        )
    }

    private fun buildInitialSelections(groups: List<OptionGroupUiModel>): Map<Long, Set<Long>> =
        buildMap {
            for (groupModel in groups) {
                val available = groupModel.options.filter { it.isAvailable }
                val initialIds = if (groupModel.isSingleSelect) {
                    val chosen = available.firstOrNull { it.isDefault }
                        ?: if (groupModel.isRequiredEffective) available.firstOrNull() else null
                    chosen?.let { setOf(it.id) } ?: emptySet()
                } else {
                    available
                        .filter { it.isDefault }
                        .take(groupModel.group.maxSelect.coerceAtLeast(0))
                        .map { it.id }
                        .toSet()
                }
                put(groupModel.group.id, initialIds)
            }
        }
}
