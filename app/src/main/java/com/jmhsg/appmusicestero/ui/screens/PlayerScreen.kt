package com.jmhsg.appmusicestero.ui.screens

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import com.jmhsg.appmusicestero.R
import com.jmhsg.appmusicestero.model.AudioVisualizerData
import com.jmhsg.appmusicestero.model.StereoUiState
import com.jmhsg.appmusicestero.ui.components.AlbumArtCard
import com.jmhsg.appmusicestero.ui.components.EqualizerBars
import com.jmhsg.appmusicestero.ui.components.KaraokeLyricsBox
import com.jmhsg.appmusicestero.ui.components.MarqueeText
import com.jmhsg.appmusicestero.ui.components.PlaybackControlsRow
import com.jmhsg.appmusicestero.ui.components.TrackSeekBar
import com.jmhsg.appmusicestero.ui.preview.StereoPreviewData
import com.jmhsg.appmusicestero.ui.theme.AppMusicEsteroTheme
import com.jmhsg.appmusicestero.ui.theme.StereoAccentCyan
import com.jmhsg.appmusicestero.ui.theme.StereoAccentEmerald
import com.jmhsg.appmusicestero.ui.theme.StereoBgCard
import com.jmhsg.appmusicestero.ui.theme.StereoOutline
import com.jmhsg.appmusicestero.ui.theme.StereoTextPrimary
import com.jmhsg.appmusicestero.ui.theme.StereoTextSecondary
import kotlinx.coroutines.flow.StateFlow

@Composable
fun PlayerScreen(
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
    onOpenBluetoothSettings: () -> Unit,
    onOpenNotificationSettings: () -> Unit,
    onEnableDemo: () -> Unit,
    modifier: Modifier = Modifier,
    visualizerFlow: StateFlow<AudioVisualizerData>? = null,
    onRequestAudioPermission: (() -> Unit)? = null
) {
    val accent = state.palette.primary
    val showSeekControls = !state.connectionStatus.activeSessionSourceLabel.startsWith("NWD")

    BoxWithConstraints(modifier = modifier.fillMaxSize()) {
        val isLandscape = maxWidth > maxHeight && maxWidth >= 600.dp

        if (isLandscape) {
            Row(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(horizontal = 18.dp, vertical = 10.dp),
                horizontalArrangement = Arrangement.spacedBy(22.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                // Left column: Larger Album Art / Waveform
                Column(
                    modifier = Modifier
                        .weight(0.47f)
                        .fillMaxHeight(),
                    verticalArrangement = Arrangement.Center,
                    horizontalAlignment = Alignment.CenterHorizontally
                ) {
                    LiveAlbumArtCard(
                        state = state,
                        visualizerFlow = visualizerFlow,
                        onRequestAudioPermission = onRequestAudioPermission,
                        modifier = Modifier.widthIn(max = 440.dp)
                    )
                }

                // Right column: Metadata + Karaoke Lyrics + Seek + Controls
                Column(
                    modifier = Modifier
                        .weight(0.53f)
                        .fillMaxHeight(),
                    verticalArrangement = Arrangement.SpaceBetween
                ) {
                    TrackHeaderBlock(
                        state = state,
                        accent = accent,
                        onOpenBluetoothSettings = onOpenBluetoothSettings,
                        onOpenNotificationSettings = onOpenNotificationSettings,
                        onEnableDemo = onEnableDemo
                    )

                    if (state.track.hasTrackInfo) {
                        KaraokeLyricsBox(
                            lyrics = state.lyrics,
                            isSynced = state.lyricsSynced,
                            statusText = state.lyricsStatus,
                            positionMs = state.positionMs,
                            accentColor = accent,
                            modifier = Modifier
                                .weight(1f)
                                .padding(vertical = 8.dp)
                        )
                    } else {
                        Spacer(modifier = Modifier.weight(1f))
                    }

                    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        TrackSeekBar(
                            positionMs = state.positionMs,
                            durationMs = state.track.durationMs,
                            showRemaining = state.showRemainingTime,
                            accentColor = accent,
                            onSeek = onSeek,
                            onToggleRemaining = onToggleRemaining
                        )

                        PlaybackControlsRow(
                            status = state.playbackStatus,
                            shuffleMode = state.shuffleMode,
                            repeatMode = state.repeatMode,
                            accentColor = accent,
                            onPrevious = onPrevious,
                            onRewind = { onSeekRelative(-10_000L) },
                            onPlayPause = onPlayPause,
                            onForward = { onSeekRelative(10_000L) },
                            onNext = onNext,
                            onToggleShuffle = onToggleShuffle,
                            onCycleRepeat = onCycleRepeat,
                            onStop = onStop,
                            showSeekControls = showSeekControls,
                            compact = true
                        )
                    }
                }
            }
        } else {
            // Portrait / compact layout
            Column(
                modifier = Modifier
                    .fillMaxSize()
                    .verticalScroll(rememberScrollState())
                    .padding(horizontal = 20.dp, vertical = 14.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(18.dp)
            ) {
                LiveAlbumArtCard(
                    state = state,
                    visualizerFlow = visualizerFlow,
                    onRequestAudioPermission = onRequestAudioPermission,
                    modifier = Modifier.widthIn(max = 310.dp)
                )

                TrackHeaderBlock(
                    state = state,
                    accent = accent,
                    onOpenBluetoothSettings = onOpenBluetoothSettings,
                    onOpenNotificationSettings = onOpenNotificationSettings,
                    onEnableDemo = onEnableDemo
                )

                TrackSeekBar(
                    positionMs = state.positionMs,
                    durationMs = state.track.durationMs,
                    showRemaining = state.showRemainingTime,
                    accentColor = accent,
                    onSeek = onSeek,
                    onToggleRemaining = onToggleRemaining
                )

                PlaybackControlsRow(
                    status = state.playbackStatus,
                    shuffleMode = state.shuffleMode,
                    repeatMode = state.repeatMode,
                    accentColor = accent,
                    onPrevious = onPrevious,
                    onRewind = { onSeekRelative(-10_000L) },
                    onPlayPause = onPlayPause,
                    onForward = { onSeekRelative(10_000L) },
                    onNext = onNext,
                    onToggleShuffle = onToggleShuffle,
                    onCycleRepeat = onCycleRepeat,
                    onStop = onStop,
                    showSeekControls = showSeekControls,
                    compact = false
                )
            }
        }
    }
}

@Composable
private fun LiveAlbumArtCard(
    state: StereoUiState,
    visualizerFlow: StateFlow<AudioVisualizerData>?,
    onRequestAudioPermission: (() -> Unit)?,
    modifier: Modifier = Modifier
) {
    val visualizer = if (visualizerFlow != null) {
        val collected by visualizerFlow.collectAsState()
        collected
    } else {
        AudioVisualizerData()
    }
    AlbumArtCard(
        artwork = state.track.artwork,
        palette = state.palette,
        isPlaying = state.playbackStatus.isPlaying,
        artworkSource = state.track.artworkSource,
        visualizer = visualizer,
        hasAudioPermission = state.connectionStatus.hasAudioPermission,
        onRequestAudioPermission = onRequestAudioPermission,
        modifier = modifier
    )
}

@Composable
private fun TrackHeaderBlock(
    state: StereoUiState,
    accent: Color,
    onOpenBluetoothSettings: () -> Unit,
    onOpenNotificationSettings: () -> Unit,
    onEnableDemo: () -> Unit
) {
    val track = state.track

    Column(
        modifier = Modifier.fillMaxWidth(),
        verticalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        // Metadata badges row (source, genre, track #, year)
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            EqualizerBars(
                isPlaying = state.playbackStatus.isPlaying,
                accentColor = accent
            )
            val sourceLabel = when {
                state.isDemoMode -> "SIMULACIÓN AVRCP"
                state.connectionStatus.activeSessionSourceLabel.isNotBlank() ->
                    state.connectionStatus.activeSessionSourceLabel.uppercase()
                state.connectedDevice != null -> "AUDIO BLUETOOTH"
                else -> "ESPERANDO BLUETOOTH"
            }
            MetaPill(
                text = sourceLabel,
                color = if (state.playbackStatus.isPlaying) StereoAccentEmerald else accent
            )
            if (track.genre.isNotBlank()) {
                MetaPill(text = track.genre, color = StereoTextSecondary)
            }
            if (track.trackNumber > 0L) {
                val trackLabel = if (track.numTracks > 0L) {
                    "#${track.trackNumber}/${track.numTracks}"
                } else {
                    "#${track.trackNumber}"
                }
                MetaPill(text = trackLabel, color = StereoTextSecondary)
            }
            if (track.year > 0L) {
                MetaPill(text = track.year.toString(), color = StereoTextSecondary)
            }
        }

        if (track.hasTrackInfo) {
            MarqueeText(
                text = track.title.ifBlank { "Sin título" },
                style = MaterialTheme.typography.displaySmall,
                color = StereoTextPrimary,
                modifier = Modifier.fillMaxWidth()
            )
            MarqueeText(
                text = track.artist.ifBlank { "Artista desconocido" },
                style = MaterialTheme.typography.headlineSmall.copy(fontWeight = FontWeight.Medium),
                color = accent,
                modifier = Modifier.fillMaxWidth()
            )
            val subLine = listOfNotNull(
                track.album.takeIf { it.isNotBlank() },
                track.ratingText.takeIf { it.isNotBlank() }
            ).joinToString(" · ")
            if (subLine.isNotBlank()) {
                MarqueeText(
                    text = subLine,
                    style = MaterialTheme.typography.titleMedium,
                    color = StereoTextSecondary,
                    modifier = Modifier.fillMaxWidth()
                )
            }
        } else {
            Text(
                text = if (state.connectedDevice != null) {
                    "Conectado a ${state.connectedDevice.name}"
                } else {
                    "Esperando conexión Bluetooth"
                },
                style = MaterialTheme.typography.headlineLarge,
                color = StereoTextPrimary
            )
            Text(
                text = "Empareja tu teléfono Android o iPhone y reproduce música para ver título, artista, álbum y carátula automáticamente.",
                style = MaterialTheme.typography.bodyLarge,
                color = StereoTextSecondary
            )
            Spacer(modifier = Modifier.height(6.dp))
            Row(
                horizontalArrangement = Arrangement.spacedBy(10.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Button(
                    onClick = onOpenBluetoothSettings,
                    colors = ButtonDefaults.buttonColors(containerColor = StereoAccentCyan)
                ) {
                    Icon(
                        painter = painterResource(R.drawable.ic_bluetooth),
                        contentDescription = null,
                        modifier = Modifier.size(18.dp)
                    )
                    Spacer(modifier = Modifier.width(6.dp))
                    Text("Bluetooth")
                }
                if (!state.connectionStatus.hasNotificationListenerPermission) {
                    OutlinedButton(onClick = onOpenNotificationSettings) {
                        Text("Permitir lectura BT")
                    }
                }
                OutlinedButton(onClick = onEnableDemo) {
                    Text("Probar demo")
                }
            }
        }
    }
}

@Composable
private fun MetaPill(
    text: String,
    color: Color
) {
    Text(
        text = text,
        style = MaterialTheme.typography.labelMedium,
        color = color,
        modifier = Modifier
            .clip(RoundedCornerShape(50))
            .background(StereoBgCard.copy(alpha = 0.72f))
            .border(1.dp, StereoOutline.copy(alpha = 0.7f), RoundedCornerShape(50))
            .padding(horizontal = 10.dp, vertical = 4.dp)
    )
}

@Preview(
    name = "Estéreo Horizontal - Reproduciendo",
    widthDp = 1024,
    heightDp = 600,
    showBackground = true,
    backgroundColor = 0xFF070B14
)
@Composable
private fun PlayerScreenLandscapePlayingPreview() {
    AppMusicEsteroTheme {
        PlayerScreen(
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
            onOpenBluetoothSettings = {},
            onOpenNotificationSettings = {},
            onEnableDemo = {}
        )
    }
}

@Preview(
    name = "Estéreo Horizontal - Esperando BT",
    widthDp = 1024,
    heightDp = 600,
    showBackground = true,
    backgroundColor = 0xFF070B14
)
@Composable
private fun PlayerScreenLandscapeWaitingPreview() {
    AppMusicEsteroTheme {
        PlayerScreen(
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
            onOpenBluetoothSettings = {},
            onOpenNotificationSettings = {},
            onEnableDemo = {}
        )
    }
}

@Preview(
    name = "Teléfono Vertical - Reproduciendo",
    widthDp = 412,
    heightDp = 915,
    showBackground = true,
    backgroundColor = 0xFF070B14
)
@Composable
private fun PlayerScreenPortraitPlayingPreview() {
    AppMusicEsteroTheme {
        PlayerScreen(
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
            onOpenBluetoothSettings = {},
            onOpenNotificationSettings = {},
            onEnableDemo = {}
        )
    }
}
