'use strict';
const test=require('node:test');
const assert=require('node:assert/strict');
const fs=require('node:fs'),path=require('node:path'),os=require('node:os'),vm=require('node:vm');
const {setTimeout:delay}=require('node:timers/promises');
const {createLyrics,firstLyricMs,ttml}=require('../lyrics.cjs');

test('El primer verso descuenta ambos desfases, omite créditos y da prioridad a la primera palabra',()=>{
  const examples=[
    ["Sin sincronizar",0,-1],
    ["[00:02.03]...\n[00:03.510]♪♫\n[00:05.202]Luz en la ventana",0,5202],
    ["[00:11.32]<00:11.785>Todo <00:12.98>cambia",0,11785],
    ["[00:01.00]Canto <00:03.00>sin esperar",0,1000],
    ["[00:00.00]<00:00.00>♪ <00:05.2>Una <00:05.8>flor",0,5200],
    ["[ti:Canción]\n[by:Ondia]\n[00:00][Intro]\n[00:01](Instrumental)\n[00:02]Letra: Persona\n[00:03]Synced by Alguien\n[00:06][Verso 1: Artista]\n[00:14.021]Mi canción",0,14021],
    ["[00:00]作词: 某人\n[00:12.5]欢迎",0,12500],
    ["[00:08.12][00:14.92]Coro",0,8120],
    ["[00:23][00:10]<00:23.820>Van <00:24>y vuelven",0,10820],
    ["[00:19.1]Más tarde\n[00:05.250]Antes",0,5250],
    ["﻿[offset: +1500]\r\n[00:09.2]Luz",500,7200],
    ["[offset:-1500]\n[00:09.2]Luz",-500,11200],
    ["[00:00]Canto",0,0],
    ["[00:01.3]No hay hueco",2100,0],
    ["<00:09,52>Viento <00:10>del sur",100,9420],
    ["[00:00]…\n[00:10](oh, oh)",0,10000],
    ["Primera línea incompleta\n[00:11.2]Segundo verso",0,0],
    ["[00:99.1]Tiempo incorrecto\n[00:12.03]Otro verso",0,0],
    ["[00:00][Instrumental]\n[00:03]♪\n[00:15]",0,-1],
    ["[06:00.23]Más allá del final",0,0],
    ["[00:00.029]Llamada",0,29],
    ["[00:03:120]Todo vuelve",0,3120],
    ["[00:01:14.805]Horizonte",0,74805]
  ];
  for(const [text,offset,ms] of examples)assert.equal(firstLyricMs(text,offset,180000),ms,text);
  const xml='<tt><body dur="3:00.0"><div><p begin="00:02"><span begin="8.31s">Un</span> <span begin="9.52s">día</span></p></div></body></tt>';
  assert.equal(firstLyricMs(ttml(xml,180000)),8310);
  const track={artist:'Prueba',title:'Tema'};
  assert.equal(firstLyricMs('[00:00]Prueba – Tema\n[00:01]Music: Ejemplo\n[00:08.45]Canta',0,180000,track),8450);
  assert.equal(firstLyricMs('[00:00]Tema\n[00:08.45]Canta',0,180000,track),0);
});

function fixture(t,opts){
  const dir=fs.mkdtempSync(path.join(os.tmpdir(),'ondia-test-'));
  const player={lyricIntro:Object.create(null),queue:['local','remote','subsonic','demo'],index:0};
  const items=player.queue.map(id=>({id,src:id,artist:'Prueba',title:'Tema',duration:180000}));
  const callbacks={},dispatches=[];
  let svc;
  const cfg={dir,web:async()=>{throw Error('No debe buscar en internet');},...opts,
    emit:(channel,data)=>callbacks[channel]?.(data)};
  const setup=()=>svc=createLyrics(cfg);
  setup();
  t.after(()=>{svc.close();fs.rmSync(dir,{recursive:true,force:true});});
  let pending;
  const window={player,dispatchEvent:event=>dispatches.push(event.type),api:{
    on:(k,fn)=>callbacks[k]=fn,call:(action,p)=>pending=svc.handle(action,p)
  }};
  vm.runInNewContext(fs.readFileSync(require.resolve('../ui/lyrics.js'),'utf8'),{window,Event});
  const update=()=>{window.Lyrics.cueNext();return pending;};
  return {svc,player,items,update,setup,dispatches};
}

test('Prepara LRC adyacente sin abrir el panel. Respeta edición, desfase, reinicio y retirada de la copia',async t=>{
  const sources=[];
  const {svc,player,items,update,setup}=fixture(t,{origin:async item=>{sources.push(item.src);return '[00:09]Abre la ventana';}});
  await svc.setLibrary(items,'off');
  await update();
  assert.equal(player.lyricIntro.local,9000);assert.deepEqual(sources,['local']);
  await svc.handle('lyricPrefs',{id:'local',offset:1500});
  assert.equal(player.lyricIntro.local,7500);
  await svc.handle('lyricSave',{id:'local',text:'[00:00]Voz inmediata'});
  assert.equal(player.lyricIntro.local,0);
  await svc.handle('lyricSave',{id:'subsonic',text:'[00:01]<00:09.920>Primera <00:10>voz'});
  await svc.handle('lyricPrefs',{id:'subsonic',offset:500});
  assert.equal(player.lyricIntro.subsonic,9420);
  svc.close();
  player.lyricIntro=Object.create(null);
  const another=setup();
  await another.setLibrary(items);
  await update();
  assert.equal(player.lyricIntro.local,0);assert.equal(player.lyricIntro.subsonic,9420);
  assert.deepEqual(sources,['local']);
  await another.handle('lyricForget',{id:'subsonic'});
  await update();
  assert.equal(player.lyricIntro.subsonic,undefined);
  await another.setLibrary(items.slice(1));assert.equal(player.lyricIntro.local,undefined);
});

test('Una lectura lenta de la letra de la carpeta no reemplaza la edición manual',async t=>{
  let start,finish;
  const called=new Promise(ok=>start=ok),waiting=new Promise(ok=>finish=ok);
  const {svc,player,items,update}=fixture(t,{origin:async()=>{start();await waiting;return '[00:30]Versión antigua';}});
  await svc.setLibrary(items,'off');
  const scan=update();await called;
  await svc.handle('lyricSave',{id:'local',text:'[00:04]Versión actual'});
  finish();await scan;
  assert.equal(player.lyricIntro.local,4000);
});

test('Las letras del servidor en segundo plano actualizan el tiempo sin abrir Letra',async t=>{
  const {svc,items,player,update}=fixture(t,{origin:async()=> '[00:07.93]Salto'});
  player.queue=['subsonic'];
  await svc.setLibrary([items[2]]);
  await update();
  for(let n=0;n<100&&player.lyricIntro.subsonic==null;n++)await delay(12);
  assert.equal(player.lyricIntro.subsonic,7930);
});

