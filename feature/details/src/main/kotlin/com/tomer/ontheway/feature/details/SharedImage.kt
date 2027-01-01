package com.tomer.ontheway.feature.details

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.net.Uri
import android.util.Log
import androidx.compose.foundation.layout.Box
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asAndroidBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.rememberGraphicsLayer
import androidx.compose.ui.layout.layout
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.Density
import androidx.core.content.FileProvider
import com.tomer.ontheway.core.ui.pkg.productImageModel
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File
import java.net.URI

private const val TAG = "SharedImage"
private const val JPEG_QUALITY = 95
private const val PIXELS_PER_DP = 3f

/**
 * Draws [content] off screen, takes no room in the layout, and hands over the result as a picture
 * (null if it failed). The size doesn't depend on the phone's own display or font size.
 */
@Composable
internal fun RenderToBitmap(onRendered: suspend (Bitmap?) -> Unit, content: @Composable () -> Unit) {
    val layer = rememberGraphicsLayer()
    CompositionLocalProvider(LocalDensity provides Density(PIXELS_PER_DP, fontScale = 1f)) {
        Box(
            modifier = Modifier
                .clearAndSetSemantics { }
                .layout { measurable, _ ->
                    val placeable = measurable.measure(Constraints())
                    layout(0, 0) { placeable.place(0, 0) }
                }
                // Recorded only, never drawn on the screen itself.
                .drawWithContent { layer.record { this@drawWithContent.drawContent() } },
        ) { content() }
    }
    LaunchedEffect(Unit) {
        val bitmap = try {
            // The first frame draws the content; by the second it has been recorded.
            repeat(2) { withFrameNanos { } }
            layer.toImageBitmap().asAndroidBitmap()
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            Log.w(TAG, "Drawing the picture failed: ${e.message}")
            null
        }
        onRendered(bitmap)
    }
}

internal suspend fun loadProductImage(localPath: String?): ImageBitmap? = withContext(Dispatchers.IO) {
    val source = productImageModel(localPath) ?: return@withContext null
    try {
        BitmapFactory.decodeFile(File(URI(source)).path)?.asImageBitmap()
    } catch (e: Exception) {
        Log.w(TAG, "Reading the product picture failed: ${e.message}")
        null
    }
}

/** Saves [picture] where another app may read it, and returns its address. */
internal suspend fun saveForSharing(context: Context, packageId: Long, picture: Bitmap): Uri? = withContext(Dispatchers.IO) {
    try {
        val file = File(context.cacheDir, "shared/package_$packageId.jpg")
        file.parentFile?.mkdirs()
        file.outputStream().use { picture.compress(Bitmap.CompressFormat.JPEG, JPEG_QUALITY, it) }
        FileProvider.getUriForFile(context, "${context.packageName}.files", file)
    } catch (e: Exception) {
        Log.w(TAG, "Saving the picture failed: ${e.message}")
        null
    }
}
