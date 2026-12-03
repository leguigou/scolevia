package com.scolevia.app

import android.content.Intent
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.net.Uri
import android.webkit.MimeTypeMap
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.Image
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Download
import androidx.compose.material.icons.automirrored.outlined.InsertDriveFile
import androidx.compose.material.icons.outlined.Link
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.core.content.FileProvider
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File
import java.time.LocalDate
import java.util.Locale

@Composable
internal fun HomeworkDetail(entry: AgendaEntry, model: SchoolViewModel, dismiss: () -> Unit) {
    SchoolDocumentDetail(entry.subject.ifBlank { "Détail du devoir" }, entry.date, entry.detail, entry.resources, model, dismiss)
}

@Composable
internal fun SchoolDocumentDetail(
    title: String, date: LocalDate?, detail: String, resources: List<HomeworkResource>,
    model: SchoolViewModel, dismiss: () -> Unit,
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val files = remember { mutableMapOf<HomeworkResource, File>() }
    var pendingPath by rememberSaveable { mutableStateOf<String?>(null) }
    var picture by remember { mutableStateOf<Bitmap?>(null) }
    var busy by remember { mutableStateOf(false) }
    var message by remember { mutableStateOf<String?>(null) }
    val save = rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("application/octet-stream")) { uri ->
        val source = pendingPath?.let(::File)
        pendingPath = null
        if (uri != null && source != null) scope.launch {
            busy = true
            try {
                withContext(Dispatchers.IO) {
                    checkNotNull(context.contentResolver.openOutputStream(uri)).use { output ->
                        source.inputStream().use { it.copyTo(output) }
                    }
                }
                message = "Document enregistré."
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (_: Exception) {
                message = "Impossible d’enregistrer le document."
            } finally { busy = false }
        }
    }

    fun withFile(resource: HomeworkResource, export: Boolean) {
        if (busy) return
        busy = true
        message = null
        scope.launch {
            try {
                val file = files[resource]?.takeIf(File::isFile) ?: model.downloadHomework(resource).also { files[resource] = it }
                if (export) {
                    pendingPath = file.absolutePath
                    save.launch(file.name)
                } else {
                    val type = MimeTypeMap.getSingleton().getMimeTypeFromExtension(file.extension.lowercase(Locale.ROOT))
                    val image = if (resource.image || type?.startsWith("image/") == true) {
                        withContext(Dispatchers.IO) { readHomeworkBitmap(file) }
                    } else null
                    if (image != null) {
                        picture = image
                    } else {
                        val uri = FileProvider.getUriForFile(context, "${context.packageName}.updates", file)
                        context.startActivity(Intent(Intent.ACTION_VIEW).setDataAndType(uri, type ?: "application/octet-stream")
                            .addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION))
                    }
                }
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (_: android.content.ActivityNotFoundException) {
                pendingPath = null
                message = "Aucune application ne peut ouvrir ce fichier. Tu peux l’enregistrer."
            } catch (_: Exception) {
                pendingPath = null
                message = "Impossible de récupérer le document. Réessaie depuis le devoir."
            } finally { busy = false }
        }
    }

    AlertDialog(
        onDismissRequest = dismiss,
        title = { Text(title) },
        text = {
            Column(Modifier.fillMaxWidth().verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                if (date != null) {
                    Text(date.format(HomeworkDate).replaceFirstChar { it.titlecase(Locale.FRANCE) },
                        style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.primary)
                }
                if (detail.isNotBlank()) Text(detail, style = MaterialTheme.typography.bodyLarge)
                else if (resources.isEmpty()) Text("Contenu indisponible.")
                if (resources.isNotEmpty()) {
                    if (date != null || detail.isNotBlank()) HorizontalDivider()
                    Text("Documents et liens", style = MaterialTheme.typography.titleSmall)
                    resources.forEach { resource ->
                        Row(Modifier.fillMaxWidth(), verticalAlignment = androidx.compose.ui.Alignment.CenterVertically) {
                            Row(Modifier.weight(1f).clickable(enabled = !busy, onClickLabel = "Ouvrir") {
                                if (resource.downloadable) withFile(resource, false) else {
                                    val uri = resource.url?.let(Uri::parse)
                                    if (uri?.scheme in setOf("http", "https")) {
                                        try { context.startActivity(Intent(Intent.ACTION_VIEW, uri)) }
                                        catch (_: android.content.ActivityNotFoundException) { message = "Impossible d’ouvrir ce lien." }
                                    }
                                }
                            }.heightIn(min = 48.dp).padding(end = 4.dp),
                                horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = androidx.compose.ui.Alignment.CenterVertically) {
                                Icon(if (resource.downloadable) Icons.AutoMirrored.Outlined.InsertDriveFile else Icons.Outlined.Link, null,
                                    Modifier.size(20.dp), tint = MaterialTheme.colorScheme.primary)
                                Text(resource.name, style = MaterialTheme.typography.bodyMedium)
                            }
                            if (resource.downloadable) IconButton(onClick = { withFile(resource, true) }, enabled = !busy) {
                                Icon(Icons.Outlined.Download, "Enregistrer ${resource.name}")
                            }
                        }
                    }
                }
                if (busy) Loading("Chargement du document…")
                message?.let { Text(it, color = MaterialTheme.colorScheme.onSurfaceVariant) }
            }
        },
        confirmButton = { TextButton(onClick = dismiss) { Text("Fermer") } },
    )
    picture?.let { bitmap ->
        AlertDialog(onDismissRequest = { picture = null },
            text = { Image(bitmap.asImageBitmap(), "Image du devoir", Modifier.fillMaxWidth().heightIn(max = 440.dp)) },
            confirmButton = { TextButton(onClick = { picture = null }) { Text("Fermer l’image") } })
    }
}

private fun readHomeworkBitmap(file: File): Bitmap? {
    val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
    BitmapFactory.decodeFile(file.path, bounds)
    val edge = maxOf(bounds.outHeight, bounds.outWidth)
    if (edge !in 1..16000) return null
    val sample = Integer.highestOneBit((edge / 1400).coerceAtLeast(1))
    return BitmapFactory.decodeFile(file.path, BitmapFactory.Options().apply { inSampleSize = sample })
}
