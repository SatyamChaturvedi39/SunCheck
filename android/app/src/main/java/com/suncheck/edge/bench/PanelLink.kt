package com.suncheck.edge.bench

import android.annotation.SuppressLint
import android.bluetooth.*
import android.bluetooth.le.*
import android.content.Context
import android.os.Handler
import android.os.Looper
import android.os.ParcelUuid
import java.util.UUID

@SuppressLint("MissingPermission")
@Suppress("DEPRECATION")
class PanelLink(context: Context, private val message: (String) -> Unit, private val receive: (PanelSample) -> Unit) {
    private val app = context.applicationContext
    private val adapter = app.getSystemService(BluetoothManager::class.java)?.adapter
    private val handler = Handler(Looper.getMainLooper())
    private val service = UUID.fromString("ba809650-30f9-4504-b753-313d53554e43")
    private val sample = UUID.fromString("ba809651-30f9-4504-b753-313d53554e43")
    private var scan: ScanCallback? = null
    private var gatt: BluetoothGatt? = null
    private var lastSequence: Int? = null
    private val timeout = Runnable { end("Board timed out. Check power and Bluetooth, then reconnect.") }
    private fun arm(ms: Long) { handler.removeCallbacks(timeout); handler.postDelayed(timeout, ms) }

    private fun stopScan() {
        val prior = scan
        scan = null
        if (prior != null) runCatching { adapter?.bluetoothLeScanner?.stopScan(prior) }
    }
    fun close() {
        handler.removeCallbacksAndMessages(null)
        stopScan()
        val prior = gatt
        gatt = null
        runCatching { prior?.disconnect() }
        runCatching { prior?.close() }
        lastSequence = null
    }
    fun end(text: String) { close(); message(text) }
    fun start() {
        close()
        try {
            val scanner = adapter?.bluetoothLeScanner ?: return end("Turn on Bluetooth to find your board.")
            val callback = object : ScanCallback() {
                override fun onScanFailed(errorCode: Int) {
                    if (scan === this) end("Bluetooth scan failed ($errorCode). Try again.")
                }
                override fun onScanResult(callbackType: Int, result: ScanResult) {
                    if (scan !== this) return
                    stopScan()
                    message("Connecting to SunCheck Bench…")
                    arm(12000)
                    try {
                        gatt = result.device.connectGatt(app, false, events, BluetoothDevice.TRANSPORT_LE)
                    } catch (_: SecurityException) { end("Bluetooth permission is needed to connect.") }
                }
            }
            scan = callback
            message("Searching for SunCheck Bench…")
            scanner.startScan(listOf(ScanFilter.Builder().setServiceUuid(ParcelUuid(service)).build()),
                ScanSettings.Builder().setScanMode(ScanSettings.SCAN_MODE_LOW_LATENCY).build(), callback)
            arm(15000)
        } catch (_: SecurityException) { end("Allow Bluetooth access to find your board.") }
          catch (_: IllegalStateException) { end("Turn on Bluetooth and try again.") }
    }

    private fun onLink(link: BluetoothGatt, action: () -> Unit) {
        handler.post {
            if (gatt === link) {
                try { action() } catch (_: SecurityException) { end("Bluetooth permission was removed.") }
                  catch (_: IllegalStateException) { end("Bluetooth became unavailable.") }
            }
        }
    }
    private val events = object : BluetoothGattCallback() {
        override fun onConnectionStateChange(link: BluetoothGatt, status: Int, newState: Int) = onLink(link) {
            if (status != BluetoothGatt.GATT_SUCCESS || newState != BluetoothProfile.STATE_CONNECTED)
                end("Board disconnected. You can reconnect when it is ready.")
            else if (!link.discoverServices()) end("Could not discover the board service.")
        }
        override fun onServicesDiscovered(link: BluetoothGatt, status: Int) = onLink(link) {
            val channel = link.getService(service)?.getCharacteristic(sample)
            if (status != BluetoothGatt.GATT_SUCCESS || channel == null || !link.readCharacteristic(channel))
                end("Board firmware does not provide a readable SunCheck sample.")
        }
        override fun onCharacteristicRead(link: BluetoothGatt, channel: BluetoothGattCharacteristic, status: Int) {
            val bytes = channel.value?.clone()
            onLink(link) {
                val reading = bytes?.let(PanelSample::decode)
                if (status != BluetoothGatt.GATT_SUCCESS || reading == null) {
                    end("Unreadable board sample. Check the firmware version.")
                } else {
                    if (reading.sequence != lastSequence) {
                        arm(6000)
                        receive(reading)
                        lastSequence = reading.sequence
                    }
                    handler.postDelayed({ onLink(link) {
                        if (!link.readCharacteristic(channel)) end("Reading stopped. Reconnect the board.")
                    } }, 750)
                }
            }
        }
    }
}
