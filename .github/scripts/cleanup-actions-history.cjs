'use strict';
// Deliberate repository maintenance only; not a build, release, or test.
// Retain referenced evidence and all runs that still own live artifacts.
// Deletions are irreversible; never delete running/recent runs or any release/tag.
const fs = require('node:fs');
const { spawnSync } = require('node:child_process');
const retired = new Set([
  ".github/workflows/android-ci.yml",
  ".github/workflows/android-release-preflight.yml",
  ".github/workflows/c1-console-acceptance.yml",
  ".github/workflows/c1-console-unit-gate.yml",
  ".github/workflows/c2-ecu-backup-unit-gate.yml",
  ".github/workflows/c4-flexfuel-readonly-unit-gate.yml",
  ".github/workflows/c6-security-unit-gate.yml",
  ".github/workflows/connectors-firmware-prototype.yml",
  ".github/workflows/debian-native-retry.yml",
  ".github/workflows/firmware-owner-gate.yml",
  ".github/workflows/native-ecu-kernel.yml",
  ".github/workflows/pc-bridge-ci.yml",
  ".github/workflows/publish-pr117-in-app-apk.yml",
  ".github/workflows/release-pr117-apk.yml",
  ".github/workflows/release-validation.yml",
  ".github/workflows/v48-android-ui-tests.yml",
  ".github/workflows/v48-firmware-native-tests.yml",
  ".github/workflows/v48-host-ui-compile.yml"
]);
const retained = new Set([
  '.github/workflows/pr-unit-tests.yml',
  '.github/workflows/connectors-ci.yml',
  '.github/workflows/release-apk.yml',
  '.github/workflows/delete-merged-pr-branches.yml'
]);
const sleep = ms => new Promise(resolve => setTimeout(resolve, ms));
const addRefs = (set, value) => {
  for (const match of String(value || '').matchAll(/actions\/runs\/(\d+)/g)) set.add(Number(match[1]));
};
module.exports = async ({github, context, core}) => {
  const {owner, repo} = context.repo;
  if (owner !== 'Hellorheaven' || repo !== 'CamaroDiag' ||
      !['refs/heads/main','refs/heads/chore/unified-ci'].includes(context.ref))
    throw Error('Maintenance restricted to the authorized repository and branches');
  const request = fs.readFileSync('.github/actions-history-cleanup-request.txt','utf8');
  const match = /^cleanup: obsolete-actions-history\ncutoff: (\d{4}-\d{2}-\d{2}T\d{2}:\d{2}:\d{2}Z)\nmax-delete: (\d+)\nrequest: [A-Za-z0-9._-]+\s*$/.exec(request);
  if (!match) throw Error('Missing explicit maintenance request');
  const cutoff = Date.parse(match[1]), maxDelete = Number(match[2]);
  if (!Number.isFinite(cutoff) || cutoff >= Date.now() || !Number.isInteger(maxDelete) ||
      maxDelete < 1 || maxDelete > 350) throw Error('Invalid bounded maintenance request');
  const args = {owner, repo};
  const keep = new Set([context.runId,48362539967,48322692278,48334384042,48336289991]);
  // The actual published release is a prerequisite. Retain all successful
  // runs of its target and of any other existing published release.
  const releases = await github.paginate(github.rest.repos.listReleases,{...args,per_page:100});
  if (!releases.some(r=>r.tag_name==='v2.1.0'&&!r.draft&&!r.prerelease&&r.assets.length===9))
    throw Error('Published nine-asset 2.1.0 must remain intact');
  const releaseShas = new Set();
  for (const release of releases.filter(r=>!r.draft)) {
    const ref = (await github.rest.git.getRef({...args,ref:'tags/'+release.tag_name})).data;
    let obj = ref.object;
    while(obj.type==='tag') obj=(await github.rest.git.getTag({...args,tag_sha:obj.sha})).data.object;
    if(obj.type!=='commit') throw Error('Unexpected published tag target');
    releaseShas.add(obj.sha);
    addRefs(keep,release.body);
  }
  // Existing artifact evidence is intentionally preserved, including reports
  // from older campaigns that the previous cleanup did not remove.
  const artifacts = await github.paginate(github.rest.actions.listArtifactsForRepo,{...args,per_page:100});
  for (const a of artifacts) {
    if (!a.expired && a.workflow_run?.id) keep.add(a.workflow_run.id);
  }
  // Protect evidence referenced in current source docs, active/closed issues,
  // PR conversations, and release descriptions. Never print their content.
  const grep = spawnSync('git',['grep','-I','-h','-o','-E','actions/runs/[0-9]+','HEAD','--','*.md','*.txt','*.yml','*.yaml','*.json'],{encoding:'utf8',maxBuffer:16*1024*1024});
  if (grep.error || ![0,1].includes(grep.status)) throw Error('Cannot inventory documented evidence');
  addRefs(keep,grep.stdout);
  const issues = await github.paginate(github.rest.issues.listForRepo,{...args,state:'all',per_page:100});
  for(const issue of issues) addRefs(keep,issue.body);
  const comments = await github.paginate(github.rest.issues.listCommentsForRepo,{...args,per_page:100});
  for(const comment of comments) addRefs(keep,comment.body);
  // Preserve the most recent successful result of each surviving workflow.
  const workflows = await github.paginate(github.rest.actions.listRepoWorkflows,{...args,per_page:100});
  for(const w of workflows.filter(w=>retained.has(w.path))){
    const result = await github.rest.actions.listWorkflowRuns({...args,workflow_id:w.id,status:'success',per_page:1});
    for(const run of result.data.workflow_runs) keep.add(run.id);
  }
  const main=(await github.rest.repos.getBranch({...args,branch:'main'})).data;
  let disabled=0;
  if(main.protected || main.protection?.enabled) {
    core.warning('main is protected: retired workflows left enabled pending required-check review');
  } else {
    for(const w of workflows.filter(w=>retired.has(w.path)&&w.state==='active')){
      await github.rest.actions.disableWorkflow({...args,workflow_id:w.id});
      disabled++;
      core.info('Disabled retired workflow '+w.path);
      await sleep(1100);
    }
  }
  const candidates=[];
  // Keep the audit trail of the explicitly requested maintenance batches.
  // Never rely on timestamps alone to identify those runs.
  const maintenancePath='.github/workflows/delete-merged-pr-branches.yml';
  const maintenanceIds=new Set([48371601791,48374189439,48377922399,48379068592,
    48381145956,48383327517]);
  const old = r=>!maintenanceIds.has(r.id) &&
    String(r.path||'').split('@')[0]!==maintenancePath &&
    r.status==='completed' && Date.parse(r.created_at)<cutoff &&
    Date.parse(r.updated_at)<cutoff && !keep.has(r.id) &&
    !(releaseShas.has(r.head_sha)&&r.conclusion==='success');
  let before=null, scanned=0, remainingRate=1000;
  // No query filters: GitHub caps filtered searches at 1,000 results.
  // Read before deleting to avoid shifting the paginated results.
  for(let page=1;page<=250 && candidates.length<maxDelete;page++){
    const response=await github.rest.actions.listWorkflowRunsForRepo({...args,per_page:100,page});
    before ??= response.data.total_count;
    remainingRate=Number(response.headers['x-ratelimit-remaining']??remainingRate);
    const runs=response.data.workflow_runs;
    scanned+=runs.length;
    for(const run of runs){
      if(old(run)&&candidates.length<maxDelete) candidates.push(run.id);
    }
    if(runs.length<100 || remainingRate<2*candidates.length+80) break;
  }
  core.info('Historical runs before batch: '+before+'; scanned: '+scanned+'; protected evidence IDs: '+keep.size+'; candidates: '+candidates.length);
  let deleted=0, skipped=0, stopped='', next=0, blockedUntil=0, fatalError=null;
  // Two workers share a single rate-limit pause. Retry the complete
  // get/check/delete sequence, never a stale eligibility decision.
  const deadline=Date.now()+15*60*1000;
  const maxRetries=3;
  const waitForBudget=async()=>{
    while(!stopped && Date.now()<blockedUntil){
      const delay=blockedUntil-Date.now();
      if(Date.now()+delay>=deadline){stopped='API recovery exceeds maintenance time budget';break;}
      await sleep(delay);
    }
    if(!stopped && Date.now()>=deadline)stopped='maintenance time budget reached';
    return !stopped;
  };
  const rateDelay=error=>{
    if(error.status!==403&&error.status!==429)return null;
    const headers=error.response?.headers||{};
    const message=String(error.response?.data?.message||error.message||'');
    const limited=error.status===429||headers['retry-after']!=null||
      String(headers['x-ratelimit-remaining'])==='0'||/rate.limit|abuse detection/i.test(message);
    if(!limited)return null; // Permission failures are not transient.
    const raw=headers['retry-after'];
    const retry=raw!=null&&/^\d+$/.test(String(raw))
      ? Number(raw)*1000 : Date.parse(String(raw||''))-Date.now();
    const reset=String(headers['x-ratelimit-remaining'])==='0'
      ? Number(headers['x-ratelimit-reset'])*1000-Date.now():0;
    return Math.max(1000,Number.isFinite(retry)&&retry>0?retry:0,
      Number.isFinite(reset)&&reset>0?reset:0,
      !Number.isFinite(retry)&&!(reset>0)?60000:0)+1000;
  };
  const updateBudget=response=>{
    const value=Number(response.headers['x-ratelimit-remaining']);
    if(Number.isFinite(value))remainingRate=value;
  };
  const worker=async()=>{
    try{
      while(!stopped&&next<candidates.length){
        if(!await waitForBudget())return;
        if(next>=candidates.length)return;
        if(remainingRate<84){stopped='primary API budget reserved';return;}
        const id=candidates[next++];
        for(let attempt=0;;attempt++){
          if(!await waitForBudget())return;
          try{
            const current=await github.rest.actions.getWorkflowRun({...args,run_id:id});
            updateBudget(current);
            if(!old(current.data)){skipped++;break;}
            if(!await waitForBudget())return;
            if(remainingRate<82){stopped='primary API budget reserved';return;}
            const response=await github.rest.actions.deleteWorkflowRun({...args,run_id:id});
            updateBudget(response);
            deleted++;
            if(deleted%25===0)core.info('Deleted '+deleted+' obsolete runs');
            break;
          }catch(error){
            if(error.status===404){skipped++;break;}
            const rateWait=rateDelay(error);
            const serverFailure=Number.isInteger(error.status)&&error.status>=500&&error.status<=599;
            // A DELETE can succeed even when GitHub returns a gateway error.
            // The next attempt always re-fetches the run and its eligibility.
            const delay=rateWait!==null?rateWait:serverFailure?Math.min(30000,2000*2**attempt):null;
            if(delay!==null && attempt<maxRetries){
              blockedUntil=Math.max(blockedUntil,Date.now()+delay);
              // A confirmed primary reset permits a fresh request after the pause.
              if(String(error.response?.headers?.['x-ratelimit-remaining'])==='0')remainingRate=1000;
              core.warning('GitHub '+(serverFailure?'server error ':'rate limit ')+error.status+'; shared pause before recheck, attempt '+(attempt+1));
              continue;
            }
            if(error.status===403||error.status===429){
              stopped=delay===null?'GitHub API permission denied': 'GitHub rate-limit retry budget exhausted';
              core.warning(stopped);return;
            }
            if(serverFailure){stopped='GitHub server retry budget exhausted';core.warning(stopped);return;}
            throw error;
          }
        }
      }
    }catch(error){
      fatalError=error;
      stopped='unexpected maintenance failure';
    }
  };
  await Promise.all([worker(),worker()]);
  // Preserve partial accounting even if a worker fails or the final count
  // is unavailable. Never report an estimated API count as a measured one.
  let after=null;
  for(let attempt=0;attempt<=maxRetries;attempt++){
    try{
      after=(await github.rest.actions.listWorkflowRunsForRepo({...args,per_page:1})).data.total_count;
      break;
    }catch(error){
      const transient=Number.isInteger(error.status)&&error.status>=500&&error.status<=599;
      const delay=rateDelay(error)??(transient?2000*2**attempt:null);
      if(delay===null||attempt===maxRetries||Date.now()+delay>=deadline){
        core.warning('Final GitHub count unavailable (HTTP '+(error.status??'unknown')+')');
        break;
      }
      await sleep(delay);
    }
  }
  await core.summary.addHeading('Actions history maintenance')
    .addRaw('Retired workflows disabled: '+disabled+'\\n\\nOld runs deleted in this batch: '+deleted+'\\n\\nRuns before / after: '+before+' / '+after+'\\n\\nProtected evidence IDs: '+keep.size+'\\n\\nSkipped on recheck: '+skipped+'\\n\\nStop: '+(stopped||'batch complete')+'\\n\\nPublished releases, tags, live-artifact owners, cited evidence and recent/running results preserved.').write();
  core.notice('Cleanup batch: '+deleted+' confirmed deletions, '+disabled+' obsolete workflows disabled, '+(after===null?'final count unavailable':after+' runs remain')+'.');
  if(fatalError)throw fatalError;
  if(stopped==='GitHub server retry budget exhausted')core.setFailed(stopped);
};
