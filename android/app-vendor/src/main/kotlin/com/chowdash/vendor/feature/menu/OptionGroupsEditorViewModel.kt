package com.chowdash.vendor.feature.menu

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.chowdash.core.model.ItemOption
import com.chowdash.core.model.ItemOptionGroup
import com.chowdash.core.model.OptionGroupDraftValidationResult
import com.chowdash.core.model.parseCediInputToPesewas
import com.chowdash.core.model.validateOptionGroupDraft
import com.chowdash.core.supabase.ItemOptionDraft
import com.chowdash.core.supabase.OptionGroupDraft
import com.chowdash.core.supabase.VendorRepository
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

data class OptionGroupsEditorUiState(
    val vendorId: Long,
    val menuItemId: Long,
    val itemName: String,
    val groups: List<ItemOptionGroup> = emptyList(),
    val optionsByGroupId: Map<Long, List<ItemOption>> = emptyMap(),
    val isLoading: Boolean = true,
    val isRefreshing: Boolean = false,
    val isSaving: Boolean = false,
    val togglingOptionIds: Set<Long> = emptySet(),
    val errorMessage: String? = null,
    val actionErrorMessage: String? = null,
    val formErrorMessage: String? = null,
)

class OptionGroupsEditorViewModel(
    private val vendorId: Long,
    private val menuItemId: Long,
    itemName: String,
    private val vendorRepository: VendorRepository,
) : ViewModel() {

    private val _uiState = MutableStateFlow(
        OptionGroupsEditorUiState(
            vendorId = vendorId,
            menuItemId = menuItemId,
            itemName = itemName,
        ),
    )
    val uiState: StateFlow<OptionGroupsEditorUiState> = _uiState.asStateFlow()

    init {
        load(isRefresh = false)
    }

    fun refresh() {
        load(isRefresh = true)
    }

    fun clearFormError() {
        _uiState.update { it.copy(formErrorMessage = null) }
    }

    fun dismissActionError() {
        _uiState.update { it.copy(actionErrorMessage = null) }
    }

    fun saveOptionGroup(
        editingGroupId: Long? = null,
        name: String,
        isRequired: Boolean,
        minSelect: Int,
        maxSelect: Int,
        sortOrder: Int? = null,
        onSuccess: () -> Unit = {},
    ) {
        val validation = validateOptionGroupDraft(
            name = name,
            isRequired = isRequired,
            minSelect = minSelect,
            maxSelect = maxSelect,
        )
        if (validation is OptionGroupDraftValidationResult.Invalid) {
            _uiState.update { it.copy(formErrorMessage = validation.reason) }
            return
        }
        if (_uiState.value.isSaving) return

        val existing = editingGroupId?.let { id -> _uiState.value.groups.firstOrNull { it.id == id } }
        val resolvedSortOrder = sortOrder
            ?: existing?.sortOrder
            ?: ((_uiState.value.groups.maxOfOrNull { it.sortOrder } ?: 0) + 1)

        val draft = OptionGroupDraft(
            name = name.trim(),
            isRequired = isRequired,
            minSelect = minSelect,
            maxSelect = maxSelect,
            sortOrder = resolvedSortOrder,
        )

        _uiState.update { it.copy(isSaving = true, formErrorMessage = null, actionErrorMessage = null) }

        viewModelScope.launch {
            val result = if (editingGroupId == null) {
                vendorRepository.createOptionGroup(menuItemId, draft)
            } else {
                vendorRepository.updateOptionGroup(editingGroupId, draft)
            }

            result.fold(
                onSuccess = { savedGroup ->
                    _uiState.update { state ->
                        val updatedGroups = if (editingGroupId == null) {
                            state.groups + savedGroup
                        } else {
                            state.groups.map { if (it.id == editingGroupId) savedGroup else it }
                        }.sortedWith(compareBy<ItemOptionGroup> { it.sortOrder }.thenBy { it.id })

                        state.copy(
                            groups = updatedGroups,
                            isSaving = false,
                            formErrorMessage = null,
                        )
                    }
                    onSuccess()
                },
                onFailure = { error ->
                    _uiState.update {
                        it.copy(
                            isSaving = false,
                            formErrorMessage = error.message ?: "Unable to save option group.",
                        )
                    }
                },
            )
        }
    }

    fun deleteOptionGroup(groupId: Long) {
        if (_uiState.value.isSaving) return
        _uiState.update { it.copy(isSaving = true, actionErrorMessage = null) }

        viewModelScope.launch {
            vendorRepository.deleteOptionGroup(groupId).fold(
                onSuccess = {
                    _uiState.update { state ->
                        state.copy(
                            groups = state.groups.filterNot { it.id == groupId },
                            optionsByGroupId = state.optionsByGroupId - groupId,
                            isSaving = false,
                            actionErrorMessage = null,
                        )
                    }
                },
                onFailure = { error ->
                    _uiState.update {
                        it.copy(
                            isSaving = false,
                            actionErrorMessage = error.message ?: "Unable to delete option group.",
                        )
                    }
                },
            )
        }
    }

    fun saveOption(
        optionGroupId: Long,
        editingOptionId: Long? = null,
        name: String,
        priceDeltaInput: String,
        isDefault: Boolean,
        isAvailable: Boolean,
        sortOrder: Int? = null,
        onSuccess: () -> Unit = {},
    ) {
        val trimmedName = name.trim()
        if (trimmedName.isEmpty()) {
            _uiState.update { it.copy(formErrorMessage = "Option name is required.") }
            return
        }

        val normalizedPriceInput = priceDeltaInput.trim().ifEmpty { "0" }
        val parsedDelta = parseCediInputToPesewas(normalizedPriceInput)
        if (parsedDelta == null) {
            _uiState.update {
                it.copy(formErrorMessage = "Enter a valid GH₵ add-on price (e.g. 0.00 or 5.00).")
            }
            return
        }

        if (_uiState.value.isSaving) return

        val currentOptions = _uiState.value.optionsByGroupId[optionGroupId].orEmpty()
        val existing = editingOptionId?.let { id -> currentOptions.firstOrNull { it.id == id } }
        val resolvedSortOrder = sortOrder
            ?: existing?.sortOrder
            ?: ((currentOptions.maxOfOrNull { it.sortOrder } ?: 0) + 1)

        val draft = ItemOptionDraft(
            name = trimmedName,
            priceDeltaPesewas = parsedDelta,
            isDefault = isDefault,
            isAvailable = isAvailable,
            sortOrder = resolvedSortOrder,
        )

        _uiState.update { it.copy(isSaving = true, formErrorMessage = null, actionErrorMessage = null) }

        viewModelScope.launch {
            val result = if (editingOptionId == null) {
                vendorRepository.createOption(optionGroupId, draft)
            } else {
                vendorRepository.updateOption(editingOptionId, draft)
            }

            result.fold(
                onSuccess = { savedOption ->
                    _uiState.update { state ->
                        val groupOptions = state.optionsByGroupId[optionGroupId].orEmpty()
                        val updatedGroupOptions = if (editingOptionId == null) {
                            groupOptions + savedOption
                        } else {
                            groupOptions.map { if (it.id == editingOptionId) savedOption else it }
                        }.sortedWith(compareBy<ItemOption> { it.sortOrder }.thenBy { it.id })

                        state.copy(
                            optionsByGroupId = state.optionsByGroupId + (optionGroupId to updatedGroupOptions),
                            isSaving = false,
                            formErrorMessage = null,
                        )
                    }
                    onSuccess()
                },
                onFailure = { error ->
                    _uiState.update {
                        it.copy(
                            isSaving = false,
                            formErrorMessage = error.message ?: "Unable to save option.",
                        )
                    }
                },
            )
        }
    }

    fun toggleOptionAvailable(option: ItemOption, isAvailable: Boolean) {
        val currentState = _uiState.value
        if (option.id in currentState.togglingOptionIds) return

        val previousAvailable = option.isAvailable
        val groupId = option.optionGroupId

        _uiState.update { state ->
            val updatedList = state.optionsByGroupId[groupId].orEmpty().map { item ->
                if (item.id == option.id) item.copy(isAvailable = isAvailable) else item
            }
            state.copy(
                optionsByGroupId = state.optionsByGroupId + (groupId to updatedList),
                togglingOptionIds = state.togglingOptionIds + option.id,
                actionErrorMessage = null,
            )
        }

        viewModelScope.launch {
            vendorRepository.updateOption(
                optionId = option.id,
                draft = ItemOptionDraft(
                    name = option.name,
                    priceDeltaPesewas = option.priceDeltaPesewas,
                    isDefault = option.isDefault,
                    isAvailable = isAvailable,
                    sortOrder = option.sortOrder,
                ),
            ).fold(
                onSuccess = { saved ->
                    _uiState.update { state ->
                        val updatedList = state.optionsByGroupId[groupId].orEmpty().map { item ->
                            if (item.id == option.id) saved else item
                        }
                        state.copy(
                            optionsByGroupId = state.optionsByGroupId + (groupId to updatedList),
                            togglingOptionIds = state.togglingOptionIds - option.id,
                        )
                    }
                },
                onFailure = { error ->
                    _uiState.update { state ->
                        val rolledBack = state.optionsByGroupId[groupId].orEmpty().map { item ->
                            if (item.id == option.id) item.copy(isAvailable = previousAvailable) else item
                        }
                        state.copy(
                            optionsByGroupId = state.optionsByGroupId + (groupId to rolledBack),
                            togglingOptionIds = state.togglingOptionIds - option.id,
                            actionErrorMessage = error.message ?: "Unable to update option availability.",
                        )
                    }
                },
            )
        }
    }

    fun deleteOption(optionGroupId: Long, optionId: Long) {
        if (_uiState.value.isSaving) return
        _uiState.update { it.copy(isSaving = true, actionErrorMessage = null) }

        viewModelScope.launch {
            vendorRepository.deleteOption(optionId).fold(
                onSuccess = {
                    _uiState.update { state ->
                        val updatedList = state.optionsByGroupId[optionGroupId]
                            .orEmpty()
                            .filterNot { it.id == optionId }
                        state.copy(
                            optionsByGroupId = state.optionsByGroupId + (optionGroupId to updatedList),
                            isSaving = false,
                            actionErrorMessage = null,
                        )
                    }
                },
                onFailure = { error ->
                    _uiState.update {
                        it.copy(
                            isSaving = false,
                            actionErrorMessage = error.message ?: "Unable to delete option.",
                        )
                    }
                },
            )
        }
    }

    private fun load(isRefresh: Boolean) {
        viewModelScope.launch {
            _uiState.update { state ->
                if (isRefresh) {
                    state.copy(isRefreshing = true, actionErrorMessage = null)
                } else {
                    state.copy(isLoading = true, errorMessage = null)
                }
            }

            vendorRepository.getVendorMenu(vendorId).fold(
                onSuccess = { detail ->
                    val itemGroups = detail.optionGroupsByItemId[menuItemId]
                        .orEmpty()
                        .sortedWith(compareBy<ItemOptionGroup> { it.sortOrder }.thenBy { it.id })
                    val groupIds = itemGroups.mapTo(hashSetOf()) { it.id }
                    val filteredOptions = detail.optionsByGroupId
                        .filterKeys { it in groupIds }
                        .mapValues { (_, options) ->
                            options.sortedWith(compareBy<ItemOption> { it.sortOrder }.thenBy { it.id })
                        }

                    _uiState.update {
                        it.copy(
                            groups = itemGroups,
                            optionsByGroupId = filteredOptions,
                            isLoading = false,
                            isRefreshing = false,
                            errorMessage = null,
                        )
                    }
                },
                onFailure = { error ->
                    val message = error.message ?: "Unable to load option groups."
                    _uiState.update { state ->
                        if (isRefresh && state.groups.isNotEmpty()) {
                            state.copy(
                                isLoading = false,
                                isRefreshing = false,
                                actionErrorMessage = message,
                            )
                        } else {
                            state.copy(
                                isLoading = false,
                                isRefreshing = false,
                                errorMessage = message,
                            )
                        }
                    }
                },
            )
        }
    }
}
