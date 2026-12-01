package com.chowdash.vendor.feature.earnings

import com.chowdash.core.model.VendorLedgerEntryType
import com.chowdash.core.model.VendorPayoutLedgerEntry
import com.chowdash.core.supabase.AppError
import com.chowdash.core.supabase.AppErrorException
import com.chowdash.vendor.fakes.FakeVendorRepository
import com.chowdash.vendor.fakes.MainDispatcherRule
import com.chowdash.vendor.fakes.VendorTestFixtures
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test

@OptIn(ExperimentalCoroutinesApi::class)
class VendorEarningsViewModelTest {

    @get:Rule
    val mainDispatcherRule = MainDispatcherRule()

    @Test
    fun `loads ledger entries and computes Balance Owed, Total Net Earnings, and Settled Payouts`() = runTest {
        val vendorRepo = FakeVendorRepository().apply {
            payoutLedgerByVendorId[VendorTestFixtures.approvedVendor.id] = listOf(
                VendorPayoutLedgerEntry(
                    id = 10L,
                    vendorId = VendorTestFixtures.approvedVendor.id,
                    orderId = 704L,
                    entryType = VendorLedgerEntryType.ORDER_EARNING,
                    amountPesewas = 4500,
                    note = "Order CD-2026-0704",
                    createdAt = "2026-11-30T17:30:00Z",
                ),
                VendorPayoutLedgerEntry(
                    id = 11L,
                    vendorId = VendorTestFixtures.approvedVendor.id,
                    orderId = 705L,
                    entryType = VendorLedgerEntryType.ORDER_EARNING,
                    amountPesewas = 2500,
                    note = "Order CD-2026-0705",
                    createdAt = "2026-11-30T17:45:00Z",
                ),
                VendorPayoutLedgerEntry(
                    id = 12L,
                    vendorId = VendorTestFixtures.approvedVendor.id,
                    orderId = null,
                    entryType = VendorLedgerEntryType.PAYOUT_SETTLED,
                    amountPesewas = -3000,
                    note = "Weekly MoMo payout",
                    createdAt = "2026-11-30T18:00:00Z",
                ),
                VendorPayoutLedgerEntry(
                    id = 13L,
                    vendorId = VendorTestFixtures.approvedVendor.id,
                    orderId = null,
                    entryType = VendorLedgerEntryType.ADJUSTMENT,
                    amountPesewas = -500,
                    note = "Packaging credit adjustment",
                    createdAt = "2026-11-30T18:10:00Z",
                ),
            )
        }

        val viewModel = VendorEarningsViewModel(
            vendorId = VendorTestFixtures.approvedVendor.id,
            storeName = VendorTestFixtures.approvedVendor.name,
            vendorRepository = vendorRepo,
        )
        advanceUntilIdle()

        val state = viewModel.uiState.value
        assertFalse(state.isLoading)
        assertFalse(state.isRefreshing)
        assertNull(state.errorMessage)
        assertFalse(state.isEmpty)
        assertEquals(4, state.entries.size)
        assertEquals(7000, state.summary.totalEarningsPesewas)
        assertEquals(3000, state.summary.totalSettledPesewas)
        assertEquals(-500, state.summary.totalAdjustmentsPesewas)
        assertEquals(3500, state.summary.balanceOwedPesewas)
    }

    @Test
    fun `handles empty ledger state cleanly`() = runTest {
        val vendorRepo = FakeVendorRepository().apply {
            payoutLedgerByVendorId[VendorTestFixtures.approvedVendor.id] = emptyList()
        }

        val viewModel = VendorEarningsViewModel(
            vendorId = VendorTestFixtures.approvedVendor.id,
            storeName = VendorTestFixtures.approvedVendor.name,
            vendorRepository = vendorRepo,
        )
        advanceUntilIdle()

        val state = viewModel.uiState.value
        assertFalse(state.isLoading)
        assertNull(state.errorMessage)
        assertTrue(state.isEmpty)
        assertTrue(state.entries.isEmpty())
        assertEquals(0, state.summary.balanceOwedPesewas)
        assertEquals(0, state.summary.totalEarningsPesewas)
        assertEquals(0, state.summary.totalSettledPesewas)
    }

    @Test
    fun `surfaces error on initial load failure and recovers on retry`() = runTest {
        val vendorRepo = FakeVendorRepository().apply {
            getVendorPayoutLedgerError = AppErrorException(AppError.Network("Network timeout"))
        }

        val viewModel = VendorEarningsViewModel(
            vendorId = VendorTestFixtures.approvedVendor.id,
            storeName = VendorTestFixtures.approvedVendor.name,
            vendorRepository = vendorRepo,
        )
        advanceUntilIdle()

        val failedState = viewModel.uiState.value
        assertFalse(failedState.isLoading)
        assertNotNull(failedState.errorMessage)
        assertTrue(failedState.entries.isEmpty())

        vendorRepo.getVendorPayoutLedgerError = null
        viewModel.retry()
        advanceUntilIdle()

        val recoveredState = viewModel.uiState.value
        assertFalse(recoveredState.isLoading)
        assertNull(recoveredState.errorMessage)
        assertEquals(2, recoveredState.entries.size)
        assertEquals(4500, recoveredState.summary.totalEarningsPesewas)
        assertEquals(2000, recoveredState.summary.totalSettledPesewas)
        assertEquals(2500, recoveredState.summary.balanceOwedPesewas)
    }

    @Test
    fun `refresh updates ledger entries and recomputes summary`() = runTest {
        val vendorRepo = FakeVendorRepository()
        val viewModel = VendorEarningsViewModel(
            vendorId = VendorTestFixtures.approvedVendor.id,
            storeName = VendorTestFixtures.approvedVendor.name,
            vendorRepository = vendorRepo,
        )
        advanceUntilIdle()
        assertEquals(2500, viewModel.uiState.value.summary.balanceOwedPesewas)

        val extraEntry = VendorPayoutLedgerEntry(
            id = 3L,
            vendorId = VendorTestFixtures.approvedVendor.id,
            orderId = 708L,
            entryType = VendorLedgerEntryType.ORDER_EARNING,
            amountPesewas = 3200,
            note = "Order CD-2026-0708",
            createdAt = "2026-11-30T19:00:00Z",
        )
        vendorRepo.payoutLedgerByVendorId[VendorTestFixtures.approvedVendor.id] =
            listOf(extraEntry) + VendorTestFixtures.payoutLedgerEntries

        viewModel.refresh()
        advanceUntilIdle()

        val state = viewModel.uiState.value
        assertFalse(state.isRefreshing)
        assertEquals(3, state.entries.size)
        assertEquals(7700, state.summary.totalEarningsPesewas)
        assertEquals(2000, state.summary.totalSettledPesewas)
        assertEquals(5700, state.summary.balanceOwedPesewas)
    }
}
