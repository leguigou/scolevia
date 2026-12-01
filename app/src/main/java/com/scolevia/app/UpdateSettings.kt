package com.scolevia.app

import android.Manifest
import android.app.Application
import android.app.NotificationManager
import android.content.Intent
import android.os.Build
import android.provider.Settings
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.viewModelScope
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import java.io.File

internal data class UpdateState(
    val installed: String,
    val checking: Boolean = false,
    val checked: Boolean = false,
    val result: UpdateCheck? = null,
    val downloading: Boolean = false,
    val progress: Float? = null,
    val file: File? = null,
    val message: String? = null,
)

internal class UpdateViewModel(application: Application) : AndroidViewModel(application) {
    private val updates = AppUpdates(application)
    private val mutableState = MutableStateFlow(UpdateState(updates.installedName))
    val state = mutableState.asStateFlow()

    init {
        UpdateCheckWorker.schedule(application)
        viewModelScope.launch { updates.cleanup() }
        check()
    }

    fun check() {
        val previous = state.value
        if (previous.checking || previous.downloading) return
        mutableState.value = previous.copy(checking = true, message = null)
        viewModelScope.launch {
            val result = updates.check()
            val saved = try {
                result?.available?.let { updates.readyFile(it) }
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (_: Exception) {
                null
            }
            mutableState.update { current ->
                current.copy(checking = false, checked = true, result = result, file = saved)
            }
        }
    }

    fun download() {
        val previous = state.value
        val update = previous.result?.available ?: return
        if (previous.downloading || previous.checking) return
        mutableState.value = previous.copy(downloading = true, progress = null, file = null, message = null)
        viewModelScope.launch {
            try {
                val apk = updates.download(update) { progress -> mutableState.update { it.copy(progress = progress) } }
                mutableState.update { it.copy(file = apk) }
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (_: UpdateFileRejected) {
                mutableState.update { it.copy(message = "La vérification du fichier a échoué. Vérifie les mises à jour et réessaie.") }
            } catch (_: Exception) {
                mutableState.update { it.copy(message = "Impossible de télécharger le fichier. Réessaie avec une connexion stable.") }
            } finally {
                mutableState.update { it.copy(downloading = false, progress = null) }
            }
        }
    }

    fun install() {
        val file = state.value.file ?: return
        if (!file.isFile) {
            mutableState.update { it.copy(file = null, message = "Le téléchargement a expiré. Télécharge la mise à jour à nouveau.") }
            return
        }
        try {
            val started = updates.launchInstaller(file)
            mutableState.update {
                it.copy(message = if (started) null else "Autorise Scolévia à installer des applications, puis reviens toucher « Installer ».")
            }
        } catch (_: Exception) {
            mutableState.update { it.copy(message = "Android n’a pas pu ouvrir l’installeur.") }
        }
    }
}

@Composable
internal fun UpdateBanner(offer: AvailableUpdate, open: () -> Unit) {
    val colors = MaterialTheme.colorScheme
    Surface(
        onClick = open,
        modifier = Modifier.fillMaxWidth(),
        color = colors.primaryContainer,
        contentColor = colors.onPrimaryContainer,
        shape = MaterialTheme.shapes.small,
    ) {
        Text("Scolévia ${offer.versionName} est disponible", Modifier.padding(14.dp), style = MaterialTheme.typography.labelLarge)
    }
}

@Composable
internal fun UpdateDialog(state: UpdateState, model: UpdateViewModel, close: () -> Unit) {
    val context = LocalContext.current
    val manager = remember(context) { context.getSystemService(NotificationManager::class.java) }
    val lifecycle = LocalLifecycleOwner.current.lifecycle
    var notifications by remember { mutableStateOf(manager.areNotificationsEnabled()) }
    val requestNotifications = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { allowed ->
        notifications = allowed && manager.areNotificationsEnabled()
    }
    DisposableEffect(lifecycle, manager) {
        val observer = LifecycleEventObserver { _, event ->
            if (event == Lifecycle.Event.ON_RESUME) notifications = manager.areNotificationsEnabled()
        }
        lifecycle.addObserver(observer)
        onDispose { lifecycle.removeObserver(observer) }
    }

    val result = state.result
    val update = result?.available
    AlertDialog(
        onDismissRequest = close,
        title = { Text("Mises à jour") },
        text = {
            Column(
                Modifier.verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                Text("Version installée · ${state.installed}")
                when {
                    state.checking -> Loading("Recherche en cours…")
                    state.checked && result == null -> Text("Les dépôts de mise à jour sont momentanément indisponibles.")
                    update != null -> Text(
                        "Version ${update.versionName} disponible",
                        style = MaterialTheme.typography.titleMedium,
                    )
                    result != null -> Text("Scolévia est à jour.")
                }
                if (result != null && !state.checking) {
                    Text("Source · ${result.source.nameForDisplay}", style = MaterialTheme.typography.bodySmall)
                }
                if (state.downloading) {
                    val progress = state.progress
                    if (progress == null) {
                        LinearProgressIndicator(Modifier.fillMaxWidth())
                    } else {
                        LinearProgressIndicator(progress = { progress }, modifier = Modifier.fillMaxWidth())
                    }
                    Text(if (progress == null) "Téléchargement…" else "Téléchargement · ${(progress * 100).toInt()} %")
                }
                state.message?.let { Text(it, color = MaterialTheme.colorScheme.onSurfaceVariant) }
                if (!notifications) {
                    TextButton(onClick = {
                        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                            requestNotifications.launch(Manifest.permission.POST_NOTIFICATIONS)
                        } else {
                            context.startActivity(
                                Intent(Settings.ACTION_APP_NOTIFICATION_SETTINGS).putExtra(Settings.EXTRA_APP_PACKAGE, context.packageName),
                            )
                        }
                    }) { Text("Activer les notifications") }
                }
            }
        },
        confirmButton = {
            when {
                state.checking || state.downloading -> Unit
                state.file != null -> Button(onClick = model::install) { Text("Installer") }
                update != null -> Button(onClick = model::download) { Text("Télécharger") }
                else -> TextButton(onClick = model::check) { Text("Vérifier") }
            }
        },
        dismissButton = { TextButton(onClick = close) { Text("Fermer") } },
    )
}
