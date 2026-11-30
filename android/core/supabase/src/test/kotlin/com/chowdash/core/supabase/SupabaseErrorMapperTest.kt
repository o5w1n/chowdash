package com.chowdash.core.supabase

import org.junit.Assert.assertEquals
import org.junit.Assert.assertSame
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.IOException
import java.net.SocketTimeoutException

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
}
