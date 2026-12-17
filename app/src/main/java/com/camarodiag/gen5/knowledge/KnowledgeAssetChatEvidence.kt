package com.camarodiag.gen5.knowledge

/** Detached aggregate result from an explicit local file operation.
 * Never holds bytes, a URI, local filename or local digest. This is not a
 * vehicle observation, publication proposal or model input. */
internal sealed interface KnowledgeAssetChatEvidence {
    val sourceIds:List<String>
    data class Identification(val localSize:Int,val matchedCount:Int,val matchingScope:Int,
        val incompleteScope:Int,val otherScope:Int,val shownCount:Int,
        val sameSizeObjects:Int,val otherSizeObjects:Int,override val sourceIds:List<String>,
        val comparisonCandidateCount:Int=0,val displayedComparisonCandidates:Int=0,val sameSizeComparisonCandidates:Int=0):
        KnowledgeAssetChatEvidence
    data class CrossOsWindowSummary(val region: String, val uniqueAnchor: Boolean,
        val matchedFields: Int, val equalFieldBytes: Int, val comparedFieldBytes: Int)
    data class CrossOsFlexFuelSummary(val candidateOs: Long, val windows: List<CrossOsWindowSummary>) {
        val matchedFields get() = windows.sumOf { it.matchedFields }
    }
    data class Comparison(val referenceSize:Int,val localSize:Int,val changedBytes:Int,val changedRanges:Int,
        val identical:Boolean,val regions:KnowledgeAssetAnalysis.RegionComparison,
        override val sourceIds:List<String>,val tables:KnowledgeTableComparison.Report = KnowledgeTableComparison.Report(KnowledgeTableComparison.Status.NO_REVIEWED_PAIR),
        val tableIdentity:KnowledgeTableIdentity.Report?=null,
        val privateDistribution:com.camarodiag.gen5.data.obd.CalibrationDifferenceDistribution?=null,
        val crossOsFlexFuel: CrossOsFlexFuelSummary? = null):KnowledgeAssetChatEvidence
    data class CandidateGroup(val kind:String,val rankedCount:Int,val closestCount:Int,val minimumChangedBytes:Int?,
        val differentSizeCount:Int,val unavailableCount:Int)
    data class Candidates(val localSize:Int,val candidateCount:Int,val attemptedCount:Int,val comparedCount:Int,
        val groups:List<CandidateGroup>,override val sourceIds:List<String>):KnowledgeAssetChatEvidence {
        val unattemptedCount:Int get()=candidateCount-attemptedCount
    }
    data class Corroboration(val report:KnowledgeTableCorroboration.Result):KnowledgeAssetChatEvidence {
        override val sourceIds:List<String> get()=emptyList()
    }
    data class Cohort(val report:com.camarodiag.gen5.data.obd.CalibrationCohortComparer.Report):KnowledgeAssetChatEvidence {
        override val sourceIds:List<String> get()=emptyList()
    }
    data class Structure(val report:KnowledgeBinaryStructure.Report):KnowledgeAssetChatEvidence {
        override val sourceIds:List<String> get()=emptyList()
    }
    /** Detached 2012 E39 segment differences only, never ECU BINs, VIN or offsets.
     * This may be explained by local documentary chat but must never become
     * an on-device model prompt or a candidate flash instruction. */
    data class SegmentComparison(
        val report:com.camarodiag.gen5.data.obd.Lfx2012SegmentEvidence.Report
    ):KnowledgeAssetChatEvidence {
        override val sourceIds:List<String> get()=emptyList()
    }
    /** Aggregate comparisons of a recognized 2012 LFX full and 160-byte-short
     * BIN. No source bytes, candidate VINs, URI, digest or flash permission.
     * This is documentary chat evidence only, not a generative model prompt. */
    data class CrossLengthSegmentComparison(
        val report:com.camarodiag.gen5.data.obd.Lfx2012SegmentEvidence.CrossLengthReport
    ):KnowledgeAssetChatEvidence {
        override val sourceIds:List<String> get()=emptyList()
    }
    /** Detached, aggregate-only GM DPS/SPAT/XSD source evidence.
     * Raw scripts, XML, ZIP members, names, hashes, addresses, VIN and
     * command bytes never enter this chat or an on-device model prompt. */
    data class GmDpsSource(
        val kind: Kind,
        val schemaVersion: String? = null,
        val numberedInstructionRecords: Int = 0,
        val templateCount: Int = 0,
        val calibrationDescriptionCount: Int = 0,
        val didWriteScopeChoices: Int = 0,
        val parameterSourceChoices: Int = 0,
        val psaEcoreMarked: Boolean = false,
        val moduleLabelMismatch: Boolean = false,
        val identicalToSuppliedSample: Boolean = false,
        val configurationElements: Int = 0,
        val configurationNumericFields: Int = 0,
        val configurationNumericFieldsTruncated: Boolean = false,
        val configurationTopicMatches: Int = 0
    ):KnowledgeAssetChatEvidence {
        enum class Kind { UTILITY_ARCHIVE, UTILITY_BINARY, SPAT_TEMPLATES,
            SPAT_DTM, CONFIGURATION_XSD, CONFIGURATION_DOCUMENT }
        override val sourceIds:List<String> get()=emptyList()
        val permitsEcuRead get()=false
        val permitsProgramming get()=false
        val provesFlexFuelActivation get()=false
        val provesVehicleMileage get()=false
    }

    /** Aggregate only; never raw VAT strings, offsets, identifiers or commands. */
    data class VatSource(val report:com.camarodiag.gen5.data.obd.VatStringTableReview.Report):KnowledgeAssetChatEvidence {
        override val sourceIds:List<String> get()=emptyList()
    }
    companion object {
        /** Convert the explicitly inspected local source to a safe AI
         * evidence summary. Refuse generic BIN/ZIP and malformed XSD files,
         * which cannot silently be treated as authenticated GM source. */
        fun gmDpsSource(
            inspection:com.camarodiag.gen5.data.obd.CalibrationFileInspection
        ):GmDpsSource {
            require(!inspection.valid && inspection.format in
                setOf(com.camarodiag.gen5.data.obd.CalibrationFileFormat.GM_DPS_UTILITY,
                    com.camarodiag.gen5.data.obd.CalibrationFileFormat.GM_DPS_CONFIG_SCHEMA,
                    com.camarodiag.gen5.data.obd.CalibrationFileFormat.EXTERNAL_DEFINITION))
            val schema=inspection.gmDpsSchemaEvidence
            val archive=inspection.gmDpsArchiveEvidence
            val binary=inspection.gmDpsStandaloneBinaryFraming
            val templates=inspection.gmDpsTemplateBundleEvidence
            val dtm=inspection.gmDpsTemplateEvidence
            val document=inspection.gmDpsDocumentEvidence
            val populated=listOf(schema,archive,binary,templates,dtm,document).count { it!=null }
            require(populated==1) { "Ambiguous or unsupported GM DPS source" }
            val result=when {
                document!=null -> {
                    require(inspection.format==com.camarodiag.gen5.data.obd.CalibrationFileFormat.EXTERNAL_DEFINITION &&
                        !inspection.maintenanceUtilityNotCalibration &&
                        document.schemaVersion in setOf("01.02.00","01.02.01","01.02.02","09.00.01","09.00.03") &&
                        document.elements in 2..20_000 && document.numericFields.size in 0..1024 &&
                        document.matchingDocumentaryTextNodes in 0..40_000 &&
                        document.matchingDocumentaryAttributes in 0..640_000 &&
                        !document.schemaValidated && !document.permitsProgramming)
                    GmDpsSource(GmDpsSource.Kind.CONFIGURATION_DOCUMENT,
                        schemaVersion=document.schemaVersion,
                        psaEcoreMarked=document.family==com.camarodiag.gen5.data.obd.DpsConfigurationDocumentReview.Family.PSA_MARKED_SCHEMA_FAMILY,
                        configurationElements=document.elements,
                        configurationNumericFields=document.numericFields.size,
                        configurationNumericFieldsTruncated=document.numericFieldsTruncated,
                        configurationTopicMatches=document.matchingDocumentaryTextNodes+document.matchingDocumentaryAttributes)
                }
                schema!=null -> {
                    require(inspection.format==com.camarodiag.gen5.data.obd.CalibrationFileFormat.GM_DPS_CONFIG_SCHEMA &&
                        !inspection.maintenanceUtilityNotCalibration &&
                        schema.schemaVersion in setOf("01.02.00","01.02.01","01.02.02",
                            "09.00.01","09.00.03") &&
                        schema.didWriteScopeChoices in setOf(0,3,7) &&
                        schema.parameterSourceChoices in setOf(0,12,14) &&
                        !schema.permitsProgramming)
                    GmDpsSource(GmDpsSource.Kind.CONFIGURATION_XSD,
                        schemaVersion=schema.schemaVersion,
                        didWriteScopeChoices=schema.didWriteScopeChoices,
                        parameterSourceChoices=schema.parameterSourceChoices,
                        psaEcoreMarked=schema.declaresPsaEcorePackage,
                        identicalToSuppliedSample=schema.matchesSuppliedOriginalBytes)
                }
                archive!=null -> {
                    require(inspection.maintenanceUtilityNotCalibration &&
                        archive.binary.sizeBytes in 1..4096 &&
                        archive.table.sizeBytes in 1..16384 &&
                        archive.binary.sha256.length==64 && archive.table.sha256.length==64 &&
                        !archive.permitsVehicleExecution)
                    GmDpsSource(GmDpsSource.Kind.UTILITY_ARCHIVE,
                        numberedInstructionRecords=archive.utilityFraming
                            ?.sequentialNumberedInstructions?:0,
                        moduleLabelMismatch=archive.moduleNameMismatch)
                }
                binary!=null -> {
                    require(inspection.maintenanceUtilityNotCalibration &&
                        binary.headerBytes==24 && binary.bytesPerInstruction==16 &&
                        binary.sequentialNumberedInstructions==7 &&
                        binary.remainingUninterpretedBytes==7 &&
                        !binary.permitsExecution)
                    GmDpsSource(GmDpsSource.Kind.UTILITY_BINARY,
                        numberedInstructionRecords=binary.sequentialNumberedInstructions)
                }
                templates!=null -> {
                    require(inspection.maintenanceUtilityNotCalibration &&
                        templates.templates==51 &&
                        templates.totalCalibrationDescriptions==1275 &&
                        !templates.permitsProgramming)
                    GmDpsSource(GmDpsSource.Kind.SPAT_TEMPLATES,
                        templateCount=templates.templates,
                        calibrationDescriptionCount=templates.totalCalibrationDescriptions,
                        identicalToSuppliedSample=templates.matchesSuppliedOriginalZipBytes)
                }
                else -> {
                    val one=requireNotNull(dtm)
                    require(inspection.maintenanceUtilityNotCalibration &&
                        one.declaredArchiveEntries in 1..51 &&
                        one.calibrationDescriptionCount==one.declaredArchiveEntries-1 &&
                        !one.permitsProgramming)
                    GmDpsSource(GmDpsSource.Kind.SPAT_DTM,
                        templateCount=1,calibrationDescriptionCount=one.calibrationDescriptionCount)
                }
            }
            return result
        }

        fun vatSource(report:com.camarodiag.gen5.data.obd.VatStringTableReview.Report):VatSource {
            val topics=com.camarodiag.gen5.data.obd.VatStringTableReview.Topic.entries.toSet()
            require(report.groups in 1..2_000_000 &&
                report.records in report.groups..report.groups*15 &&
                report.tableBytes in 8..512*1024*1024 &&
                report.tableBytes.toLong()>=report.records.toLong()*8 &&
                report.topics.keys==topics)
            require(report.topics.values.all{it.groups in 0..report.groups && it.frenchGroups in 0..it.groups})
            require(report.topics.values.sumOf{it.groups.toLong()}<=report.groups.toLong())
            require(report.topics.values.sumOf{it.frenchGroups.toLong()}<=
                (report.records-report.groups).toLong())
            report.dtc?.let { d ->
                require(d.lists in 1..10_000 && d.references in 1..2_000_000 &&
                    d.uniqueRecords in 1..minOf(d.references, 1_000_000))
                require(d.fiveCharCodes in 0..d.uniqueRecords && d.sevenCharCodes in 0..d.uniqueRecords &&
                    d.otherCodeShapes in 0..d.uniqueRecords &&
                    d.fiveCharCodes.toLong()+d.sevenCharCodes+d.otherCodeShapes==d.uniqueRecords.toLong())
                require(d.fiveCharMismatches in 0..d.fiveCharCodes &&
                    d.sevenCharMismatches in 0..d.sevenCharCodes && d.frenchDescriptions in 0..d.uniqueRecords)
            }
            val graph = report.graph?.let { g ->
                require(g.objects in 1..2_000_000 && g.arrays in 1..2_000_000 &&
                    g.objectFields in 0..g.objects*24 && g.arrayValues in 0..50_000_000)
                require(g.zeroStringFields in 0..g.objectFields && g.stringTaggedArrayReferences in 0..g.objectFields &&
                    g.zeroStringFields.toLong()+g.stringTaggedArrayReferences<=g.objectFields.toLong())
                require(g.zeroStringArrayValues in 0..g.arrayValues &&
                    g.typedArrayMismatches in 0..g.arrayValues &&
                    g.zeroStringArrayValues.toLong()+g.typedArrayMismatches<=g.arrayValues.toLong())
                require(g.moduleRows in 0..g.objects && g.topics.keys==
                    com.camarodiag.gen5.data.obd.VatObjectGraphReview.topicKeys.toSet())
                require(g.topics.values.all{it.engineRows in 0..g.moduleRows && it.otherRows in 0..g.moduleRows})
                require(g.topics.values.sumOf{it.engineRows.toLong()+it.otherRows}<=g.moduleRows.toLong())
                require(g.lfxT43Links in 0..g.objects && g.lfxFpcmLinks in 0..g.objects &&
                    g.zetaE39Conditions in 0..g.objects &&
                    g.lfxT43Links.toLong()+g.lfxFpcmLinks+g.zetaE39Conditions+g.moduleRows<=g.objects.toLong())
                if (report.topics.getValue(com.camarodiag.gen5.data.obd.VatStringTableReview.Topic.LFX_2012_RULE).groups==0)
                    require(g.lfxT43Links==0 && g.lfxFpcmLinks==0)
                val parents=g.parentAudit?.let { a ->
                    require(a.distinctParents in 0..g.objects && a.topics.keys==g.topics.keys)
                    require(a.topics.all { (topic,c) ->
                        c.dataLists in 0..a.distinctParents && c.freezeFrameLists in 0..c.dataLists &&
                        c.controlParameters in 0..a.distinctParents && c.otherParents in 0..a.distinctParents &&
                        c.dataLists.toLong()+c.controlParameters+c.otherParents<=a.distinctParents.toLong() &&
                        (g.topics.getValue(topic).engineRows>0 || c.dataLists+c.controlParameters+c.otherParents==0)
                    })
                    require(a.topics.values.sumOf { it.dataLists.toLong()+it.controlParameters+it.otherParents }>=a.distinctParents)
                    a.copy(topics=a.topics.toMap())
                }
                val definitions=g.definitionAudit?.let { a ->
                    require(a.topics.keys==com.camarodiag.gen5.data.obd.VatObjectGraphReview.DefinitionTopic.entries.toSet())
                    require(a.topics.values.all { c ->
                        c.labelRows in 0..g.moduleRows && c.distinctKeys in 0..c.labelRows &&
                        c.matchingDefinitions in 0..g.objects &&
                        (c.distinctKeys!=0 || c.matchingDefinitions==0)
                    })
                    require(a.topics.values.sumOf { it.labelRows.toLong() }<=g.moduleRows.toLong())
                    for (i in 0..5) require(a.topics.getValue(
                        com.camarodiag.gen5.data.obd.VatObjectGraphReview.DefinitionTopic.entries[i]).labelRows==
                        g.topics.getValue(com.camarodiag.gen5.data.obd.VatObjectGraphReview.topicKeys[i]).engineRows)
                    a.odometerAliases?.let { alias ->
                        val topics=a.topics
                        val bcm=topics.getValue(
                            com.camarodiag.gen5.data.obd.VatObjectGraphReview.DefinitionTopic.BCM_ODOMETER).matchingDefinitions
                        val ipc=topics.getValue(
                            com.camarodiag.gen5.data.obd.VatObjectGraphReview.DefinitionTopic.IPC_ODOMETER).matchingDefinitions
                        val ecm=topics.getValue(
                            com.camarodiag.gen5.data.obd.VatObjectGraphReview.DefinitionTopic.ECM_GENERIC_ODOMETER).matchingDefinitions
                        require(alias.sharedBcmIpc in 0..minOf(bcm,ipc) &&
                            alias.sharedBcmEcm in 0..minOf(bcm,ecm) &&
                            alias.sharedIpcEcm in 0..minOf(ipc,ecm) &&
                            alias.sharedAllThree in 0..minOf(
                                alias.sharedBcmIpc,alias.sharedBcmEcm,alias.sharedIpcEcm) &&
                            alias.uniqueDefinitionPositions ==
                                bcm+ipc+ecm-alias.sharedBcmIpc-alias.sharedBcmEcm-
                                alias.sharedIpcEcm+alias.sharedAllThree &&
                            alias.uniqueDefinitionPositions in maxOf(bcm,ipc,ecm)..g.objects)
                    }
                    a.copy(topics=a.topics.toMap())
                }
                val hvac=g.hvacAudit?.let { a ->
                    require(a.topics.keys==com.camarodiag.gen5.data.obd.VatObjectGraphReview.HvacTopic.entries.toSet())
                    require(a.topics.values.sumOf { it.moduleRows.toLong() }<=g.moduleRows.toLong())
                    require(a.topics.values.all { c ->
                        c.moduleRows in 0..g.moduleRows && c.distinctKeys in 0..c.moduleRows &&
                        c.matchingDefinitions in 0..g.objects && c.dataParents in 0..g.objects &&
                        c.controlParents in 0..g.objects && c.otherParents in 0..g.objects &&
                        c.controlParentsWithDefinition in 0..c.controlParents &&
                        (c.matchingDefinitions!=0 || c.controlParentsWithDefinition==0) &&
                        c.dataParents.toLong()+c.controlParents+c.otherParents<=g.objects.toLong() &&
                        (c.moduleRows!=0 || c.matchingDefinitions+c.dataParents+c.controlParents+c.otherParents==0) &&
                        (c.distinctKeys!=0 || c.matchingDefinitions==0)
                    })
                    a.copy(topics=a.topics.toMap())
                }
                g.copy(topics=g.topics.toMap(),parentAudit=parents,definitionAudit=definitions,hvacAudit=hvac,
                    localNumericEvidence=null,localSelectionEvidence=null,localFamilyEvidence=null)
            }
            report.functions?.let { f ->
                require(f.entries in 1..10_000 && f.libraryReferences in 0..f.entries &&
                    f.distinctNameGroups in 1..minOf(f.entries,report.groups) &&
                    f.distinctLibraryGroups in 0..minOf(f.libraryReferences,report.groups) &&
                    (f.libraryReferences==0)==(f.distinctLibraryGroups==0))
            }
            val directory=report.directory?.let { d ->
                require(d.rows in 1..500_000 && d.namedRows in 0..d.rows &&
                    d.propertyPairs in 1..2_000_000 && d.childGroups in 1..500_000 &&
                    d.camaro2012.size<=minOf(128,d.namedRows))
                require(d.camaro2012.all { o ->
                    o.questionGroups in 0..d.childGroups &&
                    o.engineChoices in 0..d.rows && o.transmissionChoices in 0..d.rows &&
                    o.engines.size<=o.engineChoices &&
                    (if(o.automatic)1 else 0)+(if(o.manual)1 else 0)<=o.transmissionChoices
                })
                d.copy(camaro2012=d.camaro2012.map { it.copy(engines=it.engines.toSet()) }, localPositions=null)
            }
            report.navigation?.let { n ->
                require(graph!=null && directory!=null && n.roots in 1..128 &&
                    n.states in n.roots..500_000 && n.directoryReferences in 0..500_000 &&
                    n.objectReferences in 0..500_000 &&
                    n.directoryReferences.toLong()+n.objectReferences in 1L..500_000L &&
                    n.distinctGraphReferences in 0..n.objectReferences &&
                    n.indexedStates in 0..minOf(n.states,n.distinctGraphReferences) &&
                    (n.distinctGraphReferences==0)==(n.objectReferences==0) &&
                    (n.indexedStates==0)==(n.distinctGraphReferences==0) &&
                    n.ecuIdReferences in 0..n.objectReferences &&
                    n.e39References in 0..n.ecuIdReferences && n.e39aReferences in 0..n.ecuIdReferences &&
                    n.bothFamilyReferences in 0..minOf(n.e39References,n.e39aReferences) &&
                    n.e39References.toLong()+n.e39aReferences-n.bothFamilyReferences<=n.ecuIdReferences)
            }
            // The displayed edition is a whitelisted string from the local archive,
            // not aggregate diagnostic evidence; keep it out of the AI packet.
            return VatSource(report.copy(topics=report.topics.toMap(),graph=graph,
                directory=directory,declaredEdition=null,sourceVatSha256=null,sourceVatBytes=null))
        }

        /** One candidate byte is in EngineDiag, the other fourteen in
         * Engine. Reject contradictory documentary counts; these are file
         * positions only and never verified FlexFuel parameter semantics. */
        private fun candidateCountsFitSegments(
            rows: List<com.camarodiag.gen5.data.obd.Lfx2012SegmentEvidence.Difference>,
            candidateDifferences: Int
        ): Boolean {
            val diagnostic = rows.singleOrNull { it.segment == "EngineDiag" } ?: return false
            val engine = rows.singleOrNull { it.segment == "Engine" } ?: return false
            return candidateDifferences in 0..15 &&
                candidateDifferences <=
                minOf(1, diagnostic.changedBytes) + minOf(14, engine.changedBytes)
        }

        /** The observed A/B marker strings differ in 4 Speedo, 5 EngineDiag
         * and 1 Engine ASCII bytes. A detached aggregate cannot legitimately
         * report fewer differences when it claims different recognized variants. */
        private fun variantCountsFitSegments(
            rows: List<com.camarodiag.gen5.data.obd.Lfx2012SegmentEvidence.Difference>,
            first: String,
            second: String
        ): Boolean {
            if (first == second) return true
            return mapOf("Speedo" to 4, "EngineDiag" to 5, "Engine" to 1)
                .all { (segment, minimum) ->
                    (rows.singleOrNull { it.segment == segment }?.changedBytes ?: -1) >= minimum
                }
        }

        fun crossLengthSegmentComparison(
            report:com.camarodiag.gen5.data.obd.Lfx2012SegmentEvidence.CrossLengthReport
        ):CrossLengthSegmentComparison {
            val windows=com.camarodiag.gen5.data.obd.Lfx2012SegmentEvidence.windows
            val sizes=setOf(3_145_728,3_145_568)
            require(report.referenceSize in sizes && report.candidateSize in sizes &&
                report.referenceSize != report.candidateSize)
            require(report.referenceMissingPrefixBytes==3_145_728-report.referenceSize &&
                report.candidateMissingPrefixBytes==3_145_728-report.candidateSize)
            require(report.commonLogicalStart==160 && report.comparedLogicalBytes==3_145_568)
            require(report.referenceVariant in setOf("2012_CAL_A","2012_CAL_B") &&
                report.candidateVariant in setOf("2012_CAL_A","2012_CAL_B"))
            require(report.namedSegments.size==windows.size &&
                report.namedSegments.map{it.segment}==windows.map{it.name})
            require(report.namedSegments.indices.all { i ->
                report.namedSegments[i].changedBytes in
                    0..(windows[i].logicalEndExclusive-windows[i].logicalStart)
            })
            require(variantCountsFitSegments(report.namedSegments, report.referenceVariant, report.candidateVariant))
            require(report.precalibrationDifferentBytes in 0..(131_072-160))
            // Both full and short recognized layouts physically contain all
            // fifteen experimental bytes. This is a count, never an ECU field
            // definition or a data dump for a generative model.
            require(report.experimentalWindowComparedBytes==15 &&
                candidateCountsFitSegments(report.namedSegments, report.experimentalWindowDifferentBytes))
            val total=report.precalibrationDifferentBytes+report.namedSegments.sumOf{it.changedBytes}
            require(total in 0..report.comparedLogicalBytes)
            return CrossLengthSegmentComparison(report.copy(namedSegments=report.namedSegments.toList()))
        }

        fun segmentComparison(
            report:com.camarodiag.gen5.data.obd.Lfx2012SegmentEvidence.Report
        ):SegmentComparison {
            val windows=com.camarodiag.gen5.data.obd.Lfx2012SegmentEvidence.windows
            require(report.fileSize in setOf(3_145_728,3_145_568))
            require(report.sourcePrefixMissingBytes==(if(report.fileSize==3_145_568)160 else 0))
            require(report.sourceVariantA in setOf("2012_CAL_A","2012_CAL_B") &&
                report.sourceVariantB in setOf("2012_CAL_A","2012_CAL_B"))
            require(report.namedSegments.size==windows.size &&
                report.namedSegments.map{it.segment}==windows.map{it.name})
            require(report.namedSegments.indices.all { i ->
                report.namedSegments[i].changedBytes in 0 until
                    (windows[i].logicalEndExclusive-windows[i].logicalStart+1)
            })
            require(variantCountsFitSegments(report.namedSegments, report.sourceVariantA, report.sourceVariantB))
            require(report.precalibrationDifferentBytes in 0..(131_072-report.sourcePrefixMissingBytes))
            require(report.experimentalWindowComparedBytes==15 &&
                candidateCountsFitSegments(report.namedSegments, report.experimentalWindowDifferentBytes))
            return SegmentComparison(report.copy(namedSegments=report.namedSegments.toList()))
        }

        /** Convert a completed private archive comparison to the existing detached chat format.
         * Neither the operator-assigned fuel role nor raw positions prove table identity. */
        fun privateArchive(report:com.camarodiag.gen5.data.obd.CalibrationComparison,
            crossOs: E39FlexFuelBinaryEvidence.CrossOsAnchorReport? = null):Comparison {
            // Detach counts only; no source offsets, raw values, hashes or
            // live ECU identity pass into the documentary chat.
            val summary = crossOs?.let { evidence ->
                require(evidence.candidateOs in setOf(12655008L, 12644447L, 12654753L))
                require(evidence.windows.map { it.region } == listOf("Engine", "EngineDiag"))
                CrossOsFlexFuelSummary(evidence.candidateOs, evidence.windows.map { window ->
                    val unique = window.candidateWindowOffset != null
                    val expectedFields = if (window.region == "Engine") 6 else 1
                    val expectedBytes = if (window.region == "Engine") 14 else 1
                    require(window.matchCounts.size == 3 && window.matchCounts.all { it >= 0 })
                    require(if (unique) window.matchCounts.all { it == 1 } &&
                        window.fields.size == expectedFields &&
                        window.fields.sumOf { it.length } == expectedBytes
                    else window.fields.isEmpty())
                    require(window.fields.all { it.equalBytes in 0..it.length })
                    CrossOsWindowSummary(window.region, unique, window.fields.size,
                        window.fields.sumOf { it.equalBytes }, window.fields.sumOf { it.length })
                })
            }
            require(report.referenceSize in 1L..KnowledgeAssetCrypto.MAX.toLong() &&
                report.modifiedSize in 1L..KnowledgeAssetCrypto.MAX.toLong())
            require(report.comparedBytes==minOf(report.referenceSize,report.modifiedSize))
            require(report.appendedBytes==maxOf(0L,report.modifiedSize-report.referenceSize))
            require(report.missingBytes==maxOf(0L,report.referenceSize-report.modifiedSize))
            require(report.changedBytes in 0L..report.comparedBytes && report.omittedRangeCount>=0)
            val ranges=report.changedRanges.size.toLong()+report.omittedRangeCount
            require(ranges<=Int.MAX_VALUE)
            return Comparison(report.referenceSize.toInt(),report.modifiedSize.toInt(),
                report.changedBytes.toInt(),ranges.toInt(),report.identical,
                KnowledgeAssetAnalysis.RegionComparison(KnowledgeAssetAnalysis.RegionStatus.NO_REVIEWED_LAYOUT),
                emptyList(),privateDistribution=report.distribution,crossOsFlexFuel=summary).also{KnowledgeAssetInsights.analyze(it)}
        }
        fun validateCandidates(report:Candidates):Candidates {
            require(report.localSize in 1..KnowledgeAssetDownload.MOBILE_MAX &&
                report.candidateCount>=0 && report.attemptedCount in 0..minOf(12,report.candidateCount) &&
                report.comparedCount in 0..report.attemptedCount)
            require(report.groups.map{it.kind}.toSet()==setOf("firmware","calibration") && report.groups.size==2)
            for(group in report.groups){
                require(group.rankedCount in 0..report.attemptedCount &&
                    group.differentSizeCount in 0..report.attemptedCount &&
                    group.unavailableCount in 0..report.attemptedCount)
                if(group.rankedCount==0)require(group.closestCount==0&&group.minimumChangedBytes==null)
                else require(group.closestCount in 1..group.rankedCount &&
                    group.minimumChangedBytes!=null && group.minimumChangedBytes in 0..report.localSize)
            }
            require(report.groups.sumOf{it.rankedCount+it.differentSizeCount}==report.comparedCount)
            require(report.groups.sumOf{it.rankedCount+it.differentSizeCount+it.unavailableCount}==report.attemptedCount)
            return report.copy(groups=report.groups.toList(),sourceIds=report.sourceIds.toList())
        }
        fun candidates(report:KnowledgeAssetCandidates.Report,catalog:KnowledgeAssetCatalog):Candidates {
            val successful=report.groups.flatMap{it.ranked+it.unranked.filter{row->row.comparison!=null}}
            val refIds=successful.flatMap{row->catalog.bindings.single{it.id==row.lead.bindingId}.references}.toSet()
            return Candidates(report.identification.localSize,report.identification.comparisonCandidateCount,
                report.attemptedCount,report.comparedCount,report.groups.map{g->
                    CandidateGroup(g.kind,g.ranked.size,g.closestCount,g.ranked.firstOrNull()?.comparison?.changedBytes,
                        g.unranked.count{it.comparison!=null},g.unranked.count{it.comparison==null})
                },catalog.references.filter{it.id in refIds}.flatMap{it.sourceIds}.distinct().take(64)).let(::validateCandidates)
        }
        fun identification(report:KnowledgeAssetAnalysis.Identification)=Identification(report.localSize,
            report.matchedReferenceCount,report.matches.count{it.scope==KnowledgeAssetAnalysis.Scope.MATCH},
            report.matches.count{it.scope==KnowledgeAssetAnalysis.Scope.UNKNOWN},
            report.matches.count{it.scope==KnowledgeAssetAnalysis.Scope.OTHER},report.matches.size,
            report.exactScopeSameSizeObjects,report.exactScopeOtherSizeObjects,
            report.matches.flatMap{it.reference.sourceIds}.distinct().take(64),report.comparisonCandidateCount,
            report.comparisonCandidates.size,report.comparisonCandidates.count{it.sameSize})
        fun comparison(report:AssetComparison,referenceSources:List<String>)=Comparison(
            report.referenceSize,report.observedSize,report.changedBytes,report.changedRanges,report.identical,
            report.referenceRegions.copy(regions=report.referenceRegions.regions.toList(),
                sourceIds=report.referenceRegions.sourceIds.toList()),
            (report.tableComparison.sourceIds+report.referenceRegions.sourceIds+referenceSources).distinct().take(64),
            report.tableComparison.copy(tables=report.tableComparison.tables.toList(),sourceIds=report.tableComparison.sourceIds.toList()),
            report.tableIdentity?.let{it.copy(rows=it.rows.toList())}).also{KnowledgeAssetInsights.analyze(it)}
    }
}
