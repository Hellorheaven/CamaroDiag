"use strict";
const test=require('node:test'),a=require('node:assert/strict'),z=require('node:zlib');
const {importHistoricalArchive}=require('./research-archive-intake.cjs');
function member(name,body,type='0'){
 const bytes=Buffer.from(body),h=Buffer.alloc(512);
 h.write(name);h.write('0000600',100);h.write(bytes.length.toString(8).padStart(11,'0')+'\0',124);h.write('        ',148);h.write(type,156);h.write('ustar\0',257);
 const sum=h.reduce((n,x)=>n+x,0);h.write(sum.toString(8).padStart(6,'0')+'\0 ',148);
 return Buffer.concat([h,bytes,Buffer.alloc((512-bytes.length%512)%512)]);
}
const archive=(...m)=>z.gzipSync(Buffer.concat([...m,Buffer.alloc(1024)]));
test('historical archive preserves per-file provenance and imports no filesystem paths',async()=>{
 const rows=[],store={importBytes:async(bytes,meta)=>{rows.push({text:bytes.toString(),meta});return {duplicateObject:false};}};
 const result=await importHistoricalArchive(store,archive(member('knowledge/research/upstream/obdex/dtc/P0/part.jsonl','{}'),member('knowledge/research/README.md','Fixture')));
 a.equal(result.imported,2);a.equal(rows[0].meta.kindHint,'dtc');a.equal(rows[1].meta.origin,'manual_review');
 a.equal(rows[0].text,'{}');a.equal(rows[1].text,'Fixture');
});
test('all members are validated before any import; traversal, links, duplicate paths and malformed tar fail closed',async()=>{
 let count=0;const store={importBytes:async()=>{count++;return {};}},good=member('knowledge/research/a.json','{}');
 for(const bad of [
  archive(good,member('knowledge/research/../private','x')),
  archive(good,member('knowledge/research/link','','2')),
  archive(good,good),
  z.gzipSync(Buffer.concat([good,Buffer.alloc(512)])),
  Buffer.from('not gzip')
 ])await a.rejects(importHistoricalArchive(store,bad));
 a.equal(count,0);
});
