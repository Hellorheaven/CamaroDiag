"use strict";
const test=require('node:test'),assert=require('node:assert/strict');
const {Readable,Writable}=require('node:stream');
const {runChatConsole,renderAnswer}=require('./knowledge-chat-console.cjs');
test('interactive chat dispatches questions one at a time, resets and closes without logging raw prompts',async()=>{
 const calls=[];let out='',log='';
 const chat={ask:async q=>{calls.push(q);return {message:'local answer',checks:['verify_vehicle_scope']};},reset(){calls.push('reset');},close(){calls.push('close');}};
 const input=Readable.from(['P0300\n','/reset\n','P0301\n','/quit\n','ignored\n']);
 const output=new Writable({write(c,e,cb){out+=c.toString();cb();}});
 const diagnostics=new Writable({write(c,e,cb){log+=c.toString();cb();}});
 await runChatConsole({chat,language:'en',input,output,diagnostics});
 assert.deepEqual(calls,['P0300','reset','P0301','close']);
 assert(out.includes('Session reset'));assert(out.includes('Verify vehicle scope'));
 assert(!out.includes('P0300'));assert(!log.includes('P0301'));
});
test('terminal output cannot execute escape sequences and model drafts remain explicitly labelled',()=>{
 const text=renderAnswer({message:'hello\u001b[31m',modelDraft:{claims:[{text:'draft',recordIds:['fixture']}]},sources:[{id:'src',url:'https://example.invalid'}]},'en');
 assert(!text.includes('\u001b'));assert(text.includes('Unverified model draft'));assert(text.includes('[fixture]'));
});
