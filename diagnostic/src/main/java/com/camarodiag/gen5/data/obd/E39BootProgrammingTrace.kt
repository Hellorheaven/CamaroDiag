package com.camarodiag.gen5.data.obd

/**
 * Passive analysis of captured GM programming envelopes, derived from the
 * separately fingerprinted boot program for reference OS 12648907.
 * The application OS and boot program have different 34/36 behavior.
 * A one-byte acknowledgement is not proof of persistence; no programming command is built.
 */
object E39BootProgrammingTrace {
    enum class Stage { DOWNLOAD_REQUEST, TRANSFER }
    enum class NumericDestination { BOOT_BUFFER_BASE, CALIBRATION_FILE_POSITION, OTHER }
    data class Observation internal constructor(
        val stage: Stage,
        val requestBytes: Int,
        val numericDestination: NumericDestination?,
        val dataBytes: Int?,
        val overlappingEditorNumbers: List<Int>,
        val fullyCoveredEditorNumbers: List<Int>
    ) {
        val bootIdentityVerified get() = false
        val physicalDestinationVerified get() = false
        val parameterSemanticsVerified get() = false
        val persistenceVerified get() = false
        val permitsTransmission get() = false
        val permitsWriting get() = false
    }

    // Same OEM local identifier in the application and boot program.
    // The part number is not an OS identifier or proof of active boot mode.
    data class BootPartObservation internal constructor(val partNumber:Long) {
        val matchesReference get() = partNumber==REFERENCE_BOOT_PART
        val bootStateVerified get() = false
        val permitsWriting get() = false
    }
    const val REFERENCE_BOOT_PART = 12632286L
    fun bootPartRequest():ByteArray = byteArrayOf(0x1A,0xC0.toByte())
    fun matchesBootPartRequest(p:ByteArray):Boolean = p.contentEquals(bootPartRequest())

    internal fun bootPart(q:List<Int>,r:List<Int>):BootPartObservation? {
        if(q!=listOf(0x1A,0xC0)||!valid(r)||r.size!=6||r.take(2)!=listOf(0x5A,0xC0))return null
        val n=r.drop(2).fold(0L){value,byte -> (value shl 8) or byte.toLong()}
        return if(n==0L||n==0xFFFFFFFFL)null else BootPartObservation(n)
    }

    private fun valid(p:List<Int>) = p.size in 1..4095 && p.all { it in 0..255 }

    // Only the known application entry envelope and the legacy boot
    // transfer header shape are recognized. No generic UDS ALFI parser.
    internal fun requestStage(p:List<Int>):Stage? {
        if(!valid(p))return null
        return when(p[0]) {
            0x34 -> Stage.DOWNLOAD_REQUEST.takeIf { p.size==5 }
            0x36 -> Stage.TRANSFER.takeIf {
                p.size>=7 && numericStart(p)+p.size-7<=0xFFFFFFFFL
            }
            else -> null
        }
    }

    private fun numericStart(p:List<Int>):Long =
        p.subList(2,6).fold(0L){value,byte -> (value shl 8) or byte.toLong()}

    internal fun observe(q:List<Int>,r:List<Int>):Observation? {
        val stage=requestStage(q) ?: return null
        if(r!=listOf(q[0]+0x40))return null // not ISO 14229 block-counter ACK
        if(stage==Stage.DOWNLOAD_REQUEST)
            return Observation(stage,q.size,null,null,emptyList(),emptyList())
        val start=numericStart(q)
        val count=q.size-6
        val end=start+count // exclusive; unsigned arithmetic already checked
        val overlap=E39CalibrationReadTrace.referenceFields().filter {
            start<it.address.toLong()+it.width && end>it.address
        }
        val covered=overlap.filter { start<=it.address && end>=it.address.toLong()+it.width }
        val region=when {
            start==0x40006000L -> NumericDestination.BOOT_BUFFER_BASE
            (start>=0x28000L && end<=0x38000L) ||
                (start>=0x38000L && end<=0x80000L) -> NumericDestination.CALIBRATION_FILE_POSITION
            else -> NumericDestination.OTHER
        }
        // Numeric overlap with a BIN does not identify a target on either
        // controller. A transfer could contain a temporary utility instead.
        return Observation(stage,q.size,region,count,overlap.map{it.editorNumber},
            covered.map{it.editorNumber})
    }
}
