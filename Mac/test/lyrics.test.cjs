'use strict';
const test=require('node:test');
const assert=require('node:assert/strict');
const fs=require('node:fs'),path=require('node:path'),os=require('node:os');
const {setTimeout:delay}=require('node:timers/promises');
const {createLyrics,ttml,search,pick,unison,clean,timed,webAccess}=require('../lyrics.cjs');
const item={id:'s4',src:'subsonic',title:'El silencio',artist:'Prueba',album:'Noche',duration:180000,scope:'private-key',subId:'track-secret'};
const tagged='[00:03.4]Primera línea\n[00:08.112]Segunda línea';
const line={duration:180,trackName:item.title,artistName:item.artist,albumName:item.album,syncedLyrics:tagged};
const sig=()=>new AbortController().signal;
function temporary(t){
  const dir=fs.mkdtempSync(path.join(os.tmpdir(),'ondia-test-'));
  t.after(()=>fs.rmSync(dir,{recursive:true,force:true}));
  return dir;
}
const NEVER=()=>{throw new Error('No se permiten peticiones de red en esta prueba');};
async function waitFor(fn){
  for(let n=0;n<150;n++){
    if(await fn())return;
    await delay(20);
  }
  assert.fail('No terminó la operación');
}

test('LRC, marcas por palabra, validación e importaciones con BOM',()=>{
  assert.equal(clean('\uFEFFHola\r\nmundo\r'), 'Hola\nmundo');
  assert.equal(clean('[00:02.03]'),'');
  assert.equal(clean('\0abc'),'');
  assert.equal(clean('<!DOCTYPE HTML><b>lyrics</b>'),'');
  assert.equal(clean('no lyrics found',true),'');
  assert.equal(clean('á'.repeat(270000)),'');
  assert.equal(clean('verso\n'.repeat(5001)),'');
  assert.ok(timed(tagged));assert.ok(timed('<00:01.421>Palabra'));assert.ok(!timed('texto'));
  const xml='<tt><body dur="3:00.0"><div><p begin="00:02.510"><span begin="2.51s">Un</span> <span begin="03.2s">verso</span><br/>más</p><p begin="9000ms">Otro</p></div></body></tt>';
  assert.equal(ttml(xml,180000),'[00:02.510]<00:02.510>Un <00:03.200>verso más\n[00:09.000]Otro');
  assert.equal(ttml(xml,500000),'');
  assert.equal(ttml('<!DOCTYPE x><tt><body><p>Uno</p></body></tt>',0),'');
  assert.equal(ttml('<tt><body><p><p>a</p></p></body></tt>',0),'');
  assert.equal(ttml('<tt><body><p begin="200s">Tarde</p></body></tt>',5000),'');
});
test('Equivalencia de edición, acentos, tiempos y créditos de Unison',()=>{
  assert.equal(pick([{...line,duration:185}],item),null);
  assert.equal(pick([{...line,artistName:'Otro'}],item),null);
  assert.equal(pick([{...line,instrumental:true}],item),null);
  assert.equal(pick([{...line,trackName:'El Silencio - 1993 Remastered'}],item).text,tagged);
  assert.equal(pick([{...line,trackName:'El silencio directo'}],item),null);
  assert.equal(pick([{...line,artistName:'Prueba feat. Ficticia'}],item).text,tagged);
  assert.equal(pick([{...line,artistName:'Prueba feat. Ficticia'}],{...item,artist:'Prueba feat. Otra'}),null);
  assert.equal(pick([{...line,albumName:'Otro'}],{...item,duration:0}),null);
  const a={success:true,data:{artist:item.artist,song:item.title,duration:180,videoId:'video1',format:'lrc',lyrics:tagged,submitter:{keyId:'curator',displayName:'Melodía'}}};
  assert.deepEqual(unison(a,item).credit,{video:'video1',id:'curator',name:'Melodía'});
  a.data.submitter.keyId='https://otro.example';
  assert.equal(unison(a,item),null);
});
test('La búsqueda envía solo los metadatos de la edición y prefiere tiempos',async()=>{
  let calls=[];
  const request=async (name,suffix)=>{
    calls.push(name+suffix);
    return name==='lrc'&&suffix.startsWith('get')?{...line,syncedLyrics:'',plainLyrics:'Sin tiempos'}:name==='lrc'?[line]:null;
  };
  assert.equal((await search(item,sig(),request)).text,tagged);
  assert.equal(calls.length,2);
  assert.doesNotMatch(calls.join(''),/private-key|track-secret|subsonic/);
  for(const title of ['/Users/demo/song.mp3','../Privado','https://music.example','c:\\clave','user@example.org','Sin título','Archivo /Users/a/uno','Mezcla instrumental']){
    await search({...item,title},sig(),request);
  }
  assert.equal(calls.length,2);
  const providers=[];
  const backup=async name=>{providers.push(name);return name==='ovh'?{lyrics:'Paroles de la chanson A par B\nCanto'}:null;};
  assert.equal((await search(item,sig(),backup)).text,'Canto');
  assert.deepEqual(providers,['lrc','lrc','uni','ovh']);
  providers.length=0;
  await search(item,sig(),backup,true);
  assert.deepEqual(providers,['lrc','lrc','uni']);
});
test('Respeta 429, no sigue redirecciones y rechaza respuestas desmesuradas',async()=>{
  let n=0;
  const web=webAccess(async(url,opts)=>{
    assert.ok(url.startsWith('https://'));assert.equal(opts.redirect,'error');
    ++n;
    if(url.includes('betterlyrics'))return new Response('{}',{headers:{'content-length':'5000000'}});
    return new Response('',{status:429,headers:{'Retry-After':'70'}});
  });
  await assert.rejects(web('uni','q',sig()));
  await assert.rejects(web('ovh','q',sig()));
  await assert.rejects(web('ovh','q',sig()));
  assert.equal(n,2);
});
test('Servidor primero, caché entre sesiones, persistencia de ajustes y letra personal',async t=>{
  const dir=temporary(t),log=[];
  let hits=0,net=0;
  const cfg={dir,origin:async t=>{hits++;assert.equal(t.subId,'track-secret');return tagged;},web:async()=>{net++;},emit:(k,v)=>log.push([k,v])};
  let l=createLyrics(cfg);
  await l.setLibrary([item,{...item,id:'demo',src:'demo'}]);
  await waitFor(()=>log.some(([k,v])=>k==='lyricChanged'&&v.text===tagged));
  const status=await l.handle('lyricStatus');
  assert.equal(status.timed,1);assert.equal(status.total,1);
  assert.equal(hits,1);assert.equal(net,0);
  await l.handle('lyricPrefs',{id:item.id,size:34,offset:1250});
  await l.handle('lyricMode',{mode:'off'});l.close();
  l=createLyrics(cfg);await l.setLibrary([item]);
  assert.equal((await l.handle('lyricStatus')).mode,'off');
  let result=await l.handle('lyricGet',{id:item.id});
  assert.equal(result.size,34);assert.equal(result.offset,1250);
  assert.equal(result.text,tagged);assert.equal(hits,1);
  await l.handle('lyricSave',{id:item.id,text:'Mi versión'});
  await l.handle('lyricMode',{mode:'all'});
  await l.handle('lyricRetry');
  await delay(80);
  result=await l.handle('lyricGet',{id:item.id});
  assert.equal(result.text,'Mi versión');assert.equal(result.custom,true);
  assert.equal(hits,1);assert.equal(net,0);
  await assert.rejects(l.handle('lyricSave',{id:'../test',text:'Falso'}));
  await assert.rejects(l.handle('lyricSave',{id:item.id,text:''}));
  const deleted=await l.handle('lyricForget',{id:item.id});
  assert.ok(deleted.removed);assert.equal(deleted.text,'');
  await l.handle('lyricRetry');await delay(60);
  assert.equal(hits,1);l.close();
});
test('La cola admite solo un trabajo, cambia de prioridad y cancela a tiempo',async t=>{
  const dir=temporary(t),calls=[];
  let inFlight=0,peak=0;
  const origin=async(t,signal)=>{
    calls.push(t.id);peak=Math.max(peak,++inFlight);
    try{await delay(80,null,{signal});return tagged;}finally{inFlight--;}
  };
  const tracks=[item,{...item,id:'second'},{...item,id:'third'}];
  const l=createLyrics({dir,origin,web:NEVER});
  await l.setLibrary(tracks,'wifi');await delay(75);
  assert.equal(calls.length,0);
  assert.equal((await l.handle('lyricStatus')).phase,'wifi');
  await l.handle('lyricMode',{mode:'all'});
  await waitFor(()=>calls.length);
  l.priority('third');
  await waitFor(()=>calls.length>1);
  assert.deepEqual(calls,['s4','third']);
  await l.handle('lyricSave',{id:'third',text:'Editada'});
  await waitFor(()=>inFlight===0);
  assert.equal((await l.handle('lyricGet',{id:'third'})).text,'Editada');
  assert.equal(peak,1);
  await l.setLibrary([]);
  await delay(90);
  assert.equal((await l.handle('lyricStatus')).total,0);
  l.close();
});
test('La consulta manual funciona sin descarga automática y evita reemplazos fallidos',async t=>{
  const dir=temporary(t);
  let miss=false;
  const l=createLyrics({dir,origin:async()=>'',web:async()=>miss?null:line});
  await l.setLibrary([item],'off');
  const found=await l.handle('lyricLookup',{id:item.id});
  assert.equal(found.text,tagged);assert.equal(found.source,'LRCLIB');
  miss=true;
  const kept=await l.handle('lyricLookup',{id:item.id});
  assert.equal(kept.text,tagged);assert.ok(kept.error);
  l.close();
});
test('Letra local sin internet y pistas instrumentales editables fuera de la cola',async t=>{
  const dir=temporary(t),log=[];
  const local={...item,id:'song',src:'local'};
  const demo={...item,id:'demo',src:'demo'};
  const l=createLyrics({dir,origin:async track=>{log.push(track.id);return tagged;},web:NEVER});
  t.after(()=>l.close());
  await l.setLibrary([demo,local],'wifi');
  assert.equal((await l.handle('lyricGet',demo)).text,'');
  assert.ok((await l.handle('lyricLookup',demo)).error);
  assert.equal((await l.handle('lyricSave',{id:'demo',text:'Instrumental de prueba'})).custom,true);
  assert.equal((await l.handle('lyricGet',demo)).text,'Instrumental de prueba');
  assert.equal((await l.handle('lyricGet',local)).text,tagged);
  await l.handle('lyricMode',{mode:'all'});
  await delay(50);
  assert.deepEqual(log,['song']);
  const stats=await l.handle('lyricStatus');
  assert.equal(stats.total,1);assert.equal(stats.timed,1);
});
test('No se vuelve a consultar un fallo de coincidencia al reiniciar, salvo reintento explícito',async t=>{
  const dir=temporary(t);
  let hits=0,nowAvailable=false;
  const cfg={dir,origin:async()=>{hits++;return '';},web:async()=>nowAvailable?line:null};
  let l=createLyrics(cfg);
  t.after(()=>l.close());
  await l.setLibrary([item]);
  await waitFor(async()=>(await l.handle('lyricStatus')).missing===1);
  assert.equal(hits,1);
  l.close();
  l=createLyrics(cfg);
  await l.setLibrary([item]);
  assert.equal((await l.handle('lyricGet',item)).missing,true);
  await delay(75);
  assert.equal(hits,1);
  nowAvailable=true;
  await l.handle('lyricRetry');
  await waitFor(async()=>(await l.handle('lyricStatus')).timed===1);
  assert.equal(hits,2);
  assert.equal((await l.handle('lyricGet',item)).text,tagged);
});
