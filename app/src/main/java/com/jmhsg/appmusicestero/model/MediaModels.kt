package com.jmhsg.appmusicestero.model

import android.graphics.Bitmap
import androidx.compose.ui.graphics.Color
import com.jmhsg.appmusicestero.ui.theme.StereoAccentBlue
import com.jmhsg.appmusicestero.ui.theme.StereoAccentCyan
import com.jmhsg.appmusicestero.ui.theme.StereoAccentIndigo

enum class PlaybackStatus {
    STOPPED,
    PLAYING,
    PAUSED,
    BUFFERING,
    FAST_FORWARDING,
    REWINDING,
    CONNECTING,
    NONE;

    val isPlaying: Boolean get() = this == PLAYING
    val isActive: Boolean
        get() = this == PLAYING || this == PAUSED || this == BUFFERING ||
            this == FAST_FORWARDING || this == REWINDING
}

enum class RepeatModeState {
    OFF,
    ONE,
    ALL;

    fun next(): RepeatModeState = when (this) {
        OFF -> ALL
        ALL -> ONE
        ONE -> OFF
    }
}

enum class ShuffleModeState {
    OFF,
    ON;

    fun toggle(): ShuffleModeState = if (this == OFF) ON else OFF
}

data class TrackMetadata(
    val title: String = "",
    val artist: String = "",
    val album: String = "",
    val albumArtist: String = "",
    val genre: String = "",
    val composer: String = "",
    val writer: String = "",
    val date: String = "",
    val year: Long = 0L,
    val trackNumber: Long = 0L,
    val numTracks: Long = 0L,
    val discNumber: Long = 0L,
    val durationMs: Long = 0L,
    val artwork: Bitmap? = null,
    val artworkSource: String = "",
    val artworkUri: String = "",
    val artworkWidth: Int = 0,
    val artworkHeight: Int = 0,
    val sourcePackage: String = "",
    val mediaId: String = "",
    val displaySubtitle: String = "",
    val displayDescription: String = "",
    val ratingText: String = "",
    val extraFields: Map<String, String> = emptyMap()
) {
    val hasTrackInfo: Boolean
        get() = title.isNotBlank() || artist.isNotBlank() || album.isNotBlank()
}

data class BluetoothDeviceInfo(
    val name: String = "",
    val address: String = "",
    val alias: String = "",
    val deviceClass: String = "",
    val bondState: String = "",
    val batteryLevel: Int? = null, // 0..100 when reported via HFP/vendor broadcast
    val isConnected: Boolean = false,
    val a2dpSinkState: String = "Desconocido",
    val avrcpControllerState: String = "Desconocido",
    val possibleOs: String = "",
    val uuids: List<String> = emptyList()
)

data class SupportedActions(
    val canPlay: Boolean = true,
    val canPause: Boolean = true,
    val canSkipNext: Boolean = true,
    val canSkipPrevious: Boolean = true,
    val canStop: Boolean = true,
    val canSeek: Boolean = false,
    val canFastForward: Boolean = false,
    val canRewind: Boolean = false,
    val canSetShuffle: Boolean = false,
    val canSetRepeat: Boolean = false,
    val rawActionsMask: Long = 0L
) {
    fun describe(): List<String> = buildList {
        if (canPlay) add("Play")
        if (canPause) add("Pause")
        if (canSkipPrevious) add("Anterior")
        if (canSkipNext) add("Siguiente")
        if (canStop) add("Stop")
        if (canSeek) add("Seek")
        if (canFastForward) add("Avance rápido")
        if (canRewind) add("Rebobinar")
        if (canSetShuffle) add("Aleatorio")
        if (canSetRepeat) add("Repetir")
    }
}

data class BrowseMediaItem(
    val mediaId: String,
    val title: String,
    val subtitle: String = "",
    val isBrowsable: Boolean = false,
    val isPlayable: Boolean = false,
    val artwork: Bitmap? = null
)

data class QueueEntry(
    val queueId: Long,
    val title: String,
    val subtitle: String = "",
    val isCurrent: Boolean = false
)

data class LyricLine(
    val timeMs: Long,
    val text: String
)

data class AmbientPalette(
    val primary: Color = StereoAccentCyan,
    val secondary: Color = StereoAccentIndigo,
    val tertiary: Color = StereoAccentBlue
)

data class AudioVisualizerData(
    val waveform: List<Float> = emptyList(),
    val bands: List<Float> = List(15) { 0f },
    val bassEnergy: Float = 0f,
    val midEnergy: Float = 0f,
    val trebleEnergy: Float = 0f,
    val beatPulse: Float = 0f,
    val isLiveSignal: Boolean = false
)

data class StereoConnectionStatus(
    val bluetoothEnabled: Boolean = false,
    val bluetoothSupported: Boolean = true,
    val hasBluetoothPermission: Boolean = false,
    val hasNotificationListenerPermission: Boolean = false,
    val hasAudioPermission: Boolean = false,
    val mediaBrowserConnected: Boolean = false,
    val mediaBrowserServiceName: String = "",
    val activeSessionPackage: String = "",
    val activeSessionSourceLabel: String = "",
    val lastBroadcastAction: String = "",
    val lastUpdateTimeMs: Long = 0L
)

data class StereoUiState(
    val isDemoMode: Boolean = false,
    val keepScreenOn: Boolean = true,
    val lockLandscape: Boolean = false,
    val showRemainingTime: Boolean = false,
    val autoPreferBluetoothSession: Boolean = true,
    val track: TrackMetadata = TrackMetadata(),
    val playbackStatus: PlaybackStatus = PlaybackStatus.NONE,
    val positionMs: Long = 0L,
    val bufferedPositionMs: Long = 0L,
    val playbackSpeed: Float = 1.0f,
    val repeatMode: RepeatModeState = RepeatModeState.OFF,
    val shuffleMode: ShuffleModeState = ShuffleModeState.OFF,
    val supportedActions: SupportedActions = SupportedActions(),
    val connectedDevice: BluetoothDeviceInfo? = null,
    val pairedDevices: List<BluetoothDeviceInfo> = emptyList(),
    val discoveredDevices: List<BluetoothDeviceInfo> = emptyList(),
    val isScanning: Boolean = false,
    val bluetoothFeedback: String = "",
    val vendorBtApps: List<Pair<String, String>> = emptyList(), // (label, packageName)
    val connectionStatus: StereoConnectionStatus = StereoConnectionStatus(),
    val palette: AmbientPalette = AmbientPalette(),
    val browseStack: List<Pair<String, String>> = emptyList(), // (mediaId, title)
    val browseItems: List<BrowseMediaItem> = emptyList(),
    val queueItems: List<QueueEntry> = emptyList(),
    val availableSessions: List<String> = emptyList(),
    val volumeCurrent: Int = 0,
    val volumeMax: Int = 15,
    val isMuted: Boolean = false,
    val lyrics: List<LyricLine> = emptyList(),
    val lyricsSynced: Boolean = false,
    val lyricsStatus: String = "",
    val rawEventLog: List<String> = emptyList()
)
