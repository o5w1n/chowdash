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

    suspend fun signIn(email: String, password: String): Result<Unit>

    suspend fun signUp(
        email: String,
        password: String,
        fullName: String,
        phone: String,
    ): Result<Unit>

    suspend fun signOut(): Result<Unit>

    suspend fun getProfile(): Result<UserProfile?>

    suspend fun updateProfile(
        fullName: String?,
        phone: String?,
        defaultLocationId: Long?,
    ): Result<UserProfile>
}
