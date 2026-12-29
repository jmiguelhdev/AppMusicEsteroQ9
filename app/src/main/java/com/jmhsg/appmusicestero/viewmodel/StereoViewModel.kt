package com.jmhsg.appmusicestero.viewmodel

import android.app.Application
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.jmhsg.appmusicestero.data.BluetoothMediaRepository
import com.jmhsg.appmusicestero.model.AudioVisualizerData
import com.jmhsg.appmusicestero.model.BrowseMediaItem
import com.jmhsg.appmusicestero.model.StereoUiState
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch

class StereoViewModel(application: Application) : AndroidViewModel(application) {

    private val repository = BluetoothMediaRepository(application)
    val uiState: StateFlow<StereoUiState> = repository.state
    val visualizerState: StateFlow<AudioVisualizerData> = repository.visualizerState

    init {
        repository.start()
        viewModelScope.launch {
            while (isActive) {
                repository.tickPosition()
                delay(500L)
            }
        }
    }

    override fun onCleared() {
        repository.stop()
        super.onCleared()
    }

    fun refreshAll() = repository.refreshAll()
    fun togglePlayPause() = repository.togglePlayPause()
    fun skipNext() = repository.skipNext()
    fun skipPrevious() = repository.skipPrevious()
    fun stopPlayback() = repository.stopPlayback()
    fun seekTo(positionMs: Long) = repository.seekTo(positionMs)
    fun seekRelative(deltaMs: Long) = repository.seekRelative(deltaMs)
    fun toggleShuffle() = repository.toggleShuffle()
    fun cycleRepeatMode() = repository.cycleRepeatMode()
    fun setVolume(volume: Int) = repository.setVolume(volume)
    fun toggleMute() = repository.toggleMute()
    fun playFromQueue(queueId: Long) = repository.playFromQueue(queueId)
    fun openBrowseItem(item: BrowseMediaItem) = repository.openBrowseItem(item)
    fun navigateBrowseBack() = repository.navigateBrowseBack()
    fun setDemoMode(enabled: Boolean) = repository.setDemoMode(enabled)
    fun setKeepScreenOn(enabled: Boolean) = repository.setKeepScreenOn(enabled)
    fun setLockLandscape(enabled: Boolean) = repository.setLockLandscape(enabled)
    fun toggleRemainingTime() = repository.toggleRemainingTime()
    fun setAutoPreferBluetoothSession(enabled: Boolean) = repository.setAutoPreferBluetoothSession(enabled)
    fun startScan() = repository.startScan()
    fun stopScan() = repository.stopScan()
    fun pairDevice(address: String) = repository.pairDevice(address)
    fun connectDevice(address: String) = repository.connectDevice(address)
    fun disconnectDevice(address: String) = repository.disconnectDevice(address)
    fun probeSpp(address: String) = repository.probeSpp(address)
    fun inspectNwdPackage() = repository.inspectNwdPackage()
    fun exportNwdApks() = repository.exportNwdApks()
    fun clearBluetoothFeedback() = repository.clearBluetoothFeedback()
    fun setForeground(inForeground: Boolean) = repository.setForeground(inForeground)
}
