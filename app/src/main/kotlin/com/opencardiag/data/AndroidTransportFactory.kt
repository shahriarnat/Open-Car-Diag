package com.opencardiag.data

import android.Manifest
import android.annotation.SuppressLint
import android.bluetooth.BluetoothManager
import android.content.Context
import android.content.pm.PackageManager
import android.os.Build
import com.opencardiag.core.obd.transport.DemoVehicle
import com.opencardiag.core.obd.transport.ObdTransport
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.withContext
import java.io.IOException
import java.util.UUID

/** Opens Bluetooth Classic (SPP), Wi-Fi (TCP) and demo links. */
class AndroidTransportFactory(
    private val context: Context,
    private val ioDispatcher: CoroutineDispatcher,
) : TransportFactory {
    private val manager: BluetoothManager? = context.getSystemService(BluetoothManager::class.java)
    private val wifi = WifiConnector(context, ioDispatcher)

    private fun hasConnectPermission(): Boolean =
        Build.VERSION.SDK_INT < Build.VERSION_CODES.S ||
            context.checkSelfPermission(Manifest.permission.BLUETOOTH_CONNECT) == PackageManager.PERMISSION_GRANTED

    // Permission is checked by hasConnectPermission() before any call that needs it.
    @SuppressLint("MissingPermission")
    override fun availability(): AdapterAvailability {
        val adapter = manager?.adapter ?: return AdapterAvailability.NoBluetooth
        if (!hasConnectPermission()) return AdapterAvailability.NeedsPermission
        if (!adapter.isEnabled) return AdapterAvailability.BluetoothOff
        val paired =
            adapter.bondedDevices
                .orEmpty()
                .map { AdapterInfo(address = it.address, name = it.name ?: it.address) }
                .sortedBy { it.name }
        return AdapterAvailability.Ready(paired)
    }

    override suspend fun open(source: ConnectionSource): ObdTransport =
        when (source) {
            ConnectionSource.Demo -> DemoVehicle(driving = true).transport()
            is ConnectionSource.Bluetooth -> openBluetooth(source.adapter)
            is ConnectionSource.Wifi -> wifi.open(source)
        }

    @SuppressLint("MissingPermission")
    private suspend fun openBluetooth(info: AdapterInfo): ObdTransport {
        val adapter =
            manager?.adapter?.takeIf { hasConnectPermission() }
                ?: throw IOException("No Bluetooth, or BLUETOOTH_CONNECT not granted")
        return withContext(ioDispatcher) {
            val device = adapter.getRemoteDevice(info.address)
            // Discovery (started by another app; this one never scans) slows down RFCOMM connections. Stopping it
            // needs a permission the app doesn't ask for, so it is only a best effort.
            val stop = discoveryCancelPermission(Build.VERSION.SDK_INT)
            if (context.checkSelfPermission(stop) == PackageManager.PERMISSION_GRANTED) {
                try {
                    adapter.cancelDiscovery()
                } catch (_: SecurityException) {
                    // Revoked between the check and the call: connect anyway.
                }
            }
            val socket = device.createRfcommSocketToServiceRecord(SPP_UUID)
            try {
                socket.connect()
            } catch (e: IOException) {
                closeQuietly(socket)
                throw e
            }
            StreamTransport(socket.inputStream, socket.outputStream, socket, ioDispatcher, "Bluetooth")
        }
    }

    private companion object {
        val SPP_UUID: UUID = UUID.fromString("00001101-0000-1000-8000-00805F9B34FB")
    }
}

// BLUETOOTH_SCAN is a plain string, returned only for sdk >= S; lint can't follow the parameter.

/** The permission `BluetoothAdapter.cancelDiscovery()` needs: BLUETOOTH_SCAN on Android 12+, BLUETOOTH_ADMIN before. */
@SuppressLint("InlinedApi")
internal fun discoveryCancelPermission(sdk: Int): String =
    if (sdk >= Build.VERSION_CODES.S) Manifest.permission.BLUETOOTH_SCAN else Manifest.permission.BLUETOOTH_ADMIN
