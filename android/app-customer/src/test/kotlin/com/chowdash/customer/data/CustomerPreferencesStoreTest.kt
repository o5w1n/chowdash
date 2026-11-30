package com.chowdash.customer.data

import androidx.datastore.preferences.core.PreferenceDataStoreFactory
import com.chowdash.core.model.CartLineItem
import com.chowdash.core.model.CartState
import com.chowdash.core.model.FulfillmentMode
import com.chowdash.core.model.SelectedOptionSnapshot
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancelAndJoin
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.job
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.File

class CustomerPreferencesStoreTest {

    @get:Rule
    val tempFolder = TemporaryFolder()

    @Test
    fun `persists cart, location, fulfillment mode, and pending paystack state across DataStore instances`() =
        runTest {
            val prefsFile = File(tempFolder.newFolder(), "customer_prefs.preferences_pb")
            val cart = CartState(
                vendorId = 10L,
                vendorName = "Aunty Bee Kitchen",
                items = listOf(
                    CartLineItem(
                        lineKey = CartLineItem.buildLineKey(
                            menuItemId = 1000L,
                            optionIds = listOf(5001L),
                            specialInstructions = "Extra shito",
                        ),
                        menuItemId = 1000L,
                        vendorId = 10L,
                        vendorName = "Aunty Bee Kitchen",
                        itemName = "Party Jollof",
                        basePricePesewas = 2500,
                        quantity = 2,
                        options = listOf(
                            SelectedOptionSnapshot(
                                optionId = 5001L,
                                optionGroupName = "Protein",
                                optionName = "Grilled Chicken",
                                priceDeltaPesewas = 1500,
                            ),
                        ),
                        specialInstructions = "Extra shito",
                    ),
                ),
            )

            val scope1 = CoroutineScope(SupervisorJob() + StandardTestDispatcher(testScheduler))
            val store1 = DataStoreCustomerPreferencesStore(
                dataStore = PreferenceDataStoreFactory.create(scope = scope1) { prefsFile },
            )
            store1.setSelectedLocationId(3L)
            store1.setFulfillmentMode(FulfillmentMode.PICKUP)
            store1.saveCart(cart)
            store1.setPendingPaystack(reference = "ref_paystack_789", orderId = 700L)

            val written = store1.preferences.first()
            assertEquals(3L, written.selectedLocationId)
            assertEquals(FulfillmentMode.PICKUP, written.fulfillmentMode)
            assertEquals(cart, written.cart)
            assertEquals("ref_paystack_789", written.pendingPaystackReference)
            assertEquals(700L, written.pendingPaystackOrderId)
            scope1.coroutineContext.job.cancelAndJoin()

            val scope2 = CoroutineScope(SupervisorJob() + StandardTestDispatcher(testScheduler))
            val store2 = DataStoreCustomerPreferencesStore(
                dataStore = PreferenceDataStoreFactory.create(scope = scope2) { prefsFile },
            )
            val restored = store2.preferences.first()
            assertEquals(3L, restored.selectedLocationId)
            assertEquals(FulfillmentMode.PICKUP, restored.fulfillmentMode)
            assertEquals(cart, restored.cart)
            assertEquals("ref_paystack_789", restored.pendingPaystackReference)
            assertEquals(700L, restored.pendingPaystackOrderId)

            store2.clearPendingPaystack()
            store2.clearCart()
            store2.setSelectedLocationId(null)

            val cleared = store2.preferences.first()
            assertNull(cleared.selectedLocationId)
            assertEquals(FulfillmentMode.PICKUP, cleared.fulfillmentMode)
            assertEquals(CartState(), cleared.cart)
            assertNull(cleared.pendingPaystackReference)
            assertNull(cleared.pendingPaystackOrderId)
            scope2.coroutineContext.job.cancelAndJoin()
        }

    @Test
    fun `defaults to empty preferences on fresh DataStore`() = runTest {
        val prefsFile = File(tempFolder.newFolder(), "fresh_prefs.preferences_pb")
        val scope = CoroutineScope(SupervisorJob() + StandardTestDispatcher(testScheduler))
        val store = DataStoreCustomerPreferencesStore(
            dataStore = PreferenceDataStoreFactory.create(scope = scope) { prefsFile },
        )

        val initial = store.preferences.first()
        assertEquals(CustomerLocalPreferences(), initial)
        scope.coroutineContext.job.cancelAndJoin()
    }
}
