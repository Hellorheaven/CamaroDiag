"use strict";
// Terminal rendering is presentation only. Never interpret source/model text
// as shell control sequences or commands. History is session-local.
const {createInterface}=require('node:readline');
const clean=x=>String(x??'').replace(/[\x00-\x1f\x7f-\x9f\u202a-\u202e\u2066-\u2069]/g,' ').slice(0,2500);
function renderAnswer(answer,language){
 const fr=language==='fr',lines=String(answer.message??'').split('\n').slice(0,answer.intent==='file_analysis'?64:20).map(clean);
 if(answer.queryCodes?.length)lines.push((fr?'Codes cités : ':'Question codes: ')+answer.queryCodes.map(clean).join(', '));
 const flex=answer.flexFuelCoverage;
 if(flex){
  if(!flex.rows.length)lines.push(fr?'Aucun périmètre exact E39/E39A documenté.':'No exact documented E39/E39A scope.');
  for(const row of flex.rows){
   lines.push(clean(row.family)+' · '+clean(row.fuel)+' — '+(fr?'objets éligibles / recoupables sur mobile : ':'eligible objects / eligible for mobile corroboration: ')+row.eligibleObjects+' / '+row.reviewedObjects);
   lines.push((fr?'  Paires nouvelles / extensions : ':'  New pairs / extensions: ')+row.proposedNewPairs+' / '+row.proposedExtensions);
   if(row.ambiguousPairs)lines.push((fr?'  Paires ambiguës écartées : ':'  Ambiguous pairs excluded: ')+row.ambiguousPairs);
   if(row.searchLimited)lines.push(fr?'  Sélection limitée.':'  Bounded selection.');
  }
  if(flex.scopeListLimited)lines.push(fr?'Liste de périmètres limitée.':'Scope list limited.');
  lines.push(fr?'Aucune compatibilité ou activation confirmée.':'No compatibility or activation confirmed.');
 }
 const coverage=answer.coverage;
 if(coverage?.codes?.length){
  lines.push(fr?'Couverture du corpus local :':'Local corpus coverage:');
  const statusLabels={documented_scope:['Périmètre documentaire correspondant','Matching documentary scope'],
   scope_unconfirmed:['Périmètre à confirmer','Scope requires verification'],analogy:['Analogie uniquement','Analogy only'],
   community_only:['Piste communautaire uniquement','Community lead only'],no_matching_reference:['Aucune référence correspondante','No matching reference']};
  for(const row of coverage.codes){
   if(!Object.hasOwn(statusLabels,row.status))continue;
   lines.push('  '+clean(row.code)+' — '+statusLabels[row.status][fr?0:1]+
    ' ('+row.documentaryMatches+(fr?' fiche(s), ':' record(s), ')+row.communityMatches+(fr?' piste(s) communautaire(s))':' community lead(s))')+
    (row.metadataIncomplete?(fr?' ; métadonnées incomplètes':' ; incomplete metadata'):''));
  }
  lines.push(fr?'La couverture n’est ni une mesure physique ni une preuve de panne.':'Coverage is neither a physical observation nor proof of a fault.');
 }
 for(const hit of answer.evidence??[]){
  lines.push('['+clean(hit.status)+'] '+clean(hit.recordId)+' — '+clean(hit.originalText));
  if(hit.limitations)lines.push('  '+clean(hit.limitations));
  const qualification=hit.qualification;
  if(qualification){
   const fields={make:['marque','make'],model:['modèle','model'],market:['marché','market'],generation:['génération','generation'],module:['calculateur','module'],
    model_year:['année modèle','model year'],engine:['motorisation','engine'],transmission:['transmission','transmission'],
    propulsion:['propulsion','propulsion'],injection_type:['injection','injection'],fuel_system:['système carburant','fuel system'],
    aspiration:['admission','aspiration'],fuels:['carburants','fuels'],documented_scope:['périmètre documenté','documented scope'],
    body_descriptor:['carrosserie','body'],vehicle_category:['catégorie véhicule','vehicle category'],build_until:['date de fabrication','build date'],
    equipment:['équipements','equipment'],option_codes:['codes options','option codes'],restrictions:['restrictions','restrictions'],
    flex_fuel:['FlexFuel','FlexFuel'],ethanol_max_percent:['teneur en éthanol','ethanol content'],displacement_cm3:['cylindrée','displacement'],
    cylinders:['cylindres','cylinders'],conversion_status:['conversion','conversion'],transmission_type:['type de transmission','transmission type'],
    transmission_codes:['codes transmission','transmission codes'],required_dtc_combination:['combinaison DTC requise','required DTC combination'],
    primary_dtc_unconfirmed:['DTC principal à confirmer','primary DTC unconfirmed'],individual_verification:['vérification individuelle','individual verification'],
    symptom_bytes:['octets de symptôme','symptom bytes'],protocol_status:['état du protocole','protocol status'],
    physical_observation_unconfirmed:['observation physique non confirmée','physical observation unconfirmed']};
   const describe=keys=>keys.filter(k=>Object.hasOwn(fields,k)).map(k=>fields[k][fr?0:1]).join(', ');
   for(const [index,option] of (qualification.scopeOptions??[]).slice(0,3).entries()){
    const missing=describe(option.missing??[]),conflicting=describe(option.conflicting??[]);
    if(missing||conflicting)lines.push((fr?'  Variante possible ':'  Scope option ')+(index+1)+': '+
      (missing?(fr?'à vérifier : ':'verify: ')+missing:'')+(missing&&conflicting?' ; ':'')+
      (conflicting?(fr?'différences : ':'differences: ')+conflicting:''));
   }
   if(qualification.scopeOptionCount>3)lines.push(fr?'  Autres variantes non affichées.':'  Additional scope options not displayed.');
   const prerequisites=describe(qualification.prerequisites??[]);
   if(prerequisites)lines.push((fr?'  Conditions à confirmer : ':'  Prerequisites to confirm: ')+prerequisites);
  }
  const t=hit.traceability;
  if(t&&[t.uniqueSources,t.sourcesWithLocator,t.sourcesWithReviewDeclared].every(Number.isSafeInteger)){
   lines.push(fr?'  Traçabilité : '+t.uniqueSources+' source(s), '+t.sourcesWithLocator+' avec localisation, '+t.sourcesWithReviewDeclared+' avec revue documentaire déclarée.':
    '  Traceability: '+t.uniqueSources+' source(s), '+t.sourcesWithLocator+' with locator, '+t.sourcesWithReviewDeclared+' with declared document review.');
   if(t.sourcesWithLocator<t.uniqueSources||t.sourcesWithReviewDeclared<t.uniqueSources)
    lines.push(fr?'  Métadonnées documentaires incomplètes ; vérifier les références originales.':'  Incomplete documentary metadata; check the original references.');
   lines.push(fr?'  Ces indicateurs ne mesurent pas la probabilité d’une panne.':'  These indicators do not measure fault probability.');
  }
 }
 if(answer.communityLeads?.some(lead=>lead.alternativeOutcome))lines.push(fr?'Plusieurs résolutions rapportées pour un même constat et périmètre : pistes alternatives, pas un consensus.':'Several outcomes reported for the same finding and scope: alternatives, not a consensus.');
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
 const routing=answer.routing;
 if(routing){
  const statuses={
   local_model:['Classement IA local','Local AI ranking'],
   cloud_model:['Classement IA cloud','Cloud AI ranking'],
   crosscheck_agreement:['Accord des classements IA (non probant)','AI ranking agreement (not proof)'],
   crosscheck_disagreement:['Désaccord IA : résultat documentaire conservé','AI disagreement: documentary result retained'],
   crosscheck_incomplete:['Recoupement incomplet : résultat documentaire conservé','Incomplete crosscheck: documentary result retained'],
   documentary_fallback:['Repli documentaire','Documentary fallback'],
   no_eligible_evidence:['Aucune piste admissible','No eligible lead']
  };
  const names={ollama:'Ollama',gemini:'Gemini Cloud',openai:'OpenAI'};
  const outcomes={accepted:['retenu pour classement','accepted for ranking'],not_enabled:['non autorisé','not enabled'],budget_exhausted:['plafond atteint','limit reached'],unavailable_or_invalid:['indisponible ou invalide','unavailable or invalid']};
  if(Object.hasOwn(statuses,routing.status))lines.push(statuses[routing.status][fr?0:1]);
  for(const a of routing.attempts??[])if(Object.hasOwn(names,a.provider)&&Object.hasOwn(outcomes,a.outcome))lines.push('  '+names[a.provider]+' — '+outcomes[a.outcome][fr?0:1]);
  if(Number.isInteger(routing.cloudCallsUsed)&&Number.isInteger(routing.cloudCallLimit))lines.push((fr?'Appels cloud : ':'Cloud calls: ')+routing.cloudCallsUsed+' / '+routing.cloudCallLimit);
 }
 if(answer.rankingFallback)lines.push(fr?'Classement IA indisponible ; résultat documentaire conservé.':'AI ranking unavailable; documentary result retained.');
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
 if(answer.modelSuggestedChecks?.length){
  lines.push(fr?'Contrôles suggérés par le modèle (à vérifier) :':'Model-suggested checks (verify independently):');
  for(const check of answer.modelSuggestedChecks)if(Object.hasOwn(labels,check))lines.push('  • '+labels[check][fr?0:1]);
 }
 return lines.join('\n');
}
async function runChatConsole({chat,language,input=process.stdin,output=process.stdout,diagnostics=process.stderr}){
 const fr=language==='fr',terminal=!!input.isTTY;
 const rl=createInterface({input,output:diagnostics,terminal,historySize:0,crlfDelay:Infinity});
 // No question or transcript is written to a log by this client. Terminal
 // scrollback is controlled by the user's terminal, not the application.
 const prompt=()=>{if(terminal){rl.setPrompt(fr?'Vous > ':'You > ');rl.prompt();}};
 diagnostics.write(fr?'Chat technique. /reset réinitialise ; /quit ferme. Ne saisissez pas de données personnelles.\n':'Technical chat. /reset resets; /quit closes. Do not enter personal data.\n');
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
