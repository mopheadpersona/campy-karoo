package local.karoo.campy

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
import android.os.Handler
import android.os.ParcelUuid
import android.os.PowerManager
import timber.log.Timber
import java.util.UUID

/**
 * One Bluetooth LE device, kept connected while wanted: finds it by scanning ([matches]),
 * connects, finds its services, hands over to [onReady], and tries again after a drop. Writes and
 * subscriptions go one at a time, as Android wants. Everything runs on [handler]'s thread.
 */
@SuppressLint("MissingPermission")
abstract class GattLink(protected val context: Context, protected val handler: Handler, val tag: String) {
    enum class State { OFF, SEARCHING, CONNECTING, READY }

    @Volatile var state = State.OFF
        private set
    @Volatile var deviceName: String? = null
        private set
    /** What the link last did, for the status screen. */
    @Volatile var note = "off"
        protected set

    private var wanted = false
    private var gatt: BluetoothGatt? = null
    private var scanning = false
    private var rounds = 0
    private val queue = ArrayDeque<Op>()
    private var busy = false

    private sealed class Op {
        class Write(val ch: BluetoothGattCharacteristic, val data: ByteArray, val withResponse: Boolean) : Op()
        class Subscribe(val ch: BluetoothGattCharacteristic) : Op()
        class Read(val ch: BluetoothGattCharacteristic) : Op()
    }

    /** Is this scan result the device we want? */
    protected abstract fun matches(r: ScanResult): Boolean
    /** Does it go by a name with [part] in it: the one it sends now or the one Android remembers? */
    protected fun named(r: ScanResult, part: String) =
        listOf(r.scanRecord?.deviceName, r.device.name).any { it?.contains(part, ignoreCase = true) == true }
    /**
     * Services the device we want advertises (any one of them is enough). With the screen off
     * Android stops every scan that has no filter, and Battery Save turns the screen off on a
     * ride: without these a device that drops then would never be found again.
     */
    protected abstract val advertised: List<UUID>
    /** How hard to look. */
    protected open val scanMode = ScanSettings.SCAN_MODE_LOW_LATENCY
    /** Look at everything too, every second round ([wideScan])? */
    protected open val wideToo = true
    /** The device is on the air: connect to it. */
    protected open fun found(r: ScanResult) = connect(r.device, r.scanRecord?.deviceName ?: r.device.name)
    /** Services found: subscribe and send the first commands. */
    protected abstract fun onReady(g: BluetoothGatt)
    /** A notification, an indication or a read came in. */
    protected abstract fun onValue(ch: UUID, value: ByteArray)
    /** The connection is over, ended by us or lost, also one that never got as far as [onReady]. */
    protected open fun onEnded() {}
    /** The connection dropped (it will be tried again while wanted). */
    protected open fun onLost() {}

    private val adapter get() = context.getSystemService(BluetoothManager::class.java)?.adapter

    fun permitted(): Boolean = permitted(context)

    fun start() {
        if (wanted) return
        wanted = true
        rounds = 0
        search()
    }

    fun stop() {
        if (!wanted && state == State.OFF) return
        wanted = false
        stopScan()
        handler.removeCallbacks(retry)
        handler.removeCallbacks(rescan)
        handler.removeCallbacks(stuck)
        gatt?.let {
            Timber.i("%s: %s: letting go of %s", TAG, tag, deviceName)
            it.disconnect()
            it.close()
        }
        if (state == State.READY || state == State.CONNECTING) onEnded()
        gatt = null
        queue.clear()
        busy = false
        state = State.OFF
        note = "off"
    }

    /** The connection is gone: clean up, and look for the device again while it is wanted. */
    private fun dropped() {
        gatt?.close()
        gatt = null
        queue.clear()
        busy = false
        val was = state
        state = State.OFF
        note = "lost, trying again"
        if (was == State.READY || was == State.CONNECTING) onEnded()
        if (was == State.READY) onLost()
        if (wanted) later(3000)
    }

    /** With Bluetooth switched off the connection is gone, but Android doesn't always say so. Called once a second. */
    fun check() {
        if (state != State.CONNECTING && state != State.READY) return
        if (adapter?.isEnabled == true) return
        Timber.i("%s: %s: Bluetooth went off", TAG, tag)
        dropped()
    }

    /** Try again in [ms]; a newer call replaces a waiting one. */
    private fun later(ms: Long) {
        handler.removeCallbacks(retry)
        handler.postDelayed(retry, ms)
    }

    private val retry = Runnable { search() }
    // Long scans get throttled by Android: stop and start again now and then.
    private val rescan = Runnable { if (scanning) { stopScan(); later(restMs(rounds)) } }

    /** Scans for the device every time: groupsets may change their Bluetooth address. */
    private fun search() {
        if (!wanted || scanning || state == State.CONNECTING || state == State.READY) return
        if (!permitted()) { note = "Bluetooth not allowed yet (see the add-on's screen)"; later(3000); return }
        val scanner = adapter?.takeIf { it.isEnabled }?.bluetoothLeScanner
        if (scanner == null) { note = "Bluetooth is off"; later(3000); return }
        state = State.SEARCHING
        note = "looking"
        scanning = true
        // With the screen on, every second round looks without a filter, for a device that
        // advertises differently than those seen so far. With it off only a filter works at all.
        val screenOn = context.getSystemService(PowerManager::class.java)?.isInteractive != false
        val wide = wideToo && wideScan(rounds, screenOn)
        rounds++
        val filters = if (wide) null else advertised.map { ScanFilter.Builder().setServiceUuid(ParcelUuid(it)).build() }
        if (rounds <= 2) Timber.i("%s: %s: looking %s, screen %s", TAG, tag, if (wide) "at everything" else "by service", if (screenOn) "on" else "off")
        try {
            scanner.startScan(filters, ScanSettings.Builder().setScanMode(scanMode).build(), scan)
        } catch (e: Exception) {
            scanning = false
            note = "scan refused: ${e.message}"
            later(5000)
            return
        }
        handler.removeCallbacks(rescan)
        handler.postDelayed(rescan, scanMs(wide))
    }

    private fun stopScan() {
        if (!scanning) return
        scanning = false
        try { adapter?.bluetoothLeScanner?.stopScan(scan) } catch (e: Exception) { Timber.w(e, "%s: stopScan", TAG) }
    }

    private val scan = object : ScanCallback() {
        override fun onScanResult(callbackType: Int, result: ScanResult) {
            handler.post {
                if (!scanning || !wanted || state != State.SEARCHING) return@post
                if (!matches(result)) return@post
                stopScan()
                handler.removeCallbacks(rescan)
                rounds = 0
                found(result)
            }
        }

        override fun onScanFailed(errorCode: Int) {
            handler.post {
                scanning = false
                note = "scan failed ($errorCode)"
                later(5000)
            }
        }
    }

    private fun connect(d: BluetoothDevice, name: String?) {
        state = State.CONNECTING
        deviceName = name ?: d.address
        note = "connecting to $deviceName"
        Timber.i("%s: %s: connecting to %s (%s)", TAG, tag, deviceName, d.address)
        gatt = d.connectGatt(context, false, callback, BluetoothDevice.TRANSPORT_LE)
        if (gatt == null) { state = State.OFF; note = "couldn't connect"; later(3000) }
    }

    private val callback = object : BluetoothGattCallback() {
        override fun onConnectionStateChange(g: BluetoothGatt, status: Int, newState: Int) {
            handler.post {
                if (g !== gatt) return@post
                if (newState == BluetoothProfile.STATE_CONNECTED && status == BluetoothGatt.GATT_SUCCESS) {
                    note = "finding services"
                    g.discoverServices()
                } else {
                    Timber.i("%s: %s: disconnected from %s (status %d)", TAG, tag, deviceName, status)
                    dropped()
                }
            }
        }

        override fun onServicesDiscovered(g: BluetoothGatt, status: Int) {
            handler.post {
                if (g !== gatt) return@post
                state = State.READY
                note = "connected to $deviceName"
                Timber.i("%s: %s: %s ready, services %s", TAG, tag, deviceName, g.services.map { it.uuid })
                onReady(g)
            }
        }

        @Deprecated("Android 12 and older")
        override fun onCharacteristicChanged(g: BluetoothGatt, ch: BluetoothGattCharacteristic) {
            @Suppress("DEPRECATION") val v = ch.value ?: return
            val copy = v.copyOf()
            handler.post { if (g === gatt) onValue(ch.uuid, copy) }
        }

        override fun onCharacteristicChanged(g: BluetoothGatt, ch: BluetoothGattCharacteristic, value: ByteArray) {
            handler.post { if (g === gatt) onValue(ch.uuid, value) }
        }

        @Deprecated("Android 12 and older")
        override fun onCharacteristicRead(g: BluetoothGatt, ch: BluetoothGattCharacteristic, status: Int) {
            @Suppress("DEPRECATION") val v = ch.value?.copyOf()
            handler.post {
                if (g !== gatt) return@post
                if (status == BluetoothGatt.GATT_SUCCESS && v != null) onValue(ch.uuid, v)
                next()
            }
        }

        override fun onCharacteristicRead(g: BluetoothGatt, ch: BluetoothGattCharacteristic, value: ByteArray, status: Int) {
            handler.post {
                if (g !== gatt) return@post
                if (status == BluetoothGatt.GATT_SUCCESS) onValue(ch.uuid, value)
                next()
            }
        }

        override fun onCharacteristicWrite(g: BluetoothGatt, ch: BluetoothGattCharacteristic, status: Int) {
            handler.post {
                if (g !== gatt) return@post
                if (status != BluetoothGatt.GATT_SUCCESS) Timber.w("%s: %s: write to %s failed (%d)", TAG, tag, ch.uuid, status)
                next()
            }
        }

        override fun onDescriptorWrite(g: BluetoothGatt, d: BluetoothGattDescriptor, status: Int) {
            handler.post {
                if (g !== gatt) return@post
                if (status != BluetoothGatt.GATT_SUCCESS) Timber.w("%s: %s: listening to %s failed (%d)", TAG, tag, d.characteristic.uuid, status)
                next()
            }
        }
    }

    protected fun find(g: BluetoothGatt, service: UUID, ch: UUID): BluetoothGattCharacteristic? = g.getService(service)?.getCharacteristic(ch)

    protected fun subscribe(ch: BluetoothGattCharacteristic?) { if (ch != null) enqueue(Op.Subscribe(ch)) }
    protected fun read(ch: BluetoothGattCharacteristic?) { if (ch != null) enqueue(Op.Read(ch)) }
    protected fun write(ch: BluetoothGattCharacteristic?, data: ByteArray) {
        if (ch == null) return
        val withResponse = ch.properties and BluetoothGattCharacteristic.PROPERTY_WRITE != 0
        enqueue(Op.Write(ch, data, withResponse))
    }

    /** Commands not yet sent; a newer command of the same kind may replace a waiting one. */
    protected fun pending(): Int = queue.size

    private fun enqueue(op: Op) {
        queue.addLast(op)
        if (!busy) next()
    }

    private val stuck = Runnable { Timber.w("%s: %s: no answer, going on", TAG, tag); next() }

    private fun next() {
        handler.removeCallbacks(stuck)
        val g = gatt
        val op = queue.removeFirstOrNull()
        if (g == null || op == null) { busy = false; return }
        busy = true
        val started = when (op) {
            is Op.Write -> {
                val type = if (op.withResponse) BluetoothGattCharacteristic.WRITE_TYPE_DEFAULT else BluetoothGattCharacteristic.WRITE_TYPE_NO_RESPONSE
                if (Build.VERSION.SDK_INT >= 33) g.writeCharacteristic(op.ch, op.data, type) == BluetoothStatusCodes.SUCCESS
                else @Suppress("DEPRECATION") run { op.ch.writeType = type; op.ch.value = op.data; g.writeCharacteristic(op.ch) }
            }
            is Op.Read -> g.readCharacteristic(op.ch)
            is Op.Subscribe -> {
                g.setCharacteristicNotification(op.ch, true)
                val d = op.ch.getDescriptor(CCCD)
                if (d == null) false else {
                    val v = if (op.ch.properties and BluetoothGattCharacteristic.PROPERTY_INDICATE != 0)
                        BluetoothGattDescriptor.ENABLE_INDICATION_VALUE else BluetoothGattDescriptor.ENABLE_NOTIFICATION_VALUE
                    if (Build.VERSION.SDK_INT >= 33) g.writeDescriptor(d, v) == BluetoothStatusCodes.SUCCESS
                    else @Suppress("DEPRECATION") run { d.value = v; g.writeDescriptor(d) }
                }
            }
        }
        if (!started) { handler.post { next() }; return }
        handler.postDelayed(stuck, 2000)
    }

    companion object {
        val CCCD: UUID = uuid16(0x2902)

        /** What Android wants to be asked for before it lets an add-on scan: up to Android 11 that is the location. */
        val PERMISSIONS = if (Build.VERSION.SDK_INT < 31) arrayOf(Manifest.permission.ACCESS_FINE_LOCATION)
            else arrayOf(Manifest.permission.BLUETOOTH_SCAN, Manifest.permission.BLUETOOTH_CONNECT)

        fun permitted(c: Context) = PERMISSIONS.all { c.checkSelfPermission(it) == PackageManager.PERMISSION_GRANTED }

        /** Should scan number [round] (from 0) look without a filter? */
        fun wideScan(round: Int, screenOn: Boolean) = screenOn && round % 2 == 1

        /**
         * How long one scan lasts. Without a filter only shortly: with all the neighbours'
         * devices it took a quarter of a processor core (22.12.2026).
         */
        fun scanMs(wide: Boolean) = if (wide) 6_000L else 25_000L

        /** The rest before the next: longer after some minutes without luck, the device has no power then. */
        fun restMs(round: Int) = if (round < 12) 1_000L else 10_000L
    }
}
