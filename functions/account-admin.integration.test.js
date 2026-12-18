"use strict";
const test = require("node:test");
const assert = require("node:assert/strict");
const fs = require("node:fs");
const path = require("node:path");
const vm = require("node:vm");
const policy = require("./account-policy");

// Execute the real callable handlers with bounded, in-memory Firebase SDK
// doubles. No credentials, real accounts, network, or Firestore writes.
function fixture({autoGrant = true, failRead = false} = {}) {
  const users = new Map();
  const licenses = new Map();
  const revoked = [];
  const writes = [];
  const reads = [];
  const now = Math.floor(Date.now()/1000);
  const user = (uid, claims = {}) => ({ uid, email: uid+"@example.invalid",
    emailVerified: true, disabled: false, providerData: [{providerId:"password"}],
    customClaims: claims });
  users.set("legacy", user("legacy", {owner_functional_tests:true, other:"keep"}));
  users.set("admin", user("admin", {admin_accounts:true}));
  users.set("standard", user("standard"));
  users.set("licensed", user("licensed"));
  licenses.set("licensed", {uid:"licensed",emailLower:"licensed@example.invalid",
    status:"active",kind:"perpetual",source:"promotion"});
  const auth = {
    async getUser(uid) {
      if (!users.has(uid)) throw Object.assign(new Error("not found"), {code:"auth/user-not-found"});
      return structuredClone(users.get(uid));
    },
    async getUserByEmail(email) {
      const match = [...users.values()].find(u=>u.email===email);
      if (!match) throw Object.assign(new Error("not found"), {code:"auth/user-not-found"});
      return structuredClone(match);
    },
    async listUsers(limit, token) {
      assert.equal(limit,25);
      assert.equal(token,undefined);
      return {users:[...users.values()].map(u=>structuredClone(u))};
    },
    async setCustomUserClaims(uid, claims) {users.get(uid).customClaims=structuredClone(claims);},
    async revokeRefreshTokens(uid) {revoked.push(uid);},
    async updateUser(uid, data) {Object.assign(users.get(uid), data);},
    async deleteUser(uid) {users.delete(uid);}
  };
  class HttpsError extends Error {
    constructor(code,message) {super(message);this.code=code;}
  }
  const sdk = {
    collection(name) {
      assert.equal(name,"licenses");
      return {doc(uid) {return {uid,async get() {
        reads.push(uid);
        if (failRead) throw Object.assign(new Error("unavailable"), {code:"unavailable"});
        return {exists:licenses.has(uid),data:()=>structuredClone(licenses.get(uid))};
      },async set(data, options) {
        assert.equal(options.merge,true);
        writes.push({action:"set",uid});
        licenses.set(uid,{...(licenses.get(uid)||{}),...structuredClone(data)});
      }};}};
    },
    async runTransaction(work) {
      // Only commit creates after the real transaction callback succeeds.
      const staged = new Map();
      const result = await work({
        async get(ref) {
          const value=licenses.get(ref.uid);
          return {exists:licenses.has(ref.uid),data:()=>structuredClone(value)};
        },
        create(ref,data) {
          assert.equal(licenses.has(ref.uid),false,"Never replace an existing license");
          assert.equal(staged.has(ref.uid),false);
          staged.set(ref.uid,structuredClone(data));
        }
      });
      for(const [uid,data] of staged){
        writes.push({action:"create",uid});
        licenses.set(uid,data);
      }
      return result;
    }
  };
  const mocks = {
    "firebase-functions/v2/https": {onCall:(_opts,handler)=>handler,HttpsError},
    "firebase-admin/auth": {getAuth:()=>auth},
    "firebase-admin/firestore": {getFirestore:()=>sdk,FieldValue:{serverTimestamp:()=>now}},
    "./account-policy":policy,
    "./entitlement-policy":require("./entitlement-policy")
  };
  function load(name) {
    const file=path.join(__dirname,name);
    const exports={};
    const source=fs.readFileSync(file,"utf8");
    const execute=vm.runInThisContext("(function(require,exports,process,console){"+source+"\n})",{filename:file});
    execute(name=>{assert.ok(Object.hasOwn(mocks,name),name);return mocks[name];},exports,
      {env:{CAMARODIAG_AUTO_GRANT_LICENSES:String(autoGrant)}},console);
    return exports;
  }
  // Exercise the real license service, not a fabricated entitlement response.
  const license=load("license-status.js");
  mocks["./license-status"]=license;
  const exports=load("account-admin.js");
  const request=(uid,data={})=>({auth:{uid,token:{auth_time:now}},data});
  const update=(actor,uid,action,value)=>exports.adminUpdateAccount(request(actor,{uid,action,value}));
  return {users,licenses,revoked,writes,reads,exports,license,request,update};
}

test("actual callable handlers return the same role flags for both aliases", async()=>{
  const f=fixture();
  for(const uid of ["legacy","admin"]){
    const page=await f.exports.adminListAccounts(f.request(uid));
    for(const row of page.accounts.filter(a=>["legacy","admin"].includes(a.uid))){
      assert.equal(row.administrator,true);
      assert.equal(row.functionalTests,true);
      assert.equal(row.license.licensed,true);
    }
    const selected=await f.exports.adminGetAccount(f.request(uid,{email:"licensed@example.invalid"}));
    assert.equal(selected.account.administrator,false);
    assert.equal(selected.account.license.licensed,true);
  }
  for(const uid of ["standard","licensed"]){
    await assert.rejects(f.exports.adminListAccounts(f.request(uid)),{code:"permission-denied"});
    await assert.rejects(f.update(uid,"standard","administrator",true),{code:"permission-denied"});
  }
});

test("real callable grant is canonical; peer revocation removes BOTH aliases, preserving other claims",async()=>{
  const f=fixture();
  await f.update("legacy","standard","administrator",true);
  assert.deepEqual(f.users.get("standard").customClaims,{admin_accounts:true});
  f.users.get("legacy").customClaims.admin_accounts=true;
  const revoked=await f.update("admin","legacy","administrator",false);
  assert.equal(revoked.account.administrator,false);
  assert.equal(revoked.account.functionalTests,false);
  assert.deepEqual(f.users.get("legacy").customClaims,{other:"keep"});
  assert.deepEqual(f.revoked,["legacy"]);
  await assert.rejects(f.exports.adminListAccounts(f.request("legacy")),{code:"permission-denied"});
  await assert.rejects(f.update("admin","admin","administrator",false),{code:"failed-precondition"});
});

test("license grant and removal never changes role; privileged peers protected equally",async()=>{
  const f=fixture();
  for(const target of ["admin","legacy"]){
    const actor=target==="admin"?"legacy":"admin";
    await assert.rejects(f.update(actor,target,"delete",true),{code:"failed-precondition"});
    await assert.rejects(f.update(actor,target,"disable",true),{code:"failed-precondition"});
    await assert.rejects(f.update(actor,target,"license",false),{code:"failed-precondition"});
  }
  await f.update("admin","standard","license",true);
  assert.equal(f.licenses.get("standard").manualOverride,true);
  assert.deepEqual(f.users.get("standard").customClaims,{});
  await f.update("legacy","standard","license",false);
  assert.equal(f.licenses.get("standard").manualOverride,false);
  await assert.rejects(f.exports.adminListAccounts(f.request("standard")),{code:"permission-denied"});
});

test("expired, disabled or unverified actor cannot execute a callable",async()=>{
  const f=fixture();
  const future=f.request("admin");
  future.auth.token.auth_time+=3600;
  await assert.rejects(f.exports.adminListAccounts(future),{code:"unauthenticated"});
  f.users.get("admin").disabled=true;
  await assert.rejects(f.exports.adminListAccounts(f.request("admin")),{code:"permission-denied"});
  f.users.get("legacy").emailVerified=false;
  await assert.rejects(f.exports.adminListAccounts(f.request("legacy")),{code:"permission-denied"});
});

test("admin listing and role entitlement never create license documents",async()=>{
  const f=fixture();
  await f.exports.adminListAccounts(f.request("admin"));
  assert.deepEqual(f.writes,[]);
  for(const uid of ["admin","legacy"]){
    assert.deepEqual(await f.license.getMyLicenseStatus(f.request(uid)),
      {licensed:true,source:"owner",verified:true});
    assert.equal(f.licenses.has(uid),false);
  }
  assert.deepEqual(f.writes,[]);
});

test("real license callable provisions once, respects manual NO and preserves purchase evidence",async()=>{
  const f=fixture();
  const standard=f.request("standard");
  assert.deepEqual(await f.license.getMyLicenseStatus(standard),{licensed:true,source:"promotion",verified:true});
  assert.equal(f.licenses.get("standard").uid,"standard");
  assert.equal(f.licenses.get("standard").emailLower,"standard@example.invalid");
  assert.equal(f.licenses.get("standard").stripePaymentIntentId,undefined);
  await f.license.getMyLicenseStatus(standard);
  assert.deepEqual(f.writes,[{action:"create",uid:"standard"}]);
  await f.update("admin","standard","license",false);
  const revoked={licensed:false,source:"administrative",verified:true};
  assert.deepEqual(await f.license.getMyLicenseStatus(standard),revoked);
  assert.equal(f.writes.filter(w=>w.action==="create").length,1);
  f.licenses.set("licensed",{uid:"licensed",emailLower:"licensed@example.invalid",
    status:"active",kind:"perpetual",source:"purchase",stripePaymentIntentId:"pi_test",expiresAt:null});
  await f.update("legacy","licensed","license",false);
  assert.equal(f.licenses.get("licensed").stripePaymentIntentId,"pi_test");
  assert.deepEqual(await f.license.getMyLicenseStatus(f.request("licensed")),revoked);
  await f.update("legacy","licensed","license",true);
  assert.equal(f.licenses.get("licensed").stripePaymentIntentId,"pi_test");
  assert.deepEqual(await f.license.getMyLicenseStatus(f.request("licensed")),
    {licensed:true,source:"administrative",verified:true});
});

test("promotion switch, identity mismatch and invalid sessions cannot grant a license",async()=>{
  const f=fixture({autoGrant:false});
  assert.deepEqual(await f.license.getMyLicenseStatus(f.request("standard")),
    {licensed:false,source:"none",verified:true});
  assert.equal(f.licenses.has("standard"),false);
  assert.deepEqual(await f.license.getMyLicenseStatus(f.request("licensed")),
    {licensed:true,source:"promotion",verified:true});
  f.licenses.get("licensed").emailLower="different@example.invalid";
  assert.deepEqual(await f.license.getMyLicenseStatus(f.request("licensed")),
    {licensed:false,source:"mismatch",verified:true});
  await assert.rejects(f.license.getMyLicenseStatus({data:{uid:"admin"}}),{code:"unauthenticated"});
  const stale=f.request("legacy");
  stale.auth.token.auth_time-=60;
  f.users.get("legacy").tokensValidAfterTime=new Date().toISOString();
  await assert.rejects(f.license.getMyLicenseStatus(stale),{code:"unauthenticated"});
  f.users.get("admin").disabled=true;
  await assert.rejects(f.license.getMyLicenseStatus(f.request("admin")),{code:"permission-denied"});
  f.users.get("standard").emailVerified=false;
  await assert.rejects(f.license.getMyLicenseStatus(f.request("standard")),{code:"failed-precondition"});
  assert.deepEqual(f.writes,[]);
});


test("explicit Firestore diagnostic is read-only, scoped to the real admin, and reports failure", async()=>{
  for (const failRead of [false,true]) {
    const f=fixture({failRead});
    const normal=await f.exports.adminListAccounts(f.request("admin"));
    assert.equal(Object.hasOwn(normal,"firestoreReadVerified"),false);
    assert.deepEqual(f.reads,[]);
    const page=await f.exports.adminListAccounts(f.request("admin",{verifyFirestore:true}));
    assert.equal(page.firestoreReadVerified,!failRead);
    assert.deepEqual(f.reads,["admin"]);
    assert.equal(f.licenses.has("admin"),false);
    assert.deepEqual(f.writes,[]);
    await assert.rejects(f.exports.adminListAccounts(f.request("standard",{verifyFirestore:true})),{code:"permission-denied"});
    await assert.rejects(f.exports.adminListAccounts(f.request("admin",{verifyFirestore:"true"})),{code:"invalid-argument"});
    assert.deepEqual(f.reads,["admin"]);
  }
});
