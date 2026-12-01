package pro.irenica.glass.ui

import androidx.navigation.NavGraphBuilder
import androidx.navigation.NavHostController
import androidx.navigation.compose.composable
import pro.irenica.glass.ui.apps.AppsScreen
import pro.irenica.glass.ui.contacts.ContactsScreen
import pro.irenica.glass.ui.mainscreen.ModernMainScreen
import pro.irenica.glass.ui.mainscreen.ServiceController
import pro.irenica.glass.ui.media.MediaSyncScreen
import pro.irenica.glass.ui.guide.UsageGuideScreen

enum class AppRoute(val route: String) {
    MainScreen("home"),
    MediaSync("library"),
    Contacts("people"),
    Apps("glass_apps"),
    UsageGuide("usage_guide"),
}

fun NavGraphBuilder.installGlassMateGraph(
    navigator: NavHostController,
    services: ServiceController,
) {
    composable(AppRoute.MainScreen.route) {
        ModernMainScreen(navigator, services.controller, services)
    }
    composable(AppRoute.MediaSync.route) { MediaSyncScreen(navigator, services) }
    composable(AppRoute.Contacts.route) { ContactsScreen(navigator, services) }
    composable(AppRoute.Apps.route) { AppsScreen(navigator, services) }
    composable(AppRoute.UsageGuide.route) { UsageGuideScreen(navigator) }
}
