package com.camarodiag.connectors
import java.io.IOException
import java.nio.ByteBuffer
import java.nio.ByteOrder
import java.security.KeyPairGenerator
import java.security.Signature
import java.security.interfaces.RSAPublicKey

object Esp32FirstInstallTest {
    private fun reject(f:()->Unit){try{f();error("Expected rejection")}catch(_:IOException){}}
    private fun image()=ByteArray(32).apply{this[0]=0xe9.toByte();this[12]=9}
    private fun ledgerTest(){
        val dir=java.nio.file.Files.createTempDirectory("cd-nonce-").toRealPath()
        try {
            val ledger=Esp32FirstInstallNonceLedger(dir)
            val n=ByteArray(32).apply{this[0]=7}
            check(!ledger.consume(ByteArray(32)))
            check(ledger.consume(n))
            check(!ledger.consume(n))
            check(!Esp32FirstInstallNonceLedger(dir).consume(n))
            n[0]=8
            val name="08"+"00".repeat(31)+".used"
            java.nio.file.Files.createFile(dir.resolve(name))
            check(!ledger.consume(n))
            n[0]=9;check(ledger.consume(n))
        }finally{dir.toFile().deleteRecursively()}
    }
    @JvmStatic fun main(args:Array<String>){
        ledgerTest()
        firmwareAuthenticationTest()
        val security=ByteArray(32).apply{this[0]=1;this[1]=0x14;this[2]=24;this[20]=9;this[24]=3}
        val wire=Esp32S3RomProbe.slip(security)
        val decoder=Esp32S3RomProbe.Decoder()
        val decoded=wire.asIterable().mapNotNull{decoder.feed(it.toInt() and 255)}.single()
        check(Esp32S3RomProbe.securityInfo(decoded).ecoVersion==3L)
        val escape=byteArrayOf(0xc0.toByte(),0xdb.toByte(),1)
        val d=Esp32S3RomProbe.Decoder()
        check(Esp32S3RomProbe.slip(escape).asIterable().mapNotNull{d.feed(it.toInt() and 255)}.single().contentEquals(escape))
        reject{Esp32S3RomProbe.request(2)}
        reject{Esp32S3RomProbe.securityInfo(security.copyOf().apply{this[20]=5})}
        reject{Esp32S3RomProbe.securityInfo(security.copyOf().apply{this[28]=1})}
        val board=ByteArray(16).apply{this[0]=8};val nonce=ByteArray(32).apply{this[0]=2}
        val table=ByteBuffer.allocate(32).order(ByteOrder.LITTLE_ENDIAN).apply{
            put(0xaa.toByte());put(0x50.toByte());put(0.toByte());put(0x10.toByte());putInt(0x10000);putInt(0x140000)
        }.array()
        val p=Esp32FirstInstallPolicy.Permit(board,nonce,3,8388608,1,100,300,listOf(
            Esp32FirstInstallPolicy.Segment(0,image()),Esp32FirstInstallPolicy.Segment(0x8000,table),
            Esp32FirstInstallPolicy.Segment(0xe000,ByteArray(32)),Esp32FirstInstallPolicy.Segment(0x10000,image())))
        fun entry(type:Int,subtype:Int,address:Int,size:Int)=ByteBuffer.allocate(32)
            .order(ByteOrder.LITTLE_ENDIAN).apply {
                put(0xaa.toByte());put(0x50.toByte());put(type.toByte());put(subtype.toByte())
                putInt(address);putInt(size)
            }.array()
        fun withTable(bytes:ByteArray)=p.copy(segments=p.segments.mapIndexed { i,s->
            if(i==1) s.copy(data=bytes) else s
        })
        val ota=entry(1,0,0xe000,0x2000)
        val nvs=entry(1,2,0x9000,0x5000)
        val valid=nvs+ota+table
        val checksum=byteArrayOf(0xeb.toByte(),0xeb.toByte())+ByteArray(14){0xff.toByte()}+
            java.security.MessageDigest.getInstance("MD5").digest(valid)
        check(Esp32FirstInstallPolicy.signingBytes(withTable(valid+checksum+ByteArray(32){0xff.toByte()})).size==252)
        reject{Esp32FirstInstallPolicy.signingBytes(withTable(table+entry(1,2,0x20000,0x1000)))}
        reject{Esp32FirstInstallPolicy.signingBytes(withTable(table+entry(1,2,0xe000,0x2000)))}
        reject{Esp32FirstInstallPolicy.signingBytes(withTable(table+entry(1,2,0x9001,0x1000)))}
        reject{Esp32FirstInstallPolicy.signingBytes(withTable(table+entry(0,0x11,0x151000,0x1000)))}
        reject{Esp32FirstInstallPolicy.signingBytes(withTable(table+ByteArray(32)))}
        reject{Esp32FirstInstallPolicy.signingBytes(withTable(table+byteArrayOf(1)))}
        reject{Esp32FirstInstallPolicy.signingBytes(withTable(valid+checksum.copyOf().apply{this[31]=(this[31].toInt() xor 1).toByte()}))}
        reject{Esp32FirstInstallPolicy.signingBytes(withTable(valid+checksum+ByteArray(32)))}
        // The full-flash digest includes all gaps and untouched sectors.
        val expectedBytes=ByteArray(p.flashBytes){0xff.toByte()}
        p.segments.forEach { it.data.copyInto(expectedBytes,it.address) }
        fun digest(bytes:ByteArray)=java.security.MessageDigest.getInstance("MD5").digest(bytes)
            .joinToString(""){"%02x".format(java.util.Locale.ROOT,it.toInt() and 255)}
        val expectedDigest=Esp32FirstInstallRom.expectedFlashMd5(p.flashBytes,p.segments)
        check(expectedDigest==digest(expectedBytes))
        check(expectedDigest==Esp32FirstInstallRom.expectedFlashMd5(p.flashBytes,p.segments.reversed()))
        expectedBytes[0x9000]=42
        check(expectedDigest!=digest(expectedBytes))
        reject{Esp32FirstInstallRom.expectedFlashMd5(16,listOf(Esp32FirstInstallPolicy.Segment(15,ByteArray(2))))}
        val device=Esp32FirstInstallPolicy.Device(board,nonce,3,8388608,true,true)
        val keys=KeyPairGenerator.getInstance("RSA").apply{initialize(2048)}.generateKeyPair()
        val canonical=Esp32FirstInstallPolicy.signingBytes(p)
        check(canonical.size==252&&canonical[56]==9.toByte()&&canonical[88]==4.toByte())
        val sig=Signature.getInstance("SHA256withRSA").apply{initSign(keys.private);update(canonical)}.sign()
        fun verify(permit:Esp32FirstInstallPolicy.Permit=p,dv:Esp32FirstInstallPolicy.Device=device,now:Long=150,owner:Boolean=true)=
            Esp32FirstInstallPolicy.verify(permit,sig,keys.public as RSAPublicKey,dv,now,{owner})
        val packageBytes=canonical+byteArrayOf(sig.size.toByte(),(sig.size ushr 8).toByte())+
            sig+p.segments.fold(ByteArray(0)){acc,s->acc+s.data}
        fun parse(bytes:ByteArray)=Esp32FirstInstallPackage.read(bytes.inputStream())
        check(parse(packageBytes).verify(keys.public as RSAPublicKey,device,150,{true})
            .consume(150,{true},{device},{true})[3].data.contentEquals(p.segments[3].data))
        val publisher=keys.public as RSAPublicKey
        val pin=java.security.MessageDigest.getInstance("SHA-256").digest(publisher.encoded)
        check(parse(packageBytes).verifyPinned(publisher,pin,device,150,{true})
            .consume(150,{true},{device},{true}).size==4)
        reject{parse(packageBytes).verifyPinned(publisher,ByteArray(32),device,150,{true})}
        class PreflightLink(private val retained:Boolean):Esp32FirstInstallRom.QualifiedRomLink{
            var closed=false
            override fun current()=retained
            override fun inspection()=device
            override fun write(bytes:ByteArray,timeoutMs:Int){error("No ROM write allowed")}
            override fun readByte(timeoutMs:Int):Int=error("No ROM read allowed")
            override fun rebootAndVerify(timeoutMs:Int):ConnectorFirmwareUpdate.Identity=error("No reboot allowed")
            override fun close(){closed=true}
        }
        val wrongPin=PreflightLink(true)
        reject{parse(packageBytes).install(wrongPin,publisher,ByteArray(32),{150},{true},{error("No nonce consumption")},{error("No confirmation")})}
        check(wrongPin.closed)
        val disconnected=PreflightLink(false)
        reject{parse(packageBytes).install(disconnected,publisher,pin,{150},{true},{false},{false})}
        check(disconnected.closed)
        for(size in listOf(0,251,packageBytes.size-1))reject{parse(packageBytes.copyOf(size))}
        reject{parse(packageBytes+byteArrayOf(1))}
        reject{parse(packageBytes.copyOf().apply{this[lastIndex]=(this[lastIndex].toInt() xor 1).toByte()})}
        reject{parse(packageBytes.copyOf().apply{this[99]=127})}
        reject{parse(packageBytes.copyOf().apply{this[254]=(this[254].toInt() xor 1).toByte()})
            .verify(keys.public as RSAPublicKey,device,150,{true})}
        reject{parse(packageBytes).verify(keys.public as RSAPublicKey,device,150,{false})}
        reject{verify(owner=false)};reject{verify(now=300)};reject{verify(dv=device.copy(blankVerified=false))}
        reject{verify(dv=device.copy(qualifiedUsb=false))};reject{verify(dv=device.copy(revision=4))}
        reject{verify(permit=p.copy(version=2))}
        reject{verify(permit=p.copy(segments=p.segments.dropLast(1)))}
        reject{verify().consume(150,{false},{device},{true})}
        reject{verify().consume(150,{true},{device},{false})}
        val verified=verify()
        p.segments[3].data[1]=42
        val segments=verified.consume(150,{true},{device},{true})
        check(segments[3].data[1]==0.toByte())
        reject{verified.consume(150,{true},{device},{true})}
        reject{verify()}
        println("Kotlin ROM probe and first-install authorization fixtures passed")
    }
}

/** Independent simulated peer for the authenticated USB host, never a real board. */
private fun firmwareAuthenticationTest(){
    val credential=ByteArray(32){0x42}
    val board=ByteArray(16){0x19}
    fun mac(key:ByteArray,b:ByteArray)=javax.crypto.Mac.getInstance("HmacSHA256").apply{
        init(javax.crypto.spec.SecretKeySpec(key,"HmacSHA256"))
    }.doFinal(b)
    fun tag(key:ByteArray,domain:Char,t:ByteArray)=mac(key,
        "CDA1MAC".toByteArray(Charsets.US_ASCII)+byteArrayOf(domain.code.toByte())+t)
    fun prefix(kind:Int)=byteArrayOf(0x43,0x44,0x41,kind.toByte())
    class Peer:Esp32S3RomProbe.UsbRomLink{
        val queue=java.util.ArrayDeque<Int>()
        var closed=false
        var badChallenge=false
        var badAck=false
        var replay=false
        var stage=0
        var sent=0
        var transcript=ByteArray(0)
        var session=ByteArray(0)
        fun enqueue(bytes:ByteArray){bytes.forEach{queue.addLast(it.toInt() and 255)}}
        override fun write(bytes:ByteArray,timeoutMs:Int){
            check(!closed&&timeoutMs>0)
            when(stage){
                0->{
                    check(bytes.size==36&&bytes.copyOfRange(0,4).contentEquals(prefix(1)))
                    val host=bytes.copyOfRange(4,36)
                    val id=ByteBuffer.allocate(57).order(ByteOrder.LITTLE_ENDIAN)
                        .put(board).putInt(1).put(ByteArray(32){0x33}).putInt(4096).put(1.toByte()).array()
                    val nonce=ByteArray(32){0x7a}
                    transcript=host+id+nonce
                    val proof=tag(credential,'D',transcript)
                    if(badChallenge)proof[0]=(proof[0].toInt() xor 1).toByte()
                    enqueue(prefix(2)+id+nonce+proof);stage=1
                }
                1->{
                    check(bytes.contentEquals(prefix(3)+tag(credential,'H',transcript)))
                    session=tag(credential,'K',transcript)
                    enqueue(prefix(4)+tag(session,'R',transcript));stage=2
                }
                else->{
                    val header=ByteBuffer.wrap(bytes).order(ByteOrder.LITTLE_ENDIAN)
                    val length=header.getShort(10).toInt() and 0xffff
                    check(bytes.size==12+length+32&&header.getInt(6)==sent+1&&bytes[4]==1.toByte())
                    check(mac(session,bytes.copyOfRange(0,12+length)).contentEquals(bytes.copyOfRange(12+length,bytes.size)))
                    val request=ByteBuffer.wrap(bytes,12,length).slice().order(ByteOrder.LITTLE_ENDIAN)
                    val op=request.get(4).toInt() and 255
                    val id=request.getInt(6)
                    val ack=ConnectorFirmwareUpdate.frame(op,id,ByteArray(12))
                    ack[4]=(op or 128).toByte()
                    val crc=java.util.zip.CRC32().apply{update(ack,0,ack.size-4)}.value.toInt()
                    ByteBuffer.wrap(ack).order(ByteOrder.LITTLE_ENDIAN).putInt(ack.size-4,crc)
                    sent++
                    val response=ByteBuffer.allocate(12).order(ByteOrder.LITTLE_ENDIAN)
                        .put(prefix(5)).put(2.toByte()).put(0.toByte()).putInt(if(replay)1 else sent)
                        .putShort(ack.size.toShort()).array()+ack
                    val proof=mac(session,response)
                    if(badAck)proof[0]=(proof[0].toInt() xor 1).toByte()
                    enqueue(response+proof)
                }
            }
        }
        override fun readByte(timeoutMs:Int):Int=if(queue.isEmpty())-1 else queue.removeFirst()
        override fun close(){closed=true}
    }
    fun reject(peer:Peer,action:()->Unit){
        var denied=false
        try{action()}catch(_:IOException){denied=true}
        check(denied&&peer.closed)
    }
    val noBudget=Peer()
    reject(noBudget){Esp32FirmwareUsbAuth.authenticate(noBudget,credential,board,{true},timeoutMs=0)}
    check(noBudget.stage==0)
    val tooLong=Peer()
    reject(tooLong){Esp32FirmwareUsbAuth.authenticate(tooLong,credential,board,{true},timeoutMs=120001)}
    check(tooLong.stage==0)
    val peer=Peer()
    var current=true
    val session=Esp32FirmwareUsbAuth.authenticate(peer,credential,board,{current})
    check(session.admission().identity.board.contentEquals(board))
    session.admission().identity.board.fill(0)
    check(session.admission().identity.board.contentEquals(board))
    val request=ConnectorFirmwareUpdate.frame(3,1,ByteArray(0))
    check(ConnectorFirmwareUpdate.ack(session.exchange(request,1000),3,1).result==0)
    peer.replay=true
    reject(peer){session.exchange(ConnectorFirmwareUpdate.frame(3,2,ByteArray(0)),1000)}
    val wrong=Peer()
    reject(wrong){Esp32FirmwareUsbAuth.authenticate(wrong,credential,ByteArray(16){1},{true})}
    val corrupt=Peer().apply{badChallenge=true}
    reject(corrupt){Esp32FirmwareUsbAuth.authenticate(corrupt,credential,board,{true})}
    val bad=Peer()
    val channel=Esp32FirmwareUsbAuth.authenticate(bad,credential,board,{true})
    bad.badAck=true
    reject(bad){channel.exchange(request,1000)}
    val revoked=Peer()
    val revokedChannel=Esp32FirmwareUsbAuth.authenticate(revoked,credential,board,{current})
    current=false
    reject(revoked){revokedChannel.exchange(request,1000)}
}
