"use strict";
const test=require('node:test'),a=require('node:assert/strict');
const {projectPermission,projectReview,projectReviewPage,projectReviewDetail}=require('./desktop-community-state.cjs');
const id='00000000-0000-4000-8000-000000000001';
test('all real server statuses including publication review are supported without private fields',()=>{
 for(const status of ['pending_validation','auto_accepted','publication_review','withdrawal_pending','withdrawn','rejected','published']){
  const r=projectReview({id,revision:1,status,decision:null,subject:'private',token:'private'});
  a.equal(r.status,status);a.equal(r.canConfirm,false);a(!Object.hasOwn(r,'subject'));a(!Object.hasOwn(r,'token'));
 }
 const d={decision:'documentary_resolved',reviewRoute:null,userApprovalCanResolve:false,evidenceStatus:'documentary_coverage',executionAuthorized:false,sequence:11,addedTableCount:2};
 a.equal(projectReview({id,revision:3,status:'documentary_resolved',decision:d}).addedTableCount,2);
 a.throws(()=>projectReview({id,revision:3,status:'documentary_resolved',decision:{...d,executionAuthorized:true}}));
});
test('permission and pages reject invalid revisions, duplicate records and arbitrary pagination',()=>{
 a.deepEqual(projectPermission({enabled:false,noticeVersion:'community-sharing-v1',revision:0,cancellationPending:0,subject:'private'}),{enabled:false,noticeVersion:'community-sharing-v1',revision:0,cancellationPending:0});
 a.throws(()=>projectPermission({enabled:true,noticeVersion:'community-sharing-v1',revision:0,cancellationPending:0}));
 const row={id,revision:1,status:'pending_validation',decision:null};
 a.throws(()=>projectReviewPage({items:[row,row],nextOffset:null},0,2));
 a.throws(()=>projectReviewPage({items:[row],nextOffset:100},0,2));
 a.equal(projectReviewPage({items:[row],nextOffset:1},0,1).nextOffset,1);
});
test('detail uses original validated technical contract and cannot confer independent review permission',()=>{
 const technical={kind:'table_review_request',referenceBindingId:'asset-ref.'+'a'.repeat(64),candidateBindingId:'asset-ref.'+'b'.repeat(64)};
 const decision={decision:'approval_required',reviewRoute:'documentary_table_review',userApprovalCanResolve:false,executionAuthorized:false};
 const row={id,revision:2,status:'approval_required',decision,technical};
 a.equal(projectReviewDetail(row,id).canConfirm,false);
 a.throws(()=>projectReviewDetail({...row,technical:{...technical,localDigest:'private'}},id));
 a.throws(()=>projectReviewDetail({...row,decision:{...decision,reviewRoute:'technical',userApprovalCanResolve:true}},id));
 a.throws(()=>projectReviewDetail({...row,id:'invalid'},id));
});
