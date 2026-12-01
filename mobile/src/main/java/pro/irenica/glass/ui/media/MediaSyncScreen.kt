package pro.irenica.glass.ui.media

import android.net.Uri
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.GridItemSpan
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.navigation.NavHostController
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import pro.irenica.glass.R
import pro.irenica.glass.media.MediaDeleteTarget
import pro.irenica.glass.ui.mainscreen.IServiceController
import java.text.DateFormat
import java.util.Calendar
import java.util.Date

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun MediaSyncScreen(
    navController: NavHostController,
    controller: IServiceController,
    galleryViewModel: MediaGalleryViewModel = viewModel(),
) {
    val state by controller.mediaSyncState.collectAsStateWithLifecycle()
    val uiState by galleryViewModel.state.collectAsStateWithLifecycle()
    LaunchedEffect(Unit) { controller.refreshMedia() }
    LaunchedEffect(state.phoneUris) {
        galleryViewModel.openPendingWhenAvailable(state.phoneUris.keys)
    }

    Scaffold(topBar = {
        TopAppBar(
            title = {
                Text(if (uiState.selectionMode) stringResource(R.string.media_selected_count, uiState.selectedIds.size)
                    else stringResource(R.string.media_title))
            },
            navigationIcon = {
                IconButton(onClick = {
                    if (uiState.selectionMode) galleryViewModel.leaveSelectionMode() else navController.popBackStack()
                }) {
                    Icon(
                        if (uiState.selectionMode) Icons.Default.Close else Icons.AutoMirrored.Filled.ArrowBack,
                        if (uiState.selectionMode) stringResource(R.string.action_cancel) else stringResource(R.string.action_back),
                    )
                }
            },
            actions = {
                if (uiState.selectionMode) {
                    IconButton(
                        onClick = {
                            galleryViewModel.requestDelete(uiState.selectedIds)
                        },
                        enabled = uiState.selectedIds.isNotEmpty() && !state.busy,
                    ) {
                        Icon(Icons.Default.DeleteOutline, stringResource(R.string.action_delete))
                    }
                } else {
                    IconButton(onClick = galleryViewModel::enterSelectionMode, enabled = state.items.isNotEmpty()) {
                        Icon(Icons.Default.SelectAll, stringResource(R.string.media_select_items))
                    }
                }
            },
        )
    }) { padding ->
        if (state.items.isEmpty() && !state.busy) {
            EmptyGallery(Modifier.fillMaxSize().padding(padding), state.status)
        } else {
            val todayLabel = stringResource(R.string.media_date_today)
            val yesterdayLabel = stringResource(R.string.media_date_yesterday)
            val groups = state.items.sortedByDescending { it.modifiedAt }.groupBy { dayStart(it.modifiedAt) }
            LazyVerticalGrid(
                columns = GridCells.Adaptive(108.dp),
                modifier = Modifier.fillMaxSize().padding(padding),
                horizontalArrangement = Arrangement.spacedBy(3.dp),
                verticalArrangement = Arrangement.spacedBy(3.dp),
            ) {
                item(span = { GridItemSpan(maxLineSpan) }) { GalleryStatus(state.status, state.busy) }
                groups.forEach { (day, media) ->
                    item(key = "day-$day", span = { GridItemSpan(maxLineSpan) }) {
                        Text(
                            formatSectionDate(day, todayLabel, yesterdayLabel),
                            Modifier.padding(start = 14.dp, top = 14.dp, bottom = 7.dp),
                            style = MaterialTheme.typography.titleMedium,
                            fontWeight = FontWeight.SemiBold,
                        )
                    }
                    items(media, key = { it.id }) { item ->
                        MediaThumbnail(
                            item = item,
                            phoneUri = state.phoneUris[item.id]?.let(Uri::parse),
                            selectionMode = uiState.selectionMode,
                            selected = item.id in uiState.selectedIds,
                            onOpen = {
                                if (uiState.selectionMode) {
                                    galleryViewModel.toggleSelection(item.id)
                                } else {
                                    val available = item.id in state.phoneUris
                                    galleryViewModel.requestOpen(item.id, available)
                                    if (!available) controller.importMedia(item)
                                }
                            },
                        )
                    }
                }
            }
        }
    }

    state.items.firstOrNull { it.id == uiState.selectedItemId }?.let { item ->
        MediaViewer(
            items = state.items.sortedByDescending { it.modifiedAt },
            initialItem = item,
            phoneUris = state.phoneUris,
            busy = state.busy,
            onClose = galleryViewModel::closeViewer,
            onDelete = { galleryViewModel.requestDelete(listOf(it.id)) },
        )
    }

    state.items.filter { it.id in uiState.deleteCandidateIds }.takeIf { it.isNotEmpty() }?.let { items ->
        val single = items.singleOrNull()
        AlertDialog(
            onDismissRequest = galleryViewModel::closeDeleteDialog,
            title = {
                Text(if (single != null) stringResource(R.string.media_delete_title, single.name)
                    else stringResource(R.string.media_delete_selected_title, items.size))
            },
            confirmButton = {
                Column(Modifier.fillMaxWidth()) {
                    TextButton(onClick = {
                        galleryViewModel.deletionStarted()
                        controller.deleteMedia(items, MediaDeleteTarget.Glass)
                    }, enabled = !state.busy) { Text(stringResource(R.string.media_delete_glass)) }
                    TextButton(onClick = {
                        galleryViewModel.deletionStarted()
                        controller.deleteMedia(items.filter { it.id in state.phoneUris }, MediaDeleteTarget.Phone)
                    }, enabled = !state.busy && items.any { it.id in state.phoneUris }) {
                        Text(stringResource(R.string.media_delete_phone))
                    }
                    TextButton(onClick = {
                        galleryViewModel.deletionStarted()
                        controller.deleteMedia(items, MediaDeleteTarget.Everywhere)
                    }, enabled = !state.busy) { Text(stringResource(R.string.media_delete_everywhere)) }
                    TextButton(onClick = galleryViewModel::closeDeleteDialog) {
                        Text(stringResource(R.string.action_cancel))
                    }
                }
            },
        )
    }
}

@Composable
private fun GalleryStatus(status: String, busy: Boolean) = Column(Modifier.fillMaxWidth()) {
    if (busy) LinearProgressIndicator(Modifier.fillMaxWidth())
    Row(
        Modifier.fillMaxWidth().padding(horizontal = 14.dp, vertical = 9.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(9.dp),
    ) {
        if (busy) CircularProgressIndicator(Modifier.size(16.dp), strokeWidth = 2.dp)
        Text(
            status,
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
    }
}

@Composable
private fun EmptyGallery(modifier: Modifier, status: String) = Column(
    modifier.padding(32.dp),
    horizontalAlignment = Alignment.CenterHorizontally,
    verticalArrangement = Arrangement.Center,
) {
    Icon(Icons.Default.Image, null, Modifier.size(64.dp), MaterialTheme.colorScheme.onSurfaceVariant)
    Text(status, Modifier.padding(top = 16.dp), color = MaterialTheme.colorScheme.onSurfaceVariant)
}

private fun dayStart(timestamp: Long): Long = Calendar.getInstance().run {
    timeInMillis = timestamp
    set(Calendar.HOUR_OF_DAY, 0)
    set(Calendar.MINUTE, 0)
    set(Calendar.SECOND, 0)
    set(Calendar.MILLISECOND, 0)
    timeInMillis
}

private fun formatSectionDate(day: Long, todayLabel: String, yesterdayLabel: String): String {
    val today = dayStart(System.currentTimeMillis())
    return when (day) {
        today -> todayLabel
        today - 24L * 60L * 60L * 1000L -> yesterdayLabel
        else -> DateFormat.getDateInstance(DateFormat.MEDIUM).format(Date(day))
    }
}
