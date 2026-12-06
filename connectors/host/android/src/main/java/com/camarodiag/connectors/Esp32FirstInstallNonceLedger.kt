package com.camarodiag.connectors

import java.io.IOException
import java.nio.ByteBuffer
import java.nio.channels.FileChannel
import java.nio.file.Files
import java.nio.file.LinkOption
import java.nio.file.Path
import java.nio.file.StandardOpenOption
import java.security.MessageDigest

/** Local replay evidence. The caller provides a pre-existing app-private,
 * non-backed-up directory. Never delete a reservation, even after failure.
 * This is not a cross-device authorization authority. */
class Esp32FirstInstallNonceLedger(private val directory:Path) {
    fun consume(nonce:ByteArray):Boolean {
        if(nonce.size!=32||nonce.all{it==0.toByte()})return false
        val snapshot=nonce.copyOf()
        val name=snapshot.joinToString(""){"%02x".format(java.util.Locale.ROOT,it.toInt() and 255)}+".used"
        return try {
            if(!Files.isDirectory(directory,LinkOption.NOFOLLOW_LINKS)||
                directory.toRealPath()!=directory.toAbsolutePath().normalize())return false
            val target=directory.resolve(name)
            FileChannel.open(target,StandardOpenOption.CREATE_NEW,StandardOpenOption.WRITE,LinkOption.NOFOLLOW_LINKS).use{channel->
                val b=ByteBuffer.wrap(snapshot)
                while(b.hasRemaining())if(channel.write(b)<=0)throw IOException("Nonce write stalled")
                channel.force(true)
            }
            FileChannel.open(target,StandardOpenOption.READ,LinkOption.NOFOLLOW_LINKS).use{channel->
                if(channel.size()!=32L)return false
                val b=ByteBuffer.allocate(32)
                while(b.hasRemaining())if(channel.read(b)<=0)return false
                if(!MessageDigest.isEqual(b.array(),snapshot))return false
            }
            // Refuse flash if the filesystem cannot durably synchronize the
            // directory entry. A failed reservation remains consumed.
            FileChannel.open(directory,StandardOpenOption.READ,LinkOption.NOFOLLOW_LINKS).use{it.force(true)}
            true
        }catch(_:IOException){false}catch(_:SecurityException){false}catch(_:UnsupportedOperationException){false}
    }
}
