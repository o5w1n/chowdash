package com.chowdash.rider.feature.earnings

import com.chowdash.core.model.RiderProfile
import com.chowdash.core.supabase.AppError
import com.chowdash.core.supabase.AppErrorException
import com.chowdash.rider.fakes.FakeCatalogRepository
import com.chowdash.rider.fakes.FakeRiderRepository
import com.chowdash.rider.fakes.MainDispatcherRule
import com.chowdash.rider.fakes.RiderTestFixtures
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
class RiderEarningsViewModelTest {

    @get:Rule
    val mainDispatcherRule = MainDispatcherRule()

    @Test
    fun `loads payout ledger, cash ledger, completed deliveries, profile, and platform settings`() = runTest {
        val riderRepo = FakeRiderRepository()
        val catalogRepo = FakeCatalogRepository()
        val syncedProfiles = mutableListOf<RiderProfile>()

        val viewModel = RiderEarningsViewModel(
            riderRepository = riderRepo,
            catalogRepository = catalogRepo,
            onRiderProfileUpdated = { syncedProfiles += it },
        )
        advanceUntilIdle()

        val state = viewModel.uiState.value
        assertFalse(state.isLoading)
        assertNull(state.errorMessage)
        assertEquals(RiderEarningsTab.PAYOUTS, state.selectedTab)
        assertEquals(2, state.payoutEntries.size)
        assertEquals(2, state.cashEntries.size)
        assertEquals(1, state.completedDeliveriesCount)

        // Payout summary: +800 delivery earning, -500 settled -> balance 300, settled magnitude 500
        assertEquals(800, state.earningsSummary.totalEarningsPesewas)
        assertEquals(500, state.earningsSummary.totalSettledPesewas)
        assertEquals(300, state.earningsSummary.balanceOwedPesewas)

        // Cash summary: +15000 collected, -3000 remitted -> net 12000, remitted magnitude 3000
        assertEquals(15000, state.cashSummary.totalCodCollectedPesewas)
        assertEquals(3000, state.cashSummary.totalRemittedPesewas)
        assertEquals(12000, state.cashSummary.netCashOnHandPesewas)

        // Profile cashOnHand (12000) vs limit (30000) -> not reached
        assertEquals(12000, state.cashOnHandPesewas)
        assertEquals(30000, state.riderCashLimitPesewas)
        assertFalse(state.isCodLimitReached)
        assertEquals(1, syncedProfiles.size)
        assertEquals(RiderTestFixtures.approvedRiderProfile, syncedProfiles.single())
    }

    @Test
    fun `marks COD limit reached when cash on hand meets or exceeds platform limit`() = runTest {
        val riderRepo = FakeRiderRepository().apply {
            riderProfile = RiderTestFixtures.approvedRiderProfile.copy(cashOnHandPesewas = 30000)
        }
        val catalogRepo = FakeCatalogRepository()

        val viewModel = RiderEarningsViewModel(
            riderRepository = riderRepo,
            catalogRepository = catalogRepo,
        )
        advanceUntilIdle()

        val state = viewModel.uiState.value
        assertEquals(30000, state.cashOnHandPesewas)
        assertEquals(30000, state.riderCashLimitPesewas)
        assertTrue(state.isCodLimitReached)
    }

    @Test
    fun `falls back to cash ledger net when rider profile is null and supports tab switching`() = runTest {
        val riderRepo = FakeRiderRepository().apply {
            riderProfile = null
        }
        val catalogRepo = FakeCatalogRepository()

        val viewModel = RiderEarningsViewModel(
            riderRepository = riderRepo,
            catalogRepository = catalogRepo,
        )
        advanceUntilIdle()

        assertEquals(12000, viewModel.uiState.value.cashOnHandPesewas)
        assertEquals(RiderEarningsTab.PAYOUTS, viewModel.uiState.value.selectedTab)

        viewModel.selectTab(RiderEarningsTab.CASH_ON_HAND)
        assertEquals(RiderEarningsTab.CASH_ON_HAND, viewModel.uiState.value.selectedTab)
    }

    @Test
    fun `handles empty ledgers and zero completed deliveries cleanly`() = runTest {
        val riderRepo = FakeRiderRepository().apply {
            payoutLedger = emptyList()
            cashLedger = emptyList()
            completedDeliveries = mutableListOf()
            riderProfile = RiderTestFixtures.approvedRiderProfile.copy(cashOnHandPesewas = 0)
        }
        val catalogRepo = FakeCatalogRepository()

        val viewModel = RiderEarningsViewModel(
            riderRepository = riderRepo,
            catalogRepository = catalogRepo,
        )
        advanceUntilIdle()

        val state = viewModel.uiState.value
        assertFalse(state.isLoading)
        assertNull(state.errorMessage)
        assertTrue(state.payoutEntries.isEmpty())
        assertTrue(state.cashEntries.isEmpty())
        assertEquals(0, state.completedDeliveriesCount)
        assertEquals(0, state.earningsSummary.balanceOwedPesewas)
        assertEquals(0, state.cashSummary.netCashOnHandPesewas)
        assertEquals(0, state.cashOnHandPesewas)
        assertFalse(state.isCodLimitReached)
    }

    @Test
    fun `surfaces error on ledger load failure and recovers on retry`() = runTest {
        val riderRepo = FakeRiderRepository().apply {
            getRiderPayoutLedgerError = AppErrorException(AppError.Network("Unable to load payout ledger."))
        }
        val catalogRepo = FakeCatalogRepository()

        val viewModel = RiderEarningsViewModel(
            riderRepository = riderRepo,
            catalogRepository = catalogRepo,
        )
        advanceUntilIdle()

        assertFalse(viewModel.uiState.value.isLoading)
        assertNotNull(viewModel.uiState.value.errorMessage)
        assertEquals("Unable to load payout ledger.", viewModel.uiState.value.errorMessage)
        assertTrue(viewModel.uiState.value.payoutEntries.isEmpty())

        riderRepo.getRiderPayoutLedgerError = null
        viewModel.refresh(silent = false)
        advanceUntilIdle()

        val recovered = viewModel.uiState.value
        assertNull(recovered.errorMessage)
        assertFalse(recovered.isRefreshing)
        assertEquals(2, recovered.payoutEntries.size)
        assertEquals(300, recovered.earningsSummary.balanceOwedPesewas)
    }
}
