package sa.drivescan.app

import android.annotation.SuppressLint
import android.bluetooth.BluetoothAdapter
import android.bluetooth.BluetoothDevice
import android.bluetooth.BluetoothGatt
import android.bluetooth.BluetoothGattCallback
import android.bluetooth.BluetoothGattCharacteristic
import android.bluetooth.BluetoothGattDescriptor
import android.bluetooth.BluetoothProfile
import android.bluetooth.BluetoothSocket
import android.content.Context
import android.os.Build
import java.io.InputStream
import java.io.OutputStream
import java.net.InetSocketAddress
import java.net.Socket
import java.util.UUID
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicBoolean

data class LiveTelemetry(
    val rpm: Int? = null,
    val speedKmh: Int? = null,
    val coolantC: Int? = null,
    val batteryVoltage: Double? = null,
    val engineLoadPct: Int? = null,
    val shortFuelTrimPct: Double? = null,
    val throttlePct: Int? = null,
    val intakeAirC: Int? = null
)

data class ReadinessMonitor(
    val nameAr: String,
    val nameEn: String,
    val ready: Boolean
)

data class ReadinessStatus(
    val milOn: Boolean = false,
    val dtcCount: Int = 0,
    val distanceSinceClearedKm: Int? = null,
    val monitors: List<ReadinessMonitor> = emptyList()
)

data class AdapterProbeInfo(
    val deviceName: String = "",
    val elmVersion: String = "",
    val protocol: String = "",
    val vin: String = "",
    val supportedPids: Set<Int> = emptySet()
)

class Elm327Manager {

    companion object {
        private val SPP_UUID: UUID = UUID.fromString("00001101-0000-1000-8000-00805F9B34FB")
        private val CCCD_UUID: UUID = UUID.fromString("00002902-0000-1000-8000-00805F9B34FB")
        private val KNOWN_BLE_SERVICES = setOf(
            "0000fff0-0000-1000-8000-00805f9b34fb", // Vgate iCar Pro, Veepeak, Carista, generic ELM BLE
            "0000ffe0-0000-1000-8000-00805f9b34fb", // HM-10 / KONNWEI / generic BLE serial
            "000018f0-0000-1000-8000-00805f9b34fb", // Vgate vLinker / OBDLink CX
            "e7810a71-73ae-499d-8c15-faa9aef0c3f2"  // TOPDON / ELM BLE serial
        )
    }

    private var socket: BluetoothSocket? = null
    private var wifiSocket: Socket? = null
    private var bleGatt: BluetoothGatt? = null
    private var bleWriteChar: BluetoothGattCharacteristic? = null
    private val bleRxLock = Object()
    private val bleRxBuffer = StringBuilder()

    private var input: InputStream? = null
    private var output: OutputStream? = null

    private val connected = AtomicBoolean(false)
    private val polling = AtomicBoolean(false)
    private val ioLock = Any()

    var adapterInfo: AdapterProbeInfo = AdapterProbeInfo()
        private set

    fun isConnected(): Boolean = connected.get()

    @SuppressLint("MissingPermission")
    fun connect(device: BluetoothDevice): Result<AdapterProbeInfo> {
        disconnect()
        return try {
            BluetoothAdapter.getDefaultAdapter()?.cancelDiscovery()
            var sock: BluetoothSocket? = null
            try {
                sock = device.createRfcommSocketToServiceRecord(SPP_UUID)
                sock.connect()
            } catch (_: Exception) {
                try {
                    sock?.close()
                } catch (_: Exception) {
                }
                // Fallback reflection socket for tricky Android head-unit BT stacks
                val m = device.javaClass.getMethod("createRfcommSocket", Int::class.javaPrimitiveType)
                sock = m.invoke(device, 1) as BluetoothSocket
                sock.connect()
            }

            socket = sock
            input = sock!!.inputStream
            output = sock.outputStream
            connected.set(true)

            return initElmSession(device.name ?: device.address)
        } catch (e: Exception) {
            disconnect()
            Result.failure(e)
        }
    }

    fun connectWifi(host: String, port: Int): Result<AdapterProbeInfo> {
        disconnect()
        return try {
            val s = Socket()
            s.connect(InetSocketAddress(host, port), 4500)
            s.soTimeout = 3000
            wifiSocket = s
            input = s.getInputStream()
            output = s.getOutputStream()
            connected.set(true)
            initElmSession("Wi-Fi $host:$port")
        } catch (e: Exception) {
            disconnect()
            Result.failure(e)
        }
    }

    private fun initElmSession(displayName: String): Result<AdapterProbeInfo> {
        return try {
            // Robust ELM327 v1.5 & v2.1 init sequence
            val versionRaw = sendRaw("ATZ", 2500)
            sendRaw("ATE0", 1200)
            sendRaw("ATL0", 1000)
            sendRaw("ATS0", 1000)
            sendRaw("ATH0", 1000)
            sendRaw("ATSP0", 1500)

            val ati = sendRaw("ATI", 1200).ifBlank { versionRaw }
            val elmVer = cleanSingleLine(ati).ifBlank { "ELM327" }

            // Trigger protocol negotiation via 0100
            val p00 = sendRaw("0100", 3500)
            val proto = cleanSingleLine(sendRaw("ATDP", 1200)).trimEnd(',', '.', ' ').ifBlank { "AUTO" }

            val supported = mutableSetOf<Int>()
            parseSupportedPids(p00, 0x00, supported)
            if (supported.contains(0x20)) {
                parseSupportedPids(sendRaw("0120", 2000), 0x20, supported)
            }
            if (supported.contains(0x40)) {
                parseSupportedPids(sendRaw("0140", 2000), 0x40, supported)
            }

            val vin = parseVin(sendRaw("0902", 2500))

            adapterInfo = AdapterProbeInfo(
                deviceName = displayName,
                elmVersion = elmVer,
                protocol = proto,
                vin = vin,
                supportedPids = supported
            )
            Result.success(adapterInfo)
        } catch (e: Exception) {
            disconnect()
            Result.failure(e)
        }
    }

    @SuppressLint("MissingPermission")
    fun connectBle(context: Context, device: BluetoothDevice): Result<AdapterProbeInfo> {
        disconnect()
        val readyLatch = CountDownLatch(1)
        var gattReady = false
        var failReason = "BLE GATT connection failed"

        val callback = object : BluetoothGattCallback() {
            override fun onConnectionStateChange(gatt: BluetoothGatt, status: Int, newState: Int) {
                if (newState == BluetoothProfile.STATE_CONNECTED) {
                    gatt.discoverServices()
                } else if (newState == BluetoothProfile.STATE_DISCONNECTED) {
                    connected.set(false)
                    readyLatch.countDown()
                }
            }

            override fun onServicesDiscovered(gatt: BluetoothGatt, status: Int) {
                if (status != BluetoothGatt.GATT_SUCCESS) {
                    failReason = "BLE service discovery failed ($status)"
                    readyLatch.countDown()
                    return
                }
                var writeCh: BluetoothGattCharacteristic? = null
                var notifyCh: BluetoothGattCharacteristic? = null

                val services = gatt.services.sortedByDescending {
                    if (KNOWN_BLE_SERVICES.contains(it.uuid.toString().lowercase())) 1 else 0
                }
                for (svc in services) {
                    var w: BluetoothGattCharacteristic? = null
                    var n: BluetoothGattCharacteristic? = null
                    for (ch in svc.characteristics) {
                        val props = ch.properties
                        val canWrite = (props and BluetoothGattCharacteristic.PROPERTY_WRITE) != 0 ||
                            (props and BluetoothGattCharacteristic.PROPERTY_WRITE_NO_RESPONSE) != 0
                        val canNotify = (props and BluetoothGattCharacteristic.PROPERTY_NOTIFY) != 0 ||
                            (props and BluetoothGattCharacteristic.PROPERTY_INDICATE) != 0
                        if (canWrite && w == null) w = ch
                        if (canNotify && n == null) n = ch
                    }
                    if (w != null && n != null) {
                        writeCh = w
                        notifyCh = n
                        break
                    }
                }

                if (writeCh == null || notifyCh == null) {
                    failReason = "No compatible ELM327 BLE GATT channel found"
                    readyLatch.countDown()
                    return
                }

                bleWriteChar = writeCh
                gatt.setCharacteristicNotification(notifyCh, true)
                val cccd = notifyCh.getDescriptor(CCCD_UUID)
                if (cccd != null) {
                    @Suppress("DEPRECATION")
                    cccd.value = BluetoothGattDescriptor.ENABLE_NOTIFICATION_VALUE
                    @Suppress("DEPRECATION")
                    gatt.writeDescriptor(cccd)
                }
                gattReady = true
                readyLatch.countDown()
            }

            @Deprecated("Deprecated in Java")
            override fun onCharacteristicChanged(gatt: BluetoothGatt, characteristic: BluetoothGattCharacteristic) {
                @Suppress("DEPRECATION")
                val bytes = characteristic.value ?: return
                appendBleRx(bytes)
            }

            override fun onCharacteristicChanged(
                gatt: BluetoothGatt,
                characteristic: BluetoothGattCharacteristic,
                value: ByteArray
            ) {
                appendBleRx(value)
            }
        }

        return try {
            val gatt = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.M) {
                device.connectGatt(context, false, callback, BluetoothDevice.TRANSPORT_LE)
            } else {
                device.connectGatt(context, false, callback)
            }
            bleGatt = gatt
            readyLatch.await(8, TimeUnit.SECONDS)
            if (!gattReady || bleWriteChar == null) {
                disconnect()
                return Result.failure(IllegalStateException(failReason))
            }
            Thread.sleep(350) // allow CCCD notification write to settle
            connected.set(true)
            initElmSession("${device.name ?: "BLE OBD"} (BLE)")
        } catch (e: Exception) {
            disconnect()
            Result.failure(e)
        }
    }

    private fun appendBleRx(bytes: ByteArray) {
        val text = String(bytes, Charsets.US_ASCII)
        synchronized(bleRxLock) {
            bleRxBuffer.append(text)
            bleRxLock.notifyAll()
        }
    }

    @SuppressLint("MissingPermission")
    fun disconnect() {
        polling.set(false)
        connected.set(false)
        synchronized(ioLock) {
            try { input?.close() } catch (_: Exception) {}
            try { output?.close() } catch (_: Exception) {}
            try { socket?.close() } catch (_: Exception) {}
            try { wifiSocket?.close() } catch (_: Exception) {}
            try { bleGatt?.disconnect(); bleGatt?.close() } catch (_: Exception) {}
            input = null
            output = null
            socket = null
            wifiSocket = null
            bleGatt = null
            bleWriteChar = null
        }
    }

    fun startPolling(onUpdate: (LiveTelemetry) -> Unit, onDisconnected: () -> Unit) {
        if (!connected.get() || polling.get()) return
        polling.set(true)
        Thread {
            while (polling.get() && connected.get()) {
                try {
                    val t = readTelemetryOnce()
                    onUpdate(t)
                    Thread.sleep(250)
                } catch (_: Exception) {
                    if (connected.get()) {
                        disconnect()
                        onDisconnected()
                    }
                    break
                }
            }
        }.start()
    }

    fun stopPolling() {
        polling.set(false)
    }

    fun readTelemetryOnce(): LiveTelemetry {
        val sup = adapterInfo.supportedPids
        val hasMask = sup.isNotEmpty()

        val rpm = if (!hasMask || sup.contains(0x0C)) {
            extractPidBytes(sendRaw("010C", 1200), "410C", 2)?.let { (it[0] * 256 + it[1]) / 4 }
        } else null

        val speed = if (!hasMask || sup.contains(0x0D)) {
            extractPidBytes(sendRaw("010D", 1200), "410D", 1)?.get(0)
        } else null

        val coolant = if (!hasMask || sup.contains(0x05)) {
            extractPidBytes(sendRaw("0105", 1200), "4105", 1)?.let { it[0] - 40 }
        } else null

        val voltRaw = sendRaw("ATRV", 1200)
        val voltage = Regex("(\\d+\\.\\d+)").find(voltRaw)?.groupValues?.get(1)?.toDoubleOrNull()

        val load = if (!hasMask || sup.contains(0x04)) {
            extractPidBytes(sendRaw("0104", 1200), "4104", 1)?.let { (it[0] * 100) / 255 }
        } else null

        val stft = if (!hasMask || sup.contains(0x06)) {
            extractPidBytes(sendRaw("0106", 1200), "4106", 1)?.let {
                ((it[0] - 128) * 100.0) / 128.0
            }
        } else null

        val throttle = if (!hasMask || sup.contains(0x11)) {
            extractPidBytes(sendRaw("0111", 1200), "4111", 1)?.let { (it[0] * 100) / 255 }
        } else null

        val iat = if (!hasMask || sup.contains(0x0F)) {
            extractPidBytes(sendRaw("010F", 1200), "410F", 1)?.let { it[0] - 40 }
        } else null

        return LiveTelemetry(
            rpm = rpm,
            speedKmh = speed,
            coolantC = coolant,
            batteryVoltage = voltage,
            engineLoadPct = load,
            shortFuelTrimPct = stft,
            throttlePct = throttle,
            intakeAirC = iat
        )
    }

    fun readAllDtcs(): List<DtcInfo> {
        val result = mutableListOf<DtcInfo>()
        val seen = mutableSetOf<String>()

        fun scanMode(cmd: String, respPrefix: String, category: String) {
            val raw = sendRaw(cmd, 3000)
            val codes = parseDtcHex(raw, respPrefix)
            for (c in codes) {
                if (seen.add("$category:$c")) {
                    result.add(DtcDictionary.lookup(c, category))
                }
            }
        }

        scanMode("03", "43", "stored")
        scanMode("07", "47", "pending")
        scanMode("0A", "4A", "permanent")
        return result
    }

    fun clearDtcs(): Boolean {
        val raw = sendRaw("04", 3000).uppercase()
        return raw.contains("44") || raw.contains("OK")
    }

    fun readReadiness(): ReadinessStatus {
        val raw = sendRaw("0101", 2000)
        val b = extractPidBytes(raw, "4101", 4) ?: return ReadinessStatus()
        val a = b[0]
        val milOn = (a and 0x80) != 0
        val dtcCount = a and 0x7F
        val byteB = b[1]
        val byteC = b[2]
        val byteD = b[3]

        val monitors = mutableListOf<ReadinessMonitor>()
        fun addIfSupported(availBit: Int, incompleteBit: Int, ar: String, en: String) {
            if (availBit != 0) {
                monitors.add(ReadinessMonitor(ar, en, ready = (incompleteBit == 0)))
            }
        }
        addIfSupported(byteB and 0x01, byteB and 0x10, "الاحتراق (Misfire)", "Misfire Monitor")
        addIfSupported(byteB and 0x02, byteB and 0x20, "نظام الوقود", "Fuel System")
        addIfSupported(byteB and 0x04, byteB and 0x40, "المكونات الشاملة", "Comprehensive Components")
        addIfSupported(byteC and 0x01, byteD and 0x01, "دبة التلوث (الكتلايزر)", "Catalyst")
        addIfSupported(byteC and 0x04, byteD and 0x04, "نظام تبخير الوقود EVAP", "EVAP System")
        addIfSupported(byteC and 0x20, byteD and 0x20, "حساس الاكسجين O2", "Oxygen Sensor")
        addIfSupported(byteC and 0x40, byteD and 0x40, "سخان حساس الاكسجين", "O2 Sensor Heater")
        addIfSupported(byteC and 0x80, byteD and 0x80, "نظام اعادة تدوير العادم EGR", "EGR / VVT System")

        // PID 0131: Distance traveled since codes cleared (km) — crucial for pre-purchase check!
        val distCleared = extractPidBytes(sendRaw("0131", 1500), "4131", 2)?.let {
            it[0] * 256 + it[1]
        }

        return ReadinessStatus(
            milOn = milOn,
            dtcCount = dtcCount,
            distanceSinceClearedKm = distCleared,
            monitors = monitors
        )
    }

    @SuppressLint("MissingPermission")
    private fun sendRaw(command: String, timeoutMs: Long): String {
        synchronized(ioLock) {
            val gatt = bleGatt
            val wChar = bleWriteChar
            if (gatt != null && wChar != null) {
                synchronized(bleRxLock) { bleRxBuffer.setLength(0) }
                val data = "$command\r".toByteArray(Charsets.US_ASCII)
                @Suppress("DEPRECATION")
                wChar.value = data
                wChar.writeType = if ((wChar.properties and BluetoothGattCharacteristic.PROPERTY_WRITE_NO_RESPONSE) != 0) {
                    BluetoothGattCharacteristic.WRITE_TYPE_NO_RESPONSE
                } else {
                    BluetoothGattCharacteristic.WRITE_TYPE_DEFAULT
                }
                @Suppress("DEPRECATION")
                gatt.writeCharacteristic(wChar)

                val deadline = System.currentTimeMillis() + timeoutMs
                synchronized(bleRxLock) {
                    while (System.currentTimeMillis() < deadline) {
                        if (bleRxBuffer.contains(">")) break
                        val rem = deadline - System.currentTimeMillis()
                        if (rem <= 0) break
                        try { bleRxLock.wait(rem.coerceAtMost(80L)) } catch (_: InterruptedException) { break }
                    }
                    return bleRxBuffer.toString()
                        .replace(">", "")
                        .replace("\r", "\n")
                        .trim()
                }
            }

            val out = output ?: throw IllegalStateException("Not connected")
            val inp = input ?: throw IllegalStateException("Not connected")

            // Drain any stale bytes
            while (inp.available() > 0) {
                inp.read()
            }

            out.write("$command\r".toByteArray(Charsets.US_ASCII))
            out.flush()

            val sb = StringBuilder()
            val deadline = System.currentTimeMillis() + timeoutMs
            val buf = ByteArray(256)
            while (System.currentTimeMillis() < deadline) {
                if (inp.available() > 0) {
                    val count = inp.read(buf)
                    if (count <= 0) break
                    val chunk = String(buf, 0, count, Charsets.US_ASCII)
                    sb.append(chunk)
                    if (chunk.contains('>')) break
                } else {
                    Thread.sleep(20)
                }
            }
            return sb.toString()
                .replace(">", "")
                .replace("\r", "\n")
                .trim()
        }
    }

    private fun cleanSingleLine(raw: String): String {
        return raw.lines()
            .map { it.trim() }
            .firstOrNull { it.isNotBlank() && !it.startsWith("AT") && it != "OK" && !it.contains("SEARCHING") }
            .orEmpty()
    }

    private fun stripToHex(raw: String): String {
        val cleaned = raw.uppercase()
            .lines()
            .filterNot { it.contains("SEARCHING") || it.contains("NO DATA") || it.contains("ERROR") || it.contains("UNABLE") }
            .joinToString("")
        return cleaned.replace(Regex("[^0-9A-F]"), "")
    }

    private fun extractPidBytes(raw: String, prefix: String, expectedBytes: Int): IntArray? {
        val hex = stripToHex(raw)
        val idx = hex.indexOf(prefix.uppercase())
        if (idx < 0) return null
        val start = idx + prefix.length
        if (start + expectedBytes * 2 > hex.length) return null
        val out = IntArray(expectedBytes)
        for (i in 0 until expectedBytes) {
            out[i] = hex.substring(start + i * 2, start + i * 2 + 2).toIntOrNull(16) ?: return null
        }
        return out
    }

    private fun parseSupportedPids(raw: String, basePid: Int, target: MutableSet<Int>) {
        val prefix = String.format("41%02X", basePid)
        val bytes = extractPidBytes(raw, prefix, 4) ?: return
        val mask = (bytes[0].toLong() shl 24) or
            (bytes[1].toLong() shl 16) or
            (bytes[2].toLong() shl 8) or
            bytes[3].toLong()
        for (bit in 0 until 32) {
            if ((mask and (1L shl (31 - bit))) != 0L) {
                target.add(basePid + bit + 1)
            }
        }
    }

    private fun parseDtcHex(raw: String, responsePrefix: String): List<String> {
        val hex = stripToHex(raw)
        val idx = hex.indexOf(responsePrefix.uppercase())
        if (idx < 0) return emptyList()
        var payload = hex.substring(idx + responsePrefix.length)
        if (payload.length < 2) return emptyList()

        // Helper: check if a hex tail consists purely of CAN padding bytes (00, 55, AA, FF)
        fun isOnlyPadding(s: String): Boolean {
            if (s.isEmpty()) return true
            var j = 0
            while (j + 2 <= s.length) {
                val b = s.substring(j, j + 2)
                if (b != "00" && b != "55" && b != "AA" && b != "FF") return false
                j += 2
            }
            return true
        }

        // ISO 15765-4 CAN responses place the DTC count in the first byte after 43/47/4A,
        // often followed by 0x55 or 0xAA padding bytes (especially on ELM327 v2.1 adapters).
        val firstByteCount = payload.substring(0, 2).toIntOrNull(16) ?: -1
        var maxCodes = Int.MAX_VALUE
        if (firstByteCount == 0 && isOnlyPadding(payload.substring(2))) {
            return emptyList()
        }
        if (firstByteCount in 1..20) {
            val expectedHexLen = 2 + firstByteCount * 4
            if (payload.length >= expectedHexLen && isOnlyPadding(payload.substring(expectedHexLen))) {
                payload = payload.substring(2, expectedHexLen)
                maxCodes = firstByteCount
            } else if ((payload.length / 2) % 2 == 1) {
                payload = payload.substring(2)
            }
        } else if ((payload.length / 2) % 2 == 1) {
            payload = payload.substring(2)
        }

        val codes = mutableListOf<String>()
        var i = 0
        while (i + 4 <= payload.length && codes.size < maxCodes) {
            val pair = payload.substring(i, i + 4)
            i += 4
            if (pair == "0000" || pair == "5555" || pair == "AAAA" || pair == "FFFF") continue
            if (pair == "0055" || pair == "00AA" || pair == "5500" || pair == "AA00") continue
            val firstNibble = pair.substring(0, 1).toIntOrNull(16) ?: continue
            val letter = when ((firstNibble shr 2) and 0x03) {
                0 -> 'P'
                1 -> 'C'
                2 -> 'B'
                else -> 'U'
            }
            val secondDigit = firstNibble and 0x03
            codes.add("$letter$secondDigit${pair.substring(1)}")
        }
        return codes
    }

    private fun parseVin(raw: String): String {
        val hex = stripToHex(raw)
        val idx = hex.indexOf("4902")
        if (idx < 0) return ""
        val after = hex.substring(idx + 4)
        val sb = StringBuilder()
        var i = 0
        while (i + 2 <= after.length) {
            val c = after.substring(i, i + 2).toIntOrNull(16) ?: 0
            i += 2
            if (c in 0x30..0x39 || c in 0x41..0x5A) {
                sb.append(c.toChar())
            }
        }
        val candidate = sb.toString()
        return if (candidate.length >= 17) candidate.takeLast(17) else ""
    }
}
