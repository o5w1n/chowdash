package com.chowdash.rider.media

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.net.Uri
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.ByteArrayOutputStream
import kotlin.math.max
import kotlin.math.roundToInt

interface RiderImageCompressor {
    suspend fun compressUriToJpeg(
        uriString: String,
        maxDimensionPx: Int = 1280,
        quality: Int = 82,
    ): Result<ByteArray>
}

class AndroidRiderImageCompressor(
    private val context: Context,
) : RiderImageCompressor {

    override suspend fun compressUriToJpeg(
        uriString: String,
        maxDimensionPx: Int,
        quality: Int,
    ): Result<ByteArray> = withContext(Dispatchers.IO) {
        try {
            require(uriString.isNotBlank()) { "Image URI must not be blank." }
            require(maxDimensionPx > 0) { "maxDimensionPx must be positive." }
            require(quality in 1..100) { "quality must be between 1 and 100." }

            val uri = Uri.parse(uriString)
            val boundsOptions = BitmapFactory.Options().apply {
                inJustDecodeBounds = true
            }
            context.contentResolver.openInputStream(uri)?.use { stream ->
                BitmapFactory.decodeStream(stream, null, boundsOptions)
            } ?: return@withContext Result.failure(IllegalArgumentException("Unable to open selected image."))

            val srcWidth = boundsOptions.outWidth
            val srcHeight = boundsOptions.outHeight
            if (srcWidth <= 0 || srcHeight <= 0) {
                return@withContext Result.failure(IllegalArgumentException("Selected file is not a valid image."))
            }

            val decodeOptions = BitmapFactory.Options().apply {
                inSampleSize = calculateInSampleSize(srcWidth, srcHeight, maxDimensionPx)
            }
            val decoded = context.contentResolver.openInputStream(uri)?.use { stream ->
                BitmapFactory.decodeStream(stream, null, decodeOptions)
            } ?: return@withContext Result.failure(IllegalArgumentException("Unable to decode selected image."))

            var scaled: Bitmap? = null
            try {
                val longestEdge = max(decoded.width, decoded.height)
                val targetBitmap = if (longestEdge > maxDimensionPx) {
                    val scale = maxDimensionPx.toFloat() / longestEdge.toFloat()
                    val targetWidth = (decoded.width * scale).roundToInt().coerceAtLeast(1)
                    val targetHeight = (decoded.height * scale).roundToInt().coerceAtLeast(1)
                    Bitmap.createScaledBitmap(decoded, targetWidth, targetHeight, true).also {
                        scaled = it
                    }
                } else {
                    decoded
                }

                val output = ByteArrayOutputStream()
                val compressed = targetBitmap.compress(Bitmap.CompressFormat.JPEG, quality, output)
                if (!compressed) {
                    return@withContext Result.failure(IllegalStateException("Failed to compress image to JPEG."))
                }
                Result.success(output.toByteArray())
            } finally {
                if (scaled != null && scaled !== decoded && !scaled!!.isRecycled) {
                    scaled!!.recycle()
                }
                if (!decoded.isRecycled) {
                    decoded.recycle()
                }
            }
        } catch (cancel: CancellationException) {
            throw cancel
        } catch (error: Throwable) {
            Result.failure(error)
        }
    }

    private fun calculateInSampleSize(
        width: Int,
        height: Int,
        maxDimensionPx: Int,
    ): Int {
        var sampleSize = 1
        var longest = max(width, height)
        while (longest / 2 >= maxDimensionPx) {
            sampleSize *= 2
            longest /= 2
        }
        return sampleSize
    }
}
