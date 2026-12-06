package com.camarodiag.connectors

import java.io.IOException
import java.nio.ByteBuffer
import java.nio.ByteOrder
import java.security.KeyPairGenerator
import java.security.MessageDigest
import java.security.Signature
import java.security.interfaces.RSAPublicKey
import java.util.zip.CRC32

object ConnectorFirmwareUpdateTest {
    private val board=ByteArray(16).apply { this[0]=8 }
    private val nonce=ByteArray(32).apply { this[0]=2 }
    private val image=ByteArray(1025) { (it and 255).toByte() }
    private val digest=MessageDigest.getInstance("SHA-256").digest(image)
    private val old=ConnectorFirmwareUpdate.Identity(board,1,ByteArray(32) { 9 })
    private val fresh=ConnectorFirmwareUpdate.Identity(board,2,digest)
    private class Link(private val badAck: Boolean=false,private val badReboot: Boolean=false,
                       private val wrongNonce: Boolean=false):ConnectorFirmwareUpdate.AuthenticatedUsb {
        var commands=0
        var accepted=0
        var seq=0
        var closed=false
        var activated=false
        override fun admission()=ConnectorFirmwareUpdate.Admission(old,
            if(wrongNonce) ByteArray(32) { 3 } else nonce,2048)
        override fun exchange(frame: ByteArray, timeoutMs: Int): ByteArray {
            check(timeoutMs==10000)
            val b=ByteBuffer.wrap(frame).order(ByteOrder.LITTLE_ENDIAN)
            val op=frame[4].toInt()
            check(b.getInt(6)==++commands)
            check(b.getShort(10).toInt()==frame.size-16)
            val crc=CRC32().apply { update(frame,0,frame.size-4) }.value.toInt()
            check(b.getInt(frame.size-4)==crc)
            var result=0
            val phase=when(op) {
                1 -> { check(frame.copyOfRange(12,100).contentEquals(
                    ConnectorFirmwareUpdate.signingBytes(board,2,image.size,digest,nonce).copyOfRange(8,96)));1 }
                2 -> {
                    check(b.getInt(12)==seq&&b.getInt(16)==accepted)
                    val bytes=frame.copyOfRange(20,frame.size-4)
                    check(bytes.contentEquals(image.copyOfRange(accepted,accepted+bytes.size)))
                    seq++;accepted+=bytes.size;1
                }
                3 -> {check(accepted==image.size);2}
                4 -> {activated=true;3}
                5 -> {result=8;5}
                else -> error("Unexpected op")
            }
            val a=ByteBuffer.allocate(28).order(ByteOrder.LITTLE_ENDIAN)
                .put("CDU".toByteArray()).put(1.toByte()).put((op or 128).toByte()).put(0.toByte())
                .putInt(commands).putShort(12.toShort()).put(result.toByte()).put(phase.toByte())
                .putShort(0.toShort()).putInt(seq).putInt(accepted).array()
            val sum=CRC32().apply {update(a,0,24)}.value.toInt()
            ByteBuffer.wrap(a).order(ByteOrder.LITTLE_ENDIAN).putInt(24,sum)
            if(badAck) a[24]=(a[24].toInt() xor 1).toByte()
            return a
        }
        override fun rebootAndReadAuthenticatedIdentity(timeoutMs:Int):ConnectorFirmwareUpdate.Identity {
            check(timeoutMs==60000&&activated)
            return if(badReboot) old else fresh
        }
        override fun close(){closed=true}
    }
    private fun rejected(block:()->Unit) {
        try{block();error("Expected rejection")}catch(_:IOException){}
    }
    @JvmStatic fun main(args:Array<String>){
        val pair=KeyPairGenerator.getInstance("RSA").apply { initialize(2048) }.generateKeyPair()
        val bytes=ConnectorFirmwareUpdate.signingBytes(board,2,image.size,digest,nonce)
        check(bytes.size==96&&bytes[8]==8.toByte()&&bytes[24]==2.toByte()&&bytes[28]==1.toByte()&&bytes[29]==4.toByte())
        val signed=Signature.getInstance("SHA256withRSA").apply {initSign(pair.private);update(bytes)}.sign()
        val packageBytes=bytes+byteArrayOf(signed.size.toByte(),(signed.size ushr 8).toByte())+signed+image
        fun parse(data:ByteArray)=ConnectorFirmwarePackage.read(data.inputStream())
        val publisher=pair.public as RSAPublicKey
        val admission=Link().admission()
        val publisherPin=MessageDigest.getInstance("SHA-256").digest(publisher.encoded)
        val transactionLink=Link()
        val transaction=ConnectorFirmwareTransaction(transactionLink){true}
        check(transaction.challenge().nonceHex.startsWith("02")&&transactionLink.commands==0)
        check(transaction.install(parse(packageBytes),publisher,publisherPin,{true},{true}).version==2)
        check(transaction.status()==ConnectorFirmwareTransaction.State.COMPLETE&&transactionLink.closed)
        val wrongPin=Link()
        val wrongPinTx=ConnectorFirmwareTransaction(wrongPin){true}
        rejected{wrongPinTx.install(parse(packageBytes),publisher,ByteArray(32),{error("Unexpected approval")},{true})}
        check(wrongPin.closed&&wrongPin.commands==0)
        val declined=Link()
        val declineTx=ConnectorFirmwareTransaction(declined){true}
        rejected{declineTx.install(parse(packageBytes),publisher,publisherPin,{false},{error("No activation expected")})}
        check(declined.commands==0&&declined.closed&&declineTx.status()==ConnectorFirmwareTransaction.State.CLOSED)
        val revoked=Link()
        var allowed=true
        val revokeTx=ConnectorFirmwareTransaction(revoked){allowed}
        rejected{revokeTx.install(parse(packageBytes),publisher,publisherPin,{allowed=false;true},{true})}
        check(revoked.commands==0&&revoked.closed)
        val during=Link()
        allowed=true
        val duringTx=ConnectorFirmwareTransaction(during){allowed}
        rejected{duringTx.install(parse(packageBytes),publisher,publisherPin,{true},{true},{_,_->allowed=false})}
        check(during.commands==2&&!during.activated&&during.closed)
        val aborted=Link()
        val abortTx=ConnectorFirmwareTransaction(aborted){true}
        rejected{abortTx.install(parse(packageBytes),publisher,publisherPin,{true},{true},{_,_->abortTx.cancel()})}
        check(aborted.commands==2&&!aborted.activated&&aborted.closed&&abortTx.status()==ConnectorFirmwareTransaction.State.CLOSED)
        val preCancelled=Link()
        val preCancelledTx=ConnectorFirmwareTransaction(preCancelled){true}
        preCancelledTx.cancel()
        rejected{preCancelledTx.install(parse(packageBytes),publisher,publisherPin,{error("Unexpected approval")},{true})}
        check(preCancelled.closed&&preCancelled.commands==0)
        val details=parse(packageBytes).details()
        check(details.version==2&&details.size==image.size&&details.boardHex.startsWith("08")&&details.imageSha256.length==64)
        parse(packageBytes).verify(publisher,admission)
        Link().also{check(parse(packageBytes).install(it,publisher,{true}).version==2&&it.commands==5)}
        for(n in listOf(0,95,96,97,packageBytes.size-1))rejected{parse(packageBytes.copyOf(n))}
        rejected{parse(packageBytes+byteArrayOf(1))}
        rejected{parse(packageBytes.copyOf().apply{this[lastIndex]=(this[lastIndex].toInt() xor 1).toByte()})}
        rejected{parse(packageBytes.copyOf().apply{this[98]=(this[98].toInt() xor 1).toByte()}).verify(publisher,admission)}
        rejected{parse(packageBytes).verify(publisher,Link(wrongNonce=true).admission())}
        rejected{parse(packageBytes).verify(publisher,admission.copy(identity=admission.identity.copy(version=2)))}
        rejected{parse(packageBytes).verify(publisher,admission.copy(capacity=1024))}
        fun run(link:Link,allow:Boolean=true,signature:ByteArray=signed)=ConnectorFirmwareUpdate.update(
            link,pair.public as RSAPublicKey,image,board,2,nonce,signature,{allow})
        Link().also{check(run(it).version==2&&it.closed&&it.commands==5&&it.activated)}
        Link().also{rejected{run(it,false)};check(it.closed&&!it.activated&&it.commands==5)}
        Link(badAck=true).also{rejected{run(it)};check(it.closed&&!it.activated&&it.commands==1)}
        Link(badReboot=true).also{rejected{run(it)};check(it.closed&&it.activated)}
        Link(wrongNonce=true).also{rejected{run(it)};check(it.closed&&it.commands==0)}
        Link().also{val tampered=signed.copyOf();tampered[0]=(tampered[0].toInt() xor 1).toByte()
            rejected{run(it,signature=tampered)};check(it.closed&&it.commands==0)}
        println("Kotlin CDU signed transfer fixtures passed")
    }
}
