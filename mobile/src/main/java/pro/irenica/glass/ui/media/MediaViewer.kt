package pro.irenica.glass.ui.media

import android.content.ClipData
import android.content.Intent
import android.graphics.Bitmap
import android.net.Uri
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.rememberTransformableState
import androidx.compose.foundation.gestures.transformable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.DeleteOutline
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Share
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import pro.irenica.glass.R
import pro.irenica.glass.shared.media.sync.MediaItemData

@Composable
internal fun MediaViewer(
    items: List<MediaItemData>,
    initialItem: MediaItemData,
    phoneUris: Map<String, String>,
    busy: Boolean,
    onClose: () -> Unit,
    onDelete: (MediaItemData) -> Unit,
) {
    val initialPage = remember(items, initialItem.id) {
        items.indexOfFirst { it.id == initialItem.id }.coerceAtLeast(0)
    }
    val pagerState = rememberPagerState(initialPage = initialPage) { items.size }
    val context = LocalContext.current
    val shareTitle = stringResource(R.string.media_share_title)
    var currentZoom by remember { mutableFloatStateOf(1f) }
    val currentItem = items.getOrNull(pagerState.currentPage) ?: initialItem
    Dialog(onDismissRequest = onClose, properties = DialogProperties(usePlatformDefaultWidth = false)) {
        Surface(Modifier.fillMaxSize(), color = Color.Black) {
            Box(Modifier.fillMaxSize()) {
                HorizontalPager(
                    state = pagerState,
                    modifier = Modifier.fillMaxSize(),
                    userScrollEnabled = currentZoom <= 1f,
                    beyondViewportPageCount = 1,
                ) { page ->
                    val item = items[page]
                    ZoomableMediaPage(
                        item = item,
                        phoneUri = phoneUris[item.id]?.let(Uri::parse),
                        active = page == pagerState.currentPage,
                        onZoomChanged = { currentZoom = it },
                    )
                }
                ViewerToolbar(
                    item = currentItem,
                    phoneUri = phoneUris[currentItem.id]?.let(Uri::parse),
                    busy = busy,
                    onClose = onClose,
                    onDelete = onDelete,
                    onShare = { item, uri ->
                        context.startActivity(
                            Intent.createChooser(
                                mediaShareIntent(item, uri),
                                shareTitle,
                            ),
                        )
                    },
                )
                if (currentItem.isVideo()) {
                    Surface(
                        shape = CircleShape,
                        color = Color.Black.copy(alpha = .68f),
                        modifier = Modifier.align(Alignment.Center),
                    ) { Icon(Icons.Default.PlayArrow, null, Modifier.padding(15.dp).size(40.dp), Color.White) }
                }
            }
        }
    }
}

@Composable
private fun BoxScope.ViewerToolbar(
    item: MediaItemData,
    phoneUri: Uri?,
    busy: Boolean,
    onClose: () -> Unit,
    onDelete: (MediaItemData) -> Unit,
    onShare: (MediaItemData, Uri) -> Unit,
) = Row(
    Modifier.fillMaxWidth().align(Alignment.TopCenter)
        .background(Color.Black.copy(alpha = .58f)).padding(horizontal = 6.dp, vertical = 8.dp),
    verticalAlignment = Alignment.CenterVertically,
) {
    IconButton(onClick = onClose) {
        Icon(Icons.AutoMirrored.Filled.ArrowBack, stringResource(R.string.action_back), tint = Color.White)
    }
    Text(item.name, Modifier.weight(1f), color = Color.White, maxLines = 1, overflow = TextOverflow.Ellipsis)
    IconButton(onClick = { phoneUri?.let { onShare(item, it) } }, enabled = phoneUri != null && !busy) {
        Icon(Icons.Default.Share, stringResource(R.string.action_share), tint = Color.White)
    }
    IconButton(onClick = { onDelete(item) }, enabled = !busy) {
        Icon(Icons.Default.DeleteOutline, stringResource(R.string.action_delete), tint = Color.White)
    }
}

internal fun mediaShareIntent(item: MediaItemData, uri: Uri): Intent = Intent(Intent.ACTION_SEND).apply {
    type = item.mimeType
    putExtra(Intent.EXTRA_STREAM, uri)
    clipData = ClipData.newRawUri(item.name, uri)
    addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
}

@Composable
private fun ZoomableMediaPage(
    item: MediaItemData,
    phoneUri: Uri?,
    active: Boolean,
    onZoomChanged: (Float) -> Unit,
) {
    val context = LocalContext.current
    val bitmap by produceState<Bitmap?>(initialValue = null, phoneUri, active) {
        value = phoneUri?.let {
            if (active) PhoneMediaImageLoader.fullImage(context, it)
            else PhoneMediaImageLoader.thumbnail(context, it)
        }
    }
    var zoom by remember(item.id) { mutableFloatStateOf(1f) }
    var pan by remember(item.id) { mutableStateOf(Offset.Zero) }
    var viewport by remember(item.id) { mutableStateOf(IntSize.Zero) }
    LaunchedEffect(active) {
        if (!active) { zoom = 1f; pan = Offset.Zero }
        if (active) onZoomChanged(zoom)
    }
    val transformState = rememberTransformableState { _, zoomChange, panChange, _ ->
        val nextZoom = (zoom * zoomChange).coerceIn(1f, 5f)
        pan = constrainedPan(if (nextZoom == 1f) Offset.Zero else pan + panChange, viewport, nextZoom)
        zoom = nextZoom
        if (active) onZoomChanged(nextZoom)
    }
    Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
        bitmap?.let {
            Image(
                it.asImageBitmap(), item.name,
                Modifier.fillMaxSize().onSizeChanged { viewport = it }
                    .transformable(transformState, canPan = { zoom > 1f })
                    .graphicsLayer {
                        scaleX = zoom; scaleY = zoom
                        translationX = pan.x; translationY = pan.y
                    },
                contentScale = ContentScale.Fit,
            )
        } ?: CircularProgressIndicator(color = Color.White)
    }
}

internal fun constrainedPan(pan: Offset, viewport: IntSize, zoom: Float): Offset {
    if (zoom <= 1f) return Offset.Zero
    val maxX = viewport.width * (zoom - 1f) / 2f
    val maxY = viewport.height * (zoom - 1f) / 2f
    return Offset(pan.x.coerceIn(-maxX, maxX), pan.y.coerceIn(-maxY, maxY))
}
