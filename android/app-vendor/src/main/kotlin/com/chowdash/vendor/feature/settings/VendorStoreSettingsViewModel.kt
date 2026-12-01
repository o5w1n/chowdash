package com.chowdash.vendor.feature.settings

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.chowdash.core.model.CampusLocation
import com.chowdash.core.model.ManagedVendor
import com.chowdash.core.model.PlatformSettings
import com.chowdash.core.model.formatPesewasAsCediInput
import com.chowdash.core.model.parseCediInputToPesewas
import com.chowdash.core.supabase.AuthRepository
import com.chowdash.core.supabase.CatalogRepository
import com.chowdash.core.supabase.StorageRepository
import com.chowdash.core.supabase.VendorProfileUpdatePatch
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
import kotlin.math.abs

sealed interface VendorStoreSettingsEvent {
    data object Saved : VendorStoreSettingsEvent
    data object SignedOut : VendorStoreSettingsEvent
}

/**
 * Formats commission basis points (100 bps = 1%) into a percentage label strictly via integer math.
 */
fun formatCommissionBps(bps: Int): String {
    val whole = bps / 100
    val remainder = abs(bps % 100)
    return when {
        remainder == 0 -> "$whole%"
        remainder % 10 == 0 -> "$whole.${remainder / 10}%"
        else -> "$whole.${remainder.toString().padStart(2, '0')}%"
    }
}

data class VendorStoreSettingsUiState(
    val vendor: ManagedVendor,
    val isSuspended: Boolean = !vendor.isActive,
    val isOpen: Boolean = vendor.isOpen,
    val isTogglingOpen: Boolean = false,
    val name: String = vendor.name,
    val description: String = vendor.description.orEmpty(),
    val categoryTags: List<String> = vendor.categoryTags,
    val customTagInput: String = "",
    val coverImageUrl: String? = vendor.coverImageUrl,
    val logoImageUrl: String? = vendor.logoImageUrl,
    val campusLocations: List<CampusLocation> = emptyList(),
    val campusLocationId: Long? = vendor.campusLocationId,
    val addressNotes: String = vendor.addressNotes.orEmpty(),
    val minOrderInput: String = formatPesewasAsCediInput(vendor.minOrderPesewas),
    val prepTimeMinInput: String = vendor.prepTimeMin.toString(),
    val prepTimeMaxInput: String = vendor.prepTimeMax.toString(),
    val platformSettings: PlatformSettings? = null,
    val isLoadingMetadata: Boolean = true,
    val isUploadingCover: Boolean = false,
    val isUploadingLogo: Boolean = false,
    val isSaving: Boolean = false,
    val isSigningOut: Boolean = false,
    val nameError: String? = null,
    val minOrderError: String? = null,
    val prepTimeMinError: String? = null,
    val prepTimeMaxError: String? = null,
    val photoError: String? = null,
    val errorMessage: String? = null,
    val saveSuccessMessage: String? = null,
) {
    val effectiveCommissionBps: Int?
        get() = vendor.commissionBps ?: platformSettings?.defaultCommissionBps

    val effectiveCommissionLabel: String
        get() = effectiveCommissionBps?.let(::formatCommissionBps) ?: "—"
}

class VendorStoreSettingsViewModel(
    initialVendor: ManagedVendor,
    private val vendorRepository: VendorRepository,
    private val catalogRepository: CatalogRepository,
    private val storageRepository: StorageRepository,
    private val imageCompressor: ImageCompressor,
    private val authRepository: AuthRepository,
    private val onVendorUpdated: (ManagedVendor) -> Unit = {},
) : ViewModel() {

    private val vendorId: Long = initialVendor.id

    private val _uiState = MutableStateFlow(VendorStoreSettingsUiState(vendor = initialVendor))
    val uiState: StateFlow<VendorStoreSettingsUiState> = _uiState.asStateFlow()

    private val _events = MutableSharedFlow<VendorStoreSettingsEvent>(extraBufferCapacity = 4)
    val events: SharedFlow<VendorStoreSettingsEvent> = _events.asSharedFlow()

    init {
        loadMetadata()
    }

    fun updateVendor(vendor: ManagedVendor) {
        if (vendor.id != vendorId) return
        _uiState.update { state ->
            state.copy(
                vendor = vendor,
                isSuspended = !vendor.isActive,
                isOpen = if (state.isTogglingOpen) state.isOpen else vendor.isOpen,
            )
        }
    }

    fun toggleStoreOpen(targetOpen: Boolean) {
        val current = _uiState.value
        if (current.isSuspended || !current.vendor.isActive || current.isTogglingOpen) return

        val previousOpen = current.isOpen
        _uiState.update {
            it.copy(
                isOpen = targetOpen,
                isTogglingOpen = true,
                errorMessage = null,
                saveSuccessMessage = null,
            )
        }

        viewModelScope.launch {
            vendorRepository.setVendorOpen(vendorId, targetOpen).fold(
                onSuccess = { updatedVendor ->
                    _uiState.update {
                        it.copy(
                            vendor = updatedVendor,
                            isSuspended = !updatedVendor.isActive,
                            isOpen = updatedVendor.isOpen,
                            isTogglingOpen = false,
                            errorMessage = null,
                        )
                    }
                    onVendorUpdated(updatedVendor)
                },
                onFailure = { error ->
                    _uiState.update {
                        it.copy(
                            isOpen = previousOpen,
                            isTogglingOpen = false,
                            errorMessage = error.message ?: "Unable to update store status.",
                        )
                    }
                },
            )
        }
    }

    fun onNameChange(value: String) {
        _uiState.update {
            it.copy(name = value, nameError = null, errorMessage = null, saveSuccessMessage = null)
        }
    }

    fun onDescriptionChange(value: String) {
        _uiState.update {
            it.copy(description = value, errorMessage = null, saveSuccessMessage = null)
        }
    }

    fun toggleCategoryTag(tag: String) {
        val normalized = tag.trim()
        if (normalized.isEmpty()) return
        _uiState.update { state ->
            val exists = state.categoryTags.any { it.equals(normalized, ignoreCase = true) }
            val updatedTags = if (exists) {
                state.categoryTags.filterNot { it.equals(normalized, ignoreCase = true) }
            } else {
                state.categoryTags + normalized
            }
            state.copy(categoryTags = updatedTags, saveSuccessMessage = null)
        }
    }

    fun onCustomTagInputChange(value: String) {
        _uiState.update { it.copy(customTagInput = value) }
    }

    fun addCustomTag() {
        val cleaned = _uiState.value.customTagInput.trim()
        if (cleaned.isEmpty()) return
        _uiState.update { state ->
            val updatedTags = if (state.categoryTags.any { it.equals(cleaned, ignoreCase = true) }) {
                state.categoryTags
            } else {
                state.categoryTags + cleaned
            }
            state.copy(
                categoryTags = updatedTags,
                customTagInput = "",
                saveSuccessMessage = null,
            )
        }
    }

    fun removeCategoryTag(tag: String) {
        _uiState.update { state ->
            state.copy(
                categoryTags = state.categoryTags.filterNot { it.equals(tag, ignoreCase = true) },
                saveSuccessMessage = null,
            )
        }
    }

    fun onCampusLocationSelected(locationId: Long?) {
        _uiState.update { it.copy(campusLocationId = locationId, saveSuccessMessage = null) }
    }

    fun onAddressNotesChange(value: String) {
        _uiState.update { it.copy(addressNotes = value, saveSuccessMessage = null) }
    }

    fun onMinOrderInputChange(value: String) {
        _uiState.update {
            it.copy(minOrderInput = value, minOrderError = null, errorMessage = null, saveSuccessMessage = null)
        }
    }

    fun onPrepTimeMinInputChange(value: String) {
        _uiState.update {
            it.copy(
                prepTimeMinInput = value,
                prepTimeMinError = null,
                prepTimeMaxError = null,
                errorMessage = null,
                saveSuccessMessage = null,
            )
        }
    }

    fun onPrepTimeMaxInputChange(value: String) {
        _uiState.update {
            it.copy(
                prepTimeMaxInput = value,
                prepTimeMaxError = null,
                errorMessage = null,
                saveSuccessMessage = null,
            )
        }
    }

    fun removeCoverPhoto() {
        _uiState.update { it.copy(coverImageUrl = null, photoError = null, saveSuccessMessage = null) }
    }

    fun removeLogoPhoto() {
        _uiState.update { it.copy(logoImageUrl = null, photoError = null, saveSuccessMessage = null) }
    }

    fun uploadCoverPhoto(uriString: String) {
        if (_uiState.value.isUploadingCover) return
        _uiState.update { it.copy(isUploadingCover = true, photoError = null, saveSuccessMessage = null) }

        viewModelScope.launch {
            val bytes = imageCompressor.compressUriToJpeg(uriString).getOrElse { error ->
                _uiState.update {
                    it.copy(
                        isUploadingCover = false,
                        photoError = error.message ?: "Unable to process selected cover photo.",
                    )
                }
                return@launch
            }

            val relativePath = "cover_${UUID.randomUUID()}.jpg"
            storageRepository.uploadVendorAsset(
                vendorId = vendorId,
                relativePath = relativePath,
                bytes = bytes,
            ).fold(
                onSuccess = { publicUrl ->
                    _uiState.update {
                        it.copy(
                            coverImageUrl = publicUrl,
                            isUploadingCover = false,
                            photoError = null,
                        )
                    }
                },
                onFailure = { error ->
                    _uiState.update {
                        it.copy(
                            isUploadingCover = false,
                            photoError = error.message ?: "Unable to upload cover photo.",
                        )
                    }
                },
            )
        }
    }

    fun uploadLogoPhoto(uriString: String) {
        if (_uiState.value.isUploadingLogo) return
        _uiState.update { it.copy(isUploadingLogo = true, photoError = null, saveSuccessMessage = null) }

        viewModelScope.launch {
            val bytes = imageCompressor.compressUriToJpeg(uriString).getOrElse { error ->
                _uiState.update {
                    it.copy(
                        isUploadingLogo = false,
                        photoError = error.message ?: "Unable to process selected logo photo.",
                    )
                }
                return@launch
            }

            val relativePath = "logo_${UUID.randomUUID()}.jpg"
            storageRepository.uploadVendorAsset(
                vendorId = vendorId,
                relativePath = relativePath,
                bytes = bytes,
            ).fold(
                onSuccess = { publicUrl ->
                    _uiState.update {
                        it.copy(
                            logoImageUrl = publicUrl,
                            isUploadingLogo = false,
                            photoError = null,
                        )
                    }
                },
                onFailure = { error ->
                    _uiState.update {
                        it.copy(
                            isUploadingLogo = false,
                            photoError = error.message ?: "Unable to upload logo photo.",
                        )
                    }
                },
            )
        }
    }

    fun save() {
        val state = _uiState.value
        if (state.isSaving || state.isUploadingCover || state.isUploadingLogo) return

        val trimmedName = state.name.trim()
        val parsedMinOrder = parseCediInputToPesewas(state.minOrderInput)
        val parsedPrepMin = state.prepTimeMinInput.trim().toIntOrNull()
        val parsedPrepMax = state.prepTimeMaxInput.trim().toIntOrNull()

        val nameError = if (trimmedName.isEmpty()) "Store name is required." else null
        val minOrderError = if (parsedMinOrder == null) {
            "Enter a valid GH₵ minimum order (e.g. 20.00)."
        } else {
            null
        }
        val prepTimeMinError = if (parsedPrepMin == null || parsedPrepMin < 0) {
            "Enter a valid minimum prep time (0 or more minutes)."
        } else {
            null
        }
        val prepTimeMaxError = when {
            parsedPrepMax == null || parsedPrepMax < 0 ->
                "Enter a valid maximum prep time."
            parsedPrepMin != null && parsedPrepMax < parsedPrepMin ->
                "Maximum prep time must be at least minimum prep time."
            else -> null
        }

        if (nameError != null || minOrderError != null || prepTimeMinError != null || prepTimeMaxError != null) {
            _uiState.update {
                it.copy(
                    nameError = nameError,
                    minOrderError = minOrderError,
                    prepTimeMinError = prepTimeMinError,
                    prepTimeMaxError = prepTimeMaxError,
                    saveSuccessMessage = null,
                )
            }
            return
        }

        val patch = VendorProfileUpdatePatch(
            name = trimmedName,
            description = state.description.trim().takeIf { it.isNotEmpty() },
            categoryTags = state.categoryTags,
            coverImageUrl = state.coverImageUrl?.trim()?.takeIf { it.isNotEmpty() },
            logoImageUrl = state.logoImageUrl?.trim()?.takeIf { it.isNotEmpty() },
            campusLocationId = state.campusLocationId,
            addressNotes = state.addressNotes.trim().takeIf { it.isNotEmpty() },
            minOrderPesewas = parsedMinOrder!!,
            prepTimeMin = parsedPrepMin!!,
            prepTimeMax = parsedPrepMax!!,
        )

        _uiState.update {
            it.copy(
                isSaving = true,
                nameError = null,
                minOrderError = null,
                prepTimeMinError = null,
                prepTimeMaxError = null,
                errorMessage = null,
                saveSuccessMessage = null,
            )
        }

        viewModelScope.launch {
            vendorRepository.updateVendorProfile(vendorId, patch).fold(
                onSuccess = { updatedVendor ->
                    _uiState.update {
                        it.copy(
                            vendor = updatedVendor,
                            isSuspended = !updatedVendor.isActive,
                            isOpen = updatedVendor.isOpen,
                            name = updatedVendor.name,
                            description = updatedVendor.description.orEmpty(),
                            categoryTags = updatedVendor.categoryTags,
                            coverImageUrl = updatedVendor.coverImageUrl,
                            logoImageUrl = updatedVendor.logoImageUrl,
                            campusLocationId = updatedVendor.campusLocationId,
                            addressNotes = updatedVendor.addressNotes.orEmpty(),
                            minOrderInput = formatPesewasAsCediInput(updatedVendor.minOrderPesewas),
                            prepTimeMinInput = updatedVendor.prepTimeMin.toString(),
                            prepTimeMaxInput = updatedVendor.prepTimeMax.toString(),
                            isSaving = false,
                            errorMessage = null,
                            saveSuccessMessage = "Store settings saved.",
                        )
                    }
                    onVendorUpdated(updatedVendor)
                    _events.emit(VendorStoreSettingsEvent.Saved)
                },
                onFailure = { error ->
                    _uiState.update {
                        it.copy(
                            isSaving = false,
                            errorMessage = error.message ?: "Unable to save store settings. Please try again.",
                        )
                    }
                },
            )
        }
    }

    fun signOut() {
        if (_uiState.value.isSigningOut) return
        _uiState.update { it.copy(isSigningOut = true, errorMessage = null) }

        viewModelScope.launch {
            authRepository.signOut().fold(
                onSuccess = {
                    _uiState.update { it.copy(isSigningOut = false) }
                    _events.emit(VendorStoreSettingsEvent.SignedOut)
                },
                onFailure = { error ->
                    _uiState.update {
                        it.copy(
                            isSigningOut = false,
                            errorMessage = error.message ?: "Unable to sign out right now.",
                        )
                    }
                },
            )
        }
    }

    fun dismissFeedback() {
        _uiState.update {
            it.copy(
                errorMessage = null,
                photoError = null,
                saveSuccessMessage = null,
            )
        }
    }

    private fun loadMetadata() {
        viewModelScope.launch {
            val locationsResult = catalogRepository.getCampusLocations()
            val settingsResult = catalogRepository.getPlatformSettings()

            _uiState.update { state ->
                state.copy(
                    campusLocations = locationsResult.getOrDefault(state.campusLocations)
                        .filter { it.isActive }
                        .sortedBy { it.sortOrder },
                    platformSettings = settingsResult.getOrNull() ?: state.platformSettings,
                    isLoadingMetadata = false,
                )
            }
        }
    }

    companion object {
        val QUICK_CATEGORY_TAGS = listOf(
            "Rice",
            "Local",
            "Grill",
            "Fast Food",
            "Drinks",
            "Breakfast",
            "Pastries",
            "Healthy",
        )
    }
}
