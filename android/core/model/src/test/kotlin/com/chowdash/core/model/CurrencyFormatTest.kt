package com.chowdash.core.model

import org.junit.Assert.assertEquals
import org.junit.Test

class CurrencyFormatTest {

    @Test
    fun `formatPesewas formats zero and sub-cedi values`() {
        assertEquals("GH₵ 0.00", formatPesewas(0))
        assertEquals("GH₵ 0.05", formatPesewas(5))
        assertEquals("GH₵ 2.50", formatPesewas(250))
    }

    @Test
    fun `formatPesewas formats whole and multi-digit cedi values`() {
        assertEquals("GH₵ 35.00", formatPesewas(3500))
        assertEquals("GH₵ 100.00", formatPesewas(10000))
    }

    @Test
    fun `formatPesewas formats negative amounts with leading minus`() {
        assertEquals("-GH₵ 1.50", formatPesewas(-150))
        assertEquals("-GH₵ 0.05", formatPesewas(-5))
    }
}
