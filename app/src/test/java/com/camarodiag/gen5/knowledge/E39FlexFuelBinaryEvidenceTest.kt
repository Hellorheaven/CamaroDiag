package com.camarodiag.gen5.knowledge

import org.junit.Assert.*
import org.junit.Test

class E39FlexFuelBinaryEvidenceTest {
    private val reader = E39FlexFuelBinaryEvidence
    private fun fixture(): ByteArray = ByteArray(reader.SIZE).apply {
        // Six coherent source-file identifiers from the observed 2012 LFX
        // B layout. These are not verified ECU memory addresses.
        "12639121".toByteArray().copyInto(this, 0x20010)
        "12649183".toByteArray().copyInto(this, 0x24010)
        "12645286".toByteArray().copyInto(this, 0x27810)
        "12655337".toByteArray().copyInto(this, 0x28010)
        "12650588".toByteArray().copyInto(this, 0x38010)
        // OS text is independently observed in all three 2012 LFX ECM BINs.
        "12648907".toByteArray().copyInto(this, 0xCB010)
        byteArrayOf(0, 0x0c, 0xcc.toByte(), 0xcd.toByte(),
            0, 0x29, 0x99.toByte(), 0x9a.toByte()).copyInto(this, 0x48310)
        byteArrayOf(5, 0x1e, 2, 0xd0.toByte()).copyInto(this, 0x4831c)
    }
    @Test fun crossOsAnchorMatchingUsesTargetFileOffsetsAndRejectsMissingDiagnostic() {
        val reference = fixture()
        val start = 0x48310
        val length = 26
        for (i in 1..64) {
            reference[start - i] = (i + 1).toByte()
            reference[start + length + i - 1] = (i + 101).toByte()
            reference[0x29B3E - i] = (i + 31).toByte()
            reference[0x29B3E + i] = (i + 91).toByte()
        }
        val destination = 0x49000
        val target = ByteArray(reader.SIZE).apply {
            "12655008".toByteArray().copyInto(this, 0xCB010)
            "12655334".toByteArray().copyInto(this, 0x28010)
            "12656648".toByteArray().copyInto(this, 0x38010)
            reference.copyInto(this, destination - 64, start - 64, start + length + 64)
        }
        val short = target.copyOfRange(reader.CANDIDATE_MISSING_PREFIX, target.size)
        val report = requireNotNull(reader.compareCrossOsAnchors(short, reference))
        assertEquals(12655008L, report.candidateOs)
        assertFalse(report.referenceIsFirst)
        assertEquals(6, report.matchedFieldCount)
        val engine = report.windows.first()
        assertEquals(listOf(1, 1, 1), engine.matchCounts)
        assertEquals(destination - reader.CANDIDATE_MISSING_PREFIX, engine.candidateWindowOffset)
        assertEquals(26, engine.equalWindowBytes)
        assertEquals(14, engine.fields.sumOf { it.equalBytes })
        assertNull(report.windows.last().candidateWindowOffset)
        assertFalse(report.executionAuthorized)
        assertFalse(report.semanticIdentityVerified)

        // Duplicate an entire anchor window: even identical values are now ambiguous.
        reference.copyInto(target, 0x4A000 - 64, start - 64, start + length + 64)
        val ambiguous = requireNotNull(reader.compareCrossOsAnchors(reference, target))
        assertEquals(listOf(2, 2, 2), ambiguous.windows.first().matchCounts)
        assertEquals(0, ambiguous.matchedFieldCount)
        // Mismatched EngineDiag/Engine pair is not an admitted target signature.
        "12655333".toByteArray().copyInto(target, 0x28010)
        assertNull(reader.compareCrossOsAnchors(reference, target))
    }

    @Test fun decodesSevenParameters() {
        val b = fixture()
        val s = requireNotNull(reader.inspect(b, reader.OS, "E39"))
        assertEquals(E39FlexFuelBinaryEvidence.State.DISABLED, s.activation)
        assertEquals(E39FlexFuelBinaryEvidence.Sensor.VIRTUAL, s.sensor)
        assertEquals(E39FlexFuelBinaryEvidence.State.DISABLED, s.diagnostic)
        assertEquals(90.0, s.defaultFrequencyHz, 0.0)
        assertEquals(2.0, s.compositionThresholdPercent, 0.002)
        assertEquals(0.20, s.delayVolumeLiters, 0.000001)
        assertEquals(0.65, s.transitionVolumeLiters, 0.000001)
    }
    @Test fun acceptsSecondObserved2012CalibrationSetWithoutGrantingWrite() {
        val alternate = fixture().apply {
            "12639126".toByteArray().copyInto(this, 0x27810)
            "12649180".toByteArray().copyInto(this, 0x28010)
            "12650587".toByteArray().copyInto(this, 0x38010)
        }
        val original = reader.inspect(alternate, reader.OS, "E39")
        assertNotNull(original)
        assertFalse(requireNotNull(reader.inspectCandidateLayout(alternate)).executionAuthorized)
        assertEquals(90.0, requireNotNull(original).defaultFrequencyHz, 0.0)
        val candidate = alternate.copyOf().apply { this[0x48329] = 1 }
        val comparison = requireNotNull(reader.compareCandidateLayout(alternate, candidate))
        assertEquals(1, comparison.parameterChanges.size)
        assertFalse(comparison.executionAuthorized)
        assertFalse(comparison.checksumVerified)
        val short = alternate.copyOfRange(reader.CANDIDATE_MISSING_PREFIX, alternate.size)
        assertNotNull(reader.inspectCandidateLayout(short))
        assertNull(reader.compareCandidateLayout(alternate, short))
        val mismatched = alternate.copyOf().apply {
            "12650588".toByteArray().copyInto(this, 0x38010)
        }
        assertNull(reader.inspectCandidateLayout(mismatched))
        assertNull(reader.inspect(mismatched, reader.OS, "E39"))
    }

    @Test fun rejects2012SegmentPairsWithoutIndependentOsMarker() {
        val stock = fixture()
        val alternate = fixture().apply {
            "12639126".toByteArray().copyInto(this, 0x27810)
            "12649180".toByteArray().copyInto(this, 0x28010)
            "12650587".toByteArray().copyInto(this, 0x38010)
        }
        for (sample in listOf(stock, alternate)) {
            val damaged = sample.copyOf().apply {
                "12655008".toByteArray().copyInto(this, 0xCB010)
            }
            assertNull(reader.inspect(damaged, reader.OS, "E39"))
            assertNull(reader.inspectCandidateLayout(damaged))
            assertNull(reader.compareCandidateLayout(sample, damaged))
            assertNull(reader.compareCandidateLayout(damaged, sample))
            assertFalse(reader.additiveChecksumsValid(damaged, reader.OS, "E39"))

            val short = sample.copyOfRange(reader.CANDIDATE_MISSING_PREFIX, sample.size)
            val shortDamaged = short.copyOf().apply {
                this[0xCB010 - reader.CANDIDATE_MISSING_PREFIX] = 0
            }
            assertNotNull(reader.inspectCandidateLayout(short))
            assertNull(reader.inspectCandidateLayout(shortDamaged))
            assertNull(reader.compareCandidateLayout(short, shortDamaged))
        }
    }

    @Test fun rejectsMixedOrMissingSegmentMarkersEvenWhenEngineAndOsMatch() {
        val knownB = fixture()
        val knownA = fixture().apply {
            "12639126".toByteArray().copyInto(this, 0x27810)
            "12649180".toByteArray().copyInto(this, 0x28010)
            "12650587".toByteArray().copyInto(this, 0x38010)
        }
        for (reference in listOf(knownA, knownB)) {
            assertNotNull(reader.inspectCandidateLayout(reference))
            val prefix = reader.CANDIDATE_MISSING_PREFIX
            val short = reference.copyOfRange(prefix, reference.size)
            assertNotNull(reader.inspectCandidateLayout(short))
            for (fileOffset in listOf(0x20010, 0x24010, 0x27810)) {
                val damaged = reference.copyOf().apply { this[fileOffset] = 0 }
                assertNull(reader.inspectCandidateLayout(damaged))
                assertNull(reader.inspect(damaged, reader.OS, "E39"))
                assertNull(reader.compareCandidateLayout(reference, damaged))
                assertNull(reader.compareCandidateLayout(damaged, reference))
                val shortDamaged = damaged.copyOfRange(prefix, damaged.size)
                assertNull(reader.inspectCandidateLayout(shortDamaged))
            }
        }
        val hybrid = knownB.copyOf().apply {
            "12639126".toByteArray().copyInto(this, 0x27810)
        }
        assertNull(reader.inspectCandidateLayout(hybrid))
        assertNull(reader.compareCandidateLayout(knownB, hybrid))
        assertFalse(reader.additiveChecksumsValid(hybrid, reader.OS, "E39"))
    }

    @Test fun rejectsWrongIdentityAndLayout() {
        val b = fixture()
        assertNull(reader.inspect(b, 12655008L, "E39"))
        assertNull(reader.inspect(b, reader.OS, "E39A"))
        assertNull(reader.inspect(b.copyOf(100), reader.OS, "E39"))
        b[0x28010] = 0
        assertNull(reader.inspect(b, reader.OS, "E39"))
    }
    @Test fun experimentalLayoutRequiresBothFilesAndDoesNotCertifyIdentity() {
        val stock = fixture()
        val candidate = stock.copyOf()
        candidate[0x4831f] = 0x20
        val report = requireNotNull(reader.compareCandidateLayout(stock, candidate))
        assertEquals(90.0, report.before.defaultFrequencyHz, 0.0)
        assertEquals(68.0, report.after.defaultFrequencyHz, 0.0)
        assertTrue(report.expectedOffsetsOnly)
        assertFalse(report.executionAuthorized)
        assertFalse(report.checksumVerified)
        assertNull(reader.compareCandidateLayout(stock, candidate.copyOf(100)))
        candidate[0x38010] = 0
        assertNull(reader.compareCandidateLayout(stock, candidate))
    }

    @Test fun shortLayoutUsesRealFileOffsetsWithoutInventingMissingBytes() {
        val full = fixture()
        val prefix = reader.CANDIDATE_MISSING_PREFIX
        val short = full.copyOfRange(prefix, full.size)
        val candidate = short.copyOf().apply {
            this[0x48328 - prefix] = 1
            this[0x48329 - prefix] = 1
            this[0x80000 - prefix] = 1
        }
        val observation = requireNotNull(reader.inspectCandidateLayout(short))
        assertEquals(prefix, observation.candidateMissingPrefixBytes)
        assertEquals(reader.inspect(full, reader.OS, "E39"), observation.snapshot)
        val report = requireNotNull(reader.compareCandidateLayout(short, candidate))
        assertEquals(prefix, report.candidateMissingPrefixBytes)
        assertEquals(listOf(0x48328 - prefix, 0x48329 - prefix), report.parameterChanges.map { it.offset })
        assertEquals(1, report.unexpectedChangeCount)
        assertEquals(E39FlexFuelBinaryEvidence.State.ENABLED, report.after.activation)
        assertEquals(E39FlexFuelBinaryEvidence.Sensor.PHYSICAL, report.after.sensor)
        assertFalse(report.executionAuthorized)
        assertFalse(report.checksumVerified)
        assertNull(reader.compareCandidateLayout(full, short))
        assertNull(reader.inspect(short, reader.OS, "E39"))
        assertNull(reader.compare(short, candidate, reader.OS, "E39"))
        assertNull(reader.inspectCandidateLayout(short.copyOf(short.size - 1)))
        val malformed = short.copyOf().apply { this[0x38010 - prefix] = 0 }
        assertNull(reader.inspectCandidateLayout(malformed))
        assertNull(reader.compareCandidateLayout(short, malformed))
        assertArrayEquals(full.copyOfRange(prefix, full.size), short)
    }

    @Test fun experimentalLayoutComparisonCanBeCancelledDuringScan() {
        val before = fixture()
        val after = before.copyOf()
        var calls = 0
        assertThrows(java.util.concurrent.CancellationException::class.java) {
            reader.compareCandidateLayout(before, after) {
                if (++calls == 5) throw java.util.concurrent.CancellationException("fixture")
            }
        }
        assertArrayEquals(before, after)
    }

    @Test fun additiveChecksDistinguishBothRegionsAndBothInputFiles() {
        val stock = fixture()
        fun makeRegionMatch(bytes: ByteArray, start: Int, end: Int) {
            var sum = 0
            for (i in start until end step 2) {
                val word = ((bytes[i].toInt() and 255) shl 8) or (bytes[i + 1].toInt() and 255)
                sum = (sum + word) and 65535
            }
            val adjustment = (-sum) and 65535
            bytes[start] = (adjustment shr 8).toByte()
            bytes[start + 1] = adjustment.toByte()
        }
        makeRegionMatch(stock, 0x28000, 0x38000)
        makeRegionMatch(stock, 0x38000, 0x80000)
        val candidate = stock.copyOf().apply { this[0x48328] = 1 }
        val report = requireNotNull(reader.compareCandidateLayout(stock, candidate))
        assertEquals(2, report.additiveRegions.size)
        assertTrue(report.additiveRegions[0].originalMatches)
        assertTrue(report.additiveRegions[0].candidateMatches)
        assertTrue(report.additiveRegions[1].originalMatches)
        assertFalse(report.additiveRegions[1].candidateMatches)
        assertFalse(report.additiveChecksumsValid)
        assertFalse(report.checksumVerified)
        assertFalse(report.executionAuthorized)
        val reversed = requireNotNull(reader.compareCandidateLayout(candidate, stock))
        assertFalse(reversed.additiveRegions[1].originalMatches)
        assertTrue(reversed.additiveRegions[1].candidateMatches)
    }

    @Test fun distinguishesParameterControlAndUnexpectedChanges() {
        val before = fixture()
        val after = before.copyOf()
        after[0x48328] = 1
        after[0x48329] = 1
        after[0x29b3e] = 1
        after[0x38000] = 1
        after[0x4831d] = 0x1f
        after[0x80000] = 1
        val report = requireNotNull(reader.compare(before, after, reader.OS, "E39"))
        assertEquals(4, report.parameterChanges.size)
        assertEquals(1, report.controlChanges.size)
        assertEquals(1, report.unexpectedChangeCount)
        assertFalse(report.expectedOffsetsOnly)
        assertFalse(report.checksumVerified)
        assertFalse(report.executionAuthorized)
        assertFalse(report.additiveChecksumsValid)
    }
}
