package com.inknotes.tablet.ui.dialogs

import android.graphics.BitmapFactory
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.itemsIndexed
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.AutoAwesome
import androidx.compose.material.icons.rounded.CameraAlt
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.CloudUpload
import androidx.compose.material.icons.rounded.ContentCopy
import androidx.compose.material.icons.rounded.ContentPaste
import androidx.compose.material.icons.rounded.Delete
import androidx.compose.material.icons.rounded.Folder
import androidx.compose.material.icons.rounded.FolderOpen
import androidx.compose.material.icons.rounded.Home
import androidx.compose.material.icons.rounded.NoteAdd
import androidx.compose.material.icons.rounded.OpenInBrowser
import androidx.compose.material.icons.rounded.RotateRight
import androidx.compose.material.icons.rounded.ZoomIn
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalUriHandler
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import com.inknotes.tablet.ai.SummaryScope
import com.inknotes.tablet.ai.SummaryStyle
import com.inknotes.tablet.data.AppSettings
import com.inknotes.tablet.model.CoverStyle
import com.inknotes.tablet.model.FolderItem
import com.inknotes.tablet.model.NotePage
import com.inknotes.tablet.model.PageOrientation
import com.inknotes.tablet.model.PaperSize
import com.inknotes.tablet.model.PaperTemplate
import com.inknotes.tablet.model.PaperTone
import com.inknotes.tablet.model.PhotoElement
import com.inknotes.tablet.model.TextBoxElement
import com.inknotes.tablet.ui.PendingRegionCapture
import com.inknotes.tablet.ui.UiState
import com.inknotes.tablet.ui.theme.InkPrimary

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun AiSummaryPanel(
    state: UiState,
    onClose: () -> Unit,
    onRunSummary: (SummaryScope, Int, Int, SummaryStyle) -> Unit,
    onInsertAsNewPage: () -> Unit,
    onInsertOnCurrentPage: () -> Unit,
    onSignInWithGoogle: () -> Unit,
    onSaveQuickGeminiKey: (String) -> Unit,
    onOpenSettings: () -> Unit
) {
    val context = LocalContext.current
    val uriHandler = LocalUriHandler.current
    val tab = state.activeTab ?: return
    var selectedScope by remember { mutableStateOf(SummaryScope.CURRENT_PAGE) }
    var selectedStyle by remember { mutableStateOf(SummaryStyle.STUDY_SUMMARY) }
    var rangeStartText by remember(tab.currentPageIndex) { mutableStateOf("${tab.currentPageIndex + 1}") }
    var rangeEndText by remember(tab.pages.size) { mutableStateOf("${minOf(tab.pages.size, tab.currentPageIndex + 5)}") }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .padding(16.dp)
            .verticalScroll(rememberScrollState()),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Icon(Icons.Rounded.AutoAwesome, contentDescription = null, tint = Color(0xFF4F46E5))
                Spacer(Modifier.width(8.dp))
                Text("Resumen IA (Gemini)", fontWeight = FontWeight.Bold, fontSize = 17.sp)
            }
            IconButton(onClick = onClose) { Icon(Icons.Rounded.Close, contentDescription = "Cerrar") }
        }

        if (!state.settings.hasAiCredentials) {
            Surface(color = Color(0xFFEEF2FF), shape = RoundedCornerShape(14.dp), modifier = Modifier.fillMaxWidth()) {
                Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    if (state.settings.isGoogleSignedIn) {
                        Text(
                            "¡Hola, ${state.settings.googleAccountName.ifBlank { state.settings.googleAccountEmail }}!",
                            fontWeight = FontWeight.Bold,
                            color = Color(0xFF1E3A8A)
                        )
                        Text(
                            "Tu cuenta Google (${state.settings.googleAccountEmail}) está conectada. Activa la IA Gemini gratis en 2 toques:",
                            fontSize = 12.sp,
                            color = Color(0xFF3730A3)
                        )
                        OutlinedButton(
                            onClick = { uriHandler.openUri("https://aistudio.google.com/apikey") },
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Icon(Icons.Rounded.OpenInBrowser, contentDescription = null, modifier = Modifier.size(16.dp))
                            Spacer(Modifier.width(6.dp))
                            Text("1. Abrir Google AI Studio")
                        }
                        Button(
                            onClick = {
                                val cm = context.getSystemService(android.content.Context.CLIPBOARD_SERVICE) as? android.content.ClipboardManager
                                val clip = cm?.primaryClip?.getItemAt(0)?.coerceToText(context)?.toString()?.trim().orEmpty()
                                onSaveQuickGeminiKey(clip)
                            },
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Icon(Icons.Rounded.ContentPaste, contentDescription = null, modifier = Modifier.size(16.dp))
                            Spacer(Modifier.width(6.dp))
                            Text("2. Pegar clave y activar IA")
                        }
                    } else {
                        Text("Conecta tu cuenta Google", fontWeight = FontWeight.Bold, color = Color(0xFF1E3A8A))
                        Text(
                            "Inicia sesión con Google para vincular tu cuenta y activar Gemini rápidamente.",
                            fontSize = 12.sp,
                            color = Color(0xFF3730A3)
                        )
                        Button(onClick = onSignInWithGoogle, modifier = Modifier.fillMaxWidth()) {
                            Text("Iniciar sesión con Google")
                        }
                    }
                    TextButton(onClick = onOpenSettings) {
                        Text("Usar API Key manual (opcional)")
                    }
                }
            }
        }

        Text("Alcance", fontWeight = FontWeight.SemiBold, fontSize = 13.sp)
        FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            SummaryScope.entries.forEach { scope ->
                FilterChip(
                    selected = selectedScope == scope,
                    onClick = { selectedScope = scope },
                    label = { Text(scope.label, fontSize = 12.sp) }
                )
            }
        }

        if (selectedScope == SummaryScope.PAGE_RANGE) {
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxWidth()) {
                OutlinedTextField(
                    value = rangeStartText,
                    onValueChange = { rangeStartText = it.filter(Char::isDigit) },
                    label = { Text("Desde") },
                    singleLine = true,
                    modifier = Modifier.weight(1f)
                )
                OutlinedTextField(
                    value = rangeEndText,
                    onValueChange = { rangeEndText = it.filter(Char::isDigit) },
                    label = { Text("Hasta") },
                    singleLine = true,
                    modifier = Modifier.weight(1f)
                )
            }
        }

        Text("Estilo del resumen", fontWeight = FontWeight.SemiBold, fontSize = 13.sp)
        FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            SummaryStyle.entries.forEach { style ->
                FilterChip(
                    selected = selectedStyle == style,
                    onClick = { selectedStyle = style },
                    label = { Text(style.label, fontSize = 12.sp) }
                )
            }
        }

        Button(
            onClick = {
                val s = rangeStartText.toIntOrNull() ?: 1
                val e = rangeEndText.toIntOrNull() ?: tab.pages.size
                onRunSummary(selectedScope, s, e, selectedStyle)
            },
            enabled = !state.isSummarizing,
            modifier = Modifier.fillMaxWidth()
        ) {
            if (state.isSummarizing) {
                CircularProgressIndicator(modifier = Modifier.size(18.dp), strokeWidth = 2.dp, color = Color.White)
                Spacer(Modifier.width(8.dp))
                Text("Analizando PDF con Gemini…")
            } else {
                Icon(Icons.Rounded.AutoAwesome, contentDescription = null, modifier = Modifier.size(18.dp))
                Spacer(Modifier.width(8.dp))
                Text("Generar resumen")
            }
        }

        state.aiError?.let { err ->
            Surface(color = Color(0xFFFEE2E2), shape = RoundedCornerShape(12.dp), modifier = Modifier.fillMaxWidth()) {
                Text(err, color = Color(0xFF991B1B), fontSize = 13.sp, modifier = Modifier.padding(12.dp))
            }
        }

        state.aiResult?.let { result ->
            Surface(
                color = Color(0xFFEEF2FF),
                shape = RoundedCornerShape(14.dp),
                modifier = Modifier.fillMaxWidth()
            ) {
                Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    val modeTag = if (result.usedVisionFallback) "Modo Visión PDF escaneado" else "Modo Texto PDF"
                    Text(
                        "${result.modelUsed} · ${result.analyzedPageCount} pág. · $modeTag",
                        fontSize = 11.sp,
                        fontWeight = FontWeight.SemiBold,
                        color = Color(0xFF4338CA)
                    )
                    Text(result.text, fontSize = 13.sp, lineHeight = 19.sp, color = Color(0xFF1E293B))
                }
            }
            Button(onClick = onInsertAsNewPage, modifier = Modifier.fillMaxWidth()) {
                Icon(Icons.Rounded.NoteAdd, contentDescription = null, modifier = Modifier.size(18.dp))
                Spacer(Modifier.width(6.dp))
                Text("Insertar como nueva página")
            }
            OutlinedButton(onClick = onInsertOnCurrentPage, modifier = Modifier.fillMaxWidth()) {
                Text("Pegar cuadro de texto en esta página")
            }
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun SettingsDialog(
    settings: AppSettings,
    onDismiss: () -> Unit,
    onSave: (AppSettings) -> Unit,
    onLinkDriveFolder: () -> Unit
) {
    var apiKey by remember { mutableStateOf(settings.geminiApiKey) }
    var model by remember { mutableStateOf(settings.geminiModel) }
    var oauthToken by remember { mutableStateOf(settings.driveOAuthAccessToken) }
    var clientId by remember { mutableStateOf(settings.driveOAuthClientId) }
    var stylusOnly by remember { mutableStateOf(settings.stylusOnlyDefault) }

    Dialog(onDismissRequest = onDismiss) {
        Surface(
            shape = RoundedCornerShape(22.dp),
            color = MaterialTheme.colorScheme.surface,
            modifier = Modifier.width(520.dp)
        ) {
            Column(
                modifier = Modifier.padding(24.dp).verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                Text("Ajustes de IA y Google Drive", fontWeight = FontWeight.Bold, fontSize = 20.sp)

                Text("Google Gemini API (Resumen de PDFs)", fontWeight = FontWeight.SemiBold, color = InkPrimary)
                OutlinedTextField(
                    value = apiKey,
                    onValueChange = { apiKey = it },
                    label = { Text("Gemini API Key (Google AI Studio)") },
                    visualTransformation = PasswordVisualTransformation(),
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )
                FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    AppSettings.AVAILABLE_GEMINI_MODELS.forEach { m ->
                        FilterChip(
                            selected = model == m,
                            onClick = { model = m },
                            label = { Text(m, fontSize = 12.sp) }
                        )
                    }
                }

                HorizontalDivider()

                Text("Google Drive — Opción 1: Carpeta Directa (Sin claves)", fontWeight = FontWeight.SemiBold, color = InkPrimary)
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Text(
                        settings.driveLinkedFolderName.ifBlank { "Ninguna carpeta vinculada" },
                        fontSize = 13.sp,
                        modifier = Modifier.weight(1f)
                    )
                    OutlinedButton(onClick = onLinkDriveFolder) {
                        Icon(Icons.Rounded.FolderOpen, contentDescription = null, modifier = Modifier.size(16.dp))
                        Spacer(Modifier.width(6.dp))
                        Text("Elegir carpeta")
                    }
                }

                HorizontalDivider()

                Text("Google Drive — Opción 2: API Cloud v3 (OAuth)", fontWeight = FontWeight.SemiBold, color = InkPrimary)
                OutlinedTextField(
                    value = oauthToken,
                    onValueChange = { oauthToken = it },
                    label = { Text("OAuth Access Token (scope drive.file)") },
                    visualTransformation = PasswordVisualTransformation(),
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )
                OutlinedTextField(
                    value = clientId,
                    onValueChange = { clientId = it },
                    label = { Text("OAuth Client ID (opcional, referencia)") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )

                HorizontalDivider()

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text("Modo Solo Stylus por defecto", fontWeight = FontWeight.Medium)
                        Text("Evita trazos con la palma; usa el dedo para mover y hacer zoom.", fontSize = 12.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                    Switch(checked = stylusOnly, onCheckedChange = { stylusOnly = it })
                }

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.End
                ) {
                    TextButton(onClick = onDismiss) { Text("Cancelar") }
                    Spacer(Modifier.width(8.dp))
                    Button(
                        onClick = {
                            onSave(
                                settings.copy(
                                    geminiApiKey = apiKey,
                                    geminiModel = model,
                                    driveOAuthAccessToken = oauthToken,
                                    driveOAuthClientId = clientId,
                                    stylusOnlyDefault = stylusOnly
                                )
                            )
                            onDismiss()
                        }
                    ) { Text("Guardar") }
                }
            }
        }
    }
}

@Composable
fun DriveSyncDialog(
    state: UiState,
    onDismiss: () -> Unit,
    onLinkFolder: () -> Unit,
    onBackupToLinkedFolder: () -> Unit,
    onSyncToCloudApi: () -> Unit,
    onOpenSettings: () -> Unit
) {
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Guardar en Google Drive") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                Text(
                    "Puedes guardar tu cuaderno editable (.inknotes.zip) y su versión PDF usando cualquiera de las dos conexiones:",
                    fontSize = 13.sp
                )
                Surface(color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.6f), shape = RoundedCornerShape(12.dp), modifier = Modifier.fillMaxWidth()) {
                    Column(modifier = Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                        Text("1. Carpeta Directa (Android Drive)", fontWeight = FontWeight.Bold, fontSize = 13.sp)
                        Text(
                            if (state.settings.driveLinkedFolderName.isNotBlank()) "Carpeta: ${state.settings.driveLinkedFolderName}"
                            else "Aún no has vinculado ninguna carpeta.",
                            fontSize = 12.sp
                        )
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            OutlinedButton(onClick = onLinkFolder) { Text("Vincular") }
                            Button(
                                onClick = onBackupToLinkedFolder,
                                enabled = state.settings.driveLinkedFolderUri.isNotBlank() && !state.isSyncingDrive
                            ) {
                                Text("Guardar aquí")
                            }
                        }
                    }
                }
                Surface(color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.6f), shape = RoundedCornerShape(12.dp), modifier = Modifier.fillMaxWidth()) {
                    Column(modifier = Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                        Text("2. Google Drive Cloud API v3", fontWeight = FontWeight.Bold, fontSize = 13.sp)
                        Text(
                            when {
                                state.settings.hasDriveCloudOAuth -> "OAuth nube activo · Carpeta \"InkNotes Cuadernos\""
                                state.settings.isGoogleSignedIn -> "Cuenta conectada (${state.settings.googleAccountEmail}). Usa la Carpeta Directa arriba o activa OAuth 2.0 PKCE en Cuenta Google."
                                else -> "Configura OAuth 2.0 o un token en Ajustes para subir directo a la nube."
                            },
                            fontSize = 12.sp
                        )
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            OutlinedButton(onClick = onOpenSettings) { Text("Ajustes") }
                            Button(
                                onClick = onSyncToCloudApi,
                                enabled = state.settings.hasDriveCloudOAuth && !state.isSyncingDrive
                            ) {
                                Icon(Icons.Rounded.CloudUpload, contentDescription = null, modifier = Modifier.size(16.dp))
                                Spacer(Modifier.width(4.dp))
                                Text("Subir nube")
                            }
                        }
                    }
                }
                if (state.isSyncingDrive) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        CircularProgressIndicator(modifier = Modifier.size(18.dp), strokeWidth = 2.dp)
                        Spacer(Modifier.width(8.dp))
                        Text("Sincronizando…", fontSize = 12.sp)
                    }
                }
                state.driveStatusMessage?.let {
                    Text(it, fontSize = 12.sp, color = InkPrimary, fontWeight = FontWeight.Medium)
                }
            }
        },
        confirmButton = { TextButton(onClick = onDismiss) { Text("Cerrar") } }
    )
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun NewNotebookDialog(
    onDismiss: () -> Unit,
    onCreate: (String, CoverStyle, PaperTemplate, PaperTone, PageOrientation, PaperSize) -> Unit
) {
    var title by remember { mutableStateOf("") }
    var cover by remember { mutableStateOf(CoverStyle.CLASSIC_NAVY) }
    var template by remember { mutableStateOf(PaperTemplate.RULED) }
    var tone by remember { mutableStateOf(PaperTone.GOODNOTES_CREAM) }
    var orientation by remember { mutableStateOf(PageOrientation.PORTRAIT) }
    var paperSize by remember { mutableStateOf(PaperSize.A4) }

    Dialog(onDismissRequest = onDismiss) {
        Surface(shape = RoundedCornerShape(22.dp), color = MaterialTheme.colorScheme.surface, modifier = Modifier.width(520.dp)) {
            Column(
                modifier = Modifier.padding(24.dp).verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                Text("Nuevo Cuaderno", fontWeight = FontWeight.Bold, fontSize = 20.sp)

                OutlinedTextField(
                    value = title,
                    onValueChange = { title = it },
                    label = { Text("Título del cuaderno") },
                    placeholder = { Text("Ej. Matemáticas II") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )

                Text("Portada", fontWeight = FontWeight.SemiBold, fontSize = 13.sp)
                FlowRow(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    CoverStyle.entries.forEach { cs ->
                        Box(
                            modifier = Modifier
                                .size(38.dp)
                                .clip(RoundedCornerShape(8.dp))
                                .background(Color(cs.primaryHex))
                                .border(
                                    if (cover == cs) 3.dp else 1.dp,
                                    if (cover == cs) InkPrimary else Color.Black.copy(alpha = 0.2f),
                                    RoundedCornerShape(8.dp)
                                )
                                .clickable { cover = cs }
                        )
                    }
                }

                Text("Tamaño de papel / Pizarra", fontWeight = FontWeight.SemiBold, fontSize = 13.sp)
                FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    PaperSize.entries.forEach { ps ->
                        FilterChip(
                            selected = paperSize == ps,
                            onClick = { paperSize = ps },
                            label = {
                                Text(
                                    if (ps.isInfinite) "∞ ${ps.labelEs}" else ps.labelEs,
                                    fontSize = 12.sp,
                                    fontWeight = if (ps.isInfinite) FontWeight.Bold else FontWeight.Normal
                                )
                            }
                        )
                    }
                }
                Text(paperSize.subtitleEs, fontSize = 11.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)

                Text("Plantilla de papel", fontWeight = FontWeight.SemiBold, fontSize = 13.sp)
                FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    PaperTemplate.entries.forEach { tpl ->
                        FilterChip(
                            selected = template == tpl,
                            onClick = { template = tpl },
                            label = { Text(tpl.label, fontSize = 12.sp) }
                        )
                    }
                }

                Text("Tono del papel", fontWeight = FontWeight.SemiBold, fontSize = 13.sp)
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    PaperTone.entries.forEach { pt ->
                        FilterChip(
                            selected = tone == pt,
                            onClick = { tone = pt },
                            label = { Text(pt.label, fontSize = 12.sp) }
                        )
                    }
                }

                if (!paperSize.isInfinite && paperSize != PaperSize.SQUARE) {
                    Text("Orientación", fontWeight = FontWeight.SemiBold, fontSize = 13.sp)
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        PageOrientation.entries.forEach { o ->
                            FilterChip(
                                selected = orientation == o,
                                onClick = { orientation = o },
                                label = { Text(o.label, fontSize = 12.sp) }
                            )
                        }
                    }
                }

                Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.End) {
                    TextButton(onClick = onDismiss) { Text("Cancelar") }
                    Spacer(Modifier.width(8.dp))
                    Button(onClick = { onCreate(title.ifBlank { "Nuevo Cuaderno" }, cover, template, tone, orientation, paperSize) }) {
                        Text("Crear cuaderno")
                    }
                }
            }
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun AddPageDialog(
    defaultTemplate: PaperTemplate,
    defaultTone: PaperTone,
    defaultPaperSize: PaperSize = PaperSize.A4,
    defaultOrientation: PageOrientation = PageOrientation.PORTRAIT,
    onDismiss: () -> Unit,
    onAdd: (PaperTemplate, PaperTone, PaperSize, PageOrientation) -> Unit
) {
    var template by remember { mutableStateOf(defaultTemplate) }
    var tone by remember { mutableStateOf(defaultTone) }
    var paperSize by remember { mutableStateOf(defaultPaperSize) }
    var orientation by remember { mutableStateOf(defaultOrientation) }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Añadir nueva página") },
        text = {
            Column(modifier = Modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Text("Tamaño de papel", fontWeight = FontWeight.SemiBold, fontSize = 13.sp)
                FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    PaperSize.entries.forEach { ps ->
                        FilterChip(
                            selected = paperSize == ps,
                            onClick = { paperSize = ps },
                            label = { Text(if (ps.isInfinite) "∞ ${ps.labelEs}" else ps.labelEs, fontSize = 12.sp) }
                        )
                    }
                }
                if (!paperSize.isInfinite && paperSize != PaperSize.SQUARE) {
                    Text("Orientación", fontWeight = FontWeight.SemiBold, fontSize = 13.sp)
                    Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        PageOrientation.entries.forEach { o ->
                            FilterChip(selected = orientation == o, onClick = { orientation = o }, label = { Text(o.label) })
                        }
                    }
                }
                Text("Plantilla", fontWeight = FontWeight.SemiBold, fontSize = 13.sp)
                FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    PaperTemplate.entries.forEach { tpl ->
                        FilterChip(selected = template == tpl, onClick = { template = tpl }, label = { Text(tpl.label) })
                    }
                }
                Text("Tono", fontWeight = FontWeight.SemiBold, fontSize = 13.sp)
                Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    PaperTone.entries.forEach { pt ->
                        FilterChip(selected = tone == pt, onClick = { tone = pt }, label = { Text(pt.label) })
                    }
                }
            }
        },
        confirmButton = {
            Button(onClick = { onAdd(template, tone, paperSize, orientation); onDismiss() }) { Text("Añadir") }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text("Cancelar") } }
    )
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun PageSetupDialog(
    currentPage: NotePage,
    onApply: (PaperSize, PageOrientation, PaperTemplate, PaperTone) -> Unit,
    onDismiss: () -> Unit
) {
    val initialOrientation = if (currentPage.width > currentPage.height) PageOrientation.LANDSCAPE else PageOrientation.PORTRAIT
    var paperSize by remember(currentPage.id) { mutableStateOf(if (currentPage.isInfiniteBoard) PaperSize.INFINITE_BOARD else currentPage.paperSize) }
    var orientation by remember(currentPage.id) { mutableStateOf(initialOrientation) }
    var template by remember(currentPage.id) { mutableStateOf(currentPage.template) }
    var tone by remember(currentPage.id) { mutableStateOf(currentPage.tone) }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Tamaño y estilo de esta hoja") },
        text = {
            Column(modifier = Modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Text("Tamaño de papel / Pizarra sin final", fontWeight = FontWeight.SemiBold, fontSize = 13.sp)
                FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    PaperSize.entries.forEach { ps ->
                        FilterChip(
                            selected = paperSize == ps,
                            onClick = { paperSize = ps },
                            label = {
                                Text(
                                    if (ps.isInfinite) "∞ ${ps.labelEs}" else ps.labelEs,
                                    fontSize = 12.sp,
                                    fontWeight = if (ps.isInfinite) FontWeight.Bold else FontWeight.Normal
                                )
                            }
                        )
                    }
                }
                Text(paperSize.subtitleEs, fontSize = 11.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
                if (!paperSize.isInfinite && paperSize != PaperSize.SQUARE && currentPage.pdfPageIndex == null) {
                    Text("Orientación", fontWeight = FontWeight.SemiBold, fontSize = 13.sp)
                    Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        PageOrientation.entries.forEach { o ->
                            FilterChip(selected = orientation == o, onClick = { orientation = o }, label = { Text(o.label) })
                        }
                    }
                }
                Text("Plantilla", fontWeight = FontWeight.SemiBold, fontSize = 13.sp)
                FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    PaperTemplate.entries.forEach { tpl ->
                        FilterChip(selected = template == tpl, onClick = { template = tpl }, label = { Text(tpl.label) })
                    }
                }
                Text("Tono del papel", fontWeight = FontWeight.SemiBold, fontSize = 13.sp)
                Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    PaperTone.entries.forEach { pt ->
                        FilterChip(selected = tone == pt, onClick = { tone = pt }, label = { Text(pt.label) })
                    }
                }
            }
        },
        confirmButton = {
            Button(onClick = { onApply(paperSize, orientation, template, tone); onDismiss() }) { Text("Aplicar") }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text("Cancelar") } }
    )
}

@Composable
fun CreateFolderDialog(
    parentFolderPath: String? = null,
    onDismiss: () -> Unit,
    onCreate: (String, Long) -> Unit
) {
    var name by remember { mutableStateOf("") }
    var color by remember { mutableLongStateOf(0xFF2563EBL) }
    val palette = listOf(0xFF2563EBL, 0xFF10B981L, 0xFFF59E0BL, 0xFFEF4444L, 0xFF8B5CF6L, 0xFF06B6D4L)
    val isSubfolder = !parentFolderPath.isNullOrBlank()

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(if (isSubfolder) "Nueva Subcarpeta" else "Nueva Carpeta") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                if (isSubfolder) {
                    Surface(
                        color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.7f),
                        shape = RoundedCornerShape(10.dp),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Text(
                            "Dentro de: $parentFolderPath",
                            fontSize = 12.sp,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp)
                        )
                    }
                }
                OutlinedTextField(
                    value = name,
                    onValueChange = { name = it },
                    label = { Text(if (isSubfolder) "Nombre de la subcarpeta" else "Nombre de la carpeta") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )
                Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    palette.forEach { c ->
                        Box(
                            modifier = Modifier
                                .size(32.dp)
                                .clip(CircleShape)
                                .background(Color(c))
                                .border(if (color == c) 3.dp else 1.dp, if (color == c) Color.Black else Color.Transparent, CircleShape)
                                .clickable { color = c }
                        )
                    }
                }
            }
        },
        confirmButton = {
            Button(onClick = { onCreate(name.ifBlank { if (isSubfolder) "Subcarpeta" else "Carpeta" }, color); onDismiss() }) {
                Text("Crear")
            }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text("Cancelar") } }
    )
}

@Composable
fun MoveToFolderDialog(
    itemTitle: String,
    currentFolderId: String?,
    folderTree: List<Pair<FolderItem, Int>>,
    onSelectDestination: (String?) -> Unit,
    onDismiss: () -> Unit
) {
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Mover \"$itemTitle\"") },
        text = {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(340.dp)
                    .verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                val rootSelected = currentFolderId == null
                Surface(
                    shape = RoundedCornerShape(12.dp),
                    color = if (rootSelected) InkPrimary.copy(alpha = 0.14f) else MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.5f),
                    modifier = Modifier
                        .fillMaxWidth()
                        .clickable { onSelectDestination(null); onDismiss() }
                ) {
                    Row(
                        modifier = Modifier.padding(horizontal = 12.dp, vertical = 10.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Icon(Icons.Rounded.Home, contentDescription = null, tint = InkPrimary, modifier = Modifier.size(20.dp))
                        Spacer(Modifier.width(10.dp))
                        Text("Mis Cuadernos (Raíz)", fontWeight = if (rootSelected) FontWeight.Bold else FontWeight.Medium, modifier = Modifier.weight(1f))
                        if (rootSelected) {
                            Icon(Icons.Rounded.Check, contentDescription = null, tint = InkPrimary, modifier = Modifier.size(18.dp))
                        }
                    }
                }
                folderTree.forEach { (folder, depth) ->
                    val selected = folder.id == currentFolderId
                    Surface(
                        shape = RoundedCornerShape(12.dp),
                        color = if (selected) InkPrimary.copy(alpha = 0.14f) else MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.35f),
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(start = (depth.coerceAtMost(5) * 18).dp)
                            .clickable { onSelectDestination(folder.id); onDismiss() }
                    ) {
                        Row(
                            modifier = Modifier.padding(horizontal = 12.dp, vertical = 10.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Icon(Icons.Rounded.Folder, contentDescription = null, tint = Color(folder.colorHex), modifier = Modifier.size(20.dp))
                            Spacer(Modifier.width(10.dp))
                            Text(folder.name, fontWeight = if (selected) FontWeight.Bold else FontWeight.Normal, modifier = Modifier.weight(1f))
                            if (selected) {
                                Icon(Icons.Rounded.Check, contentDescription = null, tint = InkPrimary, modifier = Modifier.size(18.dp))
                            }
                        }
                    }
                }
            }
        },
        confirmButton = { TextButton(onClick = onDismiss) { Text("Cancelar") } }
    )
}

@Composable
fun PageThumbnailsDialog(
    pages: List<NotePage>,
    currentIndex: Int,
    onDismiss: () -> Unit,
    onSelectPage: (Int) -> Unit,
    onDuplicatePage: (Int) -> Unit,
    onDeletePage: (Int) -> Unit,
    onAddPage: () -> Unit
) {
    Dialog(onDismissRequest = onDismiss) {
        Surface(shape = RoundedCornerShape(22.dp), color = MaterialTheme.colorScheme.surface, modifier = Modifier.width(680.dp).height(520.dp)) {
            Column(modifier = Modifier.padding(20.dp)) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Text("Páginas del cuaderno (${pages.size})", fontWeight = FontWeight.Bold, fontSize = 18.sp)
                    Row {
                        OutlinedButton(onClick = { onAddPage(); onDismiss() }) {
                            Icon(Icons.Rounded.Add, contentDescription = null, modifier = Modifier.size(16.dp))
                            Spacer(Modifier.width(4.dp))
                            Text("Añadir")
                        }
                        IconButton(onClick = onDismiss) { Icon(Icons.Rounded.Close, contentDescription = "Cerrar") }
                    }
                }
                Spacer(Modifier.height(12.dp))
                LazyVerticalGrid(
                    columns = GridCells.Adaptive(minSize = 130.dp),
                    horizontalArrangement = Arrangement.spacedBy(12.dp),
                    verticalArrangement = Arrangement.spacedBy(12.dp),
                    modifier = Modifier.weight(1f)
                ) {
                    itemsIndexed(pages, key = { _, p -> p.id }) { idx, page ->
                        val isCurrent = idx == currentIndex
                        Column(
                            horizontalAlignment = Alignment.CenterHorizontally,
                            modifier = Modifier
                                .clip(RoundedCornerShape(12.dp))
                                .border(
                                    if (isCurrent) 2.5.dp else 1.dp,
                                    if (isCurrent) InkPrimary else MaterialTheme.colorScheme.outline,
                                    RoundedCornerShape(12.dp)
                                )
                                .clickable { onSelectPage(idx); onDismiss() }
                                .padding(8.dp)
                        ) {
                            Box(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .aspectRatio(0.74f)
                                    .clip(RoundedCornerShape(6.dp))
                                    .background(Color(page.tone.backgroundHex))
                                    .border(1.dp, Color.Black.copy(alpha = 0.08f), RoundedCornerShape(6.dp)),
                                contentAlignment = Alignment.Center
                            ) {
                                Text(
                                    when {
                                        page.pdfPageIndex != null -> "PDF ${page.pdfPageIndex + 1}"
                                        page.isInfiniteBoard || page.paperSize.isInfinite -> "Pizarra ∞"
                                        else -> "${page.paperSize.labelEs} · ${page.template.label}"
                                    },
                                    fontSize = 11.sp,
                                    color = Color(page.tone.defaultInkHex).copy(alpha = 0.65f)
                                )
                            }
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.SpaceBetween,
                                modifier = Modifier.fillMaxWidth()
                            ) {
                                Text("Pág. ${idx + 1}", fontSize = 12.sp, fontWeight = FontWeight.SemiBold)
                                Row {
                                    IconButton(onClick = { onDuplicatePage(idx) }, modifier = Modifier.size(26.dp)) {
                                        Icon(Icons.Rounded.ContentCopy, contentDescription = "Duplicar", modifier = Modifier.size(14.dp))
                                    }
                                    IconButton(onClick = { onDeletePage(idx) }, modifier = Modifier.size(26.dp)) {
                                        Icon(Icons.Rounded.Delete, contentDescription = "Borrar", modifier = Modifier.size(14.dp))
                                    }
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
fun TextBoxEditDialog(
    initialX: Float,
    initialY: Float,
    existing: TextBoxElement?,
    defaultColor: Long,
    onDismiss: () -> Unit,
    onSave: (TextBoxElement, Boolean) -> Unit,
    onDelete: (String) -> Unit
) {
    var text by remember { mutableStateOf(existing?.text ?: "") }
    var fontSize by remember { mutableIntStateOf((existing?.fontSizeSp ?: 22f).toInt()) }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(if (existing == null) "Nuevo cuadro de texto" else "Editar texto") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                OutlinedTextField(
                    value = text,
                    onValueChange = { text = it },
                    label = { Text("Escribe tu nota…") },
                    minLines = 3,
                    maxLines = 8,
                    modifier = Modifier.fillMaxWidth()
                )
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text("Tamaño:", fontSize = 13.sp)
                    listOf(16, 20, 24, 32).forEach { sz ->
                        FilterChip(selected = fontSize == sz, onClick = { fontSize = sz }, label = { Text("$sz") })
                    }
                }
            }
        },
        confirmButton = {
            Button(
                onClick = {
                    val tb = existing?.copy(text = text, fontSizeSp = fontSize.toFloat()) ?: TextBoxElement(
                        x = initialX,
                        y = initialY,
                        text = text,
                        fontSizeSp = fontSize.toFloat(),
                        colorArgb = defaultColor
                    )
                    if (text.isNotBlank()) onSave(tb, existing == null)
                    onDismiss()
                }
            ) { Text("Guardar") }
        },
        dismissButton = {
            Row {
                if (existing != null) {
                    TextButton(onClick = { onDelete(existing.id); onDismiss() }) { Text("Eliminar", color = Color(0xFFDC2626)) }
                }
                TextButton(onClick = onDismiss) { Text("Cancelar") }
            }
        }
    )
}

@Composable
fun PhotoActionDialog(
    photo: PhotoElement,
    onDismiss: () -> Unit,
    onFocusPhotoForZoom950: () -> Unit,
    onScaleLarger: () -> Unit,
    onScaleSmaller: () -> Unit,
    onRotate90: () -> Unit,
    onDelete: () -> Unit
) {
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Opciones de foto / captura") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Text(
                    "Pulsa \"Enfocar foto\" para calibrar el 100% sobre el tamaño total de esta foto y escribir con zoom hasta exactamente 950%.",
                    fontSize = 13.sp
                )
                Button(onClick = { onFocusPhotoForZoom950(); onDismiss() }, modifier = Modifier.fillMaxWidth()) {
                    Icon(Icons.Rounded.ZoomIn, contentDescription = null, modifier = Modifier.size(18.dp))
                    Spacer(Modifier.width(6.dp))
                    Text("Enfocar foto (Zoom 100%–950%)")
                }
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxWidth()) {
                    OutlinedButton(onClick = { onScaleSmaller(); onDismiss() }, modifier = Modifier.weight(1f)) {
                        Text("- Tamaño")
                    }
                    OutlinedButton(onClick = { onScaleLarger(); onDismiss() }, modifier = Modifier.weight(1f)) {
                        Text("+ Tamaño")
                    }
                }
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxWidth()) {
                    OutlinedButton(onClick = { onRotate90(); onDismiss() }, modifier = Modifier.weight(1f)) {
                        Icon(Icons.Rounded.RotateRight, contentDescription = null, modifier = Modifier.size(16.dp))
                        Spacer(Modifier.width(4.dp))
                        Text("Girar 90°")
                    }
                    OutlinedButton(onClick = { onDelete(); onDismiss() }, modifier = Modifier.weight(1f)) {
                        Icon(Icons.Rounded.Delete, contentDescription = null, modifier = Modifier.size(16.dp))
                        Spacer(Modifier.width(4.dp))
                        Text("Eliminar")
                    }
                }
            }
        },
        confirmButton = { TextButton(onClick = onDismiss) { Text("Cerrar") } }
    )
}

@Composable
fun RegionCaptureResultDialog(
    capture: PendingRegionCapture,
    onDismiss: () -> Unit,
    onInsertCurrentPage: () -> Unit,
    onInsertNewPage: () -> Unit,
    onSaveToGallery: () -> Unit,
    onSaveToChosenFolder: () -> Unit
) {
    val preview = remember(capture.jpegBytes) {
        BitmapFactory.decodeByteArray(capture.jpegBytes, 0, capture.jpegBytes.size)?.asImageBitmap()
    }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Captura lista") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp), horizontalAlignment = Alignment.CenterHorizontally) {
                if (preview != null) {
                    Image(
                        bitmap = preview,
                        contentDescription = "Vista previa de captura",
                        contentScale = ContentScale.Fit,
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(180.dp)
                            .clip(RoundedCornerShape(12.dp))
                            .border(1.dp, MaterialTheme.colorScheme.outline, RoundedCornerShape(12.dp))
                    )
                }
                Button(onClick = onInsertCurrentPage, modifier = Modifier.fillMaxWidth()) {
                    Text("Insertar captura en esta página")
                }
                OutlinedButton(onClick = onInsertNewPage, modifier = Modifier.fillMaxWidth()) {
                    Text("Insertar en una nueva página")
                }
                HorizontalDivider()
                OutlinedButton(onClick = onSaveToGallery, modifier = Modifier.fillMaxWidth()) {
                    Text("Guardar en Galería (Imágenes/InkNotes)")
                }
                OutlinedButton(onClick = onSaveToChosenFolder, modifier = Modifier.fillMaxWidth()) {
                    Text("Elegir carpeta donde guardar…")
                }
            }
        },
        confirmButton = { TextButton(onClick = onDismiss) { Text("Cerrar") } }
    )
}
