package com.camarodiag.gen5.data.obd

import java.nio.ByteBuffer
import java.nio.ByteOrder
import org.junit.Assert.*
import org.junit.Test

class VatObjectGraphReviewTest {
    private val start = 1000
    private val strings = mapOf(
        100 to "100_200", 120 to "Engine Control Module", 160 to "ECM Odometer",
        200 to "Transmission Control Module\$TCM - T43-6L",
        240 to "BCD(Model Year,2012,=)&&BCD(Engine Identifier,3.6L (LFX),=)",
        280 to "Freeze Frame/Failure Records"
    )

    private fun fixture(badArray: Boolean = false, mismatch: Boolean = false): ByteArray {
        // Three objects (60+48+72), two arrays (24 each).
        val arrayStart = start + 180
        val b = ByteBuffer.allocate(228).order(ByteOrder.LITTLE_ENDIAN)
        fun field(tag: Int, value: Double) { b.putInt(tag).putDouble(value) }
        b.putInt(16924).putInt(42).putInt(4)
        field(3, 1.0); field(5, 100.0); field(5, 120.0); field(5, 160.0)
        b.putInt(17157).putInt(42).putInt(3)
        field(3, 16.0); field(5, 200.0)
        field(6, (arrayStart + if (badArray) 4 else 0).toDouble())
        b.putInt(17355).putInt(44).putInt(5)
        field(3, 1.0); field(5, 100.0); field(6, (arrayStart + 24).toDouble())
        field(5, 280.0); field(5, 100.0)
        b.putInt(6).putInt(43).putInt(5).putInt(1).putDouble(240.0)
        b.putInt(6).putInt(43).putInt(if (mismatch) 17157 else 16924).putInt(1).putDouble(start.toDouble())
        assertFalse(b.hasRemaining())
        return b.array()
    }
    private fun inspect(bytes: ByteArray): VatObjectGraphReview.Report {
        val b = ByteBuffer.wrap(bytes).order(ByteOrder.LITTLE_ENDIAN)
        return VatObjectGraphReview.inspect(start.toLong(), (start + bytes.size).toLong(),
            { start.toLong() + b.position() }, { b.int.toLong() and 0xffffffffL },
            { pointer -> strings[pointer]?.let(VatObjectGraphReview::classify) }, {})
    }
    @Test fun validates2026ExtensionEvenForUnselectedDefinition() {
        fun source(extensionType:Int, extensionCount:Int, extensionTag:Int):ByteArray {
            val arrays=start+120
            val b=ByteBuffer.allocate(120+4*16+8*extensionCount).order(ByteOrder.LITTLE_ENDIAN)
            fun field(tag:Int,value:Int){b.putInt(tag).putDouble(value.toDouble())}
            b.putInt(17297).putInt(1).putInt(9)
            field(5,100);field(6,arrays);field(6,arrays+16);field(3,1)
            field(6,arrays+32);field(5,280);field(5,0);field(5,0)
            field(extensionTag,arrays+48)
            repeat(3){b.putInt(6).putInt(1).putInt(5).putInt(0)}
            b.putInt(6).putInt(1).putInt(extensionType).putInt(extensionCount)
            repeat(extensionCount){b.putDouble(0.0)}
            return b.array()
        }
        assertEquals(1,inspect(source(5,0,6)).objects)
        for (invalid in listOf(source(3,0,6),source(5,1,6),source(5,0,3))) {
            try { inspect(invalid);fail("Unselected invalid 2026 extension accepted") }
            catch (_:IllegalArgumentException) { }
        }
    }
    @Test fun resolvesTypedGraphAndSelectionWithoutClaimingVehicleSupport() {
        val r = inspect(fixture())
        assertEquals(3, r.objects)
        assertEquals(12, r.objectFields)
        assertEquals(2, r.arrays)
        assertEquals(2, r.arrayValues)
        assertEquals(1, r.moduleRows)
        assertEquals(VatObjectGraphReview.ModuleCount(1,0), r.topics.getValue(VatStringTableReview.Topic.ODOMETER))
        assertEquals(1, r.lfxT43Links)
        assertEquals(listOf(VatObjectGraphReview.SelectionSource(VatObjectGraphReview.SelectionKind.LFX_T43,
            start+60,240,listOf(start+180))),r.localSelectionEvidence?.rows)
        assertFalse(requireNotNull(r.localSelectionEvidence).truncated)
        assertEquals(0, r.lfxFpcmLinks)
        assertEquals(0, r.typedArrayMismatches)
        assertEquals(1, r.parentAudit?.distinctParents)
        assertEquals(VatObjectGraphReview.ParentCount(1,1,0,0),
            r.parentAudit?.topics?.get(VatStringTableReview.Topic.ODOMETER))
        assertFalse(r.vehicleApplicabilityVerified)
        assertFalse(r.permitsProgramming)
    }
    @Test fun hvacDefinitionsJoinExactLabelsAndSeparateDataFromControlParents() {
        val labels = mapOf(100 to "100_200", 120 to "HVAC Control Module",
            160 to "Mode Door Position", 180 to "Mode Door Motor Command",
            200 to "A/C Indicator", 220 to "Engine Control Module", 240 to "200_300")
        // Four module rows, two definitions, one control parent and one data
        // parent. A same-topic label with the same key is NOT an exact join.
        val b = ByteBuffer.allocate(4*60 + 2*108 + 2*24 + 3*16 + 2*32)
            .order(ByteOrder.LITTLE_ENDIAN)
        val arrays = start + 4*60 + 2*108 + 2*24
        fun field(tag:Int, value:Int) { b.putInt(tag).putDouble(value.toDouble()) }
        fun row(module:Int,label:Int,key:Int=100) {
            b.putInt(16924).putInt(1).putInt(4)
            field(3,1);field(5,key);field(5,module);field(5,label)
        }
        row(120,160);row(120,180);row(120,200,240);row(220,160)
        fun definition(label:Int,key:Int) {
            b.putInt(17297).putInt(2).putInt(8)
            field(5,key);field(6,arrays);field(6,arrays+16);field(3,1)
            field(6,arrays+32);field(5,label);field(5,0);field(5,0)
        }
        definition(160,100);definition(180,240)
        b.putInt(16982).putInt(3).putInt(1);field(6,arrays+48)
        b.putInt(17355).putInt(4).putInt(1);field(6,arrays+80)
        repeat(3) { b.putInt(6).putInt(1).putInt(5).putInt(0) }
        b.putInt(6).putInt(2).putInt(16924).putInt(2)
            .putDouble(start.toDouble()).putDouble((start+120).toDouble())
        b.putInt(6).putInt(3).putInt(16924).putInt(2)
            .putDouble((start+60).toDouble()).putDouble((start+180).toDouble())
        assertFalse(b.hasRemaining())
        fun read(): VatObjectGraphReview.HvacAudit {
            b.position(0)
            return requireNotNull(VatObjectGraphReview.inspect(start.toLong(),start.toLong()+b.limit(),
                { start.toLong()+b.position() },{b.int.toLong() and 0xffffffffL},
                { pointer -> labels[pointer]?.let(VatObjectGraphReview::classify) },{}).hvacAudit)
        }
        val hvac=read()
        assertEquals(VatObjectGraphReview.HvacCount(2,2,1,1,1,0,1),
            hvac.topics.getValue(VatObjectGraphReview.HvacTopic.AIR_MODE))
        assertEquals(VatObjectGraphReview.HvacCount(1,1,0,0,1,0),
            hvac.topics.getValue(VatObjectGraphReview.HvacTopic.INDICATOR))
        assertFalse(hvac.permitsActuation)
        assertFalse(hvac.vehicleApplicabilityVerified)
        // The control menu now points only to the same-topic row that has
        // no exact definition. A data-menu match must not qualify it.
        b.putDouble(arrays-start+48+16,(start+60).toDouble())
        b.putDouble(arrays-start+80+16,start.toDouble())
        assertEquals(VatObjectGraphReview.HvacCount(2,2,1,1,1,0,0),
            read().topics.getValue(VatObjectGraphReview.HvacTopic.AIR_MODE))
    }

    @Test fun numericFieldsRequireTypedArrayAndExactJoinedDefinition() {
        val labels=mapOf(100 to "100_200",120 to "HVAC Control Module",160 to "Mode Door Position",
            180 to "Mode Door Motor Command")
        // 60-byte label, 108-byte definition, 108-byte numeric object,
        // 24-byte control parent, followed by four bounded arrays.
        val arrayStart=start+300
        val b=ByteBuffer.allocate(300+24+16+16+24).order(ByteOrder.LITTLE_ENDIAN)
        fun field(tag:Int,value:Double){ b.putInt(tag).putDouble(value) }
        b.putInt(16924).putInt(1).putInt(4)
        field(3,1.0);field(5,100.0);field(5,120.0);field(5,160.0)
        b.putInt(17297).putInt(2).putInt(8)
        field(5,100.0);field(6,arrayStart.toDouble());field(6,(arrayStart+24).toDouble());field(3,1.0)
        field(6,(arrayStart+40).toDouble());field(5,160.0);field(5,0.0);field(5,0.0)
        b.putInt(17283).putInt(3).putInt(8)
        val fields=listOf(9.0,8355.0,1.0,0.0,2.0,3.0,4.0)
        fields.forEach { field(3,it) };field(5,0.0)
        b.putInt(16982).putInt(4).putInt(1);field(6,(arrayStart+56).toDouble())
        b.putInt(6).putInt(1).putInt(17283).putInt(1).putDouble((start+168).toDouble())
        repeat(2){b.putInt(6).putInt(1).putInt(17276).putInt(0)}
        b.putInt(6).putInt(1).putInt(16924).putInt(1).putDouble(start.toDouble())
        assertFalse(b.hasRemaining())
        fun read(resolveKey: Boolean = true):VatObjectGraphReview.LocalNumericEvidence {
            b.position(0)
            return requireNotNull(VatObjectGraphReview.inspect(start.toLong(),start.toLong()+b.limit(),
                { start.toLong()+b.position() },{b.int.toLong() and 0xffffffffL},
                { pointer -> labels[pointer]?.let(VatObjectGraphReview::classify) },{},
                definitionKeyAt = { pointer -> if (resolveKey) labels[pointer] else null },
                contextLabelAt = { labels[it] }).localNumericEvidence)
        }
        val evidence=read()
        assertFalse(evidence.truncated)
        assertFalse(evidence.permitsTransmission)
        assertEquals(0,evidence.unresolvedDefinitions)
        assertEquals(VatObjectGraphReview.NumericFieldCandidate("HVAC_AIR_MODE",true,fields,listOf(0,0),
            start+60,100,160,arrayStart,start+168,listOf(arrayStart+24,arrayStart+40),"100_200",listOf(start+276),listOf(null,null),
            listOf(VatObjectGraphReview.ObjectCandidate(start+276,emptyList())),120,
            "HVAC Control Module","Mode Door Position"),evidence.rows.single())
        val missing = read(resolveKey = false)
        assertTrue(missing.truncated)
        assertNull(missing.rows.single().definitionKey)
        // A different label of the same family cannot join the definition.
        b.putDouble(60+12+5*12+4,180.0)
        assertTrue(read().rows.isEmpty())
        b.putDouble(60+12+5*12+4,160.0)
        // The source array can point at a different typed object; do not
        // interpret its numeric fields as the original target.
        b.putDouble(arrayStart-start+16,start.toDouble())
        assertEquals(1,read().unresolvedDefinitions)
        assertTrue(read().rows.isEmpty())
    }

    @Test fun exposesOnlyScalarFieldsOfExactlyLinkedParentAndConversionObject() {
        val labels=mapOf(100 to "100_200",120 to "HVAC Control Module",160 to "Mode Door Position")
        // Rows 60 + definition 108 + numeric 108 + conversion 108 + parent 36.
        val arrayStart=start+420
        val b=ByteBuffer.allocate(420+24+24+16+24).order(ByteOrder.LITTLE_ENDIAN)
        fun field(tag:Int,value:Double){b.putInt(tag).putDouble(value)}
        fun obj(type:Int,id:Int,count:Int){b.putInt(type).putInt(id).putInt(count)}
        fun arr(type:Int,count:Int){b.putInt(6).putInt(1).putInt(type).putInt(count)}
        obj(16924,1,4);field(3,1.0);field(5,100.0);field(5,120.0);field(5,160.0)
        obj(17297,2,8);field(5,100.0);field(6,arrayStart.toDouble())
        field(6,(arrayStart+24).toDouble());field(3,1.0);field(6,(arrayStart+48).toDouble())
        field(5,160.0);field(5,0.0);field(5,0.0)
        obj(17283,3,8);repeat(7){field(3,it.toDouble())};field(5,0.0)
        obj(17276,4,8);field(2,7.0);field(5,0.0);field(4,0.5);field(4,2.0)
        field(5,0.0);field(5,0.0);field(6,(arrayStart+48).toDouble());field(6,(arrayStart+48).toDouble())
        obj(16982,5,2);field(3,42.0);field(6,(arrayStart+64).toDouble())
        arr(17283,1);b.putDouble((start+168).toDouble())
        arr(17276,1);b.putDouble((start+276).toDouble())
        arr(17276,0);arr(16924,1);b.putDouble(start.toDouble())
        assertFalse(b.hasRemaining())
        b.position(0)
        val evidence=requireNotNull(VatObjectGraphReview.inspect(start.toLong(),start.toLong()+b.limit(),
            {start.toLong()+b.position()},{b.int.toLong() and 0xffffffffL},
            {p->labels[p]?.let(VatObjectGraphReview::classify)},{}).localNumericEvidence)
        val row=evidence.rows.single()
        assertEquals(listOf(1,0),row.conversionArrayCounts)
        assertEquals(VatObjectGraphReview.ObjectCandidate(start+276,listOf(
            VatObjectGraphReview.ScalarField(0,2,7.0),VatObjectGraphReview.ScalarField(2,4,0.5),
            VatObjectGraphReview.ScalarField(3,4,2.0))),row.conversionObjects[0])
        assertNull(row.conversionObjects[1])
        assertEquals(listOf(VatObjectGraphReview.ObjectCandidate(start+384,
            listOf(VatObjectGraphReview.ScalarField(0,3,42.0)))),row.controlParents)
        assertFalse(evidence.permitsTransmission)
    }

    @Test fun sharedDefinitionDoesNotTransferControlParentsBetweenModules() {
        val labels=mapOf(100 to "100_200",120 to "HVAC Control Module",140 to "Remote Heater and Air Conditioning Control Module",
            160 to "Mode Door Position",180 to "Engine Control Module\$E39 - 6cyl",
            200 to "Engine Control Module\$E39A - 6cyl",220 to "Module Data Node",
            240 to "BCD(Vehicle Menu,Global Zeta - GMX521,=)&&BCD(Module Data Node,Engine Control Module\$E39 - 6cyl,=)")
        val arrayStart=start+564
        val b=ByteBuffer.allocate(564+24+16+16+24+32+24+16).order(ByteOrder.LITTLE_ENDIAN)
        fun field(tag:Int,value:Double){b.putInt(tag).putDouble(value)}
        fun obj(type:Int,id:Int,count:Int){b.putInt(type).putInt(id).putInt(count)}
        fun arr(type:Int,count:Int){b.putInt(6).putInt(1).putInt(type).putInt(count)}
        for(module in listOf(120,140)) {
            obj(16924,module,4);field(3,1.0);field(5,100.0);field(5,module.toDouble());field(5,160.0)
        }
        obj(17297,2,8);field(5,100.0);field(6,arrayStart.toDouble())
        field(6,(arrayStart+24).toDouble());field(3,1.0);field(6,(arrayStart+40).toDouble())
        field(5,160.0);field(5,0.0);field(5,0.0)
        obj(17283,3,8);repeat(7){field(3,it.toDouble())};field(5,0.0)
        obj(16982,4,1);field(6,(arrayStart+56).toDouble())
        for(label in listOf(180,200)) {
            obj(17157,label,3);field(3,1.0);field(5,label.toDouble());field(6,(arrayStart+136).toDouble())
        }
        obj(17160,5,3);field(3,1.0);field(5,220.0);field(6,(arrayStart+80).toDouble())
        obj(17423,6,4);field(3,1.0);field(5,240.0)
        repeat(2){field(6,(arrayStart+136).toDouble())}
        arr(17283,1);b.putDouble((start+228).toDouble())
        repeat(2){arr(17276,0)}
        arr(16924,1);b.putDouble(start.toDouble())
        arr(17157,2);b.putDouble((start+360).toDouble());b.putDouble((start+408).toDouble())
        arr(17160,1);b.putDouble((start+456).toDouble())
        arr(5,0)
        assertFalse(b.hasRemaining())
        b.position(0)
        // Direct reference to the first label and another to the shared definition.
        // The second module must not inherit the first label's navigation edge.
        val familyArray=arrayStart+112
        val nav=VatNavigationReview.Index(2,5,0,8,2,8,5,
            mutableSetOf(start,start+120,start+336,start+504,arrayStart+56,familyArray),mapOf(familyArray to 2),
            longArrayOf(start.toLong() shl 32,((start+120).toLong() shl 32) or 1L,
                ((start+336).toLong() shl 32) or 2L,((start+504).toLong() shl 32),
                ((arrayStart+56).toLong() shl 32) or 3L,
                familyArray.toLong() shl 32,(familyArray.toLong() shl 32) or 1L,
                (familyArray.toLong() shl 32) or 4L),
            intArrayOf(500,500,500,500,528),intArrayOf(556,584,612,640,668),
            ecuRootPositions=setOf(500))
        val report=VatObjectGraphReview.inspect(start.toLong(),start.toLong()+b.limit(),
            {start.toLong()+b.position()},{b.int.toLong() and 0xffffffffL},
            {p->labels[p]?.let(VatObjectGraphReview::classify)},{},navigation=nav,
            definitionKeyAt={labels[it]},contextLabelAt={labels[it]})
        val evidence=requireNotNull(report.localNumericEvidence)
        assertEquals(8,nav.finish().distinctGraphReferences)
        val families=requireNotNull(report.localFamilyEvidence)
        assertFalse(families.truncated)
        assertEquals(4,families.rows.size)
        assertEquals(setOf(VatObjectGraphReview.EcmFamily.E39,VatObjectGraphReview.EcmFamily.E39A),
            families.rows.map{it.family}.toSet())
        assertTrue(families.rows.all{it.reference.rootPosition==500 &&
            it.moduleNodePosition==start+456 && it.choiceArrayPosition==arrayStart+80})
        assertFalse(evidence.truncated)
        assertEquals(2,evidence.rows.size)
        val rows=evidence.rows.associateBy { it.moduleStringPosition }
        val controlled=requireNotNull(rows[120])
        val other=requireNotNull(rows[140])
        assertEquals(controlled.definitionPosition,other.definitionPosition)
        assertEquals("HVAC Control Module",controlled.moduleLabel)
        assertEquals("Remote Heater and Air Conditioning Control Module",other.moduleLabel)
        assertTrue(controlled.linkedControlParent)
        assertEquals(listOf(start+336),controlled.controlParentPositions)
        assertFalse(other.linkedControlParent)
        assertTrue(other.controlParentPositions.isEmpty())
        assertEquals(listOf(start+120),controlled.navigationReferences.map{it.targetPosition})
        assertEquals(listOf(start+120),other.navigationReferences.map{it.targetPosition})
        assertEquals(setOf(start,start+336),controlled.moduleNavigationReferences.map{it.targetPosition}.toSet())
        assertTrue(other.moduleNavigationReferences.isEmpty())
        assertEquals(families.rows.indices.filter{families.rows[it].reference.statePosition==556},
            controlled.sharedFamilySourceIndices)
        assertEquals(listOf(0),controlled.sharedSelectionSourceIndices)
        assertTrue(other.sharedFamilySourceIndices.isEmpty())
        assertTrue(other.sharedSelectionSourceIndices.isEmpty())
        assertEquals(setOf(
            VatObjectGraphReview.MenuNavigationPath(VatNavigationReview.SourceReference(500,612,start+336),
                arrayStart+56,start,2),
            VatObjectGraphReview.MenuNavigationPath(VatNavigationReview.SourceReference(500,640,arrayStart+56),
                arrayStart+56,start,null)),controlled.menuNavigationPaths.toSet())
        assertTrue(other.menuNavigationPaths.isEmpty())
        assertFalse(evidence.permitsTransmission)
    }

    @Test fun distinguishesTypeMismatchFromAnInvalidBoundary() {
        assertEquals(1, inspect(fixture(mismatch=true)).typedArrayMismatches)
        try { inspect(fixture(badArray=true)); fail("Invalid array accepted") }
        catch (_: IllegalArgumentException) {}
    }
}
