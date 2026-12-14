"use strict";
// A local desktop adapter for a verified package obtained separately. This
// does not implement Firebase desktop login or autonomous model execution.
const fs=require('node:fs/promises'),path=require('node:path');
const {openOrchestrator,compareLocal}=require('./knowledge-orchestrator.cjs');
const {advise}=require('./knowledge-advice.cjs');
const {createDiagnosticDialogue,MAX_TURNS}=require('./knowledge-dialogue.cjs');
const {createKnowledgeChat}=require('./knowledge-chat.cjs');
const {createLocalModel}=require('./knowledge-local-model.cjs');
const {runChatConsole}=require('./knowledge-chat-console.cjs');
const {startChatGui}=require('./desktop-chat-gui.cjs');
const {identificationEvidence,comparisonEvidence,candidateEvidence,structureEvidence,corroborationEvidence,cohortEvidence}=require('./asset-chat-evidence.cjs');
const {analyzeComparison}=require('./asset-comparison-insights.cjs');
const {openAssetReader}=require('./knowledge-asset-reader.cjs');
const {inspectBinary}=require('./binary-structure.cjs');
const {compareCohort,MAX_FILE_BYTES:COHORT_MAX}=require('./calibration-cohort.cjs');
const {configuredProvider}=require('./knowledge-model-provider.cjs');
const {createDesktopCache}=require('./desktop-package-cache.cjs');
const {createDesktopSync,readPublicHead}=require('./desktop-sync.cjs');
const {configured:configuredKey}=require('./build-content-key.cjs');
const embeddedKey=(()=>{try{return require('./generated-content-key.cjs');}catch(e){if(e.code!=='MODULE_NOT_FOUND')throw e;return null;}})();
const {HELP:communityHelp,COMMANDS:communityCommands,runCommunityCommand,openDesktopCommunityClient}=require('./desktop-community-cli.cjs');
const {startCommunityGui}=require('./desktop-community-gui.cjs');
const PUBLIC_KEY='-----BEGIN PUBLIC KEY-----\nMCowBQYDK2VwAyEA0aSwn2Hi2ukB2kWvivAzP/aBSLsROzbcwtYZEzuTOwY=\n-----END PUBLIC KEY-----\n';
const LIMIT=64*1024*1024;
async function readFile(file,max){const handle=await fs.open(file,'r');try{const st=await handle.stat();if(!st.isFile()||st.size<1||st.size>max)throw Error('invalid_file');const bytes=Buffer.alloc(st.size);let n=0;try{while(n<bytes.length){const r=await handle.read(bytes,n,bytes.length-n,n);if(!r.bytesRead)throw Error('changed_file');n+=r.bytesRead;}const tail=Buffer.alloc(1);if((await handle.read(tail,0,1,n)).bytesRead)throw Error('changed_file');return bytes;}catch(e){bytes.fill(0);throw e;}}finally{await handle.close();}}
const usage=`CamaroDiag local knowledge tools (Node.js 22.16+)
  node knowledge-cli.cjs query <package-directory> <request.json> [minimum-sequence]
  node knowledge-cli.cjs cache-sync <cache-directory> [minimum-sequence]
  node knowledge-cli.cjs cache-install <cache-directory> <package-directory> [minimum-sequence]
  node knowledge-cli.cjs cache-query <cache-directory> <request.json> [minimum-sequence]
  node knowledge-cli.cjs cache-advise <cache-directory> <request.json> [minimum-sequence]
  node knowledge-cli.cjs dialogue <package-directory> <turns.json> [minimum-sequence]
  node knowledge-cli.cjs cache-dialogue <cache-directory> <turns.json> [minimum-sequence]
  node knowledge-cli.cjs chat <package-directory> <questions.json> [minimum-sequence]
  node knowledge-cli.cjs cache-chat <cache-directory> <questions.json> [minimum-sequence]
  node knowledge-cli.cjs chat-live <package-directory> <vehicle.json> [minimum-sequence]
  node knowledge-cli.cjs cache-chat-live <cache-directory> <vehicle.json> [minimum-sequence]
  node knowledge-cli.cjs chat-gui <package-directory> <vehicle.json> [minimum-sequence]
  node knowledge-cli.cjs cache-chat-gui <cache-directory> <vehicle.json> [minimum-sequence]
  node knowledge-cli.cjs cache-status <cache-directory> [minimum-sequence]
  node knowledge-cli.cjs cache-evict <cache-directory> [minimum-sequence]
  node knowledge-cli.cjs compare <reference-file> <observed-file>
  node knowledge-cli.cjs compare-cohort <reference-file> <alternative-1> <alternative-2> [alternative-3]
  node knowledge-cli.cjs cohort-chat-live <package-directory> <chat-scope.json> <minimum-sequence> <reference-file> <alternative-1> <alternative-2> [alternative-3]
  node knowledge-cli.cjs cohort-chat-gui <package-directory> <chat-scope.json> <minimum-sequence> <reference-file> <alternative-1> <alternative-2> [alternative-3]
  node knowledge-cli.cjs asset-inspect-local <local-file>
  node knowledge-cli.cjs asset-review-shapes <package-directory> <binding-id> <local-file> <minimum-sequence>
  node knowledge-cli.cjs asset-inspect-chat-live <package-directory> <local-file> <chat-scope.json> <minimum-sequence>
  node knowledge-cli.cjs asset-inspect-chat-gui <package-directory> <local-file> <chat-scope.json> <minimum-sequence>
  node knowledge-cli.cjs advise <package-directory> <request.json> [minimum-sequence]
  node knowledge-cli.cjs asset-identify <package-directory> <local-file> <vehicle.json> <minimum-sequence>
  node knowledge-cli.cjs asset-review-targets <package-directory> <vehicle.json> <minimum-sequence>
  node knowledge-cli.cjs flexfuel-review-scopes <package-directory> <vehicle.json> <minimum-sequence>
  node knowledge-cli.cjs flexfuel-review-targets <package-directory> <scope.json> <minimum-sequence>
  node knowledge-cli.cjs community-gui <package-directory> <chat-scope.json> <minimum-sequence>
  node knowledge-cli.cjs flexfuel-community-gui <package-directory> <flexfuel-scope.json> <minimum-sequence>
  node knowledge-cli.cjs asset-compare-candidates <package-directory> <local-file> <vehicle.json> <minimum-sequence>
  node knowledge-cli.cjs asset-corroborate-tables <package-directory> <local-file> <vehicle.json> <minimum-sequence>
  node knowledge-cli.cjs asset-corroboration-chat-live <package-directory> <local-file> <chat-scope.json> <minimum-sequence>
  node knowledge-cli.cjs asset-corroboration-chat-gui <package-directory> <local-file> <chat-scope.json> <minimum-sequence>
  node knowledge-cli.cjs asset-candidates-chat-live <package-directory> <local-file> <chat-scope.json> <minimum-sequence>
  node knowledge-cli.cjs asset-candidates-chat-gui <package-directory> <local-file> <chat-scope.json> <minimum-sequence>
  node knowledge-cli.cjs asset-chat-live <package-directory> <local-file> <chat-scope.json> <minimum-sequence> [binding-id] [cached-encrypted-file]
  node knowledge-cli.cjs asset-chat-gui <package-directory> <local-file> <chat-scope.json> <minimum-sequence> [binding-id] [cached-encrypted-file]
  node knowledge-cli.cjs asset-download <package-directory> <binding-id> <new-encrypted-file> <minimum-sequence>
  node knowledge-cli.cjs asset-compare <package-directory> <binding-id> <local-file> <minimum-sequence> [cached-encrypted-file]

query accepts JSON {"tool":"diagnose"|"identify_ecu"|"list_assets"|"flexfuel_coverage","args":{...}}.
For read-only FlexFuel coverage use {"tool":"flexfuel_coverage","args":{"vehicle":{"make":"Chevrolet","model":"Camaro","year":2012,"engine":"LFX"}}}. No model or cloud call is used.
dialogue accepts {"turns":[{"action":"start","vehicle":{},"dtcs":["P0300"],"symptoms":""},
{"action":"refine","dtcs":["P0301"]}]}; up to 16 turns, local memory only.
chat accepts {"vehicle":{"make":"Chevrolet","model":"Camaro","year":2012,"engine":"LFX"},"language":"fr","questions":["Que signifie P0300 ?","Sources","Quels contrôles"]}.
chat-live accepts the same vehicle and language fields without questions, then reads
one question per line on stdin. /reset clears the session, /quit exits.
chat-gui and cache-chat-gui open a temporary local graphical session on 127.0.0.1.
Open the printed session URL in a trusted local browser; close the session from
its interface or Ctrl+C. Do not share the URL. No browser storage or remote server.
Chat is local by default; question codes are not physical observations.
Optional chat ranking: CAMARODIAG_CHAT_RANKING=1 with auto or crosscheck mode.
Only minimized documentary ranking data is sent, never raw questions or files.
Cloud requires separate explicit permission and a routed call limit.
Ranking replaces the local prose draft for that session; asset chat stays local.
Optional Ollama: configure a separately installed local-only service (cloud disabled),
CAMARODIAG_LOCAL_MODEL=<installed-model> and CAMARODIAG_LOCAL_ONLY_ACK=1.
Only bounded documentary excerpts and code tokens go to the local service, not the question.
Generated drafts are unverified and never used for publication or vehicle operations.
cache-sync downloads the signed encrypted package directly from GitHub.
Packaged builds use their build-time content envelope; developers may supply
KNOWLEDGE_ENCRYPTION_KEY and KNOWLEDGE_CONTENT_KEY_ID via environment instead.
Never pass secrets on the command line. No GitHub token or signing key needed.
Cache commands retain only the signed manifest and encrypted package, with
atomic replacement and rollback checks; eviction keeps the signed watermark.
Use a separate private host directory per account. No automatic network sync.
cache-status and cache-evict inspect signed metadata only and need no content key.
compare is local-only, bounded to 64 MiB per file, and prints aggregate differences.
asset-inspect-local requires no catalogue or credentials; it reports block entropy bands
and uniform-byte counts without inferring ECU layouts or calibration tables.
asset-review-shapes intersects local grid hypotheses with the selected signed
calibration binding's reviewed contiguous 16-bit geometry. It never downloads
reference binaries or establishes table identity or compatibility.
asset-inspect-chat-live and asset-inspect-chat-gui attach these statistics to the
local chat using the signed package; no file content or digest is passed to chat.
query and compare never send data over the network. advise is local by default.
query and advise return the verified manifest hash and honor the host's optional
KNOWLEDGE_MINIMUM_MANIFEST_SHA256 pin at the supplied release floor.
asset-download verifies a signed library binding and stores ciphertext only,
without overwriting an existing file. asset-compare downloads a verified
reference (or reads a verified encrypted cache) and compares in memory.
asset-identify performs local catalogue digest matching; no local digest, filename or bytes in output.
asset-review-targets lists bounded signed generic documentary pairs for the selected vehicle scope.
flexfuel-review-scopes lists documented E39/E39A and fuel choices. flexfuel-review-targets accepts {"family":"E39","vehicle":{"make":"Chevrolet","model":"Camaro","year":2012,"engine":"LFX","fuel":"gasoline"}}. Choices depend on signed catalogue coverage.
flexfuel-community-gui accepts {"family":"E39","language":"fr","vehicle":{"make":"Chevrolet","model":"Camaro","year":2012,"engine":"LFX","fuel":"gasoline"}}. It opens the existing private community review interface scoped to the selected family; no local file is submitted.
It requires no vehicle capture and does not download binaries or submit a community request.
asset-compare-candidates downloads up to 12 signed candidate references sequentially,
compares a single local snapshot, ranks equal-size results by kind and byte distance,
and reports failures and ties without inferring ECU compatibility.
asset-corroborate-tables explicitly analyzes up to four reviewed calibration binaries
from the exact-scope shortlist. Reports agreement on local field geometry, competing
locations and coverage, not independent source verification or validated definitions.
asset-candidates-chat-live and asset-candidates-chat-gui open local chat with only
aggregate comparison counts, minimum distances, ties and verified source links.
asset-corroboration-chat-live and asset-corroboration-chat-gui attach only detached
cross-reference counts, documentary labels and limitations to local chat.
asset-chat-live and asset-chat-gui accept {vehicle,language}, opens an explicit local file and optionally
compares a selected signed binding. The file is released before chat starts; only a
bounded aggregate report is attached. Ask 'Explain file analysis'; /reset clears it.
A match is a catalogue lead, not physical identity or compatibility. No local capture or key is sent to GitHub. Asset commands require a release floor
from the trusted host; optional KNOWLEDGE_MINIMUM_MANIFEST_SHA256 binds that floor.
Optional ranking for advise/cache-advise/dialogue/cache-dialogue:
CAMARODIAG_AI_PROVIDER=local (default), ollama, openai, gemini, auto or crosscheck.
Ollama requires CAMARODIAG_LOCAL_MODEL and CAMARODIAG_LOCAL_ONLY_ACK=1.
Direct OpenAI/Gemini require CAMARODIAG_AI_MODEL and OPENAI_API_KEY/GEMINI_API_KEY.
Auto tries the configured local model first; crosscheck requires local and cloud.
Both routed modes allow a single explicitly configured cloud:
CAMARODIAG_AI_CLOUD_PROVIDER=openai or gemini, CAMARODIAG_AI_ALLOW_CLOUD=1,
CAMARODIAG_AI_MODEL, corresponding API key and CAMARODIAG_AI_MAX_CLOUD_CALLS
(0-16 per CLI process, default 3). Without consent or quota, no routed cloud call.
Crosscheck disagreement returns documentary advice, not a model verdict.
No automatic fallback to a second paid provider. Models receive only minimized
candidate status/code/count data, not source text or vehicle IDs. External API
usage may be billed and subject to provider data handling terms. No command authorizes ECU writes.\n\n${communityHelp}`;
async function graphicalChat({chat,request,sequence,modelConfigured=false,rankingMode='local',rankingCloud=false,assertCurrent=async()=>{}}){
 const scopeLabel=[request.vehicle.make,request.vehicle.model,request.vehicle.year,request.vehicle.engine].filter(x=>x!==undefined&&x!=='').join(' · ');
 const session=await startChatGui({chat,language:request.language,sequence,scopeLabel,modelConfigured,rankingMode,rankingCloud,assertCurrent});
 const stop=()=>session.close();
 process.once('SIGINT',stop);process.once('SIGTERM',stop);
 try{
  process.stderr.write((request.language==='fr'?'Ouvrez cette adresse locale privée (ne la partagez pas) : ':'Open this private local address (do not share it): ')+session.url+'\n');
  await session.done;
 }finally{process.removeListener('SIGINT',stop);process.removeListener('SIGTERM',stop);session.close();}
}
async function main(){const [cmd,...args]=process.argv.slice(2);if(!cmd||['-h','--help','help'].includes(cmd)){console.log(usage);return;}
 if(communityCommands.has(cmd)){console.log(JSON.stringify(await runCommunityCommand(cmd,args)));return;}
 if(cmd==='asset-inspect-local'&&args.length===1){let local;try{local=await readFile(args[0],LIMIT);console.log(JSON.stringify(inspectBinary(local)));}finally{local?.fill(0);}return;}
 if(cmd==='compare-cohort'&&[3,4].includes(args.length)){
  const buffers=[];
  try{for(const file of args)buffers.push(await readFile(file,COHORT_MAX));
   console.log(JSON.stringify(compareCohort(buffers[0],buffers.slice(1))));
  }finally{buffers.forEach(b=>b.fill(0));}
  return;
 }
 if(cmd==='compare'&&args.length===2){let a,b;try{a=await readFile(args[0],LIMIT);b=await readFile(args[1],LIMIT);console.log(JSON.stringify({schema:'camarodiag-local-comparison-v1',data:compareLocal(a,b)}));}finally{a?.fill(0);b?.fill(0);}return;}
 if(cmd==='cache-sync'){
  if(![1,2].includes(args.length))throw Error('invalid_request');
  const minimumSequence=args[1]===undefined?1:Number(args[1]);
  const material=configuredKey(process.env,embeddedKey);if(!material)throw Error('missing_key');
  const {id,key}=material;
  try{
   const options={trustedPublicKey:PUBLIC_KEY,signingKeyId:'seed-01',minimumSequence,
    resolveKey:async expected=>{if(expected!==id)throw Error('wrong_key');return key;},
    expectedManifestHash:process.env.KNOWLEDGE_MINIMUM_MANIFEST_SHA256};
   const cache=createDesktopCache(args[0],options),controller=new AbortController();
   const stop=()=>controller.abort();process.once('SIGINT',stop);process.once('SIGTERM',stop);
   try{
    const sync=createDesktopSync({cache,readHead:()=>readPublicHead({...options,signal:controller.signal}),
     assertAuthorized:()=>controller.signal.throwIfAborted(),...options});
    console.log(JSON.stringify({schema:'camarodiag-desktop-cache-status-v1',...(await sync.sync({signal:controller.signal,restoreEvicted:true}))}));
   }finally{process.removeListener('SIGINT',stop);process.removeListener('SIGTERM',stop);}
  }finally{key.fill(0);}return;
 }
 const cohortChat=['cohort-chat-live','cohort-chat-gui'].includes(cmd);
 const assetCommand=['community-gui','flexfuel-community-gui','asset-review-targets','flexfuel-review-scopes','flexfuel-review-targets','asset-download','asset-review-shapes','asset-compare','asset-identify','asset-compare-candidates','asset-corroborate-tables','asset-chat-live','asset-chat-gui','asset-candidates-chat-live','asset-candidates-chat-gui','asset-corroboration-chat-live','asset-corroboration-chat-gui','asset-inspect-chat-live','asset-inspect-chat-gui'].includes(cmd);
 const cacheCommand=['cache-install','cache-query','cache-advise','cache-dialogue','cache-chat','cache-chat-live','cache-chat-gui','cache-status','cache-evict'].includes(cmd);
 const cacheOnly=['cache-status','cache-evict'].includes(cmd);
 if(cohortChat?![6,7].includes(args.length):assetCommand?!(['asset-chat-live','asset-chat-gui'].includes(cmd)?[4,5,6]:cmd==='asset-compare'?[4,5]:['community-gui','flexfuel-community-gui','asset-review-targets','flexfuel-review-scopes','flexfuel-review-targets'].includes(cmd)?[3]:[4]).includes(args.length):cacheOnly?![1,2].includes(args.length):(!cacheCommand&&!['query','advise','dialogue','chat','chat-live','chat-gui'].includes(cmd))||![2,3].includes(args.length))throw Error('invalid_request');
 const [dir,requestFile]=args,min=cohortChat?args[2]:assetCommand?(['community-gui','flexfuel-community-gui','asset-review-targets','flexfuel-review-scopes','flexfuel-review-targets'].includes(cmd)?args[2]:args[3]):cacheOnly?args[1]:args[2],minimumSequence=min===undefined?1:Number(min);const material=cacheOnly?null:configuredKey(process.env,embeddedKey);
 if(!cacheOnly&&!material)throw Error('missing_key');
 const keyId=material?.id,key=material?.key??null;try{
  const opts={trustedPublicKey:PUBLIC_KEY,signingKeyId:'seed-01',resolveKey:async id=>{if(!key||id!==keyId)throw Error('wrong_key');return key;},minimumSequence,expectedManifestHash:process.env.KNOWLEDGE_MINIMUM_MANIFEST_SHA256};
  async function readPackage(directory){const files={};for(const [name,max] of [['knowledge.enc',16*1024*1024],['manifest.json',65536],['manifest.sig',256]])files[name]=await readFile(path.join(directory,name),max);return files;}
  const cache=cacheCommand?createDesktopCache(dir,opts):null;
  if(cmd==='cache-status'||cmd==='cache-evict'||cmd==='cache-install'){
   const state=cmd==='cache-status'?await cache.status():cmd==='cache-evict'?await cache.evict():await cache.install(await readPackage(requestFile));
   console.log(JSON.stringify({schema:'camarodiag-desktop-cache-status-v1',state}));return;
  }
  const files=cacheCommand?null:await readPackage(dir);
  if(cohortChat){
   let scopeBytes,request,fileEvidence;
   const buffers=[];
   try{
    scopeBytes=await readFile(requestFile,8192);
    request=JSON.parse(new TextDecoder('utf-8',{fatal:true}).decode(scopeBytes));
    if(!request||Object.keys(request).sort().join(',')!=='language,vehicle'||!['fr','en'].includes(request.language))throw Error('invalid_request');
    for(const file of args.slice(3))buffers.push(await readFile(file,COHORT_MAX));
    fileEvidence=cohortEvidence(compareCohort(buffers[0],buffers.slice(1)));
   }finally{scopeBytes?.fill(0);buffers.forEach(b=>b.fill(0));}
   const {orchestrator,sequence}=await openOrchestrator(files,opts);
   const chat=createKnowledgeChat({orchestrator,vehicle:request.vehicle,language:request.language,fileEvidence});
   process.stderr.write(request.language==='fr'?'Rapport collectif local joint. Demandez : Expliquer l’analyse du fichier.\n':'Local collective report attached. Ask: Explain file analysis.\n');
   try{if(cmd.endsWith('-gui'))await graphicalChat({chat,request,sequence});else await runChatConsole({chat,language:request.language});}
   finally{chat.close();}
   return;
  }
  if(assetCommand){
   const reader=await openAssetReader(files,opts);
   if(cmd==='community-gui'||cmd==='flexfuel-community-gui'){
    let scopeBytes,request;try{scopeBytes=await readFile(requestFile,8192);request=JSON.parse(new TextDecoder('utf-8',{fatal:true}).decode(scopeBytes));}finally{scopeBytes?.fill(0);}
    const flex=cmd==='flexfuel-community-gui';
    if(!request||Object.keys(request).sort().join(',')!==(flex?'family,language,vehicle':'language,vehicle')||!['fr','en'].includes(request.language))throw Error('invalid_request');
    const report=flex?reader.selectFlexFuelReviewTargets({family:request.family,vehicle:request.vehicle}):reader.listTableReviewTargets(request.vehicle);
    const host=openDesktopCommunityClient(),session=await startCommunityGui({...host,report,language:request.language,sequence:reader.sequence});
    const stop=()=>session.close();process.once('SIGINT',stop);process.once('SIGTERM',stop);
    try{process.stderr.write((request.language==='fr'?'Ouvrez cette adresse locale privée (ne la partagez pas) : ':'Open this private local address (do not share it): ')+session.url+'\n');await session.done;}
    finally{process.removeListener('SIGINT',stop);process.removeListener('SIGTERM',stop);session.close();}
   }else if(cmd==='flexfuel-review-scopes'||cmd==='flexfuel-review-targets'){
    let scopeBytes;try{
     scopeBytes=await readFile(requestFile,8192);
     const request=JSON.parse(new TextDecoder('utf-8',{fatal:true}).decode(scopeBytes));
     const meta={sequence:reader.sequence,manifestHash:reader.manifestHash};
     if(cmd==='flexfuel-review-scopes'){
      console.log(JSON.stringify({...meta,scopes:reader.listFlexFuelReviewScopes(request)}));
     }else{
      console.log(JSON.stringify({...meta,...reader.selectFlexFuelReviewTargets(request)}));
     }
    }finally{scopeBytes?.fill(0);}
   }else if(cmd==='asset-review-targets'){
    let scopeBytes;try{scopeBytes=await readFile(requestFile,8192);const vehicle=JSON.parse(new TextDecoder('utf-8',{fatal:true}).decode(scopeBytes));
     console.log(JSON.stringify({sequence:reader.sequence,manifestHash:reader.manifestHash,...reader.listTableReviewTargets(vehicle)}));
    }finally{scopeBytes?.fill(0);}
   }else if(['asset-chat-live','asset-chat-gui','asset-candidates-chat-live','asset-candidates-chat-gui','asset-corroboration-chat-live','asset-corroboration-chat-gui','asset-inspect-chat-live','asset-inspect-chat-gui'].includes(cmd)){
    let local,scopeBytes,cached,request,fileEvidence;
    try{
     scopeBytes=await readFile(args[2],8192);request=JSON.parse(new TextDecoder('utf-8',{fatal:true}).decode(scopeBytes));
     if(!request||Object.keys(request).sort().join(',')!=='language,vehicle'||!['fr','en'].includes(request.language)||!request.vehicle||Object.getPrototypeOf(request.vehicle)!==Object.prototype)throw Error('invalid_request');
     const v=Object.fromEntries(Object.entries(request.vehicle).filter(([k])=>['make','model','year','engine','fuel'].includes(k)));
     local=await readFile(requestFile,LIMIT);
     // Always validate the file/scope locally first. No remote lookup uses its digest.
     if(cmd.startsWith('asset-inspect-'))fileEvidence=structureEvidence(inspectBinary(local));
     else{
      const identified=reader.identifyLocal(local,v);
      if(cmd.startsWith('asset-corroboration-'))fileEvidence=corroborationEvidence(await reader.corroborateTables(local,v));
      else if(cmd.startsWith('asset-candidates-'))fileEvidence=candidateEvidence(await reader.compareCandidates(local,v));
      else if(args[4]){if(args[5])cached=await readFile(args[5],LIMIT+29);fileEvidence=comparisonEvidence(await reader.compare(args[4],local,cached));}
      else fileEvidence=identificationEvidence(identified);
     }
    }finally{local?.fill(0);scopeBytes?.fill(0);cached?.fill(0);}
    const {orchestrator,sequence}=await openOrchestrator(files,opts);
    const chat=createKnowledgeChat({orchestrator,vehicle:request.vehicle,language:request.language,fileEvidence});
    process.stderr.write(request.language==='fr'?"Rapport local joint. Demandez : Expliquer l’analyse du fichier.\n":"Local report attached. Ask: Explain file analysis.\n");
    try{if(cmd.endsWith('-gui'))await graphicalChat({chat,request,sequence});else await runChatConsole({chat,language:request.language});}finally{chat.close();}
   }else if(cmd==='asset-identify'||cmd==='asset-compare-candidates'||cmd==='asset-corroborate-tables'){
    let local,scopeBytes;try{local=await readFile(requestFile,LIMIT);scopeBytes=await readFile(args[2],8192);const vehicle=JSON.parse(new TextDecoder('utf-8',{fatal:true}).decode(scopeBytes));console.log(JSON.stringify(cmd==='asset-identify'?reader.identifyLocal(local,vehicle):cmd==='asset-corroborate-tables'?await reader.corroborateTables(local,vehicle):await reader.compareCandidates(local,vehicle)));}finally{local?.fill(0);scopeBytes?.fill(0);}
   }else if(cmd==='asset-review-shapes'){
    let local;try{local=await readFile(args[2],LIMIT);console.log(JSON.stringify(reader.reviewShapeHints(requestFile,local)));}finally{local?.fill(0);}
   }else if(cmd==='asset-download'){
    const result=await reader.withAsset(requestFile,undefined,async({metadata,cipher})=>{const target=await fs.open(args[2],'wx',0o600);try{await target.writeFile(cipher);await target.sync();}finally{await target.close();}return metadata;});
    console.log(JSON.stringify({metadata:result,encryptedCache:true,manifestHash:reader.manifestHash}));
   }else{let local,cached;try{local=await readFile(args[2],LIMIT);if(args[4])cached=await readFile(args[4],LIMIT+29);const report=await reader.compare(requestFile,local,cached);console.log(JSON.stringify({...report,insights:analyzeComparison(comparisonEvidence(report)),manifestHash:reader.manifestHash}));}finally{local?.fill(0);cached?.fill(0);}}
   return;
  }
  const request=JSON.parse(new TextDecoder('utf-8',{fatal:true}).decode(await readFile(requestFile,65536)));
  const dialogueCommand=['dialogue','cache-dialogue'].includes(cmd);
  const guiChat=['chat-gui','cache-chat-gui'].includes(cmd);
  const liveChat=guiChat||['chat-live','cache-chat-live'].includes(cmd);
  const chatCommand=liveChat||['chat','cache-chat'].includes(cmd);
  if(liveChat){if(!request||Object.keys(request).sort().join(',')!=='language,vehicle')throw Error('invalid_request');}
  else if(chatCommand){if(!request||Object.keys(request).sort().join(',')!=='language,questions,vehicle'||!Array.isArray(request.questions)||!request.questions.length||request.questions.length>MAX_TURNS)throw Error('invalid_request');}
  else if(dialogueCommand){if(!request||Object.keys(request).join(',')!=='turns'||!Array.isArray(request.turns)||!request.turns.length||request.turns.length>MAX_TURNS)throw Error('invalid_request');}
  else if(!request||Object.keys(request).sort().join(',')!=='args,tool'||!(['query','cache-query'].includes(cmd)?['diagnose','identify_ecu','list_assets','flexfuel_coverage']:['diagnose','identify_ecu','list_assets']).includes(request.tool))throw Error('invalid_request');
  const {sequence,manifestHash,orchestrator}=cacheCommand?await cache.open():await openOrchestrator(files,opts);
  if(chatCommand){
   const configuredLocal=process.env.CAMARODIAG_LOCAL_MODEL;
   const rankingEnabled=process.env.CAMARODIAG_CHAT_RANKING==='1';
   const rankingMode=rankingEnabled?process.env.CAMARODIAG_AI_PROVIDER:'local';
   // Explicit chat opt-in is separate from the existing diagnostic CLI.
   // Always require a routed budget for cloud calls in an interactive chat.
   if(rankingEnabled&&!['auto','crosscheck'].includes(rankingMode))throw Error('invalid_chat_ranking');
   const rankingProvider=rankingEnabled?configuredProvider():null;
   const allowExternalRanking=rankingEnabled&&process.env.CAMARODIAG_AI_ALLOW_CLOUD==='1'&&rankingProvider?.external===true;
   // Avoid paying twice in local inference latency. The existing draft mode
   // remains available by default; ranking mode is a separate choice.
   const localModel=configuredLocal&&!rankingEnabled?createLocalModel({model:configuredLocal,localOnlyAcknowledged:process.env.CAMARODIAG_LOCAL_ONLY_ACK==='1'}):null;
   const assertCurrent=async()=>{
    if(!cacheCommand)return; // direct package mode is a fixed verified snapshot
    try{
     const state=await cache.status();
     if(!state?.hasArtifact||state.sequence!==sequence||state.manifestHash!==manifestHash)throw Error('changed');
    }catch{throw Object.assign(Error('context_changed'),{code:'context_changed'});}
   };
   const chat=createKnowledgeChat({orchestrator,vehicle:request.vehicle,language:request.language,localModel,rankingProvider,allowExternalRanking,assertActive:assertCurrent}),results=[];
   try{
    if(guiChat){
     await graphicalChat({chat,request,sequence,modelConfigured:!!localModel,rankingMode,rankingCloud:allowExternalRanking,assertCurrent});
    }else if(liveChat){process.stderr.write('Verified corpus sequence '+sequence+' — '+manifestHash+'\n');await runChatConsole({chat,language:request.language});}
    else{for(const question of request.questions)results.push(await chat.ask(question));console.log(JSON.stringify({sequence,manifestHash,results}));}
   }finally{chat.close();}
  }else if(cmd==='query'||cmd==='cache-query')console.log(JSON.stringify({sequence,manifestHash,...orchestrator.run(request.tool,request.args)}));
  else {
   const provider=configuredProvider();
   const allowExternal=provider?.external===true;
   if(dialogueCommand){
    const dialogue=createDiagnosticDialogue({orchestrator,provider,allowExternal}),results=[];
    try{for(const turn of request.turns)results.push(await dialogue.turn(turn));console.log(JSON.stringify({sequence,manifestHash,results}));}
    finally{dialogue.close();}
   }else console.log(JSON.stringify({sequence,manifestHash,...await advise({orchestrator,tool:request.tool,args:request.args,provider,allowExternal})}));
  }
 }finally{key?.fill(0);}
}
main().catch(()=>{console.error('Local knowledge operation failed. Check request, files, release sequence and authorized key. No payload or secret logged.');process.exitCode=1;});
