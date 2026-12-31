package com.camarodiag.gen5.knowledge

import org.junit.Assert.*
import org.junit.Test

class KnowledgeChatTest {
    private val source=KnowledgeSource("fixture","Fixture","Synthetic source","https://example.invalid/ref")
    private val ref=KnowledgeReference(source,"Fixture")
    private val context=KnowledgeContext("Chevrolet","Camaro",2012,"LFX")
    private fun entry(code:String)=KnowledgeEntry(code,"dtc:$code",
        mapOf("make" to "Chevrolet","model" to "Camaro","year_from" to "2012","year_to" to "2012","engine" to "LFX"),
        listOf(code),KnowledgeText("Fixture ratés","Fixture misfire"),KnowledgeText("Fixture","Fixture"),listOf(ref))
    private val corpus=KnowledgeCorpus(1,listOf(entry("P0300"),entry("P0301")))
    @Test fun flexFuelWriteMethodQuestionsAreDocumentaryAndCannotSendEcuCommands() {
        for(q in listOf(
            "Quelle méthode d'écriture FlexFuel par OBD sur E39 ?",
            "Comment écrire les paramètres flexfuel sur E39 par OBD ?",
            "How does FlexFuel writing work over OBD on E39?"
        )) {
            val parsed = KnowledgeChat.parse(q)
            assertEquals(KnowledgeChat.Intent.FLEXFUEL_WRITE_METHOD, parsed.intent)
            val answer = KnowledgeChat.answer(corpus, context, parsed, null)
            assertNotNull(answer.flexFuelWriteMethod)
            assertNull(answer.flexFuelWriteMethod!!.targetOsMatchesReference)
            assertFalse(answer.flexFuelWriteMethod!!.isExecutableObdWritePlan)
            assertEquals(emptyList<KnowledgeHit>(), answer.hits)
        }
        // Commands and unrelated programming questions are still refused.
        assertEquals(KnowledgeChat.Intent.EXECUTION_UNAVAILABLE,
            KnowledgeChat.parse("Active le FlexFuel").intent)
        assertEquals(KnowledgeChat.Intent.EXECUTION_UNAVAILABLE,
            KnowledgeChat.parse("Flasher le calculateur").intent)

        val q = KnowledgeChat.parse("Quelle méthode écriture flexfuel OBD E39 ?")
        val mismatched = KnowledgeChat.answer(corpus, context, q, null,
            observedOsId=12655008L)
        assertEquals(false, mismatched.flexFuelWriteMethod?.targetOsMatchesReference)
        assertFalse(requireNotNull(mismatched.flexFuelWriteMethod).isExecutableObdWritePlan)
        val matching = KnowledgeChat.answer(corpus, context, q, null,
            observedOsId=12648907L)
        assertEquals(true, matching.flexFuelWriteMethod?.targetOsMatchesReference)
        assertFalse(requireNotNull(matching.flexFuelWriteMethod).isExecutableObdWritePlan)

        val other = KnowledgeContext("Chevrolet", "Corvette", 2012, "LS3")
        assertNull(KnowledgeChat.answer(corpus, other, q, null).flexFuelWriteMethod)
    }

    @Test fun freeTextDoesNotEstablishObservedFaultsOrCombination(){
        val first=KnowledgeChat.answer(corpus,context,KnowledgeChat.parse("Que signifie p0300 ?"),null)
        assertEquals(setOf("P0300"),first.queryCodes)
        val hit=first.hits.single()
        assertTrue(hit.matchedDtcs.isEmpty())
        assertFalse(hit.conditionMet)
        assertEquals(KnowledgeApplicability.UNKNOWN,hit.applicability)
        assertEquals(listOf(ref),KnowledgeChat.answer(corpus,context,KnowledgeChat.parse("Sources"),first).sources)
        assertTrue(KnowledgeChat.answer(corpus,context,KnowledgeChat.parse("Que vérifier ?"),first).checks.contains(KnowledgeDialogue.Check.COMBINATION))
        val next=KnowledgeChat.answer(corpus,context,KnowledgeChat.parse("Et P0301 ?"),first)
        assertEquals(setOf("P0301"),next.queryCodes)
        assertEquals("P0301",next.hits.single().entry.id)
    }
    @Test fun rejectsObviousPrivateIdentifiersAndRoutesExecutionToUnavailable(){
        for(input in listOf("","x".repeat(513),"2G1FA1E3XC0000001","test@example.invalid","https://example.invalid"))
            assertThrows(IllegalArgumentException::class.java){KnowledgeChat.parse(input)}
        assertEquals(KnowledgeChat.Intent.EXECUTION_UNAVAILABLE,KnowledgeChat.parse("Effacer P0300").intent)
        assertEquals(KnowledgeChat.Intent.IDENTITY,KnowledgeChat.parse("CALID connu ?").intent)
        assertEquals(KnowledgeChat.Intent.HELP,KnowledgeChat.parse("Bonjour").intent)
        assertTrue(KnowledgeChat.answer(corpus,context,KnowledgeChat.parse("Sources"),null).noPriorContext)
    }
    @Test fun mapChangeQuestionsUseExplicitlySharedFileEvidenceAndSummaryDoesNotReuseDetachedFile(){
        val report=KnowledgeAssetChatEvidence.Comparison(100,100,0,0,true,
            KnowledgeAssetAnalysis.RegionComparison(KnowledgeAssetAnalysis.RegionStatus.NO_REVIEWED_LAYOUT),
            emptyList())
        for(q in listOf("Les cartographies essence ont-elles changé ?","Les tables de couple ont-elles changé ?",
            "Have the power maps changed?","Quelles cartographies ont changé ?")){
            val query=KnowledgeChat.parse(q)
            assertEquals(q,KnowledgeChat.Intent.FILE_ANALYSIS,query.intent)
            assertNull(KnowledgeChat.answer(corpus,context,query,null).fileEvidence)
            val result=KnowledgeChat.answer(corpus,context,query,null,fileEvidence=report)
            assertEquals(report,result.fileEvidence)
            val summary=KnowledgeChat.parse("Résumé")
            assertEquals(report,KnowledgeChat.answer(corpus,context,summary,result,fileEvidence=report).fileEvidence)
            assertTrue(KnowledgeChat.answer(corpus,context,summary,result).noPriorContext)
            assertTrue(KnowledgeChat.answer(corpus,context,summary,result,fileEvidence=report.copy(
                identical=false,changedBytes=1,changedRanges=1)).noPriorContext)
        }
        assertEquals(KnowledgeChat.Intent.EXECUTION_UNAVAILABLE,KnowledgeChat.parse("Modifier les cartographies essence").intent)
    }
    @Test fun controllerFamilyQuestionsRequirePhysicalIdentityInsteadOfGuessing(){
        for(q in listOf("E39 ou E39A ?","Quel calculateur E39 ai-je ?","Which ECU family?","E39A","Quelle version E39A ?")){
            val parsed=KnowledgeChat.parse(q)
            assertEquals(q,KnowledgeChat.Intent.IDENTITY,parsed.intent)
            val answer=KnowledgeChat.answer(corpus,context,parsed,null)
            assertTrue(answer.requiresIdentity)
            assertNull(answer.familyAssessment)
            assertTrue(answer.assets.isEmpty())
        }
        assertEquals(KnowledgeChat.Intent.FLEXFUEL_COVERAGE,KnowledgeChat.parse("Tables documentées E39A").intent)
        assertEquals(KnowledgeChat.Intent.EXECUTION_UNAVAILABLE,KnowledgeChat.parse("Activer FlexFuel E39").intent)
    }
    @Test fun physicallyObservedOsIdIsEnoughForDocumentaryIdentityLookup(){
        fun reference(id:String,family:String,os:String)=AssetReference(id,"firmware","bin","GM",family,"ECM",
            "HW","SW",os,emptyList(),listOf(AssetVariant("Chevrolet","Camaro",2012,2012,listOf("gasoline"),
                "LFX",scopeRestricted=false)),listOf(source.id),"manufacturer")
        val data=corpus.copy(assets=KnowledgeAssetCatalog(references=listOf(
            reference("a","E39","12648907"),reference("b","E39A","12648908"))),
            sourceIndex=mapOf(source.id to ref))
        val query=KnowledgeChat.parse("E39 ou E39A ?")
        val result=KnowledgeChat.answer(data,context,query,null,observedOsId=12648907L)
        assertFalse(result.requiresIdentity)
        assertEquals(12648907L,result.observedOsId)
        assertEquals(listOf("E39"),requireNotNull(result.familyAssessment).candidates)
        assertEquals(listOf(ref),result.sources)
        assertFalse(result.familyAssessment!!.hardwareConfirmed)
        assertTrue(result.identityLeads.isEmpty())
        assertTrue(KnowledgeChat.answer(data,context,query,null,observedOsId=0).requiresIdentity)
        val unknown=KnowledgeChat.answer(data,context,query,null,observedOsId=12648909L)
        assertFalse(unknown.requiresIdentity)
        assertTrue(requireNotNull(unknown.familyAssessment).candidates.isEmpty())
        val fuel=KnowledgeChat.answer(data,context,KnowledgeChat.parse("Paramètre FlexFuel ?"),null,observedOsId=12648907L)
        assertEquals(12648907L,requireNotNull(fuel.fuelTableEvidence).observedOsId)
        assertTrue(fuel.fuelActivationUndetermined)
        assertTrue(KnowledgeChat.answer(data,context,KnowledgeChat.parse("OSID connu 12648907"),null).requiresIdentity)
        val publicOnly=KnowledgeChat.answer(corpus,context,query,null,observedOsId=12648907L)
        val assessment=requireNotNull(publicOnly.familyAssessment)
        assertEquals(listOf("E39"),assessment.candidates)
        assertEquals(2,assessment.publicOsReferences.size)
        assertTrue(assessment.sourceIds.isEmpty())
        assertFalse(assessment.hardwareConfirmed)
        assertEquals(assessment,KnowledgeChat.answer(corpus,context,KnowledgeChat.parse("Sources"),publicOnly,
            observedOsId=12648907L).familyAssessment)
        val conflict=KnowledgeChat.answer(corpus,context,query,null,observedOsId=12655860L)
        assertTrue(requireNotNull(conflict.familyAssessment).ambiguous)
        assertEquals(listOf("E39","E39A"),conflict.familyAssessment!!.candidates)
        for(q in listOf("Sources","Que vérifier ?","Fais un résumé")){
            val followup=KnowledgeChat.answer(corpus,context,KnowledgeChat.parse(q),conflict,observedOsId=12655860L)
            assertFalse(q,followup.noPriorContext)
            assertEquals(q,conflict.familyAssessment,followup.familyAssessment)
            assertEquals(q,12655860L,followup.observedOsId)
            assertFalse(requireNotNull(followup.familyAssessment).hardwareConfirmed)
        }
        val missing=KnowledgeChat.answer(corpus,context,query,null)
        assertTrue(KnowledgeChat.answer(corpus,context,KnowledgeChat.parse("Résumé"),missing).noPriorContext)
    }
    @Test fun firmwareQuestionUsesExactSelectedVehicleAndSourceIndex(){
        fun reference(id:String,engine:String)=AssetReference(id,"firmware","bin","GM","E39","ECM",
            null,"SW",null,emptyList(),listOf(AssetVariant("Chevrolet","Camaro",2012,2012,listOf("gasoline"),engine)),listOf(source.id),"manufacturer")
        val unrelated=(1..100).map{reference("other.$it","LS3")}
        val exact=reference("fixture.match","LFX")
        val c=corpus.copy(assets=KnowledgeAssetCatalog(references=unrelated+exact))
        val result=KnowledgeChat.answer(c,context,KnowledgeChat.parse("Quels firmwares ?"),null)
        assertEquals("fixture.match",result.assets.single().reference.id)
        assertEquals(listOf(ref),result.sources)
        assertTrue(KnowledgeChat.answer(c,context.copy(year=2014),KnowledgeChat.parse("Quels firmwares ?"),null).assets.isEmpty())
    }
    @Test fun bilingualSummaryReusesOnlyPreviousDiagnosticEvidence(){
        val first=KnowledgeChat.answer(corpus,context,KnowledgeChat.parse("P0300"),null)
        for(question in listOf("Fais un résumé","Explique ces résultats","Quelles sont les causes possibles ?","Explain these results","Diagnostic summary")){
            val parsed=KnowledgeChat.parse(question)
            assertEquals(KnowledgeChat.Intent.SUMMARY,parsed.intent)
            val summary=KnowledgeChat.answer(corpus,context,parsed,first)
            assertEquals(first.copy(intent=KnowledgeChat.Intent.SUMMARY),summary)
            assertFalse(summary.noPriorContext)
            assertTrue(summary.hits.all{it.matchedDtcs.isEmpty()&&!it.conditionMet})
            assertTrue(KnowledgeChat.answer(corpus,context,parsed,null).noPriorContext)
            val catalogue=KnowledgeChat.answer(corpus,context,KnowledgeChat.parse("Quels firmwares ?"),first)
            assertTrue(KnowledgeChat.answer(corpus,context,parsed,catalogue).noPriorContext)
        }
        assertEquals(KnowledgeChat.Intent.DIAGNOSE,KnowledgeChat.parse("Résumé P0301").intent)
    }

    @Test fun flexFuelQuestionUsesExactTopicsAndNeverClaimsPhysicalMeasurement(){
        val scope=entry("P0300").scope
        fun fuel(id:String,topic:String)=KnowledgeEntry(id,topic,scope,emptyList(),
            KnowledgeText("Fixture","Fixture"),KnowledgeText("Limite","Limit"),listOf(ref))
        val data=corpus.copy(entries=corpus.entries+listOf(fuel("fuel","flexfuel"),
            fuel("ethanol","pid:01:52"),fuel("temperature","pid:01:05")))
        val result=KnowledgeChat.answer(data,context,KnowledgeChat.parse("E85 ?"),null)
        assertEquals(setOf("fuel","ethanol"),result.hits.map{it.entry.id}.toSet())
        assertTrue(result.hits.all{it.applicability==KnowledgeApplicability.UNKNOWN&&!it.conditionMet})
        assertEquals(2,result.coverage?.totalDocumentaryMatches)
        assertEquals(listOf(ref),result.sources)
        assertEquals(setOf("P0300"),KnowledgeChat.parse("E85 P0300").queryCodes)
    }
    @Test fun activationStatusQuestionsCannotBeConfusedWithCalibrationCatalogueOrWrite(){
        for(q in listOf("Ma cartographie FlexFuel est-elle activée ?","Is my E85 calibration enabled?",
            "État FlexFuel","FlexFuel désactivé ?","FlexFuel actif ?")){
            val query=KnowledgeChat.parse(q)
            assertEquals(KnowledgeChat.Intent.DIAGNOSE,query.intent)
            assertTrue(query.fuelActivationQuestion)
            assertEquals(setOf("flexfuel","pid:01:51","pid:01:52"),query.fuelTopics)
            val result=KnowledgeChat.answer(corpus,context,query,null)
            assertTrue(result.fuelActivationUndetermined)
            assertTrue(result.assets.isEmpty())
            assertTrue(result.queryCodes.isEmpty())
            assertTrue(result.hits.all{!it.conditionMet})
        }
        for (command in listOf("Activer FlexFuel", "Désactive FlexFuel", "FlexFuel actif ? puis active FlexFuel")) {
            assertEquals(command, KnowledgeChat.Intent.EXECUTION_UNAVAILABLE, KnowledgeChat.parse(command).intent)
        }
        assertEquals(KnowledgeChat.Intent.CALIBRATION,KnowledgeChat.parse("Quelles cartographies E85 ?").intent)
        assertFalse(KnowledgeChat.parse("E85 ?").fuelActivationQuestion)
    }
    @Test fun activationParameterQuestionsIncludeDocumentaryInventoryWithoutPhysicalClaim(){
        for(q in listOf("Paramètre FlexFuel ?","Quel paramètre d’activation FlexFuel ?","E85 enable switch?")){
            val query=KnowledgeChat.parse(q)
            assertTrue(q,query.fuelActivationQuestion)
            val answer=KnowledgeChat.answer(corpus,context,query,null)
            val report=requireNotNull(answer.fuelTableEvidence)
            assertNull(report.observedOsId)
            assertTrue(report.rows.isEmpty())
            assertFalse(report.activationVerified)
            assertTrue(answer.fuelActivationUndetermined)
            for(followup in listOf("Sources","Que vérifier ?","Fais un résumé"))
                assertEquals(report,KnowledgeChat.answer(corpus,context,KnowledgeChat.parse(followup),answer).fuelTableEvidence)
        }
        assertNull(KnowledgeChat.answer(corpus,context,KnowledgeChat.parse("P0300"),null).fuelTableEvidence)
    }
    @Test fun activationUncertaintySurvivesSourceAndCheckFollowups(){
        for(q in listOf("Le FlexFuel fonctionne-t-il ?", "FlexFuel en service ?", "Is FlexFuel on?", "E85 off?")){
            val parsed=KnowledgeChat.parse(q)
            assertTrue(q,parsed.fuelActivationQuestion)
            val result=KnowledgeChat.answer(corpus,context,parsed,null)
            assertTrue(result.fuelActivationUndetermined)
            for(followup in listOf("Sources","Que vérifier ?","Fais un résumé")){
                val answer=KnowledgeChat.answer(corpus,context,KnowledgeChat.parse(followup),result)
                assertTrue(followup,answer.fuelActivationUndetermined)
                assertFalse(answer.noPriorContext)
                assertTrue(answer.hits.all{!it.conditionMet})
            }
        }
        val ordinary=KnowledgeChat.answer(corpus,context,KnowledgeChat.parse("P0300"),null)
        assertFalse(KnowledgeChat.answer(corpus,context,KnowledgeChat.parse("Que vérifier ?"),ordinary).fuelActivationUndetermined)
        assertEquals(KnowledgeChat.Intent.EXECUTION_UNAVAILABLE,KnowledgeChat.parse("Activer FlexFuel").intent)
        assertEquals(KnowledgeChat.Intent.EXECUTION_UNAVAILABLE,KnowledgeChat.parse("Deactivate FlexFuel").intent)
    }
    @Test fun flexFuelCoverageIsIndependentOfPreviousDiagnosisAndDoesNotAssumeFuel(){
        for(q in listOf("Couverture FlexFuel","Tables documentées E39A","E85 documentary coverage")){
            val parsed=KnowledgeChat.parse(q)
            assertEquals(KnowledgeChat.Intent.FLEXFUEL_COVERAGE,parsed.intent)
            val result=KnowledgeChat.answer(corpus,context,parsed,null)
            assertTrue(requireNotNull(result.flexFuelCoverage).rows.isEmpty())
            assertTrue(result.checks.contains(KnowledgeDialogue.Check.INSUFFICIENT))
            assertTrue(result.sources.isEmpty())
        }
        assertEquals(KnowledgeChat.Intent.DIAGNOSE,KnowledgeChat.parse("E85 P0300").intent)
    }
    @Test fun coverageFollowupIsScopedToPreviousDiagnosticQuestion(){
        val first=KnowledgeChat.answer(corpus,context,KnowledgeChat.parse("P0300 P0123"),null)
        val report=requireNotNull(first.coverage)
        assertTrue(report.questionOnly)
        assertFalse(report.vehicleVerified)
        assertEquals(KnowledgeCoverage.Status.NO_MATCHING_REFERENCE,report.codes.single{it.code=="P0123"}.status)
        assertEquals(KnowledgeCoverage.Status.DOCUMENTED_SCOPE,report.codes.single{it.code=="P0300"}.status)
        for(question in listOf("Couverture documentaire","Connaissances manquantes","What information is missing")){
            val query=KnowledgeChat.parse(question)
            assertEquals(KnowledgeChat.Intent.COVERAGE,query.intent)
            assertEquals(report,KnowledgeChat.answer(corpus,context,query,first).coverage)
            assertTrue(KnowledgeChat.answer(corpus,context,query,null).noPriorContext)
            val catalogue=KnowledgeChat.answer(corpus,context,KnowledgeChat.parse("Quels firmwares ?"),first)
            assertNull(KnowledgeChat.answer(corpus,context,query,catalogue).coverage)
        }
    }


    @Test fun symptomRefinementKeepsOnlyPreviousQuestionCodesAndCannotCreatePhysicalEvidence(){
        val first=KnowledgeChat.answer(corpus,context,KnowledgeChat.parse("P0300"),null)
        val query=KnowledgeChat.parse("Symptôme ratés à froid")
        assertTrue(query.refinePrevious)
        assertTrue(query.queryCodes.isEmpty())
        val result=KnowledgeChat.answer(corpus,context,query,first)
        assertEquals(setOf("P0300"),result.queryCodes)
        assertEquals(listOf("P0300"),result.hits.map{it.entry.id})
        assertTrue(result.hits.all{it.matchedDtcs.isEmpty()&&!it.conditionMet})
        assertTrue(KnowledgeChat.answer(corpus,context,query,null).noPriorContext)
        val next=KnowledgeChat.answer(corpus,context,KnowledgeChat.parse("Symptôme P0301 à chaud"),first)
        assertEquals(setOf("P0301"),next.queryCodes)
        assertEquals(listOf("P0301"),next.hits.map{it.entry.id})
        assertTrue(KnowledgeChat.answer(corpus,context,query,next).queryCodes==setOf("P0301"))
        assertTrue(KnowledgeChat.answer(corpus,context,query,first.copy(applicationHelpOnly=true)).noPriorContext)
        assertEquals(KnowledgeChat.Intent.EXECUTION_UNAVAILABLE,KnowledgeChat.parse("Symptôme effacer P0300").intent)
    }
    @Test fun followupsInvalidateDetachedFileAndChangedObservedOs(){
        val report=KnowledgeAssetChatEvidence.Comparison(100,100,0,0,true,
            KnowledgeAssetAnalysis.RegionComparison(KnowledgeAssetAnalysis.RegionStatus.NO_REVIEWED_LAYOUT),
            emptyList())
        val file=KnowledgeChat.answer(corpus,context,KnowledgeChat.parse("Analyse du fichier"),null,fileEvidence=report)
        val sources=KnowledgeChat.parse("Sources")
        val checks=KnowledgeChat.parse("Que vérifier ?")
        val attached=KnowledgeChat.answer(corpus,context,sources,file,fileEvidence=report)
        assertFalse(attached.noPriorContext)
        assertEquals(report,attached.fileEvidence)
        for(query in listOf(sources,checks,KnowledgeChat.parse("Résumé"))){
            assertTrue(KnowledgeChat.answer(corpus,context,query,file).noPriorContext)
            assertTrue(KnowledgeChat.answer(corpus,context,query,file,
                fileEvidence=report.copy(identical=false,changedBytes=1,changedRanges=1)).noPriorContext)
        }
        assertTrue(KnowledgeChat.answer(corpus,context,checks,attached).noPriorContext)
        val fuel=KnowledgeChat.answer(corpus,context,KnowledgeChat.parse("Paramètre FlexFuel ?"),null,
            observedOsId=12648907L)
        assertEquals(12648907L,fuel.observedOsId)
        for(query in listOf(sources,checks,KnowledgeChat.parse("Résumé"))){
            val same=KnowledgeChat.answer(corpus,context,query,fuel,observedOsId=12648907L)
            assertFalse(same.noPriorContext)
            assertEquals(fuel.fuelTableEvidence,same.fuelTableEvidence)
            for(os in listOf(null,0L,12648908L)){
                val changed=KnowledgeChat.answer(corpus,context,query,fuel,observedOsId=os)
                assertTrue(changed.noPriorContext)
                assertNull(changed.fuelTableEvidence)
                assertTrue(changed.sources.isEmpty())
            }
        }
        val unknown=KnowledgeChat.answer(corpus,context,KnowledgeChat.parse("Paramètre FlexFuel ?"),null)
        assertTrue(KnowledgeChat.answer(corpus,context,sources,unknown,observedOsId=12648907L).noPriorContext)
    }

    @Test fun informationalActivationQuestionsNeverClaimPhysicalActivation(){
        for(q in listOf("Quel paramètre permet d’activer le FlexFuel ?",
            "Quel paramètre permet d’activer l’E85 ?", "Which parameter enables flex fuel?",
            "Quel est le paramètre qui permet d’activer le FlexFuel sur E39A ?",
            "Quel paramètre permet d’activer le Flex Fuel pour Camaro 2012 ?",
            "What parameter enables the E85 on LFX?")){
            val query=KnowledgeChat.parse(q)
            assertEquals(KnowledgeChat.Intent.DIAGNOSE,query.intent)
            assertTrue(query.fuelActivationQuestion)
            assertTrue(KnowledgeChat.answer(corpus,context,query,null).fuelActivationUndetermined)
        }
        assertEquals(KnowledgeChat.Intent.EXECUTION_UNAVAILABLE,KnowledgeChat.parse("Activer FlexFuel").intent)
        assertEquals(KnowledgeChat.Intent.FILE_ANALYSIS,KnowledgeChat.parse("Les tables éthanol ont-elles changé ?").intent)
    }


    @Test fun binaryDifferenceQuestionsUseOnlyTheCurrentlyAttachedComparison(){
        val report=KnowledgeAssetChatEvidence.Comparison(100,100,2,1,false,
            KnowledgeAssetAnalysis.RegionComparison(KnowledgeAssetAnalysis.RegionStatus.NO_REVIEWED_LAYOUT),
            emptyList())
        for(question in listOf("Quelles différences entre les firmwares de même OS ?",
            "Quelle différence entre les deux fichiers ?", "Quels écarts entre les binaires ?",
            "What differs between these firmware files?", "Compare the binary files")){
            val query=KnowledgeChat.parse(question)
            assertEquals(question,KnowledgeChat.Intent.FILE_ANALYSIS,query.intent)
            assertNull(query.tableFocus)
            assertEquals(report,KnowledgeChat.answer(corpus,context,query,null,fileEvidence=report).fileEvidence)
            assertNull(KnowledgeChat.answer(corpus,context,query,null).fileEvidence)
        }
        assertEquals(KnowledgeChat.Intent.FIRMWARE,KnowledgeChat.parse("Liste des firmwares").intent)
        assertEquals(KnowledgeChat.Intent.EXECUTION_UNAVAILABLE,KnowledgeChat.parse("Flasher le fichier différent").intent)
        assertEquals(KnowledgeChat.Intent.DIAGNOSE,KnowledgeChat.parse("P0300 différence firmware").intent)
    }

    @Test fun conciseComparisonFollowupsRetainOnlyExplicitlyAttachedFile(){
        val report=KnowledgeAssetChatEvidence.Comparison(100,100,2,1,false,
            KnowledgeAssetAnalysis.RegionComparison(KnowledgeAssetAnalysis.RegionStatus.NO_REVIEWED_LAYOUT),
            emptyList())
        val cases=mapOf("Et les tables essence ?" to FlexFuelComparisonSummary.Focus.GASOLINE,
            "Et l'éthanol ?" to FlexFuelComparisonSummary.Focus.ETHANOL,
            "Et le couple ?" to FlexFuelComparisonSummary.Focus.TORQUE,
            "What about the power maps?" to FlexFuelComparisonSummary.Focus.POWER)
        for((question,focus) in cases){
            val parsed=KnowledgeChat.parse(question)
            assertEquals(question,KnowledgeChat.Intent.FILE_ANALYSIS,parsed.intent)
            assertEquals(focus,parsed.tableFocus)
            val attached=KnowledgeChat.answer(corpus,context,parsed,null,fileEvidence=report)
            assertEquals(report,attached.fileEvidence)
            assertEquals(focus,attached.tableFocus)
            assertNull(KnowledgeChat.answer(corpus,context,parsed,attached).fileEvidence)
        }
        assertEquals(KnowledgeChat.Intent.CALIBRATION,KnowledgeChat.parse("Quelles cartographies essence ?").intent)
    }

    @Test fun mapQuestionsCarrySpecificFocusWithoutPromotingFileEvidence(){
        val cases=mapOf("Les tables essence ont-elles changé ?" to FlexFuelComparisonSummary.Focus.GASOLINE,
            "Have the ethanol maps changed?" to FlexFuelComparisonSummary.Focus.ETHANOL,
            "Have the torque maps changed?" to FlexFuelComparisonSummary.Focus.TORQUE,
            "Les tables de puissance ont-elles changé ?" to FlexFuelComparisonSummary.Focus.POWER,
            "Which maps changed?" to FlexFuelComparisonSummary.Focus.ALL,
            "Quelles tables essence ont été modifiées ?" to FlexFuelComparisonSummary.Focus.GASOLINE,
            "Les cartographies de couple essence sont-elles inchangées ?" to FlexFuelComparisonSummary.Focus.GASOLINE_TORQUE,
            "Are the ethanol power tables unchanged?" to FlexFuelComparisonSummary.Focus.ETHANOL_POWER)
        for((question,focus) in cases){
            val parsed=KnowledgeChat.parse(question)
            assertEquals(KnowledgeChat.Intent.FILE_ANALYSIS,parsed.intent)
            assertEquals(focus,parsed.tableFocus)
        }
    }
    @Test fun applicationQuestionsRouteToSpecificLocalHelpWithoutExecuting() {
        val cases = mapOf(
            "Comment filtrer les ID CAN 29 bits ?" to "can_trace_id_width_hint",
            "Comment lire l'odomètre ?" to "guide_mileage_body",
            "Pourquoi les boutons de clim sont grisés ?" to "control_hvac_status",
            "Why are HVAC controls disabled?" to "control_hvac_status"
        )
        for ((text, key) in cases) {
            val parsed = KnowledgeChat.parse(text)
            assertEquals(KnowledgeChat.Intent.DIAGNOSE, parsed.intent)
            assertTrue(parsed.applicationHelpOnly)
            assertEquals(key, parsed.applicationHelpKey)
        }
        assertEquals(KnowledgeChat.Intent.EXECUTION_UNAVAILABLE, KnowledgeChat.parse("Activer la clim").intent)
    }

}
