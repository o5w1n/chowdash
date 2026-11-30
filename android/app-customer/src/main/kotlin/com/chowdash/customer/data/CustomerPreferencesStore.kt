package com.chowdash.customer.data

import android.content.Context
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.emptyPreferences
import androidx.datastore.preferences.core.longPreferencesKey
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import com.chowdash.core.model.CartState
import com.chowdash.core.model.FulfillmentMode
import com.chowdash.core.supabase.SupabaseConfig
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.map
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import java.io.IOException

data class CustomerLocalPreferences(
    val selectedLocationId: Long? = null,
    val fulfillmentMode: FulfillmentMode = FulfillmentMode.DELIVERY,
    val cart: CartState = CartState(),
    val pendingPaystackReference: String? = null,
    val pendingPaystackOrderId: Long? = null,
)

interface CustomerPreferencesStore {
    val preferences: Flow<CustomerLocalPreferences>

    suspend fun setSelectedLocationId(locationId: Long?)

    suspend fun setFulfillmentMode(mode: FulfillmentMode)

    suspend fun saveCart(cart: CartState)

    suspend fun clearCart()

    suspend fun setPendingPaystack(reference: String, orderId: Long)

    suspend fun clearPendingPaystack()
}

private val Context.customerPreferencesDataStore: DataStore<Preferences> by preferencesDataStore(
    name = "chowdash_customer_prefs",
)

class DataStoreCustomerPreferencesStore(
    private val dataStore: DataStore<Preferences>,
    private val json: Json = SupabaseConfig.ChowDashJson,
) : CustomerPreferencesStore {

    override val preferences: Flow<CustomerLocalPreferences> =
        dataStore.data
            .catch { error ->
                if (error is IOException) {
                    emit(emptyPreferences())
                } else {
                    throw error
                }
            }
            .map { prefs ->
                val mode = prefs[Keys.FULFILLMENT_MODE]
                    ?.let { raw -> FulfillmentMode.entries.firstOrNull { it.wireValue == raw } }
                    ?: FulfillmentMode.DELIVERY
                val cart = prefs[Keys.CART_JSON]
                    ?.let { raw -> runCatching { json.decodeFromString<CartState>(raw) }.getOrNull() }
                    ?: CartState()

                CustomerLocalPreferences(
                    selectedLocationId = prefs[Keys.SELECTED_LOCATION_ID],
                    fulfillmentMode = mode,
                    cart = cart,
                    pendingPaystackReference = prefs[Keys.PENDING_PAYSTACK_REFERENCE],
                    pendingPaystackOrderId = prefs[Keys.PENDING_PAYSTACK_ORDER_ID],
                )
            }

    override suspend fun setSelectedLocationId(locationId: Long?) {
        dataStore.edit { prefs ->
            if (locationId == null) {
                prefs.remove(Keys.SELECTED_LOCATION_ID)
            } else {
                prefs[Keys.SELECTED_LOCATION_ID] = locationId
            }
        }
    }

    override suspend fun setFulfillmentMode(mode: FulfillmentMode) {
        dataStore.edit { prefs ->
            prefs[Keys.FULFILLMENT_MODE] = mode.wireValue
        }
    }

    override suspend fun saveCart(cart: CartState) {
        dataStore.edit { prefs ->
            if (cart.items.isEmpty()) {
                prefs.remove(Keys.CART_JSON)
            } else {
                prefs[Keys.CART_JSON] = json.encodeToString(cart)
            }
        }
    }

    override suspend fun clearCart() {
        dataStore.edit { prefs ->
            prefs.remove(Keys.CART_JSON)
        }
    }

    override suspend fun setPendingPaystack(reference: String, orderId: Long) {
        val trimmed = reference.trim()
        dataStore.edit { prefs ->
            if (trimmed.isEmpty()) {
                prefs.remove(Keys.PENDING_PAYSTACK_REFERENCE)
                prefs.remove(Keys.PENDING_PAYSTACK_ORDER_ID)
            } else {
                prefs[Keys.PENDING_PAYSTACK_REFERENCE] = trimmed
                prefs[Keys.PENDING_PAYSTACK_ORDER_ID] = orderId
            }
        }
    }

    override suspend fun clearPendingPaystack() {
        dataStore.edit { prefs ->
            prefs.remove(Keys.PENDING_PAYSTACK_REFERENCE)
            prefs.remove(Keys.PENDING_PAYSTACK_ORDER_ID)
        }
    }

    private object Keys {
        val SELECTED_LOCATION_ID = longPreferencesKey("selected_location_id")
        val FULFILLMENT_MODE = stringPreferencesKey("fulfillment_mode")
        val CART_JSON = stringPreferencesKey("cart_json")
        val PENDING_PAYSTACK_REFERENCE = stringPreferencesKey("pending_paystack_reference")
        val PENDING_PAYSTACK_ORDER_ID = longPreferencesKey("pending_paystack_order_id")
    }

    companion object {
        fun create(context: Context): DataStoreCustomerPreferencesStore =
            DataStoreCustomerPreferencesStore(
                dataStore = context.applicationContext.customerPreferencesDataStore,
            )
    }
}
