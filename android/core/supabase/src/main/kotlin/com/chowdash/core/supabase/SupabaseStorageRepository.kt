package com.chowdash.core.supabase

import io.github.jan.supabase.SupabaseClient
import io.github.jan.supabase.storage.storage
import io.ktor.http.ContentType

class SupabaseStorageRepository(
    private val supabaseClient: SupabaseClient,
) : StorageRepository {

    override suspend fun uploadVendorAsset(
        vendorId: Long,
        relativePath: String,
        bytes: ByteArray,
        contentType: String,
    ): Result<String> = wrapSupabaseCall {
        if (bytes.isEmpty()) {
            throw AppErrorException(AppError.Validation("Image data must not be empty."))
        }
        val path = runCatching {
            StoragePathBuilder.buildVendorAssetPath(vendorId, relativePath)
        }.getOrElse { error ->
            throw AppErrorException(AppError.Validation(error.message ?: "Invalid upload path."), error)
        }
        val parsedContentType = runCatching {
            ContentType.parse(contentType)
        }.getOrElse { error ->
            throw AppErrorException(AppError.Validation("Invalid content type: $contentType"), error)
        }

        val bucket = supabaseClient.storage.from(PUBLIC_ASSETS_BUCKET)
        bucket.upload(path = path, data = bytes) {
            upsert = false
            this.contentType = parsedContentType
        }
        bucket.publicUrl(path)
    }

    override suspend fun uploadDeliveryProof(
        orderId: Long,
        fileName: String,
        bytes: ByteArray,
        contentType: String,
    ): Result<String> = wrapSupabaseCall {
        if (bytes.isEmpty()) {
            throw AppErrorException(AppError.Validation("Image data must not be empty."))
        }
        val path = runCatching {
            StoragePathBuilder.buildDeliveryProofPath(orderId, fileName)
        }.getOrElse { error ->
            throw AppErrorException(AppError.Validation(error.message ?: "Invalid upload path."), error)
        }
        val parsedContentType = runCatching {
            ContentType.parse(contentType)
        }.getOrElse { error ->
            throw AppErrorException(AppError.Validation("Invalid content type: $contentType"), error)
        }

        val bucket = supabaseClient.storage.from(DELIVERY_PROOFS_BUCKET)
        bucket.upload(path = path, data = bytes) {
            upsert = false
            this.contentType = parsedContentType
        }
        path
    }

    companion object {
        const val PUBLIC_ASSETS_BUCKET = "public-assets"
        const val DELIVERY_PROOFS_BUCKET = "delivery-proofs"
    }
}
