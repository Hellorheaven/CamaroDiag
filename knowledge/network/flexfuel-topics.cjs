"use strict";
// Closed documentary topic vocabulary, identical to the Android fuel search.
// The caller supplies normalized prose, never an observed PID or ECU command.
const topics=new Set(['flexfuel',...['03','04','05','06','07','08','09','0c','51','52'].map(x=>'pid:01:'+x)]);
function questionTopics(q){
 const selected=new Set();
 const add=(...items)=>items.forEach(x=>selected.add(x));
 if(/\b(flex ?fuel|e85|ethanol|bioethanol)\b/.test(q))add('flexfuel','pid:01:51','pid:01:52');
 if(/\b(stft|ltft|fuel trims?|corrections? (d injection|de carburant|carburant))\b/.test(q))add('pid:01:06','pid:01:07','pid:01:08','pid:01:09');
 for(const m of q.matchAll(/\bpid (?:01 ?|0x)?(03|04|05|06|07|08|09|0c|51|52)\b/g))add('pid:01:'+m[1]);
 if(selected.size){
  if(/\b(rpm|regime moteur|engine speed)\b/.test(q))add('pid:01:0c');
  if(/\b(coolant|liquide de refroidissement)\b/.test(q))add('pid:01:05');
  if(/\b(engine load|charge moteur)\b/.test(q))add('pid:01:04');
  if(/\b(closed loop|open loop|boucle ouverte|boucle fermee)\b/.test(q))add('pid:01:03');
 }
 return [...selected];
}
function validTopics(value){return Array.isArray(value)&&value.length>0&&value.length<=topics.size&&new Set(value).size===value.length&&value.every(x=>topics.has(x));}
module.exports={questionTopics,validTopics};
