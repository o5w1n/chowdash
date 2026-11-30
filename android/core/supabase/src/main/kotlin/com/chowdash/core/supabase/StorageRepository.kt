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
}

interface StorageRepository {
    suspend fun uploadVendorAsset(
        vendorId: Long,
        relativePath: String,
        bytes: ByteArray,
        contentType: String = "image/jpeg",
    ): Result<String>
}
