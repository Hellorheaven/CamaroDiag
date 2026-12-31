"use strict";
// Trusted host only. No model-selected URLs, arbitrary files, uploads or ECU I/O.
const crypto=require('node:crypto');
const {createReader}=require('./encrypted-codec.cjs');
const {MAX,createObjectCodec}=require('./ecu-asset-library.cjs');
const {compareLocal}=require('./knowledge-orchestrator.cjs');
const {inspectTableShapes}=require('./binary-table-shapes.cjs');
const {reviewedShapeOverlap}=require('./table-shape-review.cjs');
const {createAssetIdentifier}=require('./asset-identification.cjs');
const {listTableReviewTargets,listFlexFuelReviewScopes,selectFlexFuelReviewTargets}=require('./table-review-targets.cjs');
const {validateLayouts,compareReferenceRegions}=require('./ecu-comparison-layout.cjs');
const {validateTablePairs,compareTablePairs,findTableIdentityHints}=require('./ecu-table-comparison.cjs');
const {summarizeCorroboration,MAX_REFERENCES}=require('./table-corroboration.cjs');
const ROOT='https://api.github.com/repos/Hellorheaven/CamaroDiag-Knowledge';
const SHA=/^[a-f0-9]{64}$/;
const fail=code=>{throw Object.assign(Error(code),{code});};
const hash=b=>crypto.createHash('sha256').update(b).digest('hex');
function publicAssetTransport(fetchImpl=fetch){
  async function get(url,signal){try{return await fetchImpl(url,{method:'GET',headers:{Accept:'application/octet-stream','X-GitHub-Api-Version':'2022-11-28'},redirect:'manual',signal});}catch{fail('asset_download_failure');}}
  return async (s,outerSignal)=>{
    if(!Number.isSafeInteger(s.assetId)||s.assetId<1||!Number.isSafeInteger(s.encryptedSize)||s.encryptedSize<30||s.encryptedSize>MAX+29||!SHA.test(s.encryptedSha256))fail('invalid_asset_storage');
    const timeout=AbortSignal.timeout(120000);
    const signal=outerSignal?AbortSignal.any([outerSignal,timeout]):timeout;
    signal.throwIfAborted();
    let r=await get(ROOT+'/releases/assets/'+s.assetId,signal);
    if([301,302,303,307,308].includes(r.status)){
      let u;try{u=new URL(r.headers.get('location'));}catch{fail('invalid_asset_redirect');}
      if(u.protocol!=='https:'||u.username||u.password||u.port||!['release-assets.githubusercontent.com','objects.githubusercontent.com'].includes(u.hostname))fail('invalid_asset_redirect');
      await r.body?.cancel();r=await get(u.href,signal);
    }
    if(!r.ok||!r.body)fail('asset_download_failure');
    const length=r.headers.get('content-length');if(length!==null&&Number(length)!==s.encryptedSize){await r.body.cancel();fail('asset_size_mismatch');}
    const out=Buffer.alloc(s.encryptedSize),reader=r.body.getReader();let offset=0;
    try{while(true){const {done,value}=await reader.read();if(done)break;if(offset+value.length>out.length){await reader.cancel();fail('asset_size_mismatch');}out.set(value,offset);offset+=value.length;}if(offset!==out.length)fail('asset_size_mismatch');if(hash(out)!==s.encryptedSha256)fail('asset_hash_mismatch');return out;}
    catch(e){out.fill(0);throw e;}finally{reader.releaseLock();}
  };
}
// Signed package is the allowlist. Resolve a binding, not a bare URL or an
// opaque physical object ID. Offline ciphertext must pass identical checks.
async function openAssetReader(files,{trustedPublicKey,signingKeyId,resolveKey,minimumSequence,expectedManifestHash,fetchImpl=fetch}){
  if(!Number.isSafeInteger(minimumSequence)||minimumSequence<1||expectedManifestHash!==undefined&&!SHA.test(expectedManifestHash))fail('invalid_release_floor');
  const {manifest,corpus}=await createReader({trustedPublicKey,signingKeyId,resolveKey}).open(files);
  if(manifest.sequence<minimumSequence||manifest.sequence===minimumSequence&&expectedManifestHash!==undefined&&hash(files['manifest.json'])!==expectedManifestHash)fail('rollback_detected');
  const bindings=new Map((corpus.ecu_asset_bindings??[]).map(b=>[b.id,b])),objects=new Map((corpus.ecu_binary_objects??[]).map(o=>[o.id,o]));
  const download=publicAssetTransport(fetchImpl),identify=createAssetIdentifier(corpus),layouts=validateLayouts(corpus),tablePairs=validateTablePairs(corpus);
  const refs=new Map((corpus.ecu_references??[]).map(r=>[r.id,r])),sources=new Map(corpus.sources.map(s=>[s.id,s]));
  function select(bindingId){if(typeof bindingId!=='string'||!/^asset-ref\.[a-f0-9]{64}$/.test(bindingId))fail('invalid_asset_reference');const b=bindings.get(bindingId),o=b&&objects.get(b.objectId);if(!b||!o)fail('unknown_asset_reference');return {b,o,descriptor:{kind:b.kind,format:b.format,origin:b.origin,regionClass:b.regionClass,sha256:o.sha256,sizeBytes:o.sizeBytes}};}
  async function withAsset(bindingId,cachedCipher,consume,signal){const {b,o,descriptor}=select(bindingId);if(typeof consume!=='function')fail('invalid_consumer');if(o.storage.keyId!==manifest.content_key_id)fail('asset_key_unavailable');
    let key,cipher,plain;try{signal?.throwIfAborted();key=Buffer.from(await resolveKey(o.storage.keyId,manifest.sequence));if(key.length!==32)fail('asset_key_unavailable');const codec=createObjectCodec(key,o.storage.keyId);if(codec.nameFor(descriptor)!==o.storage.name)fail('asset_hash_mismatch');
      if(cachedCipher!==undefined){if(!Buffer.isBuffer(cachedCipher)||cachedCipher.length!==o.storage.encryptedSize)fail('asset_size_mismatch');cipher=Buffer.from(cachedCipher);}else cipher=await download(o.storage,signal);
      signal?.throwIfAborted();
      if(cipher.length!==o.storage.encryptedSize||hash(cipher)!==o.storage.encryptedSha256)fail('asset_hash_mismatch');plain=codec.open(cipher,descriptor);
      const metadata=Object.freeze({schema:'camarodiag-verified-asset-v1',sequence:manifest.sequence,bindingId:b.id,kind:b.kind,format:b.format,sizeBytes:o.sizeBytes,referenceIds:b.referenceIds.slice(),sourceReferences:[...new Set(b.referenceIds.flatMap(id=>refs.get(id).sourceIds))].map(id=>{const s=sources.get(id);return {id,url:s.url??null,locator:s.locator??null};}),compatibilityConfirmed:false,executionAuthorized:false});
      return await consume({metadata,plain,cipher});
    }finally{key?.fill(0);plain?.fill(0);cipher?.fill(0);}}
  async function compare(bindingId,local,cachedCipher){
    if(!Buffer.isBuffer(local)||!local.length||local.length>MAX)fail('invalid_local_buffers');
    return withAsset(bindingId,cachedCipher,({metadata,plain})=>{
      const tableComparison=compareTablePairs(corpus,tablePairs,bindingId,plain,local);
      const tableIdentity=tableComparison.status==='unknown_candidate'?findTableIdentityHints(corpus,tablePairs,bindingId,plain,local):undefined;
      return {metadata,data:compareLocal(plain,local),referenceRegions:compareReferenceRegions(plain,local,layouts.get(bindingId)),tableComparison,...(tableIdentity?{tableIdentity}:{})};
    });
  }
  // Trusted host invocation only. Recompute candidates from the same local
  // snapshot; never accept model-supplied identifiers or upload local bytes.
  async function compareCandidates(local,vehicle,{limit=12,signal}={}){
    if(!Buffer.isBuffer(local)||!local.length||local.length>MAX||!Number.isInteger(limit)||limit<1||limit>12)fail('invalid_candidate_request');
    const snapshot=Buffer.from(local);
    try{
      signal?.throwIfAborted();
      const identification=identify(snapshot,vehicle);
      const candidates=identification.comparisonCandidates.slice(0,limit);
      const rows=[],verifiedSources=new Map();
      for(const lead of candidates){
        signal?.throwIfAborted();
        try{
          // Only positional distance is needed for ranking. Detailed region
          // and table interpretation remains a separate explicit operation.
          const {data:d,sourceReferences}=await withAsset(lead.bindingId,undefined,({metadata,plain})=>({data:compareLocal(plain,snapshot),sourceReferences:metadata.sourceReferences}),signal);
          signal?.throwIfAborted();
          for(const s of sourceReferences)if(verifiedSources.size<64)verifiedSources.set(s.id,s);
          rows.push({bindingId:lead.bindingId,kind:lead.kind,status:'compared',referenceSize:d.referenceSize,
            commonBytes:d.comparedBytes,changedBytes:d.changedBytes,changedRanges:d.changedRanges,
            sameSize:d.referenceSize===snapshot.length,identical:d.identical});
        }catch(e){
          signal?.throwIfAborted();
          rows.push({bindingId:lead.bindingId,kind:lead.kind,status:'unavailable',referenceSize:lead.referenceSizeBytes,sameSize:lead.sameSize});
        }
      }
      // Only equal-length comparisons within the same kind are ranked by
      // positional byte distance. Different sizes and failures remain unranked.
      const groups=['firmware','calibration'].map(kind=>{
        const comparable=rows.filter(x=>x.kind===kind&&x.status==='compared'&&x.sameSize);
        comparable.sort((a,b)=>a.changedBytes-b.changedBytes||a.bindingId.localeCompare(b.bindingId));
        const minimum=comparable[0]?.changedBytes;
        return {kind,ranked:comparable,closestCount:minimum===undefined?0:comparable.filter(x=>x.changedBytes===minimum).length,
          unranked:rows.filter(x=>x.kind===kind&&!(x.status==='compared'&&x.sameSize))};
      });
      return {schema:'camarodiag-local-candidate-comparison-v1',localSizeBytes:snapshot.length,
        candidateCount:identification.comparisonCandidateCount,attemptedCount:rows.length,
        comparedCount:rows.filter(x=>x.status==='compared').length,groups,sources:[...verifiedSources.values()],
        compatibilityConfirmed:false,executionAuthorized:false,publicationAuthorized:false};
    }finally{snapshot.fill(0);}
  }
  // Explicit local operation. Only the signed catalogue's exact-scope
  // shortlist is considered. No caller-supplied reference IDs or local hash
  // are sent to the transport. Coordinates never leave the local aggregation.
  async function corroborateTables(local,vehicle,{signal}={}){
    if(!Buffer.isBuffer(local)||!local.length||local.length>MAX)fail('invalid_local_buffers');
    const snapshot=Buffer.from(local),results=[];
    const guard=()=>signal?.throwIfAborted();
    try{
      guard();
      const reviewed=new Set([...tablePairs.values()].flatMap(p=>[p.referenceBindingId,p.candidateBindingId]));
      const scopeFor=ref=>{
        const controller=ref?.controller;
        if(!controller?.hardwarePartNumber||!ref.software.osId||!ref.variantIds.length)return null;
        return JSON.stringify([controller.manufacturer,controller.family,controller.module,controller.hardwarePartNumber,ref.software.osId,[...ref.variantIds].sort()]);
      };
      const identification=identify(snapshot,vehicle,{
        candidateFilter:(lead,binding,ref)=>{
          if(lead.kind!=='calibration'||!reviewed.has(lead.bindingId))return false;
          const scope=scopeFor(ref);
          // Apply eligibility before object deduplication and the 12-item cap.
          return scope!==null&&binding.referenceIds.every(id=>scopeFor(refs.get(id))===scope);
        },
        candidateGroup:lead=>scopeFor(refs.get(lead.referenceId))
      });
      const eligible=identification.comparisonCandidates;
      const seen=new Set();
      for(const lead of eligible.slice(0,MAX_REFERENCES)){
        guard();
        const {b}=select(lead.bindingId);
        if(seen.has(b.objectId))continue;
        seen.add(b.objectId);
        const scope=scopeFor(refs.get(lead.referenceId));
        const observations=[];
        try{
          const report=await withAsset(lead.bindingId,undefined,({plain})=>findTableIdentityHints(corpus,tablePairs,lead.bindingId,plain,snapshot,guard,
            (d,kind,fields)=>observations.push({tableId:d.tableId,name:d.name,rows:d.rows,columns:d.columns,kind,fields})),signal);
          guard();
          results.push({objectId:b.objectId,scope,status:'analyzed',truncated:report.truncated,observations});
        }catch(e){guard();observations.length=0;results.push({objectId:b.objectId,status:'unavailable'});}
      }
      return {schema:'camarodiag-local-table-corroboration-v1',localSizeBytes:snapshot.length,
       shortlistCount:identification.comparisonCandidates.length,candidateCount:identification.comparisonCandidateCount,
       eligibleShortlistCount:eligible.length,attemptedCount:results.length,
       ...summarizeCorroboration(results)};
    }finally{snapshot.fill(0);results.length=0;}
  }
  return Object.freeze({sequence:manifest.sequence,manifestHash:hash(files['manifest.json']),
    // Callback belongs to the trusted native host. Neither buffer is a model tool.
    withAsset,
    identifyLocal:(local,vehicle)=>identify(local,vehicle),
    listTableReviewTargets:(vehicle,options)=>listTableReviewTargets(corpus,vehicle,options),
    listFlexFuelReviewScopes:vehicle=>listFlexFuelReviewScopes(corpus,vehicle),
    selectFlexFuelReviewTargets:request=>selectFlexFuelReviewTargets(corpus,request),
    reviewShapeHints:(bindingId,local)=>{
      const {b}=select(bindingId);
      if(b.kind!=='calibration'||b.format!=='bin')fail('invalid_asset_reference');
      return reviewedShapeOverlap(inspectTableShapes(local),tablePairs,bindingId);
    },
    compare,compareCandidates,corroborateTables
  });
}
module.exports={openAssetReader,publicAssetTransport};
