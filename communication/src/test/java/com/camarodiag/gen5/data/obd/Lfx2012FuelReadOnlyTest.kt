package com.camarodiag.gen5.data.obd

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Test

class Lfx2012FuelReadOnlyTest {
    @Test fun targetProfileRejectsContradictoryVinYearAndNonCamaro() {
        val vin = "2G1FA1XX0C0000001"
        org.junit.Assert.assertTrue(Lfx2012FuelReadOnly.isTargetProfile(2012, "LFX", vin))
        org.junit.Assert.assertTrue(Lfx2012FuelReadOnly.isTargetProfile(2012, "lfx", " " + vin.lowercase() + " "))
        org.junit.Assert.assertFalse(Lfx2012FuelReadOnly.isTargetProfile(2012, "LFX", vin.replace('C', 'D')))
        org.junit.Assert.assertFalse(Lfx2012FuelReadOnly.isTargetProfile(2012, "LFX", "WF0TK3SS7PMA00001"))
        org.junit.Assert.assertFalse(Lfx2012FuelReadOnly.isTargetProfile(2013, "LFX", vin))
        org.junit.Assert.assertFalse(Lfx2012FuelReadOnly.isTargetProfile(2012, "LS3", vin))
        org.junit.Assert.assertFalse(Lfx2012FuelReadOnly.isTargetProfile(2012, "LFX", null))
    }

    @Test fun fuelSurveyChannelNeverFallsBackFromUnqualifiedBridgeOrSimulation() {
        fun admitted(simulated: Boolean = false, demo: Boolean = false, bridge: Boolean = true,
            elm: Boolean = true, standard: Boolean = true, tx: Int? = 0x7E0, rx: Int? = 0x7E8,
            protocol: Int? = 33) = Lfx2012FuelReadOnly.admitsPhysicalChannel(simulated, demo,
            bridge, elm, standard, tx, rx, protocol)
        org.junit.Assert.assertTrue(admitted())
        org.junit.Assert.assertTrue(admitted(tx = 0x18DA10F1, rx = 0x18DAF110, protocol = 34))
        org.junit.Assert.assertFalse(admitted(tx = 0x7E2, rx = 0x7EA))
        org.junit.Assert.assertFalse(admitted(standard = false))
        org.junit.Assert.assertFalse(admitted(tx = null))
        org.junit.Assert.assertFalse(admitted(simulated = true))
        org.junit.Assert.assertFalse(admitted(demo = true))
        org.junit.Assert.assertTrue(admitted(bridge = false, standard = false, tx = null))
        org.junit.Assert.assertFalse(admitted(bridge = false, elm = false))
    }

    private val pids = Lfx2012FuelReadOnly.PIDS
    private fun responses(): Map<Int, String?> =
        pids.associateWith { "41%02X80".format(it) }

    @Test fun reportedEthanolAndBothBankTrimsAreReadOnlyEcuValues() {
        val survey = Lfx2012FuelReadOnly.Survey(
            Lfx2012FuelReadOnly.Source.J2534, pids.toSet(), responses()
        )
        val raw = mapOf(
            0x52 to intArrayOf(255),
            0x06 to intArrayOf(128),
            0x07 to intArrayOf(64),
            0x08 to intArrayOf(0),
            0x09 to intArrayOf(255)
        )
        val snapshot = Lfx2012FuelReadOnly.inspect(survey, raw, 1795320000000L)
        assertEquals(100.0, snapshot.ethanolPercent!!, 0.00001)
        assertEquals(0.0, snapshot.reading(0x06).percent!!, 0.00001)
        assertEquals(-50.0, snapshot.reading(0x07).percent!!, 0.00001)
        assertEquals(-100.0, snapshot.reading(0x08).percent!!, 0.00001)
        assertEquals(99.21875, snapshot.reading(0x09).percent!!, 0.00001)
        assertFalse(snapshot.flexFuelCalibratedOrSensorVerified)
    }

    @Test fun unsupportedAndMissingValuesNeverBecomeAnInventedZeroPercent() {
        val supported = setOf(0x06, 0x52)
        val responses = pids.associateWith { if (it in supported) "ok" else null }
        val survey = Lfx2012FuelReadOnly.Survey(
            Lfx2012FuelReadOnly.Source.ELM, supported, responses
        )
        val raw = pids.associateWith { pid -> when (pid) {
            0x06 -> intArrayOf(128)
            0x52 -> null
            else -> null
        } }
        val snapshot = Lfx2012FuelReadOnly.inspect(survey, raw, 1L)
        assertNull(snapshot.ethanolPercent)
        assertEquals(Lfx2012FuelReadOnly.Availability.NO_VALID_RESPONSE,
            snapshot.reading(0x52).availability)
        assertEquals(Lfx2012FuelReadOnly.Availability.UNSUPPORTED,
            snapshot.reading(0x07).availability)
        assertEquals(0.0, snapshot.reading(0x06).percent!!, 0.000001)
        assertEquals(0L, snapshot.reading(0x06).raw!!.toLong() - 128L)
    }

    @Test fun unansweredSupportPageLeavesEthanolUnknownAndPreservesKnownTrims() {
        val supported = setOf(0x06)
        val survey = Lfx2012FuelReadOnly.Survey(
            Lfx2012FuelReadOnly.Source.ELM, supported,
            pids.associateWith { if (it == 0x06) "410680" else null }, firstUnresolvedPid = 0x41
        )
        val readings = Lfx2012FuelReadOnly.inspect(
            survey, pids.associateWith { if (it == 0x06) intArrayOf(128) else null }, 1L
        )
        assertEquals(Lfx2012FuelReadOnly.Availability.NO_VALID_RESPONSE, readings.reading(0x52).availability)
        assertEquals(Lfx2012FuelReadOnly.Availability.UNSUPPORTED, readings.reading(0x07).availability)
        assertEquals(0.0, readings.reading(0x06).percent!!, 0.0)
    }

    @Test fun unavailableReadingCannotCarryAPercentageOrRawByteIntoHistory() {
        for (status in listOf(Lfx2012FuelReadOnly.Availability.UNSUPPORTED,
            Lfx2012FuelReadOnly.Availability.NO_VALID_RESPONSE)) {
            assertThrows(IllegalArgumentException::class.java) {
                Lfx2012FuelReadOnly.Reading(0x52, status, percent = 0.0)
            }
            assertThrows(IllegalArgumentException::class.java) {
                Lfx2012FuelReadOnly.Reading(0x52, status, raw = 0)
            }
        }
    }

    @Test fun verifiedSurveyPublishesOnlyValidatedBytesAndKeepsPrimaryIdentity() {
        val vin = "1G1FA1RXXR0123456"
        val survey = Lfx2012FuelReadOnly.Survey(
            Lfx2012FuelReadOnly.Source.ELM, pids.toSet(), responses(),
            verifiedVin = vin, verifiedResponder = "7E8",
            verifiedBytes = mapOf(0x52 to 0, 0x06 to 128)
        )
        val snapshot = Lfx2012FuelReadOnly.inspectVerified(survey, vin, 1L)
        assertEquals(vin, snapshot.verifiedVin)
        assertEquals("7E8", snapshot.verifiedResponder)
        assertEquals(0.0, snapshot.ethanolPercent!!, 0.0)
        assertEquals(0.0, snapshot.reading(0x06).percent!!, 0.0)
        assertEquals(Lfx2012FuelReadOnly.Availability.NO_VALID_RESPONSE, snapshot.reading(0x07).availability)
        assertFalse(snapshot.flexFuelCalibratedOrSensorVerified)
        assertThrows(IllegalArgumentException::class.java) {
            Lfx2012FuelReadOnly.inspectVerified(survey, "2G1FA1RXXR0123456", 1L)
        }
        assertThrows(IllegalArgumentException::class.java) {
            Lfx2012FuelReadOnly.inspectVerified(survey.copy(verifiedVin = null, verifiedResponder = null,
                verifiedBytes = emptyMap()), vin, 1L)
        }
        assertThrows(IllegalArgumentException::class.java) {
            survey.copy(verifiedBytes = mapOf(0x52 to 256))
        }
        assertThrows(IllegalArgumentException::class.java) {
            survey.copy(verifiedResponder = "7EB")
        }
    }

    @Test fun fuelHistoryCannotMixVerifiedVinOrResponderAndRestartsOnNewSource() {
        val vin = "1G1FA1RXXR0123456"
        val survey = Lfx2012FuelReadOnly.Survey(
            Lfx2012FuelReadOnly.Source.ELM, pids.toSet(), responses(),
            verifiedVin = vin, verifiedResponder = "7E8", verifiedBytes = mapOf(0x52 to 128)
        )
        val first = Lfx2012FuelReadOnly.inspectVerified(survey, vin, 100L)
        val second = Lfx2012FuelReadOnly.inspectVerified(survey.copy(verifiedResponder = "18DAF110"), vin, 200L)
        val identity = Lfx2012FuelSessionHistory.SessionIdentity(vin, "session", first.source, "7E8")
        val window = Lfx2012FuelHistoryWindow()
        assertEquals(1, window.append(identity, first).count)
        assertThrows(IllegalArgumentException::class.java) { window.append(identity, second) }
        assertThrows(IllegalArgumentException::class.java) {
            window.append(identity.copy(vin = "2G1FA1RXXR0123456"), first)
        }
        assertEquals(1, window.append(identity.copy(responder = "18DAF110"), second).count)
        assertEquals("18DAF110", window.copySamples().single().identity.responder)
        val csv = java.io.StringWriter()
        Lfx2012FuelHistoryCsv.export(window.copySamples(), csv)
        assertTrue(csv.toString().startsWith("vin,session_id,source,utc_millis,verified_responder,"))
        assertTrue(csv.toString().contains(",18DAF110,52,REPORTED,"))
    }

    @Test fun fuelTypeIsAnIndependentPhysicalEnumerationNotAnActivationFlag() {
        val vin = "2G1FA1E3XC0000001"
        val pid = Lfx2012FuelReadOnly.FUEL_TYPE
        val base = Lfx2012FuelReadOnly.Survey(
            Lfx2012FuelReadOnly.Source.ELM, pids.toSet() + pid, responses(),
            verifiedVin = vin, verifiedResponder = "7E8", fuelTypeRequested = true)
        for ((raw, mnemonic) in listOf(0 to "NONE", 1 to "GAS", 3 to "ETH",
            9 to "BI_GAS", 11 to "BI_ETH", 23 to "BI_DSL", 255 to null)) {
            val snapshot = Lfx2012FuelReadOnly.inspectVerified(base.copy(
                fuelTypeResponse = "7E8034151%02X".format(raw), verifiedFuelTypeByte = raw),vin,1L)
            assertEquals(Lfx2012FuelReadOnly.Availability.REPORTED,snapshot.fuelType?.availability)
            assertEquals(raw,snapshot.fuelType?.raw)
            assertEquals(mnemonic,snapshot.fuelType?.mnemonic)
            assertNull(snapshot.ethanolPercent)
            assertFalse(snapshot.flexFuelCalibratedOrSensorVerified)
            val sample = Lfx2012FuelSessionHistory.Sample(
                Lfx2012FuelSessionHistory.SessionIdentity(vin, "session", snapshot.source, "7E8"),snapshot)
            val csv = java.io.StringWriter()
            Lfx2012FuelHistoryCsv.export(listOf(sample),csv)
            assertTrue(csv.toString().contains(",51,REPORTED,,$raw\n"))
        }
        assertEquals(Lfx2012FuelReadOnly.Availability.NO_VALID_RESPONSE,
            Lfx2012FuelReadOnly.inspectVerified(base,vin,1L).fuelType?.availability)
        val unsupported = base.copy(supportedPids = pids.toSet())
        assertEquals(Lfx2012FuelReadOnly.Availability.UNSUPPORTED,
            Lfx2012FuelReadOnly.inspectVerified(unsupported,vin,1L).fuelType?.availability)
        assertEquals(Lfx2012FuelReadOnly.Availability.NO_VALID_RESPONSE,
            Lfx2012FuelReadOnly.inspectVerified(unsupported.copy(firstUnresolvedPid = 0x41),vin,1L)
                .fuelType?.availability)
        assertThrows(IllegalArgumentException::class.java) {
            base.copy(verifiedFuelTypeByte = 3)
        }
    }

    @Test fun flexFuelSignalRequiresEthanolOrAnEthanolCapableFuelType() {
        val vin = "2G1FA1E3XC0000001"
        val trimOnly = Lfx2012FuelReadOnly.Snapshot(
            Lfx2012FuelReadOnly.Source.ELM, 1L,
            pids.map { pid -> if (pid == 0x06) Lfx2012FuelReadOnly.Reading(
                pid, Lfx2012FuelReadOnly.Availability.REPORTED, 0.0, 128)
                else Lfx2012FuelReadOnly.Reading(pid, Lfx2012FuelReadOnly.Availability.UNSUPPORTED) },
            vin, "7E8")
        assertTrue(trimOnly.hasReportedFuelData)
        assertFalse(trimOnly.hasReportedFlexFuelSignal)

        val ethanolZero = trimOnly.copy(readings = pids.map { pid -> if (pid == 0x52)
            Lfx2012FuelReadOnly.Reading(pid, Lfx2012FuelReadOnly.Availability.REPORTED, 0.0, 0)
            else trimOnly.reading(pid) })
        assertTrue(ethanolZero.hasReportedFlexFuelSignal)

        val recognizedFuelType = trimOnly.copy(fuelType =
            Lfx2012FuelReadOnly.FuelTypeReading(Lfx2012FuelReadOnly.Availability.REPORTED, 3))
        assertTrue(recognizedFuelType.hasReportedFlexFuelSignal)
        val gasolineOnly = trimOnly.copy(fuelType =
            Lfx2012FuelReadOnly.FuelTypeReading(Lfx2012FuelReadOnly.Availability.REPORTED, 1))
        assertFalse(gasolineOnly.hasReportedFlexFuelSignal)
        val methanolOnly = trimOnly.copy(fuelType =
            Lfx2012FuelReadOnly.FuelTypeReading(Lfx2012FuelReadOnly.Availability.REPORTED, 2))
        assertFalse(methanolOnly.hasReportedFlexFuelSignal)
        val bioEthanol = trimOnly.copy(fuelType =
            Lfx2012FuelReadOnly.FuelTypeReading(Lfx2012FuelReadOnly.Availability.REPORTED, 11))
        assertTrue(bioEthanol.hasReportedFlexFuelSignal)
        val hybridEthanol = trimOnly.copy(fuelType =
            Lfx2012FuelReadOnly.FuelTypeReading(Lfx2012FuelReadOnly.Availability.REPORTED, 18))
        assertTrue(hybridEthanol.hasReportedFlexFuelSignal)
        val noFuelType = trimOnly.copy(fuelType =
            Lfx2012FuelReadOnly.FuelTypeReading(Lfx2012FuelReadOnly.Availability.REPORTED, 0))
        assertFalse(noFuelType.hasReportedFlexFuelSignal)
    }

    @Test fun explicitZeroEthanolIsDifferentFromUnsupportedEthanol() {
        val p = setOf(0x52)
        val survey = Lfx2012FuelReadOnly.Survey(
            Lfx2012FuelReadOnly.Source.J2534,
            p, pids.associateWith { if (it == 0x52) "415200" else null }
        )
        val zero = Lfx2012FuelReadOnly.inspect(
            survey, pids.associateWith { if (it == 0x52) intArrayOf(0) else null }, 1L
        )
        assertEquals(0.0, zero.ethanolPercent!!, 0.0)
        assertEquals(Lfx2012FuelReadOnly.Availability.REPORTED,
            zero.reading(0x52).availability)
        assertFalse(zero.flexFuelCalibratedOrSensorVerified)
    }

    @Test fun badSupportedPidPayloadIsUnavailableNotAnEthanolMeasurement() {
        val pids = Lfx2012FuelReadOnly.PIDS
        val support = pids.toSet()
        val survey = Lfx2012FuelReadOnly.Survey(
            Lfx2012FuelReadOnly.Source.ELM, support, responses()
        )
        for (bad in listOf(intArrayOf(), intArrayOf(-1), intArrayOf(256),
            intArrayOf(0, 0), intArrayOf(0x41, 0x52, 0x00))) {
            val raw = pids.associateWith { pid -> if (pid == 0x52) bad else intArrayOf(128) }
            val snapshot = Lfx2012FuelReadOnly.inspect(survey, raw, 1L)
            assertNull(snapshot.ethanolPercent)
            assertEquals(Lfx2012FuelReadOnly.Availability.NO_VALID_RESPONSE,
                snapshot.reading(0x52).availability)
            assertEquals(0.0, snapshot.reading(0x06).percent!!, 0.00001)
        }
    }

    @Test fun incompleteAndForgedSurveysAreRejectedBeforeDisplay() {
        assertTrue(runCatching { Lfx2012FuelReadOnly.Survey(
            Lfx2012FuelReadOnly.Source.J2534, emptySet(), mapOf(0x52 to "415200")
        ) }.isFailure)
        assertTrue(runCatching { Lfx2012FuelReadOnly.Survey(
            Lfx2012FuelReadOnly.Source.ELM,
            emptySet(), pids.associateWith { if (it == 0x52) "415200" else null }
        ) }.isFailure)
        val survey = Lfx2012FuelReadOnly.Survey(
            Lfx2012FuelReadOnly.Source.ELM, pids.toSet(), responses()
        )
        assertTrue(runCatching { Lfx2012FuelReadOnly.inspect(
            survey, mapOf(0x52 to intArrayOf(0)), 1L
        ) }.isFailure)
        assertTrue(runCatching { Lfx2012FuelReadOnly.inspect(
            survey, pids.associateWith { intArrayOf(0) }, 0L
        ) }.isFailure)
    }
    @Test fun missingPhysicalReplyCannotBePromotedFromUntrustedDecodedBytes() {
        val survey = Lfx2012FuelReadOnly.Survey(
            Lfx2012FuelReadOnly.Source.ELM,
            pids.toSet(),
            pids.associateWith { pid -> if (pid == 0x52) null else "reported" }
        )
        val decoded = pids.associateWith { intArrayOf(128) }
        val snapshot = Lfx2012FuelReadOnly.inspect(survey, decoded, 1L)
        assertNull(snapshot.ethanolPercent)
        assertEquals(
            Lfx2012FuelReadOnly.Availability.NO_VALID_RESPONSE,
            snapshot.reading(Lfx2012FuelReadOnly.ETHANOL).availability
        )
        assertEquals(
            Lfx2012FuelReadOnly.Availability.REPORTED,
            snapshot.reading(Lfx2012FuelReadOnly.STFT_BANK_1).availability
        )
    }

    @Test fun blankPhysicalReplyIsNotAnObservedPidValue() {
        val survey = Lfx2012FuelReadOnly.Survey(
            Lfx2012FuelReadOnly.Source.J2534,
            pids.toSet(),
            pids.associateWith { pid -> if (pid == 0x52) "   " else "reported" }
        )
        val raw = pids.associateWith { intArrayOf(255) }
        val snapshot = Lfx2012FuelReadOnly.inspect(survey, raw, 1L)
        assertNull(snapshot.ethanolPercent)
        assertEquals(
            Lfx2012FuelReadOnly.Availability.NO_VALID_RESPONSE,
            snapshot.reading(Lfx2012FuelReadOnly.ETHANOL).availability
        )
    }


    @Test fun allRawFuelBytesDecodeConsistentlyAndRejectForgedPercentages(){
        for(pid in Lfx2012FuelReadOnly.PIDS)for(raw in 0..255){
            val expected=if(pid==Lfx2012FuelReadOnly.ETHANOL)raw*100.0/255.0 else raw*100.0/128.0-100.0
            val row=Lfx2012FuelReadOnly.Reading(pid,Lfx2012FuelReadOnly.Availability.REPORTED,expected,raw)
            assertEquals(expected,requireNotNull(row.percent),0.0)
            for(invalid in listOf(expected+0.01,Double.NaN,Double.POSITIVE_INFINITY)){
                assertThrows(IllegalArgumentException::class.java){
                    Lfx2012FuelReadOnly.Reading(pid,Lfx2012FuelReadOnly.Availability.REPORTED,invalid,raw)
                }
            }
        }
        assertThrows(IllegalArgumentException::class.java){
            Lfx2012FuelReadOnly.Reading(0x52,Lfx2012FuelReadOnly.Availability.REPORTED,-10.0,0)
        }
    }
}
