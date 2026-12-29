package com.jmhsg.appmusicestero.data

import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.content.ServiceConnection
import android.os.IBinder
import android.os.Parcel

/**
 * Direct Binder client for NWD/K2401P stock Bluetooth service (`com.bt.ACTION_START_SERVICE`),
 * implementing the exact `com.bt.BTFeature` transaction IDs extracted from `com.nwd.bt.music.apk`.
 */
class NwdBtBridge(
    private val context: Context,
    private val onLog: (String) -> Unit,
    private val onConnectionChanged: (Boolean) -> Unit
) {
    @Volatile
    private var binder: IBinder? = null

    @Volatile
    private var bound = false

    val isConnected: Boolean
        get() = binder != null && binder?.isBinderAlive == true

    private val connection = object : ServiceConnection {
        override fun onServiceConnected(name: ComponentName?, service: IBinder?) {
            val desc = runCatching { service?.interfaceDescriptor }.getOrNull().orEmpty()
            if (service != null && (desc == DESCRIPTOR || desc.isBlank())) {
                binder = service
                onLog("NWD BTFeature conectado ($name · $desc)")
                onConnectionChanged(true)
                // Ask stereo BT service to immediately broadcast current track ID3 metadata
                queryA2dpId3Info()
            } else {
                onLog("NWD BTFeature descriptor inesperado: $desc")
            }
        }

        override fun onServiceDisconnected(name: ComponentName?) {
            binder = null
            onLog("NWD BTFeature desconectado")
            onConnectionChanged(false)
        }
    }

    fun bind(): Boolean {
        if (bound && isConnected) return true
        return try {
            val implicit = Intent(ACTION_START_SERVICE)
            val pm = context.packageManager
            val resolved = pm.queryIntentServices(implicit, 0)
            val explicitIntent = if (resolved.isNotEmpty()) {
                val info = resolved[0].serviceInfo
                Intent(ACTION_START_SERVICE).setComponent(ComponentName(info.packageName, info.name))
            } else {
                Intent(ACTION_START_SERVICE).setPackage("com.nwd.bt.music")
            }
            val ok = context.bindService(explicitIntent, connection, Context.BIND_AUTO_CREATE)
            bound = ok
            onLog("NWD bindService($ACTION_START_SERVICE) = $ok (found=${resolved.size})")
            ok
        } catch (e: Throwable) {
            onLog("NWD bindService err: ${e.javaClass.simpleName}: ${e.message}")
            false
        }
    }

    fun unbind() {
        if (!bound) return
        try {
            context.unbindService(connection)
        } catch (_: Throwable) {
        }
        bound = false
        binder = null
    }

    fun playControl(command: Int): Boolean {
        val b = binder ?: return false
        val data = Parcel.obtain()
        val reply = Parcel.obtain()
        return try {
            data.writeInterfaceToken(DESCRIPTOR)
            data.writeInt(command)
            b.transact(TX_PLAY_CONTROL, data, reply, 0)
            reply.readException()
            reply.readInt() != 0
        } catch (e: Throwable) {
            onLog("NWD playControl($command) err: ${e.message}")
            false
        } finally {
            reply.recycle()
            data.recycle()
        }
    }

    fun queryA2dpId3Info() {
        transactVoidNoArgs(TX_QUERY_A2DP_ID3_INFO, "queryA2dpId3Info")
    }

    fun connectA2dp(address: String): Boolean {
        val b = binder ?: return false
        val data = Parcel.obtain()
        val reply = Parcel.obtain()
        return try {
            data.writeInterfaceToken(DESCRIPTOR)
            data.writeString(address)
            b.transact(TX_CONNECT_A2DP, data, reply, 0)
            reply.readException()
            true
        } catch (e: Throwable) {
            onLog("NWD connectA2dp($address) err: ${e.message}")
            false
        } finally {
            reply.recycle()
            data.recycle()
        }
    }

    fun disconnectA2dp(): Boolean = transactVoidNoArgs(TX_DISCONNECT_A2DP, "disconnectA2dp")

    fun setBtMusicMute(mute: Boolean): Boolean {
        val b = binder ?: return false
        val data = Parcel.obtain()
        val reply = Parcel.obtain()
        return try {
            data.writeInterfaceToken(DESCRIPTOR)
            data.writeInt(if (mute) 1 else 0)
            b.transact(TX_SET_BT_MUSIC_MUTE, data, reply, 0)
            reply.readException()
            true
        } catch (_: Throwable) {
            false
        } finally {
            reply.recycle()
            data.recycle()
        }
    }

    fun isBtMusicPlaying(): Boolean = transactBoolNoArgs(TX_IS_BT_MUSIC_PLAYING)
    fun isConnectA2dp(): Boolean = transactBoolNoArgs(TX_IS_CONNECT_A2DP)
    fun isConnectAvrcp(): Boolean = transactBoolNoArgs(TX_IS_CONNECT_AVRCP)
    fun isConnectHfp(): Boolean = transactBoolNoArgs(TX_IS_CONNECT_HFP)
    fun isConnectDevice(): Boolean = transactBoolNoArgs(TX_IS_CONNECT_DEVICE)
    fun isBtMusicMute(): Boolean = transactBoolNoArgs(TX_IS_BT_MUSIC_MUTE)

    fun getRemoteDeviceName(): String? {
        val b = binder ?: return null
        val data = Parcel.obtain()
        val reply = Parcel.obtain()
        return try {
            data.writeInterfaceToken(DESCRIPTOR)
            b.transact(TX_GET_REMOTE_DEVICE_NAME, data, reply, 0)
            reply.readException()
            reply.readString()?.takeIf { it.isNotBlank() }
        } catch (_: Throwable) {
            null
        } finally {
            reply.recycle()
            data.recycle()
        }
    }

    /**
     * Reads `com.bt.BTDevice` parcel from `TRANSACTION_getConnectDevice` (38).
     * Returns Pair(name, address) or null if nothing is connected.
     */
    fun getConnectDevice(): Pair<String, String>? {
        val b = binder ?: return null
        val data = Parcel.obtain()
        val reply = Parcel.obtain()
        return try {
            data.writeInterfaceToken(DESCRIPTOR)
            b.transact(TX_GET_CONNECT_DEVICE, data, reply, 0)
            reply.readException()
            if (reply.readInt() == 0) return null
            val s1 = reply.readString().orEmpty().trim()
            val s2 = reply.readString().orEmpty().trim()
            if (s1.isBlank() && s2.isBlank()) return null
            val macRegex = Regex("^([0-9A-Fa-f]{2}:){5}[0-9A-Fa-f]{2}$")
            val (name, addr) = when {
                macRegex.matches(s1) -> s2 to s1
                macRegex.matches(s2) -> s1 to s2
                else -> s1 to s2
            }
            if (name.isBlank() && addr.isBlank()) null else (name.ifBlank { addr } to addr)
        } catch (_: Throwable) {
            null
        } finally {
            reply.recycle()
            data.recycle()
        }
    }

    fun getSpeakerVolume(): Int? = transactIntNoArgs(TX_GET_SPEAKER_VOLUME)
    fun getMaxSpeakerVolume(): Int? = transactIntNoArgs(TX_GET_MAX_SPEAKER_VOLUME)

    fun setSpeakerVolume(volume: Int): Boolean {
        val b = binder ?: return false
        val data = Parcel.obtain()
        val reply = Parcel.obtain()
        return try {
            data.writeInterfaceToken(DESCRIPTOR)
            data.writeInt(volume)
            b.transact(TX_SET_SPEAKER_VOLUME, data, reply, 0)
            reply.readException()
            true
        } catch (e: Throwable) {
            onLog("NWD setSpeakerVolume($volume) err: ${e.message}")
            false
        } finally {
            reply.recycle()
            data.recycle()
        }
    }

    fun setMute(mute: Boolean): Boolean {
        val b = binder ?: return false
        val data = Parcel.obtain()
        val reply = Parcel.obtain()
        return try {
            data.writeInterfaceToken(DESCRIPTOR)
            data.writeInt(if (mute) 1 else 0)
            b.transact(TX_SET_MUTE, data, reply, 0)
            reply.readException()
            true
        } catch (_: Throwable) {
            false
        } finally {
            reply.recycle()
            data.recycle()
        }
    }

    private fun transactIntNoArgs(code: Int): Int? {
        val b = binder ?: return null
        val data = Parcel.obtain()
        val reply = Parcel.obtain()
        return try {
            data.writeInterfaceToken(DESCRIPTOR)
            b.transact(code, data, reply, 0)
            reply.readException()
            reply.readInt()
        } catch (_: Throwable) {
            null
        } finally {
            reply.recycle()
            data.recycle()
        }
    }

    private fun transactBoolNoArgs(code: Int): Boolean {
        val b = binder ?: return false
        val data = Parcel.obtain()
        val reply = Parcel.obtain()
        return try {
            data.writeInterfaceToken(DESCRIPTOR)
            b.transact(code, data, reply, 0)
            reply.readException()
            reply.readInt() != 0
        } catch (_: Throwable) {
            false
        } finally {
            reply.recycle()
            data.recycle()
        }
    }

    private fun transactVoidNoArgs(code: Int, name: String): Boolean {
        val b = binder ?: return false
        val data = Parcel.obtain()
        val reply = Parcel.obtain()
        return try {
            data.writeInterfaceToken(DESCRIPTOR)
            b.transact(code, data, reply, 0)
            reply.readException()
            true
        } catch (e: Throwable) {
            onLog("NWD $name err: ${e.message}")
            false
        } finally {
            reply.recycle()
            data.recycle()
        }
    }

    companion object {
        const val ACTION_START_SERVICE = "com.bt.ACTION_START_SERVICE"
        const val DESCRIPTOR = "com.bt.BTFeature"

        // Exact BTConstant.MusicCommand values from com.nwd.bt.music.apk
        const val CMD_PLAY = 0
        const val CMD_PAUSE = 1
        const val CMD_NEXT = 2
        const val CMD_PREVIOUS = 3
        const val CMD_FORCE_PLAY = 4

        // Exact BTFeature.Stub transaction IDs from com.nwd.bt.music.apk
        private const val TX_IS_CONNECT_DEVICE = 6
        private const val TX_GET_REMOTE_DEVICE_NAME = 16
        private const val TX_PLAY_CONTROL = 23
        private const val TX_IS_BT_MUSIC_PLAYING = 24
        private const val TX_IS_CONNECT_HFP = 35
        private const val TX_IS_CONNECT_A2DP = 36
        private const val TX_IS_CONNECT_AVRCP = 37
        private const val TX_GET_CONNECT_DEVICE = 38
        private const val TX_SET_BT_MUSIC_MUTE = 39
        private const val TX_CONNECT_A2DP = 53
        private const val TX_DISCONNECT_A2DP = 54
        private const val TX_SET_SPEAKER_VOLUME = 55
        private const val TX_GET_MAX_SPEAKER_VOLUME = 56
        private const val TX_GET_SPEAKER_VOLUME = 57
        private const val TX_SET_MUTE = 58
        private const val TX_IS_BT_MUSIC_MUTE = 59
        private const val TX_QUERY_A2DP_ID3_INFO = 60

        // Exact BTDefine broadcast actions & extras from com.nwd.bt.music.apk
        const val ACTION_AVRCP_MUSIC_ID3 = "com.bt.ACTION_AVRCP_MUSIC_ID3"
        const val ACTION_BT_MUSIC_PLAY = "com.bt.ACTION_BT_MUSIC_PLAY"
        const val ACTION_BT_MUSIC_PAUSE = "com.bt.ACTION_BT_MUSIC_PAUSE"
        const val ACTION_BT_MUSIC_CONNECTING = "com.bt.ACTION_BT_MUSIC_CONNECTING"
        const val ACTION_A2DP_ESTABLISHED = "com.bt.ACTION_A2DP_ESTABLISHED"
        const val ACTION_A2DP_RELEASE = "com.bt.ACTION_A2DP_RELEASE"
        const val ACTION_AVRCP_ESTABLISHED = "com.bt.ACTION_AVRCP_ESTABLISHED"
        const val ACTION_AVRCP_RELEASE = "com.bt.ACTION_AVRCP_RELEASE"
        const val ACTION_BT_CONNECTION_CHANGE = "com.bt.ACTION_BT_CONNECTION_CHANGE"
        const val ACTION_A2DP_INFO_SINK = "com.nwd.ACTION_A2DP_INFO_SINK"
        const val ACTION_A2DP_STATE_SINK = "com.nwd.ACTION_A2DP_STATE_SINK"
        const val ACTION_HFP_INFO_SINK = "com.nwd.ACTION_HFP_INFO_SINK"

        const val EXTRA_AVRCP_ID3_TITLE = "extra_avrcp_id3_title"
        const val EXTRA_AVRCP_ID3_ARTIST = "extra_avrcp_id3_artist"
        const val EXTRA_AVRCP_ALBUM_ART_URI = "extra_avrcp_album_artist_uri"

        const val EXTRA_BT_DEVICE_NAME = "extra_bt_device_name"
        const val EXTRA_BT_DEVICE_ADDRESS = "extra_bt_device_address"
        const val EXTRA_BT_CONNECTION_EVENT = "extra_bt_connection_event"
        const val KEY_A2DP_INFO_NAME = "key_a2dp_info_name"
        const val KEY_A2DP_INFO_ADDR = "key_a2dp_info_addr"
        const val KEY_A2DP_STATE_SINK = "key_a2dp_state_sink"
    }
}
