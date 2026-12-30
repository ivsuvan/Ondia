// SPDX-License-Identifier: GPL-3.0-only
'use strict';
const {test}=require('node:test');
const assert=require('node:assert/strict');
const crypto=require('node:crypto');
const {attempt,callbackResult,identity,accept,sessions}=require('../accounts.cjs');
const {createAI,variety,voices}=require('../ai.cjs');
const speech=require('../speech.cjs');
const signal=new AbortController().signal;
const scope='openid email chatgpt.tokens.use.direct';
const apiKeys={gemini:'solo-pruebas-google',grok:'solo-pruebas-grok'};
const mock=()=>({summary:id=>({connected:true}),headers:async id=>({Authorization:'Bearer acceso-'+id}),signal:()=>signal});
function store(accounts=mock()){
 const files={};
 const io={read:(name,otherwise)=>files[name]||otherwise,save:(name,value)=>files[name]=structuredClone(value)};
 const ai=createAI({accounts,...io});return {ai,k:ai.keys(apiKeys),files,...io};
}
function fake(t,fn){
 const calls=[];
 t.mock.method(global,'fetch',async (url,init)=>{
  const call={url,headers:init.headers,body:typeof init.body==='string'?JSON.parse(init.body):init.body};
  calls.push(call);return fn(call,calls.length);
 });
 t.after(()=>speech.clearCache());return calls;
}
const evt=e=>'data: '+JSON.stringify(e)+'\r\n\r\n';
const sse=text=>new Response(evt({type:'response.output_text.delta',delta:text})+
 evt({type:'response.completed',response:{status:'completed',usage:{total_tokens:51}}})+'data: [DONE]\n\n');
test('PKCE independiente, cliente asignado y rechazo de respuestas no vinculadas',()=>{
 const first=attempt('chatgpt',{host:'urn:uuid:'+crypto.randomUUID()},'http://127.0.0.1:4699/auth/callback');
 const query=new URL(first.url).searchParams;
 assert.equal(query.get('client_id'),'dynamic_agent_client');
 assert.equal(query.get('code_challenge'),crypto.createHash('sha256').update(first.verifier).digest('base64url'));
 assert.equal(query.get('agent_name_hint'),'Ondia');
 assert.notEqual(first.nonce,first.state);
 const q=new URLSearchParams({client_id:'issued',state:first.state,code:'example'});
 assert.equal(callbackResult('chatgpt',first,{},q).form.client_id,'issued');
 for(const field of ['code','state','client_id']){const extra=new URLSearchParams(q);extra.append(field,'duplicado');assert.throws(()=>callbackResult('chatgpt',first,{},extra))}
 assert.throws(()=>callbackResult('chatgpt',first,{client:'other'},q));
 q.set('state','alterado');assert.throws(()=>callbackResult('chatgpt',first,{},q));
 const google=new URL(attempt('google',{client:'cliente'},first.callback).url);
 assert.equal(google.hostname,'accounts.google.com');
 assert.equal(google.searchParams.get('access_type'),'offline');
});
test('Inicio en navegador, firma de identidad, permisos, renovación única y cierre de sesión',async t=>{
 const {publicKey,privateKey}=crypto.generateKeyPairSync('rsa',{modulusLength:2048});
 const jwk={...publicKey.export({format:'jwk'}),kid:'k',alg:'RS256'};
 const pack=o=>Buffer.from(JSON.stringify(o)).toString('base64url');
 const jwt=nonce=>{
  const parts=pack({kid:'k',alg:'RS256'})+'.'+pack({iss:'https://auth.openai.com',aud:'cliente',sub:'perfil',nonce,exp:Date.now()/1000+120});
  return parts+'.'+crypto.sign('RSA-SHA256',Buffer.from(parts),privateKey).toString('base64url');
 };
 const net=global.fetch;
 let nonce='',refresh=0,revocations=0;
 fake(t,({url,body})=>{
  if(url.endsWith('/jwks.json'))return Response.json({keys:[jwk]});
  if(url.endsWith('/revoke')){revocations++;return new Response(null,{status:204})}
  assert.ok(url.endsWith('/oauth/token'));
  if(body.get('grant_type')==='refresh_token'){
   refresh++;
   return Response.json({access_token:'renovado',refresh_token:'renueva',expires_in:3600,scope});
  }
  assert.equal(body.get('client_id'),'cliente');
  return Response.json({access_token:'acceso',refresh_token:'renueva',expires_in:10,id_token:jwt(nonce),scope});
 });
 await assert.rejects(identity('chatgpt',jwt('uno'),'cliente','otro',signal));
 await assert.rejects(identity('chatgpt',jwt('uno'),'incorrecto','uno',signal));
 const denied=await accept('chatgpt',{client:'cliente'},{access_token:'acceso',scope:'openid',expires_in:3600,id_token:jwt('uno')},'uno',signal);
 assert.ok(denied.denied&&!denied.access);
 const {read,save}=store();
 const accounts=sessions({read,save,seal:async v=>JSON.stringify(v),unseal:async v=>JSON.parse(v),open:async url=>{
  const q=new URL(url).searchParams;nonce=q.get('nonce');
  const callback=new URL(q.get('redirect_uri'));
  assert.equal(callback.hostname,'127.0.0.1');
  callback.search=new URLSearchParams({state:q.get('state'),code:'ejemplo',client_id:'cliente'});
  const response=await net(callback);assert.equal(response.status,200);await response.text();
 }});
 await accounts.load();
 await accounts.start('chatgpt');assert.equal(accounts.summary('chatgpt').connected,true);
 const auth=await Promise.all([accounts.headers('chatgpt'),accounts.headers('chatgpt')]);
 assert.equal(auth[0].Authorization,'Bearer renovado');assert.equal(refresh,1);
 assert.ok(!JSON.stringify(accounts.summary('chatgpt')).includes('renovado'));
 const stop=accounts.signal('chatgpt');
 await accounts.logout('chatgpt');assert.equal(revocations,1);assert.ok(stop.aborted);
 await assert.rejects(accounts.headers('chatgpt'));
});
test('Plan de ChatGPT separado, modelos autorizados, petición SSE sin campos ajenos',async t=>{
 const {ai,k,files}=store();
 const calls=fake(t,({url})=>url.endsWith('models')?Response.json({models:[
  {visibility:'hidden',slug:'interno'},{visibility:'list',slug:'permitido',display_name:'Primero'}]}):sse('Guion de prueba'));
 const text=await ai.text('chatgpt',k,'Pautas','Contenido privado',signal);
 assert.equal(text,'Guion de prueba');assert.equal(calls.length,2);
 assert.deepEqual(calls[1].body,{model:'permitido',stream:true,store:false,instructions:'Pautas',input:[{role:'user',content:'Contenido privado'}]});
 assert.equal(calls[1].headers.Authorization,'Bearer acceso-chatgpt');
 assert.equal(ai.summary().chatgpt.today.tokens,51);
 assert.equal(ai.summary().chatgpt.today.script,1);
 assert.doesNotMatch(JSON.stringify(files),/Contenido privado|acceso-chatgpt|Guion de prueba/);
 assert.throws(()=>ai.setModel('interno'));
 ai.changed('chatgpt');await assert.rejects(ai.text('chatgpt',k,'X','Y',signal));
 assert.equal(calls.length,2);
});
test('Un stream truncado no se locuta y un límite del plan impide nuevas solicitudes',async t=>{
 const {ai,k}=store();
 const calls=fake(t,(_,n)=>n===1?Response.json({models:[{visibility:'list',slug:'m'}]}):
  n===2?new Response(evt({type:'response.output_text.delta',delta:'fragmento'})):
  new Response(evt({type:'response.failed',response:{error:{code:'subscription_sharing_usage_limit_exceeded'}}})));
 const ask=()=>ai.text('chatgpt',k,'p','t',signal);
 await assert.rejects(ask,/completa/);await assert.rejects(ask,/plan/);await assert.rejects(ask,/pausa/);
 assert.equal(calls.length,3);assert.equal(ai.summary().chatgpt.today.limited,1);
 ai.resume('chatgpt');assert.equal(ai.summary().chatgpt.blocked,'');
});
test('Límites locales, Retry-After y contadores independientes de cuota',async t=>{
 const {ai,k,read,save}=store();
 const calls=fake(t,()=>Response.json({error:{message:'no mostrar'}},{status:429,
  headers:{'retry-after':'120','x-ratelimit-remaining-requests':'0','x-ratelimit-limit-requests':'40'}}));
 ai.setCap('grok',2);
 await assert.rejects(ai.text('grok',k,'p','t',signal),/Límite/);
 await assert.rejects(ai.text('grok',k,'p','t',signal),/Límite/);
 assert.throws(()=>ai.resume('grok'));
 assert.equal(calls.length,1);
 const result=createAI({accounts:mock(),read,save}).summary().grok;
 assert.equal(result.cap,2);assert.equal(result.today.script,1);assert.equal(result.week.errors,1);
 assert.equal(result.limits.requests.remaining,0);assert.equal(result.limits.requests.limit,40);
 ai.setCap('gemini',1);await ai.measure('gemini','voice',async()=>{});
 await assert.rejects(ai.measure('gemini','script',async()=>assert.fail()),/diario/);
});
test('Voces seleccionadas en Gemini, Google Cloud y Grok. Sin compartir las credenciales',async t=>{
 const {ai,k}=store();
 assert.equal(new Set(voices.gemini).size,30);assert.equal(new Set(voices.grok).size,28);
 const wave=Buffer.alloc(5000);wave.write('RIFF');wave.write('WAVE',8);
 const mp3=Buffer.alloc(5000);mp3.set([255,251,144,0]);
 const calls=fake(t,({url})=>url.endsWith('/tts')?new Response(mp3):
  Response.json({steps:[{type:'model_output',content:[{type:'audio',data:wave.toString('base64')}]}]}));
 for(const [engine,voice] of [['google','Puck'],['gemini','Charon'],['grok','rex']]){
  const audio=await speech.render({keys:k,script:'Hoy en la radio.',options:{engine,voice,soul:'No enviar mi perfil.'}});
  assert.equal(audio.mime,engine==='grok'?'audio/mpeg':'audio/wav');
 }
 assert.equal(calls[0].headers.Authorization,'Bearer acceso-google');
 assert.equal(calls[1].headers['x-goog-api-key'],apiKeys.gemini);
 assert.equal(calls[1].body.generation_config.speech_config[0].voice,'Charon');
 assert.equal(calls[2].body.voice_id,'rex');assert.equal(calls[2].body.language,'es-ES');
 assert.equal(ai.summary().gemini.today.voice,1);
 assert.ok(!JSON.stringify(calls).includes('No enviar mi perfil'));
 await assert.rejects(ai.voice('grok',k,'texto','Kore',1,signal));
});
test('Variedad en los umbrales, con límites simultáneos y sin datos',()=>{
 assert.equal(variety('auto'),'balanced');
 for(const [used,value] of [[1,'fresh'],[40,'balanced'],[79,'balanced'],[80,'save']])
  assert.equal(variety('auto',{cap:100},{script:used}),value);
 assert.equal(variety('auto',{cap:3},{voice:1}),'save');
 assert.equal(variety('auto',{cap:100,limits:{requests:{remaining:1,limit:10}},last:Date.now()}),'save');
 assert.equal(variety('fresh',{cap:2}),'fresh');
});
test('La caché solo usa el contexto compatible, nunca el último texto ni una cuenta diferente',async t=>{
 const {ai,k}=store();
 const lines=['Vuelve el grupo Azul con Brisa.','Ahora suena Brisa de Azul.','Azul presenta su canción Brisa.','Esto es Brisa, del grupo Azul.'];
 const calls=fake(t,(_,n)=>Response.json({status:'completed',steps:[{type:'model_output',content:[{type:'text',text:lines[n-1]}]}]}));
 const ask=(scriptVariety,recent=[],keys=k)=>speech.writeWithSource({track:{id:'dos',title:'Brisa',artist:'Azul'},script:'Un momento con Azul.',recent,keys,options:{writerProvider:'gemini',scriptVariety}});
 const first=await ask('save');
 assert.equal(first.script,lines[0]);
 assert.equal((await ask('save',['Otro texto sin relación'])).reused,true);
 assert.equal((await ask('save',[first.script])).script,lines[1]);
 assert.equal((await ask('fresh')).script,lines[2]);
 const other=ai.keys({...apiKeys,gemini:'otro-proyecto-aislado'});
 assert.equal((await ask('save',[],other)).script,lines[3]);assert.equal(calls.length,4);
});
