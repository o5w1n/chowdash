package com.chowdash.vendor.feature.menu

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.chowdash.core.model.MenuCategory
import com.chowdash.core.model.MenuItem
import com.chowdash.core.supabase.MenuCategoryDraft
import com.chowdash.core.supabase.VendorRepository
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

sealed interface MenuCategoryFilter {
    data object All : MenuCategoryFilter
    data class Category(val categoryId: Long) : MenuCategoryFilter
    data object Uncategorized : MenuCategoryFilter
}

data class VendorMenuSection(
    val categoryId: Long?,
    val title: String,
    val isUncategorized: Boolean,
    val category: MenuCategory?,
    val items: List<MenuItem>,
)

data class VendorMenuUiState(
    val vendorId: Long,
    val categories: List<MenuCategory> = emptyList(),
    val items: List<MenuItem> = emptyList(),
    val optionGroupCountsByItemId: Map<Long, Int> = emptyMap(),
    val selectedFilter: MenuCategoryFilter = MenuCategoryFilter.All,
    val isLoading: Boolean = true,
    val isRefreshing: Boolean = false,
    val isCategorySubmitting: Boolean = false,
    val togglingItemIds: Set<Long> = emptySet(),
    val errorMessage: String? = null,
    val actionErrorMessage: String? = null,
) {
    val uncategorizedCount: Int
        get() {
            val knownCategoryIds = categories.mapTo(hashSetOf()) { it.id }
            return items.count { it.categoryId == null || it.categoryId !in knownCategoryIds }
        }

    val hasUncategorizedItems: Boolean
        get() = uncategorizedCount > 0

    val sections: List<VendorMenuSection>
        get() {
            val orderedCategories = categories.sortedWith(
                compareBy<MenuCategory> { it.sortOrder }.thenBy { it.id },
            )
            val knownCategoryIds = orderedCategories.mapTo(hashSetOf()) { it.id }
            val itemsComparator = compareBy<MenuItem> { it.sortOrder }.thenBy { it.id }

            val categorizedSections = orderedCategories.map { category ->
                VendorMenuSection(
                    categoryId = category.id,
                    title = category.name,
                    isUncategorized = false,
                    category = category,
                    items = items
                        .filter { it.categoryId == category.id }
                        .sortedWith(itemsComparator),
                )
            }

            val uncategorizedItems = items
                .filter { it.categoryId == null || it.categoryId !in knownCategoryIds }
                .sortedWith(itemsComparator)

            val allSections = buildList {
                addAll(categorizedSections)
                if (uncategorizedItems.isNotEmpty()) {
                    add(
                        VendorMenuSection(
                            categoryId = null,
                            title = UNCATEGORIZED_TITLE,
                            isUncategorized = true,
                            category = null,
                            items = uncategorizedItems,
                        ),
                    )
                }
            }

            return when (val filter = selectedFilter) {
                MenuCategoryFilter.All -> allSections
                is MenuCategoryFilter.Category -> allSections.filter { it.categoryId == filter.categoryId }
                MenuCategoryFilter.Uncategorized -> allSections.filter { it.isUncategorized }
            }
        }

    companion object {
        const val UNCATEGORIZED_TITLE = "Uncategorized"
    }
}

class VendorMenuViewModel(
    private val vendorId: Long,
    private val vendorRepository: VendorRepository,
) : ViewModel() {

    private val _uiState = MutableStateFlow(VendorMenuUiState(vendorId = vendorId))
    val uiState: StateFlow<VendorMenuUiState> = _uiState.asStateFlow()

    init {
        loadMenu(isRefresh = false, silent = false)
    }

    fun refresh(silent: Boolean = false) {
        loadMenu(isRefresh = true, silent = silent)
    }

    fun selectFilter(filter: MenuCategoryFilter) {
        _uiState.update { it.copy(selectedFilter = filter) }
    }

    fun createCategory(name: String, sortOrder: Int? = null) {
        val trimmed = name.trim()
        if (trimmed.isEmpty()) {
            _uiState.update { it.copy(actionErrorMessage = "Category name is required.") }
            return
        }
        if (_uiState.value.isCategorySubmitting) return

        val nextOrder = sortOrder ?: ((_uiState.value.categories.maxOfOrNull { it.sortOrder } ?: 0) + 1)
        _uiState.update { it.copy(isCategorySubmitting = true, actionErrorMessage = null) }

        viewModelScope.launch {
            vendorRepository.createCategory(
                vendorId = vendorId,
                draft = MenuCategoryDraft(
                    name = trimmed,
                    sortOrder = nextOrder,
                    isActive = true,
                ),
            ).fold(
                onSuccess = { created ->
                    _uiState.update { state ->
                        state.copy(
                            categories = (state.categories + created).sortedWith(
                                compareBy<MenuCategory> { it.sortOrder }.thenBy { it.id },
                            ),
                            isCategorySubmitting = false,
                            actionErrorMessage = null,
                        )
                    }
                },
                onFailure = { error ->
                    _uiState.update {
                        it.copy(
                            isCategorySubmitting = false,
                            actionErrorMessage = error.message ?: "Unable to create category.",
                        )
                    }
                },
            )
        }
    }

    fun updateCategory(
        categoryId: Long,
        name: String,
        sortOrder: Int? = null,
        isActive: Boolean = true,
    ) {
        val trimmed = name.trim()
        if (trimmed.isEmpty()) {
            _uiState.update { it.copy(actionErrorMessage = "Category name is required.") }
            return
        }
        if (_uiState.value.isCategorySubmitting) return

        val existing = _uiState.value.categories.firstOrNull { it.id == categoryId }
        val resolvedSortOrder = sortOrder ?: existing?.sortOrder ?: 0
        _uiState.update { it.copy(isCategorySubmitting = true, actionErrorMessage = null) }

        viewModelScope.launch {
            vendorRepository.updateCategory(
                categoryId = categoryId,
                draft = MenuCategoryDraft(
                    name = trimmed,
                    sortOrder = resolvedSortOrder,
                    isActive = isActive,
                ),
            ).fold(
                onSuccess = { updated ->
                    _uiState.update { state ->
                        state.copy(
                            categories = state.categories
                                .map { if (it.id == categoryId) updated else it }
                                .sortedWith(compareBy<MenuCategory> { it.sortOrder }.thenBy { it.id }),
                            isCategorySubmitting = false,
                            actionErrorMessage = null,
                        )
                    }
                },
                onFailure = { error ->
                    _uiState.update {
                        it.copy(
                            isCategorySubmitting = false,
                            actionErrorMessage = error.message ?: "Unable to update category.",
                        )
                    }
                },
            )
        }
    }

    fun deleteCategory(categoryId: Long) {
        if (_uiState.value.isCategorySubmitting) return
        _uiState.update { it.copy(isCategorySubmitting = true, actionErrorMessage = null) }

        viewModelScope.launch {
            vendorRepository.deleteCategory(categoryId).fold(
                onSuccess = {
                    _uiState.update { state ->
                        val updatedCategories = state.categories.filterNot { it.id == categoryId }
                        val updatedItems = state.items.map { item ->
                            if (item.categoryId == categoryId) item.copy(categoryId = null) else item
                        }
                        val nextFilter = when (val currentFilter = state.selectedFilter) {
                            is MenuCategoryFilter.Category ->
                                if (currentFilter.categoryId == categoryId) {
                                    MenuCategoryFilter.All
                                } else {
                                    currentFilter
                                }
                            else -> currentFilter
                        }
                        state.copy(
                            categories = updatedCategories,
                            items = updatedItems,
                            selectedFilter = nextFilter,
                            isCategorySubmitting = false,
                            actionErrorMessage = null,
                        )
                    }
                },
                onFailure = { error ->
                    _uiState.update {
                        it.copy(
                            isCategorySubmitting = false,
                            actionErrorMessage = error.message ?: "Unable to delete category.",
                        )
                    }
                },
            )
        }
    }

    fun toggleItemAvailability(itemId: Long, isAvailable: Boolean) {
        val currentState = _uiState.value
        if (itemId in currentState.togglingItemIds) return
        val existingItem = currentState.items.firstOrNull { it.id == itemId } ?: return
        val previousAvailability = existingItem.isAvailable

        // Optimistic update
        _uiState.update { state ->
            state.copy(
                items = state.items.map { item ->
                    if (item.id == itemId) item.copy(isAvailable = isAvailable) else item
                },
                togglingItemIds = state.togglingItemIds + itemId,
                actionErrorMessage = null,
            )
        }

        viewModelScope.launch {
            vendorRepository.setMenuItemAvailability(itemId, isAvailable).fold(
                onSuccess = { updated ->
                    _uiState.update { state ->
                        state.copy(
                            items = state.items.map { item ->
                                if (item.id == itemId) updated else item
                            },
                            togglingItemIds = state.togglingItemIds - itemId,
                            actionErrorMessage = null,
                        )
                    }
                },
                onFailure = { error ->
                    // Roll back optimistic toggle on failure
                    _uiState.update { state ->
                        state.copy(
                            items = state.items.map { item ->
                                if (item.id == itemId) item.copy(isAvailable = previousAvailability) else item
                            },
                            togglingItemIds = state.togglingItemIds - itemId,
                            actionErrorMessage = error.message ?: "Unable to update item availability.",
                        )
                    }
                },
            )
        }
    }

    fun dismissActionError() {
        _uiState.update { it.copy(actionErrorMessage = null) }
    }

    private fun loadMenu(isRefresh: Boolean, silent: Boolean) {
        viewModelScope.launch {
            _uiState.update { state ->
                when {
                    silent -> state
                    isRefresh -> state.copy(isRefreshing = true, actionErrorMessage = null)
                    else -> state.copy(isLoading = true, errorMessage = null)
                }
            }

            vendorRepository.getVendorMenu(vendorId).fold(
                onSuccess = { detail ->
                    val sortedCategories = detail.categories.sortedWith(
                        compareBy<MenuCategory> { it.sortOrder }.thenBy { it.id },
                    )
                    val counts = detail.optionGroupsByItemId.mapValues { (_, groups) -> groups.size }
                    _uiState.update { state ->
                        val nextFilter = when (val filter = state.selectedFilter) {
                            is MenuCategoryFilter.Category ->
                                if (sortedCategories.any { it.id == filter.categoryId }) {
                                    filter
                                } else {
                                    MenuCategoryFilter.All
                                }
                            else -> filter
                        }
                        state.copy(
                            categories = sortedCategories,
                            items = detail.items,
                            optionGroupCountsByItemId = counts,
                            selectedFilter = nextFilter,
                            isLoading = false,
                            isRefreshing = false,
                            errorMessage = null,
                        )
                    }
                },
                onFailure = { error ->
                    val message = error.message ?: "Unable to load store menu."
                    _uiState.update { state ->
                        if (isRefresh && (state.items.isNotEmpty() || state.categories.isNotEmpty())) {
                            state.copy(
                                isLoading = false,
                                isRefreshing = false,
                                actionErrorMessage = if (silent) state.actionErrorMessage else message,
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
