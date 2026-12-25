package com.inknotes.tablet.ui.dialogs

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.AccountCircle
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.CloudDone
import androidx.compose.material.icons.rounded.Description
import androidx.compose.material.icons.rounded.ExpandLess
import androidx.compose.material.icons.rounded.ExpandMore
import androidx.compose.material.icons.rounded.FolderOpen
import androidx.compose.material.icons.rounded.Logout
import androidx.compose.material.icons.rounded.OpenInBrowser
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material.icons.rounded.Sync
import androidx.compose.material.icons.rounded.TableChart
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalUriHandler
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import com.inknotes.tablet.model.NotebookMeta
import com.inknotes.tablet.notion.NotionTarget
import com.inknotes.tablet.ui.UiState
import com.inknotes.tablet.ui.theme.InkPrimary
import com.inknotes.tablet.ui.theme.InkSuccess

@Composable
fun GoogleAccountDialog(
    state: UiState,
    apkSha1: String,
    packageName: String,
    onDismiss: () -> Unit,
    onSignInWithGoogle: () -> Unit,
    onSignOutGoogle: () -> Unit,
    onLinkDriveFolder: () -> Unit,
    onOpenAdvancedSettings: () -> Unit
) {
    var showAdvanced by remember { mutableStateOf(false) }

    Dialog(onDismissRequest = onDismiss) {
        Surface(
            shape = RoundedCornerShape(24.dp),
            color = MaterialTheme.colorScheme.surface,
            modifier = Modifier.width(500.dp)
        ) {
            Column(
                modifier = Modifier.padding(24.dp).verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(14.dp)
            ) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Icon(Icons.Rounded.AccountCircle, contentDescription = null, tint = InkPrimary, modifier = Modifier.size(30.dp))
                    Spacer(Modifier.width(10.dp))
                    Column {
                        Text("Cuenta Google", fontWeight = FontWeight.Bold, fontSize = 20.sp)
                        Text(
                            "Un solo inicio de sesión para IA Gemini y Google Drive",
                            fontSize = 12.sp,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }

                if (state.settings.isGoogleSignedIn) {
                    Surface(
                        color = Color(0xFFECFDF5),
                        shape = RoundedCornerShape(16.dp),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                Icon(Icons.Rounded.CheckCircle, contentDescription = null, tint = InkSuccess)
                                Spacer(Modifier.width(8.dp))
                                Column {
                                    Text(
                                        state.settings.googleAccountName.ifBlank { "Sesión activa" },
                                        fontWeight = FontWeight.Bold,
                                        color = Color(0xFF065F46)
                                    )
                                    Text(state.settings.googleAccountEmail, fontSize = 12.sp, color = Color(0xFF047857))
                                }
                            }
                            Text(
                                "✓ Google Drive (permiso mínimo drive.file: solo tus cuadernos de InkNotes)\n" +
                                    "✓ IA Gemini para resumir PDFs sin copiar claves manualmente",
                                fontSize = 12.sp,
                                color = Color(0xFF065F46)
                            )
                            OutlinedButton(
                                onClick = onSignOutGoogle,
                                colors = ButtonDefaults.outlinedButtonColors(contentColor = Color(0xFFDC2626))
                            ) {
                                Icon(Icons.Rounded.Logout, contentDescription = null, modifier = Modifier.size(16.dp))
                                Spacer(Modifier.width(6.dp))
                                Text("Cerrar sesión y revocar acceso")
                            }
                        }
                    }
                } else {
                    Surface(
                        color = Color(0xFFEEF2FF),
                        shape = RoundedCornerShape(16.dp),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                            Text(
                                "Inicia sesión con Google para que cualquier usuario pueda guardar sus cuadernos en Drive y usar la IA Gemini en 1 toque, sin configurar claves técnicas.",
                                fontSize = 13.sp,
                                color = Color(0xFF1E3A8A)
                            )
                            Text(
                                "Privacidad: InkNotes pide únicamente el permiso drive.file (no puede leer el resto de archivos de tu Drive).",
                                fontSize = 11.sp,
                                color = Color(0xFF3730A3)
                            )
                            Button(
                                onClick = {
                                    onDismiss()
                                    onSignInWithGoogle()
                                },
                                modifier = Modifier.fillMaxWidth()
                            ) {
                                Icon(Icons.Rounded.AccountCircle, contentDescription = null, modifier = Modifier.size(18.dp))
                                Spacer(Modifier.width(8.dp))
                                Text("Iniciar sesión con Google", fontWeight = FontWeight.Bold)
                            }
                        }
                    }
                }

                // Expandable Advanced / Admin options
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(10.dp))
                        .clickable { showAdvanced = !showAdvanced }
                        .padding(vertical = 6.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Text("Opciones avanzadas (carpeta directa, API Key, SHA-1)", fontSize = 13.sp, fontWeight = FontWeight.Medium)
                    Icon(if (showAdvanced) Icons.Rounded.ExpandLess else Icons.Rounded.ExpandMore, contentDescription = null)
                }

                AnimatedVisibility(visible = showAdvanced) {
                    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        OutlinedButton(onClick = onLinkDriveFolder, modifier = Modifier.fillMaxWidth()) {
                            Icon(Icons.Rounded.FolderOpen, contentDescription = null, modifier = Modifier.size(16.dp))
                            Spacer(Modifier.width(6.dp))
                            Text(
                                state.settings.driveLinkedFolderName.ifBlank { "Vincular carpeta directa de Google Drive (SAF)" }
                            )
                        }
                        OutlinedButton(
                            onClick = { onDismiss(); onOpenAdvancedSettings() },
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Text("Abrir Ajustes avanzados (API Key / Token manual)")
                        }
                        Surface(
                            color = MaterialTheme.colorScheme.surfaceVariant,
                            shape = RoundedCornerShape(10.dp),
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Column(modifier = Modifier.padding(10.dp), verticalArrangement = Arrangement.spacedBy(3.dp)) {
                                Text("Info para registro OAuth en Google Cloud (Admin):", fontSize = 11.sp, fontWeight = FontWeight.Bold)
                                Text("Paquete: $packageName", fontSize = 11.sp)
                                Text("SHA-1: $apkSha1", fontSize = 10.sp)
                            }
                        }
                    }
                }

                Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.End) {
                    TextButton(onClick = onDismiss) { Text("Cerrar") }
                }
            }
        }
    }
}

@Composable
fun NotionLibraryPane(
    modifier: Modifier,
    state: UiState,
    onUpdateNotionConfig: (enabled: Boolean, token: String, autoSyncDefault: Boolean) -> Unit,
    onVerifyAndLoadTargets: (String) -> Unit,
    onSelectTarget: (NotionTarget) -> Unit,
    onDisconnectNotion: () -> Unit,
    onToggleNotebookAutoSync: (NotebookMeta) -> Unit,
    onSyncNotebookNow: (NotebookMeta) -> Unit
) {
    val uriHandler = LocalUriHandler.current
    var tokenInput by remember(state.settings.notionToken) { mutableStateOf(state.settings.notionToken) }
    var enabled by remember(state.settings.notionSyncEnabled) { mutableStateOf(state.settings.notionSyncEnabled) }
    var autoDefault by remember(state.settings.notionAutoSyncDefault) { mutableStateOf(state.settings.notionAutoSyncDefault) }

    Column(
        modifier = modifier
            .padding(24.dp)
            .verticalScroll(rememberScrollState()),
        verticalArrangement = Arrangement.spacedBy(16.dp)
    ) {
        // Header Opt-in card
        Card(
            colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
            shape = RoundedCornerShape(18.dp),
            modifier = Modifier.fillMaxWidth()
        ) {
            Column(modifier = Modifier.padding(20.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Column(Modifier.weight(1f)) {
                        Text("Vinculación opcional con Notion", fontWeight = FontWeight.Bold, fontSize = 18.sp)
                        Text(
                            "Tus apuntes solo se guardan en Notion si tú activas esta opción, conectas tu cuenta y eliges qué cuadernos sincronizar.",
                            fontSize = 13.sp,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                    Switch(
                        checked = enabled,
                        onCheckedChange = { next ->
                            enabled = next
                            onUpdateNotionConfig(next, tokenInput, autoDefault)
                        }
                    )
                }

                if (enabled) {
                    HorizontalDivider()
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        OutlinedTextField(
                            value = tokenInput,
                            onValueChange = { tokenInput = it },
                            label = { Text("Token de integración de Notion (ntn_... / secret_...)") },
                            visualTransformation = PasswordVisualTransformation(),
                            singleLine = true,
                            modifier = Modifier.weight(1f)
                        )
                        OutlinedButton(onClick = {
                            uriHandler.openUri("https://www.notion.so/profile/integrations")
                        }) {
                            Icon(Icons.Rounded.OpenInBrowser, contentDescription = null, modifier = Modifier.size(16.dp))
                            Spacer(Modifier.width(4.dp))
                            Text("Crear token")
                        }
                    }

                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        Button(
                            onClick = {
                                onUpdateNotionConfig(true, tokenInput, autoDefault)
                                onVerifyAndLoadTargets(tokenInput)
                            },
                            enabled = tokenInput.isNotBlank() && !state.isSyncingNotion
                        ) {
                            Icon(Icons.Rounded.Refresh, contentDescription = null, modifier = Modifier.size(16.dp))
                            Spacer(Modifier.width(6.dp))
                            Text("Conectar y cargar destinos")
                        }
                        if (state.settings.notionToken.isNotBlank()) {
                            OutlinedButton(onClick = onDisconnectNotion) {
                                Text("Desconectar")
                            }
                        }
                    }

                    if (state.settings.notionWorkspaceName.isNotBlank()) {
                        Text(
                            "✓ Conectado a: ${state.settings.notionWorkspaceName}",
                            color = InkSuccess,
                            fontWeight = FontWeight.SemiBold,
                            fontSize = 13.sp
                        )
                    }

                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Column(Modifier.weight(1f)) {
                            Text("Auto-sincronizar cuadernos nuevos marcados", fontWeight = FontWeight.Medium, fontSize = 13.sp)
                            Text(
                                "Si está apagado, solo se subirá a Notion cuando pulses \"Enviar a Notion\".",
                                fontSize = 11.sp,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                        Switch(
                            checked = autoDefault,
                            onCheckedChange = { next ->
                                autoDefault = next
                                onUpdateNotionConfig(enabled, tokenInput, next)
                            }
                        )
                    }
                }

                if (state.isSyncingNotion) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        CircularProgressIndicator(modifier = Modifier.size(18.dp), strokeWidth = 2.dp)
                        Spacer(Modifier.width(8.dp))
                        Text("Conectando con Notion…", fontSize = 12.sp)
                    }
                }
                state.notionStatusMessage?.let {
                    Text(it, fontSize = 12.sp, color = InkPrimary, fontWeight = FontWeight.Medium)
                }
            }
        }

        // Destination Picker (Pages or Databases shared with the Notion integration)
        if (enabled && state.settings.notionToken.isNotBlank()) {
            Card(
                colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
                shape = RoundedCornerShape(18.dp),
                modifier = Modifier.fillMaxWidth()
            ) {
                Column(modifier = Modifier.padding(20.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    Text("2. Página o Base de Datos destino", fontWeight = FontWeight.Bold, fontSize = 16.sp)
                    Text(
                        if (state.settings.notionTargetTitle.isNotBlank())
                            "Destino actual: ${state.settings.notionTargetTitle} (${if (state.settings.notionTargetIsDatabase) "Base de datos" else "Página"})"
                        else "Recuerda compartir tu página o base de datos con la integración en Notion y pulsa \"Conectar y cargar destinos\".",
                        fontSize = 12.sp,
                        color = if (state.settings.notionTargetTitle.isNotBlank()) InkSuccess else MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    if (state.notionTargets.isNotEmpty()) {
                        Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                            state.notionTargets.forEach { target ->
                                val selected = target.id == state.settings.notionTargetId
                                Surface(
                                    shape = RoundedCornerShape(12.dp),
                                    color = if (selected) InkPrimary.copy(alpha = 0.12f) else MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.55f),
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .border(
                                            if (selected) 1.5.dp else 0.dp,
                                            if (selected) InkPrimary else Color.Transparent,
                                            RoundedCornerShape(12.dp)
                                        )
                                        .clickable { onSelectTarget(target) }
                                ) {
                                    Row(
                                        modifier = Modifier.padding(12.dp),
                                        verticalAlignment = Alignment.CenterVertically
                                    ) {
                                        Icon(
                                            if (target.isDatabase) Icons.Rounded.TableChart else Icons.Rounded.Description,
                                            contentDescription = null,
                                            tint = if (selected) InkPrimary else Color(0xFF475569),
                                            modifier = Modifier.size(20.dp)
                                        )
                                        Spacer(Modifier.width(10.dp))
                                        Column(Modifier.weight(1f)) {
                                            Text(target.title, fontWeight = FontWeight.Medium, maxLines = 1, overflow = TextOverflow.Ellipsis)
                                            Text(
                                                if (target.isDatabase) "Base de datos" else "Página",
                                                fontSize = 11.sp,
                                                color = MaterialTheme.colorScheme.onSurfaceVariant
                                            )
                                        }
                                        if (selected) {
                                            Icon(Icons.Rounded.CheckCircle, contentDescription = "Seleccionado", tint = InkPrimary)
                                        }
                                    }
                                }
                            }
                        }
                    }
                }
            }

            // Per-notebook opt-in sync list
            Card(
                colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
                shape = RoundedCornerShape(18.dp),
                modifier = Modifier.fillMaxWidth()
            ) {
                Column(modifier = Modifier.padding(20.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text("3. Elige qué cuadernos guardar en Notion", fontWeight = FontWeight.Bold, fontSize = 16.sp)
                    state.library.notebooks.forEach { nb ->
                        Surface(
                            shape = RoundedCornerShape(12.dp),
                            color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.5f),
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Row(
                                modifier = Modifier.padding(12.dp),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Box(
                                    modifier = Modifier.size(34.dp).clip(CircleShape).background(Color(nb.coverStyle.primaryHex)),
                                    contentAlignment = Alignment.Center
                                ) {
                                    if (nb.notionPageId != null) {
                                        Icon(Icons.Rounded.CloudDone, contentDescription = null, tint = Color.White, modifier = Modifier.size(18.dp))
                                    }
                                }
                                Spacer(Modifier.width(12.dp))
                                Column(Modifier.weight(1f)) {
                                    Text(nb.title, fontWeight = FontWeight.SemiBold, maxLines = 1, overflow = TextOverflow.Ellipsis)
                                    Text(
                                        if (nb.notionAutoSync) "Auto-sync Notion activo" else "Solo envío manual",
                                        fontSize = 11.sp,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant
                                    )
                                }
                                Switch(
                                    checked = nb.notionAutoSync,
                                    onCheckedChange = { onToggleNotebookAutoSync(nb) }
                                )
                                Spacer(Modifier.width(6.dp))
                                OutlinedButton(
                                    onClick = { onSyncNotebookNow(nb) },
                                    enabled = state.settings.notionTargetId.isNotBlank() && !state.isSyncingNotion
                                ) {
                                    Icon(Icons.Rounded.Sync, contentDescription = null, modifier = Modifier.size(15.dp))
                                    Spacer(Modifier.width(4.dp))
                                    Text("Enviar", fontSize = 12.sp)
                                }
                                nb.notionPageUrl?.takeIf { it.isNotBlank() }?.let { url ->
                                    Spacer(Modifier.width(4.dp))
                                    TextButton(onClick = { uriHandler.openUri(url) }) {
                                        Text("Abrir", fontSize = 12.sp)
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
