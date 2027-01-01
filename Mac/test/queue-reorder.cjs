// SPDX-License-Identifier: GPL-3.0-only
// Ejecutar con Playwright desde Mac. Usa el reproductor real y sus temas de
// demostración con un puente local efímero. No abre la biblioteca del usuario.
'use strict';
const fs=require('node:fs'),path=require('node:path');
const assert=require('node:assert/strict');
const {chromium}=require('playwright');
const root=path.resolve(__dirname,'../ui');
const demo=require('../ui/demo/tracks.json');
const shots=process.env.SHOTS_DIR;
if(shots)fs.mkdirSync(shots,{recursive:true});
const browserOptions={executablePath:process.env.CHROMIUM_BIN||undefined,args:['--mute-audio','--disable-background-networking']};
async function run(){
 const browser=await chromium.launch(browserOptions);
 try{
  const w=await browser.newPage({viewport:{width:1370,height:940}});
  w.setDefaultTimeout(7500);
  const errors=[];
  w.on('pageerror',e=>{errors.push(e.message);console.error(e.message)});
  await w.route('**/*',route=>{
   const url=new URL(route.request().url());
   if(url.origin!=='https://localhost')return route.abort();
   const asset=url.pathname.replace(/^\/audio\/d([123])$/,'/demo/$1.mp3');
   const file=path.resolve(root,'.'+asset);
   return file.startsWith(root+path.sep)&&fs.existsSync(file)?route.fulfill({path:file}):route.abort();
  });
  const queue=['d1','d2','d3','d2','d1',...Array.from({length:135},(_,i)=>'d'+(i%3+1))];
  await w.addInitScript(({tracks,queue})=>{
   window.api={on(){},flushHistory(){},async call(name){
    if(name==='boot')return {tracks,config:{locked:[]},platform:'darwin',models:{},
      state:{queue,index:1,options:{enabled:false,autoAnalyse:false,talkIntro:false,levelMusic:false,theme:'light',skinId:'classic'}}};
    return null;
   }};
  },{tracks:demo,queue});
  await w.goto('https://localhost/index.html');
  const row=(i,amp=false)=>w.locator((amp?'.amp .wa-scroll':'#upcoming .qscroll')+' [data-index="'+i+'"]');
  const focused=()=>w.evaluate(()=>document.activeElement.closest('[data-index]')?.dataset.index);
  const state=()=>w.evaluate(()=>({queue:player.queue.slice(0,6),index:player.index,track:player.track.id,playing:player.current}));
  const move=(from,to)=>queue.splice(to,0,queue.splice(from,1)[0]);
  const check=async(i,playing=1)=>{
   assert.equal(await focused(),String(i));
   assert.deepEqual(await state(),{queue:queue.slice(0,6),index:playing,track:'d2',playing:false});
  };
  const waitIdle=()=>w.waitForFunction(()=>!document.querySelector('[data-index][style*="translate"]')&&
   !document.getAnimations().some(a=>a.effect.target.matches('[data-index]')&&a.playState==='running'));
  await row(2).waitFor();
  await w.evaluate(()=>document.fonts.ready);
  // El importador de Finder sigue recibiendo el drop. Un gesto que se
  // inició antes de cambiar la cola tampoco puede mover la nueva fila.
  const files=await w.evaluate(()=>{
   const send=(i,type,dataTransfer)=>{
    const el=document.querySelector('#upcoming [data-index="'+i+'"]');
    return el.dispatchEvent(new DragEvent(type,{bubbles:true,cancelable:true,dataTransfer}));
   };
   const dt=new DataTransfer();
   dt.items.add(new File([''],'muestra.mp3'));
   send(3,'dragover',dt);
   const feedback=document.querySelector('#dropzone').classList.contains('show');
   const forwarded=send(3,'drop',dt);
   const internal=new DataTransfer();
   send(2,'dragstart',internal);
   send(3,'dragover',internal);
   window.onPlayer('queue');
   send(3,'drop',internal);
   return {feedback,forwarded,dirty:!!document.querySelector('.drop,#dropzone.show')};
  });
  assert.deepEqual(files,{feedback:true,forwarded:true,dirty:false});
  assert.deepEqual((await state()).queue,queue.slice(0,6));
  await row(2).locator('.queuePlay').focus();
  const animated=await w.evaluate(()=>{
   document.activeElement.dispatchEvent(new KeyboardEvent('keydown',{key:'ArrowDown',altKey:true,bubbles:true,cancelable:true}));
   return document.getAnimations().filter(a=>a.effect.target.matches('.qscroll [data-index]')).length;
  });
  move(2,3);await check(3);assert.equal(animated,2);
  assert.match(await w.locator('#toast').innerText(),/Sal en el aire.*4 de 140/);
  await waitIdle();
  if(shots)await w.screenshot({path:path.join(shots,'cola.png')});
  await row(3).locator('[data-act=menu]').click();
  if(shots)await w.screenshot({path:path.join(shots,'menu.png')});
  await w.locator('#modal [data-act=queueUp]').click();
  move(3,2);await check(2);await waitIdle();
  await row(2).locator('.queuePlay').dragTo(row(4).locator('.queuePlay'));
  move(2,4);await check(4);await waitIdle();
  await w.keyboard.press('Alt+ArrowUp');
  await w.keyboard.press('Alt+ArrowUp');
  move(4,2);await check(2);await waitIdle();
  await w.emulateMedia({reducedMotion:'reduce'});
  await w.keyboard.press('Alt+ArrowUp');
  move(2,1);await check(1,2);
  assert.ok(await w.locator('#upcoming details').evaluate(el=>el.open));
  assert.equal(await w.evaluate(()=>document.getAnimations().filter(a=>a.effect.target.matches('[data-index]')).length),0);
  await w.keyboard.press('Alt+ArrowUp');move(1,0);
  await w.keyboard.press('Alt+ArrowUp');await check(0,2);
  await w.evaluate(()=>window.onPlayer('update'));
  assert.ok(await w.locator('#upcoming details').evaluate(el=>el.open));
  await check(0,2);
  await row(0).locator('[data-act=menu]').click();
  assert.equal(await w.locator('#modal [data-act=queueUp]').count(),0);
  await w.keyboard.press('Escape');
  await row(102).locator('.queuePlay').focus();
  await w.keyboard.press('Alt+ArrowDown');
  move(102,103);await check(103,2);
  assert.ok(await row(103).isVisible());
  await w.evaluate(()=>applied('skinId','winamp'));
  await row(3,true).waitFor();
  await row(3,true).focus();
  await w.keyboard.press('Alt+ArrowDown');move(3,4);await check(4,2);
  assert.ok(await row(4,true).evaluate(e=>e===document.activeElement));
  await row(4,true).click({button:'right'});
  await w.locator('#modal [data-act=queueUp]').click();
  move(4,3);await check(3,2);
  assert.ok(await row(3,true).evaluate(e=>e===document.activeElement));
  if(shots)await w.screenshot({path:path.join(shots,'winamp.png')});
  await w.emulateMedia({reducedMotion:'no-preference'});
  await w.evaluate(()=>{window.QueueMotion=undefined});
  await w.keyboard.press('Alt+ArrowDown');
  move(3,4);await check(4,2);
  for(const name of ['classic','surco','ipod','cinta','pixel','linde','cyber','brisa','prisma','pulso']){
   await w.evaluate(name=>applied('skinId',name),name);
   await row(4).locator('.queuePlay').focus();
   assert.equal(await row(4).evaluate(el=>el.scrollWidth>el.clientWidth+1),false,name);
   await w.keyboard.press('Alt+ArrowUp');move(4,3);await check(3,2);
   await w.keyboard.press('Alt+ArrowDown');move(3,4);await check(4,2);
  }
  assert.deepEqual(errors,[]);
  console.log('Cola de Mac OK · arrastre, menú, teclado, duplicados, historial, límite de página, Winamp y movimiento reducido.');
 }finally{await browser.close()}
}
run().catch(e=>{console.error(e);process.exitCode=1});
