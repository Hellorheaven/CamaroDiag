package com.camarodiag.gen5.data.obd

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class ReadOnlyUdsPayloadPolicyTest {
    private fun bytes(vararg values: Int) = values.map { it.toByte() }.toByteArray()

    @Test fun permitsOnlyReadOnlyUdsExchangeShapes() {
        for (request in listOf(
            bytes(0x10, 0x01),
            bytes(0x3E, 0x00),
            bytes(0x3E, 0x80),
            bytes(0x1A, 0x90),
            bytes(0x22, 0xF1, 0x90),
            bytes(0x19, 0x02, 0xFF),
            bytes(0x23, 0x24, 0x00, 0x00, 0x10, 0x00, 0x00, 0x20)
        )) assertTrue(request.joinToString("") { "%02X".format(it.toInt() and 255) },
            ReadOnlyUdsPayloadPolicy.allowsExchange(request))
    }

    @Test fun rejectsEveryStateChangingOrAmbiguousServiceFromGenericExchange() {
        for (request in listOf(
            bytes(0x10, 0x02), bytes(0x10, 0x03), bytes(0x11, 0x01), bytes(0x14, 0xFF, 0xFF, 0xFF),
            bytes(0x27, 0x01), bytes(0x28, 0x01, 0x03),
            bytes(0x2E, 0x12, 0x34, 0x56), bytes(0x2F, 0x12, 0x34, 0x03),
            bytes(0x31, 0x01, 0x12, 0x34), bytes(0x34, 0x00, 0x44),
            bytes(0x36, 0x01, 0x00), bytes(0x37), bytes(0x3B, 0x01, 0x00),
            bytes(0x3D, 0x24, 0x00, 0x10, 0x00, 0x20), bytes(0x85, 0x01),
            byteArrayOf()
        )) assertFalse(ReadOnlyUdsPayloadPolicy.allowsExchange(request))
    }

    @Test fun sendOnlyIsRestrictedToSuppressedTesterPresent() {
        assertTrue(ReadOnlyUdsPayloadPolicy.allowsSendOnly(bytes(0x3E, 0x80)))
        for (request in listOf(
            bytes(0x3E, 0x00), bytes(0x2E, 0x12, 0x34, 0x56),
            bytes(0x3B, 0x01, 0x00), bytes(0x36, 0x01, 0xAA), byteArrayOf()
        )) assertFalse(ReadOnlyUdsPayloadPolicy.allowsSendOnly(request))
    }

    @Test fun readMemoryShapeMustMatchDeclaredAddressAndLengthWidths() {
        assertTrue(ReadOnlyUdsPayloadPolicy.allowsExchange(bytes(0x23, 0x24, 0, 0, 0x10, 0, 0, 0x20)))
        assertFalse(ReadOnlyUdsPayloadPolicy.allowsExchange(bytes(0x23, 0x24, 0, 0x10)))
        assertFalse(ReadOnlyUdsPayloadPolicy.allowsExchange(bytes(0x23, 0xF4, 0, 0, 0x10, 0, 0x20)))
    }

    @Test fun unscopedTransportsRejectMemoryReadsButScopedJ2534PolicyCanAdmitTheirShape() {
        val memoryRead = bytes(0x23, 0x24, 0, 0, 0x10, 0, 0, 0x20)
        assertTrue(ReadOnlyUdsPayloadPolicy.allowsExchange(memoryRead))
        assertFalse(ReadOnlyUdsPayloadPolicy.allowsUnscopedExchange(memoryRead))
        assertTrue(ReadOnlyUdsPayloadPolicy.allowsUnscopedExchange(bytes(0x22, 0xF1, 0x90)))
        assertTrue(ReadOnlyUdsPayloadPolicy.allowsUnscopedExchange(bytes(0x19, 0x02, 0xFF)))
    }

    @Test fun readMemoryAcceptsEverySupportedAddressAndSizeWidthCombination() {
        for (addressWidth in 1..4) {
            for (sizeWidth in 1..4) {
                val format = (sizeWidth shl 4) or addressWidth
                val request = ByteArray(2 + addressWidth + sizeWidth)
                request[0] = 0x23
                request[1] = format.toByte()
                assertTrue(
                    "ALFID=%02X length=%d".format(format, request.size),
                    ReadOnlyUdsPayloadPolicy.allowsExchange(request)
                )
                assertFalse(
                    "Unscoped ALFID=%02X must remain denied".format(format),
                    ReadOnlyUdsPayloadPolicy.allowsUnscopedExchange(request)
                )
            }
        }
    }

    @Test fun readMemoryRejectsZeroOversizedTruncatedAndTrailingAlfidShapes() {
        for (format in listOf(0x00, 0x01, 0x10, 0x05, 0x50, 0x51)) {
            val width = (format ushr 4) + (format and 0x0F)
            val request = ByteArray(2 + width)
            request[0] = 0x23
            request[1] = format.toByte()
            assertFalse(
                "Invalid ALFID=%02X".format(format),
                ReadOnlyUdsPayloadPolicy.allowsExchange(request)
            )
        }
        assertFalse(ReadOnlyUdsPayloadPolicy.allowsExchange(bytes(0x23, 0x11)))
        assertFalse(ReadOnlyUdsPayloadPolicy.allowsExchange(bytes(0x23, 0x11, 0x01)))
        assertFalse(ReadOnlyUdsPayloadPolicy.allowsExchange(bytes(0x23, 0x11, 0x01, 0x01, 0x00)))
    }
}
