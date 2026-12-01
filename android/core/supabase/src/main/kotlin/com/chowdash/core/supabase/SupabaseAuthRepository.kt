package com.chowdash.core.supabase

import com.chowdash.core.model.UserProfile
import io.github.jan.supabase.SupabaseClient
import io.github.jan.supabase.auth.auth
import io.github.jan.supabase.auth.providers.builtin.Email
import io.github.jan.supabase.auth.status.SessionStatus
import io.github.jan.supabase.postgrest.from
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put

class SupabaseAuthRepository(
    private val supabaseClient: SupabaseClient,
) : AuthRepository {

    override val sessionStatus: Flow<AuthSessionState> =
        supabaseClient.auth.sessionStatus.map { status ->
            when (status) {
                is SessionStatus.Initializing -> AuthSessionState.INITIALIZING
                is SessionStatus.Authenticated -> AuthSessionState.AUTHENTICATED
                is SessionStatus.NotAuthenticated,
                is SessionStatus.RefreshFailure,
                -> AuthSessionState.UNAUTHENTICATED
            }
        }

    override suspend fun currentUserId(): String? =
        supabaseClient.currentUserIdOrNull()

    override suspend fun currentUserEmail(): String? {
        runCatching { supabaseClient.auth.awaitInitialization() }
        return supabaseClient.auth.currentUserOrNull()?.email
            ?: supabaseClient.auth.currentSessionOrNull()?.user?.email
    }

    override suspend fun signIn(email: String, password: String): Result<Unit> =
        wrapSupabaseCall {
            supabaseClient.auth.signInWith(Email) {
                this.email = email.trim()
                this.password = password
            }
        }

    override suspend fun signUp(
        email: String,
        password: String,
        fullName: String,
        phone: String,
    ): Result<Unit> = wrapSupabaseCall {
        val cleanName = fullName.trim()
        val cleanPhone = phone.trim()

        supabaseClient.auth.signUpWith(Email) {
            this.email = email.trim()
            this.password = password
            if (cleanName.isNotEmpty() || cleanPhone.isNotEmpty()) {
                data = buildJsonObject {
                    if (cleanName.isNotEmpty()) put("full_name", cleanName)
                    if (cleanPhone.isNotEmpty()) put("phone", cleanPhone)
                }
            }
        }

        val uid = currentUserId()
        if (uid != null && (cleanName.isNotEmpty() || cleanPhone.isNotEmpty())) {
            supabaseClient.from("profiles").update({
                if (cleanName.isNotEmpty()) set("full_name", cleanName)
                if (cleanPhone.isNotEmpty()) set("phone", cleanPhone)
            }) {
                filter { eq("id", uid) }
            }
        }
    }

    override suspend fun signOut(): Result<Unit> = wrapSupabaseCall {
        supabaseClient.auth.signOut()
    }

    override suspend fun getProfile(): Result<UserProfile?> = wrapSupabaseCall {
        val uid = currentUserId() ?: return@wrapSupabaseCall null
        supabaseClient.from("profiles")
            .select {
                filter { eq("id", uid) }
            }
            .decodeSingleOrNull<UserProfile>()
    }

    override suspend fun updateProfile(
        fullName: String?,
        phone: String?,
        defaultLocationId: Long?,
    ): Result<UserProfile> = wrapSupabaseCall {
        val uid = currentUserId()
            ?: throw AppErrorException(AppError.Unauthorized("Please sign in to update your profile."))

        if (fullName == null && phone == null && defaultLocationId == null) {
            return@wrapSupabaseCall supabaseClient.from("profiles")
                .select {
                    filter { eq("id", uid) }
                }
                .decodeSingleOrNull<UserProfile>()
                ?: throw AppErrorException(AppError.Validation("Profile not found."))
        }

        supabaseClient.from("profiles")
            .update({
                if (fullName != null) {
                    val cleanName = fullName.trim()
                    if (cleanName.isNotEmpty()) set("full_name", cleanName) else setToNull("full_name")
                }
                if (phone != null) {
                    val cleanPhone = phone.trim()
                    if (cleanPhone.isNotEmpty()) set("phone", cleanPhone) else setToNull("phone")
                }
                if (defaultLocationId != null) {
                    set("default_location_id", defaultLocationId)
                }
            }) {
                select()
                filter { eq("id", uid) }
            }
            .decodeSingle<UserProfile>()
    }
}
