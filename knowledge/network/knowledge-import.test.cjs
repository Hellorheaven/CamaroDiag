"use strict";
const test=require('node:test'),a=require('node:assert/strict'),fs=require('node:fs/promises'),path=require('node:path'),os=require('node:os');
const {run}=require('./knowledge-import.cjs');
async function fixture(t){
 const root=await fs.mkdtemp(path.join(os.tmpdir(),'cd-import-cli-'));t.after(()=>fs.rm(root,{recursive:true,force:true}));
 const inbox=path.join(root,'inbox');await fs.mkdir(inbox,{mode:0o700});
 const metadata={kindHint:'pid',origin:'public_document',sourceRef:'fixture source'};
 const meta=path.join(root,'meta.json'),file=path.join(root,'data.json'),manifest=path.join(root,'manifest.json');
 await fs.writeFile(meta,JSON.stringify(metadata));await fs.writeFile(file,'{"fixture":true}');
 const env={KNOWLEDGE_INTAKE_DIR:inbox},remote=async()=>{throw Error('unexpected network');};
 return {root,meta,file,metadata,manifest,exec:args=>run(args,{env,remote})};
}
test('local commands work without Knowledge keys or network',async t=>{
 const h=await fixture(t),first=await h.exec(['import',h.file,h.meta]);
 a.equal(first.status,'awaiting_review');
 a.equal((await h.exec(['list'])).items[0].recordId,first.recordId);
 a.equal((await h.exec(['inspect',first.recordId])).metadata.sourceRef,'fixture source');
 a((await h.exec(['--help'])).help.includes('promote'));
});
test('batch paths are relative, bounded and do not follow links',async t=>{
 const h=await fixture(t);
 await fs.writeFile(h.manifest,JSON.stringify({files:[{file:'data.json',metadata:h.metadata},{file:'data.json',metadata:{...h.metadata,sourceRef:'other source'}}]}));
 const result=await h.exec(['batch',h.manifest]);a.equal(result.imported,2);a.equal(result.items[1].duplicateObject,true);
 await fs.writeFile(h.manifest,JSON.stringify({files:[{file:'../outside',metadata:h.metadata}]}));
 await a.rejects(h.exec(['batch',h.manifest]),/invalid_intake_manifest/);
 await fs.symlink(h.file,path.join(h.root,'link'));
 await fs.writeFile(h.manifest,JSON.stringify({files:[{file:'link',metadata:h.metadata}]}));
 await a.rejects(h.exec(['batch',h.manifest]),/invalid_intake_manifest/);
});

test('indexed acquisition is a local command requiring explicit copying permission',async t=>{
 const h=await fixture(t),first=await h.exec(['import',h.file,h.meta]);
 await fs.writeFile(h.manifest,JSON.stringify({gitBlobSha:'a'.repeat(40),repository:'Fixture/Repo',ref:'main',path:'x.bin',permissionToCopy:false}));
 await a.rejects(h.exec(['acquire-indexed-asset',first.recordId,h.manifest,h.root]),/invalid_source_selection/);
 a((await h.exec(['--help'])).help.includes('acquire-indexed-asset'));
 a.equal((await h.exec(['list'])).items.length,1);
});
