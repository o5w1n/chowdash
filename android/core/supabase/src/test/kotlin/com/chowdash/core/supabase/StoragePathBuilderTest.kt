package com.chowdash.core.supabase

import org.junit.Assert.assertEquals
import org.junit.Assert.assertThrows
import org.junit.Test

class StoragePathBuilderTest {

    @Test
    fun `builds scoped vendor asset paths for valid vendorId and relativePath`() {
        assertEquals(
            "vendors/7/items/abc.jpg",
            StoragePathBuilder.buildVendorAssetPath(7L, "items/abc.jpg"),
        )
        assertEquals(
            "vendors/1/cover_1234.jpg",
            StoragePathBuilder.buildVendorAssetPath(1L, "cover_1234.jpg"),
        )
        assertEquals(
            "vendors/42/logo_abcd.jpg",
            StoragePathBuilder.buildVendorAssetPath(42L, "logo_abcd.jpg"),
        )
    }

    @Test
    fun `rejects non-positive vendorId`() {
        assertThrows(IllegalArgumentException::class.java) {
            StoragePathBuilder.buildVendorAssetPath(0L, "items/abc.jpg")
        }
        assertThrows(IllegalArgumentException::class.java) {
            StoragePathBuilder.buildVendorAssetPath(-5L, "items/abc.jpg")
        }
    }

    @Test
    fun `rejects blank, leading slash, backslash, and parent traversal paths`() {
        val invalidPaths = listOf(
            "",
            "   ",
            "/items/abc.jpg",
            "items\\abc.jpg",
            "\\cover.jpg",
            "..",
            "../other.jpg",
            "items/../secret.jpg",
            "items/sub/..",
            "items//abc.jpg",
            "items/",
        )
        for (path in invalidPaths) {
            assertThrows("Expected rejection for path '$path'", IllegalArgumentException::class.java) {
                StoragePathBuilder.buildVendorAssetPath(7L, path)
            }
        }
    }

    @Test
    fun `builds scoped delivery proof paths for valid orderId and fileName`() {
        assertEquals(
            "42/proof_1.jpg",
            StoragePathBuilder.buildDeliveryProofPath(42L, "proof_1.jpg"),
        )
        assertEquals(
            "9/abc-123.jpg",
            StoragePathBuilder.buildDeliveryProofPath(9L, "  abc-123.jpg  "),
        )
    }

    @Test
    fun `rejects non-positive orderId for delivery proof path`() {
        assertThrows(IllegalArgumentException::class.java) {
            StoragePathBuilder.buildDeliveryProofPath(0L, "proof_1.jpg")
        }
        assertThrows(IllegalArgumentException::class.java) {
            StoragePathBuilder.buildDeliveryProofPath(-1L, "proof_1.jpg")
        }
    }

    @Test
    fun `rejects blank, slash, backslash, dot, and traversal fileNames for delivery proof path`() {
        val invalidFileNames = listOf(
            "",
            "   ",
            ".",
            "..",
            "../proof.jpg",
            "sub/proof.jpg",
            "/proof.jpg",
            "sub\\proof.jpg",
            "\\proof.jpg",
            "proof..jpg",
        )
        for (fileName in invalidFileNames) {
            assertThrows("Expected rejection for fileName '$fileName'", IllegalArgumentException::class.java) {
                StoragePathBuilder.buildDeliveryProofPath(42L, fileName)
            }
        }
    }
}
