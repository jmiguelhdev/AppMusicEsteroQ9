package com.jmhsg.appmusicestero.ui.screens

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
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
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import com.jmhsg.appmusicestero.R
import com.jmhsg.appmusicestero.model.BluetoothDeviceInfo
import com.jmhsg.appmusicestero.model.StereoUiState
import com.jmhsg.appmusicestero.ui.preview.StereoPreviewData
import com.jmhsg.appmusicestero.ui.theme.AppMusicEsteroTheme
import com.jmhsg.appmusicestero.ui.theme.StereoAccentAmber
import com.jmhsg.appmusicestero.ui.theme.StereoAccentCyan
import com.jmhsg.appmusicestero.ui.theme.StereoAccentEmerald
import com.jmhsg.appmusicestero.ui.theme.StereoBgCard
import com.jmhsg.appmusicestero.ui.theme.StereoBgCardElevated
import com.jmhsg.appmusicestero.ui.theme.StereoOutline
import com.jmhsg.appmusicestero.ui.theme.StereoTextMuted
import com.jmhsg.appmusicestero.ui.theme.StereoTextPrimary
import com.jmhsg.appmusicestero.ui.theme.StereoTextSecondary
import com.jmhsg.appmusicestero.util.TimeFormat

@Composable
fun BluetoothInfoScreen(
    state: StereoUiState,
    onRefresh: () -> Unit,
    onStartScan: () -> Unit,
    onStopScan: () -> Unit,
    onConnectDevice: (String) -> Unit,
    onDisconnectDevice: (String) -> Unit,
    onProbeSpp: (String) -> Unit,
    onPairDevice: (String) -> Unit,
    onOpenBluetoothSettings: () -> Unit,
    onOpenVendorBtApp: (String) -> Unit,
    onInspectNwd: () -> Unit,
    modifier: Modifier = Modifier
) {
    val accent = state.palette.primary
    val device = state.connectedDevice
    val track = state.track
    val status = state.connectionStatus

    Column(
        modifier = modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(horizontal = 20.dp, vertical = 14.dp),
        verticalArrangement = Arrangement.spacedBy(16.dp)
    ) {
        // Header with Scan + Refresh + Vendor BT buttons
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = "Bluetooth Q9 y metadatos",
                    style = MaterialTheme.typography.headlineSmall,
                    color = StereoTextPrimary
                )
                Text(
                    text = "Gestiona dispositivos guardados, busca nuevos y revisa todos los datos recibidos.",
                    style = MaterialTheme.typography.bodyMedium,
                    color = StereoTextSecondary
                )
            }
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Button(
                    onClick = if (state.isScanning) onStopScan else onStartScan,
                    colors = ButtonDefaults.buttonColors(
                        containerColor = if (state.isScanning) StereoAccentAmber else StereoAccentCyan
                    )
                ) {
                    if (state.isScanning) {
                        CircularProgressIndicator(
                            modifier = Modifier.size(16.dp),
                            strokeWidth = 2.dp,
                            color = Color(0xFF070B14)
                        )
                        Spacer(modifier = Modifier.width(6.dp))
                        Text("Detener", color = Color(0xFF070B14))
                    } else {
                        Icon(
                            painter = painterResource(R.drawable.ic_bluetooth),
                            contentDescription = null,
                            tint = Color(0xFF070B14),
                            modifier = Modifier.size(16.dp)
                        )
                        Spacer(modifier = Modifier.width(6.dp))
                        Text("Buscar BT", color = Color(0xFF070B14))
                    }
                }
                OutlinedButton(onClick = onRefresh) {
                    Icon(
                        painter = painterResource(R.drawable.ic_refresh),
                        contentDescription = null,
                        modifier = Modifier.size(16.dp)
                    )
                    Spacer(modifier = Modifier.width(6.dp))
                    Text("Actualizar")
                }
            }
        }

        // Live feedback banner
        if (state.bluetoothFeedback.isNotBlank()) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(14.dp))
                    .background(accent.copy(alpha = 0.14f))
                    .border(1.dp, accent.copy(alpha = 0.45f), RoundedCornerShape(14.dp))
                    .padding(horizontal = 14.dp, vertical = 10.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                Icon(
                    painter = painterResource(R.drawable.ic_info),
                    contentDescription = null,
                    tint = accent,
                    modifier = Modifier.size(18.dp)
                )
                Text(
                    text = state.bluetoothFeedback,
                    style = MaterialTheme.typography.bodyMedium,
                    color = StereoTextPrimary
                )
            }
        }

        // Section 1: Saved / Paired / Connected Devices (RIGHT AT THE TOP!)
        InfoSectionCard(
            title = "Dispositivos guardados en el estéreo (${state.pairedDevices.size})",
            accent = accent,
            modifier = Modifier.fillMaxWidth()
        ) {
            if (state.pairedDevices.isEmpty()) {
                Text(
                    text = if (!status.hasBluetoothPermission) {
                        "Concede el permiso de Bluetooth en Ajustes para listar los dispositivos guardados del estéreo."
                    } else {
                        "No se encontraron dispositivos emparejados en la API estándar de Android. Si tu Q9 guarda los teléfonos en su propia app Bluetooth, ábrela abajo."
                    },
                    style = MaterialTheme.typography.bodyMedium,
                    color = StereoTextSecondary
                )
            } else {
                state.pairedDevices.forEach { d ->
                    DeviceActionRow(
                        device = d,
                        accent = accent,
                        primaryLabel = if (d.isConnected) "Desconectar" else "Conectar",
                        secondaryLabel = "Probar SPP",
                        onSecondaryClick = { onProbeSpp(d.address) },
                        onPrimaryClick = {
                            if (d.isConnected) onDisconnectDevice(d.address) else onConnectDevice(d.address)
                        }
                    )
                }
            }

            // Discovered devices from in-app scan
            if (state.discoveredDevices.isNotEmpty() || state.isScanning) {
                Spacer(modifier = Modifier.height(6.dp))
                Text(
                    text = if (state.isScanning) {
                        "Buscando dispositivos cercanos (${state.discoveredDevices.size})..."
                    } else {
                        "Dispositivos encontrados (${state.discoveredDevices.size})"
                    },
                    style = MaterialTheme.typography.titleMedium,
                    color = StereoAccentCyan
                )
                state.discoveredDevices.forEach { d ->
                    DeviceActionRow(
                        device = d,
                        accent = StereoAccentCyan,
                        primaryLabel = "Emparejar",
                        onPrimaryClick = { onPairDevice(d.address) }
                    )
                }
            }

            // Vendor Q9 BT app shortcuts + fallback hidden Android BT settings
            Spacer(modifier = Modifier.height(6.dp))
            if (state.vendorBtApps.isNotEmpty()) {
                Text(
                    text = "Apps Bluetooth/Q9 detectadas:",
                    style = MaterialTheme.typography.labelLarge,
                    color = StereoTextSecondary
                )
                state.vendorBtApps.take(6).forEach { (label, pkg) ->
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = label,
                                style = MaterialTheme.typography.bodyMedium.copy(fontWeight = FontWeight.Medium),
                                color = StereoTextPrimary
                            )
                            Text(
                                text = pkg,
                                style = MaterialTheme.typography.labelSmall.copy(fontFamily = FontFamily.Monospace),
                                color = StereoTextMuted
                            )
                        }
                        OutlinedButton(onClick = { onOpenVendorBtApp(pkg) }) {
                            Text("Abrir")
                        }
                    }
                }
            }
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                OutlinedButton(onClick = onInspectNwd) {
                    Text("Inspeccionar NWD")
                }
                OutlinedButton(onClick = onOpenBluetoothSettings) {
                    Text("Ajustes BT Android")
                }
            }
        }

        // Row 2: Connected Device + Track Metadata
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(16.dp)
        ) {
            InfoSectionCard(
                title = "Dispositivo conectado",
                accent = accent,
                modifier = Modifier.weight(1f)
            ) {
                InfoRow("Nombre", device?.name.orEmpty().ifBlank { "Ninguno" })
                InfoRow("Sistema probable", device?.possibleOs.orEmpty().ifBlank { "—" })
                InfoRow("Alias", device?.alias.orEmpty().ifBlank { "—" })
                InfoRow("Dirección MAC", device?.address.orEmpty().ifBlank { "—" })
                InfoRow("Clase BT", device?.deviceClass.orEmpty().ifBlank { "—" })
                InfoRow("Batería reportada", device?.batteryLevel?.let { "$it%" } ?: "No reportada")
                InfoRow("Audio A2DP Sink", device?.a2dpSinkState ?: "—")
                InfoRow("Control AVRCP", device?.avrcpControllerState ?: "—")
                InfoRow("Estado vínculo", device?.bondState ?: "—")
            }

            InfoSectionCard(
                title = "Metadatos de la pista",
                accent = accent,
                modifier = Modifier.weight(1f)
            ) {
                InfoRow("Título", track.title.ifBlank { "—" })
                InfoRow("Artista", track.artist.ifBlank { "—" })
                InfoRow("Álbum", track.album.ifBlank { "—" })
                InfoRow("Artista álbum", track.albumArtist.ifBlank { "—" })
                InfoRow("Género", track.genre.ifBlank { "—" })
                InfoRow("Compositor / Autor", listOf(track.composer, track.writer).filter { it.isNotBlank() }.joinToString(" / ").ifBlank { "—" })
                InfoRow("Fecha / Año", track.date.ifBlank { if (track.year > 0) track.year.toString() else "—" })
                InfoRow(
                    "Pista / Disco",
                    buildString {
                        if (track.trackNumber > 0) {
                            append(track.trackNumber)
                            if (track.numTracks > 0) append("/${track.numTracks}")
                        } else append("—")
                        if (track.discNumber > 0) append(" · Disco ${track.discNumber}")
                    }
                )
                InfoRow(
                    "Duración / Posición",
                    "${TimeFormat.formatMs(state.positionMs)} / ${if (track.durationMs > 0) TimeFormat.formatMs(track.durationMs) else "—"}"
                )
                InfoRow(
                    "Carátula recibida",
                    if (track.artwork != null) "${track.artworkWidth}×${track.artworkHeight} px (${track.artworkSource})"
                    else "Sin carátula transmitida"
                )
                InfoRow("Calificación", track.ratingText.ifBlank { "—" })
            }
        }

        // Row 3: Session + Actions + Extra Raw Fields
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(16.dp)
        ) {
            InfoSectionCard(
                title = "Sesión y capacidades",
                accent = accent,
                modifier = Modifier.weight(1f)
            ) {
                InfoRow("Estado reproductor", state.playbackStatus.name)
                InfoRow("Velocidad", "${state.playbackSpeed}x")
                InfoRow("Origen sesión", status.activeSessionSourceLabel.ifBlank { "—" })
                InfoRow("Paquete fuente", status.activeSessionPackage.ifBlank { "—" })
                InfoRow("AVRCP Browser", if (status.mediaBrowserConnected) "Conectado" else "No disponible")
                InfoRow("Servicio Browser", status.mediaBrowserServiceName.ifBlank { "—" })
                InfoRow("Último broadcast", status.lastBroadcastAction.ifBlank { "—" })
                InfoRow(
                    "Comandos soportados",
                    state.supportedActions.describe().joinToString(", ").ifBlank { "Estándar" }
                )
                InfoRow("Máscara actions", "0x${state.supportedActions.rawActionsMask.toString(16).uppercase()}")
                if (state.availableSessions.isNotEmpty()) {
                    InfoRow("Sesiones activas", state.availableSessions.joinToString("\n"))
                }
            }

            InfoSectionCard(
                title = "Campos extra y registro",
                accent = accent,
                modifier = Modifier.weight(1f)
            ) {
                if (track.extraFields.isNotEmpty()) {
                    track.extraFields.entries.take(12).forEach { (k, v) ->
                        InfoRow(k, v)
                    }
                } else {
                    Text(
                        text = "Sin campos adicionales reportados aún.",
                        style = MaterialTheme.typography.bodyMedium,
                        color = StereoTextMuted
                    )
                }

                Spacer(modifier = Modifier.height(10.dp))
                Text(
                    text = "Eventos recientes",
                    style = MaterialTheme.typography.labelLarge,
                    color = accent
                )
                Spacer(modifier = Modifier.height(6.dp))
                if (state.rawEventLog.isEmpty()) {
                    Text(
                        text = "Sin eventos registrados todavía.",
                        style = MaterialTheme.typography.bodyMedium,
                        color = StereoTextMuted
                    )
                } else {
                    state.rawEventLog.take(8).forEach { line ->
                        Text(
                            text = line,
                            style = MaterialTheme.typography.labelSmall.copy(fontFamily = FontFamily.Monospace),
                            color = StereoTextSecondary,
                            modifier = Modifier.padding(vertical = 2.dp)
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun DeviceActionRow(
    device: BluetoothDeviceInfo,
    accent: Color,
    primaryLabel: String,
    secondaryLabel: String? = null,
    onSecondaryClick: (() -> Unit)? = null,
    onPrimaryClick: () -> Unit
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(14.dp))
            .background(
                if (device.isConnected) accent.copy(alpha = 0.14f)
                else StereoBgCardElevated.copy(alpha = 0.65f)
            )
            .border(
                1.dp,
                if (device.isConnected) StereoAccentEmerald.copy(alpha = 0.5f)
                else StereoOutline.copy(alpha = 0.5f),
                RoundedCornerShape(14.dp)
            )
            .padding(horizontal = 14.dp, vertical = 10.dp),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically
    ) {
        Column(modifier = Modifier.weight(1f)) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Text(
                    text = device.name,
                    style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.SemiBold),
                    color = StereoTextPrimary
                )
                if (device.isConnected) {
                    Text(
                        text = "CONECTADO",
                        style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.Bold),
                        color = StereoAccentEmerald
                    )
                }
            }
            Text(
                text = buildString {
                    append(device.possibleOs)
                    append(" · ")
                    append(device.address)
                    append(" · ")
                    append(device.deviceClass)
                    device.batteryLevel?.let { append(" · Bat $it%") }
                },
                style = MaterialTheme.typography.bodyMedium,
                color = StereoTextSecondary
            )
            if (device.uuids.isNotEmpty()) {
                Text(
                    text = "Perfiles: ${device.uuids.take(6).joinToString(", ")}",
                    style = MaterialTheme.typography.labelSmall,
                    color = StereoTextMuted
                )
            }
        }
        Spacer(modifier = Modifier.width(10.dp))
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            if (secondaryLabel != null && onSecondaryClick != null) {
                OutlinedButton(onClick = onSecondaryClick) {
                    Text(secondaryLabel)
                }
            }
            if (device.isConnected) {
                OutlinedButton(onClick = onPrimaryClick) {
                    Text(primaryLabel)
                }
            } else {
                Button(
                    onClick = onPrimaryClick,
                    colors = ButtonDefaults.buttonColors(containerColor = accent)
                ) {
                    Text(primaryLabel, color = Color(0xFF070B14))
                }
            }
        }
    }
}

@Composable
private fun InfoSectionCard(
    title: String,
    accent: Color,
    modifier: Modifier = Modifier,
    content: @Composable () -> Unit
) {
    Column(
        modifier = modifier
            .clip(RoundedCornerShape(20.dp))
            .background(StereoBgCard.copy(alpha = 0.78f))
            .border(1.dp, StereoOutline.copy(alpha = 0.65f), RoundedCornerShape(20.dp))
            .padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp)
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
private fun InfoRow(label: String, value: String) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.Top
    ) {
        Text(
            text = label,
            style = MaterialTheme.typography.bodyMedium,
            color = StereoTextMuted,
            modifier = Modifier.weight(0.42f)
        )
        Spacer(modifier = Modifier.width(8.dp))
        Text(
            text = value,
            style = MaterialTheme.typography.bodyMedium.copy(fontWeight = FontWeight.Medium),
            color = StereoTextPrimary,
            modifier = Modifier.weight(0.58f)
        )
    }
}

@Preview(
    name = "Datos Bluetooth y Metadatos",
    widthDp = 1024,
    heightDp = 600,
    showBackground = true,
    backgroundColor = 0xFF070B14
)
@Composable
private fun BluetoothInfoScreenPreview() {
    AppMusicEsteroTheme {
        BluetoothInfoScreen(
            state = StereoPreviewData.playingState,
            onRefresh = {},
            onStartScan = {},
            onStopScan = {},
            onConnectDevice = {},
            onDisconnectDevice = {},
            onProbeSpp = {},
            onPairDevice = {},
            onOpenBluetoothSettings = {},
            onOpenVendorBtApp = {},
            onInspectNwd = {}
        )
    }
}
