"use strict";
const test=require('node:test'),a=require('node:assert/strict'),c=require('node:crypto');
const {createInventory}=require('./research-global-inventory.cjs');
const {extractResearch}=require('./research-candidate-analysis.cjs');
const {compareInventory}=require('./research-corpus-comparison.cjs');
const {createSourceDossier,draftDocumentary}=require('./research-review-dossier.cjs');
const {applyReviewedChange}=require('./publication-engine.cjs');
const row={code:'P0001',title:{en:'Fixture fault label',de:'Fixture DE'},sourceUrls:['https://example.invalid/a'],upstreamReviewedOn:null};
function fixture(other=[]){
 const bytes=Buffer.from(JSON.stringify(row)),record={recordId:'a'.repeat(64),objectId:c.createHash('sha256').update(bytes).digest('hex'),metadata:{kindHint:'dtc',sourceRef:'fixture.jsonl'}};
 const i=createInventory();i.add(extractResearch(bytes,record));
 if(other.length)i.add(extractResearch(Buffer.from(other.map(JSON.stringify).join('\n')),{...record,recordId:'b'.repeat(64)}));
 const inventory=i.finish(),corpus={schema:'camarodiag-knowledge-seed-v1',revision:1,entries:[],sources:[]},comparison=compareInventory(inventory,corpus,11);
 const input={bytes,record,inventory,corpus,comparison},dossier=createSourceDossier(input),x=dossier.items[0];
 const selection={items:[{groupId:x.groupId,variantId:x.variantId,candidateDigest:x.candidateDigest,sourceUrl:row.sourceUrls[0]}]};
 return {...input,dossier,selection};
}
test('dossier binds selected candidate to the original source bytes and signed catalogue sequence',()=>{
 const f=fixture(),d=f.dossier;
 a.equal(d.sequence,11);a.equal(d.total,1);a.equal(d.items[0].candidate.title.en,row.title.en);
 a.equal(d.items[0].priority,'new_coverage');a(d.items[0].reviewChecks.includes('verify_source_document'));
 a.equal(d.publicationAuthorized,false);
 a.throws(()=>createSourceDossier({...f,bytes:Buffer.from(JSON.stringify({...row,title:{...row.title,en:'Changed'}}))}),/research_inventory_changed/);
});
test('draft creates deterministic unapproved documentary rows but cannot enter publication',()=>{
 const f=fixture(),d=draftDocumentary(f);a.equal(d.draft.entries.length,1);a.equal(d.draft.sources.length,1);
 a.equal(d.draft.entries[0].record.topic,'dtc:P0001');a.equal(d.draft.entries[0].record.execution_authorized,false);
 a.equal(d.draft.entries[0].record.make,undefined);a.equal(d.draft.sources[0].record.verification,'unreviewed_candidate');
 a.equal(d.publicationAuthorized,false);a.equal(d.draft.assessment,undefined);
 a.throws(()=>applyReviewedChange(f.corpus,d.draft),/review_required/);
 a.deepEqual(draftDocumentary(f),d);
 const forged=structuredClone(f.selection);forged.items[0].sourceUrl='https://example.invalid/unrelated';
 a.throws(()=>draftDocumentary({...f,selection:forged}),/invalid_research_selection/);
});
test('conflicting titles are held, not promoted or replaced by an arbitrary selection',()=>{
 const f=fixture([{...row,title:{...row.title,en:'Conflicting label'}}]);
 const d=draftDocumentary(f);a.equal(d.draft.entries.length,0);a.equal(d.held[0].reason,'resolve_conflicting_candidates');
 a.equal(f.dossier.items[0].conflictingVariantCount,2);
});
test('existing exact generic source coverage is held and no source row is overwritten',()=>{
 const f=fixture();f.corpus.sources=[{id:'fixture.source',url:row.sourceUrls[0]}];
 f.corpus.entries=[{id:'fixture.existing',topic:'dtc:P0001',text:row.title.en,source_ids:['fixture.source'],execution_authorized:false}];
 f.comparison=compareInventory(f.inventory,f.corpus,12);
 const d=draftDocumentary(f);a.equal(d.held[0].reason,'existing_generic_reference_check');a.equal(d.draft.sources.length,0);
});
