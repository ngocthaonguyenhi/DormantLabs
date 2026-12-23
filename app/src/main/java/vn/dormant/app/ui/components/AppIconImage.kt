package vn.dormant.app.ui.components

import vn.dormant.app.ui.theme.FrostifyIcons

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.drawable.BitmapDrawable
import android.graphics.drawable.Drawable
import android.util.LruCache
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp

private object IconBitmapCache {
    private val cache = LruCache<String, ImageBitmap>(180)

    fun getOrRender(packageName: String, drawable: Drawable?): ImageBitmap? {
        cache.get(packageName)?.let { return it }
        if (drawable == null) return null

        val bmp = runCatching {
            if (drawable is BitmapDrawable && drawable.bitmap != null) {
                drawable.bitmap.asImageBitmap()
            } else {
                val width = drawable.intrinsicWidth.coerceIn(64, 168)
                val height = drawable.intrinsicHeight.coerceIn(64, 168)
                val bitmap = Bitmap.createBitmap(width, height, Bitmap.Config.ARGB_8888)
                val canvas = Canvas(bitmap)
                drawable.setBounds(0, 0, canvas.width, canvas.height)
                drawable.draw(canvas)
                bitmap.asImageBitmap()
            }
        }.getOrNull()

        if (bmp != null) {
            cache.put(packageName, bmp)
        }
        return bmp
    }
}

@Composable
fun AppIconImage(
    packageName: String,
    drawable: Drawable?,
    contentDescription: String,
    size: Dp = 46.dp
) {
    val imageBitmap = remember(packageName) {
        IconBitmapCache.getOrRender(packageName, drawable)
    }

    if (imageBitmap != null) {
        Image(
            bitmap = imageBitmap,
            contentDescription = contentDescription,
            modifier = Modifier
                .size(size)
                .clip(RoundedCornerShape(14.dp))
        )
    } else {
        Box(
            modifier = Modifier
                .size(size)
                .clip(RoundedCornerShape(14.dp))
                .background(MaterialTheme.colorScheme.surfaceVariant),
            contentAlignment = Alignment.Center
        ) {
            Icon(
                imageVector = FrostifyIcons.Android,
                contentDescription = contentDescription,
                tint = MaterialTheme.colorScheme.primary
            )
        }
    }
}
