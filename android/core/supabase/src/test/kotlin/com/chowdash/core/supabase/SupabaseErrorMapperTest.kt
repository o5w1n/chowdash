package com.chowdash.core.supabase

import io.github.jan.supabase.exceptions.BadRequestRestException
import io.github.jan.supabase.exceptions.RestException
import io.github.jan.supabase.exceptions.UnauthorizedRestException
import io.github.jan.supabase.exceptions.UnknownRestException
import io.github.jan.supabase.postgrest.exception.PostgrestRestException
import io.ktor.client.HttpClient
import io.ktor.client.call.HttpClientCall
import io.ktor.client.engine.HttpClientEngineBase
import io.ktor.client.engine.HttpClientEngineConfig
import io.ktor.client.request.HttpRequestData
import io.ktor.client.request.HttpResponseData
import io.ktor.client.statement.HttpResponse
import io.ktor.http.ContentType
import io.ktor.http.Headers
import io.ktor.http.HttpMethod
import io.ktor.http.HttpProtocolVersion
import io.ktor.http.HttpStatusCode
import io.ktor.http.Url
import io.ktor.http.content.TextContent
import io.ktor.util.Attributes
import io.ktor.util.date.GMTDate
import io.ktor.utils.io.ByteReadChannel
import io.ktor.utils.io.InternalAPI
import kotlinx.coroutines.Job
import org.junit.AfterClass
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertSame
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.IOException
import java.net.SocketTimeoutException
import kotlin.coroutines.EmptyCoroutineContext

class SupabaseErrorMapperTest {

    @Test
    fun `maps SQLSTATE 22023 message to AppError Validation`() {
        val error = IllegalStateException(
            """{"code":"22023","details":null,"hint":null,"message":"Order subtotal (1500 pesewas) is below vendor minimum (2000 pesewas)"}""",
        )

        val mapped = SupabaseErrorMapper.map(error)

        assertTrue("Expected AppError.Validation, got $mapped", mapped is AppError.Validation)
        assertTrue(mapped.message.contains("below vendor minimum"))
    }

    @Test
    fun `maps plain 22023 message to AppError Validation`() {
        val error = RuntimeException("SQLSTATE 22023: Vendor is unavailable or closed")

        val mapped = SupabaseErrorMapper.map(error)

        assertTrue("Expected AppError.Validation, got $mapped", mapped is AppError.Validation)
        assertTrue(mapped.message.contains("Vendor is unavailable or closed"))
    }

    @Test
    fun `maps SQLSTATE 42501 message to AppError Unauthorized`() {
        val error = IllegalStateException(
            """{"code":"42501","message":"Only the ordering customer can cancel this order"}""",
        )

        val mapped = SupabaseErrorMapper.map(error)

        assertTrue("Expected AppError.Unauthorized, got $mapped", mapped is AppError.Unauthorized)
        assertTrue(mapped.message.contains("Only the ordering customer can cancel this order"))
    }

    @Test
    fun `maps IOException and network causes to AppError Network`() {
        val direct = SupabaseErrorMapper.map(IOException("Unable to resolve host"))
        assertTrue("Expected AppError.Network, got $direct", direct is AppError.Network)

        val wrapped = SupabaseErrorMapper.map(RuntimeException("Request failed", SocketTimeoutException("timeout")))
        assertTrue("Expected AppError.Network for wrapped cause, got $wrapped", wrapped is AppError.Network)
    }

    @Test
    fun `maps generic IllegalStateException to AppError Unknown`() {
        val mapped = SupabaseErrorMapper.map(IllegalStateException("Unexpected state failure"))

        assertTrue("Expected AppError.Unknown, got $mapped", mapped is AppError.Unknown)
        assertEquals("Unexpected state failure", mapped.message)
    }

    @Test
    fun `unwraps AppErrorException directly`() {
        val inner = AppError.Validation("Phone number required")
        val mapped = SupabaseErrorMapper.map(AppErrorException(inner))

        assertSame(inner, mapped)
    }

    @Test
    fun `PostgrestRestException prioritizes clean error message over noisy URL and header metadata`() {
        val ex = PostgrestRestException(
            message = "Order subtotal (1500 pesewas) is below vendor minimum (2000 pesewas)",
            hint = null,
            details = null,
            code = "22023",
            response = fakeHttpResponse(HttpStatusCode.BadRequest),
        )

        assertTrue(ex.message.orEmpty().contains("URL:"))
        val mapped = SupabaseErrorMapper.map(ex)

        assertTrue("Expected AppError.Validation, got $mapped", mapped is AppError.Validation)
        assertEquals(
            "Order subtotal (1500 pesewas) is below vendor minimum (2000 pesewas)",
            mapped.message,
        )
        assertFalse(mapped.message.contains("URL:"))
        assertFalse(mapped.message.contains("Headers:"))
    }

    @Test
    fun `RestException with unknown embedded JSON code falls back to HTTP status classification`() {
        val unauthorized = UnauthorizedRestException(
            error = """{"code":"AUTH_GATEWAY_DENIED","message":"Session expired"}""",
            response = fakeHttpResponse(HttpStatusCode.Unauthorized),
        )
        val mapped401 = SupabaseErrorMapper.map(unauthorized)
        assertTrue("Expected AppError.Unauthorized, got $mapped401", mapped401 is AppError.Unauthorized)
        assertEquals("Session expired", mapped401.message)

        val badRequest = BadRequestRestException(
            error = """{"code":"PAYSTACK_ERR_400","message":"Order payment_method must be momo"}""",
            response = fakeHttpResponse(HttpStatusCode.BadRequest),
        )
        val mapped400 = SupabaseErrorMapper.map(badRequest)
        assertTrue("Expected AppError.Validation, got $mapped400", mapped400 is AppError.Validation)
        assertEquals("Order payment_method must be momo", mapped400.message)

        val unprocessable = UnknownRestException(
            error = """{"code":"PAYSTACK_ERR_422","message":"Invalid mobile money channel"}""",
            response = fakeHttpResponse(HttpStatusCode.UnprocessableEntity),
        )
        val mapped422 = SupabaseErrorMapper.map(unprocessable)
        assertTrue("Expected AppError.Validation, got $mapped422", mapped422 is AppError.Validation)
        assertEquals("Invalid mobile money channel", mapped422.message)

        val serverError = RestException(
            error = """{"code":"UPSTREAM_500","message":"Gateway failure"}""",
            description = null,
            response = fakeHttpResponse(HttpStatusCode.InternalServerError),
        )
        val mapped500 = SupabaseErrorMapper.map(serverError)
        assertTrue("Expected AppError.Unknown, got $mapped500", mapped500 is AppError.Unknown)
        assertEquals("Gateway failure", mapped500.message)
    }

    @Test
    fun `preserves SQLSTATE 23503 foreign key violation code on AppError Validation`() {
        val ex = PostgrestRestException(
            message = "update or delete on table \"menu_items\" violates foreign key constraint \"order_items_menu_item_id_fkey\"",
            hint = null,
            details = "Key (id)=(42) is still referenced from table \"order_items\".",
            code = "23503",
            response = fakeHttpResponse(HttpStatusCode.Conflict),
        )

        val mapped = SupabaseErrorMapper.map(ex)

        assertTrue("Expected AppError.Validation, got $mapped", mapped is AppError.Validation)
        assertEquals("23503", (mapped as AppError.Validation).code)
    }

    @Test
    fun `preserves SQLSTATE 23505 unique violation code on AppError Validation`() {
        val ex = PostgrestRestException(
            message = "duplicate key value violates unique constraint \"vendors_slug_key\"",
            hint = null,
            details = "Key (slug)=(mama-efuas-kitchen) already exists.",
            code = "23505",
            response = fakeHttpResponse(HttpStatusCode.Conflict),
        )

        val mapped = SupabaseErrorMapper.map(ex)

        assertTrue("Expected AppError.Validation, got $mapped", mapped is AppError.Validation)
        assertEquals("23505", (mapped as AppError.Validation).code)
    }

    @Test
    fun `preserves SQLSTATE 42501 permission denied code on AppError Unauthorized`() {
        val ex = PostgrestRestException(
            message = "Delivery confirmation is locked after too many wrong PIN attempts; admin confirmation required",
            hint = null,
            details = null,
            code = "42501",
            response = fakeHttpResponse(HttpStatusCode.Forbidden),
        )

        val mapped = SupabaseErrorMapper.map(ex)

        assertTrue("Expected AppError.Unauthorized, got $mapped", mapped is AppError.Unauthorized)
        assertEquals("42501", (mapped as AppError.Unauthorized).code)
    }

    @Test
    fun `preserves SQLSTATE and PGRST codes extracted from embedded JSON messages`() {
        val fkError = IllegalStateException("""{"code":"23503","message":"Still referenced by order_items"}""")
        val mappedFk = SupabaseErrorMapper.map(fkError)
        assertEquals(AppError.Validation(message = "Still referenced by order_items", code = "23503"), mappedFk)

        val lockedError = IllegalStateException("""{"code":"42501","message":"PIN locked"}""")
        val mappedLocked = SupabaseErrorMapper.map(lockedError)
        assertEquals(AppError.Unauthorized(message = "PIN locked", code = "42501"), mappedLocked)

        val pgrstError = IllegalStateException("""{"code":"PGRST202","message":"Function not found"}""")
        val mappedPgrst = SupabaseErrorMapper.map(pgrstError)
        assertEquals(AppError.Validation(message = "Function not found", code = "PGRST202"), mappedPgrst)
    }

    @OptIn(InternalAPI::class)
    private fun fakeHttpResponse(statusCode: HttpStatusCode): HttpResponse {
        val requestData = HttpRequestData(
            url = Url("http://localhost:54321/rest/v1/rpc/create_order"),
            method = HttpMethod.Post,
            headers = Headers.Empty,
            body = TextContent("", ContentType.Application.Json),
            executionContext = Job(),
            attributes = Attributes(),
        )
        val responseData = HttpResponseData(
            statusCode = statusCode,
            requestTime = GMTDate.START,
            headers = Headers.Empty,
            version = HttpProtocolVersion.HTTP_1_1,
            body = ByteReadChannel.Empty,
            callContext = EmptyCoroutineContext,
        )
        return HttpClientCall(testClient, requestData, responseData).response
    }

    companion object {
        @OptIn(InternalAPI::class)
        private val testClient: HttpClient by lazy {
            HttpClient(
                object : HttpClientEngineBase("test") {
                    override val config = HttpClientEngineConfig()

                    @OptIn(InternalAPI::class)
                    override suspend fun execute(data: HttpRequestData): HttpResponseData =
                        error("Not used in unit tests")
                },
            )
        }

        @JvmStatic
        @AfterClass
        fun tearDown() {
            testClient.close()
        }
    }
}
