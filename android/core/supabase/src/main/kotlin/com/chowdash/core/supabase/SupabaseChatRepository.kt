package com.chowdash.core.supabase

import com.chowdash.core.model.OrderMessage
import io.github.jan.supabase.SupabaseClient
import io.github.jan.supabase.postgrest.from
import io.github.jan.supabase.postgrest.postgrest
import io.github.jan.supabase.postgrest.query.Order
import io.github.jan.supabase.postgrest.query.filter.FilterOperation
import io.github.jan.supabase.postgrest.query.filter.FilterOperator
import io.github.jan.supabase.postgrest.rpc
import io.github.jan.supabase.realtime.PostgresAction
import io.github.jan.supabase.realtime.decodeRecord
import kotlinx.coroutines.flow.Flow
import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable
import java.util.UUID

class SupabaseChatRepository(
    private val supabaseClient: SupabaseClient,
) : ChatRepository {

    override suspend fun getOrderMessages(orderId: Long): Result<List<OrderMessage>> =
        wrapSupabaseCall {
            supabaseClient.from("order_messages")
                .select {
                    filter { eq("order_id", orderId) }
                    order("created_at", Order.ASCENDING)
                    order("id", Order.ASCENDING)
                }
                .decodeList<OrderMessage>()
        }

    override suspend fun sendOrderMessage(orderId: Long, body: String): Result<OrderMessage> =
        wrapSupabaseCall {
            val cleanBody = body.trim()
            if (cleanBody.isEmpty()) {
                throw AppErrorException(AppError.Validation("Message cannot be empty."))
            }

            supabaseClient.postgrest
                .rpc(
                    "send_order_message",
                    SendOrderMessageRpcParams(
                        pOrderId = orderId,
                        pBody = cleanBody,
                    ),
                )
                .decodeAs<OrderMessage>()
        }

    override fun observeOrderMessages(orderId: Long): Flow<OrderMessage> =
        supabaseClient.observePostgresTable<PostgresAction.Insert, OrderMessage>(
            channelTopic = "order-messages:$orderId-${UUID.randomUUID()}",
            filterBuilder = {
                table = "order_messages"
                filter(FilterOperation("order_id", FilterOperator.EQ, orderId))
            },
            mapper = { action -> action.decodeRecord<OrderMessage>() },
        )

    @Serializable
    private data class SendOrderMessageRpcParams(
        @SerialName("p_order_id") val pOrderId: Long,
        @SerialName("p_body") val pBody: String,
    )
}
