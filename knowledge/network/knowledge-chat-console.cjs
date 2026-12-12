"use strict";
// Terminal rendering is presentation only. Never interpret source/model text
// as shell control sequences or commands. History is session-local.
const {createInterface}=require('node:readline');
const clean=x=>String(x??'').replace(/[\x00-\x1f\x7f-\x9f\u202a-\u202e\u2066-\u2069]/g,' ').slice(0,2500);
function renderAnswer(answer,language){
 const fr=language==='fr',lines=String(answer.message??'').split('\n').slice(0,20).map(clean);
 if(answer.queryCodes?.length)lines.push((fr?'Codes cités : ':'Question codes: ')+answer.queryCodes.map(clean).join(', '));
 for(const hit of answer.evidence??[]){
  lines.push('['+clean(hit.status)+'] '+clean(hit.recordId)+' — '+clean(hit.originalText));
  if(hit.limitations)lines.push('  '+clean(hit.limitations));
 }
 for(const lead of answer.communityLeads??[]){
  lines.push((fr?'Piste communautaire, non constatée : ':'Community lead, not observed: ')+clean(lead.recordId));
  if(lead.findingResolved&&lead.resolutionResolved){
   lines.push('  '+(fr?'Constat : ':'Finding: ')+clean(lead.finding?.[language]));
   lines.push('  '+(fr?'Résolution rapportée : ':'Reported outcome: ')+clean(lead.resolution?.[language]));
  }else lines.push(fr?'  Constat et résolution non définis.':'  Finding and resolution undefined.');
 }
 for(const claim of answer.modelDraft?.claims??[]){
  if(!lines.some(l=>l===(fr?'Brouillon IA non vérifié :':'Unverified model draft:')))lines.push(fr?'Brouillon IA non vérifié :':'Unverified model draft:');
  lines.push('  '+clean(claim.text)+' ['+claim.recordIds.map(clean).join(', ')+']');
 }
 if(answer.modelFallback)lines.push(fr?'Modèle local indisponible ; résultat documentaire conservé.':'Local model unavailable; documentary result retained.');
 for(const item of answer.assets??[])lines.push(clean(item.path)+' — '+clean(item.kind??'')+' ['+item.referenceIds.map(clean).join(', ')+']');
 for(const item of answer.results??[])lines.push(clean(item.kind)+': '+clean(item.status)+' — '+clean(item.matchingReferenceCount));
 for(const source of answer.sources??[])lines.push('  '+clean(source.id)+' '+clean(source.url)+' '+clean(source.locator));
 const labels={
  verify_vehicle_scope:['Vérifier le périmètre du véhicule','Verify vehicle scope'],
  confirm_dtc_conditions:['Confirmer les DTC relevés et leurs conditions','Confirm observed DTCs and conditions'],
  read_freeze_frame:['Examiner les données figées disponibles','Review available freeze-frame data'],
  review_supported_live_data:['Examiner les mesures disponibles','Review available measurements'],
  consult_documented_sources:['Vérifier les sources','Consult documented sources'],
  verify_ecu_identity:['Vérifier l’identité ECU','Verify ECU identity'],
  compare_verified_reference:['Comparer une référence vérifiée','Compare verified reference'],
  collect_missing_identity:['Compléter l’identification ECU','Collect missing ECU identity'],
  no_sufficient_evidence:['Éléments insuffisants','Insufficient evidence']
 };
 for(const check of answer.checks??[])if(Object.hasOwn(labels,check))lines.push('  • '+labels[check][fr?0:1]);
 return lines.join('\n');
}
async function runChatConsole({chat,language,input=process.stdin,output=process.stdout,diagnostics=process.stderr}){
 const fr=language==='fr',terminal=!!input.isTTY;
 const rl=createInterface({input,output:diagnostics,terminal,historySize:0,crlfDelay:Infinity});
 // No question or transcript is written to a log by this client. Terminal
 // scrollback is controlled by the user's terminal, not the application.
 const prompt=()=>{if(terminal){rl.setPrompt(fr?'Vous > ':'You > ');rl.prompt();}};
 diagnostics.write(fr?'Chat local. /reset réinitialise ; /quit ferme. Ne saisissez pas de données personnelles.\n':'Local chat. /reset resets; /quit closes. Do not enter personal data.\n');
 try{
  prompt();
  for await(const line of rl){
   const q=line.trim();if(q==='/quit')break;
   if(q==='/reset'){chat.reset();output.write(fr?'Session réinitialisée.\n':'Session reset.\n');prompt();continue;}
   if(!q){prompt();continue;}
   try{const answer=await chat.ask(q);output.write(renderAnswer(answer,language)+'\n\n');}
   catch(e){output.write(e?.code==='chat_limit'?(fr?'Limite de session. Utilisez /reset.\n':'Session limit. Use /reset.\n'):
       (fr?'Question non traitée. Vérifiez le format et le corpus.\n':'Question not processed. Check format and corpus.\n'));}
   prompt();
  }
 }finally{rl.close();chat.close();}
}
module.exports={runChatConsole,renderAnswer};
