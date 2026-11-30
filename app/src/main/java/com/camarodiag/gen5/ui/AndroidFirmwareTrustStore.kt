package com.camarodiag.gen5.ui

import android.content.Context
import java.io.IOException
import java.nio.file.Files
import java.nio.file.LinkOption
import java.nio.file.Path
import java.security.KeyFactory
import java.security.MessageDigest
import java.security.interfaces.RSAPublicKey
import java.security.spec.X509EncodedKeySpec

/** Read-only view of independently provisioned, owner-specific, app-private trust.
 * No file picker, network, Firebase storage, fallback key or provisioning writer.
 * The factory provisioning procedure must install this directory separately.
 */
internal class AndroidFirmwareTrustStore private constructor(private val root:Path) {
    data class Trust(val board:ByteArray,val credential:ByteArray,val publisher:RSAPublicKey,val pin:ByteArray):AutoCloseable {
        override fun close(){credential.fill(0)}
    }
    private fun privateDirectory(path:Path)=Files.isDirectory(path,LinkOption.NOFOLLOW_LINKS)&&
        path.toRealPath()==path.toAbsolutePath().normalize()
    private fun read(name:String,min:Int,max:Int):ByteArray {
        if(!privateDirectory(root))throw IOException("Independent firmware provisioning unavailable")
        val path=root.resolve(name)
        if(!Files.isRegularFile(path,LinkOption.NOFOLLOW_LINKS)||path.toRealPath()!=path.toAbsolutePath().normalize())
            throw IOException("Provisioning file unavailable")
        return Files.newInputStream(path,LinkOption.NOFOLLOW_LINKS).use{stream->
            val bytes=java.io.ByteArrayOutputStream().also{out->
                val buffer=ByteArray(256)
                while(out.size()<=max){
                    val n=stream.read(buffer,0,minOf(buffer.size,max+1-out.size()))
                    if(n<=0)break
                    out.write(buffer,0,n)
                }
            }.toByteArray()
            if(bytes.size !in min..max)throw IOException("Provisioning file size invalid")
            bytes
        }
    }
    fun boards():List<String> = try{
        if(!privateDirectory(root))emptyList()
        else Files.newDirectoryStream(root,"*.key").use{entries->
            entries.asSequence().map{it.fileName.toString().removeSuffix(".key")}
                .filter{it.matches(Regex("[0-9a-f]{32}"))&&it.any{c->c!='0'}}
                .take(128).sorted().toList()
        }
    }catch(_:Exception){emptyList()}
    fun load(boardHex:String):Trust{
        if(!boardHex.matches(Regex("[0-9a-f]{32}"))||boardHex.all{it=='0'})throw IOException("Invalid board identity")
        val board=ByteArray(16){boardHex.substring(it*2,it*2+2).toInt(16).toByte()}
        val pin=read("publisher.sha256",32,32)
        val der=read("publisher.der",1,2048)
        if(pin.all{it==0.toByte()}||!MessageDigest.isEqual(pin,MessageDigest.getInstance("SHA-256").digest(der)))
            throw IOException("Publisher trust mismatch")
        val publisher=KeyFactory.getInstance("RSA").generatePublic(X509EncodedKeySpec(der)) as? RSAPublicKey
            ?:throw IOException("Invalid RSA publisher")
        if(publisher.modulus.bitLength() !in 2048..4096)throw IOException("Invalid publisher key length")
        val credential=read(boardHex+".key",32,32)
        if(credential.all{it==0.toByte()}){credential.fill(0);throw IOException("Missing board credential")}
        return Trust(board,credential,publisher,pin)
    }
    companion object {
        fun forOwner(context:Context,uid:String):AndroidFirmwareTrustStore{
            require(uid.isNotBlank())
            val account=MessageDigest.getInstance("SHA-256").digest(uid.toByteArray(Charsets.UTF_8))
                .joinToString(""){"%02x".format(java.util.Locale.ROOT,it.toInt() and 255)}
            return AndroidFirmwareTrustStore(context.noBackupFilesDir.canonicalFile.toPath()
                .resolve("firmware-trust").resolve(account))
        }
        internal fun forTest(root:Path)=AndroidFirmwareTrustStore(root)
    }
}
