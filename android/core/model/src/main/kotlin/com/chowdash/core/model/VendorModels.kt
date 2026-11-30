package com.chowdash.core.model

import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable
import java.util.Locale
import kotlin.math.abs

@Serializable
enum class ApprovalStatus(val wireValue: String) {
    @SerialName("pending")
    PENDING("pending"),

    @SerialName("approved")
    APPROVED("approved"),

    @SerialName("rejected")
    REJECTED("rejected"),
}

@Serializable
enum class VendorLedgerEntryType(val wireValue: String) {
    @SerialName("order_earning")
    ORDER_EARNING("order_earning"),

    @SerialName("payout_settled")
    PAYOUT_SETTLED("payout_settled"),

    @SerialName("adjustment")
    ADJUSTMENT("adjustment"),
}

@Serializable
data class ManagedVendor(
    @SerialName("id") val id: Long,
    @SerialName("name") val name: String,
    @SerialName("slug") val slug: String,
    @SerialName("description") val description: String? = null,
    @SerialName("category_tags") val categoryTags: List<String> = emptyList(),
    @SerialName("cover_image_url") val coverImageUrl: String? = null,
    @SerialName("logo_image_url") val logoImageUrl: String? = null,
    @SerialName("campus_location_id") val campusLocationId: Long? = null,
    @SerialName("address_notes") val addressNotes: String? = null,
    @SerialName("lat") val lat: Double? = null,
    @SerialName("lng") val lng: Double? = null,
    @SerialName("min_order_pesewas") val minOrderPesewas: Int = 0,
    @SerialName("prep_time_min") val prepTimeMin: Int = 15,
    @SerialName("prep_time_max") val prepTimeMax: Int = 30,
    @SerialName("commission_bps") val commissionBps: Int? = null,
    @SerialName("approval_status") val approvalStatus: ApprovalStatus = ApprovalStatus.PENDING,
    @SerialName("reviewed_by") val reviewedBy: String? = null,
    @SerialName("reviewed_at") val reviewedAt: String? = null,
    @SerialName("rejection_reason") val rejectionReason: String? = null,
    @SerialName("is_featured") val isFeatured: Boolean = false,
    @SerialName("is_open") val isOpen: Boolean = false,
    @SerialName("is_active") val isActive: Boolean = false,
    @SerialName("rating_avg") val ratingAvg: Double = 0.0,
    @SerialName("rating_count") val ratingCount: Int = 0,
    @SerialName("created_at") val createdAt: String = "",
    @SerialName("updated_at") val updatedAt: String? = null,
)

@Serializable
data class VendorStaffMembership(
    @SerialName("vendor_id") val vendorId: Long,
    @SerialName("user_id") val userId: String,
    @SerialName("staff_role") val staffRole: String,
)

@Serializable
data class ActiveOrderContact(
    @SerialName("order_id") val orderId: Long,
    @SerialName("first_name") val firstName: String? = null,
    @SerialName("phone") val phone: String? = null,
)

@Serializable
data class VendorPayoutLedgerEntry(
    @SerialName("id") val id: Long,
    @SerialName("vendor_id") val vendorId: Long,
    @SerialName("order_id") val orderId: Long? = null,
    @SerialName("entry_type") val entryType: VendorLedgerEntryType,
    @SerialName("amount_pesewas") val amountPesewas: Int,
    @SerialName("note") val note: String? = null,
    @SerialName("created_at") val createdAt: String,
)

data class VendorEarningsSummary(
    val totalEarningsPesewas: Int,
    val totalSettledPesewas: Int,
    val totalAdjustmentsPesewas: Int,
    val balanceOwedPesewas: Int,
)

enum class VendorOrderTab {
    NEW,
    ACTIVE,
    HISTORY,
}

sealed interface OptionGroupDraftValidationResult {
    data object Valid : OptionGroupDraftValidationResult
    data class Invalid(val reason: String) : OptionGroupDraftValidationResult
}

/**
 * Parses a non-negative GH₵ decimal string (up to 2 decimal places) strictly into integer
 * pesewas without using floating-point arithmetic.
 */
fun parseCediInputToPesewas(raw: String): Int? {
    val trimmed = raw.trim()
    if (trimmed.isEmpty()) return null

    val dotIndex = trimmed.indexOf('.')
    val wholePart: String
    val fracPart: String?
    if (dotIndex == -1) {
        wholePart = trimmed
        fracPart = null
    } else {
        if (trimmed.indexOf('.', dotIndex + 1) != -1) return null
        wholePart = trimmed.substring(0, dotIndex)
        fracPart = trimmed.substring(dotIndex + 1)
    }

    if (wholePart.isEmpty() || !wholePart.all { it in '0'..'9' }) return null
    if (fracPart != null && (fracPart.isEmpty() || fracPart.length > 2 || !fracPart.all { it in '0'..'9' })) {
        return null
    }

    val whole = wholePart.toLongOrNull() ?: return null
    if (whole > Int.MAX_VALUE / 100L) return null

    val fracPesewas = when {
        fracPart == null -> 0L
        fracPart.length == 1 -> (fracPart[0] - '0') * 10L
        else -> (fracPart[0] - '0') * 10L + (fracPart[1] - '0')
    }

    val total = whole * 100L + fracPesewas
    if (total > Int.MAX_VALUE.toLong()) return null
    return total.toInt()
}

/**
 * Formats integer pesewas into an editable GH₵ decimal string (e.g. `3550 -> "35.50"`).
 */
fun formatPesewasAsCediInput(pesewas: Int): String {
    val absPesewas = abs(pesewas.toLong())
    val cedis = absPesewas / 100L
    val remainder = (absPesewas % 100L).toString().padStart(2, '0')
    val sign = if (pesewas < 0) "-" else ""
    return "$sign$cedis.$remainder"
}

private val SLUG_NON_ALNUM_REGEX = Regex("[^a-z0-9]+")

/**
 * Normalizes a store name into a URL-safe slug, with an optional suffix and a safe fallback.
 */
fun generateVendorSlug(storeName: String, suffix: String? = null): String {
    val base = normalizeSlugSegment(storeName).ifEmpty { "vendor-store" }
    val cleanSuffix = suffix?.let(::normalizeSlugSegment).orEmpty()
    return if (cleanSuffix.isEmpty()) base else "$base-$cleanSuffix"
}

private fun normalizeSlugSegment(input: String): String = input
    .lowercase(Locale.US)
    .replace("'", "")
    .replace("\u2019", "")
    .replace(SLUG_NON_ALNUM_REGEX, "-")
    .trim('-')

/**
 * Selects the primary store to present to a vendor staff member:
 * `APPROVED && isActive` > `APPROVED && !isActive` > `PENDING` > `REJECTED`,
 * breaking ties by `createdAt` descending, then `id` descending.
 */
fun resolvePrimaryManagedVendor(vendors: List<ManagedVendor>): ManagedVendor? = vendors
    .sortedWith(
        compareBy<ManagedVendor> { vendor ->
            when {
                vendor.approvalStatus == ApprovalStatus.APPROVED && vendor.isActive -> 0
                vendor.approvalStatus == ApprovalStatus.APPROVED && !vendor.isActive -> 1
                vendor.approvalStatus == ApprovalStatus.PENDING -> 2
                else -> 3
            }
        }
            .thenByDescending { it.createdAt }
            .thenByDescending { it.id },
    )
    .firstOrNull()

/**
 * Maps an [OrderStatus] to its vendor kitchen queue tab, or `null` for unpaid MoMo orders
 * that must never appear in the kitchen queue.
 */
fun OrderStatus.toVendorOrderTab(): VendorOrderTab? = when (this) {
    OrderStatus.PENDING_PAYMENT, OrderStatus.PAYMENT_FAILED -> null
    OrderStatus.PLACED -> VendorOrderTab.NEW
    OrderStatus.ACCEPTED,
    OrderStatus.PREPARING,
    OrderStatus.READY_FOR_PICKUP,
    OrderStatus.PICKED_UP,
    -> VendorOrderTab.ACTIVE
    OrderStatus.DELIVERED, OrderStatus.CANCELLED -> VendorOrderTab.HISTORY
}

/**
 * Validates option-group draft bounds so UI state matches backend constraints and `create_order`.
 */
fun validateOptionGroupDraft(
    name: String,
    isRequired: Boolean,
    minSelect: Int,
    maxSelect: Int,
): OptionGroupDraftValidationResult = when {
    name.isBlank() -> OptionGroupDraftValidationResult.Invalid("Option group name is required")
    minSelect < 0 -> OptionGroupDraftValidationResult.Invalid("Minimum selections cannot be negative")
    maxSelect < 1 -> OptionGroupDraftValidationResult.Invalid("Maximum selections must be at least 1")
    maxSelect < minSelect -> OptionGroupDraftValidationResult.Invalid("Maximum selections must be at least minimum selections")
    isRequired && minSelect < 1 -> OptionGroupDraftValidationResult.Invalid("Required option groups must require at least 1 selection")
    else -> OptionGroupDraftValidationResult.Valid
}

/**
 * Computes earnings totals and net balance owed from signed `vendor_payout_ledger` entries.
 */
fun calculateVendorEarningsSummary(entries: List<VendorPayoutLedgerEntry>): VendorEarningsSummary {
    val totalEarnings = entries
        .filter { it.entryType == VendorLedgerEntryType.ORDER_EARNING }
        .sumOf { it.amountPesewas }
    val totalSettled = entries
        .filter { it.entryType == VendorLedgerEntryType.PAYOUT_SETTLED }
        .sumOf { -it.amountPesewas }
    val totalAdjustments = entries
        .filter { it.entryType == VendorLedgerEntryType.ADJUSTMENT }
        .sumOf { it.amountPesewas }
    val balanceOwed = entries.sumOf { it.amountPesewas }
    return VendorEarningsSummary(
        totalEarningsPesewas = totalEarnings,
        totalSettledPesewas = totalSettled,
        totalAdjustmentsPesewas = totalAdjustments,
        balanceOwedPesewas = balanceOwed,
    )
}
