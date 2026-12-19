'use strict';
const {test}=require('node:test');
const assert=require('node:assert/strict');
const http=require('node:http');
const {setTimeout:sleep}=require('node:timers/promises');
const {render,voices,probeStudio}=require('../speech.cjs');
const {connection,summary}=require('../voice-studio.cjs');
const token='access-only-for-our-test', pin='456987';
const clip=Buffer.alloc(48044);
clip.write('RIFF');clip.writeUInt32LE(clip.length-8,4);clip.write('WAVEfmt ',8);
clip.writeUInt32LE(16,16);clip.writeUInt16LE(1,20);clip.writeUInt16LE(1,22);
clip.writeUInt32LE(24000,24);clip.writeUInt32LE(48000,28);clip.writeUInt16LE(2,32);
clip.writeUInt16LE(16,34);clip.write('data',36);clip.writeUInt32LE(clip.length-44,40);
const script='Esta nos lleva a la costa.';
const call=(studio,options={},extra={})=>render({keys:{studio},script,track:{title:'Este título no sale',path:'/Users/test/song.ogg'},options:{engine:'studio',voice:'default',...options},...extra});
async function start(t,fn){
 const calls=[];
 const server=http.createServer(async(req,res)=>{
   const chunks=[];for await(const chunk of req)chunks.push(chunk);
   const item={headers:req.headers,method:req.method,url:req.url,body:chunks.length?JSON.parse(Buffer.concat(chunks).toString()):null};
   calls.push(item);
   if(fn)await fn(item,res);
   if(res.writableEnded||res.destroyed)return;
   if(item.method==='POST')res.writeHead(200,{'Content-Type':'audio/wav'}).end(clip);
   else res.writeHead(200,{'Content-Type':'application/json'}).end(JSON.stringify({voices:[{id:'one',name:'Estrella',language:'es-ES'}],ondia:true}));
 });
 await new Promise(resolve=>server.listen(0,'127.0.0.1',resolve));
 t.after(()=>{server.closeAllConnections();server.close()});
 return {calls,config:{url:'http://127.0.0.1:'+server.address().port+'/radio',token,pin}}
}

test('Direcciones seguras y credenciales nuevas para cada servidor',()=>{
 assert.deepEqual(connection({url:'https://test.invalid/base/v1/audio/speech/',token:' abcd ',pin}),{url:'https://test.invalid/base',token:'abcd',pin});
 for(const url of ['http://192.168.10.11:3420','http://[::1]:3976','http://10.2.0.53','http://localhost:3900','http://172.31.22.1','http://100.64.13.28:3976']){
   assert.deepEqual(connection({url:url+'/v1'}),{url,token:'',pin:''})
 }
 for(const url of ['file:///tmp','http://192.168.1.1.public.example','http://172.32.0.1','http://music.com','https://u:abc@test.invalid','https://user@192.168.1.12','https://host?key=value','https://host#something','http://[::ffff:8.8.8.8]','http://169.254.169.254','ws://127.0.0.1','https://test.invalid/\\private','https://host:0']){
   assert.throws(()=>connection({url}));
 }
 const url='https://test.invalid';
 assert.throws(()=>connection({url,token:'abc\nMalformed: yes'}));
 assert.throws(()=>connection({url,pin:'1234'}));
 assert.deepEqual(summary({url,token,pin}),{connected:true,url,hasKey:true,hasPin:true,ondia:false,voiceStudio:false,phone:false});
});
test('Catálogo de VoiceStudio y prueba sin síntesis, sin nombres que revelen claves ni alias redundantes',async t=>{
 const {calls,config}=await start(t,(_,res)=>res.end(JSON.stringify({engines:[],voices:[
   {id:'alloy',type:'openai_alias',name:'Alloy'},
   {voice_id:'v1',type:'profile',name:'María',language:'es-ES'},
   {id:'v2',type:'profile',name:'Clara',language:'es'},
   {id:'v2',type:'profile',name:'Otra'},
   {id:'local',type:'profile',name:'Mi código '+pin},
   {id:token,name:'Credencial'}
 ]})));
 const list=await probeStudio({studio:config});
 assert.equal(list.voiceStudio,true);
 assert.deepEqual(list.voices,[{id:'default',name:'Predeterminada',lang:''},{id:'v1',name:'María',lang:'es-ES'},{id:'v2',name:'Clara',lang:'es'},{id:'local',name:'local',lang:''}]);
 assert.equal(calls.length,1);const [probe]=calls;
 assert.equal(probe.url,'/radio/v1/audio/voices');assert.equal(probe.method,'GET');assert.equal(probe.body,null);
 assert.equal(probe.headers['authorization'],'Bearer '+token);assert.equal(probe.headers['x-omnivoice-pin'],pin);
});
test('VoxCPM2 solo recibe el texto, la dirección y los controles, sin metadatos ni cargos',async t=>{
 const {calls,config}=await start(t);
 const c={...config,ondia:true};
 assert.equal((await voices('studio',{studio:c}))[1].name,'Estrella');
 const settings={voice:'one',expression:'bold',style:'fun',rate:1.05,writer:true};
 const args={preview:true,kind:'joke',keys:{studio:c,openai:'clave-auxiliar-privada'}};
 const val=await call(c,settings,args);
 assert.equal(val.mime,'audio/wav');assert.deepEqual(val.data,clip);
 assert.equal(calls.length,2);
 const req=calls[1];assert.equal(req.url,'/radio/v1/audio/speech');
 const {instructions,...rest}=req.body;
 assert.deepEqual(rest,{model:'tts-1',input:script,speed:1.05,response_format:'wav',voice:'one'});
 assert.match(instructions,/punchline/);assert.match(instructions,/Castilian/);
 assert.equal(JSON.stringify(req).includes('clave-auxiliar-privada'),false);
 await call(c,settings,args);assert.equal(calls.length,2);
 await call(c,settings,{...args,kind:'story'});assert.equal(calls.length,3);
 assert.notEqual(calls[2].body.instructions,instructions);
 await call(c,{...settings,studioRevision:1},args);assert.equal(calls.length,4);
 await call({...c,token:'another-key'},{expression:'soft',dialect:'sur'});assert.equal(calls.length,5);
 assert.equal(calls[4].headers.authorization,'Bearer another-key');assert.match(calls[4].body.instructions,/Andalusian/);
});
test('VoiceStudio admite selección de modelo y perfiles manuales. Un servidor genérico usa los campos básicos',async t=>{
 const {config,calls}=await start(t);
 await call({...config,voiceStudio:true},{voice:'Voz de tarde',studioModel:'voxcpm2',rate:2});
 assert.equal(calls[0].body.voice,'Voz de tarde');assert.equal(calls[0].body.speed,1.15);
 assert.equal(calls[0].body.language,'es');assert.equal(calls[0].body.model,'voxcpm2');
 await call({...config,voiceStudio:true},{studioModel:'omnivoice'});assert.equal(calls[1].body.model,'omnivoice');
 await call({url:config.url},{studioModel:'voxcpm2'});
 assert.equal(calls[2].headers.authorization,undefined);assert.equal(calls[2].headers['x-omnivoice-pin'],undefined);
 assert.deepEqual(calls[2].body,{model:'tts-1',input:script,speed:1,response_format:'wav',voice:'default'});
});
test('Un servidor que solo ofrece un modelo usa la voz predeterminada',async t=>{
 const {config,calls}=await start(t,({url},res)=>url.endsWith('voices')?res.writeHead(404).end():res.end('{"data":[{"id":"test"}]}'));
 assert.deepEqual((await probeStudio({studio:config})).voices.map(v=>v.id),['default']);
 assert.deepEqual(calls.map(c=>c.method),['GET','GET']);
});
test('Sin redirecciones de credenciales, datos privados, resultados de error o audio inválido',async t=>{
 const {config,calls}=await start(t,({body},res)=>{
   if(!body)res.writeHead(401).end(token);
   else if(body.voice==='broken')res.end('<html>'+token+'</html>');
   else res.writeHead(307,{Location:'/leak'}).end();
 });
 await assert.rejects(probeStudio({studio:config}),/PIN/);
 await assert.rejects(call(config),/redirigir/);
 await assert.rejects(call(config,{voice:'broken'}),/interpretar/);
 await assert.rejects(call(config,{voice:token}),/clave/);
 await assert.rejects(call(config,{}, {script:token}),/privados/);
 assert.equal(calls.length,3);
 assert.equal(calls.some(c=>c.url.includes('leak')),false);
});
test('Cancelar una petición en curso al saltar de canción',async t=>{
 let sent;const seen=new Promise(resolve=>{sent=resolve});
 const {config}=await start(t,async()=>{sent();await sleep(75)});
 const controller=new AbortController();
 const pending=call(config,{}, {signal:controller.signal});
 await seen;controller.abort();
 await assert.rejects(pending,{name:'AbortError'});
});
test('Las voces de este Mac no consumen el cupo de locuciones de pago',async t=>{
 const {config,calls}=await start(t);
 for(let i=0;i<42;i++)await call({...config,ondia:true},{},{script:'Toma musical '+i+'.'});
 assert.equal(calls.length,42);
});
test('La API móvil usa la voz del teléfono y solo recibe una solicitud cada vez',async t=>{
 let busy=false,total=0;
 const {config,calls}=await start(t,async({url},res)=>{
   if(url.endsWith('/voices'))return res.writeHead(405).end();
   if(url.endsWith('/models'))return res.end('{"data":[{"id":"omnivoice","capability":"speech"}]}');
   if(busy)return res.writeHead(429).end();
   busy=true;total++;
   await sleep(35);busy=false;
 });
 const profile=await probeStudio({studio:config});assert.equal(profile.phone,true);
 const c={...config,phone:profile.phone};
 const a=call(c,{voice:'una voz',studioModel:'voxcpm2'});
 const ac=new AbortController();const b=call(c,{},{script:'Toma cancelada',signal:ac.signal});
 const last=call(c,{},{script:'Segunda toma'});
 ac.abort();await assert.rejects(b,{name:'AbortError'});
 await Promise.all([a,last]);assert.equal(total,2);
 assert.deepEqual(calls[2].body,{input:script,voice:'default',response_format:'wav',speed:1});
 assert.equal(calls.length,4);assert.equal(calls[3].body.input,'Segunda toma');
});
