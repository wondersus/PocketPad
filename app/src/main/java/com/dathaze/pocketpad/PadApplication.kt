package com.dathaze.pocketpad

import android.app.Application
import android.bluetooth.BluetoothDevice
import android.content.Intent
import android.os.Handler
import android.os.Looper
import android.os.SystemClock
import android.widget.Toast
import androidx.core.content.ContextCompat
import com.dathaze.pocketpad.hid.HidGamepadManager
import com.dathaze.pocketpad.hid.HidGamepadManager.HidStatus

/** The profile belongs to the running session, never to an Activity being recreated. */
class PadApplication : Application(), HidGamepadManager.Listener {
    internal val clicks by lazy { com.dathaze.pocketpad.ui.PadClicks(this) }
    val hid by lazy { HidGamepadManager(this, this) }
    private val handler = Handler(Looper.getMainLooper())
    private var screen: HidGamepadManager.Listener? = null
    private var status: HidStatus? = null
    private var host: String? = null
    private var visible = false
    private var background = true
    private var serviceRequested = false
    private var noticeLanguage: String? = null
    private var active = false
    private var pairingUntil = 0L
    private val idleStop = Runnable {
        if (!visible && !hid.isConnected) closeSession()
    }

    fun open(listener: HidGamepadManager.Listener, keepInBackground: Boolean) {
        val newScreen = listener !== screen
        screen = listener
        visible = true
        background = keepInBackground
        active = true
        handler.removeCallbacks(idleStop)
        if (newScreen) {
            if (hid.isConnected) listener.onHidConnected(hid.currentDevice)
            else status?.let { listener.onHidStatus(it, host) }
        }
        hid.start()
        updateService()
    }

    fun setBackground(enabled: Boolean) {
        background = enabled
        updateService()
    }

    fun hide(listener: HidGamepadManager.Listener) {
        if (screen !== listener) return
        visible = false
        if (!background || !serviceRequested) closeSession() else scheduleIdleStop()
    }

    fun detach(listener: HidGamepadManager.Listener, finishing: Boolean) {
        if (screen !== listener) return
        screen = null
        if (finishing) closeSession()
    }

    fun pairing(seconds: Int) {
        pairingUntil = SystemClock.elapsedRealtime() + seconds * 1000L
        hid.discoverableFor(seconds)
        if (!visible) scheduleIdleStop()
    }

    fun disconnect() {
        pairingUntil = 0L
        hid.disconnect()
        stopProtection()
        if (!visible) closeSession()
    }

    private fun scheduleIdleStop() {
        handler.removeCallbacks(idleStop)
        if (!visible && !hid.isConnected) {
            val grace = maxOf(75_000L, pairingUntil - SystemClock.elapsedRealtime())
            handler.postDelayed(idleStop, grace)
        }
    }

    fun closeSession() {
        handler.removeCallbacks(idleStop)
        visible = false
        pairingUntil = 0L
        if (active) {
            active = false
            hid.stop()
            status = null
            host = null
            screen?.onHidDisconnected()
        }
        stopProtection()
    }

    private fun stopProtection() {
        if (serviceRequested) {
            serviceRequested = false
            stopService(Intent(this, PadConnectionService::class.java))
        }
    }

    private fun updateService() {
        if (!active || !background || status == HidStatus.PERMISSION_MISSING ||
            status == HidStatus.BLUETOOTH_OFF || status == HidStatus.PROFILE_UNAVAILABLE ||
            status == HidStatus.REGISTRATION_FAILED) {
            stopProtection()
            return
        }
        if (!visible) return
        val language = ContextCompat.getContextForLanguage(this).resources.configuration.locales.toLanguageTags()
        if (serviceRequested && language == noticeLanguage) return
        if (status != HidStatus.READY && status != HidStatus.CONNECTING && !hid.isConnected) return
        try {
            // Start only from a visible screen. A fast disconnect may cancel this start
            // before onStartCommand; no pending startForegroundService obligation remains.
            noticeLanguage = language
            serviceRequested = startService(Intent(this, PadConnectionService::class.java)) != null
        } catch (_: IllegalStateException) {
            protectionFailed()
        } catch (_: SecurityException) {
            protectionFailed()
        }
    }

    fun protectionFailed() {
        serviceRequested = false
        if (visible) Toast.makeText(ContextCompat.getContextForLanguage(this), R.string.background_denied, Toast.LENGTH_LONG).show()
        else closeSession()
    }

    override fun onHidStatus(status: HidStatus, deviceName: String?) {
        if (!active) return
        this.status = status
        host = deviceName
        updateService()
        screen?.onHidStatus(status, deviceName)
    }

    override fun onHidConnected(device: BluetoothDevice?) {
        if (!active) return
        pairingUntil = 0L
        handler.removeCallbacks(idleStop)
        status = null
        updateService()
        screen?.onHidConnected(device)
    }

    override fun onHidDisconnected() {
        if (!active) return
        status = null
        screen?.onHidDisconnected()
        if (!visible) scheduleIdleStop()
    }
}
