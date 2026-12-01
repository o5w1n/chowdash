package com.chowdash.core.supabase

import com.chowdash.core.model.UserProfile
import kotlinx.coroutines.flow.Flow

enum class AuthSessionState {
    INITIALIZING,
    AUTHENTICATED,
    UNAUTHENTICATED,
}

interface AuthRepository {
    val sessionStatus: Flow<AuthSessionState>

    suspend fun currentUserId(): String?

    suspend fun currentUserEmail(): String? = null

    suspend fun signIn(email: String, password: String): Result<Unit>

    suspend fun signUp(
        email: String,
        password: String,
        fullName: String,
        phone: String,
    ): Result<Unit>

    suspend fun signOut(): Result<Unit>

    suspend fun getProfile(): Result<UserProfile?>

    /**
     * Partially updates the signed-in customer's profile.
     *
     * - Passing `null` for any argument leaves that column unchanged in Postgres.
     * - Passing a blank string for [fullName] or [phone] clears that column to `NULL`.
     * - If all arguments are `null`, fetches and returns the current profile without issuing a write.
     */
    suspend fun updateProfile(
        fullName: String?,
        phone: String?,
        defaultLocationId: Long?,
    ): Result<UserProfile>
}
