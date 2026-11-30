package com.chowdash.core.supabase

import com.chowdash.core.model.OrderMessage
import kotlinx.coroutines.flow.Flow

interface ChatRepository {
    suspend fun getOrderMessages(orderId: Long): Result<List<OrderMessage>>

    suspend fun sendOrderMessage(orderId: Long, body: String): Result<OrderMessage>

    fun observeOrderMessages(orderId: Long): Flow<OrderMessage>
}
