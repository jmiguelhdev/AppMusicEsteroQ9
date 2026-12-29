package com.jmhsg.appmusicestero.data

import android.Manifest
import android.annotation.SuppressLint
import android.bluetooth.BluetoothAdapter
import android.bluetooth.BluetoothClass
import android.bluetooth.BluetoothDevice
import android.bluetooth.BluetoothManager
import android.bluetooth.BluetoothProfile
import android.content.BroadcastReceiver
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.content.pm.PackageManager
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Canvas
import android.graphics.Color as AndroidColor
import android.graphics.LinearGradient
import android.graphics.Paint
import android.graphics.Shader
import android.media.AudioManager
import android.media.MediaMetadata
import android.media.browse.MediaBrowser
import android.media.session.MediaController
import android.media.session.MediaSession
import android.media.session.MediaSessionManager
import android.media.session.PlaybackState
import android.net.Uri
import android.os.Build
import android.os.SystemClock
import android.view.KeyEvent
import androidx.core.content.ContextCompat
import com.jmhsg.appmusicestero.model.AudioVisualizerData
import com.jmhsg.appmusicestero.model.BluetoothDeviceInfo
import com.jmhsg.appmusicestero.model.BrowseMediaItem
import com.jmhsg.appmusicestero.model.PlaybackStatus
import com.jmhsg.appmusicestero.model.QueueEntry
import com.jmhsg.appmusicestero.model.RepeatModeState
import com.jmhsg.appmusicestero.model.StereoConnectionStatus
import com.jmhsg.appmusicestero.model.StereoUiState
import com.jmhsg.appmusicestero.model.SupportedActions
import com.jmhsg.appmusicestero.model.TrackMetadata
import com.jmhsg.appmusicestero.service.MediaNotificationListenerService
import com.jmhsg.appmusicestero.service.NotificationMediaSnapshot
import com.jmhsg.appmusicestero.util.ColorExtractor
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

class BluetoothMediaRepository(private val context: Context) {

    private val appContext = context.applicationContext
    private val audioManager = appContext.getSystemService(Context.AUDIO_SERVICE) as AudioManager
    private val bluetoothManager = appContext.getSystemService(Context.BLUETOOTH_SERVICE) as? BluetoothManager
    private val bluetoothAdapter: BluetoothAdapter? = bluetoothManager?.adapter
    private val sessionManager = appContext.getSystemService(Context.MEDIA_SESSION_SERVICE) as? MediaSessionManager

    private val _state = MutableStateFlow(StereoUiState())
    val state: StateFlow<StereoUiState> = _state.asStateFlow()

    private val ioScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private val onlineArtworkFetcher = OnlineArtworkFetcher(appContext)
    private val visualizerEngine = AudioVisualizerEngine(appContext, ::logEvent)
    val visualizerState: StateFlow<AudioVisualizerData> = visualizerEngine.data
    private val isForegroundFlow = MutableStateFlow(true)
    private var visualizerSyncJob: Job? = null

    private var artworkLookupKey: String = ""
    private var sppProbe: BluetoothSppProbe? = null
    private var nwdBtBridge: NwdBtBridge? = null
    private var activeController: MediaController? = null
    private var mediaBrowser: MediaBrowser? = null
    private var isBrowserConnecting = false
    private var browserCandidateIndex = 0
    private var receiversRegistered = false
    private var sessionsListenerRegistered = false
    private var a2dpSinkProxy: BluetoothProfile? = null
    private var avrcpControllerProxy: BluetoothProfile? = null

    private var lastPlaybackUpdateElapsedMs: Long = SystemClock.elapsedRealtime()
    private var basePositionMs: Long = 0L

    private var demoTracks: List<DemoTrack> = emptyList()
    private var demoTrackIndex = 0

    private val browserCandidates = listOf(
        ComponentName("com.android.bluetooth", "com.android.bluetooth.avrcpcontroller.BluetoothMediaBrowserService"),
        ComponentName("com.google.android.bluetooth", "com.android.bluetooth.avrcpcontroller.BluetoothMediaBrowserService"),
        ComponentName("com.android.bluetooth", "com.android.bluetooth.a2dpsink.mbs.A2dpMediaBrowserService")
    )

    private val activeSessionsListener = MediaSessionManager.OnActiveSessionsChangedListener { controllers ->
        logEvent("Sesiones activas actualizadas: ${controllers?.size ?: 0}")
        handleActiveControllers(controllers.orEmpty())
    }

    private val mediaControllerCallback = object : MediaController.Callback() {
        override fun onMetadataChanged(metadata: MediaMetadata?) {
            if (_state.value.isDemoMode) return
            logEvent("Metadatos recibidos (${metadata?.getString(MediaMetadata.METADATA_KEY_TITLE) ?: "sin título"})")
            applyMetadata(metadata, activeController?.packageName.orEmpty())
        }

        override fun onPlaybackStateChanged(state: PlaybackState?) {
            if (_state.value.isDemoMode) return
            applyPlaybackState(state)
        }

        override fun onQueueChanged(queue: MutableList<MediaSession.QueueItem>?) {
            if (_state.value.isDemoMode) return
            applyQueue(queue)
        }

        override fun onSessionDestroyed() {
            if (_state.value.isDemoMode) return
            logEvent("Sesión multimedia finalizada")
            refreshAll()
        }
    }

    private val discoveredMap = linkedMapOf<String, BluetoothDeviceInfo>()

    private val systemReceiver = object : BroadcastReceiver() {
        override fun onReceive(context: Context, intent: Intent) {
            val action = intent.action ?: return
            _state.update {
                it.copy(
                    connectionStatus = it.connectionStatus.copy(
                        lastBroadcastAction = action.substringAfterLast('.'),
                        lastUpdateTimeMs = System.currentTimeMillis()
                    )
                )
            }
            when (action) {
                BluetoothAdapter.ACTION_DISCOVERY_STARTED -> {
                    _state.update { it.copy(isScanning = true, bluetoothFeedback = "Buscando dispositivos Bluetooth cercanos...") }
                    logEvent("Escaneo Bluetooth iniciado")
                }

                BluetoothAdapter.ACTION_DISCOVERY_FINISHED -> {
                    _state.update {
                        it.copy(
                            isScanning = false,
                            bluetoothFeedback = if (discoveredMap.isEmpty()) {
                                "No se encontraron dispositivos nuevos. Asegúrate de que el teléfono esté visible o usa la app BT del estéreo Q9."
                            } else {
                                "Búsqueda finalizada: ${discoveredMap.size} dispositivo(s) encontrado(s)."
                            }
                        )
                    }
                    logEvent("Escaneo Bluetooth finalizado (${discoveredMap.size})")
                }

                BluetoothDevice.ACTION_FOUND -> {
                    val device = getBluetoothDeviceExtra(intent) ?: return
                    val address = device.address ?: return
                    val name = safeDeviceName(device)
                    val bond = try {
                        device.bondState
                    } catch (_: SecurityException) {
                        BluetoothDevice.BOND_NONE
                    }
                    val alias = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
                        try { device.alias.orEmpty() } catch (_: SecurityException) { "" }
                    } else ""
                    val btClass = try { device.bluetoothClass } catch (_: SecurityException) { null }
                    val info = BluetoothDeviceInfo(
                        name = name,
                        address = address,
                        alias = alias,
                        deviceClass = describeDeviceClass(btClass),
                        bondState = when (bond) {
                            BluetoothDevice.BOND_BONDED -> "Emparejado"
                            BluetoothDevice.BOND_BONDING -> "Emparejando"
                            else -> "Disponible"
                        },
                        isConnected = invokeIsConnected(device),
                        possibleOs = guessOs(name, alias)
                    )
                    // Only list unpaired or not yet in pairedDevices
                    val alreadyPaired = _state.value.pairedDevices.any { it.address == address }
                    if (!alreadyPaired) {
                        discoveredMap[address] = info
                        _state.update { it.copy(discoveredDevices = discoveredMap.values.toList()) }
                    }
                }

                BluetoothAdapter.ACTION_STATE_CHANGED,
                BluetoothDevice.ACTION_ACL_CONNECTED,
                BluetoothDevice.ACTION_ACL_DISCONNECTED,
                BluetoothDevice.ACTION_BOND_STATE_CHANGED,
                ACTION_BATTERY_LEVEL_CHANGED,
                ACTION_A2DP_SINK_STATE_CHANGED,
                ACTION_AVRCP_CONTROLLER_STATE_CHANGED -> {
                    val device: BluetoothDevice? = getBluetoothDeviceExtra(intent)
                    val battery = intent.getIntExtra(EXTRA_BATTERY_LEVEL, -1)
                    if (battery in 0..100 && device != null) {
                        logEvent("Batería BT ${safeDeviceName(device)}: $battery%")
                    } else {
                        logEvent("Evento BT: ${action.substringAfterLast('.')}")
                    }
                    if (action == BluetoothDevice.ACTION_BOND_STATE_CHANGED && device != null) {
                        val bondState = intent.getIntExtra(BluetoothDevice.EXTRA_BOND_STATE, BluetoothDevice.BOND_NONE)
                        when (bondState) {
                            BluetoothDevice.BOND_BONDED -> {
                                discoveredMap.remove(device.address)
                                _state.update {
                                    it.copy(
                                        discoveredDevices = discoveredMap.values.toList(),
                                        bluetoothFeedback = "Emparejado con ${safeDeviceName(device)}"
                                    )
                                }
                                connectDevice(device.address)
                            }
                            BluetoothDevice.BOND_BONDING -> {
                                _state.update { it.copy(bluetoothFeedback = "Emparejando con ${safeDeviceName(device)}...") }
                            }
                        }
                    }
                    refreshBluetoothDevices(if (battery in 0..100) device?.address to battery else null)
                    if (action == BluetoothDevice.ACTION_ACL_CONNECTED ||
                        action == ACTION_AVRCP_CONTROLLER_STATE_CHANGED
                    ) {
                        tryConnectMediaBrowser(resetIndex = true)
                    }
                }

                ACTION_VOLUME_CHANGED -> refreshVolume()

                // Exact NWD / K2401P BTDefine broadcasts (extracted from com.nwd.bt.music.apk)
                NwdBtBridge.ACTION_AVRCP_MUSIC_ID3,
                NwdBtBridge.ACTION_BT_MUSIC_PLAY,
                NwdBtBridge.ACTION_BT_MUSIC_PAUSE,
                NwdBtBridge.ACTION_BT_MUSIC_CONNECTING,
                NwdBtBridge.ACTION_A2DP_ESTABLISHED,
                NwdBtBridge.ACTION_A2DP_RELEASE,
                NwdBtBridge.ACTION_AVRCP_ESTABLISHED,
                NwdBtBridge.ACTION_AVRCP_RELEASE,
                NwdBtBridge.ACTION_BT_CONNECTION_CHANGE,
                NwdBtBridge.ACTION_A2DP_INFO_SINK,
                NwdBtBridge.ACTION_A2DP_STATE_SINK,
                NwdBtBridge.ACTION_HFP_INFO_SINK -> {
                    if (!_state.value.isDemoMode) {
                        handleNwdBtBroadcast(intent)
                    }
                }

                // Legacy AVRCP / NWD (com.nwd.bt.music) / Q9 head-unit metadata broadcasts fallback
                "com.android.music.metachanged",
                "com.android.music.playstatechanged",
                "com.android.music.queuechanged",
                "com.spotify.music.metadatachanged",
                "com.android.bluetooth.avrcpcontroller.action.TRACK_CHANGED",
                "com.nwd.bt.music.metachanged",
                "com.nwd.bt.music.playstatechanged",
                "com.nwd.action.ACTION_BT_MUSIC_INFO",
                "com.nwd.action.BT_MUSIC_INFO",
                "com.nwd.bt.ACTION_MUSIC_INFO",
                "com.nwd.android.bt.music.info",
                "com.syu.bt.ACTION_MEDIA_META",
                "com.tw.action.META_CHANGED",
                "com.xyauto.bt.META_CHANGED" -> {
                    if (!_state.value.isDemoMode && activeController == null) {
                        applyLegacyBroadcast(intent)
                    }
                }
            }
        }
    }

    fun start() {
        registerReceivers()
        refreshVolume()
        refreshPermissionsAndStatus()
        bindBluetoothProfileProxies()
        detectVendorBluetoothApps()
        refreshBluetoothDevices()
        registerMediaSessionListenerIfAllowed()
        tryConnectMediaBrowser(resetIndex = true)

        MediaNotificationListenerService.onConnectionChanged = { connected ->
            logEvent("Servicio de notificaciones: ${if (connected) "conectado" else "desconectado"}")
            refreshPermissionsAndStatus()
            if (connected) registerMediaSessionListenerIfAllowed()
        }

        MediaNotificationListenerService.onMediaNotification = { snapshot ->
            if (!_state.value.isDemoMode) {
                applyNotificationFallback(snapshot)
            }
        }

        // Bind directly to NWD K2401P BTService (com.bt.ACTION_START_SERVICE / com.bt.BTFeature)
        if (nwdBtBridge == null) {
            nwdBtBridge = NwdBtBridge(
                context = appContext,
                onLog = ::logEvent,
                onConnectionChanged = { connected ->
                    if (connected) {
                        syncNwdBtState()
                    }
                }
            )
        }
        nwdBtBridge?.bind()

        visualizerSyncJob?.cancel()
        visualizerSyncJob = ioScope.launch {
            combine(state, isForegroundFlow) { s, inForeground ->
                inForeground &&
                    s.playbackStatus.isPlaying &&
                    s.track.artwork == null &&
                    !s.isDemoMode &&
                    s.connectionStatus.hasAudioPermission
            }
                .distinctUntilChanged()
                .collect { active ->
                    visualizerEngine.setActive(active)
                }
        }
    }

    fun setForeground(inForeground: Boolean) {
        isForegroundFlow.value = inForeground
    }

    fun stop() {
        visualizerSyncJob?.cancel()
        visualizerSyncJob = null
        visualizerEngine.setActive(false)
        MediaNotificationListenerService.onConnectionChanged = null
        MediaNotificationListenerService.onMediaNotification = null
        nwdBtBridge?.unbind()
        nwdBtBridge = null
        sppProbe?.disconnect()
        sppProbe = null
        stopScan()
        detachActiveController()
        disconnectMediaBrowser()
        unregisterMediaSessionListener()
        closeBluetoothProfileProxies()
        if (receiversRegistered) {
            try {
                appContext.unregisterReceiver(systemReceiver)
            } catch (_: Throwable) {
            }
            receiversRegistered = false
        }
    }

    fun refreshAll() {
        refreshPermissionsAndStatus()
        refreshVolume()
        refreshBluetoothDevices()
        if (!_state.value.isDemoMode) {
            if (nwdBtBridge?.isConnected == true) {
                syncNwdBtState()
                nwdBtBridge?.queryA2dpId3Info()
            } else {
                nwdBtBridge?.bind()
            }
            registerMediaSessionListenerIfAllowed()
            refreshActiveSessionsOnce()
            if (mediaBrowser?.isConnected != true && !isBrowserConnecting) {
                tryConnectMediaBrowser(resetIndex = true)
            }
        }
    }

    fun tickPosition() {
        val current = _state.value
        if (!current.playbackStatus.isPlaying) return

        val elapsed = (SystemClock.elapsedRealtime() - lastPlaybackUpdateElapsedMs).coerceAtLeast(0L)
        val estimated = (basePositionMs + (elapsed * current.playbackSpeed).toLong())
            .let { pos ->
                if (current.track.durationMs > 0L) pos.coerceAtMost(current.track.durationMs) else pos
            }

        if (current.isDemoMode && current.track.durationMs > 0L && estimated >= current.track.durationMs) {
            skipNext()
            return
        }

        _state.update { it.copy(positionMs = estimated) }
    }

    // region Settings
    fun setDemoMode(enabled: Boolean) {
        if (enabled == _state.value.isDemoMode) return
        if (enabled) {
            if (demoTracks.isEmpty()) demoTracks = buildDemoTracks()
            demoTrackIndex = 0
            logEvent("Modo demo activado")
            _state.update { it.copy(isDemoMode = true) }
            applyDemoTrack(demoTrackIndex, playing = true)
        } else {
            logEvent("Modo demo desactivado")
            _state.update {
                it.copy(
                    isDemoMode = false,
                    track = TrackMetadata(),
                    playbackStatus = PlaybackStatus.NONE,
                    positionMs = 0L,
                    bufferedPositionMs = 0L,
                    browseItems = emptyList(),
                    browseStack = emptyList(),
                    queueItems = emptyList(),
                    palette = ColorExtractor.extractPalette(null)
                )
            }
            refreshAll()
        }
    }

    fun setKeepScreenOn(enabled: Boolean) {
        _state.update { it.copy(keepScreenOn = enabled) }
    }

    fun setLockLandscape(enabled: Boolean) {
        _state.update { it.copy(lockLandscape = enabled) }
    }

    fun toggleRemainingTime() {
        _state.update { it.copy(showRemainingTime = !it.showRemainingTime) }
    }

    fun setAutoPreferBluetoothSession(enabled: Boolean) {
        _state.update { it.copy(autoPreferBluetoothSession = enabled) }
        if (!_state.value.isDemoMode) refreshActiveSessionsOnce()
    }
    // endregion

    // region Playback Controls
    fun togglePlayPause() {
        val current = _state.value
        if (current.isDemoMode) {
            val nextStatus = if (current.playbackStatus.isPlaying) PlaybackStatus.PAUSED else PlaybackStatus.PLAYING
            if (nextStatus.isPlaying) {
                basePositionMs = current.positionMs
                lastPlaybackUpdateElapsedMs = SystemClock.elapsedRealtime()
            }
            _state.update { it.copy(playbackStatus = nextStatus) }
            return
        }

        val bridge = nwdBtBridge
        if (bridge?.isConnected == true) {
            val isPlaying = current.playbackStatus.isPlaying || bridge.isBtMusicPlaying()
            val cmd = if (isPlaying) NwdBtBridge.CMD_PAUSE else NwdBtBridge.CMD_PLAY
            val ok = bridge.playControl(cmd)
            if (ok) {
                _state.update {
                    it.copy(playbackStatus = if (isPlaying) PlaybackStatus.PAUSED else PlaybackStatus.PLAYING)
                }
                logEvent("Comando NWD BTFeature: ${if (isPlaying) "PAUSE" else "PLAY"} (OK)")
                bridge.queryA2dpId3Info()
                return
            }
        }

        val controller = activeController
        if (controller != null) {
            if (current.playbackStatus.isPlaying) {
                controller.transportControls.pause()
                logEvent("Comando: Pause (MediaController)")
            } else {
                controller.transportControls.play()
                logEvent("Comando: Play (MediaController)")
            }
        } else {
            dispatchMediaKey(KeyEvent.KEYCODE_MEDIA_PLAY_PAUSE)
            logEvent("Comando: Play/Pause (MediaKey)")
        }
    }

    fun skipNext() {
        if (_state.value.isDemoMode) {
            if (demoTracks.isNotEmpty()) {
                demoTrackIndex = (demoTrackIndex + 1) % demoTracks.size
                applyDemoTrack(demoTrackIndex, playing = true)
            }
            return
        }
        val bridge = nwdBtBridge
        if (bridge?.isConnected == true && bridge.playControl(NwdBtBridge.CMD_NEXT)) {
            logEvent("Comando NWD BTFeature: NEXT (OK)")
            bridge.queryA2dpId3Info()
            return
        }
        val controller = activeController
        if (controller != null) {
            controller.transportControls.skipToNext()
            logEvent("Comando: Siguiente (MediaController)")
        } else {
            dispatchMediaKey(KeyEvent.KEYCODE_MEDIA_NEXT)
            logEvent("Comando: Siguiente (MediaKey)")
        }
    }

    fun skipPrevious() {
        if (_state.value.isDemoMode) {
            if (_state.value.positionMs > 4000L) {
                seekTo(0L)
            } else if (demoTracks.isNotEmpty()) {
                demoTrackIndex = (demoTrackIndex - 1 + demoTracks.size) % demoTracks.size
                applyDemoTrack(demoTrackIndex, playing = true)
            }
            return
        }
        val bridge = nwdBtBridge
        if (bridge?.isConnected == true && bridge.playControl(NwdBtBridge.CMD_PREVIOUS)) {
            logEvent("Comando NWD BTFeature: PREVIOUS (OK)")
            bridge.queryA2dpId3Info()
            return
        }
        val controller = activeController
        if (controller != null) {
            controller.transportControls.skipToPrevious()
            logEvent("Comando: Anterior (MediaController)")
        } else {
            dispatchMediaKey(KeyEvent.KEYCODE_MEDIA_PREVIOUS)
            logEvent("Comando: Anterior (MediaKey)")
        }
    }

    fun stopPlayback() {
        if (_state.value.isDemoMode) {
            basePositionMs = 0L
            lastPlaybackUpdateElapsedMs = SystemClock.elapsedRealtime()
            _state.update { it.copy(playbackStatus = PlaybackStatus.STOPPED, positionMs = 0L) }
            return
        }
        val bridge = nwdBtBridge
        if (bridge?.isConnected == true && bridge.playControl(NwdBtBridge.CMD_PAUSE)) {
            _state.update { it.copy(playbackStatus = PlaybackStatus.STOPPED, positionMs = 0L) }
            logEvent("Comando NWD BTFeature: PAUSE/STOP (OK)")
            return
        }
        val controller = activeController
        if (controller != null) {
            controller.transportControls.stop()
            logEvent("Comando: Stop (MediaController)")
        } else {
            dispatchMediaKey(KeyEvent.KEYCODE_MEDIA_STOP)
            logEvent("Comando: Stop (MediaKey)")
        }
    }

    fun seekTo(positionMs: Long) {
        val target = positionMs.coerceAtLeast(0L)
        basePositionMs = target
        lastPlaybackUpdateElapsedMs = SystemClock.elapsedRealtime()
        _state.update { it.copy(positionMs = target) }
        if (!_state.value.isDemoMode) {
            activeController?.transportControls?.seekTo(target)
        }
    }

    fun seekRelative(deltaMs: Long) {
        val duration = _state.value.track.durationMs
        val raw = (_state.value.positionMs + deltaMs).coerceAtLeast(0L)
        val clamped = if (duration > 0L) raw.coerceAtMost(duration) else raw
        seekTo(clamped)
    }

    fun toggleShuffle() {
        val next = _state.value.shuffleMode.toggle()
        _state.update { it.copy(shuffleMode = next) }
        if (!_state.value.isDemoMode) {
            activeController?.transportControls?.sendCustomAction(
                if (next.name == "ON") "SET_SHUFFLE_ON" else "SET_SHUFFLE_OFF",
                null
            )
            logEvent("Shuffle: ${next.name}")
        }
    }

    fun cycleRepeatMode() {
        val next = _state.value.repeatMode.next()
        _state.update { it.copy(repeatMode = next) }
        if (!_state.value.isDemoMode) {
            activeController?.transportControls?.sendCustomAction(
                "SET_REPEAT_${next.name}",
                null
            )
            logEvent("Repeat: ${next.name}")
        }
    }

    fun setVolume(volume: Int) {
        val bridge = nwdBtBridge
        if (bridge?.isConnected == true) {
            val maxNwd = bridge.getMaxSpeakerVolume()?.takeIf { it > 0 }
            if (maxNwd != null) {
                val clamped = volume.coerceIn(0, maxNwd)
                val ok = bridge.setSpeakerVolume(clamped)
                if (ok) {
                    _state.update { it.copy(volumeCurrent = clamped, volumeMax = maxNwd, isMuted = clamped == 0) }
                    return
                }
            }
        }
        val max = audioManager.getStreamMaxVolume(AudioManager.STREAM_MUSIC)
        val clamped = volume.coerceIn(0, max)
        audioManager.setStreamVolume(AudioManager.STREAM_MUSIC, clamped, 0)
        _state.update { it.copy(volumeCurrent = clamped, volumeMax = max, isMuted = clamped == 0) }
    }

    fun toggleMute() {
        val bridge = nwdBtBridge
        if (bridge?.isConnected == true) {
            val nextMuted = !_state.value.isMuted
            val ok = bridge.setBtMusicMute(nextMuted) || bridge.setMute(nextMuted)
            if (ok) {
                _state.update { it.copy(isMuted = nextMuted) }
                logEvent("NWD Mute: ${if (nextMuted) "ON" else "OFF"}")
                return
            }
        }
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.M) {
            val currentlyMuted = audioManager.isStreamMute(AudioManager.STREAM_MUSIC)
            val direction = if (currentlyMuted) AudioManager.ADJUST_UNMUTE else AudioManager.ADJUST_MUTE
            audioManager.adjustStreamVolume(AudioManager.STREAM_MUSIC, direction, 0)
            refreshVolume()
        } else {
            setVolume(if (_state.value.volumeCurrent > 0) 0 else (_state.value.volumeMax / 2))
        }
    }

    fun playFromQueue(queueId: Long) {
        if (_state.value.isDemoMode) {
            val idx = queueId.toInt()
            if (idx in demoTracks.indices) {
                demoTrackIndex = idx
                applyDemoTrack(idx, playing = true)
            }
            return
        }
        activeController?.transportControls?.skipToQueueItem(queueId)
    }

    fun openBrowseItem(item: BrowseMediaItem) {
        if (_state.value.isDemoMode) {
            if (item.isPlayable) {
                val idx = item.mediaId.removePrefix("demo_").toIntOrNull() ?: 0
                if (idx in demoTracks.indices) {
                    demoTrackIndex = idx
                    applyDemoTrack(idx, playing = true)
                }
            }
            return
        }
        if (item.isPlayable) {
            activeController?.transportControls?.playFromMediaId(item.mediaId, null)
            logEvent("Reproduciendo desde BT: ${item.title}")
        } else if (item.isBrowsable) {
            subscribeBrowseFolder(item.mediaId, item.title, pushToStack = true)
        }
    }

    fun navigateBrowseBack() {
        if (_state.value.isDemoMode) return
        val stack = _state.value.browseStack
        if (stack.size <= 1) return
        val newStack = stack.dropLast(1)
        val parent = newStack.last()
        _state.update { it.copy(browseStack = newStack) }
        subscribeBrowseFolder(parent.first, parent.second, pushToStack = false)
    }
    // endregion

    // region Bluetooth & Permissions
    private fun hasBluetoothConnectPermission(): Boolean {
        return if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
            ContextCompat.checkSelfPermission(
                appContext,
                Manifest.permission.BLUETOOTH_CONNECT
            ) == PackageManager.PERMISSION_GRANTED
        } else {
            true
        }
    }

    private fun refreshPermissionsAndStatus() {
        val btPerm = hasBluetoothConnectPermission()
        val notifPerm = MediaNotificationListenerService.isEnabled(appContext)
        val audioPerm = visualizerEngine.hasPermission()
        val btEnabled = try {
            bluetoothAdapter?.isEnabled == true
        } catch (_: SecurityException) {
            false
        }
        _state.update {
            it.copy(
                connectionStatus = it.connectionStatus.copy(
                    bluetoothSupported = bluetoothAdapter != null,
                    bluetoothEnabled = btEnabled,
                    hasBluetoothPermission = btPerm,
                    hasNotificationListenerPermission = notifPerm,
                    hasAudioPermission = audioPerm
                )
            )
        }
    }

    private fun refreshVolume() {
        val current = audioManager.getStreamVolume(AudioManager.STREAM_MUSIC)
        val max = audioManager.getStreamMaxVolume(AudioManager.STREAM_MUSIC).coerceAtLeast(1)
        val muted = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.M) {
            audioManager.isStreamMute(AudioManager.STREAM_MUSIC) || current == 0
        } else {
            current == 0
        }
        _state.update { it.copy(volumeCurrent = current, volumeMax = max, isMuted = muted) }
    }

    @SuppressLint("MissingPermission")
    private fun refreshBluetoothDevices(batteryOverride: Pair<String?, Int>? = null) {
        if (!hasBluetoothConnectPermission() || bluetoothAdapter == null) return
        try {
            val bonded = bluetoothAdapter.bondedDevices.orEmpty()
            val previousBattery = _state.value.pairedDevices
                .mapNotNull { d -> d.batteryLevel?.let { d.address to it } }
                .toMap()

            val a2dpConnected = getConnectedAddresses(a2dpSinkProxy)
            val avrcpConnected = getConnectedAddresses(avrcpControllerProxy)

            val infos = bonded.map { device ->
                val name = safeDeviceName(device)
                val alias = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
                    device.alias.orEmpty()
                } else ""
                val isAclConnected = invokeIsConnected(device)
                val a2dpState = when {
                    device.address in a2dpConnected -> "Conectado"
                    a2dpSinkProxy != null -> "Desconectado"
                    isAclConnected -> "Activo (ACL)"
                    else -> "Sin conexión"
                }
                val avrcpState = when {
                    device.address in avrcpConnected -> "Conectado"
                    avrcpControllerProxy != null -> "Desconectado"
                    isAclConnected -> "Disponible"
                    else -> "Sin conexión"
                }
                val battery = when {
                    batteryOverride?.first == device.address -> batteryOverride.second
                    else -> readBatteryLevelHidden(device) ?: previousBattery[device.address]
                }
                val uuids = try {
                    device.uuids?.map { u -> BluetoothSppProbe.describeUuid(u.uuid.toString()) }
                        ?.distinct()
                        .orEmpty()
                } catch (_: SecurityException) {
                    emptyList()
                }
                BluetoothDeviceInfo(
                    name = name,
                    address = device.address.orEmpty(),
                    alias = alias,
                    deviceClass = describeDeviceClass(device.bluetoothClass),
                    bondState = when (device.bondState) {
                        BluetoothDevice.BOND_BONDED -> "Emparejado"
                        BluetoothDevice.BOND_BONDING -> "Emparejando"
                        else -> "No emparejado"
                    },
                    batteryLevel = battery,
                    isConnected = isAclConnected || device.address in a2dpConnected || device.address in avrcpConnected,
                    a2dpSinkState = a2dpState,
                    avrcpControllerState = avrcpState,
                    possibleOs = guessOs(name, alias),
                    uuids = uuids
                )
            }.sortedWith(compareByDescending<BluetoothDeviceInfo> { it.isConnected }.thenBy { it.name })

            val activeDevice = infos.firstOrNull { it.isConnected }
            _state.update { it.copy(pairedDevices = infos, connectedDevice = activeDevice) }
        } catch (e: SecurityException) {
            logEvent("Sin permiso Bluetooth: ${e.message}")
        }
    }

    private fun bindBluetoothProfileProxies() {
        val adapter = bluetoothAdapter ?: return
        val listener = object : BluetoothProfile.ServiceListener {
            override fun onServiceConnected(profile: Int, proxy: BluetoothProfile) {
                when (profile) {
                    PROFILE_A2DP_SINK -> a2dpSinkProxy = proxy
                    PROFILE_AVRCP_CONTROLLER -> avrcpControllerProxy = proxy
                }
                refreshBluetoothDevices()
            }

            override fun onServiceDisconnected(profile: Int) {
                when (profile) {
                    PROFILE_A2DP_SINK -> a2dpSinkProxy = null
                    PROFILE_AVRCP_CONTROLLER -> avrcpControllerProxy = null
                }
                refreshBluetoothDevices()
            }
        }
        try {
            adapter.getProfileProxy(appContext, listener, PROFILE_A2DP_SINK)
            adapter.getProfileProxy(appContext, listener, PROFILE_AVRCP_CONTROLLER)
        } catch (_: Throwable) {
        }
    }

    private fun closeBluetoothProfileProxies() {
        val adapter = bluetoothAdapter ?: return
        try {
            a2dpSinkProxy?.let { adapter.closeProfileProxy(PROFILE_A2DP_SINK, it) }
            avrcpControllerProxy?.let { adapter.closeProfileProxy(PROFILE_AVRCP_CONTROLLER, it) }
        } catch (_: Throwable) {
        }
        a2dpSinkProxy = null
        avrcpControllerProxy = null
    }

    private fun getConnectedAddresses(proxy: BluetoothProfile?): Set<String> {
        if (proxy == null || !hasBluetoothConnectPermission()) return emptySet()
        return try {
            proxy.connectedDevices.orEmpty().mapNotNull { it.address }.toSet()
        } catch (_: Throwable) {
            emptySet()
        }
    }

    private fun invokeIsConnected(device: BluetoothDevice): Boolean {
        return try {
            val method = device.javaClass.getMethod("isConnected")
            (method.invoke(device) as? Boolean) == true
        } catch (_: Throwable) {
            false
        }
    }

    private fun readBatteryLevelHidden(device: BluetoothDevice): Int? {
        return try {
            val method = device.javaClass.getMethod("getBatteryLevel")
            val level = method.invoke(device) as? Int
            if (level != null && level in 0..100) level else null
        } catch (_: Throwable) {
            null
        }
    }

    @SuppressLint("MissingPermission")
    private fun safeDeviceName(device: BluetoothDevice): String {
        return try {
            device.name ?: device.address ?: "Dispositivo BT"
        } catch (_: SecurityException) {
            "Dispositivo BT"
        }
    }

    private fun describeDeviceClass(btClass: BluetoothClass?): String {
        if (btClass == null) return "Desconocido"
        return when (btClass.majorDeviceClass) {
            BluetoothClass.Device.Major.PHONE -> "Teléfono móvil"
            BluetoothClass.Device.Major.AUDIO_VIDEO -> "Audio / Video"
            BluetoothClass.Device.Major.COMPUTER -> "Computadora"
            BluetoothClass.Device.Major.WEARABLE -> "Wearable"
            else -> "Dispositivo (${btClass.deviceClass})"
        }
    }

    private fun guessOs(name: String, alias: String): String {
        val combined = "$name $alias".lowercase(Locale.getDefault())
        return when {
            combined.contains("iphone") || combined.contains("ipad") || combined.contains("apple") -> "iOS"
            combined.contains("galaxy") || combined.contains("samsung") ||
                combined.contains("pixel") || combined.contains("xiaomi") ||
                combined.contains("redmi") || combined.contains("poco") ||
                combined.contains("motorola") || combined.contains("moto ") ||
                combined.contains("oneplus") || combined.contains("huawei") ||
                combined.contains("android") -> "Android"
            else -> "Bluetooth"
        }
    }
    // endregion

    // region MediaSession & MediaBrowser
    private fun registerMediaSessionListenerIfAllowed() {
        val manager = sessionManager ?: return
        if (!MediaNotificationListenerService.isEnabled(appContext)) return
        val component = MediaNotificationListenerService.componentName(appContext)
        try {
            if (!sessionsListenerRegistered) {
                manager.addOnActiveSessionsChangedListener(activeSessionsListener, component)
                sessionsListenerRegistered = true
            }
            refreshActiveSessionsOnce()
        } catch (e: SecurityException) {
            logEvent("Acceso a MediaSession pendiente: ${e.message}")
        }
    }

    private fun unregisterMediaSessionListener() {
        if (!sessionsListenerRegistered) return
        try {
            sessionManager?.removeOnActiveSessionsChangedListener(activeSessionsListener)
        } catch (_: Throwable) {
        }
        sessionsListenerRegistered = false
    }

    private fun refreshActiveSessionsOnce() {
        val manager = sessionManager ?: return
        if (!MediaNotificationListenerService.isEnabled(appContext)) return
        try {
            val component = MediaNotificationListenerService.componentName(appContext)
            val controllers = manager.getActiveSessions(component).orEmpty()
            handleActiveControllers(controllers)
        } catch (_: Throwable) {
        }
    }

    private fun handleActiveControllers(controllers: List<MediaController>) {
        if (_state.value.isDemoMode) return
        val sessionNames = controllers.map { it.packageName }
        _state.update { it.copy(availableSessions = sessionNames) }
        if (controllers.isEmpty()) return

        val preferBt = _state.value.autoPreferBluetoothSession
        val chosen = controllers.maxByOrNull { controller ->
            val pkg = controller.packageName.lowercase(Locale.getDefault())
            val isBt = pkg.contains("bluetooth") || pkg.contains("avrcp") ||
                pkg.contains("btmusic") || pkg.contains("a2dp")
            val isPlaying = controller.playbackState?.state == PlaybackState.STATE_PLAYING
            var score = 0
            if (preferBt && isBt) score += 100
            if (isPlaying) score += 50
            if (controller.metadata != null) score += 20
            score
        } ?: return

        attachController(chosen, sourceLabel = if (chosen.packageName.contains("bluetooth", true)) "Bluetooth AVRCP" else "MediaSession")
    }

    private fun tryConnectMediaBrowser(resetIndex: Boolean) {
        if (_state.value.isDemoMode) return
        if (resetIndex) browserCandidateIndex = 0
        if (browserCandidateIndex >= browserCandidates.size) return

        val component = browserCandidates[browserCandidateIndex++]
        disconnectMediaBrowser()

        try {
            var currentBrowser: MediaBrowser? = null
            val browser = MediaBrowser(
                appContext,
                component,
                object : MediaBrowser.ConnectionCallback() {
                    override fun onConnected() {
                        val b = currentBrowser ?: return
                        if (mediaBrowser !== b || !b.isConnected) {
                            return
                        }
                        isBrowserConnecting = false
                        val token = try {
                            b.sessionToken
                        } catch (e: IllegalStateException) {
                            logEvent("AVRCP Browser no listo: ${e.message}")
                            return
                        }
                        val rootId = try {
                            b.root
                        } catch (e: IllegalStateException) {
                            logEvent("No se pudo leer raíz AVRCP: ${e.message}")
                            return
                        }
                        logEvent("AVRCP Browser conectado: ${component.shortClassName}")
                        _state.update {
                            it.copy(
                                connectionStatus = it.connectionStatus.copy(
                                    mediaBrowserConnected = true,
                                    mediaBrowserServiceName = component.flattenToShortString(),
                                    lastUpdateTimeMs = System.currentTimeMillis()
                                ),
                                browseStack = listOf(rootId to "Biblioteca BT")
                            )
                        }
                        val controller = MediaController(appContext, token)
                        attachController(controller, sourceLabel = "Bluetooth AVRCP Browser")
                        subscribeBrowseFolder(rootId, "Biblioteca BT", pushToStack = false)
                    }

                    override fun onConnectionFailed() {
                        val b = currentBrowser
                        if (b != null && mediaBrowser !== b) return
                        isBrowserConnecting = false
                        _state.update {
                            it.copy(
                                connectionStatus = it.connectionStatus.copy(
                                    mediaBrowserConnected = false
                                )
                            )
                        }
                        tryConnectMediaBrowser(resetIndex = false)
                    }

                    override fun onConnectionSuspended() {
                        val b = currentBrowser
                        if (b != null && mediaBrowser !== b) return
                        isBrowserConnecting = false
                        _state.update {
                            it.copy(
                                connectionStatus = it.connectionStatus.copy(
                                    mediaBrowserConnected = false
                                )
                            )
                        }
                    }
                },
                null
            )
            currentBrowser = browser
            mediaBrowser = browser
            isBrowserConnecting = true
            browser.connect()
        } catch (_: Throwable) {
            isBrowserConnecting = false
            tryConnectMediaBrowser(resetIndex = false)
        }
    }

    private fun disconnectMediaBrowser() {
        val existing = mediaBrowser
        mediaBrowser = null
        isBrowserConnecting = false
        try {
            existing?.disconnect()
        } catch (_: Throwable) {
        }
    }

    private fun subscribeBrowseFolder(parentId: String, title: String, pushToStack: Boolean) {
        val browser = mediaBrowser ?: return
        if (!browser.isConnected) return
        if (pushToStack) {
            _state.update { it.copy(browseStack = it.browseStack + (parentId to title)) }
        }
        try {
            browser.unsubscribe(parentId)
            browser.subscribe(
                parentId,
                object : MediaBrowser.SubscriptionCallback() {
                    override fun onChildrenLoaded(
                        parentId: String,
                        children: MutableList<MediaBrowser.MediaItem>
                    ) {
                        val mapped = children.mapNotNull { item ->
                            val desc = item.description
                            val id = desc.mediaId ?: return@mapNotNull null
                            BrowseMediaItem(
                                mediaId = id,
                                title = desc.title?.toString() ?: "Sin título",
                                subtitle = desc.subtitle?.toString().orEmpty(),
                                isBrowsable = item.isBrowsable,
                                isPlayable = item.isPlayable,
                                artwork = desc.iconBitmap
                            )
                        }
                        _state.update { it.copy(browseItems = mapped) }
                    }

                    override fun onError(parentId: String) {
                        logEvent("Error al leer carpeta BT: $parentId")
                    }
                }
            )
        } catch (_: Throwable) {
        }
    }

    private fun attachController(controller: MediaController, sourceLabel: String) {
        if (activeController?.sessionToken != controller.sessionToken) {
            detachActiveController()
            activeController = controller
            controller.registerCallback(mediaControllerCallback)
        }
        _state.update {
            it.copy(
                connectionStatus = it.connectionStatus.copy(
                    activeSessionPackage = controller.packageName,
                    activeSessionSourceLabel = sourceLabel,
                    lastUpdateTimeMs = System.currentTimeMillis()
                )
            )
        }
        applyMetadata(controller.metadata, controller.packageName)
        applyPlaybackState(controller.playbackState)
        applyQueue(controller.queue)
    }

    private fun detachActiveController() {
        try {
            activeController?.unregisterCallback(mediaControllerCallback)
        } catch (_: Throwable) {
        }
        activeController = null
    }

    private fun applyMetadata(metadata: MediaMetadata?, sourcePackage: String) {
        if (metadata == null) return

        val artworkWithSource = extractArtwork(metadata)
        val artBitmap = artworkWithSource?.first
        val artSource = artworkWithSource?.second.orEmpty()
        val artUri = metadata.getString(MediaMetadata.METADATA_KEY_ALBUM_ART_URI)
            ?: metadata.getString(MediaMetadata.METADATA_KEY_ART_URI)
            ?: metadata.getString(MediaMetadata.METADATA_KEY_DISPLAY_ICON_URI)
            ?: ""

        val extras = mutableMapOf<String, String>()
        for (key in metadata.keySet()) {
            val shortKey = key.removePrefix("android.media.metadata.")
            val strVal = try {
                metadata.getString(key)
            } catch (_: Throwable) {
                null
            }
            if (!strVal.isNullOrBlank()) {
                extras[shortKey] = strVal
            } else {
                val longVal = try {
                    metadata.getLong(key)
                } catch (_: Throwable) {
                    0L
                }
                if (longVal != 0L) extras[shortKey] = longVal.toString()
            }
        }

        val track = TrackMetadata(
            title = metadata.getString(MediaMetadata.METADATA_KEY_TITLE)
                ?: metadata.getString(MediaMetadata.METADATA_KEY_DISPLAY_TITLE)
                ?: "",
            artist = metadata.getString(MediaMetadata.METADATA_KEY_ARTIST)
                ?: metadata.getString(MediaMetadata.METADATA_KEY_ALBUM_ARTIST)
                ?: "",
            album = metadata.getString(MediaMetadata.METADATA_KEY_ALBUM).orEmpty(),
            albumArtist = metadata.getString(MediaMetadata.METADATA_KEY_ALBUM_ARTIST).orEmpty(),
            genre = metadata.getString(MediaMetadata.METADATA_KEY_GENRE).orEmpty(),
            composer = metadata.getString(MediaMetadata.METADATA_KEY_COMPOSER).orEmpty(),
            writer = metadata.getString(MediaMetadata.METADATA_KEY_WRITER).orEmpty(),
            date = metadata.getString(MediaMetadata.METADATA_KEY_DATE).orEmpty(),
            year = metadata.getLong(MediaMetadata.METADATA_KEY_YEAR),
            trackNumber = metadata.getLong(MediaMetadata.METADATA_KEY_TRACK_NUMBER),
            numTracks = metadata.getLong(MediaMetadata.METADATA_KEY_NUM_TRACKS),
            discNumber = metadata.getLong(MediaMetadata.METADATA_KEY_DISC_NUMBER),
            durationMs = metadata.getLong(MediaMetadata.METADATA_KEY_DURATION),
            artwork = artBitmap,
            artworkSource = artSource,
            artworkUri = artUri,
            artworkWidth = artBitmap?.width ?: 0,
            artworkHeight = artBitmap?.height ?: 0,
            sourcePackage = sourcePackage,
            mediaId = metadata.getString(MediaMetadata.METADATA_KEY_MEDIA_ID).orEmpty(),
            displaySubtitle = metadata.getString(MediaMetadata.METADATA_KEY_DISPLAY_SUBTITLE).orEmpty(),
            displayDescription = metadata.getString(MediaMetadata.METADATA_KEY_DISPLAY_DESCRIPTION).orEmpty(),
            ratingText = formatRating(metadata),
            extraFields = extras
        )

        val palette = ColorExtractor.extractPalette(artBitmap)
        _state.update {
            it.copy(
                track = track,
                palette = palette,
                connectionStatus = it.connectionStatus.copy(lastUpdateTimeMs = System.currentTimeMillis())
            )
        }
    }

    private fun extractArtwork(metadata: MediaMetadata): Pair<Bitmap, String>? {
        val candidates = listOf(
            MediaMetadata.METADATA_KEY_ALBUM_ART to "ALBUM_ART",
            MediaMetadata.METADATA_KEY_ART to "ART",
            MediaMetadata.METADATA_KEY_DISPLAY_ICON to "DISPLAY_ICON"
        )
        for ((key, label) in candidates) {
            val bmp = try {
                metadata.getBitmap(key)
            } catch (_: Throwable) {
                null
            }
            if (bmp != null && !bmp.isRecycled && bmp.width > 0 && bmp.height > 0) {
                return bmp to label
            }
        }
        val uriStr = metadata.getString(MediaMetadata.METADATA_KEY_ALBUM_ART_URI)
            ?: metadata.getString(MediaMetadata.METADATA_KEY_ART_URI)
            ?: metadata.getString(MediaMetadata.METADATA_KEY_DISPLAY_ICON_URI)
        if (!uriStr.isNullOrBlank()) {
            try {
                val uri = Uri.parse(uriStr)
                if (uri.scheme == "content" || uri.scheme == "file") {
                    appContext.contentResolver.openInputStream(uri)?.use { stream ->
                        val decoded = BitmapFactory.decodeStream(stream)
                        if (decoded != null) return decoded to "URI (${uri.scheme})"
                    }
                }
            } catch (_: Throwable) {
            }
        }
        return null
    }

    private fun formatRating(metadata: MediaMetadata): String {
        val rating = try {
            metadata.getRating(MediaMetadata.METADATA_KEY_USER_RATING)
                ?: metadata.getRating(MediaMetadata.METADATA_KEY_RATING)
        } catch (_: Throwable) {
            null
        } ?: return ""
        return when {
            !rating.isRated -> ""
            rating.hasHeart() -> "Favorito"
            rating.isThumbUp -> "Me gusta"
            else -> "Calificado"
        }
    }

    private fun applyPlaybackState(state: PlaybackState?) {
        if (state == null) return
        val status = when (state.state) {
            PlaybackState.STATE_PLAYING -> PlaybackStatus.PLAYING
            PlaybackState.STATE_PAUSED -> PlaybackStatus.PAUSED
            PlaybackState.STATE_STOPPED -> PlaybackStatus.STOPPED
            PlaybackState.STATE_BUFFERING -> PlaybackStatus.BUFFERING
            PlaybackState.STATE_FAST_FORWARDING -> PlaybackStatus.FAST_FORWARDING
            PlaybackState.STATE_REWINDING -> PlaybackStatus.REWINDING
            PlaybackState.STATE_CONNECTING -> PlaybackStatus.CONNECTING
            else -> PlaybackStatus.NONE
        }
        basePositionMs = state.position.coerceAtLeast(0L)
        lastPlaybackUpdateElapsedMs = state.lastPositionUpdateTime.takeIf { it > 0L }
            ?: SystemClock.elapsedRealtime()

        val mask = state.actions
        val actions = SupportedActions(
            canPlay = (mask and PlaybackState.ACTION_PLAY) != 0L || (mask and PlaybackState.ACTION_PLAY_PAUSE) != 0L,
            canPause = (mask and PlaybackState.ACTION_PAUSE) != 0L || (mask and PlaybackState.ACTION_PLAY_PAUSE) != 0L,
            canSkipNext = (mask and PlaybackState.ACTION_SKIP_TO_NEXT) != 0L,
            canSkipPrevious = (mask and PlaybackState.ACTION_SKIP_TO_PREVIOUS) != 0L,
            canStop = (mask and PlaybackState.ACTION_STOP) != 0L,
            canSeek = (mask and PlaybackState.ACTION_SEEK_TO) != 0L,
            canFastForward = (mask and PlaybackState.ACTION_FAST_FORWARD) != 0L,
            canRewind = (mask and PlaybackState.ACTION_REWIND) != 0L,
            canSetShuffle = mask != 0L,
            canSetRepeat = mask != 0L,
            rawActionsMask = mask
        )

        _state.update {
            it.copy(
                playbackStatus = status,
                positionMs = basePositionMs,
                bufferedPositionMs = state.bufferedPosition.coerceAtLeast(0L),
                playbackSpeed = if (state.playbackSpeed > 0f) state.playbackSpeed else 1f,
                supportedActions = actions
            )
        }
    }

    private fun applyQueue(queue: List<MediaSession.QueueItem>?) {
        val currentId = activeController?.playbackState?.activeQueueItemId ?: -1L
        val entries = queue.orEmpty().map { item ->
            QueueEntry(
                queueId = item.queueId,
                title = item.description.title?.toString() ?: "Pista #${item.queueId}",
                subtitle = item.description.subtitle?.toString().orEmpty(),
                isCurrent = item.queueId == currentId
            )
        }
        _state.update { it.copy(queueItems = entries) }
    }

    private fun applyNotificationFallback(snapshot: NotificationMediaSnapshot) {
        logEvent("Notif BT/Media [${snapshot.packageName}]: ${snapshot.title} — ${snapshot.artist}")
        // If an active MediaSession already provides metadata, only fill missing artwork/fields
        val hasActiveSessionMeta = activeController?.metadata != null
        val current = _state.value
        if (hasActiveSessionMeta && current.track.hasTrackInfo) {
            if (current.track.artwork == null && snapshot.artwork != null) {
                val palette = ColorExtractor.extractPalette(snapshot.artwork)
                _state.update {
                    it.copy(
                        track = it.track.copy(
                            artwork = snapshot.artwork,
                            artworkSource = "NOTIF_ICON",
                            artworkWidth = snapshot.artwork.width,
                            artworkHeight = snapshot.artwork.height
                        ),
                        palette = palette
                    )
                }
            }
            return
        }

        val art = snapshot.artwork
        val palette = ColorExtractor.extractPalette(art)
        _state.update {
            it.copy(
                track = TrackMetadata(
                    title = snapshot.title,
                    artist = snapshot.artist,
                    album = snapshot.album,
                    artwork = art,
                    artworkSource = if (art != null) "NOTIF_ICON" else "",
                    artworkWidth = art?.width ?: 0,
                    artworkHeight = art?.height ?: 0,
                    sourcePackage = snapshot.packageName
                ),
                palette = palette,
                connectionStatus = it.connectionStatus.copy(
                    activeSessionPackage = snapshot.packageName,
                    activeSessionSourceLabel = "Notificación BT / Media",
                    lastUpdateTimeMs = System.currentTimeMillis()
                )
            )
        }
    }

    private fun syncNwdBtState() {
        val bridge = nwdBtBridge ?: return
        if (!bridge.isConnected) return
        val a2dp = bridge.isConnectA2dp()
        val avrcp = bridge.isConnectAvrcp()
        val hfp = bridge.isConnectHfp()
        val playing = bridge.isBtMusicPlaying()
        val connPair = bridge.getConnectDevice()
        val remoteName = connPair?.first?.takeIf { it.isNotBlank() }
            ?: bridge.getRemoteDeviceName().orEmpty()
        val remoteAddr = connPair?.second.orEmpty()
        val nwdVol = bridge.getSpeakerVolume()
        val nwdMax = bridge.getMaxSpeakerVolume()?.takeIf { it > 0 }
        val nwdMuted = bridge.isBtMusicMute()
        logEvent("NWD estado: dev=$remoteName A2DP=$a2dp AVRCP=$avrcp HFP=$hfp Play=$playing Vol=$nwdVol/$nwdMax")
        _state.update { current ->
            val resolvedName = remoteName.ifBlank { current.connectedDevice?.name.orEmpty() }
            val resolvedAddr = remoteAddr.ifBlank { current.connectedDevice?.address.orEmpty() }
            val updatedDevice = when {
                resolvedName.isNotBlank() && (a2dp || avrcp || hfp || playing || current.connectedDevice != null) -> BluetoothDeviceInfo(
                    name = resolvedName,
                    address = resolvedAddr,
                    isConnected = a2dp || avrcp || hfp || playing,
                    a2dpSinkState = if (a2dp || playing) "Conectado (NWD)" else "Desconectado",
                    avrcpControllerState = if (avrcp || playing) "Conectado (NWD)" else "Desconectado",
                    possibleOs = guessOs(resolvedName, "")
                )
                else -> current.connectedDevice
            }
            current.copy(
                connectedDevice = updatedDevice,
                volumeCurrent = nwdVol ?: current.volumeCurrent,
                volumeMax = nwdMax ?: current.volumeMax,
                isMuted = if (nwdVol != null) nwdMuted || nwdVol == 0 else current.isMuted,
                playbackStatus = if (playing) PlaybackStatus.PLAYING else if (current.playbackStatus == PlaybackStatus.NONE) PlaybackStatus.PAUSED else current.playbackStatus,
                connectionStatus = current.connectionStatus.copy(
                    activeSessionSourceLabel = if (a2dp || avrcp) "NWD BTFeature" else current.connectionStatus.activeSessionSourceLabel,
                    activeSessionPackage = if (a2dp || avrcp) "com.bt.BTFeature" else current.connectionStatus.activeSessionPackage
                )
            )
        }
    }

    private fun handleNwdBtBroadcast(intent: Intent) {
        val action = intent.action ?: return
        when (action) {
            NwdBtBridge.ACTION_AVRCP_MUSIC_ID3 -> {
                val title = intent.getStringExtra(NwdBtBridge.EXTRA_AVRCP_ID3_TITLE).orEmpty()
                val artist = intent.getStringExtra(NwdBtBridge.EXTRA_AVRCP_ID3_ARTIST).orEmpty()
                val artUri = intent.getStringExtra(NwdBtBridge.EXTRA_AVRCP_ALBUM_ART_URI).orEmpty()
                val prev = _state.value.track
                val isNewTrack = (title.isNotBlank() && title != prev.title) ||
                    (artist.isNotBlank() && artist != prev.artist)
                if (isNewTrack) {
                    basePositionMs = 0L
                    lastPlaybackUpdateElapsedMs = SystemClock.elapsedRealtime()
                }
                logEvent("NWD ID3: $title — $artist${if (artUri.isNotBlank()) " [art=$artUri]" else ""}")
                val artBitmap = if (artUri.isNotBlank()) {
                    try {
                        val uri = Uri.parse(artUri)
                        if (uri.scheme == "content" || uri.scheme == "file") {
                            appContext.contentResolver.openInputStream(uri)?.use { BitmapFactory.decodeStream(it) }
                        } else null
                    } catch (_: Throwable) {
                        null
                    }
                } else null
                val palette = ColorExtractor.extractPalette(artBitmap)
                _state.update { current ->
                    current.copy(
                        positionMs = if (isNewTrack) 0L else current.positionMs,
                        lyrics = if (isNewTrack) emptyList() else current.lyrics,
                        lyricsSynced = if (isNewTrack) false else current.lyricsSynced,
                        lyricsStatus = if (isNewTrack) "Buscando letra..." else current.lyricsStatus,
                        track = current.track.copy(
                            title = title.ifBlank { current.track.title },
                            artist = artist.ifBlank { current.track.artist },
                            album = if (isNewTrack) "" else current.track.album,
                            genre = if (isNewTrack) "" else current.track.genre,
                            year = if (isNewTrack) 0L else current.track.year,
                            durationMs = if (isNewTrack) 0L else current.track.durationMs,
                            artwork = artBitmap ?: if (isNewTrack) null else current.track.artwork,
                            artworkUri = artUri.ifBlank { if (isNewTrack) "" else current.track.artworkUri },
                            artworkSource = if (artBitmap != null) "NWD_AVRCP_URI" else if (isNewTrack) "" else current.track.artworkSource,
                            artworkWidth = artBitmap?.width ?: if (isNewTrack) 0 else current.track.artworkWidth,
                            artworkHeight = artBitmap?.height ?: if (isNewTrack) 0 else current.track.artworkHeight,
                            sourcePackage = "com.bt.BTFeature (NWD)"
                        ),
                        palette = if (artBitmap != null) palette else current.palette,
                        connectionStatus = current.connectionStatus.copy(
                            activeSessionSourceLabel = "NWD AVRCP ID3",
                            activeSessionPackage = "com.nwd.bt.music",
                            lastUpdateTimeMs = System.currentTimeMillis()
                        )
                    )
                }

                // Refresh connected device name if not populated yet
                if (_state.value.connectedDevice == null || _state.value.connectedDevice?.name.isNullOrBlank()) {
                    syncNwdBtState()
                }

                // Fetch HD cover art, missing metadata & synchronized karaoke lyrics
                if (title.isNotBlank()) {
                    val lookupKey = "${title.trim()}|${artist.trim()}".lowercase(Locale.getDefault())
                    if (isNewTrack || lookupKey != artworkLookupKey || _state.value.track.artwork == null) {
                        artworkLookupKey = lookupKey
                        ioScope.launch {
                            if (artBitmap == null) {
                                val online = onlineArtworkFetcher.fetch(title, artist)
                                if (online != null) {
                                    val currentTrack = _state.value.track
                                    val stillSame = "${currentTrack.title.trim()}|${currentTrack.artist.trim()}"
                                        .lowercase(Locale.getDefault()) == lookupKey
                                    if (stillSame) {
                                        val newPalette = if (online.artwork != null) {
                                            ColorExtractor.extractPalette(online.artwork)
                                        } else _state.value.palette
                                        _state.update { s ->
                                            s.copy(
                                                track = s.track.copy(
                                                    artwork = online.artwork ?: s.track.artwork,
                                                    artworkSource = if (online.artwork != null) "ONLINE_HD" else s.track.artworkSource,
                                                    artworkWidth = online.artwork?.width ?: s.track.artworkWidth,
                                                    artworkHeight = online.artwork?.height ?: s.track.artworkHeight,
                                                    album = s.track.album.ifBlank { online.album },
                                                    genre = s.track.genre.ifBlank { online.genre },
                                                    year = if (s.track.year > 0L) s.track.year else online.year,
                                                    durationMs = if (s.track.durationMs > 0L) s.track.durationMs else online.durationMs
                                                ),
                                                palette = newPalette
                                            )
                                        }
                                        if (online.artwork != null) {
                                            logEvent("Carátula HD cargada: ${online.album.ifBlank { title }}")
                                        }
                                    }
                                }
                            }

                            val lyricsRes = onlineArtworkFetcher.fetchLyrics(title, artist)
                            val currentTrack = _state.value.track
                            val stillSameLyrics = "${currentTrack.title.trim()}|${currentTrack.artist.trim()}"
                                .lowercase(Locale.getDefault()) == lookupKey
                            if (stillSameLyrics) {
                                if (lyricsRes != null) {
                                    _state.update {
                                        it.copy(
                                            lyrics = lyricsRes.lines,
                                            lyricsSynced = lyricsRes.isSynced,
                                            lyricsStatus = if (lyricsRes.isSynced) "Karaoke sincronizado" else "Letra disponible"
                                        )
                                    }
                                    logEvent("Letra cargada (${lyricsRes.lines.size} líneas, sync=${lyricsRes.isSynced})")
                                } else {
                                    _state.update {
                                        it.copy(
                                            lyrics = emptyList(),
                                            lyricsSynced = false,
                                            lyricsStatus = if (onlineArtworkFetcher.hasInternet()) "Letra no encontrada" else "Sin conexión a internet"
                                        )
                                    }
                                }
                            }
                        }
                    }
                }
            }

            NwdBtBridge.ACTION_BT_MUSIC_PLAY -> {
                logEvent("NWD: PLAY")
                _state.update { it.copy(playbackStatus = PlaybackStatus.PLAYING) }
                nwdBtBridge?.queryA2dpId3Info()
            }

            NwdBtBridge.ACTION_BT_MUSIC_PAUSE -> {
                logEvent("NWD: PAUSE")
                _state.update { it.copy(playbackStatus = PlaybackStatus.PAUSED) }
            }

            NwdBtBridge.ACTION_A2DP_ESTABLISHED -> {
                logEvent("NWD: A2DP establecido")
                syncNwdBtState()
                nwdBtBridge?.queryA2dpId3Info()
            }

            NwdBtBridge.ACTION_A2DP_RELEASE -> {
                logEvent("NWD: A2DP liberado")
                syncNwdBtState()
            }

            NwdBtBridge.ACTION_AVRCP_ESTABLISHED -> {
                logEvent("NWD: AVRCP establecido")
                syncNwdBtState()
                nwdBtBridge?.queryA2dpId3Info()
            }

            NwdBtBridge.ACTION_AVRCP_RELEASE -> {
                logEvent("NWD: AVRCP liberado")
                syncNwdBtState()
            }

            NwdBtBridge.ACTION_A2DP_INFO_SINK -> {
                val name = intent.getStringExtra(NwdBtBridge.KEY_A2DP_INFO_NAME).orEmpty()
                val addr = intent.getStringExtra(NwdBtBridge.KEY_A2DP_INFO_ADDR).orEmpty()
                logEvent("NWD A2DP INFO: $name ($addr)")
                if (name.isNotBlank() || addr.isNotBlank()) {
                    _state.update { current ->
                        current.copy(
                            connectedDevice = BluetoothDeviceInfo(
                                name = name.ifBlank { addr },
                                address = addr,
                                isConnected = true,
                                a2dpSinkState = "Conectado (NWD)",
                                avrcpControllerState = if (nwdBtBridge?.isConnectAvrcp() == true) "Conectado (NWD)" else "Disponible",
                                possibleOs = guessOs(name, "")
                            )
                        )
                    }
                    nwdBtBridge?.queryA2dpId3Info()
                }
            }

            NwdBtBridge.ACTION_BT_CONNECTION_CHANGE -> {
                val name = intent.getStringExtra(NwdBtBridge.EXTRA_BT_DEVICE_NAME).orEmpty()
                val addr = intent.getStringExtra(NwdBtBridge.EXTRA_BT_DEVICE_ADDRESS).orEmpty()
                val evt = intent.getIntExtra(NwdBtBridge.EXTRA_BT_CONNECTION_EVENT, -1)
                logEvent("NWD BT CONN: $name ($addr) evt=$evt")
                if (evt == 1 && (name.isNotBlank() || addr.isNotBlank())) {
                    _state.update { current ->
                        current.copy(
                            connectedDevice = BluetoothDeviceInfo(
                                name = name.ifBlank { addr },
                                address = addr,
                                isConnected = true,
                                a2dpSinkState = "Conectado (NWD)",
                                avrcpControllerState = "Conectado (NWD)",
                                possibleOs = guessOs(name, "")
                            )
                        )
                    }
                    nwdBtBridge?.queryA2dpId3Info()
                } else if (evt == 0) {
                    syncNwdBtState()
                }
            }

            else -> {
                logEvent("NWD evento: ${action.substringAfterLast('.')}")
            }
        }
    }

    private fun applyLegacyBroadcast(intent: Intent) {
        val extrasDump = intent.extras?.keySet()?.joinToString(", ") { k ->
            val v = runCatching { @Suppress("DEPRECATION") intent.extras?.get(k)?.toString() }.getOrNull()
            "$k=$v"
        }.orEmpty()
        if (extrasDump.isNotBlank()) {
            logEvent("Broadcast [${intent.action}]: ${extrasDump.take(140)}")
        }
        val title = intent.getStringExtra("track")
            ?: intent.getStringExtra("title")
            ?: intent.getStringExtra("song")
            ?: intent.getStringExtra("songName")
            ?: intent.getStringExtra("name")
            ?: return
        val artist = intent.getStringExtra("artist")
            ?: intent.getStringExtra("singer")
            ?: intent.getStringExtra("artistName")
            ?: ""
        val album = intent.getStringExtra("album")
            ?: intent.getStringExtra("albumName")
            ?: ""
        val playing = intent.getBooleanExtra("playing", true)
        val duration = intent.getLongExtra("duration", 0L)
        _state.update {
            it.copy(
                track = it.track.copy(
                    title = title,
                    artist = artist,
                    album = album,
                    durationMs = if (duration > 0L) duration else it.track.durationMs,
                    sourcePackage = intent.action ?: "Broadcast BT / NWD"
                ),
                playbackStatus = if (playing) PlaybackStatus.PLAYING else PlaybackStatus.PAUSED
            )
        }
    }

    private fun dispatchMediaKey(keyCode: Int) {
        val eventTime = SystemClock.uptimeMillis()
        val down = KeyEvent(eventTime, eventTime, KeyEvent.ACTION_DOWN, keyCode, 0)
        val up = KeyEvent(eventTime, eventTime, KeyEvent.ACTION_UP, keyCode, 0)
        audioManager.dispatchMediaKeyEvent(down)
        audioManager.dispatchMediaKeyEvent(up)
        // Also try ordered broadcast for NWD/Q9 head-unit receivers that listen to ACTION_MEDIA_BUTTON
        runCatching {
            val btnDown = Intent(Intent.ACTION_MEDIA_BUTTON).apply {
                setPackage("com.nwd.bt.music")
                putExtra(Intent.EXTRA_KEY_EVENT, down)
            }
            val btnUp = Intent(Intent.ACTION_MEDIA_BUTTON).apply {
                setPackage("com.nwd.bt.music")
                putExtra(Intent.EXTRA_KEY_EVENT, up)
            }
            appContext.sendBroadcast(btnDown)
            appContext.sendBroadcast(btnUp)
        }
    }

    @SuppressLint("MissingPermission")
    fun startScan() {
        val adapter = bluetoothAdapter
        if (adapter == null) {
            _state.update { it.copy(bluetoothFeedback = "Este equipo no expone un adaptador Bluetooth estándar.") }
            return
        }
        if (!hasBluetoothScanPermission()) {
            _state.update { it.copy(bluetoothFeedback = "Falta permiso para buscar dispositivos Bluetooth cercanos.") }
            return
        }
        try {
            if (adapter.isDiscovering) {
                adapter.cancelDiscovery()
            }
            discoveredMap.clear()
            _state.update { it.copy(discoveredDevices = emptyList(), isScanning = true) }
            val started = adapter.startDiscovery()
            if (!started) {
                _state.update {
                    it.copy(
                        isScanning = false,
                        bluetoothFeedback = "El firmware Q9 no permitió el escaneo directo. Usa la lista de guardados o la app BT del estéreo."
                    )
                }
            }
        } catch (e: SecurityException) {
            _state.update { it.copy(isScanning = false, bluetoothFeedback = "Permiso denegado: ${e.message}") }
        }
    }

    @SuppressLint("MissingPermission")
    fun stopScan() {
        try {
            bluetoothAdapter?.cancelDiscovery()
        } catch (_: Throwable) {
        }
        _state.update { it.copy(isScanning = false) }
    }

    @SuppressLint("MissingPermission")
    fun pairDevice(address: String) {
        val adapter = bluetoothAdapter ?: return
        if (!hasBluetoothConnectPermission()) return
        try {
            stopScan()
            val device = adapter.getRemoteDevice(address)
            val started = device.createBond()
            _state.update {
                it.copy(
                    bluetoothFeedback = if (started) "Solicitando emparejamiento con ${safeDeviceName(device)}..."
                    else "No se pudo iniciar el emparejamiento con ${safeDeviceName(device)}."
                )
            }
            logEvent("Emparejando: ${safeDeviceName(device)} ($address)")
        } catch (e: Throwable) {
            _state.update { it.copy(bluetoothFeedback = "Error al emparejar: ${e.message}") }
        }
    }

    @SuppressLint("MissingPermission")
    fun connectDevice(address: String) {
        val adapter = bluetoothAdapter ?: return
        if (!hasBluetoothConnectPermission()) {
            _state.update { it.copy(bluetoothFeedback = "Falta permiso Bluetooth (BLUETOOTH_CONNECT).") }
            return
        }
        try {
            stopScan()
            val device = adapter.getRemoteDevice(address)
            val name = safeDeviceName(device)
            val bridge = nwdBtBridge
            if (bridge?.isConnected == true) {
                val ok = bridge.connectA2dp(address)
                logEvent("NWD connectA2dp($name / $address) = $ok")
                _state.update {
                    it.copy(
                        bluetoothFeedback = if (ok) "Conectando audio A2DP con $name vía NWD BTFeature..."
                        else "NWD BTFeature rechazó connectA2dp($address)."
                    )
                }
                syncNwdBtState()
                return
            }
            if (device.bondState != BluetoothDevice.BOND_BONDED) {
                pairDevice(address)
                return
            }

            val results = mutableListOf<String>()
            var anySuccess = false

            val a2dpProxy = a2dpSinkProxy
            if (a2dpProxy == null) {
                results.add("A2DP_SINK: servicio no disponible en este Q9")
            } else {
                val (ok, detail) = invokeProfileMethod(a2dpProxy, "connect", device)
                anySuccess = anySuccess || ok
                results.add("A2DP_SINK: $detail")
            }

            val avrcpProxy = avrcpControllerProxy
            if (avrcpProxy == null) {
                results.add("AVRCP_CTRL: servicio no disponible en este Q9")
            } else {
                val (ok, detail) = invokeProfileMethod(avrcpProxy, "connect", device)
                anySuccess = anySuccess || ok
                results.add("AVRCP_CTRL: $detail")
            }

            val summary = results.joinToString(" | ")
            logEvent("Connect $name -> $summary")

            val feedback = if (anySuccess) {
                "Conectando audio BT con $name..."
            } else {
                "El sistema Android del estéreo bloqueó la conexión directa ($summary). " +
                    "Solución: abre el Bluetooth en tu teléfono y toca el nombre de tu estéreo Q9 para conectar el audio, " +
                    "o usa la app Bluetooth propia del estéreo."
            }
            _state.update { it.copy(bluetoothFeedback = feedback) }
            refreshBluetoothDevices()
        } catch (e: Throwable) {
            logEvent("Error connectDevice: ${e.javaClass.simpleName}: ${e.message}")
            _state.update { it.copy(bluetoothFeedback = "Error al conectar: ${e.message}") }
        }
    }

    @SuppressLint("MissingPermission")
    fun disconnectDevice(address: String) {
        val adapter = bluetoothAdapter ?: return
        if (!hasBluetoothConnectPermission()) return
        try {
            val device = adapter.getRemoteDevice(address)
            val name = safeDeviceName(device)
            val bridge = nwdBtBridge
            if (bridge?.isConnected == true && bridge.disconnectA2dp()) {
                logEvent("NWD disconnectA2dp($name) OK")
                _state.update { it.copy(bluetoothFeedback = "Desconectando audio A2DP de $name (NWD)...") }
                syncNwdBtState()
                return
            }
            var anySuccess = false
            val details = mutableListOf<String>()
            a2dpSinkProxy?.let { proxy ->
                val (ok, detail) = invokeProfileMethod(proxy, "disconnect", device)
                anySuccess = anySuccess || ok
                details.add("A2DP_SINK: $detail")
            }
            avrcpControllerProxy?.let { proxy ->
                val (ok, detail) = invokeProfileMethod(proxy, "disconnect", device)
                anySuccess = anySuccess || ok
                details.add("AVRCP_CTRL: $detail")
            }
            logEvent("Disconnect $name -> ${details.joinToString(" | ")}")
            _state.update {
                it.copy(
                    bluetoothFeedback = if (anySuccess) "Desconectando $name..."
                    else "Android no permitió desconectar desde la app. Hazlo desde tu teléfono o la app Bluetooth del estéreo."
                )
            }
            refreshBluetoothDevices()
        } catch (_: Throwable) {
        }
    }

    @SuppressLint("MissingPermission")
    fun probeSpp(address: String) {
        val adapter = bluetoothAdapter ?: run {
            _state.update { it.copy(bluetoothFeedback = "Este dispositivo no tiene adaptador Bluetooth.") }
            return
        }
        if (!hasBluetoothConnectPermission()) {
            _state.update { it.copy(bluetoothFeedback = "Falta permiso Bluetooth (BLUETOOTH_CONNECT).") }
            return
        }
        // Trigger SDP UUID refresh too so we see all exposed profiles
        runCatching {
            val remote = adapter.getRemoteDevice(address)
            remote.fetchUuidsWithSdp()
        }
        sppProbe?.disconnect()
        val probe = BluetoothSppProbe(
            bluetoothAdapter = adapter,
            onStatus = { msg ->
                logEvent("SPP: $msg")
                _state.update { it.copy(bluetoothFeedback = msg) }
            },
            onBytesReceived = { rx ->
                logEvent("SPP $rx")
            }
        )
        sppProbe = probe
        ioScope.launch {
            probe.connect(address)
            refreshBluetoothDevices()
        }
    }

    fun clearBluetoothFeedback() {
        _state.update { it.copy(bluetoothFeedback = "") }
    }

    fun exportNwdApks() {
        ioScope.launch {
            val pm = appContext.packageManager
            val targets = listOf("com.nwd.bt.music", "com.nwd.kernel")
            val exported = mutableListOf<String>()
            val errors = mutableListOf<String>()

            for (pkg in targets) {
                try {
                    val appInfo = pm.getApplicationInfo(pkg, 0)
                    val srcFile = java.io.File(appInfo.sourceDir)
                    if (!srcFile.exists() || !srcFile.canRead()) {
                        errors.add("$pkg: sin acceso a ${srcFile.name}")
                        continue
                    }
                    val fileName = "$pkg.apk"
                    val values = android.content.ContentValues().apply {
                        put(android.provider.MediaStore.Downloads.DISPLAY_NAME, fileName)
                        put(android.provider.MediaStore.Downloads.MIME_TYPE, "application/vnd.android.package-archive")
                        put(android.provider.MediaStore.Downloads.IS_PENDING, 1)
                    }
                    val resolver = appContext.contentResolver
                    val uri = resolver.insert(
                        android.provider.MediaStore.Downloads.EXTERNAL_CONTENT_URI,
                        values
                    )
                    if (uri == null) {
                        errors.add("$pkg: no se pudo crear en Descargas")
                        continue
                    }
                    resolver.openOutputStream(uri)?.use { out ->
                        srcFile.inputStream().use { inp -> inp.copyTo(out) }
                    }
                    values.clear()
                    values.put(android.provider.MediaStore.Downloads.IS_PENDING, 0)
                    resolver.update(uri, values, null, null)

                    val sizeMb = String.format(Locale.getDefault(), "%.1f MB", srcFile.length() / (1024f * 1024f))
                    exported.add("$fileName ($sizeMb)")
                    logEvent("APK copiado a Descargas: $fileName ($sizeMb)")
                } catch (e: PackageManager.NameNotFoundException) {
                    errors.add("$pkg: no instalado")
                } catch (e: Throwable) {
                    errors.add("$pkg: ${e.message ?: e.javaClass.simpleName}")
                    logEvent("Error copiando $pkg: ${e.message}")
                }
            }

            val msg = buildString {
                if (exported.isNotEmpty()) {
                    append("Copiado en Descargas: ")
                    append(exported.joinToString(", "))
                }
                if (errors.isNotEmpty()) {
                    if (isNotEmpty()) append(" · ")
                    append("Errores: ")
                    append(errors.joinToString(", "))
                }
            }.ifBlank { "No se encontraron APKs para copiar." }

            _state.update { it.copy(bluetoothFeedback = msg) }
        }
    }

    @Suppress("DEPRECATION")
    fun inspectNwdPackage() {
        val pm = appContext.packageManager
        val targets = listOf("com.nwd.bt.music", "com.nwd.bt", "com.nwd.kernel")
        val flags = PackageManager.GET_ACTIVITIES or
            PackageManager.GET_SERVICES or
            PackageManager.GET_RECEIVERS or
            PackageManager.GET_PROVIDERS
        var foundAny = false
        val summaryLines = mutableListOf<String>()

        for (pkg in targets) {
            try {
                val info = pm.getPackageInfo(pkg, flags)
                foundAny = true
                val services = info.services.orEmpty()
                val receivers = info.receivers.orEmpty()
                val providers = info.providers.orEmpty()
                val activities = info.activities.orEmpty()

                if (providers.isNotEmpty()) {
                    logEvent("NWD [$pkg] PROV: ${providers.joinToString { "${it.authority}(${if (it.exported) "E" else "-"})" }}")
                }
                if (services.isNotEmpty()) {
                    logEvent("NWD [$pkg] SVC: ${services.joinToString { "${it.name}(${if (it.exported) "E" else "-"})" }}")
                }
                if (receivers.isNotEmpty()) {
                    logEvent("NWD [$pkg] RCV: ${receivers.joinToString { "${it.name}(${if (it.exported) "E" else "-"})" }}")
                }
                if (activities.isNotEmpty()) {
                    logEvent("NWD [$pkg] ACT: ${activities.joinToString { it.name.substringAfterLast('.') }}")
                }
                summaryLines.add("$pkg: ${services.size}S/${receivers.size}R/${providers.size}P")

                // Probe exported KernelService Binder descriptor (read-only check)
                if (pkg == "com.nwd.kernel") {
                    val ks = services.firstOrNull { it.exported }
                    if (ks != null) {
                        probeKernelService(pkg, ks.name, ks.permission)
                    }
                }
            } catch (_: PackageManager.NameNotFoundException) {
                // Package not installed on this firmware
            } catch (e: Throwable) {
                logEvent("NWD [$pkg] err: ${e.message}")
            }
        }

        val feedback = if (foundAny) {
            "Inspección NWD lista (${summaryLines.joinToString(" · ")}). Revisa 'Eventos recientes' abajo."
        } else {
            "No se pudo leer com.nwd.bt.music desde PackageManager."
        }
        _state.update { it.copy(bluetoothFeedback = feedback) }
    }

    private fun probeKernelService(pkg: String, serviceClass: String, requiredPermission: String?) {
        if (!requiredPermission.isNullOrBlank()) {
            logEvent("KernelService requiere permiso: $requiredPermission")
        }
        try {
            val intent = Intent().setClassName(pkg, serviceClass)
            val conn = object : android.content.ServiceConnection {
                override fun onServiceConnected(name: ComponentName?, service: android.os.IBinder?) {
                    val desc = runCatching { service?.interfaceDescriptor }.getOrNull() ?: "null"
                    logEvent("KernelService BIND OK! Descriptor: $desc")
                    runCatching { appContext.unbindService(this) }
                }

                override fun onServiceDisconnected(name: ComponentName?) {}
            }
            val bound = appContext.bindService(intent, conn, Context.BIND_AUTO_CREATE)
            logEvent("KernelService bindService() = $bound")
        } catch (e: SecurityException) {
            logEvent("KernelService bloqueado: ${e.message}")
        } catch (e: Throwable) {
            logEvent("KernelService err: ${e.javaClass.simpleName}: ${e.message}")
        }
    }

    private fun invokeProfileMethod(
        proxy: BluetoothProfile,
        methodName: String,
        device: BluetoothDevice
    ): Pair<Boolean, String> {
        return try {
            val method = proxy.javaClass.getMethod(methodName, BluetoothDevice::class.java)
            method.isAccessible = true
            val result = method.invoke(proxy, device)
            if (result == true) true to "OK" else false to "rechazado ($result)"
        } catch (e: java.lang.reflect.InvocationTargetException) {
            val cause = e.targetException ?: e
            val short = cause.message?.take(60) ?: cause.javaClass.simpleName
            if (cause is SecurityException || short.contains("BLUETOOTH_PRIVILEGED", ignoreCase = true)) {
                false to "bloqueado (requiere BLUETOOTH_PRIVILEGED)"
            } else {
                false to "${cause.javaClass.simpleName}: $short"
            }
        } catch (e: Throwable) {
            false to (e.javaClass.simpleName)
        }
    }

    private fun hasBluetoothScanPermission(): Boolean {
        return if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
            ContextCompat.checkSelfPermission(
                appContext,
                Manifest.permission.BLUETOOTH_SCAN
            ) == PackageManager.PERMISSION_GRANTED
        } else {
            ContextCompat.checkSelfPermission(
                appContext,
                Manifest.permission.ACCESS_FINE_LOCATION
            ) == PackageManager.PERMISSION_GRANTED
        }
    }

    private fun detectVendorBluetoothApps() {
        try {
            val pm = appContext.packageManager
            val intent = Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_LAUNCHER)
            val resolved = pm.queryIntentActivities(intent, 0)
            val keywords = listOf(
                "bluetooth", "btmusic", "btdial", "btphone", "btcall", "carbt",
                "avrcp", "bt_app", "btapp", "syu", "fyt", "xyauto", "autochips",
                "phonebt", "mct", "goc", "goodocom", "bc8", "zlink", "carlink",
                "a2dp", "hfp", "btradio", "bt.", ".bt", "bt "
            )
            val excluded = setOf(appContext.packageName, "com.android.settings")
            val found = resolved.mapNotNull { ri ->
                val pkg = ri.activityInfo?.packageName ?: return@mapNotNull null
                if (pkg in excluded) return@mapNotNull null
                val label = ri.loadLabel(pm)?.toString().orEmpty()
                val haystack = "$pkg $label".lowercase(Locale.getDefault())
                if (keywords.any { haystack.contains(it) }) {
                    (label.ifBlank { pkg }) to pkg
                } else null
            }.distinctBy { it.second }.sortedBy { it.first }
            _state.update { it.copy(vendorBtApps = found) }
            if (found.isNotEmpty()) {
                logEvent("Apps BT Q9 detectadas: ${found.joinToString { "${it.first} (${it.second})" }}")
            } else {
                logEvent("No se detectaron apps BT con launcher (total apps: ${resolved.size})")
            }
        } catch (e: Throwable) {
            logEvent("Error listando apps BT: ${e.message}")
        }
    }

    private fun registerReceivers() {
        if (receiversRegistered) return
        val filter = IntentFilter().apply {
            addAction(BluetoothAdapter.ACTION_STATE_CHANGED)
            addAction(BluetoothAdapter.ACTION_DISCOVERY_STARTED)
            addAction(BluetoothAdapter.ACTION_DISCOVERY_FINISHED)
            addAction(BluetoothDevice.ACTION_FOUND)
            addAction(BluetoothDevice.ACTION_ACL_CONNECTED)
            addAction(BluetoothDevice.ACTION_ACL_DISCONNECTED)
            addAction(BluetoothDevice.ACTION_BOND_STATE_CHANGED)
            addAction(ACTION_BATTERY_LEVEL_CHANGED)
            addAction(ACTION_A2DP_SINK_STATE_CHANGED)
            addAction(ACTION_AVRCP_CONTROLLER_STATE_CHANGED)
            addAction(ACTION_VOLUME_CHANGED)
            addAction(NwdBtBridge.ACTION_AVRCP_MUSIC_ID3)
            addAction(NwdBtBridge.ACTION_BT_MUSIC_PLAY)
            addAction(NwdBtBridge.ACTION_BT_MUSIC_PAUSE)
            addAction(NwdBtBridge.ACTION_BT_MUSIC_CONNECTING)
            addAction(NwdBtBridge.ACTION_A2DP_ESTABLISHED)
            addAction(NwdBtBridge.ACTION_A2DP_RELEASE)
            addAction(NwdBtBridge.ACTION_AVRCP_ESTABLISHED)
            addAction(NwdBtBridge.ACTION_AVRCP_RELEASE)
            addAction(NwdBtBridge.ACTION_BT_CONNECTION_CHANGE)
            addAction(NwdBtBridge.ACTION_A2DP_INFO_SINK)
            addAction(NwdBtBridge.ACTION_A2DP_STATE_SINK)
            addAction(NwdBtBridge.ACTION_HFP_INFO_SINK)
            addAction("com.android.music.metachanged")
            addAction("com.android.music.playstatechanged")
            addAction("com.android.music.queuechanged")
            addAction("com.spotify.music.metadatachanged")
            addAction("com.android.bluetooth.avrcpcontroller.action.TRACK_CHANGED")
            addAction("com.nwd.bt.music.metachanged")
            addAction("com.nwd.bt.music.playstatechanged")
            addAction("com.nwd.action.ACTION_BT_MUSIC_INFO")
            addAction("com.nwd.action.BT_MUSIC_INFO")
            addAction("com.nwd.bt.ACTION_MUSIC_INFO")
            addAction("com.nwd.android.bt.music.info")
            addAction("com.syu.bt.ACTION_MEDIA_META")
            addAction("com.tw.action.META_CHANGED")
            addAction("com.xyauto.bt.META_CHANGED")
        }
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            appContext.registerReceiver(systemReceiver, filter, Context.RECEIVER_EXPORTED)
        } else {
            @Suppress("UnspecifiedRegisterReceiverFlag")
            appContext.registerReceiver(systemReceiver, filter)
        }
        receiversRegistered = true
    }

    @Suppress("DEPRECATION")
    private fun getBluetoothDeviceExtra(intent: Intent): BluetoothDevice? {
        return if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            intent.getParcelableExtra(BluetoothDevice.EXTRA_DEVICE, BluetoothDevice::class.java)
        } else {
            intent.getParcelableExtra(BluetoothDevice.EXTRA_DEVICE)
        }
    }

    private fun logEvent(message: String) {
        val stamp = SimpleDateFormat("HH:mm:ss", Locale.getDefault()).format(Date())
        _state.update { current ->
            val updated = (listOf("$stamp · $message") + current.rawEventLog).take(35)
            current.copy(rawEventLog = updated)
        }
    }
    // endregion

    // region Demo Mode
    private data class DemoTrack(
        val title: String,
        val artist: String,
        val album: String,
        val genre: String,
        val year: Long,
        val durationMs: Long,
        val c1: Int,
        val c2: Int
    )

    private fun buildDemoTracks(): List<DemoTrack> = listOf(
        DemoTrack("Midnight Drive", "Synthwave Collective", "Neon Highway", "Synthwave", 2025, 224_000L, 0xFF0EA5E9.toInt(), 0xFF4F46E5.toInt()),
        DemoTrack("Costa Azul", "Cámara Lenta", "Verano en Ruta", "Indie Pop", 2024, 198_000L, 0xFF10B981.toInt(), 0xFF0284C7.toInt()),
        DemoTrack("Ciudad de Cristal", "Nocturna", "Horizonte Sur", "Electrónica", 2026, 256_000L, 0xFFF43F5E.toInt(), 0xFF7C3AED.toInt()),
        DemoTrack("Kilómetro 42", "Los Viajeros", "Autopista Norte", "Rock Alternativo", 2023, 212_000L, 0xFFF59E0B.toInt(), 0xFFEF4444.toInt())
    )

    private fun applyDemoTrack(index: Int, playing: Boolean) {
        val item = demoTracks[index]
        val art = createDemoArtwork(item.c1, item.c2)
        val track = TrackMetadata(
            title = item.title,
            artist = item.artist,
            album = item.album,
            albumArtist = item.artist,
            genre = item.genre,
            year = item.year,
            trackNumber = (index + 1).toLong(),
            numTracks = demoTracks.size.toLong(),
            discNumber = 1L,
            durationMs = item.durationMs,
            artwork = art,
            artworkSource = "DEMO_ARTWORK",
            artworkWidth = art.width,
            artworkHeight = art.height,
            sourcePackage = "demo.bluetooth.avrcp",
            mediaId = "demo_$index",
            ratingText = if (index % 2 == 0) "Favorito" else "",
            extraFields = mapOf(
                "PROTOCOL" to "AVRCP 1.6 (Simulación)",
                "CODEC" to "AAC / SBC (Demo)",
                "COVER_ART_BIP" to "512x512 px"
            )
        )
        basePositionMs = 42_000L
        lastPlaybackUpdateElapsedMs = SystemClock.elapsedRealtime()
        val demoDevice = BluetoothDeviceInfo(
            name = "iPhone 16 Pro (Demo)",
            address = "AA:BB:CC:11:22:33",
            alias = "iPhone de prueba",
            deviceClass = "Teléfono móvil",
            bondState = "Emparejado",
            batteryLevel = 84,
            isConnected = true,
            a2dpSinkState = "Conectado",
            avrcpControllerState = "Conectado",
            possibleOs = "iOS"
        )
        val queue = demoTracks.mapIndexed { idx, t ->
            QueueEntry(idx.toLong(), t.title, "${t.artist} · ${t.album}", idx == index)
        }
        val browse = demoTracks.mapIndexed { idx, t ->
            BrowseMediaItem("demo_$idx", t.title, "${t.artist} — ${t.album}", isBrowsable = false, isPlayable = true)
        }
        _state.update {
            it.copy(
                track = track,
                playbackStatus = if (playing) PlaybackStatus.PLAYING else PlaybackStatus.PAUSED,
                positionMs = basePositionMs,
                bufferedPositionMs = (basePositionMs + 35_000L).coerceAtMost(item.durationMs),
                connectedDevice = demoDevice,
                palette = ColorExtractor.extractPalette(art),
                supportedActions = SupportedActions(
                    canPlay = true, canPause = true, canSkipNext = true, canSkipPrevious = true,
                    canStop = true, canSeek = true, canFastForward = true, canRewind = true,
                    canSetShuffle = true, canSetRepeat = true, rawActionsMask = 0x3FFL
                ),
                queueItems = queue,
                browseStack = listOf("demo_root" to "Música (Demo BT)"),
                browseItems = browse
            )
        }
    }

    private fun createDemoArtwork(color1: Int, color2: Int): Bitmap {
        val size = 512
        val bitmap = Bitmap.createBitmap(size, size, Bitmap.Config.ARGB_8888)
        val canvas = Canvas(bitmap)
        val paint = Paint(Paint.ANTI_ALIAS_FLAG)
        paint.shader = LinearGradient(
            0f, 0f, size.toFloat(), size.toFloat(),
            color1, color2, Shader.TileMode.CLAMP
        )
        canvas.drawRect(0f, 0f, size.toFloat(), size.toFloat(), paint)

        // Subtle geometric vinyl rings for automotive feel
        paint.shader = null
        paint.style = Paint.Style.STROKE
        paint.color = AndroidColor.argb(46, 255, 255, 255)
        paint.strokeWidth = 3f
        canvas.drawCircle(size * 0.5f, size * 0.5f, 180f, paint)
        canvas.drawCircle(size * 0.5f, size * 0.5f, 130f, paint)
        canvas.drawCircle(size * 0.5f, size * 0.5f, 80f, paint)

        paint.style = Paint.Style.FILL
        paint.color = AndroidColor.argb(65, 255, 255, 255)
        canvas.drawCircle(size * 0.5f, size * 0.5f, 34f, paint)
        paint.color = AndroidColor.argb(200, 10, 14, 24)
        canvas.drawCircle(size * 0.5f, size * 0.5f, 12f, paint)
        return bitmap
    }
    // endregion

    companion object {
        private const val PROFILE_A2DP_SINK = 11
        private const val PROFILE_AVRCP_CONTROLLER = 12

        private const val ACTION_BATTERY_LEVEL_CHANGED = "android.bluetooth.device.action.BATTERY_LEVEL_CHANGED"
        private const val EXTRA_BATTERY_LEVEL = "android.bluetooth.device.extra.BATTERY_LEVEL"
        private const val ACTION_A2DP_SINK_STATE_CHANGED = "android.bluetooth.a2dp-sink.profile.action.CONNECTION_STATE_CHANGED"
        private const val ACTION_AVRCP_CONTROLLER_STATE_CHANGED = "android.bluetooth.avrcp-controller.profile.action.CONNECTION_STATE_CHANGED"
        private const val ACTION_VOLUME_CHANGED = "android.media.VOLUME_CHANGED_ACTION"
    }
}
