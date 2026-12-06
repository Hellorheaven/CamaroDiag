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
            readByte(left.toInt()).toByte()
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

/** An explicitly selected native Espressif USB device. Never a vehicle adapter. */
data class AndroidFirmwareUsbSelection(val device:UsbDevice,val controlId:Int,val dataId:Int)

/** Keyless native USB firmware maintenance; no connection to vehicle protocols. */
object AndroidFirmwareIntegrityUsb {
    fun firstInstall(manager:UsbManager,selection:AndroidFirmwareUsbSelection,bundle:Esp32FirstInstallFiles.Bundle,
        current:()->Boolean,confirm:()->Boolean,progress:(Int,Int)->Unit={_,_->}){
        Esp32FirstInstallRom.installIntegrity(FirmwareUsbCdc.open(manager,selection.device,selection.controlId,
            selection.dataId,current),bundle.capacity,bundle.images,current,confirm,progress)
    }
    fun update(manager:UsbManager,selection:AndroidFirmwareUsbSelection,image:ByteArray,sha256:ByteArray,
        current:()->Boolean,confirm:()->Boolean,progress:(Int,Int)->Unit={_,_->}){
        Esp32FirmwareIntegrity.update(FirmwareUsbCdc.open(manager,selection.device,selection.controlId,
            selection.dataId,current),image,sha256,confirm,progress)
    }
}

/** Connect the CDA channel to real Android USB CDC. The provisioned per-board
 * secret must come from an independent trusted store, not the Firebase token,
 * the signed firmware file or an editable USB descriptor.
 * Reconnection is explicit: the caller must observe a physical restart and
 * select the new USB device within the bounded deadline; no automatic reset.
 */
object AndroidFirmwareAuthenticatedUsb {
    fun open(manager:UsbManager,selection:AndroidFirmwareUsbSelection,
        credential:ByteArray,expectedBoard:ByteArray,admitted:()->Boolean,
        awaitReconnected:(Int)->AndroidFirmwareUsbSelection):ConnectorFirmwareUpdate.AuthenticatedUsb {
        val key=credential.copyOf()
        val board=expectedBoard.copyOf()
        fun connect(target:AndroidFirmwareUsbSelection,timeoutMs:Int=10000):Esp32FirmwareUsbAuth.Session =
            Esp32FirmwareUsbAuth.authenticate(FirmwareUsbCdc.open(manager,target.device,
                target.controlId,target.dataId,admitted),key,board,admitted,timeoutMs=timeoutMs)
        val initial=try{connect(selection)}catch(failure:Throwable){key.fill(0);throw failure}
        return object:ConnectorFirmwareUpdate.AuthenticatedUsb {
            private var session:Esp32FirmwareUsbAuth.Session?=initial
            private var closed=false
            private var rebootAttempted=false
            override fun admission():ConnectorFirmwareUpdate.Admission =
                session?.admission()?:throw IOException("Firmware USB session closed")
            override fun exchange(frame:ByteArray,timeoutMs:Int):ByteArray =
                session?.exchange(frame,timeoutMs)?:throw IOException("Firmware USB session closed")
            override fun rebootAndReadAuthenticatedIdentity(timeoutMs:Int):ConnectorFirmwareUpdate.Identity {
                if(closed||rebootAttempted||!admitted()||timeoutMs !in 1..60000)
                    throw IOException("Firmware restart not admitted")
                rebootAttempted=true
                val end=SystemClock.elapsedRealtime()+timeoutMs
                val before=admission()
                session?.close();session=null
                try{
                    val selected=awaitReconnected(timeoutMs)
                    if(!admitted()||SystemClock.elapsedRealtime()>=end)
                        throw IOException("Firmware reconnection deadline")
                    val remaining=end-SystemClock.elapsedRealtime()
                    if(remaining<=0)throw IOException("Firmware reconnection deadline")
                    val fresh=connect(selected,minOf(remaining,10000).toInt())
                    session=fresh
                    val observed=fresh.admission()
                    if(SystemClock.elapsedRealtime()>=end||
                        java.security.MessageDigest.isEqual(before.nonce,observed.nonce))
                        throw IOException("Fresh authenticated USB session not proved")
                    return observed.identity
                }catch(failure:Throwable){close();throw failure}
            }
            override fun close(){
                if(closed)return
                closed=true
                key.fill(0)
                try{session?.close()}finally{session=null}
            }
        }
    }
}

/** Physical first-install transport. The independent inspection MUST bind the
 * selected USB board to the factory identity and permit challenge, not derive
 * either from the downloaded permit or USB descriptors. No raw flash UI API.
 * The ROM engine repeats the blank-flash check before its first write.
 */
object AndroidFirmwareFirstInstallUsb {
    fun open(manager:UsbManager,selection:AndroidFirmwareUsbSelection,credential:ByteArray,
        independentInspection:()->Esp32FirstInstallPolicy.Device,admitted:()->Boolean,
        awaitReconnected:(Int)->AndroidFirmwareUsbSelection):Esp32FirstInstallRom.QualifiedRomLink {
        fun snapshot(d:Esp32FirstInstallPolicy.Device)=d.copy(board=d.board.copyOf(),nonce=d.nonce.copyOf())
        fun valid(d:Esp32FirstInstallPolicy.Device)=d.qualifiedUsb&&d.blankVerified&&
            d.board.size==16&&d.board.any{it!=0.toByte()}&&d.nonce.size==32&&d.nonce.any{it!=0.toByte()}&&
            d.revision>=0&&d.flashBytes in setOf(4194304,8388608,Esp32FirstInstallPolicy.MAX_FLASH)
        if(!admitted()||credential.size!=32||credential.none{it!=0.toByte()})
            throw IOException("Independent owner admission and provisioned credential required")
        val bound=snapshot(independentInspection())
        if(!valid(bound))throw IOException("Independent blank board admission required")
        val key=credential.copyOf()
        var closed=false
        var restarting=false
        fun retained()=try{!closed&&admitted()}catch(_:Exception){false}
        fun romCurrent():Boolean {
            if(restarting||!retained())return false
            return try{
                val d=independentInspection()
                valid(d)&&d.revision==bound.revision&&d.flashBytes==bound.flashBytes&&
                    java.security.MessageDigest.isEqual(d.board,bound.board)&&
                    java.security.MessageDigest.isEqual(d.nonce,bound.nonce)
            }catch(_:Exception){false}
        }
        var serial:FirmwareUsbCdc?=try{
            FirmwareUsbCdc.open(manager,selection.device,selection.controlId,selection.dataId,::romCurrent)
        }catch(failure:Throwable){key.fill(0);throw failure}
        return object:Esp32FirstInstallRom.QualifiedRomLink {
            override fun current()=romCurrent()
            override fun inspection():Esp32FirstInstallPolicy.Device{
                if(!current())throw IOException("Qualified ROM board admission lost")
                return snapshot(bound)
            }
            override fun write(bytes:ByteArray,timeoutMs:Int){
                if(!current())throw IOException("Qualified ROM admission lost")
                (serial?:throw IOException("ROM link closed")).write(bytes,timeoutMs)
            }
            override fun readByte(timeoutMs:Int):Int{
                if(!current())throw IOException("Qualified ROM admission lost")
                return (serial?:throw IOException("ROM link closed")).readByte(timeoutMs)
            }
            override fun rebootAndVerify(timeoutMs:Int):ConnectorFirmwareUpdate.Identity{
                if(!current()||serial==null||timeoutMs !in 1..60000)throw IOException("ROM restart not admitted")
                restarting=true
                val end=SystemClock.elapsedRealtime()+timeoutMs
                try{
                    serial?.close();serial=null
                    val selected=awaitReconnected(timeoutMs)
                    val left=end-SystemClock.elapsedRealtime()
                    if(!retained()||left<=0)throw IOException("First-install reconnection expired")
                    val fresh=Esp32FirmwareUsbAuth.authenticate(FirmwareUsbCdc.open(manager,selected.device,
                        selected.controlId,selected.dataId,::retained),key,bound.board,::retained,
                        timeoutMs=minOf(left,10000).toInt())
                    val identity=fresh.use{
                        val observed=it.admission()
                        if(!retained()||SystemClock.elapsedRealtime()>=end||
                            !java.security.MessageDigest.isEqual(observed.identity.board,bound.board)||
                            java.security.MessageDigest.isEqual(observed.nonce,bound.nonce))
                            throw IOException("Fresh authenticated board identity not proved")
                        observed.identity
                    }
                    close();return identity
                }catch(failure:Throwable){close();throw failure}
            }
            override fun close(){
                if(closed)return
                closed=true;key.fill(0)
                try{serial?.close()}finally{serial=null}
            }
        }
    }
}

/** Operator-facing composition of a physical firmware-only USB link and the
 * signed update transaction. Publisher trust is fixed before USB is opened;
 * callers cannot change it while waiting for the offline signed package.
 * The independent admission callback must retain account and isolation rights.
 */
class AndroidFirmwareUpdateOperation private constructor(
    private val transaction:ConnectorFirmwareTransaction,
    private val publisher:java.security.interfaces.RSAPublicKey,
    private val publisherPin:ByteArray
):AutoCloseable {
    fun challenge():ConnectorFirmwareTransaction.Challenge=transaction.challenge()
    fun install(input:java.io.InputStream,confirmTransfer:()->Boolean,confirmActivation:()->Boolean,
        progress:(Int,Int)->Unit={_,_->}):ConnectorFirmwareUpdate.Identity {
        try{
            val pkg=input.use{ConnectorFirmwarePackage.read(it)}
            return transaction.install(pkg,publisher,publisherPin,confirmTransfer,confirmActivation,progress)
        }catch(failure:Throwable){close();throw failure}
    }
    fun cancel()=transaction.cancel()
    override fun close()=transaction.close()
    companion object {
        fun open(manager:UsbManager,selection:AndroidFirmwareUsbSelection,credential:ByteArray,board:ByteArray,
            publisher:java.security.interfaces.RSAPublicKey,publisherPin:ByteArray,admitted:()->Boolean,
            awaitReconnected:(Int)->AndroidFirmwareUsbSelection):AndroidFirmwareUpdateOperation {
            val pin=publisherPin.copyOf()
            val encoded=publisher.encoded?.copyOf()?:throw IOException("Publisher key unavailable")
            if(pin.size!=32||encoded.size !in 1..8192||publisher.modulus.bitLength() !in 2048..4096||
                !java.security.MessageDigest.isEqual(pin,java.security.MessageDigest.getInstance("SHA-256").digest(encoded))||
                !admitted())throw IOException("Firmware publisher or admission unavailable")
            val trusted=java.security.KeyFactory.getInstance("RSA").generatePublic(
                java.security.spec.X509EncodedKeySpec(encoded)) as java.security.interfaces.RSAPublicKey
            val usb=AndroidFirmwareAuthenticatedUsb.open(manager,selection,credential,board,admitted,awaitReconnected)
            return AndroidFirmwareUpdateOperation(ConnectorFirmwareTransaction(usb,admitted),trusted,pin)
        }
    }
}
