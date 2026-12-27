package com.tomer.ontheway.core.data.repository

import android.content.Context
import android.graphics.BitmapFactory
import com.tomer.ontheway.domain.extraction.ProductImageShape
import com.tomer.ontheway.domain.repository.ImageCacheRepository
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.OkHttpClient
import okhttp3.Request
import java.io.File
import java.io.IOException
import java.net.URI
import javax.inject.Inject

/**
 * Downloads a product image to the app's cache directory (SPEC.md section 5.4). Uses a plain
 * OkHttpClient with no Gmail auth header - these are arbitrary store CDN URLs, not Gmail API calls.
 */
class OkHttpImageCacheRepository @Inject constructor(
    @ApplicationContext private val context: Context,
) : ImageCacheRepository {
    private val client = OkHttpClient()

    override suspend fun downloadAndCache(imageUrl: String): String? = withContext(Dispatchers.IO) {
        try {
            val request = Request.Builder().url(imageUrl).build()
            client.newCall(request).execute().use { response ->
                if (!response.isSuccessful) return@withContext null
                val bytes = response.body?.bytes() ?: return@withContext null
                if (!looksLikeProductPhoto(bytes)) return@withContext null
                val dir = File(context.cacheDir, "product_images").apply { mkdirs() }
                // A real image extension, not a generic ".img" - Coil's decoders sniff the actual
                // byte signature regardless, but some Android-side content/MIME resolution (and
                // debugging the cached file by eye) relies on the extension, so don't fight it.
                val extension = imageUrl.substringAfterLast('.', "")
                    .substringBefore('?').substringBefore('#').lowercase()
                    .takeIf { it in KNOWN_IMAGE_EXTENSIONS } ?: "jpg"
                val file = File(dir, "${imageUrl.hashCode()}.$extension")
                file.writeBytes(bytes)
                // A bare absolute path has no URI scheme, which Coil's String model mapper can't
                // resolve to a fetcher (it silently fails to load) - a proper file:// URI is required.
                file.toURI().toString()
            }
        } catch (e: IOException) {
            null
        }
    }

    override suspend fun isValidProductImage(localPath: String): Boolean = withContext(Dispatchers.IO) {
        try {
            // Same "file:" URI vs legacy bare path shapes core:ui's productImageModel() normalizes.
            val file = if (localPath.startsWith("file:")) File(URI(localPath)) else File(localPath)
            looksLikeProductPhoto(file.readBytes())
        } catch (e: Exception) {
            false
        }
    }

    /**
     * Ground-truth check on the actual decoded bytes, not whatever width/height an email's HTML
     * happened to advertise (which can be missing or wrong) - this is what makes "never store a
     * store logo as a product image" an actual guarantee. `inJustDecodeBounds` reads only the
     * image header (no full decode, no bitmap allocation), so this is cheap even for large images.
     */
    private fun looksLikeProductPhoto(bytes: ByteArray): Boolean {
        val options = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        BitmapFactory.decodeByteArray(bytes, 0, bytes.size, options)
        if (options.outWidth <= 0 || options.outHeight <= 0) return false
        return ProductImageShape.looksLikeProductPhoto(options.outWidth, options.outHeight)
    }

    private companion object {
        val KNOWN_IMAGE_EXTENSIONS = setOf("jpg", "jpeg", "png", "webp", "gif")
    }
}
