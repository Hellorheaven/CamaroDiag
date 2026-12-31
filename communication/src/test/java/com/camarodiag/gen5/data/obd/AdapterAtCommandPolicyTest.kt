package com.camarodiag.gen5.data.obd

import org.junit.Assert.assertEquals
import org.junit.Assert.assertThrows
import org.junit.Test

class AdapterAtCommandPolicyTest {
    @Test fun acceptsSingleLineAdapterConfigurationCommands() {
        assertEquals("ATZ", AdapterAtCommandPolicy.validate("atz"))
        assertEquals("ATSH 7E0", AdapterAtCommandPolicy.validate("  atsh 7e0  "))
        assertEquals("ATSP6", AdapterAtCommandPolicy.validate("ATSP6"))
        assertEquals("AT@1", AdapterAtCommandPolicy.validate("AT@1"))
    }

    @Test fun rejectsEcuPayloadsSoThePublicAdapterHelperCannotBypassTypedPolicies() {
        for (payload in listOf("010C", "04", "0801", "22F190", "2E1234FF", "3B01FF")) {
            assertThrows(IllegalArgumentException::class.java) {
                AdapterAtCommandPolicy.validate(payload)
            }
        }
    }

    @Test fun rejectsMultilineInjectionAndMalformedAdapterCommands() {
        for (payload in listOf("", "AT", "ATZ\n04", "ATZ\r04", "ATZ>04", "ATZ;04", "ATZ|04", "AT\\04", "AT\u0000Z", "AT" + "X".repeat(70))) {
            assertThrows(IllegalArgumentException::class.java) {
                AdapterAtCommandPolicy.validate(payload)
            }
        }
    }
}
