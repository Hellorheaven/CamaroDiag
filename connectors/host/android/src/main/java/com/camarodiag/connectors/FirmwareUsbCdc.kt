package com.camarodiag.connectors

import android.hardware.usb.UsbConstants
import android.hardware.usb.UsbDevice
import android.hardware.usb.UsbDeviceConnection
import android.hardware.usb.UsbEndpoint
import android.hardware.usb.UsbInterface
import android.hardware.usb.UsbManager
import android.os.SystemClock
import java.io.IOException
import java.net.SocketTimeoutException

/** Native Android USB CDC connection to an explicitly selected Espressif USB
 * Serial/JTAG device. No automatic USB-UART, Bluetooth or vehicle fallback.
 * VID/PID filters discovery, never establishes cryptographic trust. */
internal class FirmwareUsbCdc private constructor(
    private val manager:UsbManager,
    private val device:UsbDevice,
    private val connection:UsbDeviceConnection,
    private val control:UsbInterface,
    private val data:UsbInterface,
    private val input:UsbEndpoint,
    private val output:UsbEndpoint,
    private val retained:()->Boolean
):Esp32S3RomProbe.UsbRomLink {
    private var closed=false
    private val buffer=ByteArray(2048)
    private var cursor=0
    private var limit=0

    private fun check(){
        if(closed||!retained()||!manager.hasPermission(device)||
            manager.deviceList[device.deviceName]!=device) throw IOException("USB permission or selection lost")
    }
    override fun write(bytes:ByteArray,timeoutMs:Int){
        require(bytes.size in 1..4096&&timeoutMs in 1..120000)
        val end=SystemClock.elapsedRealtime()+timeoutMs
        check()
        val left=(end-SystemClock.elapsedRealtime()).coerceAtMost(1000)
        if(left<=0)throw SocketTimeoutException("USB write deadline")
        val n=connection.bulkTransfer(output,bytes,bytes.size,left.toInt())
        if(n!=bytes.size)throw IOException("USB write incomplete; no retry")
        check()
    }
    override fun readByte(timeoutMs:Int):Int{
        require(timeoutMs in 1..120000)
        check()
        val end=SystemClock.elapsedRealtime()+timeoutMs
        while(cursor==limit){
            check()
            val left=end-SystemClock.elapsedRealtime()
            if(left<=0)throw SocketTimeoutException("USB read deadline")
            val n=connection.bulkTransfer(input,buffer,buffer.size,minOf(left,100).toInt())
            check()
            if(n<=0)continue
            if(n>buffer.size)throw IOException("Invalid USB transfer")
            cursor=0;limit=n
        }
        return buffer[cursor++].toInt() and 255
    }
    // Exact ACK for CDU/1. No stream resynchronization after an unexpected frame.
    fun exchange(frame:ByteArray,timeoutMs:Int):ByteArray{
        val end=SystemClock.elapsedRealtime()+timeoutMs
        write(frame,timeoutMs)
        return ByteArray(28){
            val left=end-SystemClock.elapsedRealtime()
            if(left<=0)throw SocketTimeoutException("CDU ACK deadline")
            readByte(minOf(left,1000).toInt()).toByte()
        }.also{check()}
    }
    override fun close(){
        if(closed)return
        closed=true
        buffer.fill(0);cursor=0;limit=0
        try{connection.releaseInterface(data)}
        finally{try{connection.releaseInterface(control)}finally{connection.close()}}
    }
    companion object{
        fun open(manager:UsbManager,selected:UsbDevice,controlId:Int,dataId:Int,retained:()->Boolean):FirmwareUsbCdc{
            fun current(){
                if(!retained()||!manager.hasPermission(selected)||manager.deviceList[selected.deviceName]!=selected)
                    throw IOException("USB permission or selection lost")
            }
            current()
            // Espressif native USB Serial/JTAG. External UART bridges require a separately qualified profile.
            if(selected.vendorId!=0x303a||selected.productId!=0x1001||controlId==dataId)
                throw IOException("Unsupported ESP32-S3 native USB profile")
            val interfaces=(0 until selected.interfaceCount).map(selected::getInterface)
            val control=interfaces.singleOrNull{it.id==controlId&&it.interfaceClass==UsbConstants.USB_CLASS_COMM}
                ?:throw IOException("Invalid CDC control interface")
            val data=interfaces.singleOrNull{it.id==dataId&&it.interfaceClass==UsbConstants.USB_CLASS_CDC_DATA}
                ?:throw IOException("Invalid CDC data interface")
            val bulk=(0 until data.endpointCount).map(data::getEndpoint).filter{it.type==UsbConstants.USB_ENDPOINT_XFER_BULK}
            val input=bulk.singleOrNull{it.direction==UsbConstants.USB_DIR_IN}?:throw IOException("Invalid CDC input")
            val output=bulk.singleOrNull{it.direction==UsbConstants.USB_DIR_OUT}?:throw IOException("Invalid CDC output")
            if(input.maxPacketSize !in 1..1024||output.maxPacketSize !in 1..1024)
                throw IOException("Invalid endpoint packet size")
            val connection=manager.openDevice(selected)?:throw IOException("Cannot open USB device")
            var claimedControl=false;var claimedData=false
            try{
                current()
                claimedControl=connection.claimInterface(control,false)
                if(!claimedControl)throw IOException("CDC control is busy")
                current()
                claimedData=connection.claimInterface(data,false)
                if(!claimedData)throw IOException("CDC data is busy")
                current()
                // No DTR/RTS transition, boot strap change or automatic reset.
                return FirmwareUsbCdc(manager,selected,connection,control,data,input,output,retained)
            }catch(error:Throwable){
                try{if(claimedData)connection.releaseInterface(data)}
                finally{try{if(claimedControl)connection.releaseInterface(control)}finally{connection.close()}}
                throw error
            }
        }
    }
}

/** Read-only physical probe, owner admission supplied by existing account policy.
 * A matching ROM reply is not proof of blank flash or permission to write. */
object AndroidFirmwareRomProbe {
    fun probe(manager:UsbManager,selected:UsbDevice,controlId:Int,dataId:Int,ownerCurrent:()->Boolean):
        Esp32S3RomProbe.SecurityInfo =
        Esp32S3RomProbe.probe(FirmwareUsbCdc.open(manager,selected,controlId,dataId,ownerCurrent))
}
