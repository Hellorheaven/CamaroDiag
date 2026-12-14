"use strict";
const {test}=require("node:test");
const assert=require("node:assert/strict");
const fs=require("node:fs");
const path=require("node:path");
const root=path.resolve(__dirname,"../..");
const read=p=>fs.readFileSync(path.join(root,p),"utf8");
test("Firebase has no artifact storage or download endpoint",()=>{
  const config=JSON.parse(read("firebase.json"));
  assert.equal(Object.hasOwn(config,"storage"),false);
  assert.equal(fs.existsSync(path.join(root,"storage.rules")),false);
  const deps=read("app/build.gradle.kts");
  assert.doesNotMatch(deps,/firebase-storage|google-cloud-storage/);
  const index=read("functions/index.js");
  assert.doesNotMatch(index,/private.?debug|debug.?distribution|getStorage|downloadArtifact/i);
  for(const name of fs.readdirSync(path.join(root,"functions")).filter(x=>x.endsWith(".js"))){
    assert.doesNotMatch(read("functions/"+name),/firebase-admin\/storage|@google-cloud\/storage|firebaseStorageDownloadTokens|storage\.googleapis\.com/i,name);
  }
});
test("Build distribution remains on official GitHub endpoints",()=>{
  const android="app/src/main/java/com/camarodiag/gen5/ui/";
  for(const file of [android+"DebugBuildCatalog.kt",android+"CamaroDiagFirmwareBenchDownloads.kt",
    android+"UpdateManager.kt","pc-bridge/CamaroDiag.J2534Bridge/WindowsDebugCatalog.cs",
    "connectors/host/linux-native/src/linux_debug_cli.cpp"]){
    const code=read(file);
    assert.match(code,/github\.com\/|api\.github\.com\//i,file);
    assert.doesNotMatch(code,/firebase.?storage|firebasestorage\.googleapis\.com|readPrivateDebugChunk|getPrivateDebugBuild/i,file);
  }
  assert.match(read(android+"DebugDownloadsScreen.kt"),/OwnerFunctionalTestPolicy/);
  assert.match(read(".github/workflows/pr-unit-tests.yml"),/actions\/upload-artifact/);
});

test("Firebase exports only existing account and license functions; Knowledge keys are build-only",()=>{
  const index=read("functions/index.js");
  assert.deepEqual([...index.matchAll(/exports\.(\w+)\s*=/g)].map(x=>x[1]).sort(),
    ["adminGetAccount","adminListAccounts","adminUpdateAccount","checkConnectorFirstInstallOwner","getMyLicenseStatus"].sort());
  for(const name of fs.readdirSync(path.join(root,"functions")).filter(x=>x.endsWith(".js")))
    assert.doesNotMatch(read("functions/"+name),/getKnowledgeHead|getKnowledgeReleaseKey|KNOWLEDGE_ENCRYPTION_KEY/,name);
  const dir="app/src/main/java/com/camarodiag/gen5/knowledge/";
  assert.equal(fs.existsSync(path.join(root,dir+"FirebaseKnowledgeReleaseAccess.kt")),false);
  const access=read(dir+"IndependentKnowledgeReleaseAccess.kt");
  assert.match(access,/api\.github\.com/);
  assert.match(access,/BuildKnowledgeKey\.open/);
  assert.doesNotMatch(access,/FirebaseFunctions|getHttpsCallable|FirebaseFirestore/);
});
