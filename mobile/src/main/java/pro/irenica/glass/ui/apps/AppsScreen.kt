package pro.irenica.glass.ui.apps

import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import android.util.Log
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.navigation.NavHostController
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import pro.irenica.glass.R
import pro.irenica.glass.ui.mainscreen.IServiceController
import pro.irenica.glass.shared.apps.AppData
import androidx.compose.material3.AlertDialog

@OptIn(ExperimentalMaterial3Api::class)
@Composable fun AppsScreen(nav:NavHostController, controller:IServiceController){
 val state by controller.appsState.collectAsStateWithLifecycle()
 var uninstallCandidate by remember { mutableStateOf<AppData?>(null) }
 val apkPicker = rememberLauncherForActivityResult(ActivityResultContracts.GetContent()) { uri ->
  Log.i("GlassMateApps", "APK picker returned a file: ${uri != null}")
  uri?.let(controller::installApp)
 }
 LaunchedEffect(Unit) { controller.refreshApps() }
 Scaffold(topBar={TopAppBar(title={Text(stringResource(R.string.apps_title))},navigationIcon={IconButton(onClick={nav.popBackStack()}){Icon(Icons.AutoMirrored.Filled.ArrowBack,contentDescription=stringResource(R.string.action_back))}})}){pad->
  Column(Modifier.fillMaxSize().padding(pad).padding(16.dp),verticalArrangement=Arrangement.spacedBy(12.dp)){
   Text(state.status)
   Row(horizontalArrangement=Arrangement.spacedBy(8.dp)) {
    Button(enabled=!state.busy,onClick=controller::refreshApps){Text(stringResource(R.string.action_refresh_apps))}
    Button(enabled=!state.busy,onClick={apkPicker.launch("application/vnd.android.package-archive")}){
     Text(stringResource(R.string.action_install_apk))
    }
   }
   LazyColumn(verticalArrangement=Arrangement.spacedBy(8.dp)){
    items(state.apps,key={it.packageName}){app->Card(Modifier.fillMaxWidth()){
     Row(Modifier.fillMaxWidth().padding(12.dp),horizontalArrangement=Arrangement.SpaceBetween){
      Column(Modifier.weight(1f)){Text(app.label);Text("${app.packageName}\n${app.versionName} (${app.versionCode})")}
      Column {
       Button(enabled=app.launchable,onClick={controller.launchApp(app)}){Text(stringResource(R.string.action_launch))}
       TextButton(
        enabled=!app.systemApp && app.packageName!="pro.irenica.glass.host",
        onClick={uninstallCandidate = app}
       ){Text(stringResource(R.string.action_delete))}
      }
     }
    }}
   }
  }
 }
 uninstallCandidate?.let { app ->
  AlertDialog(
   onDismissRequest={uninstallCandidate=null},
   title={Text(stringResource(R.string.apps_delete_question))},
   text={Text(app.label)},
   confirmButton={TextButton(onClick={uninstallCandidate=null;controller.uninstallApp(app)}){Text(stringResource(R.string.action_delete))}},
   dismissButton={TextButton(onClick={uninstallCandidate=null}){Text(stringResource(R.string.action_cancel))}},
  )
 }
}
