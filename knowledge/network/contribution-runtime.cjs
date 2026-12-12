"use strict";
// Composition root. The host chooses the isolated directory, independently
// reviewed catalogue, current entitlement/auth providers and key material.
// Importing this module never creates a listener, network request or worker.
const {openPrivateContributionStore}=require('./private-contribution-store.cjs');
const {createContributionService,createContributionWorker}=require('./contribution-service.cjs');
const {createContributionHttpHandler}=require('./contribution-http.cjs');
const {createGitHubPublicationQueue,envelopeCodec}=require('./github-publication-queue.cjs');
const {createGitHubPackageStore}=require('./github-package-store.cjs');
const crypto=require('node:crypto');
async function openContributionRuntime({directory,privateKey,queueKey,contentKey,create=false,authenticate,assertEntitled,
 evaluator,catalog,repository,repositoryToken,codec,clock=Date.now,maxConcurrent=16}){
 if(![privateKey,queueKey,contentKey].every(k=>Buffer.isBuffer(k)&&k.length===32)||
   crypto.timingSafeEqual(privateKey,queueKey)||crypto.timingSafeEqual(privateKey,contentKey)||crypto.timingSafeEqual(queueKey,contentKey))
   throw Error('contribution_keys_must_be_distinct');
 if(typeof authenticate!=='function'||typeof assertEntitled!=='function'||typeof evaluator?.evaluate!=='function'||!codec)throw Error('invalid_runtime_config');
 const copied=Buffer.from(queueKey);
 let store;
 try{
  const repo=repository??createGitHubPackageStore({token:repositoryToken});
  const queue=createGitHubPublicationQueue({repository:repo,envelopes:envelopeCodec(copied)});
  const trustedCatalog=Object.fromEntries(['variantIds','findingIds','resolutionIds','referenceIds'].map(k=>{
   if(!(catalog?.[k] instanceof Set))throw Error('invalid_catalogue');
   return [k,new Set(catalog[k])];
  }));
  store=await openPrivateContributionStore({directory,key:privateKey,create,assertEntitled,cancelQueue:id=>queue.cancel(id)});
  const service=createContributionService({store,authenticate,clock});
  const worker=createContributionWorker({store,evaluator,catalog:trustedCatalog,queue,codec});
  const handler=createContributionHttpHandler({service,maxConcurrent});
  let closed=false;
  return Object.freeze({handler,runOnce:options=>{
   if(closed)throw Error('runtime_closed');return worker.runOnce(options);
  },async close(){
   // Host must first stop accepting HTTP requests and await its worker tick.
   if(closed)return;closed=true;try{await store.close();}finally{copied.fill(0);}
  }});
 }catch(e){try{await store?.close();}finally{copied.fill(0);}throw e;}
}
module.exports={openContributionRuntime};
