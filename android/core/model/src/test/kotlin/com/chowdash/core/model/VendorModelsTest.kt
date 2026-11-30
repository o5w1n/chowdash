package com.chowdash.core.model

import kotlinx.serialization.json.Json
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class VendorModelsTest {

    private val json = Json { ignoreUnknownKeys = true }

    @Test
    fun `parseCediInputToPesewas parses valid integer and decimal GHc strings accurately`() {
        assertEquals(3550, parseCediInputToPesewas("35.50"))
        assertEquals(1200, parseCediInputToPesewas("12"))
        assertEquals(1250, parseCediInputToPesewas("12.5"))
        assertEquals(0, parseCediInputToPesewas("0"))
        assertEquals(5, parseCediInputToPesewas("0.05"))
        assertEquals(3550, parseCediInputToPesewas("  35.50  "))
    }

    @Test
    fun `parseCediInputToPesewas rejects blank, negative, more than 2 decimals, non-digits, and overflow`() {
        assertNull(parseCediInputToPesewas(""))
        assertNull(parseCediInputToPesewas("   "))
        assertNull(parseCediInputToPesewas("-5"))
        assertNull(parseCediInputToPesewas("12.345"))
        assertNull(parseCediInputToPesewas("abc"))
        assertNull(parseCediInputToPesewas("999999999999"))
        assertNull(parseCediInputToPesewas("12.3.4"))
        assertNull(parseCediInputToPesewas(".50"))
        assertNull(parseCediInputToPesewas("12."))
    }

    @Test
    fun `formatPesewasAsCediInput formats pesewas without currency symbol`() {
        assertEquals("35.50", formatPesewasAsCediInput(3550))
        assertEquals("0.05", formatPesewasAsCediInput(5))
        assertEquals("0.00", formatPesewasAsCediInput(0))
        assertEquals("12.00", formatPesewasAsCediInput(1200))
    }

    @Test
    fun `generateVendorSlug normalizes punctuation, supports suffix, and falls back for blank`() {
        assertEquals("mama-efuas-kitchen", generateVendorSlug("Mama Efua's Kitchen!"))
        assertEquals("mama-efuas-kitchen-2", generateVendorSlug("Mama Efua's Kitchen!", suffix = "2"))
        assertEquals("vendor-store", generateVendorSlug("   "))
        assertEquals("vendor-store", generateVendorSlug("!!!"))
        assertEquals("vendor-store-2", generateVendorSlug("   ", suffix = "2"))
    }

    @Test
    fun `resolvePrimaryManagedVendor prioritizes approved active over suspended, pending, rejected with newest tiebreak`() {
        assertNull(resolvePrimaryManagedVendor(emptyList()))

        val rejectedOld = sampleManagedVendor(
            id = 1L,
            approvalStatus = ApprovalStatus.REJECTED,
            isActive = false,
            createdAt = "2026-11-01T10:00:00Z",
        )
        val rejectedNew = sampleManagedVendor(
            id = 2L,
            approvalStatus = ApprovalStatus.REJECTED,
            isActive = false,
            createdAt = "2026-11-05T10:00:00Z",
        )
        val pendingOld = sampleManagedVendor(
            id = 3L,
            approvalStatus = ApprovalStatus.PENDING,
            isActive = false,
            createdAt = "2026-11-02T10:00:00Z",
        )
        val pendingNewLowId = sampleManagedVendor(
            id = 4L,
            approvalStatus = ApprovalStatus.PENDING,
            isActive = false,
            createdAt = "2026-11-06T10:00:00Z",
        )
        val pendingNewHighId = sampleManagedVendor(
            id = 9L,
            approvalStatus = ApprovalStatus.PENDING,
            isActive = false,
            createdAt = "2026-11-06T10:00:00Z",
        )
        val approvedSuspended = sampleManagedVendor(
            id = 5L,
            approvalStatus = ApprovalStatus.APPROVED,
            isActive = false,
            createdAt = "2026-11-01T08:00:00Z",
        )
        val approvedActive = sampleManagedVendor(
            id = 6L,
            approvalStatus = ApprovalStatus.APPROVED,
            isActive = true,
            createdAt = "2026-10-01T08:00:00Z",
        )

        assertEquals(
            approvedActive,
            resolvePrimaryManagedVendor(
                listOf(rejectedNew, pendingNewHighId, approvedSuspended, approvedActive),
            ),
        )
        assertEquals(
            approvedSuspended,
            resolvePrimaryManagedVendor(listOf(rejectedNew, pendingNewHighId, approvedSuspended)),
        )
        assertEquals(
            pendingNewHighId,
            resolvePrimaryManagedVendor(listOf(rejectedNew, pendingOld, pendingNewLowId, pendingNewHighId)),
        )
        assertEquals(
            rejectedNew,
            resolvePrimaryManagedVendor(listOf(rejectedOld, rejectedNew)),
        )
    }

    @Test
    fun `OrderStatus toVendorOrderTab excludes unpaid MoMo statuses and maps queue tabs`() {
        assertNull(OrderStatus.PENDING_PAYMENT.toVendorOrderTab())
        assertNull(OrderStatus.PAYMENT_FAILED.toVendorOrderTab())

        assertEquals(VendorOrderTab.NEW, OrderStatus.PLACED.toVendorOrderTab())

        assertEquals(VendorOrderTab.ACTIVE, OrderStatus.ACCEPTED.toVendorOrderTab())
        assertEquals(VendorOrderTab.ACTIVE, OrderStatus.PREPARING.toVendorOrderTab())
        assertEquals(VendorOrderTab.ACTIVE, OrderStatus.READY_FOR_PICKUP.toVendorOrderTab())
        assertEquals(VendorOrderTab.ACTIVE, OrderStatus.PICKED_UP.toVendorOrderTab())

        assertEquals(VendorOrderTab.HISTORY, OrderStatus.DELIVERED.toVendorOrderTab())
        assertEquals(VendorOrderTab.HISTORY, OrderStatus.CANCELLED.toVendorOrderTab())
    }

    @Test
    fun `validateOptionGroupDraft enforces name and selection bounds including required rule`() {
        assertTrue(validateOptionGroupDraft("", isRequired = false, minSelect = 0, maxSelect = 1) is OptionGroupDraftValidationResult.Invalid)
        assertTrue(validateOptionGroupDraft("   ", isRequired = false, minSelect = 0, maxSelect = 1) is OptionGroupDraftValidationResult.Invalid)
        assertTrue(validateOptionGroupDraft("Extras", isRequired = false, minSelect = -1, maxSelect = 1) is OptionGroupDraftValidationResult.Invalid)
        assertTrue(validateOptionGroupDraft("Extras", isRequired = false, minSelect = 0, maxSelect = 0) is OptionGroupDraftValidationResult.Invalid)
        assertTrue(validateOptionGroupDraft("Extras", isRequired = false, minSelect = 2, maxSelect = 1) is OptionGroupDraftValidationResult.Invalid)
        assertTrue(validateOptionGroupDraft("Protein", isRequired = true, minSelect = 0, maxSelect = 1) is OptionGroupDraftValidationResult.Invalid)

        assertEquals(
            OptionGroupDraftValidationResult.Valid,
            validateOptionGroupDraft("Extras", isRequired = false, minSelect = 0, maxSelect = 2),
        )
        assertEquals(
            OptionGroupDraftValidationResult.Valid,
            validateOptionGroupDraft("Protein", isRequired = true, minSelect = 1, maxSelect = 1),
        )
    }

    @Test
    fun `calculateVendorEarningsSummary aggregates signed ledger entries accurately`() {
        val entries = listOf(
            VendorPayoutLedgerEntry(
                id = 1L,
                vendorId = 10L,
                orderId = 101L,
                entryType = VendorLedgerEntryType.ORDER_EARNING,
                amountPesewas = 4000,
                note = "Order #CD-000101",
                createdAt = "2026-11-30T10:00:00Z",
            ),
            VendorPayoutLedgerEntry(
                id = 2L,
                vendorId = 10L,
                orderId = 102L,
                entryType = VendorLedgerEntryType.ORDER_EARNING,
                amountPesewas = 2500,
                note = "Order #CD-000102",
                createdAt = "2026-11-30T11:00:00Z",
            ),
            VendorPayoutLedgerEntry(
                id = 3L,
                vendorId = 10L,
                orderId = null,
                entryType = VendorLedgerEntryType.PAYOUT_SETTLED,
                amountPesewas = -3000,
                note = "Weekly MoMo payout",
                createdAt = "2026-11-30T12:00:00Z",
            ),
            VendorPayoutLedgerEntry(
                id = 4L,
                vendorId = 10L,
                orderId = null,
                entryType = VendorLedgerEntryType.ADJUSTMENT,
                amountPesewas = -500,
                note = "Missing drink refund",
                createdAt = "2026-11-30T13:00:00Z",
            ),
        )

        val summary = calculateVendorEarningsSummary(entries)
        assertEquals(6500, summary.totalEarningsPesewas)
        assertEquals(3000, summary.totalSettledPesewas)
        assertEquals(-500, summary.totalAdjustmentsPesewas)
        assertEquals(3000, summary.balanceOwedPesewas)

        val empty = calculateVendorEarningsSummary(emptyList())
        assertEquals(VendorEarningsSummary(0, 0, 0, 0), empty)
    }

    @Test
    fun `Order JSON decodes vendor earnings fields and preserves defaults when omitted`() {
        val withEarningsJson = """
            {
              "id": 101,
              "order_code": "CD-000101",
              "customer_id": "cust-1",
              "vendor_id": 7,
              "fulfillment_mode": "pickup",
              "payment_method": "momo",
              "payment_status": "paid",
              "status": "placed",
              "subtotal_pesewas": 5000,
              "delivery_fee_pesewas": 0,
              "service_fee_pesewas": 200,
              "total_pesewas": 5200,
              "commission_bps": 1200,
              "commission_pesewas": 600,
              "vendor_net_pesewas": 4400,
              "rider_payout_pesewas": 0,
              "cancelled_by": "vendor"
            }
        """.trimIndent()

        val decoded = json.decodeFromString<Order>(withEarningsJson)
        assertEquals(1200, decoded.commissionBps)
        assertEquals(600, decoded.commissionPesewas)
        assertEquals(4400, decoded.vendorNetPesewas)
        assertEquals(0, decoded.riderPayoutPesewas)
        assertEquals("vendor", decoded.cancelledBy)

        val withoutEarningsJson = """
            {
              "id": 102,
              "order_code": "CD-000102",
              "customer_id": "cust-2",
              "vendor_id": 7,
              "fulfillment_mode": "delivery",
              "payment_method": "cod",
              "payment_status": "pending",
              "status": "placed",
              "subtotal_pesewas": 3000,
              "delivery_fee_pesewas": 800,
              "service_fee_pesewas": 200,
              "total_pesewas": 4000
            }
        """.trimIndent()

        val decodedDefaults = json.decodeFromString<Order>(withoutEarningsJson)
        assertEquals(0, decodedDefaults.commissionBps)
        assertEquals(0, decodedDefaults.commissionPesewas)
        assertEquals(0, decodedDefaults.vendorNetPesewas)
        assertEquals(0, decodedDefaults.riderPayoutPesewas)
        assertNull(decodedDefaults.cancelledBy)
    }

    @Test
    fun `Vendor DTOs decode snake_case Supabase JSON payloads`() {
        val vendor = json.decodeFromString<ManagedVendor>(
            """
            {
              "id": 7,
              "name": "Mama Efua's Kitchen",
              "slug": "mama-efuas-kitchen",
              "description": "Jollof & Waakye",
              "category_tags": ["Local", "Rice"],
              "campus_location_id": 2,
              "address_notes": "Block B Stall 4",
              "min_order_pesewas": 1500,
              "prep_time_min": 15,
              "prep_time_max": 25,
              "commission_bps": 1000,
              "approval_status": "approved",
              "reviewed_at": "2026-11-29T12:00:00Z",
              "rejection_reason": null,
              "is_open": true,
              "is_active": true,
              "rating_avg": 4.8,
              "rating_count": 32,
              "created_at": "2026-11-28T09:00:00Z"
            }
            """.trimIndent(),
        )
        assertEquals(7L, vendor.id)
        assertEquals(ApprovalStatus.APPROVED, vendor.approvalStatus)
        assertEquals(1000, vendor.commissionBps)
        assertTrue(vendor.isOpen)
        assertTrue(vendor.isActive)

        val staff = json.decodeFromString<VendorStaffMembership>(
            """{"vendor_id":7,"user_id":"user-1","staff_role":"owner"}""",
        )
        assertEquals(7L, staff.vendorId)
        assertEquals("user-1", staff.userId)
        assertEquals("owner", staff.staffRole)

        val contact = json.decodeFromString<ActiveOrderContact>(
            """{"order_id":101,"first_name":"Ama","phone":"+233240000001"}""",
        )
        assertEquals(101L, contact.orderId)
        assertEquals("Ama", contact.firstName)
        assertEquals("+233240000001", contact.phone)

        val entry = json.decodeFromString<VendorPayoutLedgerEntry>(
            """{"id":5,"vendor_id":7,"order_id":101,"entry_type":"order_earning","amount_pesewas":4400,"note":"Delivered","created_at":"2026-11-30T14:00:00Z"}""",
        )
        assertEquals(VendorLedgerEntryType.ORDER_EARNING, entry.entryType)
        assertEquals(4400, entry.amountPesewas)
    }

    private fun sampleManagedVendor(
        id: Long,
        approvalStatus: ApprovalStatus,
        isActive: Boolean,
        createdAt: String,
    ): ManagedVendor = ManagedVendor(
        id = id,
        name = "Vendor $id",
        slug = "vendor-$id",
        approvalStatus = approvalStatus,
        isActive = isActive,
        createdAt = createdAt,
    )
}
