"use strict";
// Trusted maintainer only. Uses the same queue and repository as the existing
// publication worker; no signing private key needed for review admission.
const fs=require('node:fs/promises'),crypto=require('node:crypto');
const {createReader}=require('./encrypted-codec.cjs');
const {createGitHubPackageStore}=require('./github-package-store.cjs');
const {keyBytes,envelopeCodec,createGitHubPublicationQueue}=require('./github-publication-queue.cjs');
const {inspectReviewTarget,preflightTableReview,enqueueTableReview}=require('./ecu-table-review.cjs');
const {openAssetReader}=require('./knowledge-asset-reader.cjs');
const {deriveTableReviewDraft}=require('./table-review-draft.cjs');
const {prepareReviewDossier}=require('./table-review-dossier.cjs');
const {parseTrustedReviewers,verifyAttestation,reviewJobId}=require('./table-review-attestation.cjs');
const {createDocumentEvidenceVerifier}=require('./table-review-documents.cjs');
const {createLocalDocumentaryAdvisor}=require('./knowledge-local-model.cjs');
const {annotateDossier}=require('./table-review-semantic.cjs');
const PUBLIC_KEY='-----BEGIN PUBLIC KEY-----\nMCowBQYDK2VwAyEA0aSwn2Hi2ukB2kWvivAzP/aBSLsROzbcwtYZEzuTOwY=\n-----END PUBLIC KEY-----\n';
const UUID=/^[0-9a-f]{8}-[0-9a-f]{4}-4[0-9a-f]{3}-[89ab][0-9a-f]{3}-[0-9a-f]{12}$/;
async function readReview(file){
 const h=await fs.open(file,'r');
 try{
  const st=await h.stat();if(!st.isFile()||st.size<1||st.size>1024*1024)throw Error('invalid_review_file');
  const bytes=Buffer.alloc(st.size);
  try{
   let n=0;
   while(n<bytes.length){const r=await h.read(bytes,n,bytes.length-n,n);if(!r.bytesRead)throw Error('changed_file');n+=r.bytesRead;}
   if((await h.read(Buffer.alloc(1),0,1,n)).bytesRead)throw Error('changed_file');
   return JSON.parse(new TextDecoder('utf-8',{fatal:true}).decode(bytes));
  }finally{bytes.fill(0);}
 }finally{await h.close();}
}
async function main(args=process.argv.slice(2)){
 const [cmd,a,b]=args;
 if(cmd==='--help'){
  console.log('inspect <reference-binding-id> <candidate-binding-id>\ndraft <reference-binding-id> <candidate-binding-id>\ndossier <reference-binding-id> <candidate-binding-id>\ndossier-advice <reference-binding-id> <candidate-binding-id>\nverify-signed <signed-dossier.json>\nenqueue-signed <signed-dossier.json>\npreflight <independently-reviewed-change.json>\nenqueue <job-uuid> <independently-reviewed-change.json>\nUses protected KNOWLEDGE_REPO_TOKEN, KNOWLEDGE_CONTENT_KEY_ID, KNOWLEDGE_ENCRYPTION_KEY and (enqueue or enqueue-signed) KNOWLEDGE_QUEUE_KEY. Signed commands also require KNOWLEDGE_DOCUMENTARY_REVIEWERS. Optional KNOWLEDGE_DOCUMENTARY_DIRECTORY checks local source files. dossier-advice requires CAMARODIAG_LOCAL_MODEL and CAMARODIAG_LOCAL_ONLY_ACK=1.');
  return;
 }
 if(!['inspect','draft','dossier','dossier-advice','preflight','enqueue','verify-signed','enqueue-signed'].includes(cmd)||!a||args.length!==(['preflight','verify-signed','enqueue-signed'].includes(cmd)?2:3)||cmd==='enqueue'&&!UUID.test(a))throw Error('usage');
 let content,queueKey;
 try{
  content=keyBytes(process.env.KNOWLEDGE_ENCRYPTION_KEY);
  const idKey=process.env.KNOWLEDGE_CONTENT_KEY_ID;
  if(!/^[a-f0-9]{32}$/.test(idKey??''))throw Error('invalid_key');
  if(cmd==='enqueue'||cmd==='enqueue-signed'){
   queueKey=keyBytes(process.env.KNOWLEDGE_QUEUE_KEY);
   if(crypto.timingSafeEqual(content,queueKey))throw Error('invalid_keys');
  }
  const repository=createGitHubPackageStore({token:process.env.KNOWLEDGE_REPO_TOKEN});
  const codec=createReader({trustedPublicKey:PUBLIC_KEY,signingKeyId:'seed-01',
   resolveKey:async id=>{if(id!==idKey)throw Error('unknown_key');return content;}});
  const files=(await repository.readHead()).files;
  const {corpus,manifest}=await codec.open(files);
  if(cmd==='inspect'||cmd==='draft'){
   const request={referenceBindingId:a,candidateBindingId:b};
   console.log(JSON.stringify(cmd==='inspect'?inspectReviewTarget(corpus,request):deriveTableReviewDraft(corpus,request)));return;
  }
  const openReader=()=>openAssetReader(files,{trustedPublicKey:PUBLIC_KEY,signingKeyId:'seed-01',
   minimumSequence:manifest.sequence,resolveKey:async id=>{if(id!==idKey)throw Error('unknown_key');return content;}});
  if(cmd==='dossier'||cmd==='dossier-advice'){
   const advisor=cmd==='dossier-advice'?createLocalDocumentaryAdvisor({
    model:process.env.CAMARODIAG_LOCAL_MODEL,localOnlyAcknowledged:process.env.CAMARODIAG_LOCAL_ONLY_ACK==='1'
   }):null;
   const signal=AbortSignal.timeout(240000),reader=await openReader();
   let dossier=await prepareReviewDossier({corpus,sequence:manifest.sequence,request:{referenceBindingId:a,candidateBindingId:b},reader,signal});
   if(advisor)dossier=await annotateDossier(corpus,dossier,advisor,{signal});
   console.log(JSON.stringify(dossier));return;
  }
  if(cmd==='verify-signed'||cmd==='enqueue-signed'){
   const bundle=await readReview(a),request={referenceBindingId:bundle?.change?.input?.referenceBindingId,candidateBindingId:bundle?.change?.input?.candidateBindingId};
   const reviewers=parseTrustedReviewers(process.env.KNOWLEDGE_DOCUMENTARY_REVIEWERS,{releasePublicKey:PUBLIC_KEY});
   const reviewed=verifyAttestation({corpus,sequence:manifest.sequence,request,bundle,trustedReviewers:reviewers});
   const signal=AbortSignal.timeout(240000);
   const checkDocuments=process.env.KNOWLEDGE_DOCUMENTARY_DIRECTORY?await createDocumentEvidenceVerifier(process.env.KNOWLEDGE_DOCUMENTARY_DIRECTORY):null;
   const documentCheck=checkDocuments?await checkDocuments(bundle.statement.evidence,{signal}):null;
   if(documentCheck&&!documentCheck.allMatched){console.log(JSON.stringify({status:'review_required',signatureVerified:true,documentCheck}));process.exitCode=2;return;}
   const preflight=await preflightTableReview({corpus,request,change:reviewed.change,reader:await openReader(),signal});
   if(cmd==='verify-signed'||preflight.status!=='numeric_preflight_passed'){
    console.log(JSON.stringify({signatureVerified:true,documentCheck,...preflight}));if(preflight.status==='review_required')process.exitCode=2;return;
   }
   const queue=createGitHubPublicationQueue({repository,envelopes:envelopeCodec(queueKey),trustedReviewers:reviewers,documentaryAdmissionCodec:codec});
   const result=await queue.enqueueAttestedTableReview(reviewJobId(reviewed.changeDigest),bundle);
   console.log(JSON.stringify(result));if(!['pending','published'].includes(result.status))process.exitCode=2;return;
  }
  const change=await readReview(cmd==='preflight'?a:b);
  const request={referenceBindingId:change?.input?.referenceBindingId,candidateBindingId:change?.input?.candidateBindingId};
  const reader=await openReader();
  const preflight=await preflightTableReview({corpus,request,change,reader,signal:AbortSignal.timeout(240000)});
  if(cmd==='preflight'){console.log(JSON.stringify(preflight));if(preflight.status==='review_required')process.exitCode=2;return;}
  if(preflight.status!=='numeric_preflight_passed'){console.log(preflight.status);if(preflight.status==='review_required')process.exitCode=2;return;}
  const queue=createGitHubPublicationQueue({repository,envelopes:envelopeCodec(queueKey)});
  const result=await enqueueTableReview({corpus,request,change,queue,jobId:a});
  console.log(result.status);
  if(result.status==='review_required')process.exitCode=2;
 }finally{content?.fill(0);queueKey?.fill(0);}
}
if(require.main===module)main().catch(()=>{console.error('Reviewed table change not queued. Check protected configuration, signed catalogue and review; retry with the same UUID.');process.exitCode=1;});
module.exports={readReview,main};
