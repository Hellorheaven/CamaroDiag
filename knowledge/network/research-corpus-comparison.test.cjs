"use strict";
const test=require('node:test'),a=require('node:assert/strict');
const {createInventory}=require('./research-global-inventory.cjs');
const {extractResearch}=require('./research-candidate-analysis.cjs');
const {compareInventory,pageComparison}=require('./research-corpus-comparison.cjs');
const dtc={code:'P0001',title:{en:'Fixture fault label',de:'Fixture DE'},sourceUrls:['https://example.invalid/a'],upstreamReviewedOn:null};
const source={id:'fixture.source',url:'https://example.invalid/a',locator:'page 1',verification:'document_reviewed'};
function fixture(){
 const i=createInventory();
 i.add(extractResearch(Buffer.from([dtc,{...dtc,code:'P0002'},{...dtc,code:'P0003'}].map(JSON.stringify).join('\n')),{recordId:'first',metadata:{kindHint:'dtc',sourceRef:'fixture.jsonl'}}));
 const base={source_ids:[source.id],execution_authorized:false,text:dtc.title.en};
 const corpus={sources:[source],entries:[{...base,id:'fixture.primary',topic:'dtc:P0001',make:'Fixture',model:'Model',year:2013},{...base,id:'fixture.related',topic:'dtc:P9999',related_dtc:['P0002']},{...base,id:'fixture.mention',topic:'general',text:'P0003 mentioned'}]};
 return {inventory:i.finish(),corpus};
}
test('distinguish primary coverage, related references and free text mentions without granting applicability',()=>{
 const {inventory,corpus}=fixture(),r=compareInventory(inventory,corpus,11);
 a.equal(r.counts.existingPrimary,1);a.equal(r.counts.relatedOnly,1);a.equal(r.counts.newIdentifier,1);
 a.equal(r.counts.exactLabelReference,1);
 const existing=r.rows.find(x=>x.code==='P0001'),ref=existing.variants[0].matchingReferences[0];
 a.equal(ref.exactLabel,true);a.equal(ref.sharedSourceCount,1);a.equal(ref.genericScope,false);
 a.equal(existing.applicabilityVerified,false);a.equal(r.publicationAuthorized,false);
 a.equal(pageComparison(r,{priority:'new_coverage'}).items[0].code,'P0003');
});
test('conflicting candidate definitions take priority and are never collapsed by an existing title',()=>{
 const {inventory,corpus}=fixture(),g=inventory.rows.find(x=>x.code==='P0001');
 g.status='conflicting_candidates';g.variants.push({...g.variants[0],variantId:'other',candidate:{...g.variants[0].candidate,title:{en:'Different interpretation',de:'Different DE'}}});
 const r=compareInventory(inventory,corpus,11);
 a.equal(r.rows[0].priority,'conflict_review');a.equal(r.rows[0].variants[1].exactLabelReferenceCount,0);
 a.throws(()=>pageComparison(r,{limit:0}),/invalid_comparison_page/);
});
