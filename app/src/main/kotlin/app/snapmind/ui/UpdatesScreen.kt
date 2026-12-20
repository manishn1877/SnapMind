package app.snapmind.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.ListItem
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.navigation.NavHostController
import app.snapmind.update.UpdateException
import app.snapmind.update.UpdateInfo
import app.snapmind.update.UpdateResult
import app.snapmind.update.UpdateMonitor
import app.snapmind.update.UpdateWorker
import app.snapmind.update.Updater
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch
import java.io.File

private sealed interface Phase {
    data object Idle : Phase
    data object Checking : Phase
    data class UpToDate(val current: String) : Phase
    data class Available(val info: UpdateInfo) : Phase
    data class Downloading(val info: UpdateInfo, val done: Long, val total: Long) : Phase
    data class Ready(val info: UpdateInfo, val file: File) : Phase
    data class Failed(val message: String, val info: UpdateInfo? = null) : Phase
}

@Composable
fun UpdatesScreen(nav: NavHostController) {
    val context = LocalContext.current
    val app = appContext()
    val prefs by live(app.settings.current) { app.settings.prefs }
    var phase by remember { mutableStateOf<Phase>(Phase.Idle) }
    var job by remember { mutableStateOf<Job?>(null) }
    var needPermission by remember { mutableStateOf(false) }
    var notificationsAllowed by remember { mutableStateOf(UpdateMonitor.notificationsAllowed(context)) }
    val installed = Updater.installedVersion(context)

    // Coming back from the "install unknown apps" settings page, offer the install again.
    val owner = LocalLifecycleOwner.current
    DisposableEffect(owner) {
        val obs = LifecycleEventObserver { _, e ->
            if (e == Lifecycle.Event.ON_RESUME) {
                notificationsAllowed = UpdateMonitor.notificationsAllowed(context)
                if (needPermission && Updater.canInstall(context)) needPermission = false
            }
        }
        owner.lifecycle.addObserver(obs); onDispose { owner.lifecycle.removeObserver(obs) }
    }

    fun check() {
        job?.cancel()
        phase = Phase.Checking
        job = app.scope.launch {
            val r = UpdateMonitor.check(context, prefs.includePrerelease)
            phase = when (r) {
                is UpdateResult.Available -> Phase.Available(r.info)
                is UpdateResult.UpToDate -> Phase.UpToDate(r.current)
                is UpdateResult.Failed -> Phase.Failed(r.message)
            }
        }
    }

    val permission = androidx.activity.compose.rememberLauncherForActivityResult(
        androidx.activity.result.contract.ActivityResultContracts.RequestPermission()
    ) { granted ->
        notificationsAllowed = UpdateMonitor.notificationsAllowed(context)
        if (granted) app.scope.launch { UpdateMonitor.checkAutomatically(context, onlyIfDue = false) }
    }
    LaunchedEffect(Unit) {
        if (UpdateMonitor.availableVersion(context, prefs) != null) check()
    }

    fun download(info: UpdateInfo) {
        job?.cancel()
        phase = Phase.Downloading(info, 0, info.apkSize)
        job = app.scope.launch {
            phase = try {
                val file = Updater.download(context, info) { d, t -> phase = Phase.Downloading(info, d, t) }
                Phase.Ready(info, file)
            } catch (e: CancellationException) {
                Phase.Available(info)
            } catch (e: java.io.IOException) {
                Phase.Failed(e.message ?: "Download failed. Your connection may have dropped; try again to resume.", info)
            }
        }
    }

    ListPage("App updates", back = { nav.popBackStack() }) {
        item {
            Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                Text("Installed version $installed", style = MaterialTheme.typography.titleMedium)
                Text(
                    "Updates come from this app's GitHub Releases page. Checking sends a plain request to GitHub and nothing about your screenshots or notes. " +
                        "A download is verified against the published SHA-256 checksum, then Android's own installer asks you to confirm.",
                    style = MaterialTheme.typography.bodySmall,
                )
                when (val p = phase) {
                    Phase.Idle -> { Button(onClick = ::check) { Text("Check for updates") }; if (prefs.lastUpdateCheck > 0) Text("Last checked ${formatDate(prefs.lastUpdateCheck)}", style = MaterialTheme.typography.bodySmall) }
                    Phase.Checking -> { LinearProgressIndicator(Modifier.fillMaxWidth()); Text("Checking GitHub…") }
                    is Phase.UpToDate -> { Text("You have the latest version (${p.current})."); OutlinedButton(onClick = ::check) { Text("Check again") } }
                    is Phase.Available -> {
                        Text("Version ${p.info.version} is available" + if (p.info.prerelease) " (pre-release)" else "", style = MaterialTheme.typography.titleMedium)
                        Text("${p.info.apkName} · ${"%.1f".format(p.info.apkSize / 1_048_576.0)} MB", style = MaterialTheme.typography.bodySmall)
                        if (p.info.checksumsUrl == null) Text("This release has no published checksum, so SnapMind will not download it.", color = MaterialTheme.colorScheme.error)
                        Button(enabled = p.info.checksumsUrl != null, onClick = { download(p.info) }) { Text("Download and verify") }
                        OutlinedButton(onClick = { startSafely(context, android.content.Intent(android.content.Intent.ACTION_VIEW, android.net.Uri.parse(p.info.pageUrl))) }) { Text("View release on GitHub") }
                    }
                    is Phase.Downloading -> {
                        Text("Downloading ${p.info.version}…")
                        if (p.total > 0) LinearProgressIndicator(progress = { (p.done.toFloat() / p.total).coerceIn(0f, 1f) }, modifier = Modifier.fillMaxWidth()) else LinearProgressIndicator(Modifier.fillMaxWidth())
                        OutlinedButton(onClick = { job?.cancel() }) { Text("Cancel") }
                    }
                    is Phase.Ready -> {
                        Text("Version ${p.info.version} downloaded and verified.", style = MaterialTheme.typography.titleMedium)
                        if (needPermission || !Updater.canInstall(context)) {
                            Text("Android needs your permission for SnapMind to open the installer. Turn it on, then come back.")
                            Button(onClick = { needPermission = true; Updater.openInstallPermissionSettings(context) }) { Text("Open the setting") }
                        } else Button(onClick = {
                            try { Updater.install(context, p.file) } catch (e: UpdateException) { phase = Phase.Failed(e.message ?: "Could not start the installer", p.info) }
                        }) { Text("Install") }
                        Text("Android will ask you to confirm. Your notes, watchlists and settings are kept.", style = MaterialTheme.typography.bodySmall)
                    }
                    is Phase.Failed -> {
                        Text(p.message, color = MaterialTheme.colorScheme.error)
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            Button(onClick = { p.info?.let(::download) ?: check() }) { Text("Try again") }
                        }
                    }
                }
            }
        }
        (phase as? Phase.Available)?.info?.notes?.takeIf { it.isNotBlank() }?.let { notes ->
            item { SectionTitle("What's new") }
            item { Text(notes, Modifier.padding(horizontal = 16.dp)) }
        }
        item { SectionTitle("Options") }
        item {
            ListItem(
                headlineContent = { Text("Check automatically once a day") },
                supportingContent = { Text("Off by default. Checks GitHub and shows an in-app notice and an Android notification when an update is found. Downloads and installs need your approval.") },
                trailingContent = { Switch(prefs.autoUpdateCheck, { on ->
                    app.settings.update { it.copy(autoUpdateCheck = on) }
                    UpdateWorker.apply(context, on)
                    if (on) {
                        if (android.os.Build.VERSION.SDK_INT >= 33 &&
                            context.checkSelfPermission(android.Manifest.permission.POST_NOTIFICATIONS) != android.content.pm.PackageManager.PERMISSION_GRANTED
                        ) permission.launch(android.Manifest.permission.POST_NOTIFICATIONS)
                        else app.scope.launch { UpdateMonitor.checkAutomatically(context, onlyIfDue = false) }
                    }
                }) },
            )
        }
        if (prefs.autoUpdateCheck && !notificationsAllowed) {
            item {
                OutlinedButton(
                    modifier = Modifier.padding(horizontal = 16.dp),
                    onClick = {
                        startSafely(context, android.content.Intent(android.provider.Settings.ACTION_APP_NOTIFICATION_SETTINGS)
                            .putExtra(android.provider.Settings.EXTRA_APP_PACKAGE, context.packageName))
                    },
                ) { Text("Enable update notifications in Android settings") }
            }
        }
        item {
            ListItem(
                headlineContent = { Text("Include pre-releases") },
                supportingContent = { Text("Test builds may be less stable.") },
                trailingContent = { Switch(prefs.includePrerelease, { on -> app.settings.update { it.copy(includePrerelease = on, availableVersion = "", lastUpdateCheck = 0) } }) },
            )
        }
        item { ListItem(headlineContent = { Text("Delete downloaded updates") }, supportingContent = { Text("Frees the space used by update files.") }, modifier = Modifier.padding(0.dp).let { it }, trailingContent = {
            OutlinedButton(onClick = { Updater.clearDownloads(context); toast(context, "Deleted") }) { Text("Delete") }
        }) }
    }
}
