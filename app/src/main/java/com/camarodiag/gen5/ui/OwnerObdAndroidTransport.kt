package com.camarodiag.gen5.ui

import android.Manifest
import android.annotation.SuppressLint
import android.bluetooth.BluetoothDevice
import android.bluetooth.BluetoothManager
import android.content.Context
import android.content.pm.PackageManager
import android.net.ConnectivityManager
import android.net.NetworkCapabilities
import android.os.Build
import androidx.core.content.ContextCompat
import java.net.Inet4Address
import java.util.UUID

/** Resolve a particular Wi-Fi network and IPv4 address, never 0.0.0.0.
 * A changed/lost link must be explicitly activated again. No discovery or
 * connection to vehicle adapters is performed by this module. */
internal object OwnerObdAndroidTransport {
    const val SPP_UUID="00001101-0000-1000-8000-00805F9B34FB"
    fun bluetoothPermission(context:Context)=Build.VERSION.SDK_INT<31||
        ContextCompat.checkSelfPermission(context,Manifest.permission.BLUETOOTH_CONNECT)==PackageManager.PERMISSION_GRANTED
    @Suppress("DEPRECATION")
    fun wifi(context:Context):OwnerSimTransport?=runCatching{
        val cm=context.getSystemService(ConnectivityManager::class.java)?:return@runCatching null
        // Prefer the active Wi-Fi network; otherwise allow a Wi-Fi-only
        // local network even when mobile data is the default.
        val networks=(listOfNotNull(cm.activeNetwork)+cm.allNetworks.toList()).distinct()
        for(network in networks){
            fun wifiNetwork():Boolean {
                val caps=cm.getNetworkCapabilities(network)?:return false
                return caps.hasTransport(NetworkCapabilities.TRANSPORT_WIFI)&&
                    !caps.hasTransport(NetworkCapabilities.TRANSPORT_VPN)
            }
            if(!wifiNetwork())continue
            val lp=cm.getLinkProperties(network)?:continue
            val link=lp.linkAddresses.firstOrNull{
                OwnerSimIpv4.privateAddress(it.address)&&it.prefixLength in 1..32
            }?:continue
            return@runCatching OwnerSimTcpTransport(OwnerSimTransportMode.WIFI,link.address as Inet4Address,link.prefixLength){
                wifiNetwork()&&cm.getLinkProperties(network)?.let{
                    it.interfaceName==lp.interfaceName&&it.linkAddresses.contains(link)
                }==true
            }
        }
        null
    }.getOrNull()

    @SuppressLint("MissingPermission")
    fun bluetooth(context:Context):OwnerSimTransport?=runCatching{
        val app=context.applicationContext
        if(!bluetoothPermission(app))return@runCatching null
        val adapter=app.getSystemService(BluetoothManager::class.java)?.adapter?:return@runCatching null
        if(!adapter.isEnabled)return@runCatching null
        object:OwnerSimTransport{
            override val mode=OwnerSimTransportMode.BLUETOOTH
            override val address="SPP"
            override fun available()=runCatching{bluetoothPermission(app)&&adapter.isEnabled}.getOrDefault(false)
            override fun open(port:Int):OwnerSimListener{
                check(available())
                // Secure RFCOMM with the serial-port profile UUID used by
                // classic ELM clients. Android controls pairing/encryption.
                val listener=adapter.listenUsingRfcommWithServiceRecord("CamaroDiag OBD Simulator",UUID.fromString(SPP_UUID))
                return object:OwnerSimListener{
                    override val port=0 // RFCOMM channel is selected by SDP, not TCP.
                    override fun close()=listener.close()
                    override fun accept():OwnerSimClient?{
                        val socket=listener.accept()
                        try{
                            if(!available()||socket.remoteDevice.bondState!=BluetoothDevice.BOND_BONDED){
                                socket.close();return null
                            }
                            return object:OwnerSimClient{
                                override val input get()=socket.inputStream
                                override val output get()=socket.outputStream
                                override fun close()=socket.close()
                            }
                        }catch(e:Exception){runCatching{socket.close()};throw e}
                    }
                }
            }
        }
    }.getOrNull()
}
