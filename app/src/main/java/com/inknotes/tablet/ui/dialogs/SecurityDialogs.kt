package com.inknotes.tablet.ui.dialogs

import androidx.compose.foundation.background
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
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.Backspace
import androidx.compose.material.icons.rounded.Fingerprint
import androidx.compose.material.icons.rounded.Lock
import androidx.compose.material.icons.rounded.Security
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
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
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import com.inknotes.tablet.data.AppSettings
import com.inknotes.tablet.security.AppSecurityManager
import com.inknotes.tablet.security.DeviceSecurityReport
import com.inknotes.tablet.ui.theme.InkPrimary
import com.inknotes.tablet.ui.theme.InkSuccess

@Composable
fun SecuritySettingsDialog(
    settings: AppSettings,
    canUseBiometrics: Boolean,
    auditReport: DeviceSecurityReport,
    onDismiss: () -> Unit,
    onSave: (
        appLockEnabled: Boolean,
        newPin: String?,
        biometricEnabled: Boolean,
        blockScreenshots: Boolean,
        autoLockImmediately: Boolean
    ) -> Unit,
    onSaveE2eeBackup: (enabled: Boolean, passphrase: String) -> Unit,
    onEmergencyWipeSessions: () -> Unit,
    onDisablePin: () -> Unit
) {
    var appLockEnabled by remember { mutableStateOf(settings.appLockEnabled) }
    var newPin by remember { mutableStateOf("") }
    var confirmPin by remember { mutableStateOf("") }
    var biometricEnabled by remember { mutableStateOf(settings.biometricUnlockEnabled) }
    var blockScreenshots by remember { mutableStateOf(settings.blockScreenshots) }
    var autoLock by remember { mutableStateOf(settings.autoLockImmediately) }
    var e2eeEnabled by remember { mutableStateOf(settings.e2eeBackupEnabled) }
    var e2eePass by remember { mutableStateOf(settings.e2eeBackupPassphrase) }
    var errorMsg by remember { mutableStateOf<String?>(null) }

    Dialog(onDismissRequest = onDismiss) {
        Surface(
            shape = RoundedCornerShape(22.dp),
            color = MaterialTheme.colorScheme.surface,
            modifier = Modifier.width(500.dp)
        ) {
            Column(
                modifier = Modifier.padding(24.dp).verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Icon(Icons.Rounded.Security, contentDescription = null, tint = InkPrimary)
                    Spacer(Modifier.width(8.dp))
                    Text("Seguridad y Privacidad", fontWeight = FontWeight.Bold, fontSize = 20.sp)
                }

                Text(
                    "Protege tus cuadernos con PIN cifrado (PBKDF2-SHA256 con salt), huella biométrica, bloqueo contra capturas y almacenamiento cifrado AES-256.",
                    fontSize = 12.sp,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Column(Modifier.weight(1f)) {
                        Text("Bloquear acceso a la app", fontWeight = FontWeight.SemiBold)
                        Text(
                            if (settings.hasPinConfigured) "PIN configurado" else "Define un PIN de 4–8 dígitos abajo",
                            fontSize = 12.sp,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                    Switch(checked = appLockEnabled, onCheckedChange = { appLockEnabled = it })
                }

                OutlinedTextField(
                    value = newPin,
                    onValueChange = { newPin = it.filter(Char::isDigit).take(8) },
                    label = { Text(if (settings.hasPinConfigured) "Cambiar PIN (opcional)" else "Nuevo PIN (4–8 dígitos)") },
                    visualTransformation = PasswordVisualTransformation(),
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.NumberPassword),
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )

                if (newPin.isNotEmpty()) {
                    OutlinedTextField(
                        value = confirmPin,
                        onValueChange = { confirmPin = it.filter(Char::isDigit).take(8) },
                        label = { Text("Confirmar PIN") },
                        visualTransformation = PasswordVisualTransformation(),
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.NumberPassword),
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth()
                    )
                }

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Column(Modifier.weight(1f)) {
                        Text("Desbloqueo biométrico (Huella / Rostro)", fontWeight = FontWeight.Medium)
                        Text(
                            if (canUseBiometrics) "Sensor disponible en este dispositivo" else "No disponible o sin huella registrada",
                            fontSize = 12.sp,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                    Switch(
                        checked = biometricEnabled && canUseBiometrics,
                        enabled = canUseBiometrics,
                        onCheckedChange = { biometricEnabled = it }
                    )
                }

                HorizontalDivider()

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Column(Modifier.weight(1f)) {
                        Text("Anti-capturas de pantalla (FLAG_SECURE)", fontWeight = FontWeight.Medium)
                        Text("Bloquea capturas, grabación y vista previa en apps recientes.", fontSize = 12.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                    Switch(checked = blockScreenshots, onCheckedChange = { blockScreenshots = it })
                }

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Column(Modifier.weight(1f)) {
                        Text("Auto-bloqueo al salir de la app", fontWeight = FontWeight.Medium)
                        Text("Vuelve a pedir PIN o huella al minimizar InkNotes.", fontSize = 12.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                    Switch(checked = autoLock, onCheckedChange = { autoLock = it })
                }

                HorizontalDivider()

                // Anti-Hack Vault & E2EE Cloud Backup Status Panel
                Text("Blindaje antihackeo y cifrado", fontWeight = FontWeight.Bold, color = InkPrimary)
                Surface(
                    color = if (auditReport.isRootIndicatorDetected) Color(0xFFFEF3C7) else Color(0xFFECFDF5),
                    shape = RoundedCornerShape(12.dp),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Column(modifier = Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                        Text(
                            if (auditReport.isHardwareVaultActive) "✓ Bóveda local AES-256-GCM (Android Keystore hardware)"
                            else "✓ Cifrado local AES-256-GCM activo",
                            fontSize = 12.sp,
                            fontWeight = FontWeight.SemiBold,
                            color = Color(0xFF065F46)
                        )
                        Text(
                            "✓ Red blindada TLS 1.2/1.3 + lista blanca HTTPS (sin claves en URL)\n" +
                                "✓ Permiso mínimo Google Drive (drive.file)\n" +
                                (if (auditReport.isRootIndicatorDetected) "⚠ " else "✓ ") + auditReport.summaryMessageEs,
                            fontSize = 11.sp,
                            color = if (auditReport.isRootIndicatorDetected) Color(0xFF92400E) else Color(0xFF047857)
                        )
                    }
                }

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Column(Modifier.weight(1f)) {
                        Text("Cifrado E2EE en copias de Google Drive", fontWeight = FontWeight.Medium)
                        Text("Tus respaldos .inknotes.zip serán ilegibles incluso si hackean tu nube.", fontSize = 12.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                    Switch(checked = e2eeEnabled, onCheckedChange = { e2eeEnabled = it })
                }

                if (e2eeEnabled) {
                    OutlinedTextField(
                        value = e2eePass,
                        onValueChange = { e2eePass = it },
                        label = { Text("Contraseña E2EE de respaldo (mín. 6 caracteres)") },
                        visualTransformation = PasswordVisualTransformation(),
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth()
                    )
                }

                OutlinedButton(
                    onClick = { onEmergencyWipeSessions(); onDismiss() },
                    colors = ButtonDefaults.outlinedButtonColors(contentColor = Color(0xFFDC2626)),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Text("Cerrar todas las sesiones y borrar tokens (Google + Notion)")
                }

                errorMsg?.let {
                    Text(it, color = Color(0xFFDC2626), fontSize = 12.sp, fontWeight = FontWeight.Medium)
                }

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    if (settings.hasPinConfigured) {
                        TextButton(onClick = { onDisablePin(); onDismiss() }) {
                            Text("Quitar PIN", color = Color(0xFFDC2626))
                        }
                    } else {
                        Spacer(Modifier.width(1.dp))
                    }
                    Row {
                        TextButton(onClick = onDismiss) { Text("Cancelar") }
                        Spacer(Modifier.width(8.dp))
                        Button(
                            onClick = {
                                if (newPin.isNotEmpty()) {
                                    if (newPin.length < 4) {
                                        errorMsg = "El PIN debe tener al menos 4 dígitos."
                                        return@Button
                                    }
                                    if (newPin != confirmPin) {
                                        errorMsg = "Los PIN no coinciden."
                                        return@Button
                                    }
                                }
                                if (appLockEnabled && !settings.hasPinConfigured && newPin.isEmpty()) {
                                    errorMsg = "Introduce un PIN de 4–8 dígitos para activar el bloqueo."
                                    return@Button
                                }
                                if (e2eeEnabled && e2eePass.trim().length < 6) {
                                    errorMsg = "La contraseña E2EE de respaldo debe tener al menos 6 caracteres."
                                    return@Button
                                }
                                onSave(
                                    appLockEnabled,
                                    newPin.takeIf { it.isNotEmpty() },
                                    biometricEnabled,
                                    blockScreenshots,
                                    autoLock
                                )
                                onSaveE2eeBackup(e2eeEnabled, e2eePass)
                                onDismiss()
                            }
                        ) { Text("Guardar") }
                    }
                }
            }
        }
    }
}

@Composable
fun AppLockOverlay(
    biometricAvailable: Boolean,
    onVerifyPin: (String) -> Boolean,
    onTriggerBiometric: () -> Unit,
    onUnlocked: () -> Unit
) {
    var entered by remember { mutableStateOf("") }
    var errorText by remember { mutableStateOf<String?>(null) }

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(Color(0xFF0F172A)),
        contentAlignment = Alignment.Center
    ) {
        Column(
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(18.dp),
            modifier = Modifier.width(340.dp).padding(24.dp)
        ) {
            Box(
                modifier = Modifier.size(64.dp).clip(CircleShape).background(InkPrimary),
                contentAlignment = Alignment.Center
            ) {
                Icon(Icons.Rounded.Lock, contentDescription = null, tint = Color.White, modifier = Modifier.size(32.dp))
            }
            Text("InkNotes bloqueado", color = Color.White, fontSize = 22.sp, fontWeight = FontWeight.Bold)
            Text("Introduce tu PIN o usa biometría", color = Color(0xFFCBD5E1), fontSize = 13.sp)

            // Dots display
            Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                repeat(maxOf(4, entered.length)) { i ->
                    Box(
                        modifier = Modifier
                            .size(14.dp)
                            .clip(CircleShape)
                            .background(if (i < entered.length) Color(0xFF60A5FA) else Color(0xFF334155))
                    )
                }
            }

            errorText?.let {
                Text(it, color = Color(0xFFFCA5A5), fontSize = 12.sp)
            }

            // Keypad
            val rows = listOf(
                listOf("1", "2", "3"),
                listOf("4", "5", "6"),
                listOf("7", "8", "9"),
                listOf("BIO", "0", "DEL")
            )
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                rows.forEach { row ->
                    Row(horizontalArrangement = Arrangement.spacedBy(16.dp)) {
                        row.forEach { key ->
                            Surface(
                                shape = CircleShape,
                                color = Color(0xFF1E293B),
                                modifier = Modifier
                                    .size(72.dp)
                                    .clickable {
                                        val cooldown = AppSecurityManager.remainingCooldownSeconds()
                                        if (cooldown > 0 && key != "BIO") {
                                            errorText = "Demasiados intentos. Espera ${cooldown}s."
                                            return@clickable
                                        }
                                        when (key) {
                                            "DEL" -> if (entered.isNotEmpty()) entered = entered.dropLast(1)
                                            "BIO" -> if (biometricAvailable) onTriggerBiometric()
                                            else -> {
                                                if (entered.length < 8) {
                                                    entered += key
                                                    errorText = null
                                                }
                                            }
                                        }
                                    }
                            ) {
                                Box(contentAlignment = Alignment.Center) {
                                    when (key) {
                                        "DEL" -> Icon(Icons.AutoMirrored.Rounded.Backspace, contentDescription = "Borrar", tint = Color.White)
                                        "BIO" -> Icon(
                                            Icons.Rounded.Fingerprint,
                                            contentDescription = "Huella",
                                            tint = if (biometricAvailable) Color(0xFF60A5FA) else Color(0xFF475569),
                                            modifier = Modifier.size(30.dp)
                                        )
                                        else -> Text(key, color = Color.White, fontSize = 24.sp, fontWeight = FontWeight.Medium)
                                    }
                                }
                            }
                        }
                    }
                }
            }

            Button(
                onClick = {
                    val cooldown = AppSecurityManager.remainingCooldownSeconds()
                    if (cooldown > 0) {
                        errorText = "Demasiados intentos. Espera ${cooldown}s."
                        return@Button
                    }
                    if (onVerifyPin(entered)) {
                        onUnlocked()
                    } else {
                        val wait = AppSecurityManager.recordFailedAttempt()
                        entered = ""
                        errorText = if (wait > 0) "Demasiados intentos. Bloqueado ${wait}s." else "PIN incorrecto."
                    }
                },
                enabled = entered.length >= 4,
                colors = ButtonDefaults.buttonColors(containerColor = InkPrimary),
                modifier = Modifier.fillMaxWidth()
            ) {
                Text("Desbloquear")
            }
        }
    }
}

@Composable
fun PinPromptDialog(
    title: String,
    biometricAvailable: Boolean,
    onVerifyPin: (String) -> Boolean,
    onTriggerBiometric: () -> Unit,
    onSuccess: () -> Unit,
    onDismiss: () -> Unit
) {
    var pin by remember { mutableStateOf("") }
    var err by remember { mutableStateOf<String?>(null) }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(title) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Text("Elemento protegido. Verifica tu identidad para continuar.", fontSize = 13.sp)
                OutlinedTextField(
                    value = pin,
                    onValueChange = { pin = it.filter(Char::isDigit).take(8); err = null },
                    label = { Text("PIN") },
                    visualTransformation = PasswordVisualTransformation(),
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.NumberPassword),
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )
                if (biometricAvailable) {
                    OutlinedButton(onClick = onTriggerBiometric, modifier = Modifier.fillMaxWidth()) {
                        Icon(Icons.Rounded.Fingerprint, contentDescription = null, modifier = Modifier.size(18.dp))
                        Spacer(Modifier.width(6.dp))
                        Text("Usar huella / biometría")
                    }
                }
                err?.let { Text(it, color = Color(0xFFDC2626), fontSize = 12.sp) }
            }
        },
        confirmButton = {
            Button(
                onClick = {
                    val cooldown = AppSecurityManager.remainingCooldownSeconds()
                    if (cooldown > 0) {
                        err = "Espera ${cooldown}s antes de reintentar."
                    } else if (onVerifyPin(pin)) {
                        AppSecurityManager.resetFailedAttempts()
                        onSuccess()
                    } else {
                        val wait = AppSecurityManager.recordFailedAttempt()
                        err = if (wait > 0) "Bloqueado ${wait}s." else "PIN incorrecto."
                    }
                }
            ) { Text("Desbloquear") }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text("Cancelar") } }
    )
}
