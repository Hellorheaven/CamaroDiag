"use strict";
const test = require("node:test");
const assert = require("node:assert/strict");
const fs = require("node:fs");
const path = require("node:path");
const vm = require("node:vm");
const policy = require("./account-policy");

// Execute the real callable handlers with bounded, in-memory Firebase SDK
// doubles. No credentials, real accounts, network, or Firestore writes.
function fixture() {
  const users = new Map();
  const licenses = new Map();
  const revoked = [];
  const now = Math.floor(Date.now()/1000);
  const user = (uid, claims = {}) => ({ uid, email: uid+"@example.invalid",
    emailVerified: true, disabled: false, providerData: [{providerId:"password"}],
    customClaims: claims });
  users.set("legacy", user("legacy", {owner_functional_tests:true, other:"keep"}));
  users.set("admin", user("admin", {admin_accounts:true}));
  users.set("standard", user("standard"));
  users.set("licensed", user("licensed"));
  licenses.set("licensed", {licensed:true,source:"promotion",verified:true});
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
      return {doc(uid) {return {async set(data, options) {
        assert.equal(options.merge,true);
        const previous=licenses.get(uid) || {};
        licenses.set(uid,{...previous,...data,licensed:data.manualOverride,source:"administrative",verified:true});
      }};}};
    }
  };
  const mocks = {
    "firebase-functions/v2/https": {onCall:(_opts,handler)=>handler,HttpsError},
    "firebase-admin/auth": {getAuth:()=>auth},
    "firebase-admin/firestore": {getFirestore:()=>sdk,FieldValue:{serverTimestamp:()=>now}},
    "./account-policy":policy,
    "./license-status":{licenseStatus:async(uid,opts)=>{
      assert.equal(opts.allowOwnerEntitlement,true);
      const u=await auth.getUser(uid);
      return policy.isAccountOwner(u)?{licensed:true,source:"owner",verified:true}:
        (licenses.get(uid)||{licensed:false,source:"none",verified:true});
    }}
  };
  const file=path.join(__dirname,"account-admin.js");
  const exports={};
  const source=fs.readFileSync(file,"utf8");
  const execute=vm.runInThisContext("(function(require,exports,process,console){"+source+"\n})",{filename:file});
  execute(name=>{assert.ok(Object.hasOwn(mocks,name),name);return mocks[name];},exports,{env:{}},console);
  const request=(uid,data={})=>({auth:{uid,token:{auth_time:now}},data});
  const update=(actor,uid,action,value)=>exports.adminUpdateAccount(request(actor,{uid,action,value}));
  return {users,licenses,revoked,exports,request,update};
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
