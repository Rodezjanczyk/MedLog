package pl.medlog.ui.common

import android.content.Intent
import android.graphics.BitmapFactory
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.produceState
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import pl.medlog.scan.PhotoStore

@Composable
fun PhotoRow(hashes: List<String>, photoStore: PhotoStore, modifier: Modifier = Modifier) {
    if (hashes.isEmpty()) return
    LazyRow(modifier, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        items(hashes.size) { i -> PhotoThumb(hashes[i], photoStore) }
    }
}

@Composable
private fun PhotoThumb(hash: String, photoStore: PhotoStore) {
    val context = LocalContext.current
    val bitmap by produceState<android.graphics.Bitmap?>(initialValue = null, hash) {
        value = withContext(Dispatchers.IO) {
            val f = photoStore.fileFor(hash)
            if (!f.exists()) return@withContext null
            val opts = BitmapFactory.Options().apply { inSampleSize = 4 }
            runCatching { BitmapFactory.decodeFile(f.absolutePath, opts) }.getOrNull()
        }
    }
    val shape = RoundedCornerShape(8.dp)
    val bmp = bitmap
    if (bmp != null) {
        Image(
            bitmap = bmp.asImageBitmap(),
            contentDescription = "Zdjęcie etykiety",
            contentScale = ContentScale.Crop,
            modifier = Modifier
                .size(96.dp)
                .clip(shape)
                .clickable {
                    val uri = photoStore.uriFor(hash)
                    runCatching { context.startActivity(
                        Intent(Intent.ACTION_VIEW).apply {
                            setDataAndType(uri, "image/jpeg")
                            addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
                        },
                    ) } // no image viewer on the phone: do nothing rather than crash
                },
        )
    } else {
        Row(
            Modifier
                .size(96.dp)
                .clip(shape)
                .background(Color.Gray.copy(alpha = 0.3f)),
        ) {}
    }
}
