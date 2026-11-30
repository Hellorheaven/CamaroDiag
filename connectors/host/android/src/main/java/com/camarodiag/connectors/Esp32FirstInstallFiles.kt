package com.camarodiag.connectors

import java.io.IOException
import java.io.InputStream

/** Ordinary PlatformIO bootstrap components plus one sha256sum sidecar each.
 * No private key, signed permit or board-specific package. */
object Esp32FirstInstallFiles {
    private val names=listOf("bootloader.bin","partitions.bin","boot_app0.bin","firmware.bin")
    private val offsets=listOf(0,0x8000,0xe000,0x10000)
    private val limits=listOf(0x8000,0x1000,0x2000,Esp32FirmwareIntegrity.MAX_IMAGE_BYTES)
    data class Bundle(val capacity:Int,val images:List<Esp32FirstInstallRom.IntegrityImage>)
    fun load(open:(String)->InputStream):Bundle{
        val images=names.mapIndexed{index,name->
            val bytes=Esp32FirmwareIntegrity.readBounded(open(name),limits[index])
            val digest=Esp32FirmwareIntegrity.checksum(
                Esp32FirmwareIntegrity.readBounded(open("$name.sha256"),4096).toString(Charsets.US_ASCII),name)
            Esp32FirstInstallRom.IntegrityImage(Esp32FirstInstallPolicy.Segment(offsets[index],bytes),digest)
        }
        val boot=images.first().segment.data
        if(boot.size<24)throw IOException("Invalid bootloader header")
        val code=(boot[3].toInt() and 255) ushr 4
        if(code !in 2..4)throw IOException("Unsupported ESP32-S3 flash size")
        val capacity=1 shl (20+code)
        Esp32FirstInstallPolicy.imageLayout(capacity,images.map{it.segment})
        return Bundle(capacity,images)
    }
}
