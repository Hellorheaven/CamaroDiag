"use strict";
const test = require("node:test");
const assert = require("node:assert/strict");
const p = require("./debug-distribution-policy");
const now = 1795980000;
const token = { owner_functional_tests:true, email_verified:true, auth_time:now-60,
  firebase:{ sign_in_provider:"google.com" } };
const user = { uid:"owner", disabled:false, emailVerified:true, customClaims:{owner_functional_tests:true},
  providerData:[{providerId:"google.com"}], tokensValidAfterTime:new Date((now-120)*1000).toISOString() };
test("live owner claim required even with a formerly valid Firebase token",()=>{
  assert.equal(p.allowedOwner("owner",token,user,now),true);
  for(const changed of [{...user,disabled:true},{...user,emailVerified:false},
    {...user,customClaims:{admin_accounts:true}},{...user,tokensValidAfterTime:new Date(now*1000).toISOString()}])
    assert.equal(p.allowedOwner("owner",token,changed,now),false);
  assert.equal(p.allowedOwner("owner",{...token,auth_time:now-3601},user,now),false);
  assert.equal(p.allowedOwner("other",token,user,now),false);
});
const t = {platform:"android",architecture:"universal"};
const m = {schema:"CD-DEBUG-1",channel:"debug",...t,version:"2.0.48",versionCode:65,
  commit:"a".repeat(40),name:"CamaroDiag-debug.apk",size:p.CHUNK_BYTES+12,
  sha256:"b".repeat(64),generation:"1234567890123456",createdAt:now-60,expiresAt:now+600};
test("platform, product, immutable object generation and bounded expiry are enforced",()=>{
  assert.deepEqual(p.manifest(m,t,now),m);
  assert.equal(p.objectName(t,m),"private-debug/v1/android/universal/"+m.commit+"/CamaroDiag-debug.apk");
  for(const patch of [{name:"../CamaroDiag-debug.apk"},{name:"CamaroDiag-release.apk"},
    {architecture:"x64"},{channel:"release"},{size:0},{sha256:"bad"},{generation:123},
    {expiresAt:now},{versionCode:0},{unexpected:true}])
    assert.throws(()=>p.manifest({...m,...patch},t,now));
  assert.throws(()=>p.target({platform:"__proto__",architecture:"universal"}));
  assert.throws(()=>p.target({...t,path:"anything"}));
});
test("chunk ranges are exact and tied to the selected immutable object",()=>{
  const q = p.chunkRequest({...t,commit:m.commit,generation:m.generation,offset:0});
  assert.deepEqual(p.chunkRange(q,m),{start:0,end:p.CHUNK_BYTES-1});
  assert.deepEqual(p.chunkRange({...q,offset:p.CHUNK_BYTES},m),{start:p.CHUNK_BYTES,end:m.size-1});
  assert.throws(()=>p.chunkRange({...q,generation:"1"},m));
  assert.throws(()=>p.chunkRange({...q,offset:2*p.CHUNK_BYTES},m));
  assert.throws(()=>p.chunkRequest({...t,commit:m.commit,generation:m.generation,offset:1}));
});
