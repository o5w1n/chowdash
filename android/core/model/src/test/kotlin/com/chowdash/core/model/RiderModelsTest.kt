package com.chowdash.core.model

import kotlinx.serialization.json.Json
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class RiderModelsTest {

    private val json = Json { ignoreUnknownKeys = true }

    @Test
    fun `isCodLimitReached returns false below limit and true at or above limit`() {
        assertFalse(isCodLimitReached(cashOnHandPesewas = 29999, riderCashLimitPesewas = 30000))
        assertTrue(isCodLimitReached(cashOnHandPesewas = 30000, riderCashLimitPesewas = 30000))
        assertTrue(isCodLimitReached(cashOnHandPesewas = 35000, riderCashLimitPesewas = 30000))
    }

    @Test
    fun `OrderStatus isRiderActiveStatus covers all nine order statuses`() {
        assertTrue(OrderStatus.PLACED.isRiderActiveStatus())
        assertTrue(OrderStatus.ACCEPTED.isRiderActiveStatus())
        assertTrue(OrderStatus.PREPARING.isRiderActiveStatus())
        assertTrue(OrderStatus.READY_FOR_PICKUP.isRiderActiveStatus())
        assertTrue(OrderStatus.PICKED_UP.isRiderActiveStatus())

        assertFalse(OrderStatus.PENDING_PAYMENT.isRiderActiveStatus())
        assertFalse(OrderStatus.PAYMENT_FAILED.isRiderActiveStatus())
        assertFalse(OrderStatus.DELIVERED.isRiderActiveStatus())
        assertFalse(OrderStatus.CANCELLED.isRiderActiveStatus())
    }

    @Test
    fun `Order isClaimableOpenDelivery accepts unassigned preparing or ready delivery orders only`() {
        assertTrue(
            sampleOrder(
                fulfillmentMode = FulfillmentMode.DELIVERY,
                riderId = null,
                status = OrderStatus.PREPARING,
            ).isClaimableOpenDelivery(),
        )
        assertTrue(
            sampleOrder(
                fulfillmentMode = FulfillmentMode.DELIVERY,
                riderId = null,
                status = OrderStatus.READY_FOR_PICKUP,
            ).isClaimableOpenDelivery(),
        )

        assertFalse(
            sampleOrder(
                fulfillmentMode = FulfillmentMode.PICKUP,
                riderId = null,
                status = OrderStatus.READY_FOR_PICKUP,
            ).isClaimableOpenDelivery(),
        )
        assertFalse(
            sampleOrder(
                fulfillmentMode = FulfillmentMode.DELIVERY,
                riderId = "rider-1",
                status = OrderStatus.READY_FOR_PICKUP,
            ).isClaimableOpenDelivery(),
        )
        assertFalse(
            sampleOrder(
                fulfillmentMode = FulfillmentMode.DELIVERY,
                riderId = null,
                status = OrderStatus.PLACED,
            ).isClaimableOpenDelivery(),
        )
        assertFalse(
            sampleOrder(
                fulfillmentMode = FulfillmentMode.DELIVERY,
                riderId = null,
                status = OrderStatus.PICKED_UP,
            ).isClaimableOpenDelivery(),
        )
        assertFalse(
            sampleOrder(
                fulfillmentMode = FulfillmentMode.DELIVERY,
                riderId = null,
                status = OrderStatus.DELIVERED,
            ).isClaimableOpenDelivery(),
        )
        assertFalse(
            sampleOrder(
                fulfillmentMode = FulfillmentMode.DELIVERY,
                riderId = null,
                status = OrderStatus.CANCELLED,
            ).isClaimableOpenDelivery(),
        )
    }

    @Test
    fun `calculateRiderEarningsSummary aggregates signed payout ledger entries accurately`() {
        val entries = listOf(
            RiderPayoutLedgerEntry(
                id = 1L,
                riderId = "rider-1",
                orderId = 101L,
                entryType = RiderPayoutEntryType.DELIVERY_EARNING,
                amountPesewas = 800,
                note = "Delivery #CD-000101",
                recordedBy = null,
                createdAt = "2026-12-01T10:00:00Z",
            ),
            RiderPayoutLedgerEntry(
                id = 2L,
                riderId = "rider-1",
                orderId = 102L,
                entryType = RiderPayoutEntryType.DELIVERY_EARNING,
                amountPesewas = 1200,
                note = "Delivery #CD-000102",
                recordedBy = null,
                createdAt = "2026-12-01T11:00:00Z",
            ),
            RiderPayoutLedgerEntry(
                id = 3L,
                riderId = "rider-1",
                orderId = null,
                entryType = RiderPayoutEntryType.PAYOUT_SETTLED,
                amountPesewas = -1500,
                note = "MoMo settlement",
                recordedBy = "admin-1",
                createdAt = "2026-12-01T12:00:00Z",
            ),
            RiderPayoutLedgerEntry(
                id = 4L,
                riderId = "rider-1",
                orderId = null,
                entryType = RiderPayoutEntryType.ADJUSTMENT,
                amountPesewas = 100,
                note = "Rain bonus",
                recordedBy = "admin-1",
                createdAt = "2026-12-01T13:00:00Z",
            ),
        )

        val summary = calculateRiderEarningsSummary(entries)
        assertEquals(2000, summary.totalEarningsPesewas)
        assertEquals(1500, summary.totalSettledPesewas)
        assertEquals(100, summary.totalAdjustmentsPesewas)
        assertEquals(600, summary.balanceOwedPesewas)

        assertEquals(
            RiderEarningsSummary(0, 0, 0, 0),
            calculateRiderEarningsSummary(emptyList()),
        )
    }

    @Test
    fun `calculateRiderCashSummary aggregates signed cash ledger entries accurately`() {
        val entries = listOf(
            RiderCashLedgerEntry(
                id = 1L,
                riderId = "rider-1",
                orderId = 201L,
                entryType = RiderCashEntryType.COD_COLLECTED,
                amountPesewas = 4500,
                note = "COD #CD-000201",
                recordedBy = null,
                createdAt = "2026-12-01T10:00:00Z",
            ),
            RiderCashLedgerEntry(
                id = 2L,
                riderId = "rider-1",
                orderId = 202L,
                entryType = RiderCashEntryType.COD_COLLECTED,
                amountPesewas = 3000,
                note = "COD #CD-000202",
                recordedBy = null,
                createdAt = "2026-12-01T11:00:00Z",
            ),
            RiderCashLedgerEntry(
                id = 3L,
                riderId = "rider-1",
                orderId = null,
                entryType = RiderCashEntryType.CASH_REMITTED,
                amountPesewas = -5000,
                note = "Remitted to finance desk",
                recordedBy = "admin-1",
                createdAt = "2026-12-01T12:00:00Z",
            ),
            RiderCashLedgerEntry(
                id = 4L,
                riderId = "rider-1",
                orderId = null,
                entryType = RiderCashEntryType.ADJUSTMENT,
                amountPesewas = -200,
                note = "Change adjustment",
                recordedBy = "admin-1",
                createdAt = "2026-12-01T13:00:00Z",
            ),
        )

        val summary = calculateRiderCashSummary(entries)
        assertEquals(7500, summary.totalCodCollectedPesewas)
        assertEquals(5000, summary.totalRemittedPesewas)
        assertEquals(-200, summary.totalAdjustmentsPesewas)
        assertEquals(2300, summary.netCashOnHandPesewas)

        assertEquals(
            RiderCashSummary(0, 0, 0, 0),
            calculateRiderCashSummary(emptyList()),
        )
    }

    @Test
    fun `Rider DTOs decode snake_case Supabase JSON payloads`() {
        val riderProfile = json.decodeFromString<RiderProfile>(
            """
            {
              "user_id": "rider-uid-1",
              "vehicle_type": "motorbike",
              "plate_number": "GR-1234-26",
              "approval_status": "approved",
              "is_approved": true,
              "reviewed_by": "admin-uid-1",
              "reviewed_at": "2026-12-01T08:00:00Z",
              "rejection_reason": null,
              "is_online": true,
              "current_lat": 5.6919,
              "current_lng": -0.2070,
              "last_location_at": "2026-12-01T09:15:00Z",
              "cash_on_hand_pesewas": 12500,
              "created_at": "2026-11-30T10:00:00Z",
              "updated_at": "2026-12-01T09:15:00Z"
            }
            """.trimIndent(),
        )
        assertEquals("rider-uid-1", riderProfile.userId)
        assertEquals(VehicleType.MOTORBIKE, riderProfile.vehicleType)
        assertEquals("GR-1234-26", riderProfile.plateNumber)
        assertEquals(ApprovalStatus.APPROVED, riderProfile.approvalStatus)
        assertTrue(riderProfile.isApproved)
        assertEquals("admin-uid-1", riderProfile.reviewedBy)
        assertEquals("2026-12-01T08:00:00Z", riderProfile.reviewedAt)
        assertNull(riderProfile.rejectionReason)
        assertTrue(riderProfile.isOnline)
        assertEquals(5.6919, riderProfile.currentLat!!, 0.0001)
        assertEquals(-0.2070, riderProfile.currentLng!!, 0.0001)
        assertEquals("2026-12-01T09:15:00Z", riderProfile.lastLocationAt)
        assertEquals(12500, riderProfile.cashOnHandPesewas)
        assertEquals("2026-11-30T10:00:00Z", riderProfile.createdAt)
        assertEquals("2026-12-01T09:15:00Z", riderProfile.updatedAt)

        assertEquals(VehicleType.MOTORBIKE, json.decodeFromString<VehicleType>("\"motorbike\""))
        assertEquals(VehicleType.BICYCLE, json.decodeFromString<VehicleType>("\"bicycle\""))
        assertEquals(VehicleType.FOOT, json.decodeFromString<VehicleType>("\"foot\""))
        assertEquals(VehicleType.CAR, json.decodeFromString<VehicleType>("\"car\""))

        val payoutEntry = json.decodeFromString<RiderPayoutLedgerEntry>(
            """
            {
              "id": 11,
              "rider_id": "rider-uid-1",
              "order_id": null,
              "entry_type": "payout_settled",
              "amount_pesewas": -1500,
              "note": "Weekly payout",
              "recorded_by": "admin-uid-1",
              "created_at": "2026-12-01T12:00:00Z"
            }
            """.trimIndent(),
        )
        assertEquals(11L, payoutEntry.id)
        assertEquals("rider-uid-1", payoutEntry.riderId)
        assertNull(payoutEntry.orderId)
        assertEquals(RiderPayoutEntryType.PAYOUT_SETTLED, payoutEntry.entryType)
        assertEquals(-1500, payoutEntry.amountPesewas)
        assertEquals("Weekly payout", payoutEntry.note)
        assertEquals("admin-uid-1", payoutEntry.recordedBy)
        assertEquals("2026-12-01T12:00:00Z", payoutEntry.createdAt)

        val cashEntry = json.decodeFromString<RiderCashLedgerEntry>(
            """
            {
              "id": 22,
              "rider_id": "rider-uid-1",
              "order_id": 201,
              "entry_type": "cod_collected",
              "amount_pesewas": 4500,
              "note": "Order #CD-000201",
              "recorded_by": null,
              "created_at": "2026-12-01T10:30:00Z"
            }
            """.trimIndent(),
        )
        assertEquals(22L, cashEntry.id)
        assertEquals("rider-uid-1", cashEntry.riderId)
        assertEquals(201L, cashEntry.orderId)
        assertEquals(RiderCashEntryType.COD_COLLECTED, cashEntry.entryType)
        assertEquals(4500, cashEntry.amountPesewas)
        assertEquals("Order #CD-000201", cashEntry.note)
        assertNull(cashEntry.recordedBy)
        assertEquals("2026-12-01T10:30:00Z", cashEntry.createdAt)
    }

    private fun sampleOrder(
        fulfillmentMode: FulfillmentMode,
        riderId: String?,
        status: OrderStatus,
    ): Order = Order(
        id = 1L,
        orderCode = "CD-000001",
        customerId = "customer-1",
        vendorId = 10L,
        riderId = riderId,
        fulfillmentMode = fulfillmentMode,
        paymentMethod = PaymentMethod.COD,
        paymentStatus = PaymentStatus.PENDING,
        status = status,
        subtotalPesewas = 3500,
        deliveryFeePesewas = 800,
        serviceFeePesewas = 200,
        totalPesewas = 4500,
        riderPayoutPesewas = 800,
    )
}
