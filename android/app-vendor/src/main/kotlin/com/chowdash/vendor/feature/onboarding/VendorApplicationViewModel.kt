package com.chowdash.vendor.feature.onboarding

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.chowdash.core.model.CampusLocation
import com.chowdash.core.model.generateVendorSlug
import com.chowdash.core.supabase.AppError
import com.chowdash.core.supabase.AppErrorException
import com.chowdash.core.supabase.ApplyAsVendorRequest
import com.chowdash.core.supabase.AuthRepository
import com.chowdash.core.supabase.CatalogRepository
import com.chowdash.core.supabase.VendorRepository
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.receiveAsFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import java.util.Locale

data class VendorApplicationUiState(
    val isLoadingInitial: Boolean = true,
    val name: String = "",
    val slug: String = "",
    val isSlugManuallyEdited: Boolean = false,
    val description: String = "",
    val selectedTags: List<String> = emptyList(),
    val customTagInput: String = "",
    val campusLocations: List<CampusLocation> = emptyList(),
    val selectedCampusLocationId: Long? = null,
    val addressNotes: String = "",
    val phone: String = "",
    val nameError: String? = null,
    val slugError: String? = null,
    val phoneError: String? = null,
    val generalError: String? = null,
    val isSubmitting: Boolean = false,
    val isReapplication: Boolean = false,
)

sealed interface VendorApplicationEvent {
    data object NavigateToGate : VendorApplicationEvent
}

class VendorApplicationViewModel(
    private val authRepository: AuthRepository,
    private val catalogRepository: CatalogRepository,
    private val vendorRepository: VendorRepository,
    private val prefillVendorId: Long? = null,
) : ViewModel() {

    private val _uiState = MutableStateFlow(VendorApplicationUiState())
    val uiState: StateFlow<VendorApplicationUiState> = _uiState.asStateFlow()

    private val _events = Channel<VendorApplicationEvent>(Channel.BUFFERED)
    val events: Flow<VendorApplicationEvent> = _events.receiveAsFlow()

    init {
        loadInitialData()
    }

    private fun loadInitialData() {
        viewModelScope.launch {
            val locations = catalogRepository.getCampusLocations().getOrDefault(emptyList())
            val profilePhone = authRepository.getProfile().getOrNull()?.phone.orEmpty()
            val prefillVendor = prefillVendorId?.let { targetId ->
                vendorRepository.getManagedVendors()
                    .getOrNull()
                    ?.firstOrNull { it.id == targetId }
            }

            _uiState.update { current ->
                if (prefillVendor != null) {
                    current.copy(
                        isLoadingInitial = false,
                        campusLocations = locations,
                        name = prefillVendor.name,
                        slug = generateVendorSlug(prefillVendor.name, "2"),
                        isSlugManuallyEdited = false,
                        description = prefillVendor.description.orEmpty(),
                        selectedTags = prefillVendor.categoryTags,
                        selectedCampusLocationId = prefillVendor.campusLocationId,
                        addressNotes = prefillVendor.addressNotes.orEmpty(),
                        phone = current.phone.ifBlank { profilePhone },
                        isReapplication = true,
                    )
                } else {
                    current.copy(
                        isLoadingInitial = false,
                        campusLocations = locations,
                        phone = current.phone.ifBlank { profilePhone },
                    )
                }
            }
        }
    }

    fun onNameChange(value: String) {
        _uiState.update { current ->
            val updatedSlug = if (current.isSlugManuallyEdited) {
                current.slug
            } else if (value.isBlank()) {
                ""
            } else {
                generateVendorSlug(value)
            }
            current.copy(
                name = value,
                slug = updatedSlug,
                nameError = null,
                slugError = if (current.isSlugManuallyEdited) current.slugError else null,
                generalError = null,
            )
        }
    }

    fun onSlugChange(value: String) {
        _uiState.update {
            it.copy(
                slug = value,
                isSlugManuallyEdited = true,
                slugError = null,
                generalError = null,
            )
        }
    }

    fun onDescriptionChange(value: String) {
        _uiState.update { it.copy(description = value, generalError = null) }
    }

    fun toggleCategoryTag(tag: String) {
        val clean = tag.trim()
        if (clean.isEmpty()) return
        _uiState.update { current ->
            val existing = current.selectedTags.firstOrNull { it.equals(clean, ignoreCase = true) }
            val updated = if (existing != null) {
                current.selectedTags.filterNot { it.equals(clean, ignoreCase = true) }
            } else {
                current.selectedTags + clean
            }
            current.copy(selectedTags = updated, generalError = null)
        }
    }

    fun onCustomTagInputChange(value: String) {
        _uiState.update { it.copy(customTagInput = value) }
    }

    fun addCustomTag() {
        _uiState.update { current ->
            val clean = current.customTagInput.trim()
            if (clean.isEmpty()) {
                current.copy(customTagInput = "")
            } else if (current.selectedTags.any { it.equals(clean, ignoreCase = true) }) {
                current.copy(customTagInput = "")
            } else {
                current.copy(
                    selectedTags = current.selectedTags + clean,
                    customTagInput = "",
                    generalError = null,
                )
            }
        }
    }

    fun removeCategoryTag(tag: String) {
        _uiState.update { current ->
            current.copy(
                selectedTags = current.selectedTags.filterNot { it.equals(tag, ignoreCase = true) },
            )
        }
    }

    fun onCampusLocationSelected(locationId: Long?) {
        _uiState.update { it.copy(selectedCampusLocationId = locationId, generalError = null) }
    }

    fun onAddressNotesChange(value: String) {
        _uiState.update { it.copy(addressNotes = value, generalError = null) }
    }

    fun onPhoneChange(value: String) {
        _uiState.update { it.copy(phone = value, phoneError = null, generalError = null) }
    }

    fun submit() {
        val snapshot = _uiState.value
        if (snapshot.isSubmitting) return

        val cleanName = snapshot.name.trim()
        val cleanSlug = snapshot.slug.trim().lowercase(Locale.US)
        val cleanPhone = snapshot.phone.trim()

        val nameError = if (cleanName.isEmpty()) "Store name is required." else null
        val slugError = when {
            cleanSlug.isEmpty() -> "Store URL slug is required."
            !VALID_SLUG_REGEX.matches(cleanSlug) -> "Use lowercase letters, numbers, and hyphens only."
            else -> null
        }
        val phoneError = if (cleanPhone.isEmpty()) "Contact phone number is required." else null

        if (nameError != null || slugError != null || phoneError != null) {
            _uiState.update {
                it.copy(
                    nameError = nameError,
                    slugError = slugError,
                    phoneError = phoneError,
                    generalError = null,
                )
            }
            return
        }

        val request = ApplyAsVendorRequest(
            name = cleanName,
            slug = cleanSlug,
            description = snapshot.description.trim().takeIf { it.isNotEmpty() },
            categoryTags = snapshot.selectedTags,
            campusLocationId = snapshot.selectedCampusLocationId,
            addressNotes = snapshot.addressNotes.trim().takeIf { it.isNotEmpty() },
            phone = cleanPhone,
        )

        viewModelScope.launch {
            _uiState.update {
                it.copy(
                    isSubmitting = true,
                    nameError = null,
                    slugError = null,
                    phoneError = null,
                    generalError = null,
                )
            }

            vendorRepository.applyAsVendor(request).fold(
                onSuccess = {
                    _uiState.update { it.copy(isSubmitting = false) }
                    _events.send(VendorApplicationEvent.NavigateToGate)
                },
                onFailure = { error ->
                    val appError = (error as? AppErrorException)?.error
                    if (appError is AppError.Validation && appError.code == DUPLICATE_SLUG_SQLSTATE) {
                        _uiState.update {
                            it.copy(
                                isSubmitting = false,
                                slugError = DUPLICATE_SLUG_ERROR,
                                generalError = null,
                            )
                        }
                    } else {
                        _uiState.update {
                            it.copy(
                                isSubmitting = false,
                                generalError = error.message
                                    ?: "Unable to submit application. Please try again.",
                            )
                        }
                    }
                },
            )
        }
    }

    companion object {
        const val DUPLICATE_SLUG_SQLSTATE = "23505"
        const val DUPLICATE_SLUG_ERROR =
            "That store URL slug is already taken. Try a slightly different slug."

        val DEFAULT_CATEGORY_CHIPS = listOf(
            "Jollof & Rice",
            "Local Dishes",
            "Grills & Shawarma",
            "Fast Food",
            "Drinks & Smoothies",
            "Pastries & Snacks",
        )

        private val VALID_SLUG_REGEX = Regex("^[a-z0-9]+(?:-[a-z0-9]+)*$")
    }
}
