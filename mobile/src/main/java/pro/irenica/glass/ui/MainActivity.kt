package pro.irenica.glass.ui

import android.os.Bundle
import android.content.Intent
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.res.stringResource
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.appcompat.app.AppCompatActivity
import androidx.lifecycle.lifecycleScope
import kotlinx.coroutines.launch
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.ui.Modifier
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.rememberNavController
import pro.irenica.glass.ui.mainscreen.ServiceController
import pro.irenica.glass.shared.navigation.NavigationTarget
import pro.irenica.glass.navigation.SharedLocationResolver
import pro.irenica.glass.R
import pro.irenica.glass.ui.theme.GlassMateTheme

class MainActivity : AppCompatActivity() {
    private lateinit var serviceController: ServiceController
    private var sharedNavigationTarget by mutableStateOf<NavigationTarget?>(null)
    private var sharedNavigationFailed by mutableStateOf(false)
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()

        serviceController = ServiceController(this)
        serviceController.controller.setServiceRunning(true)
        handleNavigationIntent(intent)

        setContent {
            GlassMateTheme {
                val navController = rememberNavController()
                NavHost(
                    navController = navController,
                    // Connection controls are available from the main screen.  Opening the
                    // app should therefore never be blocked by a multi-step first-run wizard.
                    startDestination = AppRoute.MainScreen.route,
                    modifier = Modifier.Companion.fillMaxSize() // NavHost should typically fill the space
                ) {
                    installGlassMateGraph(navController, serviceController)
                }
                sharedNavigationTarget?.let { target ->
                    AlertDialog(
                        onDismissRequest = { sharedNavigationTarget = null },
                        title = { Text(stringResource(R.string.shared_place_title)) },
                        text = { Text(target.label.ifBlank { stringResource(R.string.shared_place_unknown) }) },
                        confirmButton = {
                            Button(onClick = {
                                serviceController.startService()
                                serviceController.navigate(target)
                                sharedNavigationTarget = null
                            }) { Text(stringResource(R.string.action_send_to_glass)) }
                        },
                        dismissButton = {
                            TextButton(onClick = { sharedNavigationTarget = null }) {
                                Text(stringResource(R.string.action_cancel))
                            }
                        },
                    )
                }
                if (sharedNavigationFailed) {
                    AlertDialog(
                        onDismissRequest = { sharedNavigationFailed = false },
                        title = { Text(stringResource(R.string.shared_place_failed_title)) },
                        text = { Text(stringResource(R.string.shared_place_failed_message)) },
                        confirmButton = {
                            Button(onClick = { sharedNavigationFailed = false }) {
                                Text(stringResource(R.string.action_close))
                            }
                        },
                    )
                }
            }
        }
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        handleNavigationIntent(intent)
    }

    private fun handleNavigationIntent(intent: Intent?) {
        val raw = when (intent?.action) {
            Intent.ACTION_VIEW -> intent.dataString
            Intent.ACTION_SEND -> intent.getCharSequenceExtra(Intent.EXTRA_TEXT)?.toString()
                ?: intent.clipData?.takeIf { it.itemCount > 0 }
                    ?.getItemAt(0)?.coerceToText(this)?.toString()
            else -> null
        }
        if (raw == null) {
            if (intent?.action == Intent.ACTION_SEND) sharedNavigationFailed = true
            return
        }
        lifecycleScope.launch {
            val target = SharedLocationResolver.resolve(
                raw,
                intent?.getCharSequenceExtra(Intent.EXTRA_TITLE)?.toString(),
            )
            sharedNavigationTarget = target
            sharedNavigationFailed = target == null
        }
    }

    companion object {
        const val TAG = "MainActivity"
    }
}
