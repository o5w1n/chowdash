package com.chowdash.core.supabase

object StoragePathBuilder {
    fun buildVendorAssetPath(vendorId: Long, relativePath: String): String {
        require(vendorId > 0L) { "vendorId must be positive" }
        val trimmed = relativePath.trim()
        require(trimmed.isNotEmpty()) { "relativePath must not be blank" }
        require(!trimmed.startsWith("/")) { "relativePath must not start with '/'" }
        require(!trimmed.contains('\\')) { "relativePath must not contain backslashes" }
        val segments = trimmed.split('/')
        require(segments.none { it.isBlank() || it == ".." }) {
            "relativePath must not contain empty or '..' segments"
        }
        return "vendors/$vendorId/$trimmed"
    }

    fun buildDeliveryProofPath(orderId: Long, fileName: String): String {
        require(orderId > 0L) { "orderId must be positive" }
        val trimmed = fileName.trim()
        require(trimmed.isNotEmpty()) { "fileName must not be blank" }
        require(trimmed != ".") { "fileName must not be '.'" }
        require(!trimmed.contains('/')) { "fileName must not contain '/'" }
        require(!trimmed.contains('\\')) { "fileName must not contain backslashes" }
        require(!trimmed.contains("..")) { "fileName must not contain '..'" }
        return "$orderId/$trimmed"
    }
}

interface StorageRepository {
    suspend fun uploadVendorAsset(
        vendorId: Long,
        relativePath: String,
        bytes: ByteArray,
        contentType: String = "image/jpeg",
    ): Result<String>

    suspend fun uploadDeliveryProof(
        orderId: Long,
        fileName: String,
        bytes: ByteArray,
        contentType: String = "image/jpeg",
    ): Result<String>
}
