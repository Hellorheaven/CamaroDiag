"use strict";
// Optional trusted host tick. The resolver is an independent documentary
// review provider, not an LLM given permission to attest its own guesses.
// It sees signed catalogue targets only, never private proposal records.
const {inspectReviewTarget,preflightTableReview}=require('./ecu-table-review.cjs');
const {verifyAttestation,reviewJobId,normalizeTrustedReviewers}=require('./table-review-attestation.cjs');
const {isDeepStrictEqual}=require('node:util');
const {prepareReviewDossier}=require('./table-review-dossier.cjs');
const {digest}=require('./ecu-reference.cjs');
const {qualifyReviewDossier}=require('./table-review-qualification.cjs');
const fail=code=>{throw Object.assign(Error(code),{code});};
function createTableReviewWorker({loadSnapshot,openReader,resolveReview,trustedReviewers,queue,deliverDossier,dossierCacheLimit=64,verifyDocuments,semanticAdvisor,clock=Date.now}){
 if(typeof loadSnapshot!=='function'||typeof openReader!=='function'||typeof resolveReview!=='function'||
    !(trustedReviewers instanceof Map)||!trustedReviewers.size||typeof queue?.enqueueAttestedTableReview!=='function')fail('invalid_documentary_worker');
 if(deliverDossier!==undefined&&typeof deliverDossier!=='function')fail('invalid_documentary_worker');
 if(verifyDocuments!==undefined&&typeof verifyDocuments!=='function')fail('invalid_documentary_worker');
 if(semanticAdvisor!==undefined&&(typeof semanticAdvisor?.advise!=='function'||!deliverDossier))fail('invalid_documentary_worker');
 if(!Number.isInteger(dossierCacheLimit)||dossierCacheLimit<0||dossierCacheLimit>256||typeof clock!=='function')fail('invalid_documentary_worker');
 const now=()=>{const t=clock();if(!Number.isSafeInteger(t)||t<0)fail('invalid_documentary_clock');return t;};
 const keys=normalizeTrustedReviewers(trustedReviewers);
 // Cache only successful deliveries, never raw images or private requests.
 // A new release (or any changed catalogue content) invalidates all entries.
 const delivered=new Map();let catalogueKey=null;
 const CACHE_AGE=6*60*60*1000,MODEL_RETRY_AGE=10*60*1000;
 let busy=false;
 return Object.freeze({async run(targets,{limit=4,signal}={}){
  if(busy)fail('documentary_worker_busy');
  if(!Array.isArray(targets)||targets.length>100||!Number.isInteger(limit)||limit<1||limit>4)fail('invalid_documentary_batch');
  busy=true;
  const counts={attempted:0,waiting:0,held:0,queued:0,alreadyIntegrated:0,failed:0};
  if(deliverDossier){counts.dossiersPrepared=0;counts.dossiersReused=0;}
  if(verifyDocuments)counts.documentaryFilesHeld=0;
  if(semanticAdvisor)counts.semanticAdviceUnavailable=0;
  try{
   signal?.throwIfAborted();
   if(!targets.length)return counts;
   const snapshot=await loadSnapshot();
   const {corpus,sequence}=snapshot;
   if(deliverDossier){
    const nextKey=sequence+':'+digest(corpus);
    if(nextKey!==catalogueKey){delivered.clear();catalogueKey=nextKey;}
   }
   const seen=new Set();
   let reader;
   for(const request of targets){
    signal?.throwIfAborted();
    if(counts.attempted>=limit)break;
    const key=JSON.stringify([request.referenceBindingId,request.candidateBindingId].sort());
    if(seen.has(key))continue;
    seen.add(key);counts.attempted++;
    try{
     const target=inspectReviewTarget(corpus,request);
     if(target.status==='ambiguous_existing_pair'){counts.held++;continue;}
     // The resolver receives no binary data, local analysis, request UUID,
     // participant details, scores or model credentials.
     const bundle=await resolveReview(structuredClone(target),{sequence,signal});
     signal?.throwIfAborted();
     if(bundle==null){
      const cached=delivered.get(key),time=deliverDossier?now():0;
      if(deliverDossier&&cached&&time>=cached.at&&time-cached.at<cached.maxAge){
       delivered.delete(key);delivered.set(key,cached);counts.dossiersReused++;
      }else if(deliverDossier){
       delivered.delete(key);
       // A missing independent review can trigger an unsigned dossier only.
       // Never pass a participant record or manufacture an attestation.
       reader??=await openReader(snapshot);
       let dossier=await prepareReviewDossier({corpus,sequence,request,reader,signal});
       signal?.throwIfAborted();
       if(semanticAdvisor){
        const {annotateDossier}=require('./table-review-semantic.cjs');
        dossier=await annotateDossier(corpus,dossier,semanticAdvisor,{signal});
        dossier={...dossier,qualification:qualifyReviewDossier(dossier)};
        if(dossier.semanticAdvisory.status==='model_unavailable')counts.semanticAdviceUnavailable++;
       }
       signal?.throwIfAborted();
       await deliverDossier(dossier,{signal});
       signal?.throwIfAborted();
       counts.dossiersPrepared++;
       if(dossierCacheLimit){
        delivered.set(key,{at:now(),maxAge:dossier.semanticAdvisory?.status==='model_unavailable'?MODEL_RETRY_AGE:CACHE_AGE});
        while(delivered.size>dossierCacheLimit)delivered.delete(delivered.keys().next().value);
       }
      }
      counts.waiting++;continue;
     }
     delivered.delete(key);
     const attested=structuredClone(bundle);
     const reviewed=verifyAttestation({corpus,sequence,request,bundle:attested,trustedReviewers:keys});
     if(verifyDocuments){
      const report=await verifyDocuments(structuredClone(attested.statement.evidence),{signal});
      signal?.throwIfAborted();
      if(report?.allMatched!==true){counts.held++;counts.documentaryFilesHeld++;continue;}
     }
     reader??=await openReader(snapshot);
     const preflight=await preflightTableReview({corpus,request,change:reviewed.change,reader,signal});
     signal?.throwIfAborted();
     if(preflight.status==='already_integrated'){counts.alreadyIntegrated++;continue;}
     if(preflight.status!=='numeric_preflight_passed'){counts.held++;continue;}
     // Do not admit a signature against a stale source catalogue.
     const latest=await loadSnapshot();
     signal?.throwIfAborted();
     if(latest.sequence!==sequence||!isDeepStrictEqual(latest.corpus,corpus)){counts.held++;continue;}
     const result=await queue.enqueueAttestedTableReview(reviewJobId(reviewed.changeDigest),attested);
     if(result.status==='pending')counts.queued++;
     else if(result.status==='published'||result.status==='already_integrated')counts.alreadyIntegrated++;
     else counts.held++;
    }catch(e){signal?.throwIfAborted();counts.failed++;}
   }
   return counts;
  }finally{busy=false;}
 }});
}
module.exports={createTableReviewWorker};
