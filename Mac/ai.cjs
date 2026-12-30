// SPDX-License-Identifier: GPL-3.0-only
'use strict';
const {LoginError}=require('./accounts.cjs');
const {randomUUID}=require('node:crypto');
const gemini='https://generativelanguage.googleapis.com/v1beta';
const grok='https://api.grok.com/v1';
const openai='https://api.openai.com/v1';
const service={chatgpt:openai,openai,gemini,google:gemini,grok};
const links={chatgpt:'https://chatgpt.com/settings/usage',openai:'https://platform.openai.com/usage',
 gemini:'https://aistudio.google.com/usage',google:'https://aistudio.google.com/usage',grok:'https://console.x.ai/',
 cloud:'https://console.cloud.google.com/apis/credentials',studioKey:'https://aistudio.google.com/apikey',
 openaiKey:'https://platform.openai.com/api-keys',grokKey:'https://console.x.ai/'};
const googleVoices='Zephyr Puck Charon Kore Fenrir Leda Orus Aoede Callirrhoe Autonoe Enceladus Iapetus Umbriel Algieba Despina Erinome Algenib Rasalgethi Laomedeia Achernar Alnilam Schedar Gacrux Pulcherrima Achird Zubenelgenubi Vindemiatrix Sadachbia Sadaltager Sulafat'.split(' ');
const xVoices='carina zagan helix orion luna iris altair zenith perseus helios lux kepler rigel cosmo celeste ursa sirius lumen castor naksh atlas aurora liora ara eve leo rex sal'.split(' ');
const voices={gemini:googleVoices,google:googleVoices,grok:xVoices};
class AIError extends Error {}
function fail(message='El proveedor no ha devuelto una respuesta completa.'){throw new AIError(message)}
const localDay=d=>[d.getFullYear(),String(d.getMonth()+1).padStart(2,'0'),String(d.getDate()).padStart(2,'0')].join('-');
const count=v=>Number.isSafeInteger(v)&&v>=0?v:0;
const oauth=id=>id==='chatgpt'||id==='google';
function valid(id){if(!Object.hasOwn(service,id))fail('Proveedor desconocido.')}
function tokens(u){
 return count(u?.total_tokens)||count(u?.totalTokenCount)||count(u?.input_tokens)+count(u?.output_tokens);
}
async function bytes(r,max){
 let size=0; const chunks=[];
 if(!r.body||Number(r.headers?.get('content-length'))>max){await r.body?.cancel();fail()}
 for await(const part of r.body){if((size+=part.length)>max)fail();chunks.push(part)}
 return Buffer.concat(chunks);
}
function decode(b){try{return JSON.parse(b.toString('utf8'))}catch{fail()}}
function answer(r){
 const messages=r?.output?.filter(m=>m.type==='message'&&m.phase!=='commentary');
 if(messages?.length!==1)return '';
 return messages[0].content?.filter(p=>p.type==='output_text').map(p=>p.text).join('')||'';
}
function stream(b,observer){
 let fragments='',complete=false,final='';
 for(const block of b.toString('utf8').replace(/\r\n/g,'\n').split('\n\n')){
  const data=block.split('\n').filter(l=>l.startsWith('data:')).map(l=>l.slice(5).trimStart()).join('\n');
  if(!data||data==='[DONE]')continue;
  const e=decode(data);
  if(['error','response.failed','response.incomplete'].includes(e.type))observer.reject(e.response?.error||e.error||e);
  if(e.type==='response.output_text.delta'&&typeof e.delta==='string')fragments+=e.delta;
  if(e.type==='response.completed'){
   if(e.response?.status&&e.response.status!=='completed')fail();
   complete=true; final=answer(e.response);observer.usage(e.response?.usage);
  }
 }
 if(!complete||!(final||fragments))fail();
 return final||fragments;
}
function headerStats(headers){
 const result={};
 for(const unit of ['requests','tokens']){
  const val=k=>headers.get('x-ratelimit-'+k+'-'+unit);
  const remaining=val('remaining'),limit=val('limit'),reset=val('reset');
  if(/^\d{1,15}$/.test(remaining))result[unit]={remaining:Number(remaining),
   limit:/^\d{1,15}$/.test(limit)?Number(limit):null,
   reset:/^[a-zA-Z0-9:. +\-]{1,36}$/.test(reset)?reset:''};
 }
 return result;
}
// El presupuesto de Ondia y las cifras remotas tienen ámbitos distintos.
// El modo automático usa el margen más estrecho, nunca deduce el tipo de plan.
function variety(requested,r={},today={},now=Date.now()){
 if(['save','balanced','fresh'].includes(requested))return requested;
 const margins=[];
 if(r.blocked||r.retryAt>now)return 'save';
 if(r.cap>0)margins.push({limit:r.cap,remaining:r.cap-count(today.script)-count(today.voice)});
 const last=r.limits?.requests;
 if(last&&r.last<=now&&now-r.last<=60000)margins.push(last);
 if(margins.some(v=>v.remaining<=2||v.remaining<=v.limit*.2))return 'save';
 if(margins.length&&margins.every(v=>v.limit>0&&v.remaining>v.limit*.6))return 'fresh';
 return 'balanced';
}
function createAI({accounts,read,save}){
 const history=read('api-usage.json',{})||{};
 const revisions={};let models=[];
 function row(id){
  valid(id);
  const r=history[id]??={days:{},cap:0};
  r.days??={};return r;
 }
 function persist(){save('api-usage.json',history)}
 function today(r){
  const day=localDay(new Date());
  return r.days[day]??={script:0,voice:0,errors:0,tokens:0,reported:0,limited:0};
 }
 function summary(){
  const view={};
  for(const id of Object.keys(service)){
   const r=row(id),d=today(r),week={script:0,voice:0,errors:0,tokens:0,reported:0,limited:0};
   for(let i=0;i<7;i++){
    const date=new Date();date.setDate(date.getDate()-i);
    for(const k of Object.keys(week))week[k]+=count(r.days[localDay(date)]?.[k]);
   }
   view[id]={...oauth(id)?accounts.summary(id):{},today:{...d},week,cap:count(r.cap),limits:r.limits||{},last:r.last||0,
    checked:r.checked||0,blocked:r.blocked||'',retryAt:r.retryAt||0,status:r.status||0,
    ...id==='chatgpt'?{models,model:r.model||''}:{}};
  }
  return view;
 }
 function changed(id){
  const r=row(id); if(id==='chatgpt'){models=[];delete r.model}
  revisions[id]=randomUUID();Object.assign(r,{limits:{},checked:0,blocked:'',retryAt:0,last:0,status:0});persist();
 }
 function keys(original){
  const k={...original,ai:api};
  for(const id of ['chatgpt','google'])k[id]=accounts.summary(id).connected?(revisions[id]??=randomUUID()):'';
  return k;
 }
 function setCap(id,v){
  if(v!==count(v)||v>99999)fail('El límite diario admite de 0 a 99.999 solicitudes.');
  row(id).cap=v;persist();
 }
 function setModel(value){
  if(!models.some(m=>m.id===value))fail('Vuelve a consultar los modelos.');
  row('chatgpt').model=value;revisions.chatgpt=randomUUID();persist();
 }
 function resume(id){
  const r=row(id);
  if(r.retryAt>Date.now())fail('Espera al siguiente intento indicado por el proveedor.');
  r.blocked='';r.retryAt=0;persist();
 }
 async function measure(id,kind,fn){
  const r=row(id),d=today(r),revision=revisions[id]??=randomUUID();
  const current=()=>revision===revisions[id];
  const generation=kind!=='check';
  if(r.retryAt>Date.now())fail('Límite del proveedor. Consulta «Cuentas y uso».');
  if(generation&&r.blocked)fail('Servicio en pausa. Consulta «Cuentas y uso».');
  if(generation&&r.cap&&d.script+d.voice>=r.cap)fail('Has alcanzado el límite diario de Ondia.');
  if(generation)d[kind]++;
  for(const key of Object.keys(r.days).sort().slice(0,-8))delete r.days[key];
  persist();
  let status=0,limited=false;
  const observer={
   response(res){
    if(!current())return;
    status=res.status;r.status=status;r.last=Date.now();
    if(res.headers?.get){
     r.limits=headerStats(res.headers);
     const retry=res.headers.get('retry-after');
     if(retry&&[429,503].includes(status)){
      const until=/^\d+$/.test(retry)?Date.now()+Number(retry)*1000:Date.parse(retry);
      if(Number.isFinite(until)&&until>Date.now()&&until<8640000000000000)r.retryAt=until;
     }
    }
    if(status===429){limited=true;d.limited++}
    if(status===401||status===403)r.checked=0;
   },
   usage(u){if(u&&generation){d.tokens+=tokens(u);d.reported++}},
   rates(list){
    if(!current()||!Array.isArray(list))return;
    r.limits={};r.last=Date.now();r.status=0;
    for(const x of list)if(['tokens','requests'].includes(x.name)&&Number.isFinite(x.remaining))
     r.limits[x.name]={remaining:x.remaining,limit:count(x.limit),reset:count(x.reset_seconds)?x.reset_seconds+'s':''};
   },
   reject(error){
    const code=error?.code||error?.type;
    if(id==='chatgpt'&&['subscription_sharing_usage_limit_exceeded','subscription_sharing_user_not_eligible','subscription_sharing_invalid_user'].includes(code)){
     if(current())r.blocked='Comprueba tu plan de ChatGPT antes de reanudar.';
     if(!limited)d.limited++;
     fail('ChatGPT no permite usar el plan ahora. Revisa «Cuentas y uso».');
    }
    if(status===503||code==='subscription_sharing_usage_unavailable'){
     if(current()&&!(r.retryAt>Date.now()))r.retryAt=Date.now()+60000;
     fail('El proveedor no está disponible. Se ha pausado la conexión un minuto.');
    }
    if(status===429||code==='rate_limit_exceeded'){
     if(!limited)d.limited++;
     if(current()&&!(r.retryAt>Date.now()))r.retryAt=Date.now()+60000;
     fail('Límite de solicitudes alcanzado. Vuelve a intentarlo más tarde.');
    }
    if(status===401||status===403)fail('Acceso denegado. Revisa las credenciales y los permisos del servicio.');
    fail(status>=400?'El proveedor ha rechazado la petición ('+status+').':undefined);
   }
  };
  try{
   const output=await fn(observer);
   if(!current())fail('Ha cambiado la cuenta.');
   r.checked=Date.now();return output;
  }catch(e){if(generation)d.errors++;throw e}
  finally{persist()}
 }
 async function request(id,k,stage,path,body,signal,{binary=false,sse=false,limit=2000000}={}){
  valid(id);signal.throwIfAborted();
  const login=oauth(id);
  if(!k[id]||(login&&k[id]!==revisions[id]))fail('Conecta el servicio en Mi DJ → Cuentas y uso.');
  const stop=login?AbortSignal.any([signal,accounts.signal(id)]):signal;
  const auth=login?await accounts.headers(id):id==='gemini'?{'x-goog-api-key':k[id]}:{Authorization:'Bearer '+k[id]};
  stop.throwIfAborted();
  return measure(id,stage,async obs=>{
   const r=await fetch(service[id]+path,{method:body?'POST':'GET',signal:stop,redirect:'error',cache:'no-store',
    headers:{...auth,Accept:binary?'audio/*':sse?'text/event-stream':'application/json',...(body?{'Content-Type':'application/json'}:{})},
    body:body?JSON.stringify(body):undefined});
   obs.response(r);
   if(!r.ok){let error;try{error=decode(await bytes(r,65536)).error}catch{}obs.reject(error)}
   const b=await bytes(r,limit);
   if(binary)return b;
   if(sse)return stream(b,obs);
   const v=decode(b);if(v.error)obs.reject(v.error);obs.usage(v.usage||v.usageMetadata);return v;
  });
 }
 async function check(id,k,signal=AbortSignal.timeout(20000)){
  const r=await request(id,k,'check','/models',null,signal);
  if(!Array.isArray(r.models||r.data))fail();
  if(id==='chatgpt'){
   models=r.models.filter(m=>m?.visibility==='list'&&/^[\w.:\-]{1,160}$/.test(m.slug)).map(m=>({id:m.slug,name:String(m.display_name||m.slug).slice(0,128)}));
   if(!models.length)fail('ChatGPT no ofrece modelos para esta cuenta.');
   const s=row(id);if(!models.some(m=>m.id===s.model))s.model=models[0].id;
   persist();
  }
 }
 async function text(id,k,instructions,input,signal,shape){
  if(shape)instructions+='\nResponde exclusivamente con JSON sin Markdown. Sigue este esquema JSON. '+JSON.stringify(shape.schema);
  if(id==='chatgpt'){
   if(!models.length)await check(id,k,signal);
   return request(id,k,'script','/responses',{model:row(id).model,stream:true,store:false,instructions,input:[{role:'user',content:input}]},signal,{sse:true});
  }
  if(id==='grok'){
   const r=await request(id,k,'script','/responses',{model:'grok-4.7',store:false,input:[{role:'system',content:instructions},{role:'user',content:input}]},signal);
   if(r.status!=='completed'||!answer(r))fail();
   return answer(r);
  }
  if(id!=='google'&&id!=='gemini')fail();
  const r=await request(id,k,'script','/interactions',{
   model:'gemini-3.8-flash',store:false,system_instruction:instructions,input},signal);
  const value=r.steps?.findLast(s=>s.type==='model_output')?.content?.filter(p=>p.type==='text').map(p=>p.text).join('');
  if(!value||r.status&&r.status!=='completed')fail();return value;
 }
 async function voice(id,k,script,name,speed,signal){
  if(!voices[id]?.includes(name))fail('Elige una voz de este proveedor.');
  if(id==='grok')return request(id,k,'voice','/tts',{text:script,voice_id:name,language:'es-ES',speed},signal,{binary:true,limit:10000000});
  const body={model:'gemini-3.8-flash-tts',store:false,
   input:[{type:'user_input',content:[{type:'text',text:script,annotations:[{type:'speech_metadata',style:'Español de España, voz radiofónica natural y cercana. Lee solo el texto.'}]}]}],
   response_format:{type:'audio'},generation_config:{speech_config:[{voice:name}]}};
  const r=await request(id,k,'voice','/interactions',body,signal,{limit:16000000});
  const part=r.steps?.findLast(s=>s.type==='model_output')?.content?.find(c=>c.type==='audio');
  if(!part?.data)fail();
  return Buffer.from(part.data,'base64');
 }
 function mode(id,preference){
  if(!Object.hasOwn(service,id))return variety(preference);
  const r=row(id);return variety(preference,r,today(r));
 }
 const api={summary,mode,keys,changed,setCap,setModel,check,resume,measure,text,voice};
 return api;
}
module.exports={createAI,variety,voices,links,AIError,LoginError,stream};
