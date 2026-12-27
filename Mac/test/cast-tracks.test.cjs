'use strict';
const test=require('node:test');
const assert=require('node:assert/strict');
const {setTimeout:wait}=require('node:timers/promises');
const {readFileSync}=require('node:fs');
const {join}=require('node:path');
const src=require('../sources.cjs');
const {createCast}=require('../cast.cjs');
const receiver=require('./track-receiver.cjs');
const demo=join(__dirname,'../ui/demo/1.mp3');
const sample=readFileSync(demo),voice=readFileSync(join(__dirname,'../ui/voces/alex.wav'));
const session='prueba';
async function until(f){
  for(let i=0;i<200;i++){if(f())return;await wait(15)}
  assert.fail('Sin respuesta para '+f);
}
async function fixture(t,media){
  const box=await receiver(),events=[];
  const cast=createCast({emit:(name,p)=>events.push({name,...p}),find:async()=>[box.device],media});
  t.after(async()=>{await cast.stop(session);cast.close();box.close()});
  const [{id}]=await cast.search();
  assert.equal(await cast.start({id,session,mode:'tracks'}),true);
  assert.equal(box.loads.length,0);
  return {box,cast,events,control:(serial,action,options={})=>cast.control({session,serial,action,...options})};
}
test('Cast por pistas · canción, locución, mandos, rangos, aislamiento de medios y fin', {timeout:14000},async t=>{
  const {box,cast,events,control}=await fixture(t,(id,req)=>{
    assert.equal(id,'d1');
    return src.media({src:'local',id,path:demo},null,req);
  });
  const first={session,serial:1,id:'d1',title:'Canción',artist:'Grupo',duration:60000,position:1234,playing:true,volume:0.6};
  assert.equal(await cast.track(first),true);
  await until(()=>box.data.length&&events.at(-1)?.state==='playing');
  const [song]=box.loads;
  const url=song.media.contentId;
  assert.equal(song.media.streamType,'BUFFERED');
  assert.equal(song.media.duration,60);
  assert.equal(song.currentTime,1.234);
  assert.equal(song.media.metadata.title,'Canción');
  assert.equal(song.media.contentType,'audio/mpeg');
  assert.match(url,/^http:\/\/127\.0\.0\.1:\d+\/[0-9a-f]{48}\.mp3$/);
  assert.equal(box.data[0].code,206);
  assert.deepEqual(box.data[0].bytes,sample);
  assert.equal(events.at(-1).position,1234);
  assert.ok(events.some(e=>e.state==='buffering'));
  const head=await fetch(url,{method:'HEAD'});
  assert.equal(head.status,200);assert.equal(Number(head.headers.get('content-length')),sample.length);
  assert.equal((await fetch(url,{method:'OPTIONS'})).status,204);
  assert.equal((await fetch(url+'/otra')).status,404);
  assert.equal((await fetch(url,{headers:{Range:'bytes=2-1'}})).status,416);
  const partial=await fetch(url,{headers:{Range:'bytes=50-256'}});
  assert.equal(partial.status,206);
  assert.equal(partial.headers.get('content-range'),'bytes 50-256/'+sample.length);
  assert.deepEqual(Buffer.from(await partial.arrayBuffer()),sample.subarray(50,257));
  assert.equal(control(1,'pause'),true);
  await until(()=>events.at(-1)?.state==='paused');
  assert.equal(control(1,'seek',{position:9000,playing:false}),true);
  await until(()=>events.at(-1)?.position===9000);
  assert.equal(events.at(-1).state,'paused');
  assert.equal(box.packets.find(m=>m.type==='SEEK').resumeState,'PLAYBACK_PAUSE');
  control(1,'volume',{volume:0.4});
  control(1,'play');
  await until(()=>events.at(-1)?.state==='playing');
  assert.deepEqual(box.packets.filter(m=>m.type==='SET_VOLUME').map(m=>[m.mediaSessionId,m.volume.level]),[[1,0.6],[1,0.4]]);
  box.finish();
  await until(()=>events.at(-1)?.state==='ended');
  assert.equal((await fetch(url)).status,404);
  assert.equal(await cast.track({...first,serial:1}),false);
  assert.equal(await cast.track({session,serial:2,voice:new Uint8Array(voice),mime:'audio/wav',title:'DJ',playing:false,volume:0.9}),true);
  await until(()=>box.data.length===2&&events.at(-1)?.state==='paused');
  assert.equal(box.loads[1].autoplay,false);
  const speech=box.loads[1].media;
  assert.notEqual(speech.contentId,url);assert.equal(speech.contentType,'audio/wav');
  assert.ok(speech.duration>1&&speech.duration<30);
  assert.deepEqual(box.data[1].bytes,voice);
  const suffix=await fetch(speech.contentId,{headers:{Range:'bytes=-48'}});
  assert.deepEqual(Buffer.from(await suffix.arrayBuffer()),voice.subarray(-48));
  assert.equal(control(1,'stop'),false);
  assert.equal(cast.control({session:'otra',serial:2,action:'play'}),false);
  box.ends[0]();
  await wait(70);
  assert.equal(events.filter(e=>e.state==='ended').length,1);
  assert.equal(control(2,'stop'),true);
  await until(()=>box.packets.some(m=>m.type==='STOP'&&m.mediaSessionId===2));
  assert.equal((await fetch(speech.contentId)).status,404);
  assert.equal(box.packets.filter(m=>m.type==='LAUNCH').length,1);
  assert.deepEqual(box.failures,[]);
  assert.equal(events.some(e=>e.name==='castLost'),false);
  await cast.stop(session);
  await assert.rejects(fetch(speech.contentId));
});

test('Cast por pistas · cancelación durante la preparación, fuente sin longitud, privacidad y cambio de emisor', {timeout:12000},async t=>{
  const gates=[];
  const {box,cast,events,control}=await fixture(t,async(id,req)=>{
    if(id==='slow')await new Promise(r=>gates.push(r));
    if(id==='error')throw Error('http://servidor/secreto?token=sample');
    const headers={'Content-Type':'audio/mpeg','Set-Cookie':'token=sample','Location':'http://servidor/secreto'};
    return new Response(req.method==='HEAD'?null:sample,{headers});
  });
  const first={session,serial:1,id:'slow',title:'http://servidor/secreto',artist:'Grupo',playing:true,duration:60000};
  const loading=cast.track(first);
  control(1,'pause');control(1,'seek',{position:7000,playing:false});
  gates.shift()();await until(()=>gates.length);gates.shift()();
  assert.equal(await loading,true);
  await until(()=>box.data.length===1&&events.at(-1)?.state==='paused');
  assert.equal(box.loads[0].autoplay,false);
  assert.equal(box.loads[0].currentTime,7);
  assert.deepEqual(box.data[0].bytes,sample);
  assert.doesNotMatch(JSON.stringify([box.packets,box.data[0].headers,events]),/servidor|token=sample|secreto/);
  const path=box.loads[0].media.contentId;
  const bytes=await fetch(path,{headers:{Range:'bytes=280-300'}});
  assert.equal(bytes.status,206);
  assert.deepEqual(Buffer.from(await bytes.arrayBuffer()),sample.subarray(280,301));
  const pending=cast.track({...first,serial:2});
  assert.equal(control(2,'stop'),true);
  gates.shift()();
  assert.equal(await pending,false);
  await assert.rejects(cast.track({...first,id:'error',serial:3}),e=>!e.message.includes('secreto'));
  await assert.rejects(cast.track({...first,id:'../otra',serial:4}));
  await assert.rejects(cast.track({session,serial:5,mime:'audio/wav',voice:new Uint8Array(512)}));
  assert.equal(box.loads.length,1);
  assert.equal(await cast.track({...first,id:'ok',serial:6}),true);
  await until(()=>box.data.length===2&&events.at(-1)?.state==='playing');
  box.finish('ERROR');
  await until(()=>events.at(-1)?.state==='error');
  assert.equal(events.at(-1).serial,6);
  assert.equal(await cast.track({...first,id:'ok',serial:7}),true);
  await until(()=>box.data.length===3&&events.at(-1)?.state==='playing');
  box.taken();
  await until(()=>events.at(-1)?.name==='castLost');
  assert.ok(!box.packets.some(m=>m.type==='STOP'&&m.mediaSessionId===3));
});

test('Subsonic · el relé conserva la autenticación en el Mac y admite servidores que ignoran Range', {timeout:14000},async t=>{
  const http=require('node:http');
  const secret='clave-local-SUB',server=http.createServer(async(req,res)=>{
    let data='';
    for await(const part of req)data+=part;
    const form=new URLSearchParams(data);
    assert.equal(form.get('apiKey'),secret);
    if(req.url==='/rest/stream.view'){
      assert.equal(form.get('id'),'1234');
      res.writeHead(200,{'Content-Type':'audio/mpeg','Content-Length':sample.length,'Set-Cookie':'token='+secret});
      res.end(sample);return;
    }
    const song=[{id:'1234',title:'Mi canción',artist:'Salón',duration:60,suffix:'mp3'}];
    const fields=req.url==='/rest/search3.view'?{searchResult3:{song:form.get('songOffset')==='0'?song:[]}}:{tokenInfo:{username:'persona'}};
    res.end(JSON.stringify({'subsonic-response':{status:'ok',...fields}}));
  });
  await new Promise(resolve=>server.listen(0,'127.0.0.1',resolve));
  t.after(()=>{server.closeAllConnections();server.close()});
  const base='http://127.0.0.1:'+server.address().port;
  const {config,tracks:[track]}=await src.scanSub({url:base,secret,mode:'key'});
  const {box,cast,events,control}=await fixture(t,(id,req)=>{
    assert.equal(id,track.id);return src.media(track,config,req);
  });
  const queued={session,serial:1,id:track.id,title:track.title,artist:track.artist,duration:track.duration};
  assert.ok(await cast.track(queued));
  await until(()=>box.data.length===1&&events.at(-1)?.state==='playing');
  const out=box.data[0];
  assert.deepEqual(out.bytes,sample);
  assert.equal(out.media.duration,60);
  const piece=await fetch(out.media.contentId,{headers:{Range:'bytes=1000-1023'}});
  assert.equal(piece.status,206);
  assert.deepEqual(Buffer.from(await piece.arrayBuffer()),sample.subarray(1000,1024));
  const sent=JSON.stringify([box.packets,events,out.headers]);
  for(const key of [track.id,base,secret,'/rest/stream.view','apiKey'])assert.ok(!sent.includes(key));
  box.hold=true;
  assert.ok(await cast.track({...queued,serial:2}));
  await until(()=>box.loads.length===2);
  assert.equal(control(2,'stop'),true);
  box.load();
  await until(()=>box.packets.some(m=>m.type==='STOP'&&m.mediaSessionId===2));
  assert.equal(events.some(e=>e.name==='castLost'),false);
});

test('Cast por pistas · fin del canal TLS después de entregar el audio', {timeout:8000},async t=>{
  const {box,cast,events}=await fixture(t,(id,req)=>src.media({src:'local',id,path:demo},null,req));
  assert.ok(await cast.track({session,serial:1,id:'d1',duration:60000}));
  await until(()=>box.data.length&&events.at(-1)?.state==='playing');
  const url=box.loads[0].media.contentId;
  box.close();
  await until(()=>events.at(-1)?.name==='castLost');
  assert.equal(events.at(-1).session,session);
  await assert.rejects(fetch(url));
  assert.equal(events.filter(e=>e.name==='castLost').length,1);
});
