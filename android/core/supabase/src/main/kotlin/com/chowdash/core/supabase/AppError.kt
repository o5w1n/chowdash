package com.chowdash.core.supabase

import io.github.jan.supabase.auth.exception.AuthErrorCode
import io.github.jan.supabase.auth.exception.AuthRestException
import io.github.jan.supabase.auth.exception.AuthSessionMissingException
import io.github.jan.supabase.exceptions.BadRequestRestException
import io.github.jan.supabase.exceptions.HttpRequestException
import io.github.jan.supabase.exceptions.NotFoundRestException
import io.github.jan.supabase.exceptions.RestException
import io.github.jan.supabase.exceptions.UnauthorizedRestException
import io.github.jan.supabase.postgrest.exception.PostgrestRestException
import io.ktor.client.plugins.HttpRequestTimeoutException
import kotlinx.coroutines.CancellationException
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.jsonPrimitive
import java.io.IOException

sealed interface AppError {
    val message: String

    data class Validation(
        override val message: String,
        val code: String? = null,
    ) : AppError

    data class Unauthorized(
        override val message: String,
        val code: String? = null,
    ) : AppError

    data class Network(override val message: String) : AppError

    data class Unknown(override val message: String) : AppError
}

class AppErrorException(
    val error: AppError,
    cause: Throwable? = null,
) : Exception(error.message, cause)

object SupabaseErrorMapper {

    private val lenientJson = Json { ignoreUnknownKeys = true }
    private val sqlStateRegex = Regex("""\b(22023|23505|23503|23514|23502|22P02|P0002|42501|PGRST\d{3})\b""")
    private val validationSqlStates = setOf("22023", "23505", "23503", "23514", "23502", "22P02", "P0002")
    private val unauthorizedPgrstCodes = setOf("PGRST301", "PGRST302", "PGRST303")
    private val authMessageMarkers = listOf(
        "invalid login credentials",
        "invalid_credentials",
        "jwt expired",
        "session_not_found",
        "authentication required",
    )

    fun map(error: Throwable): AppError {
        if (error is AppErrorException) {
            return error.error
        }

        if (isNetworkError(error)) {
            val detail = error.message?.trim()?.takeIf { it.isNotEmpty() }
                ?: "Network connection failed. Please try again."
            return AppError.Network(detail)
        }

        if (error is AuthSessionMissingException) {
            return AppError.Unauthorized("Please sign in to continue.")
        }

        if (error is AuthRestException) {
            return mapAuthRestException(error)
        }

        if (error is PostgrestRestException) {
            return mapPostgrestRestException(error)
        }

        if (error is RestException) {
            return mapGenericRestException(error)
        }

        return mapFromMessage(error.message)
    }

    private fun isNetworkError(error: Throwable): Boolean {
        var current: Throwable? = error
        var depth = 0
        while (current != null && depth < 12) {
            if (current is IOException ||
                current is HttpRequestException ||
                current is HttpRequestTimeoutException
            ) {
                return true
            }
            current = current.cause
            depth++
        }
        return false
    }

    private fun mapAuthRestException(error: AuthRestException): AppError {
        val message = extractReadableMessage(error.errorDescription, error.error, error.message)
            ?: "Authentication failed."
        return when (error.errorCode) {
            AuthErrorCode.InvalidCredentials,
            AuthErrorCode.BadJwt,
            AuthErrorCode.NoAuthorization,
            AuthErrorCode.NotAdmin,
            AuthErrorCode.SessionNotFound,
            AuthErrorCode.SessionExpired,
            AuthErrorCode.RefreshTokenNotFound,
            AuthErrorCode.RefreshTokenAlreadyUsed,
            AuthErrorCode.UserBanned,
            AuthErrorCode.InsufficientAal,
            -> AppError.Unauthorized(message)

            AuthErrorCode.ValidationFailed,
            AuthErrorCode.BadJson,
            AuthErrorCode.EmailExists,
            AuthErrorCode.PhoneExists,
            AuthErrorCode.UserAlreadyExists,
            AuthErrorCode.WeakPassword,
            AuthErrorCode.SamePassword,
            AuthErrorCode.EmailAddressNotAuthorized,
            AuthErrorCode.EmailNotConfirmed,
            AuthErrorCode.PhoneNotConfirmed,
            AuthErrorCode.OverRequestRateLimit,
            AuthErrorCode.OverEmailSendRateLimit,
            AuthErrorCode.OverSmsSendRateLimit,
            -> AppError.Validation(message)

            AuthErrorCode.RequestTimeout,
            AuthErrorCode.HookTimeout,
            AuthErrorCode.HookTimeoutAfterRetry,
            -> AppError.Network(message)

            else -> when (error.statusCode) {
                401, 403 -> AppError.Unauthorized(message)
                400, 404, 409, 422 -> AppError.Validation(message)
                else -> AppError.Unknown(message)
            }
        }
    }

    private fun mapPostgrestRestException(error: PostgrestRestException): AppError {
        val message = extractReadableMessage(error.error, error.description, error.hint, error.message)
            ?: "Request could not be completed."
        val code = error.code?.uppercase()

        if (code == "42501" || code in unauthorizedPgrstCodes || error.statusCode in listOf(401, 403)) {
            return AppError.Unauthorized(message, code = code)
        }
        if (code in validationSqlStates || code?.startsWith("PGRST") == true || error.statusCode in listOf(400, 404, 409, 422)) {
            return AppError.Validation(message, code = code)
        }
        return mapFromMessage(message, fallbackCode = code)
    }

    private fun mapGenericRestException(error: RestException): AppError {
        val rawBodyOrDesc = extractReadableMessage(error.error, error.description, error.message)
        val embedded = parseEmbeddedJson(error.error)
            ?: parseEmbeddedJson(error.description)
            ?: parseEmbeddedJson(error.message)
        val code = embedded?.code?.uppercase()
        val message = embedded?.message ?: rawBodyOrDesc ?: "Request failed."

        if (code != null) {
            val mappedByCode = mapByCode(code, message)
            if (mappedByCode !is AppError.Unknown) {
                return mappedByCode
            }
        }

        return when {
            error is UnauthorizedRestException || error.statusCode == 401 || error.statusCode == 403 ->
                AppError.Unauthorized(message)
            error is BadRequestRestException || error is NotFoundRestException || error.statusCode in listOf(400, 404, 409, 422) ->
                AppError.Validation(message)
            else -> mapFromMessage(message)
        }
    }

    private fun mapFromMessage(rawMessage: String?, fallbackCode: String? = null): AppError {
        val trimmed = rawMessage?.trim()?.takeIf { it.isNotEmpty() }
            ?: return AppError.Unknown("Something went wrong. Please try again.")

        val embedded = parseEmbeddedJson(trimmed)
        val code = (embedded?.code ?: fallbackCode ?: sqlStateRegex.find(trimmed)?.value)?.uppercase()
        val readableMessage = embedded?.message ?: trimmed

        if (code != null) {
            return mapByCode(code, readableMessage)
        }

        val lower = readableMessage.lowercase()
        if (authMessageMarkers.any { it in lower }) {
            return AppError.Unauthorized(readableMessage)
        }

        return AppError.Unknown(readableMessage)
    }

    private fun mapByCode(code: String, message: String): AppError =
        when {
            code == "42501" || code in unauthorizedPgrstCodes -> AppError.Unauthorized(message, code = code)
            code in validationSqlStates || code.startsWith("PGRST") -> AppError.Validation(message, code = code)
            else -> AppError.Unknown(message)
        }

    private fun extractReadableMessage(vararg candidates: String?): String? {
        for (candidate in candidates) {
            val trimmed = candidate?.trim()?.takeIf { it.isNotEmpty() } ?: continue
            val embedded = parseEmbeddedJson(trimmed)
            if (embedded?.message != null) {
                return embedded.message
            }
            return trimmed
        }
        return null
    }

    private data class EmbeddedPayload(val code: String?, val message: String?)

    private fun parseEmbeddedJson(raw: String?): EmbeddedPayload? {
        if (raw.isNullOrBlank()) return null
        val start = raw.indexOf('{')
        val end = raw.lastIndexOf('}')
        if (start < 0 || end <= start) return null
        val candidate = raw.substring(start, end + 1)
        val obj = runCatching {
            lenientJson.parseToJsonElement(candidate) as? JsonObject
        }.getOrNull() ?: return null

        val code = obj["code"]?.jsonPrimitive?.contentOrNull?.trim()?.takeIf { it.isNotEmpty() }
        val message = (obj["message"] ?: obj["error_description"] ?: obj["error"] ?: obj["msg"])
            ?.jsonPrimitive
            ?.contentOrNull
            ?.trim()
            ?.takeIf { it.isNotEmpty() }
        return EmbeddedPayload(code = code, message = message)
    }
}

internal suspend inline fun <T> wrapSupabaseCall(crossinline block: suspend () -> T): Result<T> =
    try {
        Result.success(block())
    } catch (cancel: CancellationException) {
        throw cancel
    } catch (error: Throwable) {
        Result.failure(AppErrorException(SupabaseErrorMapper.map(error), error))
    }
