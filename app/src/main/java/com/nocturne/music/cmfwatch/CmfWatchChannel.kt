package com.nocturne.music.cmfwatch

import android.annotation.SuppressLint
import android.bluetooth.BluetoothAdapter
import android.bluetooth.BluetoothDevice
import android.bluetooth.BluetoothGatt
import android.bluetooth.BluetoothGattCallback
import android.bluetooth.BluetoothGattCharacteristic
import android.bluetooth.BluetoothGattDescriptor
import android.bluetooth.BluetoothManager
import android.bluetooth.BluetoothProfile
import android.content.Context
import android.os.Build
import android.util.Log
import java.io.ByteArrayOutputStream
import java.util.UUID
import java.util.zip.CRC32
import javax.crypto.Cipher
import javax.crypto.spec.IvParameterSpec
import javax.crypto.spec.SecretKeySpec
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withTimeoutOrNull

/**
 * CMF Watch Pro 2 ABI 1.4 shared-link BLE channel.
 * Connects alongside Nothing X on the already-bonded watch without re-pairing,
 * obtains channel key K via `AT GETSECRET`, and seals/unseals AES-128-CBC + CRC32LE frames.
 */
@SuppressLint("MissingPermission")
class CmfWatchChannel(
    private val context: Context,
    private val onAppMessage: (ByteArray) -> Unit,
    private val onStateChanged: (connected: Boolean, deviceName: String?, status: String) -> Unit,
) {
    companion object {
        private const val TAG = "CmfWatchChannel"
        private val UUID_CMD_WRITE = UUID.fromString("0000FFF2-0000-1000-8000-00805F9B34FB")
        private val UUID_CMD_NOTIFY = UUID.fromString("0000FFF1-0000-1000-8000-00805F9B34FB")
        private val UUID_DATA_NOTIFY = UUID.fromString("02F00000-0000-0000-0000-00000000FFE2")
        private val UUID_SHELL_WRITE = UUID.fromString("77D4FF01-2FE2-2334-0D35-9CCD078F529C")
        private val UUID_SHELL_NOTIFY = UUID.fromString("77D4FF02-2FE2-2334-0D35-9CCD078F529C")
        private val UUID_CCCD = UUID.fromString("00002902-0000-1000-8000-00805F9B34FB")

        private val FRAME_IV = byteArrayOf(
            0x50, 0x51, 0x52, 0x53, 0x54, 0x55, 0x56, 0x57,
            0x60, 0x61, 0x62, 0x63, 0x64, 0x65, 0x66, 0x5A,
        )

        private const val OP_INFO = 0x90A0
        private const val OP_BEGIN = 0x90A1
        private const val OP_DATA = 0x90A2
        private const val OP_END = 0x90A3
        private const val OP_MSG = 0x90A5
        private const val OP_EVENT = 0xB0A6
        private const val OP_PING = 0x90A7
        private const val SLOT_STUB = 0xFE
        private const val SLOT_ACTIVE = 0xFF
        private const val STATUS_OK = 0
        private const val STATUS_NO_APP = 7
    }

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private val writeMutex = Mutex()
    private val rxBuf = ByteArrayOutputStream()
    private val shellBuf = StringBuilder()

    @Volatile private var gatt: BluetoothGatt? = null
    @Volatile private var cmdWrite: BluetoothGattCharacteristic? = null
    @Volatile private var shellWrite: BluetoothGattCharacteristic? = null
    @Volatile private var channelKey: ByteArray? = null
    @Volatile private var mtu: Int = 23
    @Volatile private var connectedName: String? = null
    @Volatile private var writeDone: CompletableDeferred<Boolean>? = null
    @Volatile private var descDone: CompletableDeferred<Boolean>? = null
    @Volatile private var secretDeferred: CompletableDeferred<ByteArray?>? = null
    @Volatile private var replyDeferred: Pair<Int, CompletableDeferred<ByteArray?>>? = null

    fun findBondedWatch(): BluetoothDevice? {
        val mgr = context.getSystemService(BluetoothManager::class.java) ?: return null
        val adapter: BluetoothAdapter = mgr.adapter ?: return null
        return runCatching {
            val bonded = adapter.bondedDevices.filter { dev ->
                val n = dev.name.orEmpty().lowercase()
                val isAudio = "buds" in n || "ear" in n || "neckband" in n || "headphone" in n
                !isAudio && ("watch pro" in n || "jx402" in n || ("cmf" in n && "watch" in n))
            }
            bonded.firstOrNull { "watch pro 2" in it.name.orEmpty().lowercase() }
                ?: bonded.firstOrNull { "watch pro" in it.name.orEmpty().lowercase() }
                ?: bonded.firstOrNull()
        }.getOrNull()
    }

    fun connect(): Boolean {
        val dev = findBondedWatch()
        if (dev == null) {
            onStateChanged(false, null, "No bonded CMF Watch Pro 2 found (pair in Nothing X first)")
            return false
        }
        close()
        connectedName = dev.name ?: dev.address
        onStateChanged(false, connectedName, "Connecting to $connectedName...")
        gatt = dev.connectGatt(context, true, callback, BluetoothDevice.TRANSPORT_LE)
        return gatt != null
    }

    fun close() {
        channelKey?.fill(0)
        channelKey = null
        cmdWrite = null
        shellWrite = null
        runCatching { gatt?.disconnect() }
        runCatching { gatt?.close() }
        gatt = null
        synchronized(rxBuf) { rxBuf.reset() }
        synchronized(shellBuf) { shellBuf.clear() }
        onStateChanged(false, connectedName, "Disconnected")
    }

    suspend fun sendAppMessage(payload: ByteArray): Boolean {
        val k = channelKey ?: return false
        val framed = ByteArray(1 + payload.size)
        framed[0] = SLOT_ACTIVE.toByte()
        payload.copyInto(framed, 1)
        val wire = sealFrame(k, OP_MSG, framed)
        return writeCharacteristic(cmdWrite, wire)
    }

    /** Uploads a `.wp2app` package over the shared ABI 1.4 BLE channel (matches wp2apps/install.py). */
    suspend fun installPackage(
        pkg: ByteArray,
        appName: String = "nocturne",
        onProgress: (Float) -> Unit,
    ): Result<Unit> {
        val k = channelKey ?: return Result.failure(IllegalStateException("Watch channel not ready"))

        // Query stub version to know how many app slots exist (8 before stub 8, 16 from stub 8).
        val stubReply = requestFrame(k, OP_INFO, byteArrayOf(SLOT_STUB.toByte()))
        val maxSlots = if (stubReply != null && stubReply.size >= 5 && (stubReply[0].toInt() and 0xFF) == STATUS_OK) {
            val ver = (stubReply[1].toInt() and 0xFF) or
                ((stubReply[2].toInt() and 0xFF) shl 8) or
                ((stubReply[3].toInt() and 0xFF) shl 16) or
                ((stubReply[4].toInt() and 0xFF) shl 24)
            if (ver >= 8) 16 else 8
        } else {
            8
        }

        // Find an existing slot with the same app name (in-place update) or the first free slot.
        // Empty slots return STATUS_OK with an empty body (1 byte total), or STATUS_NO_APP.
        var targetSlot: Int? = null
        var firstFree: Int? = null
        for (slot in 0 until maxSlots) {
            val infoReply = requestFrame(k, OP_INFO, byteArrayOf(slot.toByte())) ?: continue
            val st = infoReply.firstOrNull()?.toInt()?.and(0xFF) ?: continue
            if (st == STATUS_NO_APP || (st == STATUS_OK && infoReply.size == 1)) {
                if (firstFree == null) firstFree = slot
            } else if (st == STATUS_OK && infoReply.size >= 33) {
                // Header name sits at bytes 8..32 inside the 1-byte-status-prefixed reply (bytes 9..33).
                val name = String(infoReply, 9, 24, Charsets.UTF_8).substringBefore('\u0000')
                if (name == appName) {
                    targetSlot = slot
                    break
                }
            }
        }
        val slot = targetSlot ?: firstFree
            ?: return Result.failure(IllegalStateException("No free app slot on watch ($maxSlots/$maxSlots used)"))
        Log.d(TAG, "Installing $appName (${pkg.size}B) into slot $slot (maxSlots=$maxSlots)")

        // BEGIN (0x90A1): <BII (slot: u8, len: u32le, crc32: u32le)
        val crc = CRC32().apply { update(pkg) }.value
        val beginPayload = ByteArray(9)
        beginPayload[0] = slot.toByte()
        putU32Le(beginPayload, 1, pkg.size.toLong())
        putU32Le(beginPayload, 5, crc)
        val beginReply = requestFrame(k, OP_BEGIN, beginPayload)
            ?: return Result.failure(IllegalStateException("Install BEGIN timed out (slot $slot)"))
        val beginStatus = beginReply.firstOrNull()?.toInt()?.and(0xFF) ?: -1
        if (beginStatus != STATUS_OK) {
            return Result.failure(IllegalStateException("Watch refused BEGIN (status $beginStatus, slot $slot)"))
        }

        // DATA (0x90A2): <I + chunk (up to 128 bytes)
        val chunkMax = 128
        var offset = 0
        while (offset < pkg.size) {
            val n = (pkg.size - offset).coerceAtMost(chunkMax)
            val dataPayload = ByteArray(4 + n)
            putU32Le(dataPayload, 0, offset.toLong())
            pkg.copyInto(dataPayload, 4, offset, offset + n)
            val dataReply = requestFrame(k, OP_DATA, dataPayload)
                ?: return Result.failure(IllegalStateException("Install DATA timed out at $offset/${pkg.size}"))
            val dataStatus = dataReply.firstOrNull()?.toInt()?.and(0xFF) ?: -1
            if (dataStatus != STATUS_OK) {
                return Result.failure(IllegalStateException("Install DATA failed (status $dataStatus at $offset)"))
            }
            offset += n
            onProgress(offset.toFloat() / pkg.size.toFloat())
        }

        // END (0x90A3): single 0x00 byte
        val endReply = requestFrame(k, OP_END, byteArrayOf(0))
            ?: return Result.failure(IllegalStateException("Install END timed out"))
        val endStatus = endReply.firstOrNull()?.toInt()?.and(0xFF) ?: -1
        if (endStatus != STATUS_OK) {
            return Result.failure(IllegalStateException("Install END failed (status $endStatus)"))
        }
        onProgress(1f)
        return Result.success(Unit)
    }

    private fun putU32Le(dst: ByteArray, off: Int, value: Long) {
        dst[off] = (value and 0xFF).toByte()
        dst[off + 1] = ((value ushr 8) and 0xFF).toByte()
        dst[off + 2] = ((value ushr 16) and 0xFF).toByte()
        dst[off + 3] = ((value ushr 24) and 0xFF).toByte()
    }

    private suspend fun requestFrame(k: ByteArray, op: Int, plain: ByteArray): ByteArray? {
        val replyOp = op or 0xA000
        val deferred = CompletableDeferred<ByteArray?>()
        replyDeferred = replyOp to deferred
        val ok = writeCharacteristic(cmdWrite, sealFrame(k, op, plain))
        if (!ok) {
            replyDeferred = null
            return null
        }
        return withTimeoutOrNull(4_000L) { deferred.await() }.also {
            if (replyDeferred?.second === deferred) replyDeferred = null
        }
    }

    private suspend fun writeCharacteristic(
        ch: BluetoothGattCharacteristic?,
        data: ByteArray,
        noResponse: Boolean = (ch?.uuid == UUID_CMD_WRITE),
    ): Boolean {
        val g = gatt ?: return false
        val target = ch ?: return false
        val writeType = if (noResponse && (target.properties and BluetoothGattCharacteristic.PROPERTY_WRITE_NO_RESPONSE) != 0) {
            BluetoothGattCharacteristic.WRITE_TYPE_NO_RESPONSE
        } else {
            BluetoothGattCharacteristic.WRITE_TYPE_DEFAULT
        }
        val maxChunk = (mtu - 3).coerceAtLeast(20)
        return writeMutex.withLock {
            var offset = 0
            while (offset < data.size) {
                val end = (offset + maxChunk).coerceAtMost(data.size)
                val chunk = if (offset == 0 && end == data.size) data else data.copyOfRange(offset, end)
                val done = CompletableDeferred<Boolean>()
                writeDone = done
                val ok = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                    g.writeCharacteristic(target, chunk, writeType) ==
                        android.bluetooth.BluetoothStatusCodes.SUCCESS
                } else {
                    @Suppress("DEPRECATION")
                    target.value = chunk
                    @Suppress("DEPRECATION")
                    target.writeType = writeType
                    @Suppress("DEPRECATION")
                    g.writeCharacteristic(target)
                }
                if (!ok) {
                    writeDone = null
                    Log.w(TAG, "writeCharacteristic failed immediately on ${target.uuid} (len=${chunk.size}, type=$writeType)")
                    return@withLock false
                }
                val ack = withTimeoutOrNull(3_000L) { done.await() } ?: false
                if (!ack) {
                    Log.w(TAG, "writeCharacteristic callback failed/timed out on ${target.uuid}")
                    return@withLock false
                }
                offset = end
            }
            true
        }
    }

    private suspend fun enableNotify(g: BluetoothGatt, ch: BluetoothGattCharacteristic) {
        g.setCharacteristicNotification(ch, true)
        val cccd = ch.getDescriptor(UUID_CCCD) ?: return
        val done = CompletableDeferred<Boolean>()
        descDone = done
        val started = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            g.writeDescriptor(cccd, BluetoothGattDescriptor.ENABLE_NOTIFICATION_VALUE) ==
                android.bluetooth.BluetoothStatusCodes.SUCCESS
        } else {
            @Suppress("DEPRECATION")
            cccd.value = BluetoothGattDescriptor.ENABLE_NOTIFICATION_VALUE
            @Suppress("DEPRECATION")
            g.writeDescriptor(cccd)
        }
        if (started) {
            withTimeoutOrNull(1_500L) { done.await() }
        }
        descDone = null
    }

    private fun onShellBytes(bytes: ByteArray) {
        val text = String(bytes, Charsets.UTF_8)
        val secretHex = synchronized(shellBuf) {
            shellBuf.append(text)
            val m = Regex("GETSECRET:([0-9A-Fa-f]{32})").find(shellBuf.toString())
            if (m != null) {
                shellBuf.clear()
                m.groupValues[1]
            } else {
                null
            }
        } ?: return
        val key = ByteArray(16) { i -> secretHex.substring(i * 2, i * 2 + 2).toInt(16).toByte() }
        secretDeferred?.complete(key)
    }

    private fun onCmdBytes(bytes: ByteArray) {
        val k = channelKey ?: return
        val frames = ArrayList<Pair<Int, ByteArray>>()
        synchronized(rxBuf) {
            rxBuf.write(bytes)
            var buf = rxBuf.toByteArray()
            var pos = 0
            while (pos < buf.size) {
                if ((buf[pos].toInt() and 0xFF) != 0xF5) {
                    pos++
                    continue
                }
                if (pos + 11 > buf.size) break
                val bodyLen = ((buf[pos + 1].toInt() and 0xFF) shl 8) or (buf[pos + 2].toInt() and 0xFF)
                val totalLen = 11 + bodyLen
                if (pos + totalLen > buf.size) break
                val c2 = ((buf[pos + 9].toInt() and 0xFF) shl 8) or (buf[pos + 10].toInt() and 0xFF)
                val body = buf.copyOfRange(pos + 11, pos + totalLen)
                unsealBody(k, body)?.let { plain -> frames += c2 to plain }
                pos += totalLen
            }
            rxBuf.reset()
            if (pos < buf.size) {
                rxBuf.write(buf, pos, buf.size - pos)
            }
        }
        for ((op, plain) in frames) {
            val pending = replyDeferred
            if (pending != null && pending.first == op) {
                pending.second.complete(plain)
            } else if (op == OP_EVENT && plain.size > 2) {
                // ABI 1.1 EVENT plaintext is `seq:u8 | slot:u8 | data`.
                onAppMessage(plain.copyOfRange(2, plain.size))
            }
        }
    }

    private val callback = object : BluetoothGattCallback() {
        override fun onConnectionStateChange(g: BluetoothGatt, status: Int, newState: Int) {
            if (newState == BluetoothProfile.STATE_CONNECTED) {
                onStateChanged(false, connectedName, "Discovering services...")
                g.requestMtu(247)
            } else if (newState == BluetoothProfile.STATE_DISCONNECTED) {
                channelKey?.fill(0)
                channelKey = null
                onStateChanged(false, connectedName, "Watch disconnected")
            }
        }

        override fun onMtuChanged(g: BluetoothGatt, newMtu: Int, status: Int) {
            mtu = newMtu
            g.discoverServices()
        }

        override fun onServicesDiscovered(g: BluetoothGatt, status: Int) {
            if (status != BluetoothGatt.GATT_SUCCESS) {
                onStateChanged(false, connectedName, "Service discovery failed ($status)")
                return
            }
            var cmdN: BluetoothGattCharacteristic? = null
            var dataN: BluetoothGattCharacteristic? = null
            var shN: BluetoothGattCharacteristic? = null
            for (svc in g.services) {
                for (ch in svc.characteristics) {
                    when (ch.uuid) {
                        UUID_CMD_WRITE -> cmdWrite = ch
                        UUID_CMD_NOTIFY -> cmdN = ch
                        UUID_DATA_NOTIFY -> dataN = ch
                        UUID_SHELL_WRITE -> shellWrite = ch
                        UUID_SHELL_NOTIFY -> shN = ch
                    }
                }
            }
            if (cmdWrite == null || cmdN == null || shellWrite == null || shN == null) {
                onStateChanged(false, connectedName, "Missing CMF Watch GATT characteristics")
                return
            }
            scope.launch {
                enableNotify(g, cmdN)
                enableNotify(g, shN)
                if (dataN != null) {
                    enableNotify(g, dataN)
                }
                delay(300)
                val sec = CompletableDeferred<ByteArray?>()
                secretDeferred = sec
                writeCharacteristic(shellWrite, "AT GETSECRET\r\n".toByteArray(Charsets.US_ASCII), noResponse = false)
                val key = withTimeoutOrNull(4_000L) { sec.await() }
                secretDeferred = null
                if (key == null) {
                    onStateChanged(false, connectedName, "No channel key (needs FMC patched firmware)")
                    return@launch
                }
                channelKey = key
                val pingReply = requestFrame(key, OP_PING, byteArrayOf(0))
                if (pingReply == null) {
                    onStateChanged(false, connectedName, "No reply to K-frame (install FMC patched firmware + App Loader)")
                    return@launch
                }
                Log.d(TAG, "Connected to $connectedName (mtu=$mtu)")
                onStateChanged(true, connectedName, "Connected")
            }
        }

        override fun onDescriptorWrite(g: BluetoothGatt, descriptor: BluetoothGattDescriptor, status: Int) {
            descDone?.complete(status == BluetoothGatt.GATT_SUCCESS)
            descDone = null
        }

        override fun onCharacteristicWrite(g: BluetoothGatt, ch: BluetoothGattCharacteristic, status: Int) {
            writeDone?.complete(status == BluetoothGatt.GATT_SUCCESS)
            writeDone = null
        }

        @Deprecated("API < 33")
        override fun onCharacteristicChanged(g: BluetoothGatt, ch: BluetoothGattCharacteristic) {
            @Suppress("DEPRECATION")
            handleNotify(ch.uuid, ch.value ?: return)
        }

        override fun onCharacteristicChanged(
            g: BluetoothGatt,
            ch: BluetoothGattCharacteristic,
            value: ByteArray,
        ) {
            handleNotify(ch.uuid, value)
        }

        private fun handleNotify(uuid: UUID, value: ByteArray) {
            when (uuid) {
                UUID_SHELL_NOTIFY -> onShellBytes(value)
                UUID_CMD_NOTIFY -> onCmdBytes(value)
            }
        }
    }

    internal fun sealFrame(key: ByteArray, op: Int, plain: ByteArray): ByteArray {
        val crc = CRC32().apply { update(plain) }.value
        val withCrc = ByteArray(plain.size + 4)
        plain.copyInto(withCrc)
        withCrc[plain.size] = (crc and 0xFF).toByte()
        withCrc[plain.size + 1] = ((crc ushr 8) and 0xFF).toByte()
        withCrc[plain.size + 2] = ((crc ushr 16) and 0xFF).toByte()
        withCrc[plain.size + 3] = ((crc ushr 24) and 0xFF).toByte()

        val cipher = Cipher.getInstance("AES/CBC/PKCS5Padding")
        cipher.init(Cipher.ENCRYPT_MODE, SecretKeySpec(key, "AES"), IvParameterSpec(FRAME_IV))
        val body = cipher.doFinal(withCrc)

        val frame = ByteArray(11 + body.size)
        frame[0] = 0xF5.toByte()
        frame[1] = ((body.size ushr 8) and 0xFF).toByte()
        frame[2] = (body.size and 0xFF).toByte()
        frame[3] = 0xFF.toByte()
        frame[4] = 0xFF.toByte()
        frame[5] = 0x00
        frame[6] = 0x01
        frame[7] = 0x00
        frame[8] = 0x01
        frame[9] = ((op ushr 8) and 0xFF).toByte()
        frame[10] = (op and 0xFF).toByte()
        body.copyInto(frame, 11)
        return frame
    }

    internal fun unsealBody(key: ByteArray, body: ByteArray): ByteArray? {
        if (body.isEmpty() || body.size % 16 != 0) return null
        return runCatching {
            val cipher = Cipher.getInstance("AES/CBC/PKCS5Padding")
            cipher.init(Cipher.DECRYPT_MODE, SecretKeySpec(key, "AES"), IvParameterSpec(FRAME_IV))
            val dec = cipher.doFinal(body)
            if (dec.size < 4) return null
            val plain = dec.copyOfRange(0, dec.size - 4)
            val expected = (dec[dec.size - 4].toLong() and 0xFF) or
                ((dec[dec.size - 3].toLong() and 0xFF) shl 8) or
                ((dec[dec.size - 2].toLong() and 0xFF) shl 16) or
                ((dec[dec.size - 1].toLong() and 0xFF) shl 24)
            val actual = CRC32().apply { update(plain) }.value
            if (actual == expected) plain else null
        }.getOrNull()
    }
}
