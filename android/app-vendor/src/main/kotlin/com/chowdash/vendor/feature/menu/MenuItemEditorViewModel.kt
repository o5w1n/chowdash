package com.chowdash.vendor.feature.menu

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.chowdash.core.model.MenuCategory
import com.chowdash.core.model.formatPesewasAsCediInput
import com.chowdash.core.model.parseCediInputToPesewas
import com.chowdash.core.supabase.AppError
import com.chowdash.core.supabase.AppErrorException
import com.chowdash.core.supabase.MenuItemDraft
import com.chowdash.core.supabase.StorageRepository
import com.chowdash.core.supabase.VendorRepository
import com.chowdash.vendor.media.ImageCompressor
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import java.util.UUID

sealed interface MenuItemEditorEvent {
    data object Saved : MenuItemEditorEvent
    data object Deleted : MenuItemEditorEvent
}

data class MenuItemEditorUiState(
    val vendorId: Long,
    val itemId: Long?,
    val categories: List<MenuCategory> = emptyList(),
    val name: String = "",
    val description: String = "",
    val priceInput: String = "",
    val categoryId: Long? = null,
    val isPopular: Boolean = false,
    val isAvailable: Boolean = true,
    val imageUrl: String? = null,
    val sortOrder: Int = 0,
    val isLoading: Boolean = true,
    val isSaving: Boolean = false,
    val isDeleting: Boolean = false,
    val isUploadingPhoto: Boolean = false,
    val nameError: String? = null,
    val priceError: String? = null,
    val photoError: String? = null,
    val errorMessage: String? = null,
    val deleteErrorMessage: String? = null,
) {
    val isEditMode: Boolean
        get() = itemId != null
}

class MenuItemEditorViewModel(
    private val vendorId: Long,
    private val itemId: Long?,
    private val vendorRepository: VendorRepository,
    private val storageRepository: StorageRepository,
    private val imageCompressor: ImageCompressor,
) : ViewModel() {

    private val _uiState = MutableStateFlow(
        MenuItemEditorUiState(
            vendorId = vendorId,
            itemId = itemId,
        ),
    )
    val uiState: StateFlow<MenuItemEditorUiState> = _uiState.asStateFlow()

    private val _events = MutableSharedFlow<MenuItemEditorEvent>(extraBufferCapacity = 4)
    val events: SharedFlow<MenuItemEditorEvent> = _events.asSharedFlow()

    init {
        loadInitialData()
    }

    fun onNameChange(value: String) {
        _uiState.update { it.copy(name = value, nameError = null, errorMessage = null) }
    }

    fun onDescriptionChange(value: String) {
        _uiState.update { it.copy(description = value, errorMessage = null) }
    }

    fun onPriceInputChange(value: String) {
        _uiState.update { it.copy(priceInput = value, priceError = null, errorMessage = null) }
    }

    fun onCategorySelect(categoryId: Long?) {
        _uiState.update { it.copy(categoryId = categoryId) }
    }

    fun onPopularChange(isPopular: Boolean) {
        _uiState.update { it.copy(isPopular = isPopular) }
    }

    fun onAvailableChange(isAvailable: Boolean) {
        _uiState.update { it.copy(isAvailable = isAvailable) }
    }

    fun removePhoto() {
        _uiState.update { it.copy(imageUrl = null, photoError = null) }
    }

    fun uploadPickedPhoto(uriString: String) {
        if (_uiState.value.isUploadingPhoto) return
        _uiState.update { it.copy(isUploadingPhoto = true, photoError = null) }

        viewModelScope.launch {
            val compressed = imageCompressor.compressUriToJpeg(uriString)
            val bytes = compressed.getOrElse { error ->
                _uiState.update {
                    it.copy(
                        isUploadingPhoto = false,
                        photoError = error.message ?: "Unable to process selected photo.",
                    )
                }
                return@launch
            }

            val relativePath = "items/${UUID.randomUUID()}.jpg"
            storageRepository.uploadVendorAsset(
                vendorId = vendorId,
                relativePath = relativePath,
                bytes = bytes,
            ).fold(
                onSuccess = { publicUrl ->
                    _uiState.update {
                        it.copy(
                            imageUrl = publicUrl,
                            isUploadingPhoto = false,
                            photoError = null,
                        )
                    }
                },
                onFailure = { error ->
                    _uiState.update {
                        it.copy(
                            isUploadingPhoto = false,
                            photoError = error.message ?: "Unable to upload dish photo.",
                        )
                    }
                },
            )
        }
    }

    fun save() {
        val state = _uiState.value
        if (state.isSaving || state.isDeleting || state.isUploadingPhoto) return

        val trimmedName = state.name.trim()
        val parsedPrice = parseCediInputToPesewas(state.priceInput)

        val nameError = if (trimmedName.isEmpty()) "Dish name is required." else null
        val priceError = if (parsedPrice == null) {
            "Enter a valid GH₵ price (e.g. 25.00)."
        } else {
            null
        }

        if (nameError != null || priceError != null) {
            _uiState.update {
                it.copy(
                    nameError = nameError,
                    priceError = priceError,
                )
            }
            return
        }

        val draft = MenuItemDraft(
            categoryId = state.categoryId,
            name = trimmedName,
            description = state.description.trim().takeIf { it.isNotEmpty() },
            imageUrl = state.imageUrl?.trim()?.takeIf { it.isNotEmpty() },
            pricePesewas = parsedPrice!!,
            isPopular = state.isPopular,
            isAvailable = state.isAvailable,
            sortOrder = state.sortOrder,
        )

        _uiState.update {
            it.copy(
                isSaving = true,
                nameError = null,
                priceError = null,
                errorMessage = null,
            )
        }

        viewModelScope.launch {
            val result = if (itemId == null) {
                vendorRepository.createMenuItem(vendorId, draft)
            } else {
                vendorRepository.updateMenuItem(itemId, draft)
            }

            result.fold(
                onSuccess = {
                    _uiState.update { it.copy(isSaving = false, errorMessage = null) }
                    _events.emit(MenuItemEditorEvent.Saved)
                },
                onFailure = { error ->
                    _uiState.update {
                        it.copy(
                            isSaving = false,
                            errorMessage = error.message ?: "Unable to save dish. Please try again.",
                        )
                    }
                },
            )
        }
    }

    fun deleteItem() {
        val targetId = itemId ?: return
        val state = _uiState.value
        if (state.isDeleting || state.isSaving) return

        _uiState.update { it.copy(isDeleting = true, deleteErrorMessage = null) }

        viewModelScope.launch {
            vendorRepository.deleteMenuItem(targetId).fold(
                onSuccess = {
                    _uiState.update { it.copy(isDeleting = false, deleteErrorMessage = null) }
                    _events.emit(MenuItemEditorEvent.Deleted)
                },
                onFailure = { error ->
                    val appError = (error as? AppErrorException)?.error
                    val friendlyMessage = if (appError is AppError.Validation && appError.code == "23503") {
                        DELETE_IN_USE_MESSAGE
                    } else {
                        error.message ?: "Unable to delete menu item."
                    }
                    _uiState.update {
                        it.copy(
                            isDeleting = false,
                            deleteErrorMessage = friendlyMessage,
                        )
                    }
                },
            )
        }
    }

    fun dismissErrors() {
        _uiState.update {
            it.copy(
                errorMessage = null,
                deleteErrorMessage = null,
                photoError = null,
            )
        }
    }

    fun reload() {
        loadInitialData()
    }

    private fun loadInitialData() {
        _uiState.update { it.copy(isLoading = true, errorMessage = null) }
        viewModelScope.launch {
            vendorRepository.getVendorMenu(vendorId).fold(
                onSuccess = { detail ->
                    val orderedCategories = detail.categories.sortedWith(
                        compareBy<MenuCategory> { it.sortOrder }.thenBy { it.id },
                    )
                    if (itemId == null) {
                        val nextSortOrder = (detail.items.maxOfOrNull { it.sortOrder } ?: 0) + 1
                        _uiState.update {
                            it.copy(
                                categories = orderedCategories,
                                sortOrder = nextSortOrder,
                                isLoading = false,
                                errorMessage = null,
                            )
                        }
                    } else {
                        val existing = detail.items.firstOrNull { it.id == itemId }
                        if (existing == null) {
                            _uiState.update {
                                it.copy(
                                    categories = orderedCategories,
                                    isLoading = false,
                                    errorMessage = "Menu item not found.",
                                )
                            }
                        } else {
                            _uiState.update {
                                it.copy(
                                    categories = orderedCategories,
                                    name = existing.name,
                                    description = existing.description.orEmpty(),
                                    priceInput = formatPesewasAsCediInput(existing.pricePesewas),
                                    categoryId = existing.categoryId,
                                    isPopular = existing.isPopular,
                                    isAvailable = existing.isAvailable,
                                    imageUrl = existing.imageUrl,
                                    sortOrder = existing.sortOrder,
                                    isLoading = false,
                                    errorMessage = null,
                                )
                            }
                        }
                    }
                },
                onFailure = { error ->
                    _uiState.update {
                        it.copy(
                            isLoading = false,
                            errorMessage = error.message ?: "Unable to load dish details.",
                        )
                    }
                },
            )
        }
    }

    companion object {
        const val DELETE_IN_USE_MESSAGE =
            "This item is part of past orders and cannot be deleted — mark it Sold out instead."
    }
}
