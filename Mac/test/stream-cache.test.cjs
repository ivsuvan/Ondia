'use strict';
const {test}=require('node:test');
const assert=require('node:assert/strict');
const http=require('node:http');
const {setTimeout:delay}=require('node:timers/promises');
const src=require('../sources.cjs');

const audio=id=>Buffer.from(('ID3'+id+'.').repeat(32768));
const bytes=async response=>Buffer.from(await response.arrayBuffer());
const req=(range,method='GET',signal,beat=false)=>new Request('ondia://desk/audio/id'+(beat?'?beats=1':''),
  {method,signal,headers:range?{range}:{}});

async function until(predicate){
  const end=Date.now()+3000;
  while(!predicate()){
    assert.ok(Date.now()<end,'Tiempo agotado para la descarga de prueba');
    await delay(5);
  }
}
async function fixture(t,serve){
  const calls=[],events=[],tracks=new Map(),keys={};
  const server=http.createServer(async(request,response)=>{
    let body='';
    for await(const chunk of request)body+=chunk;
    const form=new URLSearchParams(body);
    const path=new URL(request.url,'http://localhost').pathname;
    const sub=path.startsWith('/rest/');
    if(path==='/v1/library'||sub&&path!=='/rest/stream.view'){
      const rows=Array.from({length:8},(_,i)=>({id:String(i),title:'Pista '+i,suffix:'mp3',duration:100}));
      const data=path==='/rest/search3.view'?{searchResult3:{song:form.get('songOffset')==='0'?rows:[]}}:{tokenInfo:{username:'oyente'}};
      response.setHeader('Content-Type','application/json');
      response.end(JSON.stringify(sub?{'subsonic-response':{status:'ok',...data}}:{tracks:rows}));
      return;
    }
    const id=(sub?'s':'r')+(sub?form.get('id'):path.split('/').pop());
    calls.push(id);
    response.setHeader('Content-Type','audio/mpeg');
    if(serve?.(id,response,request))return;
    response.end(audio(id));
  });
  await new Promise(resolve=>server.listen(0,'127.0.0.1',resolve));
  const url='http://127.0.0.1:'+server.address().port;
  const stop=()=>{server.closeAllConnections();server.close();};
  t.after(()=>{src.close();stop();});
  const library=new Map();
  for(const {config,tracks:rows} of [await src.scanRemote({url,token:'t1'}),await src.scanSub({url,secret:'abc',mode:'key'})]){
    for(const t of rows){
      tracks.set(t.src[0]+(t.key||t.subId),t);
      library.set(t.id,t);
      keys[t.src]=config;
    }
  }
  const notify=s=>events.push(s);
  const plan=(ids,active='r0',streamCache=4)=>src.precache({
    ids:ids.map(id=>tracks.get(id)?.id||id),active:tracks.get(active)?.id,streamCache
  },library,t=>keys[t.src],notify);
  const status=()=>events.at(-1);
  const wait=async()=>until(()=>status()&&!status().loading);
  const get=(id,range,method,signal,beat)=>{
    const t=tracks.get(id);
    return src.media(t,keys[t.src],req(range,method,signal,beat));
  };
  return {calls,events,plan,status,wait,get,stop,keys,tracks};
}

test('Servidor y Subsonic. Tres o cuatro temas, salto, lectura del tema activo y análisis sin red',async t=>{
  const f=await fixture(t);
  f.plan(['r1','s2','r3','s4','r5'],'r0',3);
  await f.wait();
  assert.deepEqual(f.status(),{ready:3,total:3,loading:false,failed:0});
  assert.deepEqual(f.calls,['r1','s2','r3']);
  f.plan(['s2','r3','s4','r5','r6'],'r1');
  await f.wait();
  assert.deepEqual(f.status(),{ready:4,total:4,loading:false,failed:0});
  assert.deepEqual(f.calls,['r1','s2','r3','s4','r5']);
  f.stop();
  assert.deepEqual(await bytes(await f.get('r1')),audio('r1'));
  assert.deepEqual(await bytes(await f.get('s4','bytes=-57')),audio('s4').subarray(-57));
  assert.deepEqual(await bytes(await f.get('r3','bytes=999-')),audio('r3').subarray(999));
  const edge=await f.get('s2','bytes=1-999','GET',null,true);
  assert.equal(edge.status,206);
  assert.deepEqual(await bytes(edge),audio('s2').subarray(1,1000));
  assert.equal((await f.get('r5',null,'HEAD')).body,null);
  assert.equal((await f.get('s2','bytes=900000-')).status,416);
  assert.equal((await f.get('r6')).status,502);
  const {tracks,keys}=f;
  assert.equal((await src.media(tracks.get('r1'),{...keys.remote,token:'otra'},req())).status,502);
  assert.equal((await src.media(tracks.get('s4'),{...keys.subsonic,secret:'otra'},req())).status,502);
  f.plan(['r1','r3','s2'],'s4',0);
  assert.equal(f.status().total,0);
  assert.equal((await f.get('s4')).status,502);
  assert.equal((await f.get('r3')).status,502);
});

test('Un solo flujo alimenta la reserva, lecturas parciales y caché mientras sigue llegando música',async t=>{
  let finish;
  const f=await fixture(t,(id,res)=>{
    if(id!=='s1')return;
    const data=audio(id);
    res.setHeader('Content-Length',data.length);
    res.write(data.subarray(0,4096));
    finish=()=>res.end(data.subarray(4096));
    return true;
  });
  f.plan(['s1','s1','r2','local']);
  const ctrl=new AbortController();
  const full=await f.get('s1','bytes=0-','GET',ctrl.signal);
  const reader=full.body.getReader();
  const prefix=(await reader.read()).value;
  assert.deepEqual(Buffer.from(prefix),audio('s1').subarray(0,prefix.length));
  assert.equal(f.status().ready,0);
  await reader.cancel();
  assert.deepEqual(await bytes(await f.get('s1','bytes=99-999')),audio('s1').subarray(99,1000));
  f.plan(['r2','s3'],'s1');
  finish();
  await f.wait();
  assert.deepEqual(await bytes(await f.get('s1')),audio('s1'));
  assert.deepEqual(f.calls,['s1','r2','s3']);
});

test('Saltar a otra lista cancela una descarga obsoleta sin iniciar el resto de la ventana anterior',async t=>{
  let canceled=false;
  const f=await fixture(t,(id,res)=>{
    if(id!=='s1')return;
    res.on('close',()=>{canceled=true;});
    res.write('ID3');
    return true;
  });
  f.plan(['s1','r2','r3','s4']);
  await until(()=>f.calls.includes('s1'));
  const obsolete=f.get('s1','bytes=3-60');
  f.plan(['r6','s7','r6','desconocida']);
  const stale=await obsolete;
  if(stale.ok)await assert.rejects(stale.arrayBuffer());
  else assert.equal(stale.status,502);
  await f.wait();await until(()=>canceled);
  assert.deepEqual(f.calls,['s1','r6','s7']);
  assert.deepEqual(f.status(),{ready:2,total:2,loading:false,failed:0});
  assert.ok(!JSON.stringify(f.events).includes('abc'));
});

test('Los errores y las respuestas parciales o gigantes dejan paso al streaming. Se admite audio sin longitud',async t=>{
  const f=await fixture(t,(id,res)=>{
    if(id==='s1'){
      res.statusCode=206;
      res.setHeader('Content-Range','bytes 0-2/10000');
      res.end('ID3');
    }else if(id==='s2'){
      res.setHeader('Content-Type','application/json');
      res.end('{"status":"failed"}');
    }else if(id==='r3'){
      res.setHeader('Content-Length',1000*1024*1024);
      res.write('ID3');
    }else if(id==='r4'){
      res.setHeader('Transfer-Encoding','chunked');
      res.write('ID3');res.end(audio(id));
    }
    return true;
  });
  f.plan(['s1','s2','r3','r4']);
  await f.wait();
  assert.deepEqual(f.status(),{ready:1,total:4,loading:false,failed:3});
  assert.deepEqual(f.calls,['s1','s2','r3','r4']);
  assert.deepEqual(await bytes(await f.get('r4')),Buffer.concat([Buffer.from('ID3'),audio('r4')]));
  assert.equal((await f.get('s2')).status,502);
  assert.equal(f.calls.length,5);
  f.plan(['s1','s2','r3','r4']);
  assert.equal(f.status().loading,false);
});

test('Cancelar una lectura no invalida otra. Desconectar el servidor sí revoca la descarga y conserva la otra fuente',async t=>{
  let closed=false;
  const f=await fixture(t,(id,res)=>{
    if(id!=='s1')return;
    res.on('close',()=>{closed=true;});
    return true;
  });
  f.plan(['r2','s1']);
  await until(()=>f.calls.includes('s1'));
  const ctrl=new AbortController(),first=f.get('s1',null,'GET',ctrl.signal);
  const second=f.get('s1');
  ctrl.abort();
  assert.equal((await first).status,499);
  assert.equal(closed,false);
  src.clearStreaming('subsonic');
  assert.equal((await second).status,502);
  await until(()=>closed);
  assert.deepEqual(f.status(),{ready:1,total:1,loading:false,failed:0});
  assert.deepEqual(await bytes(await f.get('r2')),audio('r2'));
  assert.deepEqual(f.calls,['r2','s1']);
});

test('Apagar la precarga durante una canción no corta al lector actual ni conserva la pista para futuras peticiones',async t=>{
  let finish,already=false;
  const f=await fixture(t,(id,res)=>{
    if(id!=='s1'||already)return;
    already=true;
    const data=audio(id);
    res.setHeader('Content-Length',data.length);
    res.write(data.subarray(0,4096));
    finish=()=>res.end(data.subarray(4096));
    return true;
  });
  f.plan(['s1','s2']);
  const stream=await f.get('s1');
  f.plan(['s2'],'s1');
  f.plan([],'s1',0);
  assert.equal(f.status().total,0);
  finish();
  assert.deepEqual(await bytes(stream),audio('s1'));
  assert.deepEqual(f.calls,['s1']);
  assert.deepEqual(await bytes(await f.get('s1')),audio('s1'));
  assert.deepEqual(f.calls,['s1','s1']);
});
