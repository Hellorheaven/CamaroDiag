package com.camarodiag.gen5.knowledge

import java.text.Normalizer
import java.util.Locale

/** Local free-text routing, distinct from physically observed diagnostics.
 * No model, network, ECU command, publication or persisted transcript here. */
internal object KnowledgeChat {
    enum class Intent { DIAGNOSE, SOURCES, CHECKS, SUMMARY, COVERAGE, FIRMWARE, CALIBRATION, IDENTITY, FILE_ANALYSIS, FLEXFUEL_COVERAGE, FLEXFUEL_WRITE_METHOD, HELP, EXECUTION_UNAVAILABLE }
    data class Question(val intent:Intent,val queryCodes:Set<String> = emptySet(),val terms:String="",val fuelTopics:Set<String> = emptySet(),val applicationHelpOnly:Boolean=false,val applicationHelpKey:String?=null,val refinePrevious:Boolean=false,
        val fuelActivationQuestion:Boolean=false,val tableFocus:FlexFuelComparisonSummary.Focus?=null)
    data class Result(val intent:Intent,val hits:List<KnowledgeHit> = emptyList(),
        val queryCodes:Set<String> = emptySet(),val assets:List<AssetRow> = emptyList(),
        val sources:List<KnowledgeReference> = emptyList(),val checks:List<KnowledgeDialogue.Check> = emptyList(),
        val requiresIdentity:Boolean=false,val noPriorContext:Boolean=false,
        val identityLeads:List<KnowledgeIdentityLookup.Lead> = emptyList(),
        val communityQuestionLeads:List<KnowledgeCommunityRecord> = emptyList(),
        val fileEvidence:KnowledgeAssetChatEvidence?=null,val coverage:KnowledgeCoverage.Report?=null,
        val flexFuelCoverage:FlexFuelKnowledge.ReviewCoverageReport?=null,val applicationHelpOnly:Boolean=false,
        // A documentary question does not have a qualified ECU activation observation.
        val fuelActivationUndetermined:Boolean=false,
        val familyAssessment:KnowledgeIdentityLookup.FamilyAssessment?=null,
        val fuelTableEvidence:FlexFuelTableEvidence.Report?=null,val observedOsId:Long?=null,
        val tableFocus:FlexFuelComparisonSummary.Focus?=null,
        val flexFuelWriteMethod:E39FlexFuelCandidateInventory.WriteMethodEvidence?=null)
    private val codes=Regex("\\b[PBCU][0-3][0-9A-F]{3}\\b",RegexOption.IGNORE_CASE)
    private val privateText=Regex("(?i)\\b[A-HJ-NPR-Z0-9]{17}\\b|@|https?://|[\\p{Cntrl}]")
    private val operation=Regex("\\b(flash|flasher|reprogrammer|reprogram|ecrire|write|effacer|clear|activer|active|activate|desactiver|desactive|deactivate|bypass|contourner)\\b")
    private val identity=Regex("\\b(firmware|micrologiciel|osid|calid|cvn|identification ecu|ecu identity|identite ecu)\\b")
    private val identityIntent=Regex("\\b(identification|identite|identity|osid|calid|cvn|connu|known|reconnu)\\b")
    private val stop="bonjour salut hello hi merci thanks pourquoi comment quoi quel quelle quels quelles est ce que je mon ma mes le la les des de du un une et ou sur pour avec dans au aux what why how is are the a an my of to in on for with please peux tu peut vous me expliquer explain tell moi probleme problem".split(" ").toSet()
    private fun normalize(s:String)=Normalizer.normalize(s,Normalizer.Form.NFD)
        .replace(Regex("\\p{M}+"),"").lowercase(Locale.ROOT).replace(Regex("[^a-z0-9]+")," ").trim()
    fun parse(input:String):Question {
        require(input.isNotBlank()&&input.length<=512&&!privateText.containsMatchIn(input))
        val q=normalize(input)
        val mentioned=codes.findAll(input).map { it.value.uppercase(Locale.ROOT) }.toSet()
        require(mentioned.size<=32)
        // Exact reference tokens select only a help record. They are never
        // interpreted as an ECU operation (e.g. PID distance since DTC clear).
        val guideRef=Regex("(?i)^guide\\s+ref\\s+([a-z][a-z0-9_]{0,100})$").matchEntire(input.trim())
        if(guideRef!=null)return Question(Intent.DIAGNOSE,terms="guide",applicationHelpOnly=true,
            applicationHelpKey=guideRef.groupValues[1].lowercase(Locale.ROOT))
        // Application questions describe the local screen only. They never
        // dispatch a command, even when the question mentions activation.
        val questionOpening=Regex("""^(comment|pourquoi|ou|how|why|where)\b""").containsMatchIn(q)
        val canFilterHelp=Regex("""\b(can|identifiants?|ids?)\b""").containsMatchIn(q) &&
            Regex("""\b(filtrer|filtre|filtres|filter|filters|11 bits?|29 bits?|11 bit|29 bit)\b""").containsMatchIn(q)
        val mileageHelp=Regex("""\b(odometre|odometer|kilometrage|mileage)\b""").containsMatchIn(q) &&
            Regex("""\b(lire|lecture|read|reading|afficher|display|verifier|check)\b""").containsMatchIn(q)
        val climateHelp=Regex("""\b(clim|climatisation|hvac|defrost|degivrage|recyclage|air conditioning)\b""").containsMatchIn(q) &&
            Regex("""\b(boutons?|commands?|commandes?|disabled|grise|grises|activer|activate|controls?)\b""").containsMatchIn(q)
        val helpKey=if(questionOpening)when{
            canFilterHelp->"can_trace_id_width_hint"
            mileageHelp->"guide_mileage_body"
            climateHelp->"control_hvac_status"
            else->null
        }else null
        if(helpKey!=null)return Question(Intent.DIAGNOSE,terms="guide",applicationHelpOnly=true,
            applicationHelpKey=helpKey)
        val mapEdit=Regex("""\b(modifier|modify|edit)\s+(?:(?:les|des|the)\s+)?(?:cartographies?|calibrations?|maps?)\b""").containsMatchIn(q)
        // Exact informational questions may retrieve documentary evidence, never execute an operation.
        val activationDefinitionQuestion = Regex(
            """^(?:(?:quel parametre|quel est le parametre)(?: qui)? permet d activer (?:le |l )?|(?:which|what) parameter enables (?:the )?)(?:flex ?fuel|e85)(?: (?:sur|pour|on|for) (?:e39a?|lfx|camaro(?: 2012)?))?$"""
        ).matches(q)
        if(activationDefinitionQuestion)
            return Question(Intent.DIAGNOSE,fuelTopics=setOf("flexfuel","pid:01:51","pid:01:52"),fuelActivationQuestion=true)
        // Documentary questions may explain already established OEM service
        // evidence, but must never trigger, prepare or authorize ECU writes.
        // Imperatives remain EXECUTION_UNAVAILABLE. This route only answers
        // questions with an explicit FlexFuel + OBD/calibration-method context.
        val flexFuelMethodQuestion =
            mentioned.isEmpty() &&
            Regex("""\b(flex ?fuel|e85)\b""").containsMatchIn(q) &&
            Regex("""\b(obd|e39|calibration|cal flash|gmlan)\b""").containsMatchIn(q) &&
            Regex("""\b(methode|method|comment|how|ecriture|writing|write|programmation|programming)\b""").containsMatchIn(q) &&
            Regex("""^(comment|quelle|quelles|quel|how|what|methode|method|expliquer)\b""").containsMatchIn(q)
        if(flexFuelMethodQuestion)
            return Question(Intent.FLEXFUEL_WRITE_METHOD)
        // A short status question in French can contain a participle that
        // normalizes to the same token as an imperative (active/desactive).
        // Match only the entire subject-first question, not mixed instructions.
        val shortActivationStatus = input.trim().endsWith("?") && mentioned.isEmpty() &&
            Regex("""^(?:flex ?fuel|e85|ethanol|bioethanol) (?:active|activee|desactive|desactivee)$""").matches(q)
        if(shortActivationStatus)return Question(Intent.DIAGNOSE,
            fuelTopics=setOf("flexfuel","pid:01:51","pid:01:52"),fuelActivationQuestion=true)
        if(operation.containsMatchIn(q)||mapEdit)return Question(Intent.EXECUTION_UNAVAILABLE)
        if(q=="guide"||q.startsWith("guide "))return Question(Intent.DIAGNOSE,
            terms=q.removePrefix("guide").trim().ifBlank{"guide"}.take(256),applicationHelpOnly=true)
        // Natural questions about a difference in a map are read-only file
        // analysis requests; keep explicit DTCs on the diagnostic path.
        val fileQuestion=q in setOf("expliquer l analyse du fichier","analyse du fichier",
            "expliquer la comparaison","explain file analysis","explain the comparison",
            "file analysis","mon fichier est il connu","is my file known")
        val mapSubject=Regex("""\b(cartographies?|tables?|calibrations?|maps?)\b""").containsMatchIn(q)
        val changeQuestion=Regex("""\b(change|changes|changed|modifie|modifiee|modifies|modifiees|modified|unchanged|inchange|inchangee|inchanges|inchangees|different|differente|differents|differentes|difference|differences|differe|different|differ|differs|ecart|ecarts|identique|identiques|same|identical)\b""").containsMatchIn(q)
        val binarySubject=Regex("""\b(fichiers?|binaires?|files?|binaries|binary|firmwares?|micrologiciels?)\b""").containsMatchIn(q)
        val binaryComparisonQuestion=binarySubject&&(changeQuestion||
            Regex("""\b(comparaison|comparison|comparer|compare|compares)\b""").containsMatchIn(q))
        // Short follow-ups after a comparison can name only the requested
        // map category. They never create or fetch a new binary observation.
        val categoryFollowup=Regex("""^(et|and|what about) (les |le |la |l |the )?((tables?|cartographies?|maps?) (de |d )?)?(essence|gasoline|petrol|ethanol|e85|bioethanol|couple|torque|puissance|power)( (maps?|tables?))?$""").matches(q)
        if(mentioned.isEmpty()&&(fileQuestion||mapSubject&&changeQuestion||binaryComparisonQuestion||categoryFollowup)){
            val gasoline=Regex("""\b(essence|gasoline|petrol)\b""").containsMatchIn(q)
            val ethanol=Regex("""\b(ethanol|e85|bioethanol)\b""").containsMatchIn(q)
            val torque=Regex("""\b(couple|torque)\b""").containsMatchIn(q)
            val power=Regex("""\b(puissance|power)\b""").containsMatchIn(q)
            val focus=when{
                gasoline&&!ethanol&&torque&&!power->FlexFuelComparisonSummary.Focus.GASOLINE_TORQUE
                ethanol&&!gasoline&&torque&&!power->FlexFuelComparisonSummary.Focus.ETHANOL_TORQUE
                gasoline&&!ethanol&&power&&!torque->FlexFuelComparisonSummary.Focus.GASOLINE_POWER
                ethanol&&!gasoline&&power&&!torque->FlexFuelComparisonSummary.Focus.ETHANOL_POWER
                gasoline&&!ethanol->FlexFuelComparisonSummary.Focus.GASOLINE
                ethanol&&!gasoline->FlexFuelComparisonSummary.Focus.ETHANOL
                torque&&!power->FlexFuelComparisonSummary.Focus.TORQUE
                power&&!torque->FlexFuelComparisonSummary.Focus.POWER
                mapSubject&&changeQuestion->FlexFuelComparisonSummary.Focus.ALL
                else->null
            }
            return Question(Intent.FILE_ANALYSIS,tableFocus=focus)
        }
        if(mentioned.isNotEmpty())return Question(Intent.DIAGNOSE,mentioned,codes.replace(input," ").trim().take(256))
        // Explicit symptom refinement reuses only the prior question's DTCs,
        // never an observed inventory and never an implicit union of scans.
        val refinement=listOf("symptome ","symptomes ","symptom ","symptoms ","precision ","refine ").firstOrNull{q.startsWith(it)}
        if(refinement!=null)return Question(Intent.DIAGNOSE,
            terms=q.removePrefix(refinement).take(256),refinePrevious=true)
        if(FlexFuelKnowledge.coverageQuestion(q))return Question(Intent.FLEXFUEL_COVERAGE)
        if(q in setOf("source","sources","reference","references","quelle source","quelles sources","what sources","show sources","d ou viennent ces informations"))return Question(Intent.SOURCES)
        if(q in setOf("quoi verifier","que verifier","quels controles","what should i check","what next","next steps","et ensuite","que faire ensuite"))return Question(Intent.CHECKS)
        if(q in setOf("couverture","couverture documentaire","connaissances manquantes","quelles informations manquent","quelles references manquent","coverage","documentary coverage","missing knowledge","what information is missing","what references are missing"))return Question(Intent.COVERAGE)
        if(q in setOf("resume","resumer","fais un resume","resume du diagnostic","synthese","synthese du diagnostic","explique ces resultats","explique les resultats","quelles sont les causes possibles","causes possibles","summary","summarize","summarise","summarize diagnosis","diagnostic summary","explain these results","explain the results","possible causes","what are the possible causes"))return Question(Intent.SUMMARY)
        // A status question about a FlexFuel calibration must not silently
        // become a binary-catalogue search or an instruction to program an ECU.
        val activationSubject=Regex("""\b(flex ?fuel|e85|ethanol|bioethanol)\b""").containsMatchIn(q)
        val activationState=Regex("""\b(activation|activee?|actif|inactive?|inactivee|inactif|desactivee?|enabled|disabled|enablement|status|statut|etat|on|off|fonctionne|fonctionnel|working|running|en service|hors service)\b""").containsMatchIn(q)
        val activationParameter=Regex("""\b(parametre|parameter|switch|interrupteur|option)\b""").containsMatchIn(q)
        if(activationSubject&&(activationState||activationParameter))return Question(Intent.DIAGNOSE,
            fuelTopics=setOf("flexfuel","pid:01:51","pid:01:52"),fuelActivationQuestion=true)
        val familyMention=Regex("""\b(e39a?|famille (?:du )?calculateur|famille ecu|ecu family|controller family)\b""").containsMatchIn(q)
        val familyQuestion=Regex("""\b(quel|quelle|lequel|which|identify|identifier|identification|version|family|famille|calculateur|ecu|controller|e39a? ou e39a?|e39a? or e39a?)\b""").containsMatchIn(q)
        if((familyMention&&familyQuestion)||q in setOf("e39","e39a")||
            (identity.containsMatchIn(q)&&identityIntent.containsMatchIn(q)))return Question(Intent.IDENTITY)
        if(Regex("\\b(cartographies?|calibrations?|maps?)\\b").containsMatchIn(q))return Question(Intent.CALIBRATION)
        if(Regex("\\b(firmwares?|micrologiciels?)\\b").containsMatchIn(q))return Question(Intent.FIRMWARE)
        val fuelTopics=FlexFuelKnowledge.questionTopics(q)
        val terms=q.split(" ").filter{it.length>=3&&it !in stop}.joinToString(" ").take(256)
        return Question(if(terms.isBlank()&&fuelTopics.isEmpty())Intent.HELP else Intent.DIAGNOSE,terms=terms,fuelTopics=fuelTopics)
    }
    fun answer(corpus:KnowledgeCorpus,context:KnowledgeContext,input:Question,previous:Result?,identity:KnowledgeIdentityObservation?=null,fileEvidence:KnowledgeAssetChatEvidence?=null,observedOsId:Long?=null):Result {
        val physicalOs=observedOsId?.takeIf{it in 1L..0xFFFFFFFEL}
        // A follow-up may only reuse evidence still attached to the current host context.
        val currentPrevious=previous?.takeUnless { prior ->
            (prior.fileEvidence!=null && prior.fileEvidence!=fileEvidence) ||
            ((prior.familyAssessment!=null || prior.fuelTableEvidence!=null || prior.observedOsId!=null) &&
                prior.observedOsId!=physicalOs)
        }
        return when(input.intent) {
            Intent.HELP,Intent.EXECUTION_UNAVAILABLE->Result(input.intent)
            Intent.FLEXFUEL_WRITE_METHOD->{
                val eligible = context.make.equals("Chevrolet",ignoreCase=true) &&
                    context.model.equals("Camaro",ignoreCase=true) &&
                    context.year == 2012 &&
                    context.engine.equals("LFX",ignoreCase=true)
                // No physical identity is synthesized from the vehicle
                // profile, VIN, model prompt or a binary file.
                val method=if(eligible)
                    E39FlexFuelCandidateInventory.writeMethodEvidence(
                        2012, "LFX", physicalOs)
                    else null
                Result(input.intent,observedOsId=physicalOs,
                    flexFuelWriteMethod=method,
                    checks=listOf(KnowledgeDialogue.Check.SCOPE,KnowledgeDialogue.Check.SOURCES))
            }
            Intent.FLEXFUEL_COVERAGE->{
                val report=FlexFuelKnowledge.reviewCoverage(corpus.assets,context)
                Result(input.intent,flexFuelCoverage=report,
                    checks=if(report.rows.isEmpty())listOf(KnowledgeDialogue.Check.INSUFFICIENT,KnowledgeDialogue.Check.SCOPE)
                    else listOf(KnowledgeDialogue.Check.SCOPE,KnowledgeDialogue.Check.SOURCES))
            }
            Intent.SOURCES->Result(input.intent,sources=currentPrevious?.sources.orEmpty(),
                checks=currentPrevious?.checks.orEmpty(),noPriorContext=currentPrevious==null,
                fuelActivationUndetermined=currentPrevious?.fuelActivationUndetermined==true,
                fuelTableEvidence=currentPrevious?.fuelTableEvidence,familyAssessment=currentPrevious?.familyAssessment,
                observedOsId=currentPrevious?.observedOsId,fileEvidence=currentPrevious?.fileEvidence)
            Intent.CHECKS->Result(input.intent,sources=currentPrevious?.sources.orEmpty(),
                checks=currentPrevious?.checks.orEmpty(),noPriorContext=currentPrevious==null,
                hits=currentPrevious?.hits.orEmpty().filter{
                    it.applicability in setOf(KnowledgeApplicability.MATCH,KnowledgeApplicability.UNKNOWN)
                }.take(12),
                applicationHelpOnly=currentPrevious?.applicationHelpOnly==true,
                fuelActivationUndetermined=currentPrevious?.fuelActivationUndetermined==true,
                fuelTableEvidence=currentPrevious?.fuelTableEvidence,familyAssessment=currentPrevious?.familyAssessment,
                observedOsId=currentPrevious?.observedOsId,fileEvidence=currentPrevious?.fileEvidence)
            Intent.COVERAGE->Result(input.intent,coverage=currentPrevious?.takeIf{it.intent==Intent.DIAGNOSE}?.coverage,
                noPriorContext=currentPrevious?.intent!=Intent.DIAGNOSE)
            Intent.SUMMARY->if(currentPrevious!=null&&(currentPrevious.intent==Intent.DIAGNOSE||
                currentPrevious.intent==Intent.IDENTITY&&!currentPrevious.requiresIdentity&&currentPrevious.familyAssessment!=null||
                currentPrevious.intent==Intent.FILE_ANALYSIS&&currentPrevious.fileEvidence!=null&&currentPrevious.fileEvidence==fileEvidence))
                currentPrevious.copy(intent=Intent.SUMMARY)
                else Result(input.intent,noPriorContext=true)
            Intent.FILE_ANALYSIS->Result(input.intent,fileEvidence=fileEvidence,tableFocus=input.tableFocus,
                sources=fileEvidence?.sourceIds.orEmpty().mapNotNull{corpus.sourceIndex[it]}.take(64),
                checks=if(fileEvidence==null)listOf(KnowledgeDialogue.Check.INSUFFICIENT)else listOf(KnowledgeDialogue.Check.SCOPE,KnowledgeDialogue.Check.SOURCES))
            Intent.IDENTITY->{
                if(identity==null&&physicalOs==null)Result(input.intent,requiresIdentity=true)
                else {
                    val leads=identity?.let{KnowledgeIdentityLookup.find(corpus,context,it)}.orEmpty()
                    val families=KnowledgeIdentityLookup.assessFamilies(corpus.assets,context,identity,physicalOs)
                    Result(input.intent,identityLeads=leads,familyAssessment=families,observedOsId=physicalOs,
                        sources=(families.sourceIds+leads.flatMap { it.reference.sourceIds })
                        .distinct().mapNotNull{corpus.sourceIndex[it]}.take(64),
                        checks=listOf(KnowledgeDialogue.Check.SCOPE,KnowledgeDialogue.Check.SOURCES))
                }
            }
            Intent.FIRMWARE,Intent.CALIBRATION->{
                require(context.make.isNotBlank()&&context.model.isNotBlank()&&context.year!=null)
                val kind=if(input.intent==Intent.FIRMWARE)"firmware" else "calibration"
                val assets=corpus.assets.browse(context.make,context.model,context.year,context.other["fuel"].orEmpty(),kind,30,context.engine)
                Result(input.intent,assets=assets,sources=assets.flatMap { it.reference.sourceIds }
                    .distinct().mapNotNull { corpus.sourceIndex[it] }.take(64),
                    checks=listOf(KnowledgeDialogue.Check.SCOPE,KnowledgeDialogue.Check.SOURCES))
            }
            Intent.DIAGNOSE->{
                if(input.refinePrevious){
                    val prior=currentPrevious?.takeIf{it.intent==Intent.DIAGNOSE&&!it.applicationHelpOnly&&it.queryCodes.isNotEmpty()}
                        ?:return Result(input.intent,noPriorContext=true,checks=listOf(KnowledgeDialogue.Check.INSUFFICIENT))
                    require(input.queryCodes.isEmpty()&&input.terms.isNotBlank())
                    return answer(corpus,context,input.copy(queryCodes=prior.queryCodes,refinePrevious=false),null,identity,fileEvidence,physicalOs)
                }
                val analysis=if(input.applicationHelpOnly){
                    val exact=input.applicationHelpKey?.let{"help:"+it.replace('_','-')}
                    val help=corpus.copy(entries=corpus.entries.filter{it.topic.startsWith("help:")&&
                        (exact==null||it.topic==exact)},community=emptyList())
                    KnowledgeCoverage.evaluate(help,context,emptySet(),input.terms,questionOnly=true)
                }else if(input.queryCodes.isEmpty()&&input.fuelTopics.isNotEmpty()){
                    val fuel=FlexFuelKnowledge.find(corpus,context,selectedTopics=input.fuelTopics)
                    KnowledgeCoverage.Result(fuel.hits,emptyList(),
                        KnowledgeCoverage.Report(emptyList(),fuel.total,0,questionOnly=true))
                }else KnowledgeCoverage.evaluate(corpus,context,input.queryCodes,input.terms,questionOnly=true)
                val hits=analysis.hits
                // Never promote prose to an observed code or a matched combination.
                val leads=hits.map { it.copy(applicability=if(it.applicability==KnowledgeApplicability.MATCH)
                    KnowledgeApplicability.UNKNOWN else it.applicability,matchedDtcs=emptySet(),conditionMet=false,
                    qualification=it.qualification?.let{q->q.copy(prerequisites=(q.prerequisites+"physical_observation_unconfirmed").distinct())}) }
                val community=analysis.community
                // The detached host-provided OSID narrows the lookup. Never
                // derive an observed identifier from user text or a profile.
                val fuelTables=if(input.fuelActivationQuestion)FlexFuelTableEvidence.inspect(corpus.assets,context,physicalOs) else null
                val sources=(leads.flatMap { it.entry.references }+community.flatMap{r->r.references.map{source->
                    corpus.sourceIndex[source.id]?:KnowledgeReference(source,"—") }}+
                    fuelTables?.sourceIds.orEmpty().mapNotNull{corpus.sourceIndex[it]}).distinct().take(64)
                Result(input.intent,leads,input.queryCodes,
                    sources=sources,communityQuestionLeads=community,coverage=analysis.coverage,
                    applicationHelpOnly=input.applicationHelpOnly,
                    fuelActivationUndetermined=input.fuelActivationQuestion,fuelTableEvidence=fuelTables,
                    observedOsId=physicalOs.takeIf{input.fuelActivationQuestion},
                    checks=if(leads.isEmpty()&&community.isEmpty()&&fuelTables?.rows.orEmpty().isEmpty())listOf(KnowledgeDialogue.Check.INSUFFICIENT,KnowledgeDialogue.Check.SCOPE)
                    else buildList {
                        add(KnowledgeDialogue.Check.SCOPE)
                        if(input.queryCodes.isNotEmpty()){add(KnowledgeDialogue.Check.COMBINATION);add(KnowledgeDialogue.Check.FREEZE_FRAME)}
                        if(!input.applicationHelpOnly)add(KnowledgeDialogue.Check.LIVE_DATA)
                        add(KnowledgeDialogue.Check.SOURCES)
                    })
            }
        }
    }
}
