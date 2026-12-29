package com.jmhsg.appmusicestero.data

import android.annotation.SuppressLint
import android.bluetooth.BluetoothAdapter
import android.bluetooth.BluetoothSocket
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.IOException
import java.io.InputStream
import java.util.UUID
import kotlin.coroutines.coroutineContext

/**
 * RFCOMM/SPP connector modeled after OBDhanda's BluetoothSppTransport.
 * Uses 3 fallback strategies: SPP secure -> SPP insecure -> hidden RFCOMM channel 1.
 * Streams any incoming raw bytes (useful for testing BC8/GocSDK or serial BT modules).
 */
class BluetoothSppProbe(
    private val bluetoothAdapter: BluetoothAdapter,
    private val onStatus: (String) -> Unit,
    private val onBytesReceived: (String) -> Unit
) {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)

    @Volatile
    private var socket: BluetoothSocket? = null

    @Volatile
    private var pendingSocket: BluetoothSocket? = null

    @Volatile
    private var inputStream: InputStream? = null

    @Volatile
    private var readerJob: Job? = null

    @Volatile
    private var isClosing = false

    val isConnected: Boolean
        get() = socket?.isConnected == true

    @SuppressLint("MissingPermission")
    suspend fun connect(address: String, preferredUuid: UUID = SPP_UUID): Result<String> =
        withContext(Dispatchers.IO) {
            closeInternal()
            isClosing = false

            val device = try {
                bluetoothAdapter.getRemoteDevice(address)
            } catch (e: IllegalArgumentException) {
                return@withContext Result.failure(IOException("Dirección BT inválida: $address", e))
            }

            // Cancel discovery so it doesn't interfere with RFCOMM connects (same as OBDhanda).
            runCatching { bluetoothAdapter.cancelDiscovery() }

            val factories: List<Pair<String, () -> BluetoothSocket>> = buildList {
                add("SPP secure" to { device.createRfcommSocketToServiceRecord(preferredUuid) })
                add("SPP insecure" to { device.createInsecureRfcommSocketToServiceRecord(preferredUuid) })
                if (preferredUuid != SPP_UUID) {
                    add("SPP std" to { device.createInsecureRfcommSocketToServiceRecord(SPP_UUID) })
                }
                add(
                    "RFCOMM ch1" to {
                        val method = device.javaClass.getMethod("createRfcommSocket", Int::class.javaPrimitiveType)
                        method.invoke(device, 1) as BluetoothSocket
                    }
                )
            }

            var lastError: Throwable? = null
            for ((strategy, factory) in factories) {
                coroutineContext.ensureActive()
                if (isClosing) {
                    return@withContext Result.failure(CancellationException("Conexión cancelada."))
                }

                val rfcomm = try {
                    factory()
                } catch (e: SecurityException) {
                    return@withContext Result.failure(IOException("Permiso Bluetooth denegado.", e))
                } catch (e: Throwable) {
                    lastError = e
                    continue
                }

                pendingSocket = rfcomm
                try {
                    onStatus("Probando $strategy en $address...")
                    rfcomm.connect()
                    if (isClosing) {
                        runCatching { rfcomm.close() }
                        return@withContext Result.failure(CancellationException("Conexión cancelada."))
                    }
                    val input = rfcomm.inputStream
                    socket = rfcomm
                    pendingSocket = null
                    inputStream = input
                    startReader(input, strategy)
                    val okMsg = "Socket RFCOMM conectado vía $strategy ($address)"
                    onStatus(okMsg)
                    return@withContext Result.success(okMsg)
                } catch (e: SecurityException) {
                    pendingSocket = null
                    runCatching { rfcomm.close() }
                    return@withContext Result.failure(IOException("Permiso Bluetooth denegado.", e))
                } catch (e: IOException) {
                    pendingSocket = null
                    runCatching { rfcomm.close() }
                    if (isClosing) {
                        return@withContext Result.failure(CancellationException("Conexión cancelada."))
                    }
                    lastError = e
                    onStatus("Falló $strategy: ${e.message ?: "IOException"}")
                }
            }

            val detail = lastError?.message?.takeIf { it.isNotBlank() } ?: "sin detalle"
            val msg = "No abrió socket SPP/RFCOMM en $address ($detail). " +
                "Los iPhone/audio A2DP no suelen exponer SPP (00001101)."
            onStatus(msg)
            Result.failure(IOException(msg, lastError))
        }

    private fun startReader(input: InputStream, strategy: String) {
        readerJob = scope.launch {
            val buffer = ByteArray(256)
            try {
                while (isActive && !isClosing) {
                    // Blocking read() as in OBDhanda (available() can return 0 on some stacks).
                    val read = input.read(buffer)
                    if (read == -1) {
                        onStatus("El dispositivo cerró el socket RFCOMM ($strategy).")
                        break
                    }
                    if (read > 0) {
                        val copy = buffer.copyOf(read)
                        val printable = copy.toString(Charsets.UTF_8)
                            .replace("\r", "\\r")
                            .replace("\n", "\\n")
                            .replace("\u0000", "")
                            .trim()
                        val hex = copy.take(16).joinToString(" ") { "%02X".format(it) }
                        onBytesReceived(if (printable.isNotBlank()) "RX: $printable [$hex]" else "RX HEX: $hex")
                    }
                }
            } catch (e: IOException) {
                if (!isClosing) {
                    onStatus("Socket cerrado: ${e.message}")
                }
            } finally {
                closeInternal()
            }
        }
    }

    fun disconnect() {
        closeInternal()
    }

    private fun closeInternal() {
        isClosing = true
        readerJob?.cancel()
        readerJob = null
        runCatching { pendingSocket?.close() }
        runCatching { inputStream?.close() }
        runCatching { socket?.close() }
        pendingSocket = null
        inputStream = null
        socket = null
    }

    companion object {
        val SPP_UUID: UUID = UUID.fromString("00001101-0000-1000-8000-00805F9B34FB")

        fun describeUuid(uuid: String): String {
            val short = uuid.lowercase().removePrefix("0000").substringBefore("-")
            return when (short) {
                "1101" -> "SPP (Serial)"
                "110a" -> "A2DP Source (Audio)"
                "110b" -> "A2DP Sink (Audio)"
                "110c" -> "AVRCP Target (Control)"
                "110d" -> "A2DP Adv Audio"
                "110e" -> "AVRCP Controller"
                "1112" -> "Headset AG"
                "111e" -> "Handsfree HFP"
                "111f" -> "Handsfree AG"
                "112f" -> "PBAP (Contactos)"
                "1132" -> "MAP (Mensajes)"
                "0000" -> "iAP / Vendor"
                else -> uuid.take(8)
            }
        }
    }
}
