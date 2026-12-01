package pro.irenica.glass.ui.media

import android.graphics.Bitmap
import android.net.Uri
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.CloudDownload
import androidx.compose.material.icons.filled.Image
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.RadioButtonUnchecked
import androidx.compose.material.icons.filled.Videocam
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.produceState
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import pro.irenica.glass.shared.media.sync.MediaItemData

@Composable
internal fun MediaThumbnail(
    item: MediaItemData,
    phoneUri: Uri?,
    selectionMode: Boolean,
    selected: Boolean,
    onOpen: () -> Unit,
) {
    val context = LocalContext.current
    val bitmap by produceState<Bitmap?>(initialValue = null, phoneUri) {
        value = phoneUri?.let { PhoneMediaImageLoader.thumbnail(context, it) }
    }
    Box(
        Modifier.fillMaxWidth().aspectRatio(1f)
            .background(MaterialTheme.colorScheme.surfaceContainerHighest)
            .clickable(onClick = onOpen),
        contentAlignment = Alignment.Center,
    ) {
        bitmap?.let {
            Image(it.asImageBitmap(), item.name, Modifier.fillMaxSize(), contentScale = ContentScale.Crop)
        } ?: Icon(
            if (item.isVideo()) Icons.Default.Videocam else Icons.Default.Image,
            null,
            Modifier.size(34.dp),
            MaterialTheme.colorScheme.onSurfaceVariant,
        )
        if (item.isVideo()) {
            Surface(
                Modifier.align(Alignment.BottomEnd).padding(7.dp),
                shape = CircleShape,
                color = Color.Black.copy(alpha = .68f),
            ) { Icon(Icons.Default.PlayArrow, null, Modifier.padding(4.dp).size(18.dp), Color.White) }
        }
        if (selectionMode) {
            Surface(
                Modifier.align(Alignment.TopEnd).padding(7.dp),
                shape = CircleShape,
                color = if (selected) MaterialTheme.colorScheme.primary else Color.Black.copy(alpha = .62f),
            ) {
                Icon(
                    if (selected) Icons.Default.Check else Icons.Default.RadioButtonUnchecked,
                    null,
                    Modifier.padding(5.dp).size(19.dp),
                    Color.White,
                )
            }
        }
        if (phoneUri == null) {
            Surface(
                Modifier.align(Alignment.BottomStart).padding(7.dp),
                shape = CircleShape,
                color = Color.Black.copy(alpha = .58f),
            ) { Icon(Icons.Default.CloudDownload, null, Modifier.padding(5.dp).size(17.dp), Color.White) }
        }
    }
}

internal fun MediaItemData.isVideo(): Boolean = mimeType.startsWith("video/")
