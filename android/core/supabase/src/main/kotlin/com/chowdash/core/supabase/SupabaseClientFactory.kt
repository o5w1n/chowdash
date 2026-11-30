package com.chowdash.core.supabase

import io.github.jan.supabase.SupabaseClient
import io.github.jan.supabase.auth.Auth
import io.github.jan.supabase.auth.auth
import io.github.jan.supabase.createSupabaseClient
import io.github.jan.supabase.functions.Functions
import io.github.jan.supabase.postgrest.Postgrest
import io.github.jan.supabase.realtime.PostgresAction
import io.github.jan.supabase.realtime.PostgresChangeFilter
import io.github.jan.supabase.realtime.Realtime
import io.github.jan.supabase.realtime.channel
import io.github.jan.supabase.realtime.postgresChangeFlow
import io.github.jan.supabase.realtime.realtime
import io.github.jan.supabase.serializer.KotlinXSerializer
import io.github.jan.supabase.storage.Storage
import io.ktor.client.engine.okhttp.OkHttp
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.channelFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

object SupabaseClientFactory {
    fun create(config: SupabaseConfig = SupabaseConfig.fromBuildConfig()): SupabaseClient {
        require(config.supabaseUrl.isNotBlank()) {
            "CHOWDASH_SUPABASE_URL must not be blank"
        }

        return createSupabaseClient(
            supabaseUrl = config.supabaseUrl,
            supabaseKey = config.supabasePublishableKey,
        ) {
            httpEngine = OkHttp.create()
            defaultSerializer = KotlinXSerializer(SupabaseConfig.ChowDashJson)
            install(Auth)
            install(Postgrest)
            install(Realtime) {
                connectOnSubscribe = true
            }
            install(Functions)
            install(Storage)
        }
    }
}

internal suspend fun SupabaseClient.currentUserIdOrNull(): String? {
    runCatching { auth.awaitInitialization() }
    return auth.currentUserOrNull()?.id
        ?: auth.currentSessionOrNull()?.user?.id
}

internal inline fun <reified Action : PostgresAction, T> SupabaseClient.observePostgresTable(
    channelTopic: String,
    schema: String = "public",
    crossinline filterBuilder: PostgresChangeFilter.() -> Unit,
    crossinline mapper: (Action) -> T?,
): Flow<T> = channelFlow {
    val channel = this@observePostgresTable.channel(channelTopic)
    val changeFlow = channel.postgresChangeFlow<Action>(schema = schema) {
        filterBuilder()
    }
    val collectorJob = launch {
        changeFlow.collect { action ->
            val mapped = mapper(action)
            if (mapped != null) {
                send(mapped)
            }
        }
    }
    try {
        channel.subscribe(blockUntilSubscribed = false)
        collectorJob.join()
    } finally {
        collectorJob.cancel()
        withContext(NonCancellable) {
            runCatching { this@observePostgresTable.realtime.removeChannel(channel) }
        }
    }
}
