package com.jmhsg.appmusicestero.ui

import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.tween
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
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalInspectionMode
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import com.jmhsg.appmusicestero.R
import com.jmhsg.appmusicestero.model.AudioVisualizerData
import com.jmhsg.appmusicestero.model.BrowseMediaItem
import com.jmhsg.appmusicestero.model.StereoUiState
import com.jmhsg.appmusicestero.ui.preview.StereoPreviewData
import com.jmhsg.appmusicestero.ui.screens.BluetoothInfoScreen
import com.jmhsg.appmusicestero.ui.screens.BrowseScreen
import com.jmhsg.appmusicestero.ui.screens.PlayerScreen
import com.jmhsg.appmusicestero.ui.screens.SettingsScreen
import com.jmhsg.appmusicestero.ui.theme.AppMusicEsteroTheme
import com.jmhsg.appmusicestero.ui.theme.StereoAccentEmerald
import com.jmhsg.appmusicestero.ui.theme.StereoBgCard
import com.jmhsg.appmusicestero.ui.theme.StereoBgDeep
import com.jmhsg.appmusicestero.ui.theme.StereoOutline
import com.jmhsg.appmusicestero.ui.theme.StereoTextMuted
import com.jmhsg.appmusicestero.ui.theme.StereoTextPrimary
import com.jmhsg.appmusicestero.ui.theme.StereoTextSecondary
import com.jmhsg.appmusicestero.viewmodel.StereoViewModel
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.StateFlow
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

enum class StereoTab(val label: String, val iconRes: Int) {
    PLAYER("Reproductor", R.drawable.ic_music_note),
    BROWSE("Cola BT", R.drawable.ic_queue_music),
    INFO("Datos BT", R.drawable.ic_info),
    SETTINGS("Ajustes", R.drawable.ic_settings)
}

@Composable
fun StereoApp(
    state: StereoUiState,
    viewModel: StereoViewModel,
    onRequestBluetoothPermission: () -> Unit,
    onRequestAudioPermission: () -> Unit,
    onOpenBluetoothSettings: () -> Unit,
    onOpenVendorBtApp: (String) -> Unit,
    onOpenNotificationSettings: () -> Unit
) {
    StereoAppContent(
        state = state,
        visualizerFlow = viewModel.visualizerState,
        onPlayPause = viewModel::togglePlayPause,
        onNext = viewModel::skipNext,
        onPrevious = viewModel::skipPrevious,
        onStop = viewModel::stopPlayback,
        onSeek = viewModel::seekTo,
        onSeekRelative = viewModel::seekRelative,
        onToggleShuffle = viewModel::toggleShuffle,
        onCycleRepeat = viewModel::cycleRepeatMode,
        onToggleRemaining = viewModel::toggleRemainingTime,
        onOpenBrowseItem = viewModel::openBrowseItem,
        onNavigateBrowseBack = viewModel::navigateBrowseBack,
        onPlayFromQueue = viewModel::playFromQueue,
        onRefreshAll = viewModel::refreshAll,
        onStartScan = viewModel::startScan,
        onStopScan = viewModel::stopScan,
        onConnectDevice = viewModel::connectDevice,
        onDisconnectDevice = viewModel::disconnectDevice,
        onProbeSpp = viewModel::probeSpp,
        onPairDevice = viewModel::pairDevice,
        onInspectNwdPackage = viewModel::inspectNwdPackage,
        onSetDemoMode = viewModel::setDemoMode,
        onSetKeepScreenOn = viewModel::setKeepScreenOn,
        onSetLockLandscape = viewModel::setLockLandscape,
        onSetAutoPreferBluetoothSession = viewModel::setAutoPreferBluetoothSession,
        onExportNwdApks = viewModel::exportNwdApks,
        onRequestBluetoothPermission = onRequestBluetoothPermission,
        onRequestAudioPermission = onRequestAudioPermission,
        onOpenBluetoothSettings = onOpenBluetoothSettings,
        onOpenVendorBtApp = onOpenVendorBtApp,
        onOpenNotificationSettings = onOpenNotificationSettings
    )
}

@Composable
fun StereoAppContent(
    state: StereoUiState,
    onPlayPause: () -> Unit,
    onNext: () -> Unit,
    onPrevious: () -> Unit,
    onStop: () -> Unit,
    onSeek: (Long) -> Unit,
    onSeekRelative: (Long) -> Unit,
    onToggleShuffle: () -> Unit,
    onCycleRepeat: () -> Unit,
    onToggleRemaining: () -> Unit,
    onOpenBrowseItem: (BrowseMediaItem) -> Unit,
    onNavigateBrowseBack: () -> Unit,
    onPlayFromQueue: (Long) -> Unit,
    onRefreshAll: () -> Unit,
    onStartScan: () -> Unit,
    onStopScan: () -> Unit,
    onConnectDevice: (String) -> Unit,
    onDisconnectDevice: (String) -> Unit,
    onProbeSpp: (String) -> Unit,
    onPairDevice: (String) -> Unit,
    onInspectNwdPackage: () -> Unit,
    onSetDemoMode: (Boolean) -> Unit,
    onSetKeepScreenOn: (Boolean) -> Unit,
    onSetLockLandscape: (Boolean) -> Unit,
    onSetAutoPreferBluetoothSession: (Boolean) -> Unit,
    onExportNwdApks: () -> Unit,
    onRequestBluetoothPermission: () -> Unit,
    onOpenBluetoothSettings: () -> Unit,
    onOpenVendorBtApp: (String) -> Unit,
    onOpenNotificationSettings: () -> Unit,
    initialTab: StereoTab = StereoTab.PLAYER,
    visualizerFlow: StateFlow<AudioVisualizerData>? = null,
    onRequestAudioPermission: () -> Unit = {}
) {
    var currentTab by rememberSaveable { mutableStateOf(initialTab) }

    val primaryGlow by animateColorAsState(
        targetValue = state.palette.primary,
        animationSpec = tween(700),
        label = "primaryGlow"
    )
    val secondaryGlow by animateColorAsState(
        targetValue = state.palette.secondary,
        animationSpec = tween(700),
        label = "secondaryGlow"
    )

    // Dynamic ambient backdrop inspired by Android Auto / CarPlay
    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(StereoBgDeep)
            .background(
                Brush.radialGradient(
                    colors = listOf(primaryGlow.copy(alpha = 0.24f), Color.Transparent),
                    center = Offset(220f, 260f),
                    radius = 900f
                )
            )
            .background(
                Brush.radialGradient(
                    colors = listOf(secondaryGlow.copy(alpha = 0.2f), Color.Transparent),
                    center = Offset(1100f, 620f),
                    radius = 850f
                )
            )
    ) {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .safeDrawingPadding()
        ) {
            StereoTopBar(
                state = state,
                currentTab = currentTab,
                accent = primaryGlow,
                onSelectTab = { currentTab = it },
                onDeviceClick = { currentTab = StereoTab.INFO }
            )

            Box(modifier = Modifier.weight(1f)) {
                when (currentTab) {
                    StereoTab.PLAYER -> PlayerScreen(
                        state = state,
                        onPlayPause = onPlayPause,
                        onNext = onNext,
                        onPrevious = onPrevious,
                        onStop = onStop,
                        onSeek = onSeek,
                        onSeekRelative = onSeekRelative,
                        onToggleShuffle = onToggleShuffle,
                        onCycleRepeat = onCycleRepeat,
                        onToggleRemaining = onToggleRemaining,
                        onOpenBluetoothSettings = { currentTab = StereoTab.INFO },
                        onOpenNotificationSettings = onOpenNotificationSettings,
                        onEnableDemo = { onSetDemoMode(true) },
                        visualizerFlow = visualizerFlow,
                        onRequestAudioPermission = onRequestAudioPermission
                    )

                    StereoTab.BROWSE -> BrowseScreen(
                        state = state,
                        onOpenBrowseItem = { item ->
                            onOpenBrowseItem(item)
                            if (item.isPlayable) currentTab = StereoTab.PLAYER
                        },
                        onNavigateBack = onNavigateBrowseBack,
                        onPlayQueueItem = { id ->
                            onPlayFromQueue(id)
                            currentTab = StereoTab.PLAYER
                        }
                    )

                    StereoTab.INFO -> BluetoothInfoScreen(
                        state = state,
                        onRefresh = onRefreshAll,
                        onStartScan = {
                            if (!state.connectionStatus.hasBluetoothPermission) {
                                onRequestBluetoothPermission()
                            } else {
                                onStartScan()
                            }
                        },
                        onStopScan = onStopScan,
                        onConnectDevice = onConnectDevice,
                        onDisconnectDevice = onDisconnectDevice,
                        onProbeSpp = onProbeSpp,
                        onPairDevice = onPairDevice,
                        onOpenBluetoothSettings = onOpenBluetoothSettings,
                        onOpenVendorBtApp = onOpenVendorBtApp,
                        onInspectNwd = onInspectNwdPackage
                    )

                    StereoTab.SETTINGS -> SettingsScreen(
                        state = state,
                        onRequestBluetoothPermission = onRequestBluetoothPermission,
                        onRequestAudioPermission = onRequestAudioPermission,
                        onOpenNotificationSettings = onOpenNotificationSettings,
                        onOpenBluetoothSettings = onOpenBluetoothSettings,
                        onSetDemoMode = onSetDemoMode,
                        onSetKeepScreenOn = onSetKeepScreenOn,
                        onSetLockLandscape = onSetLockLandscape,
                        onSetAutoPreferBt = onSetAutoPreferBluetoothSession,
                        onExportNwdApks = onExportNwdApks
                    )
                }
            }
        }
    }
}

@Composable
private fun StereoTopBar(
    state: StereoUiState,
    currentTab: StereoTab,
    accent: Color,
    onSelectTab: (StereoTab) -> Unit,
    onDeviceClick: () -> Unit
) {
    val isInspection = LocalInspectionMode.current
    var clockText by remember { mutableStateOf(if (isInspection) "14:35" else "") }
    LaunchedEffect(isInspection) {
        if (!isInspection) {
            val formatter = SimpleDateFormat("HH:mm", Locale.getDefault())
            while (true) {
                clockText = formatter.format(Date())
                delay(15_000L)
            }
        }
    }

    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 20.dp, vertical = 10.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.SpaceBetween
    ) {
        // Connected device pill
        Row(
            modifier = Modifier
                .clip(RoundedCornerShape(50))
                .background(StereoBgCard.copy(alpha = 0.78f))
                .border(1.dp, StereoOutline.copy(alpha = 0.7f), RoundedCornerShape(50))
                .clickable(onClick = onDeviceClick)
                .padding(horizontal = 14.dp, vertical = 8.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            Box(
                modifier = Modifier
                    .size(8.dp)
                    .clip(CircleShape)
                    .background(if (state.connectedDevice != null) StereoAccentEmerald else StereoTextMuted)
            )
            Icon(
                painter = painterResource(R.drawable.ic_bluetooth),
                contentDescription = null,
                tint = if (state.connectedDevice != null) accent else StereoTextSecondary,
                modifier = Modifier.size(16.dp)
            )
            Text(
                text = state.connectedDevice?.name ?: "Sin dispositivo BT",
                style = MaterialTheme.typography.labelLarge,
                color = StereoTextPrimary,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
            val battery = state.connectedDevice?.batteryLevel
            if (battery != null) {
                Icon(
                    painter = painterResource(R.drawable.ic_battery),
                    contentDescription = null,
                    tint = StereoAccentEmerald,
                    modifier = Modifier.size(14.dp)
                )
                Text(
                    text = "$battery%",
                    style = MaterialTheme.typography.labelMedium,
                    color = StereoTextSecondary
                )
            }
        }

        // Navigation tabs
        Row(
            modifier = Modifier
                .clip(RoundedCornerShape(50))
                .background(StereoBgCard.copy(alpha = 0.72f))
                .border(1.dp, StereoOutline.copy(alpha = 0.6f), RoundedCornerShape(50))
                .padding(4.dp),
            horizontalArrangement = Arrangement.spacedBy(4.dp)
        ) {
            StereoTab.entries.forEach { tab ->
                val selected = tab == currentTab
                Row(
                    modifier = Modifier
                        .clip(RoundedCornerShape(50))
                        .background(if (selected) accent.copy(alpha = 0.2f) else Color.Transparent)
                        .clickable { onSelectTab(tab) }
                        .padding(horizontal = 14.dp, vertical = 8.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    Icon(
                        painter = painterResource(tab.iconRes),
                        contentDescription = tab.label,
                        tint = if (selected) accent else StereoTextSecondary,
                        modifier = Modifier.size(18.dp)
                    )
                    Text(
                        text = tab.label,
                        style = MaterialTheme.typography.labelLarge.copy(
                            fontWeight = if (selected) FontWeight.Bold else FontWeight.Medium
                        ),
                        color = if (selected) StereoTextPrimary else StereoTextSecondary
                    )
                }
            }
        }

        // Live stereo clock
        Spacer(modifier = Modifier.width(6.dp))
        Text(
            text = clockText,
            style = MaterialTheme.typography.titleLarge.copy(fontWeight = FontWeight.Bold),
            color = StereoTextPrimary
        )
    }
}

@Preview(
    name = "App Completa - Reproductor",
    widthDp = 1024,
    heightDp = 600,
    showBackground = true,
    backgroundColor = 0xFF070B14
)
@Composable
private fun StereoAppPlayerLandscapePreview() {
    AppMusicEsteroTheme {
        StereoAppContent(
            state = StereoPreviewData.playingState,
            onPlayPause = {},
            onNext = {},
            onPrevious = {},
            onStop = {},
            onSeek = {},
            onSeekRelative = {},
            onToggleShuffle = {},
            onCycleRepeat = {},
            onToggleRemaining = {},
            onOpenBrowseItem = {},
            onNavigateBrowseBack = {},
            onPlayFromQueue = {},
            onRefreshAll = {},
            onStartScan = {},
            onStopScan = {},
            onConnectDevice = {},
            onDisconnectDevice = {},
            onProbeSpp = {},
            onPairDevice = {},
            onInspectNwdPackage = {},
            onSetDemoMode = {},
            onSetKeepScreenOn = {},
            onSetLockLandscape = {},
            onSetAutoPreferBluetoothSession = {},
            onExportNwdApks = {},
            onRequestBluetoothPermission = {},
            onOpenBluetoothSettings = {},
            onOpenVendorBtApp = {},
            onOpenNotificationSettings = {},
            initialTab = StereoTab.PLAYER
        )
    }
}

@Preview(
    name = "App Completa - Esperando BT",
    widthDp = 1024,
    heightDp = 600,
    showBackground = true,
    backgroundColor = 0xFF070B14
)
@Composable
private fun StereoAppWaitingLandscapePreview() {
    AppMusicEsteroTheme {
        StereoAppContent(
            state = StereoPreviewData.waitingState,
            onPlayPause = {},
            onNext = {},
            onPrevious = {},
            onStop = {},
            onSeek = {},
            onSeekRelative = {},
            onToggleShuffle = {},
            onCycleRepeat = {},
            onToggleRemaining = {},
            onOpenBrowseItem = {},
            onNavigateBrowseBack = {},
            onPlayFromQueue = {},
            onRefreshAll = {},
            onStartScan = {},
            onStopScan = {},
            onConnectDevice = {},
            onDisconnectDevice = {},
            onProbeSpp = {},
            onPairDevice = {},
            onInspectNwdPackage = {},
            onSetDemoMode = {},
            onSetKeepScreenOn = {},
            onSetLockLandscape = {},
            onSetAutoPreferBluetoothSession = {},
            onExportNwdApks = {},
            onRequestBluetoothPermission = {},
            onOpenBluetoothSettings = {},
            onOpenVendorBtApp = {},
            onOpenNotificationSettings = {},
            initialTab = StereoTab.PLAYER
        )
    }
}
