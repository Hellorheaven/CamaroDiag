"use strict";
// Stage only the desktop client's local module graph and GUI resources.
// Generated key material is written exclusively into the package staging dir.
const fs=require('node:fs'),path=require('node:path');
const {isBuiltin}=require('node:module');
const {seal,configured}=require('./build-content-key.cjs');
const source=__dirname;
const assets=['desktop-chat.html','desktop-chat.js','desktop-chat.css','desktop-community.html','desktop-community.js'];
function collect(entry='knowledge-cli.cjs'){
 const modules=new Set();
 function visit(name){
  if(name==='generated-content-key.cjs'||modules.has(name))return;
  if(!/^[a-z0-9][a-z0-9.-]*\.cjs$/.test(name)||name.endsWith('.test.cjs')||name.startsWith('stage-'))throw Error('invalid_desktop_dependency');
  const code=fs.readFileSync(path.join(source,name),'utf8');modules.add(name);
  for(const match of code.matchAll(/\brequire\(\s*['"]([^'"]+)['"]\s*\)/g)){
   const dependency=match[1];
   if(dependency.startsWith('./'))visit(dependency.slice(2));
   else if(!isBuiltin(dependency))throw Error('unsupported_desktop_dependency');
  }
 }
 visit(entry);return [...modules].sort();
}
function stage(destination,env=process.env){
 const dir=path.resolve(destination);
 if(dir===source||dir.startsWith(source+path.sep))throw Error('invalid_stage_directory');
 fs.mkdirSync(dir,{recursive:true});
 if(fs.readdirSync(dir).length!==0||fs.lstatSync(dir).isSymbolicLink())throw Error('nonempty_stage_directory');
 const material=configured(env);
 try{
  const files=[...collect(),...assets];
  for(const name of new Set(files))fs.copyFileSync(path.join(source,name),path.join(dir,name),fs.constants.COPYFILE_EXCL);
  const wrapped=material?seal(material.id,material.key):null;
  fs.writeFileSync(path.join(dir,'generated-content-key.cjs'),'"use strict";\nmodule.exports='+JSON.stringify(wrapped)+';\n',{flag:'wx'});
  fs.writeFileSync(path.join(dir,'camarodiag-knowledge.cmd'),'@echo off\r\nnode "%~dp0knowledge-cli.cjs" %*\r\n',{flag:'wx'});
  return {files:files.length+2,contentConfigured:!!material};
 }finally{material?.key.fill(0);}
}
if(require.main===module){
 try{
  if(process.argv.length!==3)throw Error('invalid_arguments');
  const result=stage(process.argv[2]);console.log('Knowledge desktop staged: '+result.files+' files; content key configured='+result.contentConfigured);
 }catch{console.error('Knowledge desktop staging failed; check build configuration and runtime dependencies.');process.exitCode=1;}
}
module.exports={stage,collect};
