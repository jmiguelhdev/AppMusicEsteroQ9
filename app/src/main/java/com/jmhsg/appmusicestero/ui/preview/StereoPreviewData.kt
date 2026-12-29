package com.jmhsg.appmusicestero.ui.preview

import com.jmhsg.appmusicestero.model.AmbientPalette
import com.jmhsg.appmusicestero.model.BluetoothDeviceInfo
import com.jmhsg.appmusicestero.model.BrowseMediaItem
import com.jmhsg.appmusicestero.model.LyricLine
import com.jmhsg.appmusicestero.model.PlaybackStatus
import com.jmhsg.appmusicestero.model.QueueEntry
import com.jmhsg.appmusicestero.model.RepeatModeState
import com.jmhsg.appmusicestero.model.ShuffleModeState
import com.jmhsg.appmusicestero.model.StereoConnectionStatus
import com.jmhsg.appmusicestero.model.StereoUiState
import com.jmhsg.appmusicestero.model.SupportedActions
import com.jmhsg.appmusicestero.model.TrackMetadata
import com.jmhsg.appmusicestero.ui.theme.StereoAccentBlue
import com.jmhsg.appmusicestero.ui.theme.StereoAccentCyan
import com.jmhsg.appmusicestero.ui.theme.StereoAccentIndigo

internal object StereoPreviewData {

    val connectedPhone = BluetoothDeviceInfo(
        name = "iPhone 16 Pro",
        address = "AA:BB:CC:11:22:33",
        alias = "iPhone de Miguel",
        deviceClass = "Teléfono móvil",
        bondState = "Emparejado",
        batteryLevel = 84,
        isConnected = true,
        a2dpSinkState = "Conectado",
        avrcpControllerState = "Conectado",
        possibleOs = "iOS",
        uuids = listOf("A2DP Sink", "AVRCP", "HFP")
    )

    val secondaryPhone = BluetoothDeviceInfo(
        name = "Pixel 9 Pro",
        address = "DD:EE:FF:44:55:66",
        alias = "Pixel 9",
        deviceClass = "Teléfono móvil",
        bondState = "Emparejado",
        batteryLevel = null,
        isConnected = false,
        a2dpSinkState = "Desconectado",
        avrcpControllerState = "Desconectado",
        possibleOs = "Android",
        uuids = listOf("A2DP Sink", "AVRCP")
    )

    val sampleLyrics = listOf(
        LyricLine(12_000L, "Luces de neón en el parabrisas"),
        LyricLine(26_000L, "La autopista brilla bajo la lluvia"),
        LyricLine(40_000L, "Subimos el ritmo mientras cae la noche"),
        LyricLine(54_000L, "Kilómetros de música sin mirar atrás"),
        LyricLine(68_000L, "El horizonte marca el siguiente acorde")
    )

    val sampleQueue = listOf(
        QueueEntry(0L, "Midnight Drive", "Synthwave Collective · Neon Highway", isCurrent = true),
        QueueEntry(1L, "Costa Azul", "Cámara Lenta · Verano en Ruta", isCurrent = false),
        QueueEntry(2L, "Ciudad de Cristal", "Nocturna · Horizonte Sur", isCurrent = false),
        QueueEntry(3L, "Kilómetro 42", "Los Viajeros · Autopista Norte", isCurrent = false)
    )

    val sampleBrowseItems = listOf(
        BrowseMediaItem("folder_playlists", "Listas recientes", "4 listas sincronizadas", isBrowsable = true),
        BrowseMediaItem("track_1", "Midnight Drive", "Synthwave Collective — Neon Highway", isPlayable = true),
        BrowseMediaItem("track_2", "Costa Azul", "Cámara Lenta — Verano en Ruta", isPlayable = true),
        BrowseMediaItem("track_3", "Ciudad de Cristal", "Nocturna — Horizonte Sur", isPlayable = true)
    )

    val playingState = StereoUiState(
        isDemoMode = false,
        track = TrackMetadata(
            title = "Midnight Drive",
            artist = "Synthwave Collective",
            album = "Neon Highway",
            albumArtist = "Synthwave Collective",
            genre = "Synthwave",
            year = 2025L,
            trackNumber = 1L,
            numTracks = 12L,
            discNumber = 1L,
            durationMs = 224_000L,
            artworkSource = "AVRCP_BIP",
            ratingText = "Favorito",
            extraFields = mapOf(
                "PROTOCOL" to "AVRCP 1.6",
                "CODEC" to "AAC 256 kbps",
                "SAMPLE_RATE" to "44.1 kHz"
            )
        ),
        playbackStatus = PlaybackStatus.PLAYING,
        positionMs = 42_000L,
        bufferedPositionMs = 95_000L,
        repeatMode = RepeatModeState.ALL,
        shuffleMode = ShuffleModeState.ON,
        supportedActions = SupportedActions(
            canPlay = true,
            canPause = true,
            canSkipNext = true,
            canSkipPrevious = true,
            canStop = true,
            canSeek = true,
            canFastForward = true,
            canRewind = true,
            canSetShuffle = true,
            canSetRepeat = true,
            rawActionsMask = 0x3FFL
        ),
        connectedDevice = connectedPhone,
        pairedDevices = listOf(connectedPhone, secondaryPhone),
        connectionStatus = StereoConnectionStatus(
            bluetoothEnabled = true,
            bluetoothSupported = true,
            hasBluetoothPermission = true,
            hasNotificationListenerPermission = true,
            hasAudioPermission = true,
            mediaBrowserConnected = true,
            mediaBrowserServiceName = "BluetoothAvrcpMediaBrowser",
            activeSessionPackage = "com.apple.music",
            activeSessionSourceLabel = "Bluetooth AVRCP"
        ),
        palette = AmbientPalette(
            primary = StereoAccentCyan,
            secondary = StereoAccentIndigo,
            tertiary = StereoAccentBlue
        ),
        browseStack = listOf("root" to "Biblioteca Bluetooth"),
        browseItems = sampleBrowseItems,
        queueItems = sampleQueue,
        lyrics = sampleLyrics,
        lyricsSynced = true,
        rawEventLog = listOf(
            "14:34:12 AVRCP metadata: Midnight Drive",
            "14:34:10 A2DP Sink conectado (iPhone 16 Pro)",
            "14:34:05 MediaSession activa: com.apple.music"
        )
    )

    val waitingState = StereoUiState(
        connectedDevice = null,
        pairedDevices = listOf(secondaryPhone),
        connectionStatus = StereoConnectionStatus(
            bluetoothEnabled = true,
            bluetoothSupported = true,
            hasBluetoothPermission = true,
            hasNotificationListenerPermission = false
        ),
        lyricsStatus = "Conecta un teléfono para ver la letra"
    )
}
