package app.dixit

import android.Manifest
import android.annotation.SuppressLint
import android.bluetooth.BluetoothDevice
import android.bluetooth.BluetoothGatt
import android.bluetooth.BluetoothGattCallback
import android.bluetooth.BluetoothGattCharacteristic
import android.bluetooth.BluetoothGattDescriptor
import android.bluetooth.BluetoothManager
import android.bluetooth.BluetoothProfile
import android.bluetooth.BluetoothStatusCodes
import android.bluetooth.le.ScanCallback
import android.bluetooth.le.ScanFilter
import android.bluetooth.le.ScanResult
import android.bluetooth.le.ScanSettings
import android.content.Context
import android.content.pm.PackageManager
import android.os.Build
import android.os.ParcelUuid
import app.dixit.core.card.CardLink
import app.dixit.core.card.CardProtocol
import app.dixit.core.card.CardSettings
import app.dixit.core.card.CardStatus
import app.dixit.core.card.LinkLostException
import app.dixit.core.card.LinkState
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.cancelAndJoin
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
import java.util.UUID
import kotlin.coroutines.resume

enum class PairingResult { PAIRED, BLUETOOTH_OFF, NOT_FOUND, REFUSED }

/** Liaison Bluetooth avec la carte associée. Se reconnecte seule entre [start] et [stop]. */
@SuppressLint("MissingPermission")  // vérifiées par hasPermission
class BleCardLink(
    private val context: Context,
    private val store: SettingsStore,
    private val scope: CoroutineScope,
) : CardLink {
    private val adapter = context.getSystemService(BluetoothManager::class.java).adapter

    private val _state = MutableStateFlow(restingState())
    override val state: StateFlow<LinkState> = _state.asStateFlow()
    private val _status = MutableStateFlow<CardStatus?>(null)
    override val status: StateFlow<CardStatus?> = _status.asStateFlow()
    private val _controls = MutableStateFlow<Boolean?>(null)
    override val controls: StateFlow<Boolean?> = _controls.asStateFlow()
    @Volatile private var fast = false
    @Volatile override var maxTextBytes = DEFAULT_MTU - OVERHEAD
        private set

    private var job: Job? = null
    private val pairing = Mutex()
    @Volatile private var connection: Connection? = null

    fun hasPermission() = listOf(Manifest.permission.BLUETOOTH_CONNECT, Manifest.permission.BLUETOOTH_SCAN)
        .all { context.checkSelfPermission(it) == PackageManager.PERMISSION_GRANTED }

    private fun restingState() = when {
        store.settings.value.cardAddress == null || !hasPermission() -> LinkState.NOT_PAIRED
        !bluetoothOn() -> LinkState.BLUETOOTH_OFF
        else -> LinkState.SEARCHING
    }

    fun start() {
        if (job?.isActive == true || pairing.isLocked) return
        _state.value = restingState()
        if (_state.value == LinkState.NOT_PAIRED) return
        val previous = job
        job = scope.launch {
            previous?.join()  // sa fermeture remettrait l'état à zéro
            keepConnected(checkNotNull(store.settings.value.cardAddress))
        }
    }

    fun stop() {
        job?.cancel()
    }

    fun forget() {
        stop()
        store.setCardAddress(null)
        _state.value = LinkState.NOT_PAIRED
    }

    fun bluetoothOn() = hasPermission() && adapter?.isEnabled == true

    private suspend fun keepConnected(address: String) {
        var refusals = 0
        try {
            while (true) {
                if (!bluetoothOn()) {
                    _state.value = LinkState.BLUETOOTH_OFF
                    delay(RETRY_MS)
                    continue
                }
                if (_state.value == LinkState.BLUETOOTH_OFF) _state.value = LinkState.SEARCHING
                val device = adapter.getRemoteDevice(address)
                if (device.bondState == BluetoothDevice.BOND_NONE) {
                    _state.value = LinkState.PAIRING_REFUSED
                    delay(RETRY_MS)
                    continue
                }
                val link = Connection(device)
                try {
                    if (link.connected()) {
                        link.prepare()
                        refusals = 0
                        connection = link
                        _controls.value = link.hasPointer()
                        link.setPriority(fast)
                        _state.value = LinkState.CONNECTED
                        link.lost.await()
                    }
                } catch (_: LinkLostException) {
                    // Jointe, mais fermée avant d'être utilisable : la carte ne connaît plus ce téléphone.
                    if (++refusals >= MAX_REFUSALS) _state.value = LinkState.PAIRING_REFUSED
                } finally {
                    connection = null
                    _status.value = null
                    _controls.value = null
                    link.close()
                    if (_state.value == LinkState.CONNECTED) _state.value = LinkState.SEARCHING
                }
                delay(RETRY_MS)
            }
        } finally {
            _status.value = null
            if (_state.value == LinkState.CONNECTED) _state.value = LinkState.SEARCHING
        }
    }

    /** Cherche une carte pendant 60 secondes et l'associe. */
    suspend fun pair(): PairingResult {
        if (!bluetoothOn()) return PairingResult.BLUETOOTH_OFF
        if (!pairing.tryLock()) return PairingResult.NOT_FOUND
        try {
            job?.cancelAndJoin()
            job = null
            val device = withTimeoutOrNull(SCAN_MS) { find() } ?: return PairingResult.NOT_FOUND
            if (device.bondState != BluetoothDevice.BOND_BONDED) {
                val link = Connection(device)
                try {
                    if (!link.connected()) return PairingResult.REFUSED
                    device.createBond()
                    val bonded = withTimeoutOrNull(BOND_MS) {
                        while (device.bondState != BluetoothDevice.BOND_BONDED) {
                            if (link.lost.isCompleted && device.bondState == BluetoothDevice.BOND_NONE) return@withTimeoutOrNull false
                            delay(100)
                        }
                        true
                    }
                    if (bonded != true) return PairingResult.REFUSED
                } finally {
                    link.close()
                }
            }
            store.setCardAddress(device.address)
            return PairingResult.PAIRED
        } finally {
            pairing.unlock()
            start()
        }
    }

    private suspend fun find(): BluetoothDevice? = suspendCancellableCoroutine { waiting ->
        val scanner = adapter.bluetoothLeScanner
        if (scanner == null) { waiting.resume(null); return@suspendCancellableCoroutine }
        val callback = object : ScanCallback() {
            override fun onScanResult(callbackType: Int, result: ScanResult) = finish(result.device)
            override fun onScanFailed(errorCode: Int) = finish(null)
            private fun finish(device: BluetoothDevice?) {
                stopScan(this)
                if (waiting.isActive) waiting.resume(device)
            }
        }
        val filter = ScanFilter.Builder().setServiceUuid(ParcelUuid.fromString(CardProtocol.SERVICE)).build()
        val settings = ScanSettings.Builder().setScanMode(ScanSettings.SCAN_MODE_LOW_LATENCY).build()
        waiting.invokeOnCancellation { stopScan(callback) }
        scanner.startScan(listOf(filter), settings, callback)
    }

    private fun stopScan(callback: ScanCallback) {
        try { adapter.bluetoothLeScanner?.stopScan(callback) } catch (_: IllegalStateException) { }  // Bluetooth coupé
    }

    private fun ready() = connection ?: throw LinkLostException()

    override suspend fun writeText(message: ByteArray) = ready().write(CardProtocol.NUMBERED_TEXT, message)

    override suspend fun writePointer(message: ByteArray, reply: Boolean) = ready().write(CardProtocol.POINTER, message, reply)

    override fun fast(on: Boolean) {
        fast = on
        connection?.setPriority(on)
    }

    override suspend fun readStatus(): CardStatus =
        CardProtocol.decodeStatus(ready().read(CardProtocol.STATUS)) ?: throw LinkLostException("État illisible")

    override suspend fun readSettings(): CardSettings =
        CardProtocol.decodeSettings(ready().read(CardProtocol.SETTINGS)) ?: throw LinkLostException("Réglages illisibles")

    override suspend fun writeSettings(settings: CardSettings): CardSettings {
        ready().write(CardProtocol.SETTINGS, CardProtocol.encodeSettings(settings))
        return readSettings()
    }

    override suspend fun typeTestPhrase() = ready().write(CardProtocol.COMMAND, byteArrayOf(CardProtocol.COMMAND_TEST))

    override suspend fun stopTyping() = ready().write(CardProtocol.COMMAND, byteArrayOf(CardProtocol.COMMAND_CLEAR))

    /** Une connexion GATT, avec une seule opération à la fois. */
    private inner class Connection(device: BluetoothDevice) : BluetoothGattCallback() {
        val lost = CompletableDeferred<Unit>()
        private val joined = CompletableDeferred<Unit>()
        private val turn = Mutex()
        @Volatile private var pending: CompletableDeferred<ByteArray>? = null
        private val gatt: BluetoothGatt? = device.connectGatt(context, false, this, BluetoothDevice.TRANSPORT_LE)

        suspend fun connected(): Boolean {
            if (gatt == null) return false
            withTimeoutOrNull(CONNECT_MS) { joined.await() }
            return joined.isCompleted && !lost.isCompleted
        }

        suspend fun prepare() {
            var mtu = DEFAULT_MTU
            operation { requestMtu(WANTED_MTU) }.let { if (it.size == 2) mtu = (it[0].toInt() and 0xFF shl 8) or (it[1].toInt() and 0xFF) }
            maxTextBytes = minOf(CardProtocol.MAX_TEXT_BYTES, mtu - OVERHEAD)
            operation { discoverServices() }
            // Android garde la liste d'avant une mise à jour de la carte : la relire une fois.
            if (!hasPointer() && forgetServices()) operation { discoverServices() }
            val status = characteristic(CardProtocol.STATUS)
            operation {
                setCharacteristicNotification(status, true)
                val descriptor = status.getDescriptor(NOTIFICATIONS) ?: return@operation false
                writeDescriptorCompat(descriptor, BluetoothGattDescriptor.ENABLE_NOTIFICATION_VALUE)
            }
            _status.value = CardProtocol.decodeStatus(read(CardProtocol.STATUS))
        }

        fun hasPointer() =
            gatt?.getService(UUID.fromString(CardProtocol.SERVICE))?.getCharacteristic(UUID.fromString(CardProtocol.POINTER)) != null

        /** Méthode absente de la documentation d'Android ; sans elle, la carte est utilisée comme avant sa mise à jour. */
        private fun forgetServices() = runCatching { BluetoothGatt::class.java.getMethod("refresh").invoke(gatt) == true }.getOrDefault(false)

        fun setPriority(fast: Boolean) {
            gatt?.requestConnectionPriority(if (fast) BluetoothGatt.CONNECTION_PRIORITY_HIGH else BluetoothGatt.CONNECTION_PRIORITY_BALANCED)
        }

        suspend fun read(uuid: String): ByteArray {
            val target = characteristic(uuid)
            return operation { readCharacteristic(target) }
        }

        suspend fun write(uuid: String, value: ByteArray, reply: Boolean = true) {
            val target = characteristic(uuid)
            operation { writeCharacteristicCompat(target, value, reply) }
        }

        private fun characteristic(uuid: String): BluetoothGattCharacteristic =
            gatt?.getService(UUID.fromString(CardProtocol.SERVICE))?.getCharacteristic(UUID.fromString(uuid))
                ?: throw LinkLostException("Caractéristique absente")

        // Une opération commencée va à son terme : Android n'en accepte pas d'autre avant sa réponse.
        private suspend fun operation(begin: BluetoothGatt.() -> Boolean): ByteArray = withContext(NonCancellable) {
            turn.withLock {
                if (gatt == null || lost.isCompleted) throw LinkLostException()
                val answer = CompletableDeferred<ByteArray>()
                pending = answer
                // La liaison a pu tomber juste avant que l'attente soit enregistrée.
                if (lost.isCompleted || !gatt.begin()) { pending = null; throw LinkLostException() }
                val value = withTimeoutOrNull(OPERATION_MS) { answer.await() }
                pending = null
                if (value == null) {
                    // Une réponse tardive serait prise pour celle de l'opération suivante.
                    drop()
                    throw LinkLostException("Pas de réponse")
                }
                value
            }
        }

        private fun answer(status: Int, value: ByteArray = ByteArray(0)) {
            val waiting = pending ?: return
            if (status == BluetoothGatt.GATT_SUCCESS) waiting.complete(value)
            else waiting.completeExceptionally(LinkLostException("Bluetooth : erreur $status"))
        }

        private fun drop() {
            lost.complete(Unit)
            pending?.completeExceptionally(LinkLostException())
        }

        fun close() {
            drop()
            gatt?.disconnect()
            gatt?.close()
        }

        override fun onConnectionStateChange(gatt: BluetoothGatt, status: Int, newState: Int) {
            if (newState == BluetoothProfile.STATE_CONNECTED) {
                joined.complete(Unit)
            } else if (newState == BluetoothProfile.STATE_DISCONNECTED) {
                drop()
                joined.complete(Unit)
            }
        }

        override fun onMtuChanged(gatt: BluetoothGatt, mtu: Int, status: Int) =
            answer(BluetoothGatt.GATT_SUCCESS, if (status == BluetoothGatt.GATT_SUCCESS) byteArrayOf((mtu shr 8).toByte(), mtu.toByte()) else ByteArray(0))

        override fun onServicesDiscovered(gatt: BluetoothGatt, status: Int) = answer(status)
        override fun onDescriptorWrite(gatt: BluetoothGatt, descriptor: BluetoothGattDescriptor, status: Int) = answer(status)
        override fun onCharacteristicWrite(gatt: BluetoothGatt, characteristic: BluetoothGattCharacteristic, status: Int) = answer(status)

        override fun onCharacteristicRead(gatt: BluetoothGatt, characteristic: BluetoothGattCharacteristic, value: ByteArray, status: Int) =
            answer(status, value)

        override fun onCharacteristicChanged(gatt: BluetoothGatt, characteristic: BluetoothGattCharacteristic, value: ByteArray) {
            if (connection === this) CardProtocol.decodeStatus(value)?.let { _status.value = it }
        }

        // Android 12 : mêmes rappels sans la valeur.
        @Deprecated("Avant Android 13")
        @Suppress("DEPRECATION")
        override fun onCharacteristicRead(gatt: BluetoothGatt, characteristic: BluetoothGattCharacteristic, status: Int) =
            answer(status, characteristic.value ?: ByteArray(0))

        @Deprecated("Avant Android 13")
        @Suppress("DEPRECATION")
        override fun onCharacteristicChanged(gatt: BluetoothGatt, characteristic: BluetoothGattCharacteristic) =
            onCharacteristicChanged(gatt, characteristic, characteristic.value ?: ByteArray(0))
    }

    private companion object {
        const val WANTED_MTU = 247
        const val DEFAULT_MTU = 23
        const val OVERHEAD = 3 + CardProtocol.HEADER_BYTES
        const val CONNECT_MS = 35_000L
        const val OPERATION_MS = 5_000L
        const val RETRY_MS = 1_000L
        const val SCAN_MS = 60_000L
        const val BOND_MS = 45_000L
        const val MAX_REFUSALS = 3
        val NOTIFICATIONS: UUID = UUID.fromString("00002902-0000-1000-8000-00805f9b34fb")
    }
}

@SuppressLint("MissingPermission")
@Suppress("DEPRECATION")
private fun BluetoothGatt.writeCharacteristicCompat(target: BluetoothGattCharacteristic, value: ByteArray, reply: Boolean): Boolean {
    val type = if (reply) BluetoothGattCharacteristic.WRITE_TYPE_DEFAULT else BluetoothGattCharacteristic.WRITE_TYPE_NO_RESPONSE
    if (Build.VERSION.SDK_INT >= 33) return writeCharacteristic(target, value, type) == BluetoothStatusCodes.SUCCESS
    target.writeType = type
    target.value = value
    return writeCharacteristic(target)
}

@SuppressLint("MissingPermission")
@Suppress("DEPRECATION")
private fun BluetoothGatt.writeDescriptorCompat(target: BluetoothGattDescriptor, value: ByteArray): Boolean {
    if (Build.VERSION.SDK_INT >= 33) return writeDescriptor(target, value) == BluetoothStatusCodes.SUCCESS
    target.value = value
    return writeDescriptor(target)
}
