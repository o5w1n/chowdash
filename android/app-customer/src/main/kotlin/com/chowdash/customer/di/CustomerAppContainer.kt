package com.chowdash.customer.di

import android.content.Context
import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import com.chowdash.core.supabase.AuthRepository
import com.chowdash.core.supabase.CatalogRepository
import com.chowdash.core.supabase.ChatRepository
import com.chowdash.core.supabase.OrderRepository
import com.chowdash.core.supabase.PaymentRepository
import com.chowdash.core.supabase.SupabaseAuthRepository
import com.chowdash.core.supabase.SupabaseCatalogRepository
import com.chowdash.core.supabase.SupabaseChatRepository
import com.chowdash.core.supabase.SupabaseClientFactory
import com.chowdash.core.supabase.SupabaseConfig
import com.chowdash.core.supabase.SupabaseOrderRepository
import com.chowdash.core.supabase.SupabasePaymentRepository
import com.chowdash.customer.data.CustomerPreferencesStore
import com.chowdash.customer.data.DataStoreCustomerPreferencesStore
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.asSharedFlow

class PaystackCallbackBus {
    private val _references = MutableSharedFlow<String>(
        replay = 1,
        extraBufferCapacity = 8,
    )
    val references: SharedFlow<String> = _references.asSharedFlow()

    fun emit(ref: String) {
        val trimmed = ref.trim()
        if (trimmed.isNotEmpty()) {
            _references.tryEmit(trimmed)
        }
    }

    @OptIn(ExperimentalCoroutinesApi::class)
    fun consume() {
        _references.resetReplayCache()
    }
}

class CustomerAppContainer(context: Context) {

    private val appContext = context.applicationContext
    private val config = SupabaseConfig.fromBuildConfig()
    private val supabaseClient = SupabaseClientFactory.create(config)

    val authRepository: AuthRepository = SupabaseAuthRepository(supabaseClient)
    val catalogRepository: CatalogRepository = SupabaseCatalogRepository(supabaseClient)
    val orderRepository: OrderRepository = SupabaseOrderRepository(supabaseClient)
    val paymentRepository: PaymentRepository = SupabasePaymentRepository(
        supabaseClient = supabaseClient,
        defaultCallbackUrl = config.paystackCallbackUrl,
    )
    val chatRepository: ChatRepository = SupabaseChatRepository(supabaseClient)
    val preferencesStore: CustomerPreferencesStore = DataStoreCustomerPreferencesStore.create(appContext)

    private val paystackCallbackBus = PaystackCallbackBus()
    val paystackCallbackReferences: SharedFlow<String> = paystackCallbackBus.references

    fun emitPaystackCallbackReference(ref: String) {
        paystackCallbackBus.emit(ref)
    }

    fun consumePaystackCallbackReference() {
        paystackCallbackBus.consume()
    }

    fun <T : ViewModel> viewModelFactory(creator: () -> T): ViewModelProvider.Factory =
        object : ViewModelProvider.Factory {
            @Suppress("UNCHECKED_CAST")
            override fun <VM : ViewModel> create(modelClass: Class<VM>): VM = creator() as VM
        }
}
