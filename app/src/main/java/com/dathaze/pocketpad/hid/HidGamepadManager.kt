package com.dathaze.pocketpad.hid

import android.annotation.SuppressLint
import android.bluetooth.BluetoothAdapter
import android.bluetooth.BluetoothClass
import android.bluetooth.BluetoothDevice
import android.bluetooth.BluetoothHidDevice
import android.bluetooth.BluetoothHidDeviceAppQosSettings
import android.bluetooth.BluetoothHidDeviceAppSdpSettings
import android.bluetooth.BluetoothManager
import android.bluetooth.BluetoothProfile
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.os.Handler
import android.os.Looper
import android.os.SystemClock
import androidx.core.content.IntentCompat
import java.util.concurrent.Executors

/** The main thread owns connection state, callbacks, retry timers and all three queues. */
@SuppressLint("MissingPermission")
class HidGamepadManager(private val context: Context, private val listener: Listener) {

    enum class HidStatus {
        BLUETOOTH_OFF, REGISTERING, READY, CONNECTING, UNREGISTERED,
        PERMISSION_MISSING, REGISTRATION_FAILED, CONNECT_REFUSED, PROFILE_UNAVAILABLE
    }

    interface Listener {
        fun onHidStatus(status: HidStatus, deviceName: String?)
        fun onHidConnected(device: BluetoothDevice?)
        fun onHidDisconnected()
    }

    private val mainHandler = Handler(Looper.getMainLooper())
    private val prefs = context.getSharedPreferences("hid_connection", Context.MODE_PRIVATE)
    private val reconnect = ReconnectPolicy(prefs.getString(LAST_DEVICE, null))
    private val adapter: BluetoothAdapter?
        get() = context.getSystemService(BluetoothManager::class.java)?.adapter
    private var running = false
    private var profile: BluetoothProfile.ServiceListener? = null
    private var hidDevice: BluetoothHidDevice? = null
    private var registered = false
    private var registering = false
    private var registrationId = 0
    private var registerAttempts = 0

    private var pendingConnect: BluetoothDevice? = null
    private var connecting: BluetoothDevice? = null
    private var automaticAttempt = false
    private var cancelled: BluetoothDevice? = null
    private var discoverableUntil = 0L
    private val pairingTimeout = Runnable {
        discoverableUntil = 0L
        reconnect.resetBudget()
        scheduleReconnect()
    }

    private fun endPairing() {
        mainHandler.removeCallbacks(pairingTimeout)
        discoverableUntil = 0L
    }
    private var delivery: Delivery? = null
    val isConnected: Boolean get() = delivery != null
    val canCancelConnection: Boolean
        get() = connecting != null || pendingConnect != null ||
            (registered && reconnect.target != null && !reconnect.exhausted)
    val currentDevice: BluetoothDevice? get() = delivery?.device

    var hostType: HostType = HostType.DEFAULT
        private set

    var autoReconnect: Boolean
        get() = reconnect.enabled
        set(value) {
            if (value == reconnect.enabled) return
            reconnect.enabled = value
            mainHandler.removeCallbacks(retryHost)
            if (value) {
                reconnect.resetBudget()
                scheduleReconnect()
            } else if (automaticAttempt) {
                cancelAttempt()
                status(HidStatus.READY)
            }
        }

    private fun status(value: HidStatus, device: BluetoothDevice? = null) {
        listener.onHidStatus(value, device?.let { safeName(it) })
    }

    fun setHostType(type: HostType) {
        if (type == hostType) return
        hostType = type
        if (!running) return
        // A cached descriptor can produce wrong button assignments until the host re-pairs.
        forgetHost()
        pendingConnect = null
        closeProfile()
        start()
    }

    /** Accept a newly bonded computer only during our own user-approved pairing window. */
    fun discoverableFor(seconds: Int) {
        val windowMs = seconds.coerceIn(0, 3600) * 1000L
        endPairing()
        discoverableUntil = SystemClock.elapsedRealtime() + windowMs
        mainHandler.postDelayed(pairingTimeout, windowMs)
        mainHandler.removeCallbacks(retryHost)
        if (automaticAttempt) {
            cancelAttempt()
            status(HidStatus.READY)
        }
    }

    private val radio = object : BroadcastReceiver() {
        override fun onReceive(context: Context, intent: Intent) {
            if (!running) return
            when (intent.action) {
                BluetoothAdapter.ACTION_STATE_CHANGED -> {
                    when (intent.getIntExtra(BluetoothAdapter.EXTRA_STATE, BluetoothAdapter.ERROR)) {
                        BluetoothAdapter.STATE_TURNING_OFF, BluetoothAdapter.STATE_OFF -> {
                            endPairing()
                            closeProfile()
                            status(HidStatus.BLUETOOTH_OFF)
                        }
                        BluetoothAdapter.STATE_ON -> {
                            reconnect.resetBudget()
                            start()
                        }
                    }
                }
                BluetoothDevice.ACTION_BOND_STATE_CHANGED -> onBondChanged(intent)
            }
        }
    }

    private fun onBondChanged(intent: Intent) {
        val device = IntentCompat.getParcelableExtra(
            intent, BluetoothDevice.EXTRA_DEVICE, BluetoothDevice::class.java
        ) ?: return
        when (intent.getIntExtra(BluetoothDevice.EXTRA_BOND_STATE, BluetoothDevice.ERROR)) {
            BluetoothDevice.BOND_NONE -> {
                if (device.address == reconnect.lastSuccess) forgetHost()
                if (pendingConnect == device) pendingConnect = null
                if (currentDevice == device || connecting == device) disconnect()
            }
            BluetoothDevice.BOND_BONDED -> {
                if (SystemClock.elapsedRealtime() >= discoverableUntil ||
                    isConnected || connecting != null || pendingConnect != null
                ) return
                try {
                    if (device.bluetoothClass?.majorDeviceClass == BluetoothClass.Device.Major.COMPUTER &&
                        device.bondState == BluetoothDevice.BOND_BONDED
                    ) connectTo(device)
                } catch (_: SecurityException) {
                    permissionLost()
                }
            }
        }
    }

    @Suppress("UnspecifiedRegisterReceiverFlag")
    fun start() {
        try {
            if (!running) {
                // Protected Bluetooth broadcasts are sent by the system Bluetooth process.
                context.registerReceiver(radio, IntentFilter(BluetoothAdapter.ACTION_STATE_CHANGED).apply {
                    addAction(BluetoothDevice.ACTION_BOND_STATE_CHANGED)
                })
                running = true
            }
            if (registered) {
                // A sleeping computer may wake after the bounded retry window. Coming back
                // to the app is another opportunity, without polling an idle radio.
                if (canReconnect() && reconnect.exhausted) {
                    reconnect.resetBudget()
                    scheduleReconnect()
                }
                return
            }
            if (registering || (profile != null && hidDevice == null)) return
            registerAttempts = 0
            mainHandler.removeCallbacks(retryProfile)
            acquireProfile()
        } catch (_: SecurityException) {
            permissionLost()
        }
    }

    fun stop() {
        if (running) context.unregisterReceiver(radio)
        running = false
        pendingConnect = null
        discoverableUntil = 0L
        closeProfile()
    }

    fun bondedDevices(): List<BluetoothDevice> = try {
        adapter?.bondedDevices?.toList().orEmpty()
    } catch (_: SecurityException) {
        permissionLost()
        emptyList()
    }

    fun deviceFor(address: String): BluetoothDevice? = adapter?.getRemoteDevice(address)

    private fun acquireProfile() {
        if (!running) return
        try {
            val bt = adapter
            if (bt == null || !bt.isEnabled) {
                status(HidStatus.BLUETOOTH_OFF)
                return
            }
            val proxy = hidDevice
            if (proxy != null) {
                registerSdpApp(proxy)
                return
            }
            if (profile != null) return
            status(HidStatus.REGISTERING)
            val request = ProfileListener(bt)
            profile = request
            if (bt.getProfileProxy(context, request, BluetoothProfile.HID_DEVICE)) {
                mainHandler.postDelayed(profileTimeout, PROFILE_TIMEOUT_MS)
            } else {
                profile = null
                registrationFailed(HidStatus.PROFILE_UNAVAILABLE)
            }
        } catch (_: SecurityException) {
            permissionLost()
        }
    }

    private inner class ProfileListener(private val bt: BluetoothAdapter) : BluetoothProfile.ServiceListener {
        override fun onServiceConnected(profile: Int, proxy: BluetoothProfile) {
            if (profile != BluetoothProfile.HID_DEVICE) return
            if (this@HidGamepadManager.profile !== this) {
                try { bt.closeProfileProxy(profile, proxy) } catch (_: SecurityException) {}
                return
            }
            mainHandler.removeCallbacks(profileTimeout)
            hidDevice = proxy as BluetoothHidDevice
            registerSdpApp(proxy)
        }

        override fun onServiceDisconnected(profile: Int) {
            if (profile != BluetoothProfile.HID_DEVICE || this@HidGamepadManager.profile !== this) return
            closeProfile()
            registrationFailed(HidStatus.PROFILE_UNAVAILABLE)
        }
    }

    private fun closeProfile() {
        endPairing()
        mainHandler.removeCallbacks(retryProfile)
        mainHandler.removeCallbacks(profileTimeout)
        mainHandler.removeCallbacks(retryHost)
        mainHandler.removeCallbacks(connectTimeout)
        registrationId++
        cancelled = null
        profile = null
        val proxy = hidDevice
        hidDevice = null
        val unregister = registered || registering
        registered = false
        registering = false
        val active = currentDevice ?: connecting
        clearConnection()
        if (proxy != null) {
            try {
                active?.let { proxy.disconnect(it) }
                if (unregister) proxy.unregisterApp()
            } catch (_: SecurityException) {
                // Revoking Bluetooth access also tears down the platform's connection.
            }
            try {
                adapter?.closeProfileProxy(BluetoothProfile.HID_DEVICE, proxy)
            } catch (_: SecurityException) {}
        }
    }

    private fun permissionLost() {
        pendingConnect = null
        closeProfile()
        status(HidStatus.PERMISSION_MISSING)
    }

    private val profileTimeout = Runnable {
        closeProfile()
        registrationFailed(HidStatus.REGISTRATION_FAILED)
    }

    private val retryProfile = Runnable { acquireProfile() }

    private fun registrationFailed(reason: HidStatus) {
        status(reason)
        mainHandler.removeCallbacks(retryProfile)
        if (!running || registerAttempts >= MAX_REREGISTER_ATTEMPTS) return
        mainHandler.postDelayed(retryProfile, 1000L shl registerAttempts++)
    }

    private fun registerSdpApp(proxy: BluetoothHidDevice) {
        if (registered || registering) return
        status(HidStatus.REGISTERING)
        val sdp = BluetoothHidDeviceAppSdpSettings(
            "PocketPad Controller",
            "Wireless Controller",
            "PocketPad",
            hostType.subclass,
            hostType.descriptor
        )
        registering = true
        val callback = HidCallback(++registrationId)
        try {
            // Android 13 can return false even on success. The callback is authoritative.
            proxy.registerApp(sdp, null, outgoingQos(), context.mainExecutor, callback)
            mainHandler.postDelayed(profileTimeout, PROFILE_TIMEOUT_MS)
            return
        } catch (_: SecurityException) {
            permissionLost()
            return
        } catch (_: IllegalArgumentException) {
            // Some stacks reject a new registration until the previous one has been released.
        }
        registering = false
        registrationId++
        registrationFailed(HidStatus.REGISTRATION_FAILED)
    }

    private fun outgoingQos(): BluetoothHidDeviceAppQosSettings? =
        if (!REQUEST_CUSTOM_QOS) null else BluetoothHidDeviceAppQosSettings(
            BluetoothHidDeviceAppQosSettings.SERVICE_BEST_EFFORT,
            800, 9, 0, 11250, BluetoothHidDeviceAppQosSettings.MAX
        )

    private fun forgetHost() {
        mainHandler.removeCallbacks(retryHost)
        reconnect.forget()
        prefs.edit().remove(LAST_DEVICE).apply()
    }

    private val retryHost = Runnable {
        if (!canReconnect()) return@Runnable
        val target = reconnect.target ?: return@Runnable
        val device = bondedDevices().firstOrNull { it.address == target } ?: return@Runnable
        requestConnection(device, automatic = true)
    }

    private fun canReconnect(): Boolean =
        running && registered && !isConnected && connecting == null &&
            pendingConnect == null && SystemClock.elapsedRealtime() >= discoverableUntil

    private fun scheduleReconnect() {
        if (!canReconnect()) return
        val delay = reconnect.nextDelayMs() ?: return
        mainHandler.removeCallbacks(retryHost)
        mainHandler.postDelayed(retryHost, delay)
    }

    fun connectTo(device: BluetoothDevice) {
        if (device == currentDevice || device == connecting) return
        endPairing()
        mainHandler.removeCallbacks(retryHost)
        reconnect.select(device.address)
        cancelAttempt()
        if (isConnected) {
            pendingConnect = device
            val old = currentDevice
            cancelAttemptAndDisconnect(old)
            return
        }
        if (!registered) {
            pendingConnect = device
            start()
        } else requestConnection(device, automatic = false)
    }

    private fun requestConnection(device: BluetoothDevice, automatic: Boolean) {
        val proxy = hidDevice ?: return
        connecting = device
        automaticAttempt = automatic
        if (device == cancelled) cancelled = null
        status(HidStatus.CONNECTING, device)
        try {
            if (proxy.connect(device)) {
                mainHandler.postDelayed(connectTimeout, CONNECTION_TIMEOUT_MS)
            } else {
                connectionFailed(device)
            }
        } catch (_: SecurityException) {
            permissionLost()
        }
    }

    private val connectTimeout = Runnable {
        val device = connecting ?: return@Runnable
        try {
            val proxy = hidDevice ?: return@Runnable
            if (proxy.getConnectionState(device) == BluetoothProfile.STATE_CONNECTED) {
                connected(proxy, device)
            } else {
                cancelAttempt()
                connectionFailed(device)
            }
        } catch (_: SecurityException) {
            permissionLost()
        }
    }

    private fun connectionFailed(device: BluetoothDevice) {
        clearConnection()
        status(HidStatus.CONNECT_REFUSED, device)
        scheduleReconnect()
    }

    private fun cancelAttempt() {
        val device = connecting ?: return
        mainHandler.removeCallbacks(connectTimeout)
        connecting = null
        automaticAttempt = false
        cancelled = device
        try { hidDevice?.disconnect(device) } catch (_: SecurityException) { permissionLost() }
    }

    fun disconnect() {
        endPairing()
        pendingConnect = null
        forgetHost()
        val active = currentDevice ?: connecting
        cancelAttemptAndDisconnect(active)
    }

    private fun cancelAttemptAndDisconnect(device: BluetoothDevice?) {
        if (device == null) {
            listener.onHidDisconnected()
            return
        }
        cancelled = device
        clearConnection()
        try {
            hidDevice?.disconnect(device)
            if (pendingConnect != null) {
                // Allow Android to finish dropping the old host before starting a new link.
                mainHandler.postDelayed(switchHost, 1000L)
            }
        } catch (_: SecurityException) {
            permissionLost()
        }
    }

    private val switchHost = Runnable {
        if (registered) connectPending()
    }

    private fun connectPending() {
        mainHandler.removeCallbacks(switchHost)
        val next = pendingConnect
        pendingConnect = null
        if (next != null) requestConnection(next, automatic = false)
    }

    private fun connected(proxy: BluetoothHidDevice, device: BluetoothDevice) {
        if (device == currentDevice) return
        if (device == cancelled || (connecting != null && connecting != device) || isConnected) {
            try { proxy.disconnect(device) } catch (_: SecurityException) { permissionLost() }
            return
        }
        mainHandler.removeCallbacks(retryHost)
        mainHandler.removeCallbacks(connectTimeout)
        connecting = null
        automaticAttempt = false
        endPairing()
        reconnect.connected(device.address)
        prefs.edit().putString(LAST_DEVICE, device.address).apply()
        delivery = Delivery(proxy, device)
        send(GamepadState())
        listener.onHidConnected(device)
    }

    private fun clearConnection() {
        mainHandler.removeCallbacks(switchHost)
        mainHandler.removeCallbacks(connectTimeout)
        val notify = isConnected || connecting != null
        connecting = null
        automaticAttempt = false
        delivery?.close()
        delivery = null
        if (notify && running) listener.onHidDisconnected()
    }

    /** Each registration keeps its own callback, so late events never affect a new session. */
    private inner class HidCallback(private val token: Int) : BluetoothHidDevice.Callback() {
        override fun onAppStatusChanged(pluggedDevice: BluetoothDevice?, isRegistered: Boolean) {
            if (token != registrationId) return
            mainHandler.removeCallbacks(profileTimeout)
            registering = false
            registered = isRegistered
            if (isRegistered) {
                registerAttempts = 0
                mainHandler.removeCallbacks(retryProfile)
                val proxy = hidDevice ?: return
                if (pluggedDevice != null) {
                    // Virtual plug alone is not proof that the interrupt channel is open.
                    try {
                        if (proxy.getConnectionState(pluggedDevice) == BluetoothProfile.STATE_CONNECTED) {
                            if (pluggedDevice == pendingConnect ||
                                (pendingConnect == null && pluggedDevice.address == reconnect.target)
                            ) {
                                pendingConnect = null
                                connected(proxy, pluggedDevice)
                                return
                            }
                            proxy.disconnect(pluggedDevice)
                        }
                    } catch (_: SecurityException) {
                        permissionLost()
                        return
                    }
                }
                status(HidStatus.READY)
                if (pendingConnect != null) connectPending() else scheduleReconnect()
            } else {
                registrationId++
                mainHandler.removeCallbacks(retryHost)
                clearConnection()
                registrationFailed(HidStatus.UNREGISTERED)
            }
        }

        override fun onConnectionStateChanged(device: BluetoothDevice, state: Int) {
            if (token != registrationId || !registered) return
            val proxy = hidDevice ?: return
            when (state) {
                BluetoothProfile.STATE_CONNECTED -> connected(proxy, device)
                BluetoothProfile.STATE_CONNECTING -> {
                    if (device == cancelled || isConnected || connecting != null) return
                    mainHandler.removeCallbacks(retryHost)
                    connecting = device
                    mainHandler.postDelayed(connectTimeout, CONNECTION_TIMEOUT_MS)
                    status(HidStatus.CONNECTING, device)
                }
                BluetoothProfile.STATE_DISCONNECTED -> {
                    if (device == cancelled) {
                        cancelled = null
                        if (pendingConnect != null) connectPending()
                    } else if (device == currentDevice) {
                        clearConnection()
                        scheduleReconnect()
                    } else if (device == connecting) connectionFailed(device)
                }
            }
        }

        override fun onGetReport(device: BluetoothDevice, type: Byte, id: Byte, bufferSize: Int) {
            if (token != registrationId) return
            val proxy = hidDevice ?: return
            val link = delivery?.takeIf { it.device == device }
            try {
                when (val outcome = HidReportRequests.getReport(
                    type, id, bufferSize, BluetoothHidDevice.REPORT_TYPE_INPUT,
                    hostType.supportsKeyboard, link?.gamepad, link?.keyboard
                )) {
                    is HidRequestOutcome.Reply -> proxy.replyReport(device, type, id, outcome.payload)
                    HidRequestOutcome.UnsupportedType ->
                        proxy.reportError(device, BluetoothHidDevice.ERROR_RSP_UNSUPPORTED_REQ)
                    HidRequestOutcome.UnknownReportId ->
                        proxy.reportError(device, BluetoothHidDevice.ERROR_RSP_INVALID_RPT_ID)
                    HidRequestOutcome.Acknowledge ->
                        proxy.reportError(device, BluetoothHidDevice.ERROR_RSP_SUCCESS)
                }
            } catch (_: SecurityException) {
                permissionLost()
            }
        }

        override fun onSetReport(device: BluetoothDevice, type: Byte, id: Byte, data: ByteArray) {
            if (token != registrationId) return
            val proxy = hidDevice ?: return
            try {
                val outcome = HidReportRequests.setReport(
                    type, id, BluetoothHidDevice.REPORT_TYPE_INPUT, hostType.supportsKeyboard
                )
                val response = when (outcome) {
                    HidRequestOutcome.UnsupportedType -> BluetoothHidDevice.ERROR_RSP_UNSUPPORTED_REQ
                    HidRequestOutcome.UnknownReportId -> BluetoothHidDevice.ERROR_RSP_INVALID_RPT_ID
                    else -> BluetoothHidDevice.ERROR_RSP_SUCCESS
                }
                proxy.reportError(device, response)
            } catch (_: SecurityException) {
                permissionLost()
            }
        }
    }

    fun send(state: GamepadState) {
        delivery?.send(state)
    }

    fun sendKey(key: Byte) {
        if (hostType.supportsKeyboard) delivery?.sendKey(key)
    }

    fun sendKeyReport(report: ByteArray) {
        if (hostType.supportsKeyboard) delivery?.sendKeyReport(report)
    }

    fun releaseAllKeys() {
        if (hostType.supportsKeyboard) delivery?.releaseAllKeys()
    }

    /**
     * One in-flight Binder call per link. The main thread can keep receiving input while the
     * stack is busy. Sticks coalesce in the queue rather than backing up on an executor.
     */
    private inner class Delivery(
        private val proxy: BluetoothHidDevice,
        val device: BluetoothDevice
    ) {
        private val queue = ReportQueue()
        private val keyQueue = KeyReportQueue()
        private val keyboardQueue = KeyboardReportQueue()
        private val policy = DrainPolicy()
        private val sender = Executors.newSingleThreadExecutor()
        private var busy = false
        val gamepad = HidConstants.neutralGamepadReport()
        val keyboard = HidConstants.neutralKeyboardReport()
        private val retry = Runnable {
            policy.onRetryFired()
            drain()
        }

        fun send(state: GamepadState) {
            hostType.writeReport(state, gamepad)
            queue.offer(gamepad)
            drain()
        }

        fun sendKey(key: Byte) {
            keyboard.fill(0)
            keyboard[2] = key
            keyQueue.offer(key)
            drain()
        }

        fun sendKeyReport(report: ByteArray) {
            report.copyInto(keyboard)
            keyboardQueue.offer(report)
            drain()
        }

        fun releaseAllKeys() {
            keyboard.fill(0)
            keyQueue.offer(HidConstants.KEY_NONE)
            keyboardQueue.offer(keyboard)
            drain()
        }

        private fun drain() {
            if (busy || !policy.mayDrainNow() || delivery !== this) return
            val frame = queue.peek()
            val key = keyQueue.peek()
            val keys = keyboardQueue.peek()
            if (frame == null && key == null && keys == null) return
            busy = true
            sender.execute {
                val sent = try {
                    when {
                        frame != null -> proxy.sendReport(device, HidConstants.REPORT_ID, frame)
                        key != null -> proxy.sendReport(
                            device, HidConstants.REPORT_ID_KEYBOARD, HidConstants.keyboardReport(key)
                        )
                        else -> proxy.sendReport(device, HidConstants.REPORT_ID_KEYBOARD, keys!!)
                    }
                } catch (_: SecurityException) {
                    mainHandler.post { if (delivery === this) permissionLost() }
                    return@execute
                } catch (_: IllegalStateException) {
                    // A profile proxy can be invalidated while its Binder call is in flight.
                    mainHandler.post {
                        if (delivery === this) {
                            closeProfile()
                            registrationFailed(HidStatus.PROFILE_UNAVAILABLE)
                        }
                    }
                    return@execute
                }
                mainHandler.post {
                    if (delivery !== this) return@post
                    busy = false
                    // A newer analog value can replace an in-flight snapshot. Never dequeue it
                    // based on the old snapshot's acknowledgement.
                    val backoff = when {
                        frame != null -> {
                            queue.complete(frame, sent)
                        }
                        key != null -> {
                            if (keyQueue.peek() != key) !sent
                            else if (sent) { keyQueue.onSent(); false }
                            else keyQueue.onFailed() == KeyReportQueue.Outcome.RETRY
                        }
                        else -> {
                            if (keyboardQueue.peek() !== keys) !sent
                            else if (sent) { keyboardQueue.onSent(); false }
                            else keyboardQueue.onFailed() == KeyboardReportQueue.Outcome.RETRY
                        }
                    }
                    if (backoff && policy.onRetryNeeded()) mainHandler.postDelayed(retry, RETRY_DELAY_MS)
                    else drain()
                }
            }
        }

        fun close() {
            mainHandler.removeCallbacks(retry)
            sender.shutdownNow()
            queue.reset()
            keyQueue.reset()
            keyboardQueue.reset()
            policy.reset()
        }
    }

    private fun safeName(device: BluetoothDevice): String =
        try {
            device.name ?: device.address
        } catch (_: SecurityException) {
            device.address
        }

    private companion object {
        const val LAST_DEVICE = "last_successful_host"
        const val PROFILE_TIMEOUT_MS = 8_000L
        const val CONNECTION_TIMEOUT_MS = 12_000L
        const val MAX_REREGISTER_ATTEMPTS = 4
        const val RETRY_DELAY_MS = 6L
        const val REQUEST_CUSTOM_QOS = false
    }
}
