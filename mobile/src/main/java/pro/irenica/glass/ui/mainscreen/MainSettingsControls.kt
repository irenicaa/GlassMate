package pro.irenica.glass.ui.mainscreen

import androidx.appcompat.app.AppCompatDelegate
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Apps
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Search
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.core.graphics.drawable.toBitmap
import androidx.core.os.LocaleListCompat
import pro.irenica.glass.R
import pro.irenica.glass.media.MediaSyncMode

private data class NotificationApp(val packageName: String, val label: String, val icon: ImageBitmap?)

@Composable
internal fun NotificationAppsDialog(
    selected: Set<String>,
    onChange: (String, Boolean) -> Unit,
    onDismiss: () -> Unit,
) {
    val context = LocalContext.current
    var query by rememberSaveable { mutableStateOf("") }
    val apps = remember(context) {
        val manager = context.packageManager
        manager.getInstalledApplications(0).asSequence()
            .filter { it.packageName != context.packageName && manager.getLaunchIntentForPackage(it.packageName) != null }
            .map {
                NotificationApp(
                    it.packageName,
                    manager.getApplicationLabel(it).toString(),
                    runCatching { manager.getApplicationIcon(it).toBitmap(96, 96).asImageBitmap() }.getOrNull(),
                )
            }
            .sortedBy { it.label.lowercase() }
            .toList()
    }
    val filtered = remember(apps, query) {
        query.trim().takeIf(String::isNotEmpty)?.let { needle ->
            apps.filter { it.label.contains(needle, true) || it.packageName.contains(needle, true) }
        } ?: apps
    }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(stringResource(R.string.notification_apps_title)) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                OutlinedTextField(
                    value = query,
                    onValueChange = { query = it },
                    modifier = Modifier.fillMaxWidth(),
                    singleLine = true,
                    placeholder = { Text(stringResource(R.string.search_apps)) },
                    leadingIcon = { Icon(Icons.Default.Search, null) },
                    trailingIcon = query.takeIf(String::isNotEmpty)?.let {
                        { IconButton(onClick = { query = "" }) { Icon(Icons.Default.Close, stringResource(R.string.action_clear)) } }
                    },
                )
                LazyColumn(Modifier.heightIn(max = 420.dp)) {
                    items(filtered, key = NotificationApp::packageName) { app ->
                        NotificationAppRow(app, app.packageName in selected) {
                            onChange(app.packageName, app.packageName !in selected)
                        }
                    }
                }
            }
        },
        confirmButton = { TextButton(onClick = onDismiss) { Text(stringResource(R.string.action_close)) } },
    )
}

@Composable
private fun NotificationAppRow(app: NotificationApp, selected: Boolean, onClick: () -> Unit) {
    Row(
        Modifier.fillMaxWidth().heightIn(min = 54.dp).clickable(onClick = onClick)
            .padding(horizontal = 2.dp, vertical = 4.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        app.icon?.let { Image(it, null, Modifier.size(36.dp)) } ?: Box(
            Modifier.size(36.dp).background(MaterialTheme.colorScheme.surfaceContainerHighest, RoundedCornerShape(10.dp)),
            contentAlignment = Alignment.Center,
        ) { Icon(Icons.Default.Apps, null, Modifier.size(22.dp)) }
        Spacer(Modifier.width(10.dp))
        Column(Modifier.weight(1f)) {
            Text(app.label, maxLines = 1, overflow = TextOverflow.Ellipsis)
            Text(
                app.packageName,
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }
        Checkbox(checked = selected, onCheckedChange = null)
    }
    HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = .55f))
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun MediaSyncModeSelector(current: MediaSyncMode, onSelected: (MediaSyncMode) -> Unit) {
    var expanded by remember { mutableStateOf(false) }
    val labels = mapOf(
        MediaSyncMode.Manual to stringResource(R.string.sync_mode_manual),
        MediaSyncMode.Always to stringResource(R.string.sync_mode_always),
        MediaSyncMode.Wifi to stringResource(R.string.sync_mode_wifi),
        MediaSyncMode.WifiCharging to stringResource(R.string.sync_mode_wifi_charging),
    )
    SelectorField(labels.getValue(current), stringResource(R.string.media_sync_setting), expanded, { expanded = it }) {
        MediaSyncMode.entries.forEach { mode ->
            DropdownMenuItem(
                text = { Text(labels.getValue(mode)) },
                onClick = { expanded = false; onSelected(mode) },
                leadingIcon = if (mode == current) ({ Icon(Icons.Default.Check, null) }) else null,
            )
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun ScreenTimeoutSelector(currentSeconds: Int, onSelected: (Int) -> Unit) {
    var expanded by remember { mutableStateOf(false) }
    val options = listOf(15, 30, 60, 120, 300)
    val labels = options.associateWith {
        when (it) {
            60 -> stringResource(R.string.screen_timeout_one_minute)
            120 -> stringResource(R.string.screen_timeout_two_minutes)
            300 -> stringResource(R.string.screen_timeout_five_minutes)
            else -> stringResource(R.string.screen_timeout_seconds, it)
        }
    }
    SelectorField(
        labels[currentSeconds] ?: stringResource(R.string.screen_timeout_seconds, currentSeconds),
        stringResource(R.string.glass_screen_timeout), expanded, { expanded = it },
    ) {
        options.forEach { seconds ->
            DropdownMenuItem(
                text = { Text(labels.getValue(seconds)) },
                onClick = { expanded = false; onSelected(seconds) },
                leadingIcon = if (seconds == currentSeconds) ({ Icon(Icons.Default.Check, null) }) else null,
            )
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun LanguageSelector() {
    var expanded by remember { mutableStateOf(false) }
    val deviceLanguage = LocalConfiguration.current.locales[0].language
    val currentTag = AppCompatDelegate.getApplicationLocales().toLanguageTags().ifBlank { deviceLanguage }
    val current = if (currentTag.startsWith("ru")) stringResource(R.string.language_russian)
        else stringResource(R.string.language_english)
    SelectorField(current, stringResource(R.string.app_language), expanded, { expanded = it }) {
        LanguageOption("ru", R.string.language_russian, currentTag, onDismiss = { expanded = false })
        LanguageOption("en", R.string.language_english, currentTag, onDismiss = { expanded = false })
    }
}

@Composable
private fun LanguageOption(tag: String, label: Int, currentTag: String, onDismiss: () -> Unit) {
    DropdownMenuItem(
        text = { Text(stringResource(label)) },
        onClick = { onDismiss(); AppCompatDelegate.setApplicationLocales(LocaleListCompat.forLanguageTags(tag)) },
        leadingIcon = if (currentTag.startsWith(tag)) ({ Icon(Icons.Default.Check, null) }) else null,
    )
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun SelectorField(
    value: String,
    label: String,
    expanded: Boolean,
    onExpandedChange: (Boolean) -> Unit,
    content: @Composable ColumnScope.() -> Unit,
) = ExposedDropdownMenuBox(expanded = expanded, onExpandedChange = onExpandedChange) {
    OutlinedTextField(
        value = value,
        onValueChange = {},
        readOnly = true,
        label = { Text(label) },
        trailingIcon = { ExposedDropdownMenuDefaults.TrailingIcon(expanded) },
        modifier = Modifier.menuAnchor(ExposedDropdownMenuAnchorType.PrimaryNotEditable).fillMaxWidth(),
    )
    ExposedDropdownMenu(expanded = expanded, onDismissRequest = { onExpandedChange(false) }, content = content)
}
