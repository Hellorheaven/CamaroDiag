"use strict";
const {onCall,HttpsError}=require('firebase-functions/v2/https');
const {defineSecret}=require('firebase-functions/params');
const {getAuth}=require('firebase-admin/auth');
const {createHeadReader,getHead,getReleaseKey}=require('./knowledge-release-policy');
const contentKey=defineSecret('KNOWLEDGE_ENCRYPTION_KEY');
const readHead=createHeadReader();
const options={region:'europe-west1',enforceAppCheck:true,minInstances:0,maxInstances:3,timeoutSeconds:30};
const deps=()=>({getUser:uid=>getAuth().getUser(uid),readHead,nowSeconds:Math.floor(Date.now()/1000)});
async function guarded(fn){try{return await fn();}catch(e){const code=['unauthenticated','permission-denied','invalid-argument','not-found','unavailable'].includes(e?.code)?e.code:e?.code==='auth/user-not-found'?'permission-denied':'unavailable';throw new HttpsError(code,'Knowledge release unavailable.');}}
exports.getKnowledgeHead=onCall(options,request=>guarded(()=>getHead(request,deps())));
exports.getKnowledgeReleaseKey=onCall({...options,secrets:[contentKey]},request=>guarded(()=>getReleaseKey(request,{...deps(),readKey:()=>contentKey.value()})));
