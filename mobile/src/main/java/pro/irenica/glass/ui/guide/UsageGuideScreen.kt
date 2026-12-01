package pro.irenica.glass.ui.guide

import androidx.annotation.StringRes
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.Map
import androidx.compose.material.icons.filled.MusicNote
import androidx.compose.material.icons.filled.Navigation
import androidx.compose.material.icons.filled.PlayCircle
import androidx.compose.material.icons.filled.Sync
import androidx.compose.material.icons.filled.TipsAndUpdates
import androidx.compose.material3.Card
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.ListItem
import androidx.compose.material3.ListItemDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.navigation.NavHostController
import pro.irenica.glass.R

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun UsageGuideScreen(navController: NavHostController) {
    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text(stringResource(R.string.usage_guide_title)) },
                navigationIcon = {
                    IconButton(onClick = navController::navigateUp) {
                        Icon(Icons.AutoMirrored.Filled.ArrowBack, stringResource(R.string.action_back))
                    }
                },
            )
        },
    ) { padding ->
        Column(
            Modifier.fillMaxSize().padding(padding).verticalScroll(rememberScrollState()).padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Text(stringResource(R.string.usage_guide_intro), color = MaterialTheme.colorScheme.onSurfaceVariant)
            GuideSection(
                Icons.Default.Navigation,
                R.string.guide_navigation_section,
                listOf(
                    GuideItem(Icons.Default.Navigation, R.string.guide_navigation_title, R.string.guide_navigation_body),
                    GuideItem(Icons.Default.Map, R.string.guide_yandex_title, R.string.guide_yandex_body),
                    GuideItem(Icons.Default.Map, R.string.guide_google_maps_title, R.string.guide_google_maps_body),
                    GuideItem(Icons.Default.TipsAndUpdates, R.string.guide_navigation_tips_title, R.string.guide_navigation_tips_body),
                ),
            )
            GuideSection(
                Icons.Default.MusicNote,
                R.string.guide_music_section,
                listOf(
                    GuideItem(Icons.Default.Sync, R.string.guide_music_connect_title, R.string.guide_music_connect_body),
                    GuideItem(Icons.Default.PlayCircle, R.string.guide_music_play_title, R.string.guide_music_play_body),
                    GuideItem(Icons.Default.TipsAndUpdates, R.string.guide_music_why_title, R.string.guide_music_why_body),
                ),
            )
        }
    }
}

private data class GuideItem(
    val icon: ImageVector,
    @StringRes val title: Int,
    @StringRes val body: Int,
)

@Composable
private fun GuideSection(icon: ImageVector, @StringRes title: Int, items: List<GuideItem>) {
    Card(Modifier.fillMaxWidth(), shape = RoundedCornerShape(20.dp)) {
        Column {
            ListItem(
                headlineContent = {
                    Text(stringResource(title), style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Bold)
                },
                leadingContent = { Icon(icon, null, tint = MaterialTheme.colorScheme.primary) },
                colors = ListItemDefaults.colors(containerColor = Color.Transparent),
            )
            HorizontalDivider(Modifier.padding(horizontal = 16.dp), color = MaterialTheme.colorScheme.outlineVariant)
            items.forEachIndexed { index, item ->
                ListItem(
                    headlineContent = { Text(stringResource(item.title), fontWeight = FontWeight.SemiBold) },
                    supportingContent = { Text(stringResource(item.body), Modifier.padding(top = 6.dp)) },
                    leadingContent = { Icon(item.icon, null, tint = MaterialTheme.colorScheme.primary) },
                    colors = ListItemDefaults.colors(containerColor = Color.Transparent),
                )
                if (index < items.lastIndex) HorizontalDivider(
                    Modifier.padding(start = 72.dp, end = 16.dp),
                    color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = .65f),
                )
            }
        }
    }
}
