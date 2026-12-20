package dev.sonica.app.core.artwork

import android.content.Context
import android.graphics.Bitmap
import androidx.compose.ui.graphics.Color
import androidx.palette.graphics.Palette
import coil3.ImageLoader
import coil3.request.ImageRequest
import coil3.request.SuccessResult
import coil3.request.allowHardware
import coil3.toBitmap
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

data class DynamicArtworkColors(
    val dominant: Color = Color(0xFF1F1B2E),
    val secondary: Color = Color(0xFF162230),
    val accent: Color = Color(0xFFE5A00D),
    val darkSurface: Color = Color(0xFF0B0C10)
)

object PaletteExtractor {
    suspend fun extractFromUrl(
        context: Context,
        imageLoader: ImageLoader,
        url: String?
    ): DynamicArtworkColors = withContext(Dispatchers.IO) {
        if (url.isNullOrBlank()) return@withContext DynamicArtworkColors()

        val request = ImageRequest.Builder(context)
            .data(url)
            .size(160)
            .allowHardware(false)
            .build()

        val result = runCatching { imageLoader.execute(request) }.getOrNull()
        val bitmap: Bitmap = when (result) {
            is SuccessResult -> result.image.toBitmap()
            else -> return@withContext DynamicArtworkColors()
        }

        val palette = Palette.from(bitmap).generate()
        val dominantInt = palette.getDarkVibrantColor(
            palette.getDarkMutedColor(
                palette.getDominantColor(0xFF1F1B2E.toInt())
            )
        )
        val secondaryInt = palette.getMutedColor(
            palette.getDarkMutedColor(0xFF162230.toInt())
        )
        val accentInt = palette.getLightVibrantColor(
            palette.getVibrantColor(0xFFE5A00D.toInt())
        )
        val darkInt = palette.getDarkMutedColor(0xFF0B0C10.toInt())

        DynamicArtworkColors(
            dominant = Color(dominantInt),
            secondary = Color(secondaryInt),
            accent = Color(accentInt),
            darkSurface = Color(darkInt)
        )
    }
}
