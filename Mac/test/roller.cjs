const fs=require('node:fs'),path=require('node:path'),os=require('node:os');
const {_electron}=require('playwright'),assert=require('node:assert/strict');
const home=fs.mkdtempSync(path.join(os.tmpdir(),'ondia-skin-'));
const base=path.resolve(__dirname,'..');
const states=['surco','prisma','pulso','cinta','classic','cyber','brisa','pixel','linde'];
(async()=>{
 let app;
 try{
  const lyrics=path.join(home,'lyrics','lyrics-v1');
  fs.mkdirSync(lyrics,{recursive:true});
  fs.writeFileSync(path.join(lyrics,'settings.json'),JSON.stringify({mode:'off'}));
  fs.writeFileSync(path.join(home,'radio.json'),JSON.stringify({options:{theme:'dark',tray:false,autoAnalyse:true,beatMix:true,mixSeconds:8,mixLimit:8,wideMix:true,fade:0,levelMusic:false,talkIntro:false,enabled:false},shuffle:false,queue:['d1','d3','d2']}));
  app=await _electron.launch({env:{...process.env,ONDIA_TEST_DIR:home},executablePath:process.env.ELECTRON_BIN||require('electron'),
   args:['--mute-audio','--autoplay-policy=no-user-gesture-required','--disable-gpu','--disable-background-networking','--host-resolver-rules=MAP * ~NOTFOUND','--ozone-platform=headless','--password-store=basic','--user-data-dir='+home,base]});
  const w=await app.firstWindow(),errors=[];
  w.on('pageerror',err=>errors.push(err.message));
  await w.locator('.mainart').waitFor();await w.evaluate(()=>document.fonts.ready);
  const shot=async name=>process.env.SHOTS_DIR?w.screenshot({path:path.join(process.env.SHOTS_DIR,'mix-'+name+'.png')}):null;
  await w.setViewportSize({width:1320,height:820});
  await w.locator('#transport button[data-act=toggle]').click();
  await w.waitForFunction(()=>player.bpm&&player.nextBpm&&player.duration>50000,null,{timeout:10000});
  const state=()=>w.evaluate(()=>[player.track.id,player.duration,player.ms,player.mixStatus,player.mixFrame(),document.querySelectorAll('.mixWheel').length]);
  console.log(await state());
  await w.evaluate(()=>player.seek(50500));
  await w.waitForFunction(()=>player.mixing&&document.querySelector('.wheelArt .wheelIn'),null,{timeout:7800});
  console.log(await state());
  await w.waitForFunction(()=>player.mixFrame()?.mixProgress>.38);
  await w.evaluate(()=>player.pause());
  const start=await w.evaluate(()=>player.mixFrame());
  await w.waitForTimeout(350);
  console.log(await state());
  assert(!start.mixRunning);
  assert(Math.abs((await w.evaluate(()=>player.mixFrame().mixProgress))-start.mixProgress)<.012);
  const signatures=new Set();
  for(const k of states){
   await w.evaluate(key=>{player.options.skinId=key;draw()},k);
   await w.waitForFunction(()=>document.querySelectorAll('.mixWheel').length===4);
   await w.waitForTimeout(90);
   if(['cyber','brisa','pixel','linde'].includes(k)){
     const pane=w.locator('.mainart .wheelArt');
     assert.equal(await pane.getAttribute('data-effect'),k);
     assert.equal(await pane.locator('.skinDecor').count(),0);
     assert.equal(await pane.evaluate(p=>getComputedStyle(p).backgroundColor),'rgba(0, 0, 0, 0)');
   }
   signatures.add(await w.evaluate(()=>{
     const art=document.querySelector('.mainart .wheelArt');
     const style=el=>[el.style.transform,el.style.clipPath,el.style.opacity,el.style.maskImage,el.style.filter];
     return JSON.stringify([...art.children].map(style))
   }));
   await shot(k);
   assert.equal(await w.locator('.htitle .wheelIn h1').innerText().then(s=>s.toLowerCase()),'sal en el aire');
   assert.equal(await w.locator('.dockArt .wheelOut b').textContent(),'La luz del patio');
  }
  assert.equal(signatures.size,states.length);
  await w.evaluate(()=>player.play());
  await w.waitForFunction(()=>player.index===1,null,{timeout:8400});
  console.log(await state());
  await w.waitForFunction(()=>!document.querySelector('.mixWheel'));
  assert.equal(await w.locator('.htitle h1').textContent(),'Sal en el aire');
  assert((await w.evaluate(()=>player.ms))>800);
  // Navegar por botones usa la misma transición aunque no esté mezclando.
  const jump=()=>w.evaluate(()=>player.next());
  await jump();
  await w.waitForFunction(()=>document.querySelector('.htitle .wheelIn h1')?.textContent==='Kilómetro azul');
  await jump();
  await w.waitForFunction(()=>document.querySelector('.htitle .wheelIn h1')?.textContent==='La luz del patio');
  await w.waitForFunction(()=>!document.querySelector('.mixWheel'));
  await w.emulateMedia({reducedMotion:'reduce'});
  await jump();
  await w.waitForTimeout(100);
  assert.equal(await w.locator('.mixWheel').count(),0);
  assert.equal(await w.locator('.htitle h1').textContent(),'Sal en el aire');
  assert.deepEqual(errors,[]);
  console.log('Mezcla real en nueve diseños, pausa, relevo, saltos consecutivos y movimiento reducido.');
 }finally{
  if(app)await app.close().catch(()=>{});
  fs.rmSync(home,{recursive:true,force:true});
 }
})().catch(e=>{console.error(e);process.exitCode=1});
