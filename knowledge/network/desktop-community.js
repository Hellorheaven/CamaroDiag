"use strict";
(()=>{
 const $=id=>document.getElementById(id);
 let token=location.hash.slice(1),active=false,busy=false,fr=true,state=null,page=null,detail=null;
 history.replaceState(null,'',location.pathname);
 const tr=(a,b)=>fr?a:b;
 function message(text,error=false){$('status').textContent=text;$('status').classList.toggle('error',error);}
 function button(text,action,disabled=false){const b=document.createElement('button');b.textContent=text;b.disabled=disabled;b.addEventListener('click',action);return b;}
 function p(text){const n=document.createElement('p');n.textContent=text;return n;}
 async function post(route,body={}){
  if(!/^[A-Za-z0-9_-]{43}$/.test(token))throw Error('forbidden');
  const r=await fetch('/api/'+route,{method:'POST',headers:{Authorization:'Bearer '+token,'Content-Type':'application/json'},body:JSON.stringify(body),cache:'no-store',credentials:'omit',redirect:'error'});
  const data=await r.json();if(!r.ok)throw Error(data.error??'operation_unavailable');return data;
 }
 function lock(){for(const b of document.querySelectorAll('button'))b.disabled=true;$('close').disabled=!active;}
 function render(){
  document.documentElement.lang=fr?'fr':'en';
  $('heading').textContent=tr('Communauté Knowledge','Knowledge community');
  $('notice').textContent=tr('L’IA reste accessible sans participer. Les contributions techniques généralisées sont examinées indépendamment. Les demandes restent privées ; les données anonymes déjà publiées peuvent être conservées. Aucun fichier local ni VIN transmis.','AI remains available without participation. Generalized technical contributions receive independent review. Requests remain private; already published anonymous knowledge may remain. No local file or VIN is sent.');
  $('targetsHeading').textContent=tr('Paires documentaires','Documentary pairs');$('reviewsHeading').textContent=tr('Mes demandes','My requests');
  for(const [id,a,b] of [['enable','Participer','Participate'],['disable','Désactiver','Disable'],['refresh','Actualiser','Refresh'],['close','Fermer','Close'],['more','Suivant','Next']])$(id).textContent=tr(a,b);
  if(!active||!state){lock();return;}
  const permission=state.permission;
  $('release').textContent=tr('Catalogue signé','Signed catalogue')+' #'+state.sequence;
  $('permission').textContent=(permission.enabled?tr('Participation activée','Participation enabled'):tr('Participation désactivée','Participation disabled'))+
   (permission.cancellationPending?' · '+tr('Annulations en attente : ','Pending cancellations: ')+permission.cancellationPending:'');
  $('enable').disabled=busy||permission.enabled||permission.cancellationPending>0;
  $('disable').disabled=busy||!permission.enabled&&!permission.cancellationPending;
  $('refresh').disabled=busy;$('close').disabled=false;
  $('targetNotice').textContent=tr('Choisissez deux références génériques à documenter. Une demande ne prouve aucune compatibilité.','Choose two generic references to document. A request proves no compatibility.')+
   (state.truncated?' '+tr('Sélection limitée.','Bounded selection.'):'');
  $('targets').replaceChildren();
  if(!state.targets.length)$('targets').append(p(tr('Aucune paire exacte. Renseignez moteur et carburant.','No exact pair. Specify engine and fuel.')));
  for(const t of state.targets){
   const box=document.createElement('div');box.className='message';
   box.append(p(t.controllerFamilies.join(' / ')+' · '+t.modules.join(' / ')+' · OS '+t.osIds.join(' / ')),
    p(t.referenceBindingId.slice(-12)+' / '+t.candidateBindingId.slice(-12)),
    p(tr('Tables existantes : ','Existing tables: ')+t.existingTableCount+' · '+tr('Sources communes : ','Shared sources: ')+t.sharedSourceCount),
    p(tr('Binaires intermédiaires documentés : ','Documented intermediary binaries: ')+t.intermediateObjectCount),
    p(tr('Identifiant de demande (réutiliser après échec) : ','Request ID (reuse after failure): ')+t.requestId));
   box.append(button(t.submitted?tr('Demande envoyée','Request sent'):tr('Demander une revue','Request review'),()=>mutate('submit',{index:t.index,confirmed:true},tr('Transmettre uniquement les deux références génériques ?','Submit only the two generic references?')),busy||!permission.enabled||permission.cancellationPending>0||t.submitted));
   $('targets').append(box);
  }
  $('reviews').replaceChildren();
  for(const row of page?.items??[]){
   const box=document.createElement('div');box.className='message';
   const labels={pending_validation:tr('Validation en attente','Pending validation'),approval_required:tr('Revue requise','Review required'),auto_accepted:tr('Acceptée','Accepted'),publication_review:tr('Publication à réexaminer','Publication requires review'),published:tr('Publiée','Published'),documentary_resolved:tr('Couverture documentaire enrichie','Documentary coverage updated'),withdrawal_pending:tr('Retrait en attente','Withdrawal pending'),withdrawn:tr('Retirée','Withdrawn'),rejected:tr('Refusée','Rejected')};
   box.append(p(labels[row.status]??row.status),p(row.id+' · #'+row.revision));
   if(row.status==='documentary_resolved')box.append(p(tr('Nouvelles tables : ','New tables: ')+row.addedTableCount+' · '+tr('Synchroniser la version ','Sync release ')+row.sequence));
   if(!['published','documentary_resolved','withdrawn','rejected'].includes(row.status)){
    box.append(button(tr('Détails','Details'),()=>run(async()=>{detail=await post('detail',{id:row.id,revision:row.revision});}),busy));
    box.append(button(tr('Retirer','Withdraw'),()=>mutate('withdraw',{id:row.id,revision:row.revision,confirmed:true},tr('Retirer cette demande ?','Withdraw this request?')),busy));
   }
   if(detail?.id===row.id&&detail.revision===row.revision){
    const t=detail.technical;
    if(t.kind==='table_review_request')box.append(p(tr('Revue indépendante : ','Independent review: ')+t.referenceBindingId+' / '+t.candidateBindingId));
    else{box.append(p([t.vehicle.make,t.vehicle.model,t.vehicle.year,t.vehicle.engine].join(' · ')),p(t.dtcs.join(' / ')),p(t.observation),p(t.resolution));}
    if(detail.canConfirm)box.append(button(tr('Confirmer le constat','Confirm the observation'),()=>mutate('confirm',{id:row.id,revision:row.revision,confirmed:true},tr('Confirmer uniquement un résultat réellement vérifié ?','Confirm only a genuinely verified result?')),busy));
   }
   $('reviews').append(box);
  }
  $('more').disabled=busy||page?.nextOffset==null;
 }
 function invalidate(){active=false;token='';state=null;page=null;detail=null;$('targets').replaceChildren();$('reviews').replaceChildren();lock();}
 async function run(fn){
  if(!active||busy)return;
  busy=true;lock();
  try{await fn();message(tr('Prêt.','Ready.'));}
  catch(e){if(['context_changed','forbidden','not_authorized'].includes(e.message)){invalidate();message(tr('Session expirée.','Session expired.'),true);}
   else message(tr('Opération non confirmée. Actualisez ou réessayez avec le même identifiant.','Operation not confirmed. Refresh or retry with the same ID.'),true);}
  finally{busy=false;render();}
 }
 async function refresh(){state=await post('status');fr=state.language==='fr';page=await post('reviews',{offset:0});detail=null;}
 function mutate(route,data,question){if(!active||busy||!window.confirm(question))return;run(async()=>{await post(route,data);await refresh();});}
 $('enable').addEventListener('click',()=>mutate('participation',{choice:'enable',noticeVersion:state.noticeVersion,confirmed:true},$('notice').textContent));
 $('disable').addEventListener('click',()=>mutate('participation',{choice:'disable',noticeVersion:state.noticeVersion,confirmed:true},tr('Désactiver la participation et annuler les contributions non publiées ?','Disable participation and cancel unpublished contributions?')));
 $('refresh').addEventListener('click',()=>run(refresh));
 $('more').addEventListener('click',()=>run(async()=>{if(page?.nextOffset!=null){page=await post('reviews',{offset:page.nextOffset});detail=null;}}));
 $('close').addEventListener('click',async()=>{if(!active)return;try{await post('close');}catch{}finally{invalidate();message(tr('Session fermée.','Session closed.'));}});
 active=true;run(refresh);
})();
