"use strict";
// Build helper only. Never copied to an application package. Both native
// targets consume exactly the existing AES-GCM build envelope.
const fs=require('node:fs'),path=require('node:path');
const {seal,configured}=require('./build-content-key.cjs');
function render(platform,wrapped){
 const id=wrapped?.id??'',wrap=wrapped?.wrap??'',envelope=wrapped?.envelope??'';
 if(platform==='windows')return '// Generated during compilation. Do not commit.\nnamespace CamaroDiag.J2534Bridge;\ninternal static partial class KnowledgeBuildKey {\n    internal const string Id="'+id+'";\n    internal const string Wrap="'+wrap+'";\n    internal const string Envelope="'+envelope+'";\n}\n';
 if(platform==='linux')return '// Generated during compilation. Do not commit.\n#pragma once\n#include <string_view>\nnamespace cd::knowledge::build_key {\ninline constexpr std::string_view id="'+id+'", wrap="'+wrap+'", envelope="'+envelope+'";\n}\n';
 throw Error('invalid_native_target');
}
function generate(platform,file,env=process.env){
 const material=configured(env);
 try{
  const result=render(platform,material?seal(material.id,material.key):null);
  const target=path.resolve(file);
  const expected=platform==='windows'?'KnowledgeBuildKey.g.cs':'knowledge_build_key.generated.hpp';
  if(path.basename(target)!==expected)throw Error('invalid_generated_filename');
  fs.mkdirSync(path.dirname(target),{recursive:true});
  fs.writeFileSync(target,result,{flag:'wx'});
  return {configured:!!material};
 }finally{material?.key.fill(0);}
}
if(require.main===module){
 try{
  if(process.argv.length!==4)throw Error('invalid_arguments');
  const r=generate(process.argv[2],process.argv[3]);
  console.log('Native Knowledge build envelope configured='+r.configured);
 }catch{console.error('Native Knowledge build configuration invalid.');process.exitCode=1;}
}
module.exports={generate,render};
