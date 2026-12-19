'use strict';
const test=require('node:test');
const assert=require('node:assert/strict');
const {render,voices,writerFor}=require('../speech.cjs');

const keys={openai:'openAI_Unit_Test',gemini:'gemini_Unit_Test',eleven:'eleven_Unit_Test',magnific:'magnific_Unit_Test'};
const script='Aquí empieza lo bueno.';
const rewritten='Ahora toca subir el volumen.';
const tts='https://api.elevenlabs.io/v1/text-to-speech/';
const args=(voice,writerProvider='local',elevenModel='eleven_multilingual_v2')=>({
  script,keys,options:{engine:'eleven',writerProvider,voice,elevenModel},
  track:{title:'En el andén',artist:'Tormenta',path:'/Users/unit/music/song.mp3'},length:'short'
});
function mp3(){
  const data=Buffer.alloc(5000);
  data.set([0xff,0xfb,0x90,0x64]);
  return new Response(data,{headers:{'Content-Type':'audio/mpeg'}});
}
function monitor(t,fn){
 const calls=[];
 t.mock.method(global,'fetch',async(url,params)=>{
   const call={url:String(url),...params,body:params.body&&JSON.parse(params.body)};
   calls.push(call);
   return fn(call,calls.length);
 });
 return calls;
}
function confirmVoice(call,id,text,model='eleven_multilingual_v2'){
 assert.equal(call.url,tts+id+'?output_format=mp3_44100_128');
 assert.equal(call.method,'POST');
 assert.equal(call.redirect,'manual');
 assert.equal(call.headers['xi-api-key'],keys.eleven);
 assert.equal(call.headers.Authorization,undefined);
 assert.deepEqual(call.body,{text,model_id:model});
 for(const secret of [keys.magnific,keys.openai,keys.gemini])assert.ok(!JSON.stringify(call).includes(secret));
}
test('El catálogo de ElevenLabs pagina, ordena y no expone secretos',async t=>{
 const rows=[{voice_id:'en',name:'Ana',labels:{language:'en'}},{voice_id:'es',name:'Zoe',verified_languages:[{language:'es',locale:'es-ES'}]},
    {voice_id:'ext',name:'Jorge',labels:{language:'es',accent:'Colombia'}}];
 const calls=monitor(t,(_,i)=>Response.json({has_more:true,next_page_token:'a=& +b',voices:i==1?rows:[
   {voice_id:'own',name:'Laura',category:'cloned'},{voice_id:keys.gemini},{voice_id:'bad/url'},rows[0],{voice_id:'sk_sensible'}]}));
 const list=await voices('eleven',keys);
 assert.deepEqual(list.map(i=>i.id),['own','es','ext','en']);
 assert.match(list[1].lang,/España/);
 assert.equal(calls.length,2);
 for(const call of calls){
  const u=new URL(call.url);
  assert.equal(u.origin+u.pathname,'https://api.elevenlabs.io/v2/voices');
  assert.equal(call.method,'GET');
  assert.equal(call.redirect,'manual');
  assert.equal(call.headers['xi-api-key'],keys.eleven);
  assert.ok(!call.headers.Authorization);
 }
 assert.equal(new URL(calls[1].url).searchParams.get('next_page_token'),'a=& +b');
});
for(const writer of ['openai','gemini']){
 test('Guion de '+writer+' y síntesis directa en ElevenLabs, credenciales independientes',async t=>{
  const id='radio_'+writer;
  const calls=monitor(t,({url})=>url.startsWith(tts)?mp3():writer==='openai'?
    Response.json({status:'completed',output:[{type:'message',content:[{type:'output_text',text:rewritten}]}]}):
    Response.json({choices:[{finish_reason:'stop',message:{content:rewritten}}]}));
  const result=await render(args(id,writer,'eleven_v3'));
  assert.equal(result.script,rewritten);
  assert.equal(result.mime,'audio/mpeg');
  assert.equal(result.warning,undefined);
  assert.equal(calls.length,2);
  assert.equal(calls[0].url,writer==='openai'?'https://api.openai.com/v1/responses':'https://generativelanguage.googleapis.com/v1beta/openai/chat/completions');
  assert.equal(calls[0].headers.Authorization,'Bearer '+keys[writer]);
  assert.match(JSON.stringify(calls[0].body),/En el andén/);
  for(const s of [...Object.values(keys).filter(k=>k!==keys[writer]),'/Users/'])assert.ok(!JSON.stringify(calls[0]).includes(s));
  confirmVoice(calls[1],id,rewritten,'eleven_v3');
 });
}
test('Guion local y prueba explícita no consumen peticiones del guionista',async t=>{
 const calls=monitor(t,mp3);
 await render(args('A1_-z'));
 await render({...args('A1_-z','openai','eleven_flash_v2_5'),script:'Hola, qué tal.',preview:true});
 assert.equal(calls.length,2);
 confirmVoice(calls[0],'A1_-z',script);
 confirmVoice(calls[1],'A1_-z','Hola, qué tal.','eleven_flash_v2_5');
});
test('Una voz o modelo inválido, una clave ausente o datos sensibles frenan el encargo de guion',async t=>{
 const calls=monitor(t,mp3);
 for(const id of ['','sk_abcdefgh','a/../../b','mine:35',keys.gemini])await assert.rejects(render(args(id,'openai')),/voz/);
 await assert.rejects(render(args('profile','openai','unknown')),/modelo/);
 await assert.rejects(render({...args('profile','openai'),keys:{openai:keys.openai}}),/ElevenLabs/);
 await assert.rejects(render({...args('profile','gemini'),script:'Hola '+keys.eleven}),/privados/);
 assert.equal(calls.length,0);
});
test('El guionista puede fallar sin cambiar de voz y el fallo no se guarda en caché',async t=>{
 const calls=monitor(t,({url},n)=>url.startsWith(tts)?mp3():n===1?new Response(keys.gemini,{status:401}):
   Response.json({choices:[{finish_reason:'stop',message:{content:'Hola '+keys.eleven+' hoy.'}}]}));
 for(let i=0;i<2;i++){
  const result=await render(args('fallback','gemini'));
  assert.match(result.warning,/guion local/);
  assert.ok(!result.warning.includes(keys.gemini));
  confirmVoice(calls[2*i+1],'fallback',script);
 }
 assert.equal(calls.length,4);
});
test('La caché distingue cuenta, modelo, voz y proveedor de guion',async t=>{
 const calls=monitor(t,({url})=>url.startsWith(tts)?mp3():Response.json({choices:[{message:{content:rewritten}}]}));
 await render(args('cacheA'));
 await render(args('cacheA'));
 assert.equal(calls.length,1);
 await render({...args('cacheA'),keys:{...keys,eleven:'otra_cuenta'}});
 await render(args('cacheB'));
 await render(args('cacheA','local','eleven_v4'));
 await render(args('cacheA','gemini'));
 assert.equal(calls.length,6);
 assert.equal(calls[1].headers['xi-api-key'],'otra_cuenta');
 confirmVoice(calls[3],'cacheA',script,'eleven_v4');
 confirmVoice(calls[5],'cacheA',rewritten);
});
test('Se rechazan redirecciones, errores y datos que no son audio, sin reintentar',async t=>{
 const status=[302,401,403,404,429,422,503,200];
 const calls=monitor(t,(_,n)=>new Response(keys.eleven,{status:status[n-1]}));
 for(const code of status)await assert.rejects(render(args('http'+code)),e=>!e.message.includes(keys.eleven));
 assert.equal(calls.length,status.length);
});
test('Una cancelación en el guion impide enviar la locución',async t=>{
 const controller=new AbortController();
 const calls=monitor(t,({signal})=>{controller.abort();signal.throwIfAborted()});
 await assert.rejects(render({...args('cancel_A','openai'),signal:controller.signal}),{name:'AbortError'});
 assert.equal(calls.length,1);
 assert.ok(calls[0].url.includes('api.openai.com'));
});
test('Configuración anterior y servidor autónomo',()=>{
 assert.equal(writerFor({writer:true}),'openai');
 assert.equal(writerFor({writer:true,writerProvider:'local'}),'');
 assert.equal(writerFor({engine:'remote',writerProvider:'gemini'}),'');
});
