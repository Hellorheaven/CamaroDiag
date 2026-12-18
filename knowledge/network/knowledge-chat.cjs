"use strict";
// Local conversation over a fixed host-selected vehicle. Free text is never
// a scan or an ECU argument. Only explicit minimized ranking may leave the host.
const {advise}=require('./knowledge-advice.cjs');
const {questionTopics}=require('./flexfuel-topics.cjs');
const {explainAssetEvidence}=require('./asset-chat-evidence.cjs');
const MAX_TURNS=16;
const codePattern=/\b[PBCU][0-3][0-9A-F]{3}\b/gi;
const normalize=s=>s.normalize('NFD').replace(/\p{M}/gu,'').toLowerCase().replace(/[^a-z0-9]+/g,' ').trim();
const fail=code=>{throw Object.assign(Error(code),{code});};
function parseQuestion(question){
 if(typeof question!=='string'||question.length>512||!question.trim()||/[\x00-\x1f\x7f]|@|https?:\/\/|\b[A-HJ-NPR-Z0-9]{17}\b/i.test(question))fail('invalid_chat_question');
 const q=normalize(question),codes=[...new Set((question.match(codePattern)??[]).map(x=>x.toUpperCase()))].sort();
 if(codes.length>32)fail('invalid_chat_question');
 // Requests to perform operations are never routed to a diagnostic tool.
 if(/\b(flash|flasher|reprogrammer|reprogram|ecrire|write|effacer|clear|activer|activate|desactiver|deactivate|bypass|contourner)\b/.test(q))return {intent:'execution_unavailable',codes:[],symptoms:''};
 if(/^(expliquer l analyse du fichier|analyse du fichier|expliquer la comparaison|explain file analysis|explain the comparison|file analysis|mon fichier est il connu|is my file known)$/.test(q))return {intent:'file_analysis',codes:[],symptoms:''};
 if(codes.length)return {intent:'diagnose',codes,symptoms:question.replace(codePattern,' ').trim()};
 if(/\b(flex ?fuel|e85|ethanol|e39a?)\b/.test(q)&&/\b(couverture|coverage|connaissances manquantes|missing knowledge|tables? documentees?|documented tables?)\b/.test(q))
  return {intent:'flexfuel_coverage',codes:[],symptoms:''};
 if(/^(sources?|references?|quelles? sources?|what sources|show sources|d ou viennent ces informations)$/.test(q))return {intent:'sources',codes:[],symptoms:''};
 if(/^(quoi verifier|que verifier|quels controles|what should i check|what next|next steps|et ensuite|que faire ensuite)$/.test(q))return {intent:'checks',codes:[],symptoms:''};
 if(/^(couverture|couverture documentaire|connaissances manquantes|quelles informations manquent|quelles references manquent|coverage|documentary coverage|missing knowledge|what information is missing|what references are missing)$/.test(q))return {intent:'coverage',codes:[],symptoms:''};
 if(/^(resume|resumer|fais un resume|resume du diagnostic|synthese|synthese du diagnostic|explique ces resultats|explique les resultats|quelles sont les causes possibles|causes possibles|summary|summarize|summarise|summarize diagnosis|diagnostic summary|explain these results|explain the results|possible causes|what are the possible causes)$/.test(q))return {intent:'summary',codes:[],symptoms:''};
 if(/\b(firmware|micrologiciel|osid|calid|cvn|identification ecu|ecu identity|identite ecu)\b/.test(q)&&/\b(identification|identite|identity|osid|calid|cvn|connu|known|reconnu)\b/.test(q))return {intent:'identity',codes:[],symptoms:''};
 if(/\b(cartographies?|calibrations?|maps?)\b/.test(q))return {intent:'assets',kind:'calibration',codes:[],symptoms:''};
 if(/\b(firmwares?|micrologiciels?)\b/.test(q))return {intent:'assets',kind:'firmware',codes:[],symptoms:''};
 // Remove generic question words; a greeting or empty query is not evidence.
 const stop=new Set('bonjour salut hello hi merci thanks pourquoi comment quoi quel quelle quels quelles est ce que je mon ma mes le la les des de du un une et ou sur pour avec dans au aux what why how is are the a an my of to in on for with please peux tu peut vous me expliquer explain tell moi probleme problem'.split(' '));
 const terms=q.split(' ').filter(x=>x.length>=3&&!stop.has(x));
 const fuelTopics=questionTopics(q);
 return {intent:terms.length||fuelTopics.length?'diagnose':'help',codes:[],symptoms:terms.join(' ').slice(0,512),...(fuelTopics.length?{fuelTopics}:{})};
}
const labels={
 fr:{help:'Décrivez un symptôme, demandez la signification d’un DTC, les sources, les contrôles suivants, les firmwares ou les cartographies.',execution_unavailable:'Je peux rechercher et comparer des références. Ce chat ne peut ni envoyer une commande ECU ni activer ou programmer une calibration.',no_context:'Il faut d’abord une recherche documentaire dans cette session.',diagnose:'Pistes documentaires pour le véhicule sélectionné.',mentioned:'Codes cités dans une question, non constatés par une lecture physique. Les combinaisons et les conditions restent à vérifier.',missing:'Aucune référence suffisante pour cette question.',identity_missing:'Aucune identité ECU structurée et vérifiée par le parcours de lecture n’a été fournie au chat.',identity:'Recherche d’identité dans le catalogue. Une correspondance ne prouve pas l’égalité des octets ni la compatibilité.',assets:'Références disponibles dans le catalogue du véhicule, sans garantie de compatibilité.',sources:'Sources des résultats précédents.',checks:'Contrôles documentaires à envisager, sans commande automatique.',limit:'La session a atteint sa limite.'},
 en:{help:'Describe a symptom, ask about a DTC, sources, next checks, firmware or calibration files.',execution_unavailable:'I can search and compare references. This chat cannot send ECU commands or activate or program a calibration.',no_context:'Run a documentary search in this session first.',diagnose:'Documentary leads for the selected vehicle.',mentioned:'Codes mentioned in a question, not physically observed. Code combinations and prerequisites remain unverified.',missing:'No sufficient reference for this question.',identity_missing:'No structured ECU identity verified by the acquisition flow has been provided to the chat.',identity:'Catalogue identity lookup. A match does not establish byte equality or compatibility.',assets:'Catalogue references for this vehicle, without a compatibility guarantee.',sources:'Sources from the previous result.',checks:'Documentary checks to consider, without automatic commands.',limit:'Session limit reached.'}
};
function sourceList(rows){const out=new Map();for(const row of rows)for(const s of row.sourceReferences??[]){const key=JSON.stringify([s.id,s.locator??null]);if(!out.has(key))out.set(key,s);}return [...out.values()].slice(0,64);}
function createKnowledgeChat({orchestrator,vehicle,language='fr',verifiedIdentity=null,localModel=null,fileEvidence=null,rankingProvider=null,allowExternalRanking=false,assertActive=()=>{}}){
 if(!orchestrator||typeof orchestrator.run!=='function'||typeof assertActive!=='function'||!Object.hasOwn(labels,language)||localModel!==null&&typeof localModel.draft!=='function'||rankingProvider!==null&&typeof rankingProvider.selectWithReport!=='function'||typeof allowExternalRanking!=='boolean'||fileEvidence!==null&&rankingProvider!==null)fail('invalid_chat_host');
 // Validate scope through the existing typed tool, without storing a VIN.
 orchestrator.run('list_assets',{vehicle:assetScope(vehicle),limit:1});
 const scope=structuredClone(vehicle),identity=verifiedIdentity===null?null:structuredClone(verifiedIdentity),l=labels[language];
 let attachment=fileEvidence===null?null:structuredClone(fileEvidence);
 if(attachment!==null)explainAssetEvidence(attachment,language);
 let generation=0,turns=0,last=null,revision=null,busy=false,closed=false;
 function reset(){generation++;turns=0;last=null;revision=null;attachment=null;}
 function base(intent,message,data={}){return {schema:'camarodiag-chat-v1',intent,message,...data,executionAuthorized:false,publicationAuthorized:false,vehicleVerified:false};}
 return Object.freeze({reset,close(){closed=true;reset();},async ask(question){
  if(closed||busy)fail(closed?'chat_closed':'chat_busy');if(turns>=MAX_TURNS)fail('chat_limit');
  const parsed=parseQuestion(question),token=generation;busy=true;
  const current=async()=>{if(closed||generation!==token)fail('chat_invalidated');await assertActive();if(closed||generation!==token)fail('chat_invalidated');};
  try{
   await current();
   let answer,next=last,nextRevision=revision;
   if(parsed.intent==='help'||parsed.intent==='execution_unavailable')answer=base(parsed.intent,l[parsed.intent]);
   else if(parsed.intent==='sources'||parsed.intent==='checks')answer=base(parsed.intent,last?l[parsed.intent]:l.no_context,last?{[parsed.intent]:last[parsed.intent]}:{});
   else if(parsed.intent==='flexfuel_coverage'){
    const selected=Object.fromEntries(Object.entries(assetScope(scope)).filter(([k])=>k!=='controllerFamily'));
    const evidence=orchestrator.run('flexfuel_coverage',{vehicle:selected});
    if(revision!==null&&revision!==evidence.corpusRevision)fail('corpus_changed');
    nextRevision=evidence.corpusRevision;
    const checks=evidence.data.rows.length?['verify_vehicle_scope','consult_documented_sources']:['no_sufficient_evidence','verify_vehicle_scope'];
    next={sources:[],checks};
    answer=base('flexfuel_coverage',language==='fr'?'Couverture documentaire FlexFuel, sans observation physique.':'FlexFuel documentary coverage, without physical observation.',
      {flexFuelCoverage:evidence.data,checks});
   }
   else if(parsed.intent==='coverage'){
    const coverage=last?.diagnosticSummary?.coverage;
    const message=coverage?(language==='fr'?'Couverture documentaire de la recherche précédente, sans nouvelle lecture.':'Documentary coverage of the previous search, without a new vehicle reading.'):l.no_context;
    answer=base('coverage',message,coverage?{coverage:structuredClone(coverage)}:{});
   }
   else if(parsed.intent==='summary'){
    // Reuse only the immediately preceding documentary diagnosis. A follow-up
    // must not spend another model call or reinterpret a question as a scan.
    const snapshot=last?.diagnosticSummary;
    const message=snapshot?(language==='fr'?'Synthèse des pistes précédentes, sans nouvelle lecture du véhicule.':'Summary of previous leads, without a new vehicle reading.'):l.no_context;
    answer=base('summary',message,snapshot?structuredClone(snapshot):{});
   }
   else if(parsed.intent==='file_analysis'){
    if(!attachment){
     next=null;answer=base('file_analysis',language==='fr'?'Aucun rapport de fichier explicitement joint.':'No explicitly attached file report.');
    }
    else{const explanation=explainAssetEvidence(attachment,language);next={sources:explanation.sources,checks:['verify_vehicle_scope','consult_documented_sources']};answer=base('file_analysis',explanation.message,{sources:next.sources,checks:next.checks});}
   }
   else if(parsed.intent==='identity'&&!identity){
    next=null;answer=base('identity',l.identity_missing,{requiresIdentity:true});
   }
   else {
    const tool=parsed.intent==='diagnose'?'diagnose':parsed.intent==='identity'?'identify_ecu':'list_assets';
    const args=tool==='diagnose'?{vehicle:scope,dtcs:parsed.codes,symptoms:parsed.symptoms,...(parsed.fuelTopics?{fuelTopics:parsed.fuelTopics}:{})}:tool==='identify_ecu'?identity:{vehicle:assetScope(scope),kind:parsed.kind};
    const evidence=orchestrator.run(tool,args);
    if(revision!==null&&revision!==evidence.corpusRevision)fail('corpus_changed');
    nextRevision=evidence.corpusRevision;
    // In a question, matching a DTC is not an observed ECU condition. Keep
    // ranking off for file/identity/catalogue or safety-critical sessions.
    const rankAllowed=rankingProvider!==null&&tool==='diagnose'&&!parsed.fuelTopics&&attachment===null&&evidence.data.hits.every(h=>h.safetyCritical===false);
    const questionEvidence=rankAllowed?{...evidence,data:{...evidence.data,hits:evidence.data.hits.map(h=>({...h,conditionMet:false,status:h.status==='documented_scope'?'scope_unconfirmed':h.status}))}}:evidence;
    const advice=await advise({orchestrator:{run:()=>questionEvidence},tool,args,
     provider:rankAllowed?rankingProvider:undefined,allowExternal:allowExternalRanking,assertActive:current});
    await current();
    if(tool==='diagnose'){
     const hits=advice.selectedEvidence.map(h=>({...h,queryCodes:h.matchedDtcs,matchedDtcs:[],conditionMet:false,
      status:h.status==='documented_scope'?'scope_unconfirmed':h.status,
      ...(h.qualification?{qualification:{...h.qualification,
       prerequisites:[...new Set([...h.qualification.prerequisites,'physical_observation_unconfirmed'])]}}:{}),
      limitations:'Question-only documentary lead. Observed codes and prerequisites are unverified.'}));
     // A complete query combination is a retrieval filter only, not a scan.
     const communityLeads=(evidence.data.communityLeads??[]).map(h=>({...h,queryCodes:h.matchedDtcs,matchedDtcs:[],
      status:'community_question_lead',observationConfirmed:false,conditionMet:false}));
     const checks=parsed.fuelTopics?(hits.length?['verify_vehicle_scope','review_supported_live_data','consult_documented_sources']:['no_sufficient_evidence','verify_vehicle_scope']):hits.length||!communityLeads.length?[...new Set([...advice.documentaryChecks,...advice.suggestedChecks])]:['verify_vehicle_scope','confirm_dtc_conditions','consult_documented_sources'];
     // The query may match a documented scope without observing the code
     // combination on the physical vehicle. Keep both concepts separate.
     const coverage=evidence.data.coverage?{...structuredClone(evidence.data.coverage),questionOnly:true}:null;
     const modelSuggestedChecks=advice.mode==='model_assisted'?advice.suggestedChecks.slice():undefined;
     next={sources:sourceList([...hits,...communityLeads]),checks};
     answer=base('diagnose',hits.length||communityLeads.length?l.diagnose+(parsed.codes.length?' '+l.mentioned:''):l.missing,{queryCodes:parsed.codes,evidence:hits,sources:next.sources,checks:next.checks,communityLeads,observationConfirmed:false,...(coverage?{coverage}:{}),...(modelSuggestedChecks?{modelSuggestedChecks}:{}),...(advice.routing?{routing:advice.routing}:{}),...(rankAllowed&&advice.reason&&!advice.routing?{rankingFallback:true}:{})});
     if(localModel&&hits.length){
      await current();
      try{const draft=await localModel.draft(structuredClone({...answer,communityLeads:[]}),language);if(draft)answer={...answer,modelDraft:draft};}
      catch{answer={...answer,modelFallback:'local_model_unavailable_or_invalid'};}
     }
     // Keep a session-local snapshot for explicit follow-up explanations;
     // no question text or routing quota is replayed.
     next.diagnosticSummary={queryCodes:answer.queryCodes,evidence:answer.evidence,sources:answer.sources,checks:answer.checks,communityLeads:answer.communityLeads,observationConfirmed:false,...(coverage?{coverage}:{}),
      ...(answer.modelSuggestedChecks?{modelSuggestedChecks:answer.modelSuggestedChecks}:{}),...(answer.modelDraft?{modelDraft:answer.modelDraft}:{}),...(answer.modelFallback?{modelFallback:answer.modelFallback}:{})};
    }else if(tool==='identify_ecu'){
     const results=evidence.data.results;next={sources:sourceList(results.flatMap(r=>r.related)),checks:advice.suggestedChecks};
     answer=base('identity',l.identity,{results,sources:next.sources,checks:next.checks});
    }else{
     next={sources:sourceList(evidence.data.assets),checks:advice.suggestedChecks};
     answer=base('assets',evidence.data.total?l.assets:l.missing,{kind:parsed.kind,assets:evidence.data.assets,total:evidence.data.total,sources:next.sources,checks:next.checks});
    }
   }
   await current();
   last=next===null?null:structuredClone(next);revision=nextRevision;turns++;return structuredClone({...answer,turn:turns,corpusRevision:revision});
  }finally{busy=false;}
 }});
}
function assetScope(vehicle){
 if(!vehicle||Object.getPrototypeOf(vehicle)!==Object.prototype)fail('invalid_chat_host');
 const allowed=['make','model','year','engine','market','module','transmission','fuel','propulsion','generation','injectionType','fuelSystem','aspiration','controllerFamily'];
 if(Object.keys(vehicle).some(k=>!allowed.includes(k)))fail('invalid_chat_host');
 for(const [k,v] of Object.entries(vehicle)){if(k==='year'?(!Number.isInteger(v)||v<1886||v>2100):(typeof v!=='string'||v.length>160||/[\x00-\x1f\x7f]|@|\b[A-HJ-NPR-Z0-9]{17}\b/i.test(v)))fail('invalid_chat_host');}
 // No unbounded cross-vehicle enumeration from a chat.
 if(typeof vehicle.make!=='string'||!vehicle.make.trim()||typeof vehicle.model!=='string'||!vehicle.model.trim()||!Number.isInteger(vehicle.year))fail('invalid_chat_host');
 return Object.fromEntries(Object.entries(vehicle).filter(([k])=>['make','model','year','fuel','engine','controllerFamily'].includes(k)));
}
module.exports={createKnowledgeChat,parseQuestion,MAX_TURNS};
