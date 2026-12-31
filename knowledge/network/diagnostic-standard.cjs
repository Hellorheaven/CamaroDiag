"use strict";
// Additive normalization: preserve the entire source record and never infer
// compatibility from a DTC, model name, displacement or an ambiguous engine code.
const {isDeepStrictEqual}=require('node:util');
const SCHEMA='camarodiag-diagnostic-record-v2';
const DTC=/^[PBCU][0-3][0-9A-F]{3}$/;
const text=x=>typeof x==='string'&&x.trim()?x.trim():null;
const list=x=>Array.isArray(x)?x.filter(v=>typeof v==='string'&&v.trim()).map(v=>v.trim()):text(x)?[x.trim()]:[];
const uniq=x=>[...new Set(x)];
const codes=x=>uniq(list(x).map(v=>v.toUpperCase()).filter(v=>DTC.test(v)));
function year(x){return Number.isInteger(x)&&x>=1886&&x<=2100?x:null;}
function bounds(r){const from=year(r.year_from??r.year_min??r.year),to=year(r.year_to??r.year_max??r.year);if((from===null)!==(to===null)||from!==null&&from>to)throw Error('invalid_model_year');return {from,to};}
function powertrain(r){const descriptor=text(r.engine);const label=descriptor?.toLowerCase()??'';
 const fuel=/\bdiesel\b/.test(label)?['diesel']:/\bgasoline only\b/.test(label)?['gasoline']:[];
 const propulsion=/\b(?:hybrid|hybride)\b/.test(label)?'hybrid':fuel.length?'combustion':null;
 const explicitCodes=list(r.engine_rpo_any);
 return {engine_descriptor:descriptor,engine_codes:explicitCodes,engine_code_namespace:explicitCodes.length?'manufacturer':null,
  propulsion, fuels:fuel, fuel_system:null, injection_type:null, aspiration:null, displacement_cm3:null, cylinders:null,
  flex_fuel:null, ethanol_max_percent:null, conversion_status:null,
  transmission_descriptor:text(r.transmission), transmission_type:null, transmission_codes:[]};}
function scope(r){const make=text(r.make),model=text(r.model);const generic=['application list','passenger/light-medium duty'].includes(model);
 return {make,model:generic?null:model,model_descriptor:generic?model:null,model_year:bounds(r),generation:r.generation==null?null:String(r.generation),market:text(r.market),vehicle_category:null,
  body_descriptor:text(r.body_scope),equipment:list(r.equipment),option_codes:list(r.rpo),build_until:text(r.build_until),powertrain:powertrain(r),restrictions:list(r.applicability),scope_status:generic||!make||!model?'requires_verification':'documented_scope'};}
function normalize(record,sourceIndex){if(!record||record.execution_authorized!==false||typeof record.id!=='string')throw Error('invalid_record');
 const r=record;const s=r.scope&&typeof r.scope==='object'?{...r,...r.scope}:r;
 const applications=Array.isArray(r.applications)&&r.applications.length?r.applications.map(a=>scope({...s,...a,engine:a.engine??null,year:a.year??null,year_from:a.year_from??null,year_to:a.year_to??null})): [scope(s)];
 const primary=text(r.topic)?.match(/^dtc:([PBCU][0-3][0-9A-F]{3}|[0-9]{1,4})$/i)?.[1]?.toUpperCase()??null;
 const explicit=codes(r.dtcs);const related=codes(r.related_dtc);const minimum=r.minimum_matching_dtcs??(explicit.length?1:0);
 if(!Number.isInteger(minimum)||minimum<0||minimum>explicit.length)throw Error('invalid_dtc_condition');
 const ids=r.source_ids??r.references?.map(x=>x.source_id);if(!Array.isArray(ids)||!ids.length)throw Error('missing_source');
 const references=ids.map(id=>{const src=sourceIndex.get(id);if(!src)throw Error('missing_source');return {source_id:id,locator:text(r.references?.find(x=>x.source_id===id)?.locator)??text(src.locator),verification:text(src.verification)};});
 // Optional exact-language ordered documentary controls. Existing records
 // keep their prior normalization; new controls remain non-executable data.
 const checks=r.documented_checks;
 if(checks!==undefined&&(!checks||Object.getPrototypeOf(checks)!==Object.prototype||
    Object.keys(checks).sort().join(',')!=='en,fr'||
    !['fr','en'].every(l=>Array.isArray(checks[l])&&checks[l].length<=64&&
     checks[l].every(v=>typeof v==='string'&&v.trim()&&v.length<=512&&!/[\p{C}\p{Zl}\p{Zp}]/u.test(v)))))
  throw Error('invalid_documented_checks');
 const content={original_text:text(r.text),summary:r.summary??null,limitations:r.limitations??null,possible_causes:[],
  diagnostic_steps:checks===undefined?[]:['fr','en'].flatMap(language=>checks[language].map((step,index)=>({language,ordinal:index,text:step}))),
  measurements:r.values??null,repair_confirmed:null};
 if(!content.original_text&&!content.summary)throw Error('missing_content');
 return {schema:SCHEMA,record_id:r.id,topic:text(r.topic),applicability:{variants:applications,additional_makes:list(r.applicable_makes),requires_individual_verification:!!r.applicability||applications.some(a=>a.scope_status!=='documented_scope')||list(r.applicable_makes).length>0},
  diagnostic:{module_descriptor:text(s.module),protocol:null,protocol_status:text(r.protocol_status),ecu_identifiers:[],primary_dtc:primary?{code:primary,namespace:DTC.test(primary)?'obd_dtc':'manufacturer_legacy'}:null,related_dtcs:related,condition:{codes:explicit,minimum_matching:minimum},symptom_bytes:list(r.symptom_bytes),bulletin:text(r.bulletin),safety_critical:r.safety_critical===true?true:null},
  content,evidence:{record_verification:text(r.verification)??text(r.evidence_status),vehicle_verified:r.vehicle_verified===true?true:r.vehicle_verified===false?false:null,references,execution_authorized:false}};
}
function standardize(corpus){if(!Array.isArray(corpus?.entries)||!Array.isArray(corpus.sources))throw Error('invalid_corpus');const sources=new Map(corpus.sources.map(s=>[s.id,s]));if(sources.size!==corpus.sources.length)throw Error('duplicate_source');return corpus.entries.map(record=>{const {diagnostic_v2,...original}=record;const normalized=normalize(original,sources);if(diagnostic_v2&&!isDeepStrictEqual(diagnostic_v2,normalized))throw Error('existing_normalization_conflict');return {...original,diagnostic_v2:normalized};});}
module.exports={SCHEMA,normalize,standardize};
