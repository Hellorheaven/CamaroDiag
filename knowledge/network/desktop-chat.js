"use strict";
(() => {
 const byId=id=>document.getElementById(id);
 const q=byId('question'),send=byId('send'),reset=byId('reset'),close=byId('close'),sources=byId('sources'),checks=byId('checks'),messages=byId('messages'),status=byId('status');
 let token=location.hash.slice(1),active=false,busy=false,turn=0,maxTurns=16,fr=true;
 // Fragment is never sent as an HTTP URL and is removed from browser history.
 history.replaceState(null,'',location.pathname);
 const tr=(a,b)=>fr?a:b;
 function state(text,error=false){status.textContent=text;status.classList.toggle('error',error);}
 function controls(){
  const locked=!active||busy;
  q.disabled=locked||turn>=maxTurns;send.disabled=locked||turn>=maxTurns||!q.value.trim();
  reset.disabled=locked;close.disabled=!active;
  sources.disabled=locked||turn===0||turn>=maxTurns;checks.disabled=sources.disabled;
 }
 function localize(){
  document.documentElement.lang=fr?'fr':'en';
  byId('heading').textContent=tr('Chat technique local','Local technical chat');
  byId('questionLabel').textContent=tr('Question technique','Technical question');
  send.textContent=tr('Envoyer','Send');reset.textContent=tr('Réinitialiser','Reset');close.textContent=tr('Fermer la session','Close session');
  sources.textContent=tr('Sources','Sources');checks.textContent=tr('Contrôles','Checks');
  byId('privacy').textContent=tr('Ne saisissez pas de VIN, d’identifiants personnels ni de rapport brut. Aucune commande ECU n’est exécutée.',
   'Do not enter VINs, personal identifiers or raw reports. No ECU command is executed.');
 }
 async function request(route,body={}){
  if(!/^[A-Za-z0-9_-]{43}$/.test(token))throw Error('forbidden');
  let r,data;try{r=await fetch('/api/'+route,{method:'POST',headers:{Authorization:'Bearer '+token,'Content-Type':'application/json'},
   body:JSON.stringify(body),cache:'no-store',credentials:'omit',redirect:'error'});data=await r.json();}
  catch{throw Error('context_changed');}if(!r.ok)throw Error(data.error??'unavailable');return data;
 }
 function append(kind,label,text){
  const node=document.createElement('p');node.className='message '+kind;
  const title=document.createElement('strong');title.textContent=label;
  const value=document.createTextNode(text);
  node.append(title,value);messages.append(node);
  messages.parentElement.scrollTop=messages.parentElement.scrollHeight;
 }
 function invalidate(){
  active=false;token='';q.value='';messages.replaceChildren();turn=0;controls();
 }
 async function ask(text){
  if(!active||busy||turn>=maxTurns||!text.trim()||text.length>512)return;
  busy=true;controls();state(tr('Recherche documentaire…','Documentary search…'));
  try{
   const result=await request('ask',{question:text});
   if(!active)return;
   append('user',tr('Vous','You'),text);append('answer','CamaroDiag',result.text);
   turn=result.turn;q.value='';
   state(turn>=maxTurns?tr('Limite atteinte : réinitialisez.','Limit reached: reset.'):turn+' / '+maxTurns);
  }catch(e){
   if(!active)return;
   if(['context_changed','forbidden'].includes(e.message)){invalidate();state(tr('Session expirée ou modifiée.','Session expired or changed.'),true);}
   else state(tr('Question non traitée. Vérifiez le format ou réinitialisez la session.','Question not processed. Check format or reset the session.'),true);
  }finally{busy=false;controls();}
 }
 q.addEventListener('input',controls);
 q.addEventListener('keydown',e=>{if(e.key==='Enter'&&(e.ctrlKey||e.metaKey)){e.preventDefault();ask(q.value);}});
 send.addEventListener('click',()=>ask(q.value));
 sources.addEventListener('click',()=>ask('Sources'));
 checks.addEventListener('click',()=>ask(tr('Que vérifier','What should I check')));
 reset.addEventListener('click',async()=>{
  if(!active||busy)return;busy=true;controls();
  try{await request('reset');if(active){messages.replaceChildren();q.value='';turn=0;state(tr('Session réinitialisée.','Session reset.'));}}
  catch{invalidate();state(tr('Session indisponible.','Session unavailable.'),true);}
  finally{busy=false;controls();}
 });
 close.addEventListener('click',async()=>{
  if(!active)return;active=false;controls();
  try{await request('close');}catch{}
  finally{invalidate();state(tr('Session fermée.','Session closed.'));}
 });
 (async()=>{
  try{
   const data=await request('status');
   if(!['fr','en'].includes(data.language)||data.maxTurns!==16||!Number.isSafeInteger(data.sequence)||data.sequence<1||typeof data.scopeLabel!=='string')throw Error('context_changed');
   fr=data.language==='fr';maxTurns=data.maxTurns;localize();
   byId('scope').textContent=data.scopeLabel+' · '+tr('Corpus vérifié','Verified corpus')+' #'+data.sequence;
   if(!['local','auto','crosscheck'].includes(data.rankingMode)||typeof data.rankingCloud!=='boolean')throw Error('context_changed');
   byId('mode').textContent=data.rankingMode==='crosscheck'?tr('Recoupement IA local/cloud ; accord non probant, appels plafonnés.','Local/cloud model crosscheck; agreement is not proof, calls capped.'):
    data.rankingMode==='auto'?(data.rankingCloud?tr('Classement IA : priorité locale, cloud autorisé et plafonné.','AI ranking: local first, authorized capped cloud.'):tr('Classement IA local, sans cloud.','Local AI ranking, no cloud.')):
    data.modelConfigured?tr('Modèle local configuré ; brouillons non vérifiés, sans cloud.','Local model configured; unverified drafts, no cloud.'):
    tr('Mode documentaire local ; aucun modèle génératif activé.','Local documentary mode; no generative model enabled.');
   if(data.rankingCloud)byId('privacy').textContent+=tr(' Seuls des codes techniques et des indicateurs de classement peuvent être envoyés au fournisseur configuré ; jamais la question brute ni les fichiers.',' Only technical codes and ranking indicators may be sent to the configured provider, never the raw question or files.');
   active=true;state(tr('Prêt.','Ready.'));
  }catch{invalidate();byId('scope').textContent=tr('Session non accessible. Relancez le client local.','Session inaccessible. Restart the local client.');}
  finally{controls();}
 })();
})();
