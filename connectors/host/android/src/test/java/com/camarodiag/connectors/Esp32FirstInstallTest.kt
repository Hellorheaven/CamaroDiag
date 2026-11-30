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
