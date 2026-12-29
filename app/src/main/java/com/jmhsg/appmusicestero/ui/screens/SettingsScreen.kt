package com.jmhsg.appmusicestero.ui.screens

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import com.jmhsg.appmusicestero.R
import com.jmhsg.appmusicestero.model.StereoUiState
import com.jmhsg.appmusicestero.ui.preview.StereoPreviewData
import com.jmhsg.appmusicestero.ui.theme.AppMusicEsteroTheme
import com.jmhsg.appmusicestero.ui.theme.StereoAccentAmber
import com.jmhsg.appmusicestero.ui.theme.StereoAccentEmerald
import com.jmhsg.appmusicestero.ui.theme.StereoBgCard
import com.jmhsg.appmusicestero.ui.theme.StereoOutline
import com.jmhsg.appmusicestero.ui.theme.StereoTextPrimary
import com.jmhsg.appmusicestero.ui.theme.StereoTextSecondary

@Composable
fun SettingsScreen(
    state: StereoUiState,
    onRequestBluetoothPermission: () -> Unit,
    onRequestAudioPermission: () -> Unit,
    onOpenNotificationSettings: () -> Unit,
    onOpenBluetoothSettings: () -> Unit,
    onSetDemoMode: (Boolean) -> Unit,
    onSetKeepScreenOn: (Boolean) -> Unit,
    onSetLockLandscape: (Boolean) -> Unit,
    onSetAutoPreferBt: (Boolean) -> Unit,
    onExportNwdApks: () -> Unit,
    modifier: Modifier = Modifier
) {
    val accent = state.palette.primary
    val status = state.connectionStatus

    Column(
        modifier = modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(horizontal = 20.dp, vertical = 14.dp),
        verticalArrangement = Arrangement.spacedBy(16.dp)
    ) {
        Text(
            text = "Ajustes y permisos del estéreo Q9",
            style = MaterialTheme.typography.headlineSmall,
            color = StereoTextPrimary
        )

        // Permissions section
        SettingsCard(title = "Permisos necesarios para máxima compatibilidad", accent = accent) {
            PermissionRow(
                title = "Permiso Bluetooth (Dispositivos cercanos)",
                description = "Permite leer nombre, dirección, batería y estado A2DP/AVRCP del teléfono Android o iOS.",
                granted = status.hasBluetoothPermission,
                actionLabel = "Conceder",
                onAction = onRequestBluetoothPermission
            )
            PermissionRow(
                title = "Acceso a notificaciones (MediaSession)",
                description = "Esencial para leer título, artista, álbum, carátula y controlar cualquier app reproducida vía Bluetooth.",
                granted = status.hasNotificationListenerPermission,
                actionLabel = "Abrir ajuste",
                onAction = onOpenNotificationSettings
            )
            PermissionRow(
                title = "Audio para visualizador (ondas al ritmo)",
                description = "Permite analizar el audio que suena para mover las ondas de la carátula al ritmo de la música cuando no hay internet.",
                granted = status.hasAudioPermission,
                actionLabel = "Conceder",
                onAction = onRequestAudioPermission
            )
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = "Estado Bluetooth del estéreo",
                        style = MaterialTheme.typography.titleMedium,
                        color = StereoTextPrimary
                    )
                    Text(
                        text = if (status.bluetoothEnabled) "Bluetooth encendido" else "Bluetooth apagado o no disponible",
                        style = MaterialTheme.typography.bodyMedium,
                        color = StereoTextSecondary
                    )
                }
                OutlinedButton(onClick = onOpenBluetoothSettings) {
                    Text("Abrir Bluetooth")
                }
            }
        }

        // Behavior section
        SettingsCard(title = "Comportamiento y pantalla", accent = accent) {
            ToggleRow(
                title = "Mantener pantalla encendida",
                description = "Evita que la pantalla del estéreo se atenúe mientras usas el reproductor.",
                checked = state.keepScreenOn,
                onCheckedChange = onSetKeepScreenOn
            )
            ToggleRow(
                title = "Bloquear en modo horizontal",
                description = "Ideal para pantallas panorámicas Q9 (1024×600 / 1280×720).",
                checked = state.lockLandscape,
                onCheckedChange = onSetLockLandscape
            )
            ToggleRow(
                title = "Priorizar sesión Bluetooth automáticamente",
                description = "Elige la sesión AVRCP/Bluetooth por encima de otras apps multimedia.",
                checked = state.autoPreferBluetoothSession,
                onCheckedChange = onSetAutoPreferBt
            )
            ToggleRow(
                title = "Modo demo (simular teléfono conectado)",
                description = "Prueba el reproductor, carátulas, paleta dinámica, cola y metadatos sin un teléfono emparejado.",
                checked = state.isDemoMode,
                onCheckedChange = onSetDemoMode
            )
        }

        // Technical note for Q9 stereos
        SettingsCard(title = "Diagnóstico NWD / K2401P", accent = accent) {
            Text(
                text = "Copia los APKs de fábrica (com.nwd.bt.music y com.nwd.kernel) a la carpeta Descargas del estéreo para revisarlos en la computadora y obtener los comandos exactos de Bluetooth.",
                style = MaterialTheme.typography.bodyMedium,
                color = StereoTextSecondary
            )
            OutlinedButton(onClick = onExportNwdApks) {
                Text("Copiar APKs NWD a Descargas")
            }
            if (state.bluetoothFeedback.isNotBlank()) {
                Text(
                    text = state.bluetoothFeedback,
                    style = MaterialTheme.typography.bodyMedium,
                    color = accent
                )
            }
        }
    }
}

@Composable
private fun SettingsCard(
    title: String,
    accent: Color,
    content: @Composable () -> Unit
) {
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(20.dp))
            .background(StereoBgCard.copy(alpha = 0.78f))
            .border(1.dp, StereoOutline.copy(alpha = 0.65f), RoundedCornerShape(20.dp))
            .padding(18.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp)
    ) {
        Text(
            text = title,
            style = MaterialTheme.typography.titleLarge,
            color = accent
        )
        content()
    }
}

@Composable
private fun PermissionRow(
    title: String,
    description: String,
    granted: Boolean,
    actionLabel: String,
    onAction: () -> Unit
) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        Icon(
            painter = painterResource(if (granted) R.drawable.ic_check_circle else R.drawable.ic_warning),
            contentDescription = null,
            tint = if (granted) StereoAccentEmerald else StereoAccentAmber,
            modifier = Modifier.size(26.dp)
        )
        Column(modifier = Modifier.weight(1f)) {
            Text(
                text = title,
                style = MaterialTheme.typography.titleMedium,
                color = StereoTextPrimary
            )
            Text(
                text = description,
                style = MaterialTheme.typography.bodyMedium,
                color = StereoTextSecondary
            )
        }
        if (granted) {
            Text(
                text = "Activo",
                style = MaterialTheme.typography.labelLarge,
                color = StereoAccentEmerald
            )
        } else {
            Button(
                onClick = onAction,
                colors = ButtonDefaults.buttonColors(containerColor = StereoAccentAmber)
            ) {
                Text(actionLabel, color = Color(0xFF070B14))
            }
        }
    }
}

@Composable
private fun ToggleRow(
    title: String,
    description: String,
    checked: Boolean,
    onCheckedChange: (Boolean) -> Unit
) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.SpaceBetween
    ) {
        Column(modifier = Modifier.weight(1f)) {
            Text(
                text = title,
                style = MaterialTheme.typography.titleMedium,
                color = StereoTextPrimary
            )
            Text(
                text = description,
                style = MaterialTheme.typography.bodyMedium,
                color = StereoTextSecondary
            )
        }
        Spacer(modifier = Modifier.width(12.dp))
        Switch(checked = checked, onCheckedChange = onCheckedChange)
    }
}

@Preview(
    name = "Ajustes y Permisos",
    widthDp = 1024,
    heightDp = 600,
    showBackground = true,
    backgroundColor = 0xFF070B14
)
@Composable
private fun SettingsScreenPreview() {
    AppMusicEsteroTheme {
        SettingsScreen(
            state = StereoPreviewData.waitingState,
            onRequestBluetoothPermission = {},
            onRequestAudioPermission = {},
            onOpenNotificationSettings = {},
            onOpenBluetoothSettings = {},
            onSetDemoMode = {},
            onSetKeepScreenOn = {},
            onSetLockLandscape = {},
            onSetAutoPreferBt = {},
            onExportNwdApks = {}
        )
    }
}
