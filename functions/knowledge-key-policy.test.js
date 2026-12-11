"use strict";
const test = require("node:test");
const assert = require("node:assert/strict");
const { randomBytes } = require("node:crypto");
const { resolveKnowledgeKey } = require("./knowledge-key-policy");
const keyId="a".repeat(32);
const key=randomBytes(32).toString("base64"); // synthetic ephemeral fixture only
const now=1800000000;
const req={app:{appId:"test"},auth:{uid:"owner",token:{auth_time:now-60}},
  data:{contentKeyId:keyId,sequence:1}};
const owner={uid:"owner",email:"owner@example.invalid",emailVerified:true,disabled:false,
  customClaims:{admin_accounts:true},tokensValidAfterTime:new Date((now-100)*1000).toISOString()};
const config={releases:[{active:true,contentKeyId:keyId,sequence:1,key}]};
function deps(user=owner,keys=config) {
  let reads=0;
  return {getUser:async()=>user,readKeyConfig:async()=>{reads++;return keys;},nowSeconds:()=>now,
    reads:()=>reads};
}
test("owner gets only the exact active release key",async()=>{
  const d=deps();
  assert.deepEqual(await resolveKnowledgeKey(req,d),{contentKeyId:keyId,sequence:1,key});
  assert.equal(d.reads(),1);
  await assert.rejects(resolveKnowledgeKey({...req,data:{...req.data,sequence:2}},d),{code:"not-found"});
});
test("deny unverified app, session, role, revoked user, malformed request before reading keys",async()=>{
  for (const [request,user] of [
    [{...req,app:null},owner],
    [{...req,auth:null},owner],
    [{...req,auth:{...req.auth,token:{auth_time:now+1}}},owner],
    [{...req,data:{...req.data,vin:"not allowed"}},owner],
    [req,{...owner,customClaims:{}}],
    [req,{...owner,emailVerified:false}],
    [req,{...owner,disabled:true}],
    [req,{...owner,tokensValidAfterTime:new Date(now*1000).toISOString()}]
  ]) {
    const d=deps(user);
    await assert.rejects(resolveKnowledgeKey(request,d));
    assert.equal(d.reads(),0);
  }
});
test("deny inactive, duplicate or malformed key configuration",async()=>{
  for (const keys of [
    {releases:[{...config.releases[0],active:false}]},
    {releases:[config.releases[0],config.releases[0]]},
    {releases:[{...config.releases[0],key:"invalid"}]},
    null
  ]) await assert.rejects(resolveKnowledgeKey(req,deps(owner,keys)),{code:"not-found"});
});
