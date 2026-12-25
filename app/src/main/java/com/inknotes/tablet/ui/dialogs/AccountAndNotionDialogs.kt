package com.inknotes.tablet.ui.dialogs

import android.annotation.SuppressLint
import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.graphics.Bitmap
import android.webkit.WebResourceRequest
import android.webkit.WebView
import android.webkit.WebViewClient
import androidx.compose.animation.AnimatedVisibility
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
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.AccountCircle
import androidx.compose.material.icons.rounded.AutoAwesome
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.CloudDone
import androidx.compose.material.icons.rounded.ContentCopy
import androidx.compose.material.icons.rounded.ContentPaste
import androidx.compose.material.icons.rounded.Description
import androidx.compose.material.icons.rounded.ExpandLess
import androidx.compose.material.icons.rounded.ExpandMore
import androidx.compose.material.icons.rounded.FolderOpen
import androidx.compose.material.icons.rounded.Login
import androidx.compose.material.icons.rounded.Logout
import androidx.compose.material.icons.rounded.OpenInBrowser
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material.icons.rounded.SwapHoriz
import androidx.compose.material.icons.rounded.Sync
import androidx.compose.material.icons.rounded.TableChart
import androidx.compose.material.icons.rounded.Web
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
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
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalUriHandler
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import com.inknotes.tablet.auth.OAuthPkceHelper
import com.inknotes.tablet.model.NotebookMeta
import com.inknotes.tablet.notion.NotionTarget
import com.inknotes.tablet.ui.NotionInAppAuthRequest
import com.inknotes.tablet.ui.UiState
import com.inknotes.tablet.ui.theme.InkPrimary
import com.inknotes.tablet.ui.theme.InkSuccess

private fun copyToClipboard(context: Context, label: String, text: String) {
    val cm = context.getSystemService(Context.CLIPBOARD_SERVICE) as? ClipboardManager ?: return
    cm.setPrimaryClip(ClipData.newPlainText(label, text))
}

private fun readClipboardText(context: Context): String {
    val cm = context.getSystemService(Context.CLIPBOARD_SERVICE) as? ClipboardManager ?: return ""
    val item = cm.primaryClip?.getItemAt(0) ?: return ""
    return item.coerceToText(context)?.toString()?.trim().orEmpty()
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun GoogleAccountDialog(
    state: UiState,
    apkSha1: String,
    packageName: String,
    onDismiss: () -> Unit,
    onSignInWithGoogle: () -> Unit,
    onChangeDeviceGoogleAccount: () -> Unit,
    onStartGooglePkceOAuth: (clientId: String, clientSecret: String) -> Unit,
    onSaveQuickGeminiKey: (String) -> Unit,
    onSignOutGoogle: () -> Unit,
    onLinkDriveFolder: () -> Unit,
    onOpenAdvancedSettings: () -> Unit
) {
    val context = LocalContext.current
    val uriHandler = LocalUriHandler.current
    var showAdvanced by remember { mutableStateOf(false) }
    var copiedFeedback by remember { mutableStateOf<String?>(null) }
    var pkceClientId by remember(state.settings.driveOAuthClientId) {
        mutableStateOf(state.settings.driveOAuthClientId)
    }
    var pkceClientSecret by remember(state.settings.driveOAuthClientSecret) {
        mutableStateOf(state.settings.driveOAuthClientSecret)
    }

    Dialog(onDismissRequest = onDismiss) {
        Surface(
            shape = RoundedCornerShape(24.dp),
            color = MaterialTheme.colorScheme.surface,
            modifier = Modifier.width(540.dp)
        ) {
            Column(
                modifier = Modifier
                    .padding(24.dp)
                    .verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(14.dp)
            ) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Icon(
                        Icons.Rounded.AccountCircle,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.primary,
                        modifier = Modifier.size(32.dp)
                    )
                    Spacer(Modifier.width(10.dp))
                    Column {
                        Text("Cuenta Google", fontWeight = FontWeight.Bold, fontSize = 20.sp)
                        Text(
                            "Conecta tu cuenta para Google Drive e IA Gemini sin bloqueos",
                            fontSize = 12.sp,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }

                if (state.isAuthenticatingGoogle) {
                    Surface(
                        color = MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.55f),
                        shape = RoundedCornerShape(14.dp),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Row(
                            modifier = Modifier.padding(14.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            CircularProgressIndicator(modifier = Modifier.size(20.dp), strokeWidth = 2.dp)
                            Spacer(Modifier.width(12.dp))
                            Text(
                                "Esperando confirmación en tu navegador…",
                                fontSize = 13.sp,
                                fontWeight = FontWeight.Medium
                            )
                        }
                    }
                }

                if (state.settings.isGoogleSignedIn) {
                    val modeLabel = when (state.settings.googleAuthMode) {
                        "OAUTH_PKCE" -> "Sesión OAuth 2.0 en navegador"
                        "PLAY_SERVICES" -> "Sesión Google Play Services"
                        else -> "Cuenta Google del dispositivo"
                    }
                    Surface(
                        color = InkSuccess.copy(alpha = 0.14f),
                        shape = RoundedCornerShape(16.dp),
                        modifier = Modifier
                            .fillMaxWidth()
                            .border(1.dp, InkSuccess.copy(alpha = 0.4f), RoundedCornerShape(16.dp))
                    ) {
                        Column(
                            modifier = Modifier.padding(16.dp),
                            verticalArrangement = Arrangement.spacedBy(10.dp)
                        ) {
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                Icon(Icons.Rounded.CheckCircle, contentDescription = null, tint = InkSuccess)
                                Spacer(Modifier.width(8.dp))
                                Column(Modifier.weight(1f)) {
                                    Text(
                                        state.settings.googleAccountName.ifBlank { "Sesión activa" },
                                        fontWeight = FontWeight.Bold,
                                        color = MaterialTheme.colorScheme.onSurface
                                    )
                                    Text(
                                        state.settings.googleAccountEmail,
                                        fontSize = 12.sp,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant
                                    )
                                    Text(
                                        modeLabel,
                                        fontSize = 11.sp,
                                        color = InkSuccess,
                                        fontWeight = FontWeight.SemiBold
                                    )
                                }
                            }

                            HorizontalDivider(color = InkSuccess.copy(alpha = 0.25f))

                            // Google Drive readiness
                            val driveReady = state.settings.hasDriveDirectFolder || state.settings.hasDriveCloudOAuth
                            Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                                Text(
                                    if (driveReady) {
                                        val where = if (state.settings.hasDriveCloudOAuth) {
                                            "Nube OAuth (\"InkNotes Cuadernos\")"
                                        } else {
                                            "Carpeta directa: ${state.settings.driveLinkedFolderName}"
                                        }
                                        "✓ Google Drive listo · $where"
                                    } else {
                                        "• Paso opcional para Drive: vincula tu carpeta de Google Drive (0 claves)."
                                    },
                                    fontSize = 12.sp,
                                    fontWeight = FontWeight.Medium,
                                    color = if (driveReady) InkSuccess else MaterialTheme.colorScheme.onSurface
                                )
                                if (!driveReady) {
                                    Button(
                                        onClick = onLinkDriveFolder,
                                        modifier = Modifier.fillMaxWidth()
                                    ) {
                                        Icon(Icons.Rounded.FolderOpen, contentDescription = null, modifier = Modifier.size(16.dp))
                                        Spacer(Modifier.width(6.dp))
                                        Text("Elegir carpeta en mi Google Drive (sin claves)")
                                    }
                                }
                            }

                            // Gemini AI readiness
                            val aiReady = state.settings.hasAiCredentials
                            Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                                Text(
                                    if (aiReady) {
                                        "✓ IA Gemini lista para resumir tus PDFs"
                                    } else {
                                        "• Activa IA Gemini gratis en 2 toques (Google AI Studio):"
                                    },
                                    fontSize = 12.sp,
                                    fontWeight = FontWeight.Medium,
                                    color = if (aiReady) InkSuccess else MaterialTheme.colorScheme.onSurface
                                )
                                if (!aiReady) {
                                    FlowRow(
                                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                                        verticalArrangement = Arrangement.spacedBy(6.dp)
                                    ) {
                                        OutlinedButton(
                                            onClick = { uriHandler.openUri("https://aistudio.google.com/apikey") }
                                        ) {
                                            Icon(Icons.Rounded.OpenInBrowser, contentDescription = null, modifier = Modifier.size(16.dp))
                                            Spacer(Modifier.width(6.dp))
                                            Text("1. Abrir AI Studio", fontSize = 12.sp)
                                        }
                                        Button(
                                            onClick = {
                                                val clip = readClipboardText(context)
                                                onSaveQuickGeminiKey(clip)
                                            }
                                        ) {
                                            Icon(Icons.Rounded.ContentPaste, contentDescription = null, modifier = Modifier.size(16.dp))
                                            Spacer(Modifier.width(6.dp))
                                            Text("2. Pegar clave copiada", fontSize = 12.sp)
                                        }
                                    }
                                }
                            }

                            Row(
                                horizontalArrangement = Arrangement.spacedBy(8.dp),
                                modifier = Modifier.fillMaxWidth()
                            ) {
                                OutlinedButton(
                                    onClick = {
                                        onDismiss()
                                        onChangeDeviceGoogleAccount()
                                    },
                                    modifier = Modifier.weight(1f)
                                ) {
                                    Icon(Icons.Rounded.SwapHoriz, contentDescription = null, modifier = Modifier.size(16.dp))
                                    Spacer(Modifier.width(4.dp))
                                    Text("Cambiar cuenta", fontSize = 12.sp)
                                }
                                OutlinedButton(
                                    onClick = onSignOutGoogle,
                                    colors = ButtonDefaults.outlinedButtonColors(contentColor = Color(0xFFDC2626))
                                ) {
                                    Icon(Icons.Rounded.Logout, contentDescription = null, modifier = Modifier.size(16.dp))
                                    Spacer(Modifier.width(4.dp))
                                    Text("Cerrar sesión", fontSize = 12.sp)
                                }
                            }
                        }
                    }
                } else {
                    Surface(
                        color = MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.55f),
                        shape = RoundedCornerShape(16.dp),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Column(
                            modifier = Modifier.padding(16.dp),
                            verticalArrangement = Arrangement.spacedBy(10.dp)
                        ) {
                            Text(
                                "Conecta tu cuenta Google del dispositivo al instante (sin errores de configuración) o usa OAuth 2.0 en navegador para sincronización en la nube.",
                                fontSize = 13.sp,
                                color = MaterialTheme.colorScheme.onSurface
                            )
                            Text(
                                "Privacidad: InkNotes solo accede a los archivos creados por la app y a la carpeta que tú elijas.",
                                fontSize = 11.sp,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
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

                // Expandable Advanced OAuth 2.0 PKCE / Google Cloud options
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(10.dp))
                        .clickable { showAdvanced = !showAdvanced }
                        .padding(vertical = 6.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Text(
                        "Opciones avanzadas (Inicio OAuth 2.0 en navegador / Google Cloud)",
                        fontSize = 12.sp,
                        fontWeight = FontWeight.Medium,
                        modifier = Modifier.weight(1f)
                    )
                    Icon(
                        if (showAdvanced) Icons.Rounded.ExpandLess else Icons.Rounded.ExpandMore,
                        contentDescription = null
                    )
                }

                AnimatedVisibility(visible = showAdvanced) {
                    Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                        Surface(
                            color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.65f),
                            shape = RoundedCornerShape(12.dp),
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Column(
                                modifier = Modifier.padding(12.dp),
                                verticalArrangement = Arrangement.spacedBy(8.dp)
                            ) {
                                Text(
                                    "Inicio OAuth 2.0 PKCE (navegador · sin SHA-1)",
                                    fontSize = 12.sp,
                                    fontWeight = FontWeight.Bold
                                )
                                Text(
                                    "Usa un Client ID tipo \"Aplicación de escritorio / Desktop\" de Google Cloud Console. Abre el navegador del sistema y renueva el token automáticamente.",
                                    fontSize = 11.sp,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                                OutlinedTextField(
                                    value = pkceClientId,
                                    onValueChange = { pkceClientId = it },
                                    label = { Text("OAuth Client ID (Desktop)") },
                                    singleLine = true,
                                    modifier = Modifier.fillMaxWidth()
                                )
                                OutlinedTextField(
                                    value = pkceClientSecret,
                                    onValueChange = { pkceClientSecret = it },
                                    label = { Text("Client Secret (opcional)") },
                                    visualTransformation = PasswordVisualTransformation(),
                                    singleLine = true,
                                    modifier = Modifier.fillMaxWidth()
                                )
                                Button(
                                    onClick = { onStartGooglePkceOAuth(pkceClientId, pkceClientSecret) },
                                    enabled = pkceClientId.isNotBlank() && !state.isAuthenticatingGoogle,
                                    modifier = Modifier.fillMaxWidth()
                                ) {
                                    Icon(Icons.Rounded.OpenInBrowser, contentDescription = null, modifier = Modifier.size(16.dp))
                                    Spacer(Modifier.width(6.dp))
                                    Text("Iniciar sesión OAuth 2.0 en navegador")
                                }
                            }
                        }

                        OutlinedButton(onClick = onLinkDriveFolder, modifier = Modifier.fillMaxWidth()) {
                            Icon(Icons.Rounded.FolderOpen, contentDescription = null, modifier = Modifier.size(16.dp))
                            Spacer(Modifier.width(6.dp))
                            Text(
                                state.settings.driveLinkedFolderName.ifBlank {
                                    "Vincular carpeta directa de Google Drive (SAF)"
                                }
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
                            Column(
                                modifier = Modifier.padding(10.dp),
                                verticalArrangement = Arrangement.spacedBy(6.dp)
                            ) {
                                Text(
                                    "Datos por si registras OAuth Android en Google Cloud:",
                                    fontSize = 11.sp,
                                    fontWeight = FontWeight.Bold
                                )
                                Text("Paquete: $packageName", fontSize = 11.sp)
                                Text("SHA-1: $apkSha1", fontSize = 10.sp)
                                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                    OutlinedButton(
                                        onClick = {
                                            copyToClipboard(context, "Paquete InkNotes", packageName)
                                            copiedFeedback = "Paquete copiado"
                                        }
                                    ) {
                                        Icon(Icons.Rounded.ContentCopy, contentDescription = null, modifier = Modifier.size(14.dp))
                                        Spacer(Modifier.width(4.dp))
                                        Text("Copiar paquete", fontSize = 11.sp)
                                    }
                                    OutlinedButton(
                                        onClick = {
                                            copyToClipboard(context, "SHA-1 InkNotes", apkSha1)
                                            copiedFeedback = "SHA-1 copiado"
                                        }
                                    ) {
                                        Icon(Icons.Rounded.ContentCopy, contentDescription = null, modifier = Modifier.size(14.dp))
                                        Spacer(Modifier.width(4.dp))
                                        Text("Copiar SHA-1", fontSize = 11.sp)
                                    }
                                }
                                copiedFeedback?.let {
                                    Text("✓ $it", fontSize = 11.sp, color = InkSuccess)
                                }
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
    onStartNotionBrowserOAuth: (clientId: String, clientSecret: String) -> Unit,
    onStartNotionInAppOAuth: (clientId: String, clientSecret: String) -> Unit,
    onSaveNotionOAuthConfig: (clientId: String, clientSecret: String) -> Unit,
    onVerifyAndLoadTargets: (String) -> Unit,
    onSelectTarget: (NotionTarget) -> Unit,
    onDisconnectNotion: () -> Unit,
    onToggleNotebookAutoSync: (NotebookMeta) -> Unit,
    onSyncNotebookNow: (NotebookMeta) -> Unit
) {
    val uriHandler = LocalUriHandler.current
    var enabled by remember(state.settings.notionSyncEnabled) { mutableStateOf(state.settings.notionSyncEnabled) }
    var autoDefault by remember(state.settings.notionAutoSyncDefault) { mutableStateOf(state.settings.notionAutoSyncDefault) }
    var showSignInDialog by remember { mutableStateOf(false) }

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
            Column(modifier = Modifier.padding(20.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Column(Modifier.weight(1f)) {
                        Text("Vinculación opcional con Notion", fontWeight = FontWeight.Bold, fontSize = 18.sp)
                        Text(
                            "Inicia sesión con tu cuenta de Notion para guardar apuntes solo cuando tú lo decidas.",
                            fontSize = 13.sp,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                    Switch(
                        checked = enabled,
                        onCheckedChange = { next ->
                            enabled = next
                            onUpdateNotionConfig(next, state.settings.notionToken, autoDefault)
                        }
                    )
                }

                if (enabled) {
                    HorizontalDivider()

                    if (state.settings.isNotionConnected) {
                        val methodBadge = if (state.settings.notionAuthMethod == "OAUTH") {
                            "OAuth 2.0"
                        } else {
                            "Cuenta conectada"
                        }
                        Surface(
                            shape = RoundedCornerShape(14.dp),
                            color = InkSuccess.copy(alpha = 0.14f),
                            modifier = Modifier
                                .fillMaxWidth()
                                .border(1.dp, InkSuccess.copy(alpha = 0.35f), RoundedCornerShape(14.dp))
                        ) {
                            Column(
                                modifier = Modifier.padding(14.dp),
                                verticalArrangement = Arrangement.spacedBy(8.dp)
                            ) {
                                Row(verticalAlignment = Alignment.CenterVertically) {
                                    Icon(Icons.Rounded.CheckCircle, contentDescription = null, tint = InkSuccess)
                                    Spacer(Modifier.width(8.dp))
                                    Column(Modifier.weight(1f)) {
                                        Text(
                                            state.settings.notionWorkspaceName.ifBlank { "Workspace Notion" },
                                            fontWeight = FontWeight.Bold,
                                            fontSize = 15.sp
                                        )
                                        if (state.settings.notionUserEmail.isNotBlank()) {
                                            Text(
                                                state.settings.notionUserEmail,
                                                fontSize = 12.sp,
                                                color = MaterialTheme.colorScheme.onSurfaceVariant
                                            )
                                        }
                                    }
                                    Surface(
                                        shape = RoundedCornerShape(8.dp),
                                        color = InkSuccess.copy(alpha = 0.2f)
                                    ) {
                                        Text(
                                            methodBadge,
                                            fontSize = 11.sp,
                                            fontWeight = FontWeight.SemiBold,
                                            color = InkSuccess,
                                            modifier = Modifier.padding(horizontal = 8.dp, vertical = 3.dp)
                                        )
                                    }
                                }

                                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                    OutlinedButton(
                                        onClick = { onVerifyAndLoadTargets(state.settings.notionToken) },
                                        enabled = !state.isSyncingNotion
                                    ) {
                                        Icon(Icons.Rounded.Refresh, contentDescription = null, modifier = Modifier.size(16.dp))
                                        Spacer(Modifier.width(6.dp))
                                        Text("Actualizar páginas")
                                    }
                                    OutlinedButton(onClick = { showSignInDialog = true }) {
                                        Icon(Icons.Rounded.Login, contentDescription = null, modifier = Modifier.size(16.dp))
                                        Spacer(Modifier.width(6.dp))
                                        Text("Re-autorizar")
                                    }
                                    OutlinedButton(
                                        onClick = onDisconnectNotion,
                                        colors = ButtonDefaults.outlinedButtonColors(contentColor = Color(0xFFDC2626))
                                    ) {
                                        Icon(Icons.Rounded.Logout, contentDescription = null, modifier = Modifier.size(16.dp))
                                        Spacer(Modifier.width(6.dp))
                                        Text("Cerrar sesión")
                                    }
                                }
                            }
                        }
                    } else {
                        Surface(
                            shape = RoundedCornerShape(16.dp),
                            color = MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.45f),
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Column(
                                modifier = Modifier.padding(18.dp),
                                verticalArrangement = Arrangement.spacedBy(10.dp)
                            ) {
                                Text(
                                    "Inicia sesión con Notion",
                                    fontWeight = FontWeight.Bold,
                                    fontSize = 16.sp
                                )
                                Text(
                                    "Autoriza tus páginas directamente desde el inicio de sesión de Notion (correo, Google o Apple) sin tener que escribir tokens en esta pantalla.",
                                    fontSize = 13.sp,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                                Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                                    Button(
                                        onClick = {
                                            if (state.settings.hasNotionOAuthClient) {
                                                onStartNotionBrowserOAuth(
                                                    state.settings.notionOAuthClientId,
                                                    state.settings.notionOAuthClientSecret
                                                )
                                            } else {
                                                showSignInDialog = true
                                            }
                                        },
                                        enabled = !state.isSyncingNotion
                                    ) {
                                        Icon(Icons.Rounded.Login, contentDescription = null, modifier = Modifier.size(18.dp))
                                        Spacer(Modifier.width(8.dp))
                                        Text("Iniciar sesión con Notion", fontWeight = FontWeight.Bold)
                                    }
                                    OutlinedButton(
                                        onClick = { showSignInDialog = true },
                                        enabled = !state.isSyncingNotion
                                    ) {
                                        Text(
                                            if (state.settings.hasNotionOAuthClient) "Más opciones"
                                            else "Configurar OAuth / Conectar"
                                        )
                                    }
                                }
                            }
                        }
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
                                onUpdateNotionConfig(enabled, state.settings.notionToken, next)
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
                    Text(it, fontSize = 12.sp, color = MaterialTheme.colorScheme.primary, fontWeight = FontWeight.Medium)
                }
            }
        }

        // Destination Picker (Pages or Databases authorized in Notion)
        if (enabled && state.settings.isNotionConnected) {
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
                        else "Autoriza o comparte una página en Notion y pulsa \"Actualizar páginas\".",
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

    if (showSignInDialog) {
        NotionSignInDialog(
            state = state,
            onDismiss = { showSignInDialog = false },
            onStartBrowserOAuth = { id, secret ->
                showSignInDialog = false
                onStartNotionBrowserOAuth(id, secret)
            },
            onStartInAppWebViewOAuth = { id, secret ->
                showSignInDialog = false
                onStartNotionInAppOAuth(id, secret)
            },
            onSaveOAuthConfig = onSaveNotionOAuthConfig,
            onConnectWithClipboardOrToken = { token ->
                showSignInDialog = false
                onUpdateNotionConfig(true, token, autoDefault)
                onVerifyAndLoadTargets(token)
            }
        )
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun NotionSignInDialog(
    state: UiState,
    onDismiss: () -> Unit,
    onStartBrowserOAuth: (clientId: String, clientSecret: String) -> Unit,
    onStartInAppWebViewOAuth: (clientId: String, clientSecret: String) -> Unit,
    onSaveOAuthConfig: (clientId: String, clientSecret: String) -> Unit,
    onConnectWithClipboardOrToken: (String) -> Unit
) {
    val context = LocalContext.current
    val uriHandler = LocalUriHandler.current
    var clientId by remember(state.settings.notionOAuthClientId) {
        mutableStateOf(state.settings.notionOAuthClientId)
    }
    var clientSecret by remember(state.settings.notionOAuthClientSecret) {
        mutableStateOf(state.settings.notionOAuthClientSecret)
    }
    var showManualFallback by remember { mutableStateOf(false) }
    var manualToken by remember { mutableStateOf("") }
    var feedback by remember { mutableStateOf<String?>(null) }

    Dialog(onDismissRequest = onDismiss) {
        Surface(
            shape = RoundedCornerShape(24.dp),
            color = MaterialTheme.colorScheme.surface,
            modifier = Modifier.width(560.dp)
        ) {
            Column(
                modifier = Modifier
                    .padding(24.dp)
                    .verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(14.dp)
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Column(Modifier.weight(1f)) {
                        Text("Iniciar sesión con Notion", fontWeight = FontWeight.Bold, fontSize = 20.sp)
                        Text(
                            "Conecta tu cuenta sin guardar contraseñas en la app",
                            fontSize = 12.sp,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                    IconButton(onClick = onDismiss) {
                        Icon(Icons.Rounded.Close, contentDescription = "Cerrar")
                    }
                }

                // Option 1: Official Notion OAuth 2.0 Login Screen
                Surface(
                    shape = RoundedCornerShape(16.dp),
                    color = MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.45f),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Column(
                        modifier = Modifier.padding(16.dp),
                        verticalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        Text(
                            "1. Inicio de sesión oficial OAuth 2.0 (recomendado)",
                            fontWeight = FontWeight.Bold,
                            fontSize = 14.sp
                        )
                        Text(
                            "Por seguridad (repositorio público), InkNotes no incluye secretos compartidos. Configura una sola vez tu app pública en Notion con esta URI de redirección:",
                            fontSize = 12.sp,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                        Surface(
                            shape = RoundedCornerShape(10.dp),
                            color = MaterialTheme.colorScheme.surface,
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Row(
                                modifier = Modifier.padding(horizontal = 10.dp, vertical = 8.dp),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Text(
                                    OAuthPkceHelper.NOTION_LOOPBACK_REDIRECT_URI,
                                    fontSize = 11.sp,
                                    fontWeight = FontWeight.SemiBold,
                                    modifier = Modifier.weight(1f),
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                                TextButton(onClick = {
                                    copyToClipboard(context, "Notion Redirect URI", OAuthPkceHelper.NOTION_LOOPBACK_REDIRECT_URI)
                                    feedback = "URI de redirección copiada."
                                }) {
                                    Icon(Icons.Rounded.ContentCopy, contentDescription = null, modifier = Modifier.size(14.dp))
                                    Spacer(Modifier.width(4.dp))
                                    Text("Copiar", fontSize = 11.sp)
                                }
                            }
                        }

                        FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            OutlinedButton(onClick = { uriHandler.openUri("https://www.notion.so/profile/integrations") }) {
                                Icon(Icons.Rounded.OpenInBrowser, contentDescription = null, modifier = Modifier.size(15.dp))
                                Spacer(Modifier.width(6.dp))
                                Text("Abrir portal Notion", fontSize = 12.sp)
                            }
                            if (clientId.isNotBlank() && clientSecret.isNotBlank()) {
                                OutlinedButton(onClick = {
                                    onSaveOAuthConfig(clientId, clientSecret)
                                    feedback = "Configuración OAuth guardada en bóveda cifrada."
                                }) {
                                    Text("Guardar datos", fontSize = 12.sp)
                                }
                            }
                        }

                        OutlinedTextField(
                            value = clientId,
                            onValueChange = { clientId = it },
                            label = { Text("OAuth Client ID") },
                            singleLine = true,
                            modifier = Modifier.fillMaxWidth()
                        )
                        OutlinedTextField(
                            value = clientSecret,
                            onValueChange = { clientSecret = it },
                            label = { Text("OAuth Client Secret") },
                            visualTransformation = PasswordVisualTransformation(),
                            singleLine = true,
                            modifier = Modifier.fillMaxWidth()
                        )

                        Button(
                            onClick = { onStartBrowserOAuth(clientId, clientSecret) },
                            enabled = clientId.isNotBlank() && clientSecret.isNotBlank(),
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Icon(Icons.Rounded.OpenInBrowser, contentDescription = null, modifier = Modifier.size(18.dp))
                            Spacer(Modifier.width(8.dp))
                            Text("Iniciar sesión en Navegador (Google / Apple / Email)", fontSize = 13.sp)
                        }
                        OutlinedButton(
                            onClick = { onStartInAppWebViewOAuth(clientId, clientSecret) },
                            enabled = clientId.isNotBlank() && clientSecret.isNotBlank(),
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Icon(Icons.Rounded.Web, contentDescription = null, modifier = Modifier.size(18.dp))
                            Spacer(Modifier.width(8.dp))
                            Text("Iniciar sesión en ventana integrada", fontSize = 13.sp)
                        }
                    }
                }

                // Option 2: Quick 2-tap guided connection without setting up OAuth app
                Surface(
                    shape = RoundedCornerShape(16.dp),
                    color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.55f),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Column(
                        modifier = Modifier.padding(16.dp),
                        verticalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Text(
                            "2. Conexión rápida guiada (sin configurar OAuth)",
                            fontWeight = FontWeight.Bold,
                            fontSize = 14.sp
                        )
                        Text(
                            "Abre Notion, copia la clave generada y vuelve: InkNotes la detectará automáticamente desde el portapapeles.",
                            fontSize = 12.sp,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                        FlowRow(
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                            verticalArrangement = Arrangement.spacedBy(6.dp)
                        ) {
                            OutlinedButton(onClick = { uriHandler.openUri("https://www.notion.so/profile/integrations") }) {
                                Icon(Icons.Rounded.OpenInBrowser, contentDescription = null, modifier = Modifier.size(15.dp))
                                Spacer(Modifier.width(6.dp))
                                Text("1. Iniciar sesión en Notion", fontSize = 12.sp)
                            }
                            Button(onClick = {
                                val clip = readClipboardText(context)
                                if (clip.startsWith("ntn_") || clip.startsWith("secret_") || clip.length >= 24) {
                                    onConnectWithClipboardOrToken(clip)
                                } else {
                                    feedback = "No se encontró ninguna clave copiada en el portapapeles."
                                    showManualFallback = true
                                }
                            }) {
                                Icon(Icons.Rounded.ContentPaste, contentDescription = null, modifier = Modifier.size(15.dp))
                                Spacer(Modifier.width(6.dp))
                                Text("2. Conectar desde portapapeles", fontSize = 12.sp)
                            }
                        }

                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clip(RoundedCornerShape(8.dp))
                                .clickable { showManualFallback = !showManualFallback }
                                .padding(vertical = 4.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.SpaceBetween
                        ) {
                            Text("Entrada manual alternativa (opcional)", fontSize = 11.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
                            Icon(
                                if (showManualFallback) Icons.Rounded.ExpandLess else Icons.Rounded.ExpandMore,
                                contentDescription = null,
                                modifier = Modifier.size(16.dp)
                            )
                        }
                        AnimatedVisibility(visible = showManualFallback) {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.spacedBy(8.dp),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                OutlinedTextField(
                                    value = manualToken,
                                    onValueChange = { manualToken = it },
                                    label = { Text("Clave ntn_... / secret_...") },
                                    visualTransformation = PasswordVisualTransformation(),
                                    singleLine = true,
                                    modifier = Modifier.weight(1f)
                                )
                                Button(
                                    onClick = { onConnectWithClipboardOrToken(manualToken) },
                                    enabled = manualToken.isNotBlank()
                                ) {
                                    Text("Conectar")
                                }
                            }
                        }
                    }
                }

                feedback?.let {
                    Text(it, fontSize = 12.sp, color = MaterialTheme.colorScheme.primary, fontWeight = FontWeight.Medium)
                }

                Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.End) {
                    TextButton(onClick = onDismiss) { Text("Cerrar") }
                }
            }
        }
    }
}

@SuppressLint("SetJavaScriptEnabled")
@Composable
fun NotionInAppWebViewDialog(
    request: NotionInAppAuthRequest,
    onCallbackIntercepted: (String) -> Unit,
    onFallbackToExternalBrowser: () -> Unit,
    onDismiss: () -> Unit
) {
    var isLoading by remember { mutableStateOf(true) }

    fun handleUrl(url: String): Boolean {
        val lower = url.lowercase()
        if (lower.startsWith("http://localhost:18923/notion-callback") ||
            lower.startsWith("https://localhost/notion-callback") ||
            lower.startsWith("inknotes://notion-callback")
        ) {
            onCallbackIntercepted(url)
            return true
        }
        // Avoid Google's disallowed_useragent / Apple WebView restrictions by switching seamlessly to system browser
        if (lower.contains("accounts.google.com") || lower.contains("appleid.apple.com")) {
            onFallbackToExternalBrowser()
            return true
        }
        return false
    }

    Dialog(
        onDismissRequest = onDismiss,
        properties = DialogProperties(usePlatformDefaultWidth = false)
    ) {
        Surface(
            shape = RoundedCornerShape(22.dp),
            color = MaterialTheme.colorScheme.surface,
            modifier = Modifier
                .fillMaxSize()
                .padding(28.dp)
        ) {
            Column(modifier = Modifier.fillMaxSize()) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 16.dp, vertical = 10.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Icon(Icons.Rounded.AutoAwesome, contentDescription = null, tint = MaterialTheme.colorScheme.primary, modifier = Modifier.size(20.dp))
                        Spacer(Modifier.width(8.dp))
                        Text("Iniciar sesión con Notion", fontWeight = FontWeight.Bold, fontSize = 16.sp)
                    }
                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        OutlinedButton(onClick = onFallbackToExternalBrowser) {
                            Icon(Icons.Rounded.OpenInBrowser, contentDescription = null, modifier = Modifier.size(16.dp))
                            Spacer(Modifier.width(6.dp))
                            Text("Abrir en navegador", fontSize = 12.sp)
                        }
                        IconButton(onClick = onDismiss) {
                            Icon(Icons.Rounded.Close, contentDescription = "Cerrar")
                        }
                    }
                }
                if (isLoading) {
                    LinearProgressIndicator(modifier = Modifier.fillMaxWidth())
                }
                AndroidView(
                    modifier = Modifier.weight(1f).fillMaxWidth(),
                    factory = { ctx ->
                        WebView(ctx).apply {
                            settings.javaScriptEnabled = true
                            settings.domStorageEnabled = true
                            settings.allowFileAccess = false
                            settings.allowContentAccess = false
                            webViewClient = object : WebViewClient() {
                                override fun shouldOverrideUrlLoading(
                                    view: WebView?,
                                    req: WebResourceRequest?
                                ): Boolean {
                                    val next = req?.url?.toString().orEmpty()
                                    return handleUrl(next)
                                }

                                override fun onPageStarted(view: WebView?, url: String?, favicon: Bitmap?) {
                                    isLoading = true
                                    if (!url.isNullOrBlank()) handleUrl(url)
                                }

                                override fun onPageFinished(view: WebView?, url: String?) {
                                    isLoading = false
                                }
                            }
                            loadUrl(request.authorizeUrl)
                        }
                    }
                )
            }
        }
    }
}
