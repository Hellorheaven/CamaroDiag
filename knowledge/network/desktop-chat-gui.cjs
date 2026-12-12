"use strict";
// Local browser interface; never starts unless the authorized CLI host asks.
// The server accepts no model/vehicle/file/key selection from the browser.
const http=require('node:http'),crypto=require('node:crypto'),fs=require('node:fs/promises'),path=require('node:path');
const {renderAnswer}=require('./knowledge-chat-console.cjs');
const MAX_BODY=4096,MAX_RESULT=256*1024;
const exact=(x,keys)=>x&&Object.getPrototypeOf(x)===Object.prototype&&Object.keys(x).sort().join(',')===keys.slice().sort().join(',');
const fail=code=>{throw Object.assign(Error(code),{code});};
async function readBody(req){
 const n=req.headers['content-length'];
 if(req.headers['content-type']!=='application/json'||typeof n!=='string'||!/^[0-9]{1,4}$/.test(n)||Number(n)<2||Number(n)>MAX_BODY||req.headers['transfer-encoding'])fail('invalid_request');
 const bytes=Buffer.alloc(Number(n));let offset=0;
 try{
  for await(const chunk of req){if(!Buffer.isBuffer(chunk)||chunk.length>bytes.length-offset)fail('invalid_request');chunk.copy(bytes,offset);offset+=chunk.length;}
  if(offset!==bytes.length)fail('invalid_request');
  const data=JSON.parse(new TextDecoder('utf-8',{fatal:true}).decode(bytes));
  if(!data||Object.getPrototypeOf(data)!==Object.prototype)fail('invalid_request');
  return data;
 }finally{bytes.fill(0);}
}
const headers=Object.freeze({
 'Cache-Control':'no-store, max-age=0','Pragma':'no-cache','X-Content-Type-Options':'nosniff',
 'X-Frame-Options':'DENY','Referrer-Policy':'no-referrer',
 'Content-Security-Policy':"default-src 'none'; script-src 'self'; style-src 'self'; connect-src 'self'; frame-ancestors 'none'; base-uri 'none'; form-action 'none'",
 'Cross-Origin-Resource-Policy':'same-origin','Cross-Origin-Opener-Policy':'same-origin',
 'Permissions-Policy':'camera=(), microphone=(), geolocation=(), usb=()'
});
function reply(res,status,type,body){
 if(res.destroyed||res.headersSent)return;
 const b=Buffer.isBuffer(body)?body:Buffer.from(body);
 res.writeHead(status,{...headers,'Content-Type':type,'Content-Length':String(b.length),'Connection':'close'});res.end(b);
}
function json(res,status,data){
 const b=Buffer.from(JSON.stringify(data));
 if(b.length>MAX_RESULT)return reply(res,503,'application/json; charset=utf-8','{"error":"result_too_large"}');
 reply(res,status,'application/json; charset=utf-8',b);
}
async function startChatGui({chat,language,sequence,scopeLabel,modelConfigured=false,rankingMode='local',rankingCloud=false,assertCurrent=async()=>{},idleMs=15*60*1000}){
 if(!chat||!['ask','reset','close'].every(k=>typeof chat[k]==='function')||!['fr','en'].includes(language)||
   !Number.isSafeInteger(sequence)||sequence<1||typeof scopeLabel!=='string'||scopeLabel.length>300||
   !['local','auto','crosscheck'].includes(rankingMode)||typeof rankingCloud!=='boolean'||rankingMode==='local'&&rankingCloud||rankingMode==='crosscheck'&&!rankingCloud||typeof assertCurrent!=='function'||!Number.isSafeInteger(idleMs)||idleMs<1000||idleMs>60*60*1000)fail('invalid_gui_config');
 const staticFiles=new Map();
 for(const [route,name,type] of [['/','desktop-chat.html','text/html; charset=utf-8'],['/app.js','desktop-chat.js','text/javascript; charset=utf-8'],['/app.css','desktop-chat.css','text/css; charset=utf-8']]){
  const data=await fs.readFile(path.join(__dirname,name));if(data.length>65536)fail('invalid_gui_assets');staticFiles.set(route,{type,data});
 }
 const token=crypto.randomBytes(32).toString('base64url'),tokenBytes=Buffer.from(token);
 let host,origin,closed=false,busy=false,timer,settled,started=false;
 const done=new Promise(resolve=>{settled=resolve;});
 function close(){
  if(closed)return;closed=true;clearTimeout(timer);tokenBytes.fill(0);
  chat.close();
  if(started){server.close(()=>settled());server.closeAllConnections();}
  else settled();
 }
 function touch(){clearTimeout(timer);timer=setTimeout(close,idleMs);timer.unref();}
 function authorized(req){
  const supplied=req.headers.authorization;
  if(typeof supplied!=='string'||!/^Bearer [A-Za-z0-9_-]{43}$/.test(supplied))return false;
  const bytes=Buffer.from(supplied.slice(7));try{return crypto.timingSafeEqual(bytes,tokenBytes);}finally{bytes.fill(0);}
 }
 const server=http.createServer({maxHeaderSize:8192,requestTimeout:10000,headersTimeout:5000},async(req,res)=>{
  try{
   if(closed||req.socket.remoteAddress!=='127.0.0.1'||req.headers.host!==host){req.resume();return json(res,403,{error:'forbidden'});}
   if(req.method==='GET'&&staticFiles.has(req.url)){
    if(req.headers['sec-fetch-site']==='cross-site'){req.resume();return json(res,403,{error:'forbidden'});}
    req.resume();const r=staticFiles.get(req.url);return reply(res,200,r.type,r.data);
   }
   if(req.method!=='POST'||!['/api/status','/api/ask','/api/reset','/api/close'].includes(req.url)){req.resume();return json(res,404,{error:'not_found'});}
   if(req.headers.origin!==origin||req.headers['sec-fetch-site']&&req.headers['sec-fetch-site']!=='same-origin'||!authorized(req)){
    req.resume();return json(res,403,{error:'forbidden'});
   }
   const data=await readBody(req);
   if(req.url==='/api/ask'?!exact(data,['question'])||typeof data.question!=='string'||data.question.length>512:!exact(data,[]))fail('invalid_request');
   touch();
   if(req.url==='/api/close'){
    res.once('finish',()=>setImmediate(close));json(res,200,{closed:true});return;
   }
   if(busy)return json(res,409,{error:'busy'});
   busy=true;
   try{
    try{await assertCurrent();}catch{fail('context_changed');}if(closed)fail('session_closed');
    if(req.url==='/api/status')return json(res,200,{language,sequence,scopeLabel,modelConfigured:!!modelConfigured,rankingMode,rankingCloud,maxTurns:16});
    if(req.url==='/api/reset'){chat.reset();return json(res,200,{reset:true});}
    const answer=await chat.ask(data.question);
    await assertCurrent();if(closed)fail('session_closed');
    const text=renderAnswer(answer,language);
    // Browser receives only a safe plain-text projection and bounded turn
    // metadata; no model inputs, keys, host paths or command parameters.
    return json(res,200,{text:text.length>120000?text.slice(0,120000)+'\n[truncated]':text,turn:answer.turn,executionAuthorized:false,publicationAuthorized:false});
   }catch(e){
    if(e?.code==='session_closed'||e?.code==='context_changed'||e?.code==='chat_invalidated'){res.once('finish',()=>setImmediate(close));json(res,409,{error:'context_changed'});return;}
    if(e?.code==='chat_limit')return json(res,409,{error:'chat_limit'});
    if(e?.code==='chat_busy')return json(res,409,{error:'busy'});
    return json(res,400,{error:'question_unavailable'});
   }finally{busy=false;}
  }catch{req.resume();json(res,400,{error:'invalid_request'});}
 });
 server.maxConnections=8;server.keepAliveTimeout=1000;server.maxRequestsPerSocket=1;
 server.on('clientError',(_,socket)=>socket.destroy());
 try{
  await assertCurrent();
  await new Promise((resolve,reject)=>{server.once('error',reject);server.listen(0,'127.0.0.1',()=>{server.removeListener('error',reject);resolve();});});
  started=true;host='127.0.0.1:'+server.address().port;origin='http://'+host;
  server.on('error',close);touch();
  return Object.freeze({url:origin+'/#'+token,close,done});
 }catch(e){close();throw e;}
}
module.exports={startChatGui};
