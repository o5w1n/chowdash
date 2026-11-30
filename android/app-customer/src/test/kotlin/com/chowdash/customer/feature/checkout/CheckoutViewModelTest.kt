package com.chowdash.customer.feature.checkout

import com.chowdash.core.model.CartLineItem
import com.chowdash.core.model.CartState
import com.chowdash.core.model.CreateOrderResult
import com.chowdash.core.model.FulfillmentMode
import com.chowdash.core.model.OrderStatus
import com.chowdash.core.model.PaymentMethod
import com.chowdash.core.model.PaymentStatus
import com.chowdash.core.model.PaystackInitResult
import com.chowdash.core.model.PaystackVerifyResult
import com.chowdash.core.supabase.AppError
import com.chowdash.core.supabase.AppErrorException
import com.chowdash.core.supabase.AuthSessionState
import com.chowdash.customer.data.CustomerLocalPreferences
import com.chowdash.customer.data.CustomerPreferencesStore
import com.chowdash.customer.fakes.FakeAuthRepository
import com.chowdash.customer.fakes.FakeCatalogRepository
import com.chowdash.customer.fakes.FakeCustomerPreferencesStore
import com.chowdash.customer.fakes.FakeOrderRepository
import com.chowdash.customer.fakes.FakePaymentRepository
import com.chowdash.customer.fakes.MainDispatcherRule
import com.chowdash.customer.fakes.TestFixtures
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test

@OptIn(ExperimentalCoroutinesApi::class)
class CheckoutViewModelTest {

    @get:Rule
    val mainDispatcherRule = MainDispatcherRule()

    private fun lineItem(
        menuItemId: Long = 1000L,
        basePricePesewas: Int = 2500,
        quantity: Int = 1,
        withChickenOption: Boolean = false,
    ): CartLineItem {
        val options = if (withChickenOption) TestFixtures.sampleCartLineItem.options else emptyList()
        return CartLineItem(
            lineKey = CartLineItem.buildLineKey(
                menuItemId = menuItemId,
                optionIds = options.map { it.optionId },
                specialInstructions = null,
            ),
            menuItemId = menuItemId,
            vendorId = TestFixtures.auntyBeeVendor.id,
            vendorName = TestFixtures.auntyBeeVendor.name,
            itemName = if (menuItemId == 1001L) "Chilled Sobolo" else "Party Jollof",
            basePricePesewas = basePricePesewas,
            quantity = quantity,
            options = options,
        )
    }

    private fun createViewModel(
        catalogRepository: FakeCatalogRepository = FakeCatalogRepository(),
        authRepository: FakeAuthRepository = FakeAuthRepository(AuthSessionState.AUTHENTICATED),
        orderRepository: FakeOrderRepository = FakeOrderRepository(),
        paymentRepository: FakePaymentRepository = FakePaymentRepository(),
        preferencesStore: CustomerPreferencesStore = FakeCustomerPreferencesStore(
            CustomerLocalPreferences(
                selectedLocationId = 1L,
                fulfillmentMode = FulfillmentMode.DELIVERY,
                cart = TestFixtures.sampleCartState,
            ),
        ),
    ): CheckoutViewModel = CheckoutViewModel(
        catalogRepository = catalogRepository,
        authRepository = authRepository,
        orderRepository = orderRepository,
        paymentRepository = paymentRepository,
        preferencesStore = preferencesStore,
    )

    @Test
    fun `signed-out Continue emits NavigateToAuth and preserves cart`() = runTest {
        val authRepo = FakeAuthRepository(initialSessionState = AuthSessionState.UNAUTHENTICATED)
        val orderRepo = FakeOrderRepository()
        val prefsStore = FakeCustomerPreferencesStore(
            CustomerLocalPreferences(
                selectedLocationId = 1L,
                fulfillmentMode = FulfillmentMode.DELIVERY,
                cart = TestFixtures.sampleCartState,
            ),
        )
        val viewModel = createViewModel(
            authRepository = authRepo,
            orderRepository = orderRepo,
            preferencesStore = prefsStore,
        )

        val effects = mutableListOf<CheckoutEffect>()
        val job = backgroundScope.launch(UnconfinedTestDispatcher(testScheduler)) {
            viewModel.effects.collect { effects += it }
        }

        assertFalse(viewModel.uiState.value.isAuthenticated)
        assertTrue(viewModel.uiState.value.canPlaceOrder)

        viewModel.placeOrder()

        assertEquals(listOf(CheckoutEffect.NavigateToAuth), effects)
        assertTrue(orderRepo.createOrderRequests.isEmpty())
        assertEquals(TestFixtures.sampleCartState, prefsStore.current.cart)
        assertEquals(TestFixtures.sampleCartState, viewModel.uiState.value.cart)
        job.cancel()
    }

    @Test
    fun `min-order unmet blocks placeOrder with GH₵ gap copy and enables once met`() = runTest {
        val belowMinItem = lineItem(menuItemId = 1001L, basePricePesewas = 1000, quantity = 1)
        val cartBelowMin = CartState(
            vendorId = TestFixtures.auntyBeeVendor.id,
            vendorName = TestFixtures.auntyBeeVendor.name,
            items = listOf(belowMinItem),
        )
        val orderRepo = FakeOrderRepository()
        val prefsStore = FakeCustomerPreferencesStore(
            CustomerLocalPreferences(
                selectedLocationId = 1L,
                fulfillmentMode = FulfillmentMode.DELIVERY,
                cart = cartBelowMin,
            ),
        )
        val viewModel = createViewModel(
            orderRepository = orderRepo,
            preferencesStore = prefsStore,
        )

        val state = viewModel.uiState.value
        assertFalse(state.pricing.meetsMinOrder)
        assertEquals(1000, state.pricing.minOrderGapPesewas)
        assertEquals("Add GH₵ 10.00 more to meet minimum", state.minOrderGapBannerMessage)
        assertFalse(state.canPlaceOrder)

        viewModel.placeOrder()

        assertTrue(orderRepo.createOrderRequests.isEmpty())
        assertEquals("Add GH₵ 10.00 more to meet minimum", viewModel.uiState.value.errorMessage)
        assertEquals(cartBelowMin, prefsStore.current.cart)

        viewModel.incrementItem(belowMinItem.lineKey)

        val metState = viewModel.uiState.value
        assertTrue(metState.pricing.meetsMinOrder)
        assertEquals(0, metState.pricing.minOrderGapPesewas)
        assertNull(metState.minOrderGapBannerMessage)
        assertTrue(metState.canPlaceOrder)
    }

    @Test
    fun `exact COD boundary 10000 allows COD and switching PICKUP to DELIVERY disables COD and auto-switches to MOMO`() = runTest {
        val exactCapItem = lineItem(basePricePesewas = 9800, quantity = 1)
        val prefsStore = FakeCustomerPreferencesStore(
            CustomerLocalPreferences(
                selectedLocationId = 1L,
                fulfillmentMode = FulfillmentMode.PICKUP,
                cart = CartState(
                    vendorId = TestFixtures.auntyBeeVendor.id,
                    vendorName = TestFixtures.auntyBeeVendor.name,
                    items = listOf(exactCapItem),
                ),
            ),
        )
        val viewModel = createViewModel(preferencesStore = prefsStore)

        val pickupState = viewModel.uiState.value
        assertEquals(10000, pickupState.pricing.totalPesewas)
        assertTrue(pickupState.pricing.isCodEligible)
        assertNull(pickupState.codUnavailableReason)

        viewModel.selectPaymentMethod(PaymentMethod.COD)
        assertEquals(PaymentMethod.COD, viewModel.uiState.value.selectedPaymentMethod)

        // Switching PICKUP -> DELIVERY adds 500 pesewas fee (total = 10500 > 10000)
        viewModel.selectFulfillmentMode(FulfillmentMode.DELIVERY)

        val deliveryState = viewModel.uiState.value
        assertEquals(10500, deliveryState.pricing.totalPesewas)
        assertFalse(deliveryState.pricing.isCodEligible)
        assertEquals("COD available up to GH₵ 100.00", deliveryState.codUnavailableReason)
        assertEquals(PaymentMethod.MOMO, deliveryState.selectedPaymentMethod)

        // Selecting COD while ineligible must not change selectedPaymentMethod away from MOMO
        viewModel.selectPaymentMethod(PaymentMethod.COD)
        assertEquals(PaymentMethod.MOMO, viewModel.uiState.value.selectedPaymentMethod)
    }

    @Test
    fun `exact COD boundary 10001 disables COD while 10000 enables it`() = runTest {
        val overByOneItem = lineItem(basePricePesewas = 9801, quantity = 1)
        val prefsStore = FakeCustomerPreferencesStore(
            CustomerLocalPreferences(
                selectedLocationId = 1L,
                fulfillmentMode = FulfillmentMode.PICKUP,
                cart = CartState(
                    vendorId = TestFixtures.auntyBeeVendor.id,
                    vendorName = TestFixtures.auntyBeeVendor.name,
                    items = listOf(overByOneItem),
                ),
            ),
        )
        val viewModel = createViewModel(preferencesStore = prefsStore)

        val state = viewModel.uiState.value
        assertEquals(10001, state.pricing.totalPesewas)
        assertFalse(state.pricing.isCodEligible)
        assertEquals("COD available up to GH₵ 100.00", state.codUnavailableReason)

        viewModel.selectPaymentMethod(PaymentMethod.COD)
        assertEquals(PaymentMethod.MOMO, viewModel.uiState.value.selectedPaymentMethod)
    }

    @Test
    fun `changing delivery location to higher zone fee or incrementing quantity auto-switches COD to MOMO`() = runTest {
        // Location 3 (zone 2, fee 400): 9400 + 400 + 200 = 10000 (COD eligible)
        val item9400 = lineItem(basePricePesewas = 9400, quantity = 1)
        val prefsLocation = FakeCustomerPreferencesStore(
            CustomerLocalPreferences(
                selectedLocationId = 3L,
                fulfillmentMode = FulfillmentMode.DELIVERY,
                cart = CartState(
                    vendorId = TestFixtures.auntyBeeVendor.id,
                    vendorName = TestFixtures.auntyBeeVendor.name,
                    items = listOf(item9400),
                ),
            ),
        )
        val locationVm = createViewModel(preferencesStore = prefsLocation)
        assertEquals(10000, locationVm.uiState.value.pricing.totalPesewas)
        locationVm.selectPaymentMethod(PaymentMethod.COD)
        assertEquals(PaymentMethod.COD, locationVm.uiState.value.selectedPaymentMethod)

        // Switching to Location 1 (zone 1, fee 500) pushes total to 10100 -> auto-switch to MOMO
        val hostelBlockA = TestFixtures.campusLocations.first { it.id == 1L }
        locationVm.selectLocation(hostelBlockA)
        assertEquals(10100, locationVm.uiState.value.pricing.totalPesewas)
        assertFalse(locationVm.uiState.value.pricing.isCodEligible)
        assertEquals(PaymentMethod.MOMO, locationVm.uiState.value.selectedPaymentMethod)

        // Quantity increment test: 4900 * 2 + 200 = 10000 in PICKUP -> qty 3 => 14900 -> auto-switch to MOMO
        val item4900 = lineItem(basePricePesewas = 4900, quantity = 2)
        val prefsQty = FakeCustomerPreferencesStore(
            CustomerLocalPreferences(
                selectedLocationId = 1L,
                fulfillmentMode = FulfillmentMode.PICKUP,
                cart = CartState(
                    vendorId = TestFixtures.auntyBeeVendor.id,
                    vendorName = TestFixtures.auntyBeeVendor.name,
                    items = listOf(item4900),
                ),
            ),
        )
        val qtyVm = createViewModel(preferencesStore = prefsQty)
        assertEquals(10000, qtyVm.uiState.value.pricing.totalPesewas)
        qtyVm.selectPaymentMethod(PaymentMethod.COD)
        assertEquals(PaymentMethod.COD, qtyVm.uiState.value.selectedPaymentMethod)

        qtyVm.incrementItem(item4900.lineKey)
        assertEquals(14900, qtyVm.uiState.value.pricing.totalPesewas)
        assertFalse(qtyVm.uiState.value.pricing.isCodEligible)
        assertEquals(PaymentMethod.MOMO, qtyVm.uiState.value.selectedPaymentMethod)
    }

    @Test
    fun `createOrder returning AppError Validation surfaces error banner and keeps cart intact`() = runTest {
        val orderRepo = FakeOrderRepository().apply {
            createOrderError = AppErrorException(
                AppError.Validation("Menu item is unavailable or does not belong to vendor (22023)"),
            )
        }
        val paymentRepo = FakePaymentRepository()
        val prefsStore = FakeCustomerPreferencesStore(
            CustomerLocalPreferences(
                selectedLocationId = 1L,
                fulfillmentMode = FulfillmentMode.DELIVERY,
                cart = TestFixtures.sampleCartState,
            ),
        )
        val viewModel = createViewModel(
            orderRepository = orderRepo,
            paymentRepository = paymentRepo,
            preferencesStore = prefsStore,
        )

        val effects = mutableListOf<CheckoutEffect>()
        val job = backgroundScope.launch(UnconfinedTestDispatcher(testScheduler)) {
            viewModel.effects.collect { effects += it }
        }

        viewModel.placeOrder()

        assertEquals(1, orderRepo.createOrderRequests.size)
        assertEquals(
            "Menu item is unavailable or does not belong to vendor (22023)",
            viewModel.uiState.value.errorMessage,
        )
        assertFalse(viewModel.uiState.value.isSubmitting)
        assertEquals(TestFixtures.sampleCartState, prefsStore.current.cart)
        assertEquals(TestFixtures.sampleCartState, viewModel.uiState.value.cart)
        assertTrue(paymentRepo.initializedOrderIds.isEmpty())
        assertTrue(effects.isEmpty())
        job.cancel()
    }

    @Test
    fun `COD happy path creates order, clears cart, and navigates to OrderTracking`() = runTest {
        val orderRepo = FakeOrderRepository().apply {
            createOrderResult = CreateOrderResult(
                orderId = 711L,
                orderCode = "CD-2026-0711",
                totalPesewas = 8700,
                status = OrderStatus.PLACED,
                paymentMethod = PaymentMethod.COD,
            )
        }
        val paymentRepo = FakePaymentRepository()
        val prefsStore = FakeCustomerPreferencesStore(
            CustomerLocalPreferences(
                selectedLocationId = 1L,
                fulfillmentMode = FulfillmentMode.DELIVERY,
                cart = TestFixtures.sampleCartState,
            ),
        )
        val viewModel = createViewModel(
            orderRepository = orderRepo,
            paymentRepository = paymentRepo,
            preferencesStore = prefsStore,
        )

        val effects = mutableListOf<CheckoutEffect>()
        val job = backgroundScope.launch(UnconfinedTestDispatcher(testScheduler)) {
            viewModel.effects.collect { effects += it }
        }

        assertEquals(TestFixtures.userProfile.phone, viewModel.uiState.value.contactPhone)
        viewModel.updateDeliveryNotes("  Meet at main gate  ")
        viewModel.selectPaymentMethod(PaymentMethod.COD)
        viewModel.placeOrder()

        assertEquals(1, orderRepo.createOrderRequests.size)
        val req = orderRepo.createOrderRequests.single()
        assertEquals(TestFixtures.auntyBeeVendor.id, req.vendorId)
        assertEquals(FulfillmentMode.DELIVERY, req.fulfillmentMode)
        assertEquals(PaymentMethod.COD, req.paymentMethod)
        assertEquals(1L, req.campusLocationId)
        assertEquals("Meet at main gate", req.deliveryNotes)
        assertEquals("0241234567", req.contactPhone)
        assertEquals(1, req.items.size)
        assertEquals(listOf(5001L), req.items.single().optionIds)

        assertTrue(prefsStore.current.cart.items.isEmpty())
        assertTrue(viewModel.uiState.value.cart.items.isEmpty())
        assertTrue(paymentRepo.initializedOrderIds.isEmpty())
        assertEquals(listOf(CheckoutEffect.NavigateToTracking(711L)), effects)
        job.cancel()
    }

    @Test
    fun `MoMo happy path persists pending ref BEFORE emitting LaunchCustomTab and verify true clears pending and navigates`() = runTest {
        val orderRepo = FakeOrderRepository().apply {
            createOrderResult = CreateOrderResult(
                orderId = 800L,
                orderCode = "CD-2026-0800",
                totalPesewas = 8700,
                status = OrderStatus.PENDING_PAYMENT,
                paymentMethod = PaymentMethod.MOMO,
            )
        }
        val paymentRepo = FakePaymentRepository().apply {
            initResult = PaystackInitResult(
                authorizationUrl = "https://checkout.paystack.com/momo800",
                accessCode = "momo800",
                reference = "CHOW-800-999",
            )
            verifyResult = PaystackVerifyResult(
                verified = true,
                status = "success",
                order = TestFixtures.sampleOrder.copy(
                    id = 800L,
                    paymentStatus = PaymentStatus.PAID,
                    status = OrderStatus.PLACED,
                ),
            )
        }
        val backingStore = FakeCustomerPreferencesStore(
            CustomerLocalPreferences(
                selectedLocationId = 1L,
                fulfillmentMode = FulfillmentMode.DELIVERY,
                cart = TestFixtures.sampleCartState,
            ),
        )
        val eventsLog = mutableListOf<String>()
        val recordingStore = object : CustomerPreferencesStore {
            override val preferences: Flow<CustomerLocalPreferences> = backingStore.preferences
            override suspend fun setSelectedLocationId(locationId: Long?) = backingStore.setSelectedLocationId(locationId)
            override suspend fun setFulfillmentMode(mode: FulfillmentMode) = backingStore.setFulfillmentMode(mode)
            override suspend fun saveCart(cart: CartState) = backingStore.saveCart(cart)
            override suspend fun clearCart() {
                eventsLog += "clearCart"
                backingStore.clearCart()
            }
            override suspend fun setPendingPaystack(reference: String, orderId: Long) {
                eventsLog += "setPendingPaystack:$reference:$orderId"
                backingStore.setPendingPaystack(reference, orderId)
            }
            override suspend fun clearPendingPaystack() {
                eventsLog += "clearPendingPaystack"
                backingStore.clearPendingPaystack()
            }
        }

        val viewModel = createViewModel(
            orderRepository = orderRepo,
            paymentRepository = paymentRepo,
            preferencesStore = recordingStore,
        )

        val effects = mutableListOf<CheckoutEffect>()
        val job = backgroundScope.launch(UnconfinedTestDispatcher(testScheduler)) {
            viewModel.effects.collect { effect ->
                if (effect is CheckoutEffect.LaunchCustomTab) {
                    eventsLog += "launchCustomTab:${effect.authorizationUrl}"
                    // Pending prefs MUST already be persisted before Custom Tab launches
                    assertEquals("CHOW-800-999", backingStore.current.pendingPaystackReference)
                    assertEquals(800L, backingStore.current.pendingPaystackOrderId)
                }
                effects += effect
            }
        }

        viewModel.selectPaymentMethod(PaymentMethod.MOMO)
        viewModel.placeOrder()

        assertTrue(backingStore.current.cart.items.isEmpty())
        assertEquals(listOf(800L), paymentRepo.initializedOrderIds)
        assertEquals(
            listOf(
                "clearCart",
                "setPendingPaystack:CHOW-800-999:800",
                "launchCustomTab:https://checkout.paystack.com/momo800",
            ),
            eventsLog,
        )
        assertTrue(viewModel.uiState.value.hasPendingPayment)
        assertEquals("CHOW-800-999", viewModel.uiState.value.pendingPaystackReference)
        assertEquals(800L, viewModel.uiState.value.pendingPaystackOrderId)

        viewModel.verifyPendingPayment()

        assertEquals(listOf("CHOW-800-999"), paymentRepo.verifiedReferences)
        assertNull(backingStore.current.pendingPaystackReference)
        assertNull(backingStore.current.pendingPaystackOrderId)
        assertFalse(viewModel.uiState.value.hasPendingPayment)
        assertEquals(
            listOf(
                CheckoutEffect.LaunchCustomTab("https://checkout.paystack.com/momo800"),
                CheckoutEffect.NavigateToTracking(800L),
            ),
            effects,
        )
        job.cancel()
    }

    @Test
    fun `MoMo unverified keeps pending overlay, process restart restores pending state, retry re-initializes, and cancel clears prefs`() = runTest {
        val orderRepo = FakeOrderRepository().apply {
            orders = mutableListOf(
                TestFixtures.sampleOrder.copy(
                    id = 805L,
                    paymentStatus = PaymentStatus.PENDING,
                    status = OrderStatus.PENDING_PAYMENT,
                ),
            )
            createOrderResult = CreateOrderResult(
                orderId = 805L,
                orderCode = "CD-2026-0805",
                totalPesewas = 8700,
                status = OrderStatus.PENDING_PAYMENT,
                paymentMethod = PaymentMethod.MOMO,
            )
        }
        val paymentRepo = FakePaymentRepository().apply {
            initResult = PaystackInitResult(
                authorizationUrl = "https://checkout.paystack.com/initial805",
                accessCode = "init805",
                reference = "CHOW-805-1",
            )
            verifyResult = PaystackVerifyResult(
                verified = false,
                status = "abandoned",
                order = null,
            )
        }
        val prefsStore = FakeCustomerPreferencesStore(
            CustomerLocalPreferences(
                selectedLocationId = 1L,
                fulfillmentMode = FulfillmentMode.DELIVERY,
                cart = TestFixtures.sampleCartState,
            ),
        )
        val viewModel = createViewModel(
            orderRepository = orderRepo,
            paymentRepository = paymentRepo,
            preferencesStore = prefsStore,
        )

        viewModel.placeOrder()
        viewModel.verifyPendingPayment()

        // Unverified: pending state remains persisted & visible, NOT navigated
        assertEquals("CHOW-805-1", prefsStore.current.pendingPaystackReference)
        assertEquals(805L, prefsStore.current.pendingPaystackOrderId)
        assertTrue(viewModel.uiState.value.hasPendingPayment)
        assertNotNull(viewModel.uiState.value.pendingPaymentMessage)

        // Simulate process death & recreating CheckoutViewModel against persisted prefs
        val restoredVm = createViewModel(
            orderRepository = orderRepo,
            paymentRepository = paymentRepo,
            preferencesStore = prefsStore,
        )
        val restoredEffects = mutableListOf<CheckoutEffect>()
        val job = backgroundScope.launch(UnconfinedTestDispatcher(testScheduler)) {
            restoredVm.effects.collect { restoredEffects += it }
        }

        assertTrue(restoredVm.uiState.value.hasPendingPayment)
        assertEquals("CHOW-805-1", restoredVm.uiState.value.pendingPaystackReference)
        assertEquals(805L, restoredVm.uiState.value.pendingPaystackOrderId)

        // Retry Payment re-initializes Paystack and emits new Custom Tab URL
        paymentRepo.initResult = PaystackInitResult(
            authorizationUrl = "https://checkout.paystack.com/retry805",
            accessCode = "retry805",
            reference = "CHOW-805-2",
        )
        restoredVm.retryPendingPayment()

        assertEquals(listOf(805L, 805L), paymentRepo.initializedOrderIds)
        assertEquals("CHOW-805-2", prefsStore.current.pendingPaystackReference)
        assertEquals("CHOW-805-2", restoredVm.uiState.value.pendingPaystackReference)
        assertEquals(
            listOf(CheckoutEffect.LaunchCustomTab("https://checkout.paystack.com/retry805")),
            restoredEffects,
        )

        // Cancel Order cancels order on server and clears pending prefs
        restoredVm.cancelPendingOrder()

        assertEquals(OrderStatus.CANCELLED, orderRepo.orders.first { it.id == 805L }.status)
        assertNull(prefsStore.current.pendingPaystackReference)
        assertNull(prefsStore.current.pendingPaystackOrderId)
        assertFalse(restoredVm.uiState.value.hasPendingPayment)
        assertTrue(restoredEffects.last() is CheckoutEffect.ShowMessage)
        job.cancel()
    }

    @Test
    fun `Paystack deep-link callback reference triggers verification and navigates when PAID`() = runTest {
        val paymentRepo = FakePaymentRepository().apply {
            verifyResult = PaystackVerifyResult(
                verified = false,
                status = "success",
                order = TestFixtures.sampleOrder.copy(
                    id = 900L,
                    paymentStatus = PaymentStatus.PAID,
                    status = OrderStatus.PLACED,
                ),
            )
        }
        val prefsStore = FakeCustomerPreferencesStore(
            CustomerLocalPreferences(
                pendingPaystackReference = "CHOW-900-1",
                pendingPaystackOrderId = 900L,
            ),
        )
        val viewModel = createViewModel(
            paymentRepository = paymentRepo,
            preferencesStore = prefsStore,
        )

        val effects = mutableListOf<CheckoutEffect>()
        val job = backgroundScope.launch(UnconfinedTestDispatcher(testScheduler)) {
            viewModel.effects.collect { effects += it }
        }

        viewModel.onPaystackCallbackReference("CHOW-900-1")

        assertEquals(listOf("CHOW-900-1"), paymentRepo.verifiedReferences)
        assertNull(prefsStore.current.pendingPaystackReference)
        assertNull(prefsStore.current.pendingPaystackOrderId)
        assertEquals(listOf(CheckoutEffect.NavigateToTracking(900L)), effects)
        job.cancel()
    }

    @Test
    fun `stale Paystack callback reference is ignored when there is no active pending payment`() = runTest {
        val paymentRepo = FakePaymentRepository().apply {
            verifyResult = PaystackVerifyResult(
                verified = true,
                status = "success",
                order = TestFixtures.sampleOrder.copy(
                    id = 999L,
                    paymentStatus = PaymentStatus.PAID,
                    status = OrderStatus.PLACED,
                ),
            )
        }
        val prefsStore = FakeCustomerPreferencesStore(
            CustomerLocalPreferences(
                selectedLocationId = 1L,
                fulfillmentMode = FulfillmentMode.DELIVERY,
                cart = TestFixtures.sampleCartState,
                pendingPaystackReference = null,
                pendingPaystackOrderId = null,
            ),
        )
        val viewModel = createViewModel(
            paymentRepository = paymentRepo,
            preferencesStore = prefsStore,
        )

        val effects = mutableListOf<CheckoutEffect>()
        val job = backgroundScope.launch(UnconfinedTestDispatcher(testScheduler)) {
            viewModel.effects.collect { effects += it }
        }

        viewModel.onPaystackCallbackReference("CHOW-OLD-999")

        assertTrue(paymentRepo.verifiedReferences.isEmpty())
        assertTrue(effects.isEmpty())
        assertFalse(viewModel.uiState.value.hasPendingPayment)
        job.cancel()
    }

    @Test
    fun `contactPhone pre-fills from profile without overwriting manual edits and requires non-blank phone`() = runTest {
        val profileWithoutPhone = TestFixtures.userProfile.copy(phone = null)
        val authRepo = FakeAuthRepository(
            initialSessionState = AuthSessionState.AUTHENTICATED,
            currentProfile = profileWithoutPhone,
        )
        val orderRepo = FakeOrderRepository()
        val prefsStore = FakeCustomerPreferencesStore(
            CustomerLocalPreferences(
                selectedLocationId = 1L,
                fulfillmentMode = FulfillmentMode.DELIVERY,
                cart = TestFixtures.sampleCartState,
            ),
        )
        val viewModel = createViewModel(
            authRepository = authRepo,
            orderRepository = orderRepo,
            preferencesStore = prefsStore,
        )

        assertEquals("", viewModel.uiState.value.contactPhone)

        // Blank contact phone blocks order placement cleanly
        viewModel.placeOrder()
        assertTrue(orderRepo.createOrderRequests.isEmpty())
        assertNotNull(viewModel.uiState.value.contactPhoneError)
        assertEquals(TestFixtures.sampleCartState, prefsStore.current.cart)

        // Manual edit preserved even if profile refreshes
        viewModel.updateContactPhone("0559998877")
        authRepo.currentProfile = TestFixtures.userProfile.copy(phone = "0240001111")
        viewModel.refresh()

        assertEquals("0559998877", viewModel.uiState.value.contactPhone)
        assertNull(viewModel.uiState.value.contactPhoneError)
    }
}
