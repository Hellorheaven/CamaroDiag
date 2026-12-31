"use strict";
// Local, deterministic evidence tools. No ECU transport, publication, secrets,
// arbitrary model-selected files, network access or model-provider dependency.
const {validate}=require('./publication-engine.cjs');
const {validTopics}=require('./flexfuel-topics.cjs');
const {flexFuelReviewCoverage}=require('./table-review-targets.cjs');
const {validateCommunityDefinitions}=require('./community-definitions.cjs');
const {createHash}=require('node:crypto');
const {normalize}=require('./diagnostic-standard.cjs');
const {lookup,makeCandidate,digest:variantDigest}=require('./ecu-reference.cjs');
const {hierarchy}=require('./ecu-asset-library.cjs');
const {createReader}=require('./encrypted-codec.cjs');
const SCHEMA='camarodiag-evidence-v1';
const TYPES=['firmware','calibration','calibration_definition','diagnostic_definition','memory_layout'];
const DTC=/^[PBCU][0-3][0-9A-F]{3}$/;
const norm=v=>typeof v==='string'?v.normalize('NFD').replace(/\p{M}/gu,'').toLowerCase().replace(/[^a-z0-9]+/g,' ').trim():'';
const fail=code=>{throw Object.assign(Error(code),{code});};
function shape(x,allowed,required=[]){if(!x||Object.getPrototypeOf(x)!==Object.prototype||Object.keys(x).some(k=>!allowed.includes(k))||required.some(k=>!Object.hasOwn(x,k)))fail('invalid_tool_request');}
function text(v,max=160){if(typeof v!=='string'||v.length>max||/[\x00-\x1f\x7f]/.test(v)||/\b[A-HJ-NPR-Z0-9]{17}\b/i.test(v)||/@/.test(v))fail('invalid_tool_request');return v.trim();}
const vehicleKeys=['make','model','year','engine','market','module','transmission','fuel','propulsion','generation','injectionType','fuelSystem','aspiration','controllerFamily'];
function vehicle(v){shape(v,vehicleKeys);const out={};for(const [k,val] of Object.entries(v)){if(k==='year'){if(!Number.isInteger(val)||val<1886||val>2100)fail('invalid_tool_request');out[k]=val;}else out[k]=text(val);}return out;}
function queryCodes(v){if(!Array.isArray(v)||v.length>32||v.some(x=>typeof x!=='string'||!DTC.test(x.toUpperCase())))fail('invalid_tool_request');return [...new Set(v.map(x=>x.toUpperCase()))];}
const stop=new Set('the and for with from that this des les une dans pour sur avec est par aux un du de la le en of to au car vehicle moteur engine'.split(' '));
const words=s=>new Set(norm(s).split(' ').filter(x=>x.length>=3&&!stop.has(x)));
const overlap=(a,b)=>[...a].filter(x=>b.has(x)).length;
function compare(a,b){if(!norm(a)||!norm(b))return 'unknown';return norm(a)===norm(b)?'match':'conflict';}
function inspectScope(v,q,module){
 const checks=[];function add(key,a,b){if(a!==null&&a!==undefined&&a!=='')checks.push([key,compare(a,b)]);}
 add('make',v.make,q.make);add('model',v.model,q.model);add('market',v.market,q.market);add('generation',v.generation,q.generation);add('module',module,q.module);
 const lo=v.model_year?.from,hi=v.model_year?.to;
 checks.push(['model_year',Number.isInteger(lo)&&Number.isInteger(hi)&&q.year?q.year>=lo&&q.year<=hi?'match':'conflict':'unknown']);
 const p=v.powertrain??{};
 if(p.engine_codes?.length)checks.push(['engine',q.engine?p.engine_codes.some(x=>compare(x,q.engine)==='match')?'match':'unknown':'unknown']);
 else if(p.engine_descriptor)checks.push(['engine',['all','all engines','all documented'].includes(norm(p.engine_descriptor))?'unknown':compare(p.engine_descriptor,q.engine)]);
 add('transmission',p.transmission_descriptor,q.transmission);add('propulsion',p.propulsion,q.propulsion);
 add('injection_type',p.injection_type,q.injectionType);add('fuel_system',p.fuel_system,q.fuelSystem);add('aspiration',p.aspiration,q.aspiration);
 if(p.fuels?.length)checks.push(['fuels',!q.fuel?'unknown':p.fuels.some(f=>compare(f,q.fuel)==='match')?'match':'conflict']);
 // Preserve unknown restrictions as separate, named prerequisites. Never
 // turn a missing qualifier into an exact match or silently drop it.
 const unknown=(key,condition)=>{if(condition)checks.push([key,'unknown']);};
 unknown('documented_scope',v.scope_status!=='documented_scope'||!v.make||!v.model);
 for(const key of ['body_descriptor','vehicle_category','build_until'])unknown(key,v[key]);
 for(const key of ['equipment','option_codes','restrictions'])unknown(key,v[key]?.length);
 for(const key of ['flex_fuel','ethanol_max_percent'])unknown(key,p[key]!==null&&p[key]!==undefined);
 for(const key of ['displacement_cm3','cylinders','conversion_status','transmission_type'])unknown(key,p[key]);
 unknown('transmission_codes',p.transmission_codes?.length);
 const missing=checks.filter(x=>x[1]==='unknown').map(x=>x[0]);
 const conflicting=checks.filter(x=>x[1]==='conflict').map(x=>x[0]);
 return {status:conflicting.length?'conflict':checks.length&&!missing.length?'match':'unknown',missing,conflicting};
}
function matchScope(v,q,module){return inspectScope(v,q,module).status;}
function evidenceSource(s){return {id:s.id,url:s.url??null,locator:s.locator??null,verification:s.verification??null};}
function traceability(evidence,recordVerification){
 const grouped=new Map();
 for(const ref of evidence){const rows=grouped.get(ref.id)??[];rows.push(ref);grouped.set(ref.id,rows);}
 return {uniqueSources:grouped.size,
  sourcesWithLocator:[...grouped.values()].filter(rows=>rows.some(r=>typeof r.locator==='string'&&r.locator.trim()!==''&&r.locator!=='—')).length,
  sourcesWithReviewDeclared:[...grouped.values()].filter(rows=>rows.every(r=>r.verification==='document_reviewed')).length,
  recordVerification:recordVerification??null,vehicleVerified:false};
}
function excerpt(r){const c=r.content;return typeof c.original_text==='string'?c.original_text:typeof c.summary?.fr==='string'?c.summary.fr:typeof c.summary?.en==='string'?c.summary.en:'';}
// Coverage is calculated before display truncation; the absence of a match
// describes the local corpus search, not the absence of an automotive fault.
function coverageReport(codes,hits,community){
 const rank={documented_scope:0,scope_unconfirmed:1,analogy:2};
 const byCode=new Map(codes.map(code=>[code,{code,documentaryMatches:0,communityMatches:0,bestScope:null,metadataIncomplete:false}]));
 for(const h of hits)for(const code of h.matchedDtcs){
  const row=byCode.get(code);if(!row)continue;
  row.documentaryMatches++;
  if(row.bestScope===null||rank[h.status]<rank[row.bestScope])row.bestScope=h.status;
  const t=h.traceability;
  if(!t||t.sourcesWithLocator<t.uniqueSources||t.sourcesWithReviewDeclared<t.uniqueSources)row.metadataIncomplete=true;
 }
 for(const h of community)for(const code of h.matchedDtcs){
  const row=byCode.get(code);if(row)row.communityMatches++;
 }
 return {codes:[...byCode.values()].map(row=>({...row,status:row.bestScope??(row.communityMatches?'community_only':'no_matching_reference')})),
  totalDocumentaryMatches:hits.length,totalCommunityMatches:community.length,vehicleVerified:false};
}
function diagnosticTool(corpus,input,definitions){shape(input,['vehicle','dtcs','symptoms','limit','fuelTopics'],['vehicle','dtcs','symptoms']);const q=vehicle(input.vehicle),codes=queryCodes(input.dtcs),symptoms=text(input.symptoms,512),terms=words(symptoms),limit=input.limit??12;
 const fuelTopics=input.fuelTopics;
 if(fuelTopics!==undefined&&(!validTopics(fuelTopics)||codes.length))fail('invalid_tool_request');
 if(!Number.isInteger(limit)||limit<1||limit>30||!codes.length&&!terms.size&&!fuelTopics)fail('invalid_tool_request');
 const sourceMap=new Map(corpus.sources.map(s=>[s.id,s]));const result=[];const communityScopes=new Map();const communityRows=corpus.community_entries??[];const wantedVariants=new Set(communityRows.map(x=>x.variantId));
 for(const row of corpus.entries){const r=row.diagnostic_v2??normalize(row,sourceMap),d=r.diagnostic,variants=r.applicability.variants;
  if(wantedVariants.size&&row.diagnostic_v2)for(const v of variants){if(v.scope_status==='documented_scope'&&v.make&&v.model&&Number.isInteger(v.model_year?.from)&&Number.isInteger(v.model_year?.to)){const key='variant.'+variantDigest(v);if(!wantedVariants.has(key))continue;const status=matchScope(v,q,d.module_descriptor);const current=communityScopes.get(key)??[];current.push(r.applicability.requires_individual_verification||d.protocol_status||d.symptom_bytes?.length?'unknown':status);communityScopes.set(key,current);}}
  const primary=d.primary_dtc?.namespace==='obd_dtc'?d.primary_dtc.code:null;const conditions=d.condition.codes??[];const related=d.related_dtcs??[];
  const explicit=new Set([...(primary?[primary]:[]),...conditions,...related]);const matched=codes.filter(x=>explicit.has(x));
  const content=excerpt(r);const symptomScore=overlap(terms,words([row.topic,content,...(row.keywords??[])].join(' ')));
  // Match a documented code, never just a coincidental code mention in free text.
  if(fuelTopics){
   if(!fuelTopics.includes(String(r.topic).toLowerCase())||conditions.length||primary)continue;
  }else if(codes.length?!matched.length:symptomScore<1)continue;
  const primaryOrCondition=matched.some(x=>x===primary||conditions.includes(x));
  const conditionMet=conditions.filter(x=>codes.includes(x)).length>=d.condition.minimum_matching;
  const scopeDetails=variants.map(v=>{
   const detail=inspectScope(v,q,d.module_descriptor);
   // Exact fuel topics are not generic DTC analogies. If a variant declares
   // only other engines, do not count it as merely unconfirmed.
   if(fuelTopics&&q.engine&&v.powertrain?.engine_codes?.length){
    const engines=v.powertrain.engine_codes.filter(e=>!['','all','all engines','all documented','unknown','inconnu'].includes(norm(e)));
    if(engines.length&&!engines.some(e=>compare(e,q.engine)==='match'))
     return {...detail,status:'conflict',conflicting:[...new Set([...detail.conflicting,'engine'])],missing:detail.missing.filter(k=>k!=='engine')};
   }
   return detail;
  });
  let states=scopeDetails.map(v=>v.status);
  let status=states.includes('match')?'documented_scope':states.includes('unknown')?'scope_unconfirmed':'conflict';
  if(status==='documented_scope'&&(!conditionMet||codes.length&&!primaryOrCondition||r.applicability.requires_individual_verification||d.symptom_bytes?.length||d.protocol_status))status='scope_unconfirmed';
  if(status==='conflict'){
   if(fuelTopics)continue;
   // Across vehicles only documented generic P0 codes, or a meaningful symptom
   // match with the same manufacturer and explicit engine. No safety-critical
   // or manufacturer-specific diagnostic/flash/electrical procedures transfer.
   const sameEngine=variants.some(v=>compare(v.make,q.make)==='match'&&((v.powertrain?.engine_codes??[]).some(e=>compare(e,q.engine)==='match')||(!['all','all engines','all documented'].includes(norm(v.powertrain?.engine_descriptor))&&compare(v.powertrain?.engine_descriptor,q.engine)==='match')));
   const diagnosticTopic=!!primary||conditions.length>0;
   if(d.safety_critical===true||!diagnosticTopic||!conditionMet||codes.length&&(!primaryOrCondition||matched.some(x=>!/^P0[0-9A-F]{3}$/.test(x))||codes.some(x=>!/^P0[0-9A-F]{3}$/.test(x)))||!codes.length&&!(sameEngine&&symptomScore>=2))continue;
   status='analogy';
  }
  const prerequisites=[];
  if(!conditionMet)prerequisites.push('required_dtc_combination');
  if(codes.length&&!primaryOrCondition)prerequisites.push('primary_dtc_unconfirmed');
  if(r.applicability.requires_individual_verification)prerequisites.push('individual_verification');
  if(d.symptom_bytes?.length)prerequisites.push('symptom_bytes');
  if(d.protocol_status)prerequisites.push('protocol_status');
  // Keep alternative variants separate. A missing qualifier from one
  // alternative must not become a requirement for every other variant.
  const relevant=scopeDetails.filter(v=>v.status=== (states.includes('match')?'match':states.includes('unknown')?'unknown':'conflict'));
  const uniqueScopeDetails=[...new Map(relevant.map(v=>[JSON.stringify(v),v])).values()];
  const qualification={scopeOptions:uniqueScopeDetails.slice(0,8),scopeOptionCount:uniqueScopeDetails.length,prerequisites};
  const evidence=r.evidence.references.map(ref=>({...evidenceSource(sourceMap.get(ref.source_id)),locator:ref.locator??sourceMap.get(ref.source_id).locator??null}));
  result.push({recordId:row.id,status,score:matched.length*10+(primaryOrCondition?5:0)+symptomScore,matchedDtcs:matched,conditionMet,topic:r.topic,originalText:content.slice(0,2500),safetyCritical:d.safety_critical===true,modelExcerptEligible:content.length<=2500,scope:variants,qualification,sourceReferences:evidence,evidenceStatus:r.evidence.record_verification,traceability:traceability(evidence,r.evidence.record_verification),vehicleVerified:false,executionAuthorized:false,limitations:status==='analogy'?'Hypothesis only: do not transfer thresholds, addresses, pinouts, calibration values or procedures.':status==='scope_unconfirmed'?'Applicability or code prerequisites unconfirmed. Verify on this vehicle.':'Documented scope is not a diagnosis confirmed on this vehicle.'});
 }
 const rank={documented_scope:0,scope_unconfirmed:1,analogy:2};result.sort((a,b)=>rank[a.status]-rank[b.status]||b.score-a.score||a.recordId.localeCompare(b.recordId));
 const communityLeads=[],outcomes=new Map(),findingKeys=new Map();for(const row of communityRows){const scopes=communityScopes.get(row.variantId);if(!scopes?.length||!scopes.every(x=>x==='match')||!row.dtcs.length||!row.dtcs.every(x=>codes.includes(x)))continue;const finding=definitions.get(row.findingId),resolution=definitions.get(row.resolutionId);
  if(finding&&resolution){
   const key=JSON.stringify([row.variantId,row.kind,row.dtcs,finding.text.fr,finding.text.en]);
   const values=outcomes.get(key)??new Set();
   values.add(JSON.stringify([resolution.text.fr,resolution.text.en]));outcomes.set(key,values);findingKeys.set(row.id,key);
  }
  communityLeads.push({recordId:row.id,status:finding&&resolution?'reviewed_community_observation':'community_reference_only',matchedDtcs:row.dtcs,sourceReferences:row.referenceIds.map(id=>evidenceSource(sourceMap.get(id))),findingResolved:!!finding,resolutionResolved:!!resolution,finding:finding?.text??null,resolution:resolution?.text??null,vehicleVerified:false,executionAuthorized:false});}
 for(const lead of communityLeads)if((outcomes.get(findingKeys.get(lead.recordId))?.size??0)>1)lead.alternativeOutcome=true;
 return {coverage:coverageReport(codes,result,communityLeads),hits:result.slice(0,limit),communityLeads:communityLeads.sort((a,b)=>a.recordId.localeCompare(b.recordId)).slice(0,limit),unresolvedCommunityCount:communityRows.filter(r=>!definitions.has(r.findingId)||!definitions.has(r.resolutionId)).length,executionAuthorized:false};}
function identifyTool(corpus,input){shape(input,['controller','software','kinds'],['controller','software']);const kinds=input.kinds??TYPES;if(!Array.isArray(kinds)||!kinds.length||kinds.length>5||kinds.some(x=>!TYPES.includes(x)))fail('invalid_tool_request');
 const refs=corpus.ecu_references??[],sources=new Map(corpus.sources.map(s=>[s.id,s]));const results=[];
 for(const kind of [...new Set(kinds)]){
  // The marker is local-only; never becomes a source record or contribution.
  const candidate={kind,format:'other',controller:input.controller,software:input.software,variantIds:[],sourceIds:['local-query'],origin:'unknown'};makeCandidate(candidate);
  const result=lookup(candidate,refs);const exact=new Set(result.referenceIds);const related=new Set(result.relatedIds);
  const objects=new Map((corpus.ecu_binary_objects??[]).map(o=>[o.id,o]));
  const available=(corpus.ecu_asset_bindings??[]).filter(b=>b.kind===kind&&b.referenceIds.some(x=>exact.has(x))).map(b=>({bindingId:b.id,objectId:b.objectId,kind:b.kind,format:b.format,origin:b.origin,sizeBytes:objects.get(b.objectId).sizeBytes,referenceIds:b.referenceIds,executionAuthorized:false}));
  results.push({kind,status:result.status,referenceIds:result.referenceIds.slice(0,100),matchingReferenceCount:result.referenceIds.length,related:refs.filter(r=>related.has(r.id)).slice(0,50).map(r=>({id:r.id,identityMatch:exact.has(r.id),controller:r.controller,software:r.software,sourceReferences:r.sourceIds.map(id=>evidenceSource(sources.get(id))),origin:r.origin})),availableAssets:available.slice(0,50),binaryIdentical:false,flashAuthorized:false,localReviewSuggested:kind==='firmware'&&result.status==='unknown_identity'});
 }return {results,executionAuthorized:false};}
function listAssets(corpus,input){shape(input,['vehicle','kind','limit'],['vehicle']);shape(input.vehicle,['make','model','year','fuel','engine','controllerFamily']);const q=vehicle(input.vehicle),kind=input.kind??null,limit=input.limit??30;if(kind!==null&&!TYPES.includes(kind)||!Number.isInteger(limit)||limit<1||limit>100)fail('invalid_tool_request');const byRef=new Map((corpus.ecu_references??[]).map(r=>[r.id,r]));const bySource=new Map(corpus.sources.map(s=>[s.id,s]));const folders={firmware:'firmware',calibration:'cartography',calibration_definition:'definitions',diagnostic_definition:'definitions',memory_layout:'definitions'};
 // Hierarchy is a navigation view, not a compatibility determination. Require
 // exact provided vehicle labels and year; unknown fuels do not equal any fuel.
 const rows=hierarchy(corpus).filter(r=>{const [folder,make,model,year,fuel,engine,controller]=r.path.split('/').map(decodeURIComponent);return (!kind||folder===folders[kind]&&r.referenceIds.some(id=>byRef.get(id)?.kind===kind))&&(!q.make||compare(q.make,make)==='match')&&(!q.model||compare(q.model,model)==='match')&&(!q.year||String(q.year)===year)&&(!q.fuel||compare(q.fuel,fuel)==='match')&&(!q.engine||compare(q.engine,engine)==='match')&&(!q.controllerFamily||compare(q.controllerFamily,controller)==='match');});
 return {assets:rows.slice(0,limit).map(r=>({...r,sourceReferences:[...new Set(r.referenceIds.flatMap(id=>byRef.get(id)?.sourceIds??[]))].map(id=>evidenceSource(bySource.get(id)))})),total:rows.length,compatibilityConfirmed:false,executionAuthorized:false};}
// Tool arguments cannot select arbitrary files or transports. A trusted host
// supplies already-opened local buffers separately; only a bounded summary is returned.
function compareLocal(left,right){if(!Buffer.isBuffer(left)||!Buffer.isBuffer(right)||!left.length||!right.length||Math.max(left.length,right.length)>64*1024*1024)fail('invalid_local_buffers');let changed=0,ranges=0,active=false;const compared=Math.min(left.length,right.length);for(let i=0;i<compared;i++){if(left[i]!==right[i]){changed++;if(!active)ranges++;active=true;}else active=false;}return {referenceSize:left.length,observedSize:right.length,comparedBytes:compared,changedBytes:changed,changedRanges:ranges,appendedBytes:Math.max(0,right.length-left.length),missingBytes:Math.max(0,left.length-right.length),identical:changed===0&&left.length===right.length,compatibilityConfirmed:false,executionAuthorized:false};}
function createOrchestrator(verifiedCorpus){const corpus=structuredClone(validate(verifiedCorpus));
 const definitions=validateCommunityDefinitions(corpus);
 const tools=Object.freeze(['diagnose','identify_ecu','list_assets','compare_local','flexfuel_coverage']);
 function run(name,args,localBuffers){let data;switch(name){case 'diagnose':data=diagnosticTool(corpus,args,definitions);break;case 'identify_ecu':data=identifyTool(corpus,args);break;case 'list_assets':data=listAssets(corpus,args);break;case 'flexfuel_coverage':shape(args,['vehicle'],['vehicle']);data=flexFuelReviewCoverage(corpus,args.vehicle);break;case 'compare_local':shape(args,[]);if(!localBuffers)fail('local_buffers_required');data=compareLocal(localBuffers.reference,localBuffers.observed);break;default:fail('unsupported_tool');}return {schema:SCHEMA,tool:name,corpusRevision:corpus.revision,evidenceOnly:true,executionAuthorized:false,data:structuredClone(data)};}
 return Object.freeze({tools,run});}
async function openOrchestrator(files,{trustedPublicKey,signingKeyId,resolveKey,minimumSequence=1,expectedManifestHash}){
 if(!Number.isSafeInteger(minimumSequence)||minimumSequence<1)fail('invalid_minimum_sequence');
 if(expectedManifestHash!==undefined&&(typeof expectedManifestHash!=='string'||! /^[a-f0-9]{64}$/.test(expectedManifestHash)))fail('invalid_release_floor');
 const {manifest,corpus}=await createReader({trustedPublicKey,signingKeyId,resolveKey}).open(files);
 const manifestHash=createHash('sha256').update(files['manifest.json']).digest('hex');
 if(manifest.sequence<minimumSequence||manifest.sequence===minimumSequence&&expectedManifestHash!==undefined&&manifestHash!==expectedManifestHash)fail('rollback_detected');
 return {sequence:manifest.sequence,manifestHash,orchestrator:createOrchestrator(corpus)};
}
module.exports={SCHEMA,createOrchestrator,openOrchestrator,compareLocal};
