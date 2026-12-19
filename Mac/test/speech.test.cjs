'use strict';
// Ensayos de todas las rutas de voz sin acceso externo, ni gastos de API.
const assert=require('node:assert/strict');
const {test,beforeEach,after}=require('node:test');
const fs=require('node:fs/promises');
const {EventEmitter}=require('node:events');
const {Writable,PassThrough}=require('node:stream');
const os=require('node:os');
const path=require('node:path');
const child=require('node:child_process');
const tmpBase=os.tmpdir();
const fakeKeys={openai:'openai-de-prueba',magnific:'magnific-ficticio',remote:{url:'http://127.0.0.1:8787/test',token:'solo-mock'}};
const track={title:'Geometría',artist:'Grupo verde',album:'Las horas',path:'/Users/prueba/privado.flac',url:'https://test.invalid/',id:'private-id',subId:'no-sale'};
const args=(engine,script='Vamos con este tema.',extra={})=>({script,track,keys:fakeKeys,options:{engine,...extra}});
function response(data,status=200){return Response.json(data,{status});}
function output(text,annotations=[]){
  return response({status:'completed',output:[{type:'message',content:[{type:'output_text',text,annotations}]}]});
}
const pcm=Buffer.alloc(5000,22);
const wav=Buffer.alloc(5600,0);
wav.write('RIFF',0);wav.writeUInt32LE(wav.length-8,4);wav.write('WAVEfmt ',8);
wav.writeUInt32LE(16,16);wav.writeUInt16LE(1,20);wav.writeUInt16LE(1,22);
wav.writeUInt32LE(24000,24);wav.writeUInt32LE(48000,28);wav.writeUInt16LE(2,32);
wav.writeUInt16LE(16,34);wav.write('data',36);wav.writeUInt32LE(wav.length-44,40);
const originalFetch=global.fetch;
let http,access;
global.fetch=async (url,init)=>{
  access.push([String(url),init]);
  return http(String(url),init);
};
let websocket,transcript,broken;
const originalWS=require('ws');
class WS extends EventEmitter {
  constructor(url,options){
    super();
    Object.assign(this,{url,options,events:[],closed:false});websocket=this;
    this.event({type:'session.created'});
  }
  event(payload){queueMicrotask(()=>this.emit('message',Buffer.from(JSON.stringify(payload))));}
  send(raw){
    const msg=JSON.parse(raw);this.events.push(msg);
    if(msg.type==='session.update') this.event({type:'session.updated'});
    if(msg.type==='response.create'){
      const input=msg.response.input[0].content[0].text;
      this.event({type:'response.output_audio.delta',delta:pcm.toString('base64')});
      this.event({type:'response.output_audio.delta',delta:pcm.toString('base64')});
      this.event({type:'response.output_audio_transcript.done',transcript:transcript||input});
      this.event({type:'response.done',response:{status:broken?'incomplete':'completed'}});
    }
  }
  terminate(){this.closed=true;}
}
require.cache[require.resolve('ws')].exports=WS;
const spawn=child.spawn;
const commands=[];
child.spawn=(tool,argv,options)=>{
  const task=new EventEmitter();
  task.stdout=new PassThrough();
  const cmd={tool,argv,options,input:''};commands.push(cmd);
  task.stdin=new Writable({
    write(chunk,encoding,next){cmd.input+=chunk;next();},
    final(next){
      const respond=async()=>{
        if(argv.includes('?')) task.stdout.end('Daniel  en_GB # Hello\nMónica (Spanish) es_ES # Hola\nPaulina es_MX # Hola\n');
        if(tool==='/usr/bin/afconvert') await fs.writeFile(argv.at(-1),wav);
        task.emit('close',0);next();
      };
      respond().catch(e=>{task.emit('error',e);next();});
    }
  });
  return task;
};
const {voices,render,writeWithSource,writeScript}=require('../speech.cjs');
beforeEach(()=>{
  commands.length=0;access=[];websocket=transcript=broken=undefined;
  http=()=>{throw new Error('No se esperaba ninguna petición.');};
});
after(()=>{
  child.spawn=spawn;require.cache[require.resolve('ws')].exports=originalWS;
  global.fetch=originalFetch;
});

test('Voces locales de macOS, español de España, texto por stdin y eliminación de archivos',async()=>{
  const dir=await fs.mkdtemp(path.join(tmpBase,'ondia-local-'));
  try {
    assert.deepEqual((await voices('system')).map(v=>v.lang),['es-ES','es-MX','en-GB']);
    const data=await render({...args('system','Empieza ahora. [[rate 600]] $(otra cosa)'),dir});
    assert.equal(data.mime,'audio/wav');
    assert.deepEqual(data.data,wav);
    assert.deepEqual(commands.map(x=>x.tool),['/usr/bin/say','/usr/bin/say','/usr/bin/afconvert']);
    assert.ok(commands[1].argv.includes('Mónica (Spanish)'));
    assert.equal(commands[1].options.shell,false);
    assert.ok(!commands[1].argv.join('').includes('Empieza'));
    assert.ok(commands[1].input.startsWith('Empieza') && !commands[1].input.includes('[['));
    assert.deepEqual(await fs.readdir(dir),[]);
    assert.equal(access.length,0);
    await assert.rejects(render({...args('system','Mi voz',{voice:'-x'}),dir}),/no está disponible/);
  } finally {await fs.rm(dir,{recursive:true,force:true});}
});

test('Voces predeterminadas de Ondia sin peticiones de red',async()=>{
  for(const [name,n] of Object.entries({openai:10,remote:10,tts:13,magnific:6})) {
    const list=await voices(name,{});
    assert.equal(list.length,n);
    assert.equal(list[0].lang,'es-ES');
  }
  assert.equal(access.length,0);
});

test('Realtime 2.1 mini con las voces de Android, acento, ajuste de velocidad y audio PCM',async()=>{
  const spoken=await render(args('openai','Una sonrisa y seguimos.',{dialect:'canarias',rate:1.04,voice:'cedar'}));
  assert.equal(spoken.script,'Una sonrisa y seguimos.');
  assert.equal(spoken.mime,'audio/wav');
  assert.equal(spoken.data.readUInt32LE(24),24000);
  assert.equal(spoken.data.length,10044);
  assert.equal(spoken.data.readUInt32LE(40),10000);
  assert.ok(websocket.url.endsWith('gpt-realtime-2.1-mini'));
  assert.equal(websocket.options.headers.Authorization,'Bearer '+fakeKeys.openai);
  assert.equal(websocket.options.followRedirects,false);
  assert.equal(websocket.events[0].session.audio.output.speed,1.04);
  assert.equal(websocket.events[0].session.audio.output.voice,'cedar');
  assert.ok(websocket.events[1].response.instructions.includes('Canarias'));
  assert.ok(websocket.closed);
  assert.equal(access.length,0);
});

test('Una voz incompleta o desviada se descarta',async()=>{
  transcript='Cambio el texto.';
  await assert.rejects(render(args('openai','Con lo bien que íbamos.',{voiceModel:'full'})),/desvió/);
  assert.ok(websocket.url.endsWith('gpt-realtime-2.1'));
  transcript=''; broken=true;
  await assert.rejects(render(args('openai','Aquí seguimos.')),/completar/);
});

test('Versión clásica Speech y muestra que no genera un guion adicional de pago',async()=>{
  http=()=>new Response(pcm);
  const a=await render({...args('tts','Prueba de la radio.',{writer:true,voice:'nova'}),preview:true});
  assert.equal(a.data.length,5044);assert.equal(access.length,1);
  assert.equal(access[0][0],'https://api.openai.com/v1/audio/speech');
  assert.equal(JSON.parse(access[0][1].body).voice,'nova');
});

test('El guionista recibe solo datos musicales públicos y no se repite al pedir otra vez la misma pista',async()=>{
  http=()=>output('De aquí al estribillo.');
  const ask={...args('openai','De la primera a la última.',{writer:true,listener:'Ana',station:'Mi estación'}),
    next:{title:'https://secreto.invalid',artist:'segundo',album:'/Users/privado/archivo.flac'},
    prev:{title:'Origen',artist:'usuario@example.test',album:'normal'},recent:['Frase anterior.']};
  const result=await render(ask);
  assert.equal(result.script,'De aquí al estribillo.');
  assert.equal((await render(ask)).script,result.script);
  assert.equal(access.length,1);
  const [url,o]=access[0];
  assert.equal(url,'https://api.openai.com/v1/responses');
  assert.equal(o.redirect,'manual');
  const body=JSON.parse(o.body), info=JSON.parse(body.input);
  assert.equal(info.current.title,track.title);
  assert.equal(info.listener,'Ana');assert.equal(body.store,false);
  assert.ok(!/privado|no-sale|example\.test|private-id|secreto\.invalid|solo-mock|magnific-ficticio/.test(body.input));
  assert.equal(info.previous.artist,'');assert.equal(info.upcoming.album,'');
  assert.ok(!body.tools);
});

test('Una historia de la web exige permiso, una sola cita https y ausencia de datos personales en la consulta',async()=>{
  const a={...args('openai','No hay prisa con las buenas canciones.',{writer:true,research:true,station:'Mi estación',listener:'Ana'}),research:true,kind:'story'};
  const story='Empezó en una tarde de verano.';
  const source='https://ejemplo.org/entrevista';
  http=()=>output(story+' [1]',[{type:'url_citation',url:source,title:'Entrevista'}]);
  const result=await writeWithSource(a);
  assert.equal(result.script,story);assert.equal(result.sourceUrl,source);
  const req=JSON.parse(access[0][1].body);
  assert.equal(req.tools[0].type,'web_search');
  assert.deepEqual(Object.keys(JSON.parse(req.input)),['title','artist','album']);
  http=()=>output(story);
  await assert.rejects(writeScript(a),/fuente fiable/);
  http=()=>output(story,[{type:'url_citation',url:'http://127.0.0.1/test'}]);
  await assert.rejects(writeScript(a),/fuente fiable/);
  http=()=>output(story);
  assert.equal(await writeScript({...a,fact:'Una ficha local.'}),story);
  assert.equal(JSON.parse(access.at(-1)[1].body).tools,undefined);
});

test('La voz lee el borrador local si falla el guionista',async()=>{
  http=()=>response({error:'datos-no-visibles'},429);
  const a=await render(args('openai','Que empiece el disco.',{writer:true}));
  assert.equal(a.script,'Que empiece el disco.');
  assert.match(a.warning,/límite/);
  assert.ok(!a.warning.includes('datos-no-visibles'));
});

test('Servidor de Ondia con ruta personalizada, token de enlace y privacidad de las demás claves',async()=>{
  http=()=>response({text:'Empieza el tema.',audio:wav.toString('base64')});
  const result=await render(args('remote','Atención al detalle.',{writer:true}));
  assert.equal(result.script,'Empieza el tema.');
  assert.equal(access.length,1);assert.equal(access[0][0],'http://127.0.0.1:8787/test/v1/dj');
  const o=access[0][1];assert.equal(o.headers.Authorization,'Bearer solo-mock');
  assert.ok(!/openai-de-prueba|magnific-ficticio|private-id/.test(o.body));
  assert.equal(JSON.parse(o.body).current.artist,'Grupo verde');
  await assert.rejects(render({...args('remote','Prueba en red.'),keys:{remote:{url:'http://ejemplo.org',token:'secreto'}}}),/dirección/);
  assert.equal(access.length,1);
});

test('Catálogo de Magnific, orden por acento y filtrado de entradas no válidas',async()=>{
  http=()=>response({data:[
    {provider:'ElevenLabs',id:10,name:'Francis',languages:['fr']},
    {provider:'elevenlabs',id:20,name:'Martina',source:'mine',accent:'España'},
    {provider:'elevenlabs',id:23,name:'https://ejemplo.org'},
    {provider:'elevenlabs',id:24,name:'Retirada',deactivation_date:'2022-01-01'},
    {provider:'elevenlabs',id:25,name:fakeKeys.magnific},
    {provider:'otro',id:9,name:'Otro'}
  ]});
  const names=await voices('magnific',fakeKeys);
  assert.equal(names.length,8);
  assert.equal(names[6].id,'mine:20');assert.equal(names[7].id,'catalog:10');
  assert.equal(access[0][1].headers['x-magnific-api-key'],fakeKeys.magnific);
  http=()=>response({},403);
  assert.equal((await voices('magnific',fakeKeys)).length,6);
});

test('ElevenLabs a través de Magnific v1 con una sola creación, espera y descarga aislada',async()=>{
  const file='https://audio.magnific.com/demo';
  http=(url,o)=>url===file?new Response(wav):o.method==='POST'?
    response({data:{status:'CREATED',task_id:'t1'}},202):response({data:{task_id:'t1',status:'COMPLETED',generated:[file]}});
  const a=await render(args('magnific','Esta es la primera vez.',{magModel:'turbo',magSpeed:110,magStability:25}));
  assert.deepEqual(a.data,wav);
  const route='https://api.magnific.com/v1/ai/voiceover/elevenlabs-turbo-v2-5';
  assert.deepEqual(access.map(x=>x[0]),[route,route+'/t1',file]);
  const b=JSON.parse(access[0][1].body);
  assert.equal(b.speed,1.1);assert.equal(b.stability,.25);
  assert.equal(access[2][1].headers['x-magnific-api-key'],undefined);
  assert.equal(access[2][1].redirect,'manual');
});

test('Magnific v2, voz personal y redirecciones seguras',async()=>{
  http=(url,o)=>o.method==='POST'?
    response({data:[{status:'completed',creation_id:'c1',url:'https://files.freepik.com/voice'}]}):
    url.endsWith('/voice')?new Response(null,{status:302,headers:{Location:'/sound'}}):new Response(wav);
  const output=await render(args('magnific','Esta vez suena a madera.',{voice:'mine:23',magModel:'v3'}));
  assert.equal(output.mime,'audio/wav');
  assert.equal(access[0][0],'https://api.magnific.com/v2/audio/voiceover/eleven_v3');
  const b=JSON.parse(access[0][1].body);
  assert.equal(b.voice_id,23);assert.equal(b.source,'mine');assert.equal(b.visible,false);
  assert.equal(access.length,3);
  assert.ok(!JSON.stringify(access.slice(1)).includes(fakeKeys.magnific));
  http=()=>response({data:[{status:'completed',creation_id:'c1',url:'https://privado.invalid/voz'}]});
  await assert.rejects(render(args('magnific','Ahora hay otra voz.',{voice:'catalog:90'})),/enlace/);
});

test('Rechazo de claves y de órdenes con datos privados. Cancelación en vuelo',async()=>{
  http=()=>response({secret:fakeKeys.magnific},401);
  await assert.rejects(render(args('magnific','Llegamos al final.')),e=>!e.message.includes(fakeKeys.magnific)&&e.message.includes('acceso'));
  await assert.rejects(render(args('openai','Una canción en /Users/nombre/secreto.flac')),/datos privados/);
  await assert.rejects(render({...args('openai'),keys:{}}),/Configura/);
  const ac=new AbortController();
  http=()=>{ac.abort();return response({data:{status:'CREATED',task_id:'abc'}});};
  await assert.rejects(render({...args('magnific','Se acabó.'),signal:ac.signal}),{name:'AbortError'});
  const n=access.length;
  await assert.rejects(render({...args('openai','Otra prueba.'),signal:ac.signal}),{name:'AbortError'});
  assert.equal(access.length,n);
});


test('El servidor de Ondia recibe una sola locución a la vez y se evita el POST de una cancelación',async()=>{
  let end;
  const pending=new Promise(resolve=>{end=resolve;});
  let running=0,peak=0;
  http=async()=>{
    peak=Math.max(peak,++running);
    await pending;
    running--;
    return response({text:'Por turnos.',audio:wav.toString('base64')});
  };
  const ac=new AbortController();
  const first=render(args('remote','Paso uno.'));
  const second=render({...args('remote','Paso dos.'),signal:ac.signal});
  const third=render(args('remote','Paso tres.'));
  await new Promise(resolve=>setImmediate(resolve));
  ac.abort();
  await assert.rejects(second,{name:'AbortError'});
  assert.equal(access.length,1);
  end();
  await Promise.all([first,third]);
  assert.equal(peak,1);assert.equal(access.length,2);
});
