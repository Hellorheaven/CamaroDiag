"use strict";
// Trusted maintainer only. The input must be an independently reviewed patch,
// never a raw scan, client submission, or unreviewed output of a language model.
const fs=require('node:fs');
const {createGitHubPackageStore}=require('./github-package-store.cjs');
const {keyBytes,envelopeCodec,createGitHubPublicationQueue}=require('./github-publication-queue.cjs');
async function main(){const [id,file]=process.argv.slice(2);if(!id||!file||process.argv.length!==4)throw Error('usage');if(fs.statSync(file).size>1024*1024)throw Error('oversize');const change=JSON.parse(fs.readFileSync(file,'utf8'));if(change.kind!=='documentary')throw Error('invalid_kind');const key=keyBytes(process.env.KNOWLEDGE_QUEUE_KEY);try{const repository=createGitHubPackageStore({token:process.env.KNOWLEDGE_REPO_TOKEN});const queue=createGitHubPublicationQueue({repository,envelopes:envelopeCodec(key)});const result=await queue.enqueueReviewed(id,change);console.log(result.status);}finally{key.fill(0);}}
main().catch(()=>{console.error('Reviewed patch not queued. Retry with the same UUID after checking the configuration.');process.exitCode=1;});
