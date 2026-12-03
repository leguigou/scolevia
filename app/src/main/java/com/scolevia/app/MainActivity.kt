package com.scolevia.app

import android.graphics.Color.TRANSPARENT
import android.content.Intent
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.SystemBarStyle
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.ArrowBack
import androidx.compose.material.icons.outlined.Badge
import androidx.compose.material.icons.outlined.Lock
import androidx.compose.material.icons.outlined.PeopleOutline
import androidx.compose.material.icons.outlined.QrCodeScanner
import androidx.compose.material.icons.outlined.School
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.Role as SemanticRole
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LifecycleEventEffect
import androidx.lifecycle.viewmodel.compose.viewModel
import com.journeyapps.barcodescanner.ScanContract
import com.journeyapps.barcodescanner.ScanOptions
import kotlinx.coroutines.flow.MutableStateFlow

class MainActivity : ComponentActivity() {
    private var appliedBars: Pair<Boolean, Int>? = null
    private val openUpdates = MutableStateFlow(0)

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        if (intent.action == OpenUpdatesAction) openUpdates.value++
        val preferences = getSharedPreferences("appearance", MODE_PRIVATE)
        val saved = ThemeMode.entries.firstOrNull { it.name == preferences.getString("theme", null) }
        setContent {
            var mode by remember { mutableStateOf(saved ?: ThemeMode.System) }
            val updateRequest by openUpdates.collectAsStateWithLifecycle()
            ScoleviaTheme(mode) {
                val surface = MaterialTheme.colorScheme.surface
                val dark = surface.luminance() <= 0.5
                ScoleviaApp(
                    mode = mode,
                    updateRequest = updateRequest,
                    onTheme = {
                        mode = it
                        preferences.edit().putString("theme", it.name).apply()
                    },
                    updateSystemBars = { connected ->
                        val darkStatus = connected || dark
                        val navigationBackground = surface.toArgb()
                        val bars = darkStatus to navigationBackground
                        if (appliedBars != bars) {
                            appliedBars = bars
                            enableEdgeToEdge(
                                statusBarStyle = if (darkStatus) SystemBarStyle.dark(TRANSPARENT)
                                    else SystemBarStyle.light(TRANSPARENT, TRANSPARENT),
                                navigationBarStyle = if (dark) SystemBarStyle.dark(navigationBackground)
                                    else SystemBarStyle.light(navigationBackground, navigationBackground),
                            )
                        }
                    },
                )
            }
        }
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        if (intent.action == OpenUpdatesAction) openUpdates.value++
    }
}

private enum class Setup { Welcome, Direct, Qr }

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun ScoleviaApp(
    mode: ThemeMode,
    updateRequest: Int,
    onTheme: (ThemeMode) -> Unit,
    updateSystemBars: (Boolean) -> Unit,
    model: SchoolViewModel = viewModel(),
    updates: UpdateViewModel = viewModel(),
) {
    val state by model.state.collectAsStateWithLifecycle()
    LifecycleEventEffect(Lifecycle.Event.ON_START) { model.refreshIfStale() }
    SideEffect { updateSystemBars(state.session != null) }
    if (state.restoring) {
        StartupScreen()
        return
    }

    val updateState by updates.state.collectAsStateWithLifecycle()
    val offer = updateState.result?.available
    var showUpdates by rememberSaveable { mutableStateOf(false) }
    val openUpdates: () -> Unit = { showUpdates = true }
    LaunchedEffect(updateRequest) { if (updateRequest > 0) openUpdates() }
    if (showUpdates) UpdateDialog(updateState, updates) { showUpdates = false }
    var role by rememberSaveable { mutableStateOf(Role.Parent) }
    var page by rememberSaveable { mutableStateOf(Setup.Welcome) }
    var qr by remember { mutableStateOf<String?>(null) }
    val scanner = rememberLauncherForActivityResult(ScanContract()) { result ->
        result.contents?.let {
            qr = it
            page = Setup.Qr
            model.clearError()
        }
    }
    val scan: () -> Unit = {
        scanner.launch(
            ScanOptions().setDesiredBarcodeFormats(ScanOptions.QR_CODE)
                .setCaptureActivity(QrScanActivity::class.java).setOrientationLocked(false)
                .setBeepEnabled(false).setBarcodeImageEnabled(false),
        )
    }
    val goBack: () -> Unit = {
        page = Setup.Welcome
        qr = null
        model.clearError()
    }
    LaunchedEffect(state.session) {
        if (state.session != null) {
            page = Setup.Welcome
            qr = null
        }
    }
    BackHandler(state.session == null && (page != Setup.Welcome || state.busy)) {
        if (!state.busy) goBack()
    }
    if (state.session != null) {
        SchoolNavigation(state, model, mode, onTheme, offer, openUpdates)
        return
    }
    val progress = if (state.busy) "Connexion à PRONOTE…" else null
    val formScroll = rememberScrollState()
    LaunchedEffect(page, state.error) {
        formScroll.scrollTo(0)
    }
    Scaffold(
        modifier = Modifier.imePadding(),
        containerColor = MaterialTheme.colorScheme.surface,
        contentColor = MaterialTheme.colorScheme.onSurface,
        topBar = {
            if (page != Setup.Welcome || progress != null) Column {
                if (page != Setup.Welcome) {
                    TopAppBar(
                        title = { Text("scolévia", style = MaterialTheme.typography.titleLarge) },
                        navigationIcon = {
                            IconButton(onClick = goBack, enabled = !state.busy) {
                                Icon(Icons.AutoMirrored.Outlined.ArrowBack, "Retour")
                            }
                        },
                    )
                }
                if (progress != null) {
                    val safeTop = if (page == Setup.Welcome) {
                        Modifier.windowInsetsPadding(WindowInsets.statusBars.union(WindowInsets.displayCutout))
                    } else Modifier
                    ConnectionStatus(progress, role, safeTop)
                }
            }
        },
    ) { insets ->
        Box(Modifier.fillMaxSize().padding(insets), contentAlignment = Alignment.TopCenter) {
            Column(
                Modifier.widthIn(max = 500.dp).fillMaxWidth().verticalScroll(formScroll).padding(20.dp),
                verticalArrangement = Arrangement.spacedBy(16.dp),
            ) {
                when (page) {
                    Setup.Welcome -> Welcome(
                        role, state.busy, state.error,
                        onRole = { role = it; model.clearError() },
                        onQr = scan,
                        onDirect = { page = Setup.Direct; model.clearError() },
                        onDemo = { model.demo(role) },
                        offer = offer,
                        openUpdates = openUpdates,
                        showSavedData = if (state.offlineAvailable) model::showSavedData else null,
                        resumeWithPin = if (state.loginPinRequired) model::resumeWithPin else null,
                    )
                    Setup.Direct -> DirectForm(role, state, model)
                    Setup.Qr -> QrForm(role, state, qr, model, scan)
                }
            }
        }
    }
}

@Composable
private fun StartupScreen() {
    Surface(Modifier.fillMaxSize(), color = MaterialTheme.colorScheme.surface) {
        Box(
            Modifier.fillMaxSize().windowInsetsPadding(WindowInsets.safeDrawing),
            contentAlignment = Alignment.Center,
        ) {
            Column(horizontalAlignment = Alignment.CenterHorizontally) {
                Hero(showTagline = false)
                CircularProgressIndicator(
                    modifier = Modifier.size(30.dp).semantics { contentDescription = "Ouverture de Scolévia" },
                    strokeWidth = 3.dp,
                )
            }
        }
    }
}

@Composable
private fun ConnectionStatus(label: String, role: Role, modifier: Modifier) {
    val colors = MaterialTheme.colorScheme
    Box(modifier.fillMaxWidth().padding(horizontal = 20.dp, vertical = 6.dp), contentAlignment = Alignment.Center) {
        Surface(
            modifier = Modifier.widthIn(max = 460.dp).fillMaxWidth(),
            color = colors.secondaryContainer,
            shape = MaterialTheme.shapes.medium,
        ) {
            Box(Modifier.padding(horizontal = 14.dp, vertical = 2.dp)) {
                Loading(label, "Espace ${role.label}")
            }
        }
    }
}

@Composable
private fun Welcome(
    role: Role, busy: Boolean, error: String?, onRole: (Role) -> Unit,
    onQr: () -> Unit, onDirect: () -> Unit, onDemo: () -> Unit,
    offer: AvailableUpdate?, openUpdates: () -> Unit, showSavedData: (() -> Unit)?,
    resumeWithPin: ((String) -> Unit)?,
) {
    if (error != null) ErrorMessage(error)
    var showPin by remember { mutableStateOf(false) }
    if (showPin && resumeWithPin != null) {
        ResumePinDialog(dismiss = { showPin = false }, submit = resumeWithPin)
    }
    Hero()
    if (offer != null) UpdateBanner(offer, openUpdates)
    Text("Choisir un profil", style = MaterialTheme.typography.titleMedium, modifier = Modifier.semantics { heading() })
    Row(Modifier.fillMaxWidth().selectableGroup(), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
        Role.entries.forEach { option ->
            val chosen = option == role
            val palette = MaterialTheme.colorScheme
            val shape = MaterialTheme.shapes.medium
            Surface(
                color = if (chosen) palette.primaryContainer else palette.surfaceContainerLowest,
                contentColor = if (chosen) palette.onPrimaryContainer else palette.onSurface,
                shape = shape,
                modifier = Modifier.weight(1f)
                    .border(1.dp, if (chosen) palette.primary else palette.outlineVariant, shape)
                    .selectable(chosen, enabled = !busy, role = SemanticRole.RadioButton) { onRole(option) },
            ) {
                Column(Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(7.dp)) {
                    Icon(if (option == Role.Parent) Icons.Outlined.PeopleOutline else Icons.Outlined.School, null)
                    Text(option.label, style = MaterialTheme.typography.titleMedium)
                    Text(
                        if (option == Role.Parent) "Suivre mes enfants" else "Voir mes résultats",
                        style = MaterialTheme.typography.bodySmall,
                    )
                }
            }
        }
    }
    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        if (resumeWithPin != null) {
            OutlinedButton(onClick = { showPin = true }, enabled = !busy, modifier = Modifier.fillMaxWidth()) {
                Text("Valider le PIN du compte")
            }
        }
        if (showSavedData != null) {
            OutlinedButton(onClick = showSavedData, enabled = !busy, modifier = Modifier.fillMaxWidth()) {
                Text("Afficher les données enregistrées")
            }
        }
        PrimaryAction("Scanner un QR code PRONOTE", !busy, onClick = onQr) {
            Icon(Icons.Outlined.QrCodeScanner, null, modifier = Modifier.padding(end = 8.dp))
        }
        OutlinedButton(onClick = onDirect, enabled = !busy, modifier = Modifier.fillMaxWidth().heightIn(min = 50.dp)) {
            Icon(Icons.Outlined.Badge, null, modifier = Modifier.padding(end = 8.dp))
            Text("Saisir mes identifiants")
        }
        TextButton(onClick = onDemo, enabled = !busy, modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp)) {
            Text("Essayer la démo PRONOTE")
        }
        if (offer == null) {
            TextButton(onClick = openUpdates, modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp)) {
                Text("Mises à jour")
            }
        }
    }
}

@Composable
private fun Hero(showTagline: Boolean = true) {
    val colors = MaterialTheme.colorScheme
    val brand = LocalBrand.current
    Column(
        Modifier.fillMaxWidth().padding(top = 22.dp, bottom = 16.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(9.dp),
    ) {
        Surface(color = brand.header, shape = MaterialTheme.shapes.large) {
            Box(Modifier.size(84.dp), contentAlignment = Alignment.Center) {
                BirdMark(brand.onHeader, Modifier.size(45.dp))
            }
        }
        Text(
            "scolévia", style = MaterialTheme.typography.headlineLarge, color = colors.primary,
            modifier = Modifier.semantics { heading() },
        )
        if (showTagline) Text("La vie scolaire, autrement.", color = colors.onSurfaceVariant)
    }
}

@Composable
private fun DirectForm(role: Role, state: SchoolState, model: SchoolViewModel) {
    var url by remember { mutableStateOf("") }
    var username by remember { mutableStateOf("") }
    var password by remember { mutableStateOf("") }
    var accountPin by remember { mutableStateOf("") }
    var rememberLogin by rememberSaveable { mutableStateOf(true) }
    FormTitle("Connexion " + role.label, "Renseigne l’adresse directe de ton espace PRONOTE. Avec un ENT ou ÉduConnect, utilise le QR code de ton espace PRONOTE.")
    state.error?.let { ErrorMessage(it) }
    OutlinedTextField(
        url, { url = it }, Modifier.fillMaxWidth(), enabled = !state.busy, singleLine = true,
        label = { Text("Adresse PRONOTE") }, placeholder = { Text("https://…/pronote/") },
        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Uri),
    )
    OutlinedTextField(username, { username = it }, Modifier.fillMaxWidth(), enabled = !state.busy, singleLine = true,
        label = { Text("Identifiant PRONOTE") })
    SecretField("Mot de passe PRONOTE", password, !state.busy) { password = it }
    SecretField("PIN du compte (facultatif)", accountPin, !state.busy, numeric = true) { accountPin = it }
    RememberLoginChoice(rememberLogin, !state.busy, "Les identifiants sont chiffrés sur ce téléphone.") { rememberLogin = it }
    PrimaryAction("Se connecter", !state.busy && url.isNotBlank() && username.isNotBlank() && password.isNotEmpty(), {
        model.signIn(role, url, username.trim(), password, accountPin, rememberLogin)
    })
}

@Composable
private fun QrForm(role: Role, state: SchoolState, qr: String?, model: SchoolViewModel, scan: () -> Unit) {
    var pin by remember(qr) { mutableStateOf("") }
    var accountPin by remember(qr) { mutableStateOf("") }
    var rememberLogin by rememberSaveable { mutableStateOf(true) }
    FormTitle(
        "Associer l’espace " + role.label,
        if (qr != null) "Saisis les quatre chiffres choisis en générant le QR code dans PRONOTE."
        else "Génère le code dans ton espace PRONOTE depuis un autre écran, puis scanne-le ici.",
    )
    state.error?.let { ErrorMessage(it) }
    if (qr != null) {
        SecretField("Code à 4 chiffres du QR", pin, !state.busy, numeric = true) { pin = it.take(4) }
        SecretField("PIN du compte (facultatif)", accountPin, !state.busy, numeric = true) { accountPin = it }
        RememberLoginChoice(rememberLogin, !state.busy, "Le jeton PRONOTE est chiffré sur ce téléphone.") { rememberLogin = it }
        PrimaryAction("Associer le compte", !state.busy && pin.length == 4, {
            model.pair(role, qr, pin, accountPin, rememberLogin)
        })
    }
    OutlinedButton(onClick = scan, enabled = !state.busy, modifier = Modifier.fillMaxWidth().heightIn(min = 50.dp)) {
        Text(if (qr == null) "Scanner le QR code" else "Scanner un autre QR code")
    }
}

@Composable
internal fun ResumePinDialog(dismiss: () -> Unit, submit: (String) -> Unit) {
    var pin by remember { mutableStateOf("") }
    AlertDialog(
        onDismissRequest = dismiss,
        title = { Text("Reconnexion à PRONOTE") },
        text = { SecretField("PIN du compte", pin, enabled = true, numeric = true) { pin = it } },
        confirmButton = {
            TextButton(onClick = { submit(pin); dismiss() }, enabled = pin.isNotBlank()) { Text("Valider") }
        },
        dismissButton = { TextButton(onClick = dismiss) { Text("Fermer") } },
    )
}

@Composable
private fun RememberLoginChoice(checked: Boolean, enabled: Boolean, detail: String, onChange: (Boolean) -> Unit) {
    Row(Modifier.fillMaxWidth().heightIn(min = 48.dp)
        .toggleable(checked, enabled = enabled, role = SemanticRole.Checkbox, onValueChange = onChange),
        verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
        Checkbox(checked, onCheckedChange = null, enabled = enabled)
        Column {
            Text("Garder la connexion sur ce téléphone", style = MaterialTheme.typography.bodyMedium)
            Text(detail, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
    }
}

@Composable
private fun FormTitle(title: String, description: String) {
    Text(title, style = MaterialTheme.typography.headlineMedium, modifier = Modifier.semantics { heading() })
    Text(description, color = MaterialTheme.colorScheme.onSurfaceVariant)
}

@Composable
private fun SecretField(label: String, value: String, enabled: Boolean, numeric: Boolean = false, change: (String) -> Unit) {
    OutlinedTextField(
        value, { change(if (numeric) it.filter { char -> char in '0'..'9' } else it) },
        modifier = Modifier.fillMaxWidth(), label = { Text(label) }, enabled = enabled, singleLine = true,
        visualTransformation = PasswordVisualTransformation(),
        keyboardOptions = KeyboardOptions(keyboardType = if (numeric) KeyboardType.NumberPassword else KeyboardType.Password),
        leadingIcon = { Icon(Icons.Outlined.Lock, null) },
    )
}

@Composable
private fun PrimaryAction(label: String, enabled: Boolean, onClick: () -> Unit, icon: (@Composable () -> Unit)? = null) {
    Button(onClick = onClick, enabled = enabled, modifier = Modifier.fillMaxWidth().heightIn(min = 52.dp)) {
        icon?.invoke()
        Text(label)
    }
}

@Composable
internal fun ErrorMessage(code: String) {
    val message = when (code) {
        "url" -> "Saisis l’adresse HTTPS de ton établissement ou de ton espace PRONOTE."
        "qr" -> "Ce code ne permet pas d’associer un compte. Génère un nouveau QR code dans ton espace PRONOTE sur ordinateur."
        "wrong_role" -> "Cette adresse correspond à l’autre profil. Vérifie que le profil sélectionné correspond à ton espace PRONOTE."
        "pin" -> "Le code du QR est incorrect. Vérifie les quatre chiffres choisis dans PRONOTE."
        "mfa" -> "PRONOTE demande le PIN de sécurité du compte. Vérifie ce PIN et génère un nouveau QR code si nécessaire."
        "credentials" -> "PRONOTE a refusé la connexion. Vérifie l’identifiant et le mot de passe."
        "redirect" -> "L’établissement redirige vers une autre page. Si tu utilises un ENT ou ÉduConnect, associe ton compte avec un QR code."
        "expired" -> "La session PRONOTE a expiré. Reconnecte-toi ou génère un nouveau QR code."
        "child" -> "Aucun élève accessible pour ce compte."
        "network" -> "Impossible de joindre PRONOTE. Vérifie la connexion Internet et réessaie."
        "rate" -> "PRONOTE limite les tentatives. Attends un moment avant de réessayer."
        else -> "Scolévia n’a pas pu lire la réponse de PRONOTE. Réessaie dans un instant."
    }
    Surface(
        modifier = Modifier.fillMaxWidth().semantics { liveRegion = LiveRegionMode.Polite },
        color = MaterialTheme.colorScheme.errorContainer,
        contentColor = MaterialTheme.colorScheme.onErrorContainer,
        shape = MaterialTheme.shapes.medium,
    ) {
        Text(message, Modifier.padding(14.dp), style = MaterialTheme.typography.bodyMedium)
    }
}
