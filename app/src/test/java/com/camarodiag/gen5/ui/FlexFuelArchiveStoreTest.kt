package com.camarodiag.gen5.ui

import org.junit.Assert.*
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.ByteArrayInputStream
import java.util.concurrent.CancellationException

class FlexFuelArchiveStoreTest {
    @get:Rule val folder = TemporaryFolder()
    private val firstScope = FlexFuelArchiveStore.Scope("account-one", "vehicle-one")
    private val secondScope = FlexFuelArchiveStore.Scope("account-one", "vehicle-two")
    private val otherOwner = FlexFuelArchiveStore.Scope("account-two", "vehicle-one")
    private fun store() = FlexFuelArchiveStore(folder.root)
    private fun add(store: FlexFuelArchiveStore, scope: FlexFuelArchiveStore.Scope,
        role: FlexFuelArchiveStore.Role, bytes: ByteArray,
        name: String = "fixture.bin", guard: () -> Unit = {}): FlexFuelArchiveStore.Entry =
        ByteArrayInputStream(bytes).use { store.importBinary(scope, role, name, it, guard) }

    @Test fun archivePersistsMultipleDeclaredFilesWithoutMixingAccountsOrVehicles() {
        val store = store()
        val stock = add(store, firstScope, FlexFuelArchiveStore.Role.REFERENCE, byteArrayOf(1,2,3))
        val e85 = add(store, firstScope, FlexFuelArchiveStore.Role.E85, byteArrayOf(1,4,3))
        val gasoline = add(store, firstScope, FlexFuelArchiveStore.Role.GASOLINE, byteArrayOf(1,2,3))
        assertEquals(stock.sha256, gasoline.sha256)
        assertNotEquals(stock.id, gasoline.id)
        assertEquals(stock, add(store, firstScope, stock.role, byteArrayOf(1,2,3)))
        assertEquals(setOf(stock,e85,gasoline), store().list(firstScope).toSet())
        assertTrue(store.list(secondScope).isEmpty())
        assertTrue(store.list(otherOwner).isEmpty())
        val result = store.compare(firstScope, stock, e85) {}.result
        assertEquals(1L,result.changedBytes)
        assertEquals(1L,result.changedRanges.single().startOffset)
        assertTrue(store.compare(firstScope, stock, gasoline) {}.result.identical)
        assertThrows(IllegalArgumentException::class.java) {
            store.compare(otherOwner, stock, e85) {}
        }
    }

    @Test fun experimentalLayoutReportRemainsLocalAndNeverChangesArchivedBytes() {
        val store = store()
        val stock = ByteArray(com.camarodiag.gen5.knowledge.E39FlexFuelBinaryEvidence.SIZE).apply {
            "12639121".toByteArray().copyInto(this, 0x20010)
            "12649183".toByteArray().copyInto(this, 0x24010)
            "12645286".toByteArray().copyInto(this, 0x27810)
            "12655337".toByteArray().copyInto(this, 0x28010)
            "12650588".toByteArray().copyInto(this, 0x38010)
            "12648907".toByteArray().copyInto(this, 0xCB010)
        }
        val modified = stock.copyOf().apply { this[0x48328] = 1 }
        val a = add(store, firstScope, FlexFuelArchiveStore.Role.REFERENCE, stock)
        val b = add(store, firstScope, FlexFuelArchiveStore.Role.OTHER, modified)
        val compared = store.compare(firstScope, a, b) {}
        val report = requireNotNull(compared.experimentalLayout)
        assertEquals(1, report.parameterChanges.size)
        assertEquals(0, report.unexpectedChangeCount)
        assertFalse(report.executionAuthorized)
        assertEquals(1L, compared.result.changedBytes)
        val segments = requireNotNull(compared.sameLengthLfx2012)
        assertEquals(1, segments.namedSegments.single { it.segment == "Engine" }.changedBytes)
        assertEquals(1, segments.experimentalWindowDifferentBytes)
        assertEquals(0, segments.precalibrationDifferentBytes)
        assertNull(compared.alignedLfx2012)
        assertTrue(com.camarodiag.gen5.knowledge.KnowledgeAssetChatEvidence.segmentComparison(segments).sourceIds.isEmpty())
        assertArrayEquals(stock, store.exportBytes(firstScope, a) {})
        assertArrayEquals(modified, store.exportBytes(firstScope, b) {})
        assertNull(store.selected(firstScope))
        val small = add(store, firstScope, FlexFuelArchiveStore.Role.OTHER, byteArrayOf(1, 2, 3))
        assertNull(store.compare(firstScope, a, small) {}.experimentalLayout)
        assertThrows(IllegalArgumentException::class.java) {
            store.compare(otherOwner, a, b) {}
        }
    }

    @Test fun layoutAuditIgnoresDuplicateContentAndUnknownLayoutsWithoutChangingFiles() {
        val store=store()
        val stock=ByteArray(com.camarodiag.gen5.knowledge.E39FlexFuelBinaryEvidence.SIZE).apply {
            "12639121".toByteArray().copyInto(this,0x20010)
            "12649183".toByteArray().copyInto(this,0x24010)
            "12645286".toByteArray().copyInto(this,0x27810)
            "12655337".toByteArray().copyInto(this,0x28010)
            "12650588".toByteArray().copyInto(this,0x38010)
            "12648907".toByteArray().copyInto(this,0xCB010)
        }
        val unknown=stock.copyOf().apply{this[0x38010]=0}
        val a=add(store,firstScope,FlexFuelArchiveStore.Role.REFERENCE,stock)
        add(store,firstScope,FlexFuelArchiveStore.Role.OTHER,stock)
        val b=add(store,firstScope,FlexFuelArchiveStore.Role.OTHER,unknown)
        add(store,firstScope,FlexFuelArchiveStore.Role.OTHER,byteArrayOf(1,2))
        val rows=store.auditExperimentalLayouts(firstScope){}
        assertEquals(2,rows.size)
        val recognized=requireNotNull(rows.single{it.entry.sha256==a.sha256}.observation)
        assertEquals(2,recognized.regionMatches.size)
        assertFalse(recognized.executionAuthorized)
        assertFalse(recognized.checksumVerified)
        assertNull(rows.single{it.entry.sha256==b.sha256}.observation)
        assertArrayEquals(stock,store.exportBytes(firstScope,a){})
        assertArrayEquals(unknown,store.exportBytes(firstScope,b){})
        assertTrue(store.auditExperimentalLayouts(otherOwner){}.isEmpty())
        assertThrows(CancellationException::class.java){
            store.auditExperimentalLayouts(firstScope){throw CancellationException("fixture")}
        }
    }

    @Test fun cohortRecognizesEachExperimentalLayoutIndependentlyWithoutMutatingArchive() {
        val store=store()
        val stock=ByteArray(com.camarodiag.gen5.knowledge.E39FlexFuelBinaryEvidence.SIZE).apply {
            "12639121".toByteArray().copyInto(this,0x20010)
            "12649183".toByteArray().copyInto(this,0x24010)
            "12645286".toByteArray().copyInto(this,0x27810)
            "12655337".toByteArray().copyInto(this,0x28010)
            "12650588".toByteArray().copyInto(this,0x38010)
            "12648907".toByteArray().copyInto(this,0xCB010)
        }
        val a=stock.copyOf().apply { this[0x48328]=1 }
        val b=stock.copyOf().apply { this[0x48329]=1;this[0x90000]=1 }
        val c=stock.copyOf().apply { this[0x38010]=0 }
        val ref=add(store,firstScope,FlexFuelArchiveStore.Role.REFERENCE,stock)
        val entries=listOf(a,b,c).map { add(store,firstScope,FlexFuelArchiveStore.Role.OTHER,it) }
        val compared=store.compareCohort(firstScope,ref,entries){}
        assertEquals(entries,compared.candidates)
        assertEquals(3,compared.experimentalLayouts.size)
        val first=requireNotNull(compared.experimentalLayouts[0])
        val second=requireNotNull(compared.experimentalLayouts[1])
        assertEquals(1,first.parameterChanges.size)
        assertEquals(0,first.unexpectedChangeCount)
        assertEquals(1,second.parameterChanges.size)
        assertEquals(1,second.unexpectedChangeCount)
        assertNull(compared.experimentalLayouts[2])
        assertFalse(first.executionAuthorized)
        assertFalse(second.checksumVerified)
        assertArrayEquals(stock,store.exportBytes(firstScope,ref){})
        entries.zip(listOf(a,b,c)).forEach{(entry,bytes)->
            assertArrayEquals(bytes,store.exportBytes(firstScope,entry){})
        }
    }

    @Test fun fullAndShortRecognizedArchiveFilesUseSeparateAlignedEvidence() {
        val store = store()
        val stock = ByteArray(com.camarodiag.gen5.knowledge.E39FlexFuelBinaryEvidence.SIZE).apply {
            "12639121".toByteArray().copyInto(this, 0x20010)
            "12649183".toByteArray().copyInto(this, 0x24010)
            "12645286".toByteArray().copyInto(this, 0x27810)
            "12655337".toByteArray().copyInto(this, 0x28010)
            "12650588".toByteArray().copyInto(this, 0x38010)
            "12648907".toByteArray().copyInto(this, 0xCB010)
        }
        val short = stock.copyOfRange(160, stock.size).apply { this[0x48328-160] = 1 }
        val a = add(store, firstScope, FlexFuelArchiveStore.Role.REFERENCE, stock)
        val b = add(store, firstScope, FlexFuelArchiveStore.Role.OTHER, short)
        val compared = store.compare(firstScope, a, b) {}
        assertNull(compared.experimentalLayout)
        val aligned = requireNotNull(compared.alignedLfx2012)
        assertEquals(160, aligned.candidateMissingPrefixBytes)
        assertEquals(1, aligned.experimentalWindowDifferentBytes)
        assertEquals(1, aligned.namedSegments.sumOf { it.changedBytes })
        assertFalse(aligned.rawFilesIdentical)
        assertFalse(aligned.missingBytesReconstructed)
        val reversed = requireNotNull(store.compare(firstScope, b, a) {}.alignedLfx2012)
        assertEquals(160, reversed.referenceMissingPrefixBytes)
        assertEquals(aligned.namedSegments, reversed.namedSegments)
        val evidence = com.camarodiag.gen5.knowledge.KnowledgeAssetChatEvidence.crossLengthSegmentComparison(aligned)
        assertTrue(evidence.sourceIds.isEmpty())
        assertArrayEquals(stock, store.exportBytes(firstScope, a) {})
        assertArrayEquals(short, store.exportBytes(firstScope, b) {})
    }

    @Test fun collectiveComparisonIsScopedAndDoesNotCountDuplicateRoles(){
        val store=store()
        val baseline=add(store,firstScope,FlexFuelArchiveStore.Role.REFERENCE,byteArrayOf(0,0,0))
        val a=add(store,firstScope,FlexFuelArchiveStore.Role.GASOLINE,byteArrayOf(1,2,0))
        val b=add(store,firstScope,FlexFuelArchiveStore.Role.E85,byteArrayOf(1,3,4))
        val duplicate=add(store,firstScope,FlexFuelArchiveStore.Role.OTHER,byteArrayOf(1,2,0))
        val result=store.compareCohort(firstScope,baseline,listOf(a,b)){}.result
        assertEquals(1,result.unanimousChangedBytes)
        assertEquals(1,result.conflictingChangedBytes)
        val evidence=com.camarodiag.gen5.knowledge.KnowledgeAssetChatEvidence.Cohort(result)
        assertTrue(evidence.sourceIds.isEmpty())
        assertFalse(evidence.toString().contains(b.sha256))
        assertThrows(IllegalArgumentException::class.java){store.compareCohort(firstScope,baseline,listOf(a,duplicate)){}}
        assertThrows(IllegalArgumentException::class.java){store.compareCohort(otherOwner,baseline,listOf(a,b)){}}
    }

    @Test fun offlineStructureAnalysisUsesVerifiedArchiveBytesAndScope(){
        val store=store()
        val entry=add(store,firstScope,FlexFuelArchiveStore.Role.REFERENCE,ByteArray(4096))
        val report=store.inspectStructure(firstScope,entry){}
        assertEquals(4096,report.zeroBytes)
        assertEquals(1,report.counts.uniformZero)
        assertFalse(report.tableDefinitionsVerified)
        assertThrows(IllegalArgumentException::class.java){store.inspectStructure(otherOwner,entry){}}
        assertThrows(CancellationException::class.java){
            store.inspectStructure(firstScope,entry){throw CancellationException("fixture")}
        }
    }

    @Test fun archiveChatReceivesOnlyAggregateCountsAndNoFuelRoleOrHash(){
        val store=store()
        val stock=add(store,firstScope,FlexFuelArchiveStore.Role.REFERENCE,ByteArray(1200))
        val e85=add(store,firstScope,FlexFuelArchiveStore.Role.E85,ByteArray(1201){if(it%2==0)1 else 0})
        val comparison=store.compare(firstScope,stock,e85){}.result
        val report=com.camarodiag.gen5.knowledge.KnowledgeAssetChatEvidence.privateArchive(comparison)
        assertEquals(600,report.changedBytes)
        assertEquals(600,report.changedRanges)
        assertEquals(1201,report.localSize)
        assertTrue(report.sourceIds.isEmpty())
        assertFalse(report.toString().contains(stock.sha256))
        assertFalse(report.toString().contains("E85"))
        assertNull(report.tableIdentity)
        assertEquals(com.camarodiag.gen5.knowledge.KnowledgeAssetAnalysis.RegionStatus.NO_REVIEWED_LAYOUT,report.regions.status)
    }

    @Test fun localSelectionPersistsAndIsScopedWithoutClaimingEcuActivation() {
        val store = store()
        val first = add(store, firstScope, FlexFuelArchiveStore.Role.REFERENCE, byteArrayOf(1,2,3))
        val second = add(store, firstScope, FlexFuelArchiveStore.Role.E85, byteArrayOf(3,2,1))
        assertNull(store.selected(firstScope))
        store.select(firstScope, first) {}
        assertEquals(first, store().selected(firstScope))
        assertNull(store.selected(secondScope))
        assertNull(store.selected(otherOwner))
        assertThrows(IllegalArgumentException::class.java) { store.select(otherOwner, first) {} }
        store.select(firstScope, second) {}
        assertEquals(second, store().selected(firstScope))
        store.delete(firstScope, second) {}
        assertNull(store().selected(firstScope))
        store.select(firstScope, first) {}
        store.select(firstScope, null) {}
        assertNull(store().selected(firstScope))
    }

    @Test fun copyAndSelectionRejectTamperedBytesAndOtherVehicleScope() {
        val store = store()
        val bytes = byteArrayOf(1,2,3)
        val entry = add(store, firstScope, FlexFuelArchiveStore.Role.E85, bytes)
        assertArrayEquals(bytes, store.exportBytes(firstScope, entry) {})
        assertThrows(IllegalArgumentException::class.java) { store.exportBytes(secondScope, entry) {} }
        folder.root.walkTopDown().single { it.name == entry.id + ".bin" }.writeBytes(byteArrayOf(3,2,1))
        assertThrows(IllegalStateException::class.java) { store.exportBytes(firstScope, entry) {} }
        assertThrows(IllegalStateException::class.java) { store.select(firstScope, entry) {} }
        assertNull(store.selected(firstScope))
    }

    @Test fun reimportOfMissingFileDoesNotRestoreStaleWorkingSelection() {
        val store = store()
        val bytes = byteArrayOf(1,2,3)
        val entry = add(store, firstScope, FlexFuelArchiveStore.Role.REFERENCE, bytes)
        store.select(firstScope, entry) {}
        val archived = folder.root.walkTopDown().single { it.name == entry.id + ".bin" }
        assertTrue(archived.delete())
        val reopened = store()
        assertNull(reopened.selected(firstScope))
        assertEquals(entry, add(reopened, firstScope, entry.role, bytes))
        assertNull(reopened.selected(firstScope))
        reopened.select(firstScope, entry) {}
        val other = add(reopened, firstScope, FlexFuelArchiveStore.Role.E85, byteArrayOf(3,2,1))
        assertNotEquals(entry, other)
        assertEquals(entry, reopened.selected(firstScope))
    }

    @Test fun restoredWorkingSelectionRejectsSameSizeTamperingButKeepsEntryDeletable() {
        val store = store()
        val entry = add(store, firstScope, FlexFuelArchiveStore.Role.E85, byteArrayOf(1,2,3))
        store.select(firstScope, entry) {}
        val archived = folder.root.walkTopDown().single { it.name == entry.id + ".bin" }
        archived.writeBytes(byteArrayOf(3,2,1))
        val reopened = store()
        assertNull(reopened.selected(firstScope))
        assertEquals(listOf(entry), reopened.list(firstScope))
        reopened.delete(firstScope, entry) {}
        assertTrue(reopened.list(firstScope).isEmpty())
        assertNull(reopened.selected(firstScope))
    }

    @Test fun legacyImportOriginRemainsUnknownWithoutInventingProvenance() {
        val store = store()
        val entry = add(store, firstScope, FlexFuelArchiveStore.Role.REFERENCE, byteArrayOf(1,2,3))
        assertEquals(FlexFuelArchiveStore.Origin.RAW_IMPORT, entry.origin)
        assertEquals(entry, store().list(firstScope).single())
        folder.root.walkTopDown().single { it.name == entry.id + ".origin" }.delete()
        val legacy = store().list(firstScope).single()
        assertEquals(FlexFuelArchiveStore.Origin.LEGACY_UNKNOWN, legacy.origin)
        assertEquals(legacy, add(store, firstScope, entry.role, byteArrayOf(1,2,3)))
    }

    @Test fun cancelledSelectionKeepsPreviousAndDeletingDamagedTargetClearsPointer() {
        val store = store()
        val first = add(store, firstScope, FlexFuelArchiveStore.Role.REFERENCE, byteArrayOf(1,2,3))
        val second = add(store, firstScope, FlexFuelArchiveStore.Role.E85, byteArrayOf(3,2,1))
        store.select(firstScope, first) {}
        assertThrows(CancellationException::class.java) {
            store.select(firstScope, second) {
                if (folder.root.walkTopDown().any { it.name.startsWith("selection_") })
                    throw CancellationException("Test context replaced")
            }
        }
        assertEquals(first, store.selected(firstScope))
        folder.root.walkTopDown().single { it.name == first.id + ".bin" }.writeBytes(byteArrayOf())
        val damaged = store.list(firstScope).single { it.id == first.id }
        assertNull(store.selected(firstScope))
        store.delete(firstScope, damaged) {}
        add(store, firstScope, first.role, byteArrayOf(1,2,3))
        assertNull(store.selected(firstScope))
    }

    @Test fun selectionChecksEntireMultiChunkArchiveAndCanBeCancelled(){
        val store=store()
        val bytes=ByteArray(32768){(it%251).toByte()}
        val entry=add(store,firstScope,FlexFuelArchiveStore.Role.REFERENCE,bytes)
        store.select(firstScope,entry){}
        var calls=0
        assertThrows(CancellationException::class.java){
            store.selected(firstScope){
                if(++calls==5)throw CancellationException("Cancel during streamed verification")
            }
        }
        assertEquals(entry,store.selected(firstScope))
        val archived=folder.root.walkTopDown().single{it.name==entry.id+".bin"}
        java.io.RandomAccessFile(archived,"rw").use{
            it.seek(entry.size-1)
            it.writeByte(255)
        }
        assertNull(store.selected(firstScope))
        assertThrows(IllegalStateException::class.java){store.select(firstScope,entry){}}
        assertThrows(IllegalStateException::class.java){
            add(store,firstScope,entry.role,bytes)
        }
        assertEquals(listOf(entry),store.list(firstScope))
    }

    @Test fun comparisonCancellationLeavesBothArchiveEntriesAndSelectionIntact() {
        val store = store()
        val stock = add(store,firstScope,FlexFuelArchiveStore.Role.REFERENCE,ByteArray(32768) { 1 })
        val other = add(store,firstScope,FlexFuelArchiveStore.Role.E85,ByteArray(32768) { 2 })
        store.select(firstScope, stock) {}
        var calls = 0
        assertThrows(CancellationException::class.java) {
            store.compare(firstScope, stock, other) {
                if (++calls == 14) throw CancellationException("Comparison context changed")
            }
        }
        assertEquals(setOf(stock,other),store.list(firstScope).toSet())
        assertEquals(stock,store.selected(firstScope))
        assertEquals(32768L,store.compare(firstScope,stock,other) {}.result.changedBytes)
    }

    @Test fun modifiedArchivedBytesCannotBeComparedOrAcceptedAsDuplicate() {
        val store = store()
        val stock = add(store,firstScope,FlexFuelArchiveStore.Role.REFERENCE,byteArrayOf(1,2,3))
        val other = add(store,firstScope,FlexFuelArchiveStore.Role.E85,byteArrayOf(1,4,3))
        val archived = folder.root.walkTopDown().single { it.name == stock.id + ".bin" }
        archived.writeBytes(byteArrayOf(3,2,1))
        assertThrows(IllegalStateException::class.java) {
            store.compare(firstScope, stock, other) {}
        }
        assertThrows(IllegalStateException::class.java) {
            add(store,firstScope,stock.role,byteArrayOf(1,2,3))
        }
    }

    @Test fun recoveryCorrelationUsesActualVerifiedArchiveBytesAndRejectsChangedContent() {
        val store = store()
        val stock = add(store,firstScope,FlexFuelArchiveStore.Role.REFERENCE,byteArrayOf(1,2,3))
        val region = com.camarodiag.gen5.data.obd.EcuBackupCoverage.Region.CALIBRATION
        val sector = com.camarodiag.gen5.data.obd.EcuPhysicalBackupInspection.Sector(
            region, 0x1000, stock.size, stock.sha256)
        val report = com.camarodiag.gen5.data.obd.EcuPhysicalBackupInspection.Report(
            true, 1, listOf(sector), stock.size, "",
            snapshotSha256 = "a".repeat(64), journalSha256 = "b".repeat(64))
        val comparison = store.correlate(firstScope, stock, 0x1000, region, report) {}
        assertEquals(1, comparison.result.matched)
        assertFalse(comparison.result.restoreAuthorized)
        assertThrows(IllegalArgumentException::class.java) {
            store.correlate(otherOwner, stock, 0x1000, region, report) {}
        }
        folder.root.walkTopDown().single { it.name == stock.id + ".bin" }.writeBytes(byteArrayOf(3,2,1))
        assertThrows(IllegalStateException::class.java) {
            store.correlate(firstScope, stock, 0x1000, region, report) {}
        }
    }

    @Test fun invalidSizeEntryRemainsVisibleAndDeletableButNotComparable() {
        val store = store()
        val stock = add(store,firstScope,FlexFuelArchiveStore.Role.REFERENCE,byteArrayOf(1,2,3))
        val other = add(store,firstScope,FlexFuelArchiveStore.Role.E85,byteArrayOf(1,4,3))
        val archived = folder.root.walkTopDown().single { it.name == stock.id + ".bin" }
        archived.writeBytes(byteArrayOf())
        val damaged = store.list(firstScope).single { it.id == stock.id }
        assertFalse(damaged.validSize)
        assertThrows(IllegalStateException::class.java) {
            store.compare(firstScope, damaged, other) {}
        }
        assertThrows(IllegalStateException::class.java) {
            add(store,firstScope,stock.role,byteArrayOf(1,2,3))
        }
        store.delete(firstScope,damaged) {}
        assertEquals(listOf(other),store.list(firstScope))
    }

    @Test fun cancelledCommitAndInvalidFormatsDoNotLeavePublishedFiles() {
        val store = store()
        assertThrows(CancellationException::class.java) {
            add(store,firstScope,FlexFuelArchiveStore.Role.REFERENCE,byteArrayOf(1,2,3)) {
                if (folder.root.walkTopDown().any { it.name.startsWith("staged_") })
                    throw CancellationException("Test context replaced")
            }
        }
        assertTrue(store.list(firstScope).isEmpty())
        assertFalse(folder.root.walkTopDown().any { it.name.endsWith(".tmp") })
        for ((name, bytes) in listOf(
            "empty.bin" to byteArrayOf(),
            "external.ctz" to byteArrayOf(1,2,3),
            "archive.bin" to byteArrayOf(0x50,0x4B,0x05,0x06)
        )) {
            assertThrows(IllegalArgumentException::class.java) {
                add(store,firstScope,FlexFuelArchiveStore.Role.OTHER,bytes,name)
            }
        }
        assertTrue(store.list(firstScope).isEmpty())
    }

    @Test fun boundedArchiveRejectsNewEntriesButAllowsDuplicatesAndScopedDeletion() {
        val store = store()
        val role = FlexFuelArchiveStore.Role.REFERENCE
        val entries = (0 until FlexFuelArchiveStore.MAX_ENTRIES).map {
            add(store,firstScope,role,byteArrayOf(it.toByte()))
        }
        assertThrows(IllegalArgumentException::class.java) {
            add(store,firstScope,role,byteArrayOf(100))
        }
        assertEquals(entries.first(),add(store,firstScope,role,byteArrayOf(0)))
        val elsewhere = add(store,otherOwner,role,byteArrayOf(0))
        assertThrows(IllegalArgumentException::class.java) {
            store.delete(secondScope,entries.first()) {}
        }
        store.delete(firstScope, entries.first()) {}
        assertEquals(FlexFuelArchiveStore.MAX_ENTRIES-1,store.list(firstScope).size)
        store.deleteOwner(firstScope.owner)
        assertTrue(store.list(firstScope).isEmpty())
        assertEquals(listOf(elsewhere), store.list(otherOwner))
    }
    @Test fun integrityAuditReportsDuplicateRolesAndTamperedFilesWithoutDeletingThem() {
        val store=store()
        val stock=add(store,firstScope,FlexFuelArchiveStore.Role.REFERENCE,byteArrayOf(1,2,3))
        val gas=add(store,firstScope,FlexFuelArchiveStore.Role.GASOLINE,byteArrayOf(1,2,3))
        val e85=add(store,firstScope,FlexFuelArchiveStore.Role.E85,byteArrayOf(4,5,6))
        val other=add(store,otherOwner,FlexFuelArchiveStore.Role.OTHER,byteArrayOf(1,2,3))
        store.select(firstScope,stock) {}
        val initial=store.audit(firstScope) {}
        assertEquals(3,initial.verifiedCount)
        assertEquals(setOf(stock,gas),initial.duplicateGroups.single().toSet())
        folder.root.walkTopDown().single { it.name==e85.id+".bin" }.writeBytes(byteArrayOf(6,5,4))
        val changed=store.audit(firstScope) {}
        assertEquals(2,changed.verifiedCount)
        assertEquals(FlexFuelArchiveStore.Integrity.CHANGED_BYTES,changed.rows.single { it.entry==e85 }.status)
        assertEquals(setOf(stock,gas,e85),store.list(firstScope).toSet())
        assertEquals(stock,store.selected(firstScope))
        assertEquals(listOf(other),store.audit(otherOwner) {}.rows.map { it.entry })
        folder.root.walkTopDown().single { it.name==e85.id+".bin" }.writeBytes(byteArrayOf())
        assertEquals(FlexFuelArchiveStore.Integrity.INVALID_SIZE,
            store.audit(firstScope) {}.rows.single { it.entry.id==e85.id }.status)
    }

    @Test fun cancelledIntegrityAuditAndSelectionRefreshDoNotChangeArchive() {
        val store=store()
        val stock=add(store,firstScope,FlexFuelArchiveStore.Role.REFERENCE,ByteArray(32768) { 1 })
        store.select(firstScope,stock) {}
        var calls=0
        assertThrows(CancellationException::class.java) {
            store.audit(firstScope) { if(++calls==5)throw CancellationException("Test cancelled") }
        }
        assertThrows(CancellationException::class.java) {
            store.selected(firstScope) { throw CancellationException("Test cancelled") }
        }
        assertEquals(listOf(stock),store.list(firstScope))
        assertEquals(stock,store.selected(firstScope))
        assertEquals(1,store.audit(firstScope) {}.verifiedCount)
    }

    @Test fun cohortResultRetainsExactOriginalSelectionWhenCallerListChanges(){
        val store=store()
        val baseline=add(store,firstScope,FlexFuelArchiveStore.Role.REFERENCE,byteArrayOf(0,0,0))
        val a=add(store,firstScope,FlexFuelArchiveStore.Role.GASOLINE,byteArrayOf(1,2,0))
        val b=add(store,firstScope,FlexFuelArchiveStore.Role.E85,byteArrayOf(1,3,4))
        val other=add(store,firstScope,FlexFuelArchiveStore.Role.OTHER,byteArrayOf(9,8,7))
        val mutable=mutableListOf(a,b)
        var calls=0
        val compared=store.compareCohort(firstScope,baseline,mutable){
            if(++calls==2){mutable.clear();mutable.add(other)}
        }
        assertEquals(listOf(a,b),compared.candidates)
        assertEquals(1,compared.result.unanimousChangedBytes)
        assertEquals(1,compared.result.conflictingChangedBytes)
        assertEquals(listOf(other),mutable)
    }

    @Test fun fragmentedArchiveImportAndInterruptedReadNeverPublishPartialFiles() {
        val store=store()
        val role=FlexFuelArchiveStore.Role.REFERENCE
        val bytes=ByteArray(32771){(it%251).toByte()}
        val stream=object:ByteArrayInputStream(bytes){
            override fun read(b:ByteArray,off:Int,len:Int):Int=super.read(b,off,minOf(len,113))
        }
        val entry=stream.use{store.importBinary(firstScope,role,"fixture.bin",it){}}
        assertArrayEquals(bytes,store.exportBytes(firstScope,entry){})
        val interrupted=object:java.io.InputStream(){
            var remaining=10000
            override fun read():Int=error("Unexpected single-byte read")
            override fun read(b:ByteArray,off:Int,len:Int):Int{
                if(remaining==0)throw java.io.IOException("Interrupted fixture")
                val n=minOf(remaining,len)
                b.fill(7.toByte(),off,off+n);remaining-=n
                return n
            }
        }
        assertThrows(java.io.IOException::class.java){
            store.importBinary(firstScope,FlexFuelArchiveStore.Role.E85,"fixture.bin",interrupted){}
        }
        assertEquals(listOf(entry),store.list(firstScope))
        assertFalse(folder.root.walkTopDown().any{it.name.endsWith(".tmp")})
        val stalled=object:java.io.InputStream(){
            override fun read():Int=0
            override fun read(b:ByteArray,off:Int,len:Int):Int=0
        }
        assertThrows(IllegalArgumentException::class.java){
            store.importBinary(firstScope,FlexFuelArchiveStore.Role.E85,"fixture.bin",stalled){}
        }
        assertEquals(listOf(entry),store.list(firstScope))
    }
}
