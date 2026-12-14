"use strict";
// Composition root. The host chooses the isolated directory, independently
// reviewed catalogue, current entitlement/auth providers and key material.
// Importing this module never creates a listener, network request or worker.
const {openPrivateContributionStore}=require('./private-contribution-store.cjs');
const {createContributionService,createContributionWorker}=require('./contribution-service.cjs');
const {createContributionHttpHandler}=require('./contribution-http.cjs');
const {createRepositoryHeadReader,createKnowledgeReleaseService}=require('./release-service.cjs');
const {createGitHubPublicationQueue,envelopeCodec}=require('./github-publication-queue.cjs');
const {createGitHubPackageStore}=require('./github-package-store.cjs');
const crypto=require('node:crypto');
const {createCodec}=require('./encrypted-codec.cjs');
const {inspectReviewTarget}=require('./ecu-table-review.cjs');
const {tableReviewTarget}=require('./table-review-request.cjs');
const {captureBaseline,createCoverageResolver}=require('./table-review-coverage.cjs');
const {createTableReviewWorker}=require('./table-review-worker.cjs');
const {deriveTableReviewDraft}=require('./table-review-draft.cjs');
const {prepareReviewDossier}=require('./table-review-dossier.cjs');
const {createDirectoryReviewProvider,createDirectoryDossierSink}=require('./table-review-directory.cjs');
const {normalizeTrustedReviewers}=require('./table-review-attestation.cjs');
const {createDocumentEvidenceVerifier}=require('./table-review-documents.cjs');
const {createLocalDocumentaryAdvisor}=require('./knowledge-local-model.cjs');
const {annotateDossier}=require('./table-review-semantic.cjs');
const {openAssetReader}=require('./knowledge-asset-reader.cjs');
async function openContributionRuntime({directory,privateKey,queueKey,contentKey,create=false,authenticate,assertEntitled,
 evaluator,catalog,repository,repositoryToken,codec,signingPrivateKey,trustedPublicKey,contentKeyId,clock=Date.now,maxConcurrent=16,documentaryReview}){
 if(![privateKey,queueKey,contentKey].every(k=>Buffer.isBuffer(k)&&k.length===32)||
   crypto.timingSafeEqual(privateKey,queueKey)||crypto.timingSafeEqual(privateKey,contentKey)||crypto.timingSafeEqual(queueKey,contentKey))
   throw Error('contribution_keys_must_be_distinct');
 if(typeof authenticate!=='function'||typeof assertEntitled!=='function'||typeof evaluator?.evaluate!=='function')throw Error('invalid_runtime_config');
 const copied=Buffer.from(queueKey),content=Buffer.from(contentKey);
 let store;
 try{
  // Production path shares the existing signed package format. An injected
  // codec is reserved for an independently configured trusted host or fixture.
  const actualCodec=codec??createCodec({trustedPublicKey,signingPrivateKey,signingKeyId:'seed-01',allowExistingContentKey:true,
   resolveKey:async id=>{if(id!==contentKeyId)throw Error('unknown_content_key');return content;},
   newKey:async()=>({id:contentKeyId,key:content})});
  if(!codec&&!/^[a-f0-9]{32}$/.test(contentKeyId??''))throw Error('invalid_content_key_id');
  const repo=repository??createGitHubPackageStore({token:repositoryToken});
  const reviewers=normalizeTrustedReviewers(documentaryReview?.trustedReviewers??new Map(),{releasePublicKey:trustedPublicKey});
  const queue=createGitHubPublicationQueue({repository:repo,envelopes:envelopeCodec(copied),trustedReviewers:reviewers,documentaryAdmissionCodec:actualCodec});
  const trustedCatalog=Object.fromEntries(['variantIds','findingIds','resolutionIds','referenceIds'].map(k=>{
   if(!(catalog?.[k] instanceof Set))throw Error('invalid_catalogue');
   return [k,new Set(catalog[k])];
  }));
  store=await openPrivateContributionStore({directory,key:privateKey,create,assertEntitled,cancelQueue:id=>queue.cancel(id)});
  const service=createContributionService({store,authenticate,clock,assertTableTarget:async payload=>{
   const {corpus,manifest}=await actualCodec.open((await repo.readHead()).files);
   return captureBaseline(corpus,manifest.sequence,tableReviewTarget(payload));
  }});
  const worker=createContributionWorker({store,evaluator,catalog:trustedCatalog,queue,codec:actualCodec});
  // Keys are supplied to this independent process by its private host,
  // never from a Firebase callable, secret, or public Git repository.
  const releaseService=trustedPublicKey&&/^[a-f0-9]{32}$/.test(contentKeyId??'')
   ? createKnowledgeReleaseService({authenticate,trustedPublicKey,
     readHead:createRepositoryHeadReader({repository:repo,trustedPublicKey}),
     resolveKey:async id=>{if(id!==contentKeyId||closed)throw Object.assign(Error('not_found'),{code:'not_found'});return Buffer.from(content);}})
   : undefined;
  const handler=createContributionHttpHandler({service,releaseService,maxConcurrent});
  if(documentaryReview!==undefined&&(!documentaryReview||typeof documentaryReview!=='object'||
    (typeof documentaryReview.resolveReview==='function')===(typeof documentaryReview.directory==='string')))throw Error('invalid_documentary_provider');
  const documentaryProvider=documentaryReview===undefined?null:documentaryReview.resolveReview??await createDirectoryReviewProvider(documentaryReview.directory);
  if(documentaryReview?.prepareDossiers!==undefined&&typeof documentaryReview.prepareDossiers!=='boolean')throw Error('invalid_documentary_provider');
  if(documentaryReview?.deliverDossier!==undefined&&typeof documentaryReview.deliverDossier!=='function')throw Error('invalid_documentary_provider');
  if(documentaryReview?.deliverDossier&&documentaryReview.prepareDossiers!==true)throw Error('invalid_documentary_provider');
  const dossierSink=documentaryReview?.prepareDossiers===true?(documentaryReview.deliverDossier??await createDirectoryDossierSink(documentaryReview.directory)):undefined;
  const verifyDocuments=documentaryReview?.documentsDirectory===undefined?undefined:await createDocumentEvidenceVerifier(documentaryReview.documentsDirectory);
  const semanticAdvisor=documentaryReview?.localAdvisor===undefined?undefined:createLocalDocumentaryAdvisor(documentaryReview.localAdvisor);
  const documentaryWorker=documentaryReview===undefined?null:createTableReviewWorker({
   resolveReview:documentaryProvider,trustedReviewers:reviewers,queue,deliverDossier:dossierSink,verifyDocuments,dossierCacheLimit:documentaryReview.dossierCacheLimit,
   semanticAdvisor:dossierSink?semanticAdvisor:undefined,
   loadSnapshot:async()=>{
    const files=(await repo.readHead()).files;
    const {corpus,manifest}=await actualCodec.open(files);
    return {files,corpus,sequence:manifest.sequence};
   },
   openReader:documentaryReview.openReader??(snapshot=>openAssetReader(snapshot.files,{
    trustedPublicKey,signingKeyId:'seed-01',minimumSequence:snapshot.sequence,
    resolveKey:async id=>{if(id!==contentKeyId)throw Error('unknown_content_key');return content;}
   }))
  });
  let closed=false,busy=false,documentaryCursor=null,dossierBusy=false;
  return Object.freeze({handler,
   // These methods belong exclusively to the private trusted host. No HTTP
   // route accepts review digests, reviewer decisions or requeue requests.
   independentReviews:limit=>{if(closed)throw Error('runtime_closed');return store.independentReviews(limit);},
   async tableReviewTargets(limit){
    if(closed)throw Error('runtime_closed');
    const targets=await store.tableReviewTargets(limit);
    if(!targets.length)return [];
    const {corpus}=await actualCodec.open((await repo.readHead()).files);
    if(closed)throw Error('runtime_closed');
    return targets.map(target=>{
     try{return inspectReviewTarget(corpus,target);}
     catch(e){
      if(e.code!=='missing_table_reference')throw e;
      return {...target,status:'catalogue_target_unavailable',independentReviewRequired:true,publicationAuthorized:false};
     }
    });
   },
   // Trusted host only. Drafts are derived from catalogue records, never user files.
   async tableReviewDraft(request){
    if(closed)throw Error('runtime_closed');
    const {corpus}=await actualCodec.open((await repo.readHead()).files);
    if(closed)throw Error('runtime_closed');
    return deriveTableReviewDraft(corpus,request);
   },
   // Trusted host only; the caller receives an unsigned documentary dossier.
   async tableReviewDossier(request,{signal}={}){
    if(closed)throw Error('runtime_closed');
    if(dossierBusy)throw Error('documentary_dossier_busy');
    dossierBusy=true;
    try{
     signal?.throwIfAborted();
     const files=(await repo.readHead()).files;
     const {corpus,manifest}=await actualCodec.open(files);
     if(closed)throw Error('runtime_closed');
     const snapshot={files,corpus,sequence:manifest.sequence};
     const reader=await (documentaryReview?.openReader?documentaryReview.openReader(snapshot):openAssetReader(files,{
      trustedPublicKey,signingKeyId:'seed-01',minimumSequence:manifest.sequence,
      resolveKey:async id=>{if(id!==contentKeyId)throw Error('unknown_content_key');return content;}
     }));
     let result=await prepareReviewDossier({corpus,sequence:manifest.sequence,request,reader,signal});
     if(semanticAdvisor)result=await annotateDossier(corpus,result,semanticAdvisor,{signal});
     if(closed)throw Error('runtime_closed');
     signal?.throwIfAborted();return result;
    }finally{dossierBusy=false;}
   },
   requeueIndependent:record=>{if(closed)throw Error('runtime_closed');return store.requeueIndependent(record);},
   async runOnce(options){
    if(closed)throw Error('runtime_closed');
    if(busy)throw Error('worker_busy');
    busy=true;
    try{
     const counts=await worker.runOnce(options);
     options?.signal?.throwIfAborted();
     counts.documentaryResolved=0;
     try{
      if(await store.hasTableReviewBaselines()){
       options?.signal?.throwIfAborted();
       const {corpus,manifest}=await actualCodec.open((await repo.readHead()).files);
       if(closed)throw Error('runtime_closed');
       options?.signal?.throwIfAborted();
       const resolver=createCoverageResolver(corpus,manifest.sequence);
       counts.documentaryResolved=(await store.reconcileTableReviews(resolver,options?.limit??20,{signal:options?.signal})).resolved;
      }
     }catch(e){if(options?.signal?.aborted)throw e;counts.failed++;}
     options?.signal?.throwIfAborted();
     if(documentaryWorker){
      counts.documentaryReview=null;
      try{
       const limit=Math.min(4,options?.limit??20);
       let targets=await store.tableReviewTargets(limit,{after:documentaryCursor});
       options?.signal?.throwIfAborted();
       if(!targets.length&&documentaryCursor!==null){
        targets=await store.tableReviewTargets(limit);
       }
       options?.signal?.throwIfAborted();
       const last=targets.at(-1);
       const nextCursor=last?last.referenceBindingId+'\0'+last.candidateBindingId:null;
       counts.documentaryReview=await documentaryWorker.run(targets,{limit,signal:options?.signal});
       options?.signal?.throwIfAborted();
       // Advance only after a complete tick. Partial durable admissions
       // are idempotent and can be revisited rather than skipping a batch.
       documentaryCursor=nextCursor;
      }catch(e){if(options?.signal?.aborted)throw e;counts.failed++;}
     }
     options?.signal?.throwIfAborted();return counts;
    }finally{busy=false;}
   },async close(){
   // Host must first stop accepting HTTP requests and await its worker tick.
   if(closed)return;closed=true;try{await store.close();}finally{copied.fill(0);content.fill(0);}
  }});
 }catch(e){try{await store?.close();}finally{copied.fill(0);content.fill(0);}throw e;}
}
module.exports={openContributionRuntime};
