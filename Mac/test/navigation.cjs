// Desde Mac, con los módulos de ejecución, Playwright y Electron instalados:
// node test/navigation.cjs
// Usa los temas de demo de la app y un perfil efímero. No abre la biblioteca personal.
'use strict';
const fs=require('node:fs'),path=require('node:path');
const assert=require('node:assert/strict');
const {_electron}=require('playwright');
const shots=process.env.SHOTS_DIR;
if(shots)fs.mkdirSync(shots,{recursive:true});
async function run(width,height,theme){
 const home=fs.mkdtempSync(path.join(require('node:os').tmpdir(),'ondia-test-navigation-'));
 let app;
 try{
  fs.writeFileSync(path.join(home,'radio.json'), JSON.stringify({options:{theme,tray:false,autoAnalyse:false,levelMusic:false,talkIntro:false}}));
  app=await _electron.launch({env:{...process.env,ONDIA_TEST_DIR:home},
   executablePath:process.env.ELECTRON_BIN||require('electron'),
   args:['--mute-audio','--disable-gpu','--disable-background-networking','--ozone-platform=headless','--password-store=basic','--user-data-dir='+home,path.resolve(__dirname,'..')],timeout:15000});
  const win=await app.firstWindow({timeout:11000}),errors=[];
  win.on('pageerror',e=>errors.push(e.message));
  win.setDefaultTimeout(2800);
  await win.setViewportSize({width,height});
  const el=sel=>win.locator(sel);
  const nav=id=>el('#rail [data-act="nav"][data-id="'+id+'"]').click();
  const shot=async label=>{
   await win.evaluate(()=>document.fonts.ready);
   if(shots)await win.screenshot({path:path.join(shots,label+'-'+width+'.png')});
   const overflow=await el('#stage').evaluate(x=>x.scrollWidth-x.clientWidth);
   assert.ok(overflow<=1,label+' desbordamiento de '+overflow+' px');
  };
  await el('.mainart').waitFor();
  assert.equal(await win.evaluate(()=>globalThis.OndiaEngine?.version),'2.0.0');
  await shot('radio');
  await nav('library');await shot('lib');
  await nav('dj');await shot('dj');
  await nav('settings');await shot('settings');
  const btn=(name,id='',base='#stage')=>el(base+' button[data-act="'+name+'"]'+(id?'[data-id="'+id+'"]':'')).first();
  const select=(k,v)=>el('#stage [data-opt="'+k+'"]').first().selectOption(v);
  const verify=async sel=>assert.ok(await el(sel).first().isVisible(),sel);
  const read=k=>win.evaluate(k=>window.player.options[k],k);
  // Ajustes y cola comparten una única fuente de preferencias.
  assert.equal(await read('beatMix'),false);
  assert.equal(await read('mixLimit'),8);
  assert.equal(await read('mixSeconds'),8);
  await btn('switch','beatMix','#mixDock').click();
  assert.equal(await read('beatMix'),true);
  await btn('beatSettings','','#mixDock').click();
  await shot('beat');
  if(width===1300){
    // Examinar datos producidos por el reproductor, sin hacer peticiones de voz.
    await nav('radio');
    await btn('switch','enabled','#strip').click();
    assert.equal(await read('enabled'),false);
    await btn('beatSettings','','#mixDock').click();
    await btn('toggle','','#transport').click();
    await win.waitForFunction(()=>window.player.ms>700&&window.player.current);
    const status=await win.evaluate(()=>[player.bpm,player.nextBpm,player.mixStatus]);
    console.log('Demostración', status);
    if(status[0])assert.equal(await el('#outgoingBpm b').textContent(),status[0]+' BPM');
    if(status[1])assert.equal(await el('#incomingBpm b').textContent(),status[1]+' BPM');
    await shot('beatLive');
    await btn('toggle','','#transport').click();
    await nav('radio');
    await btn('switch','enabled','#strip').click();
    await btn('beatSettings','','#mixDock').click();
  }
  await select('mixLimit','4');
  await select('mixSeconds','12');
  assert.equal(await read('mixLimit'),4);
  assert.equal(await read('mixSeconds'),12);
  await btn('switch','beatMix').click();
  assert.equal(await btn('switch','beatMix','#mixDock').getAttribute('aria-checked'),'false');
  await btn('nav','settings').click();
  await el('#searchSetting').fill('BPM');
  await el('#searchSetting').press('Enter');
  await verify('[data-opt=mixSeconds]');
  await btn('undo','','#bar').click();
  assert.equal(await el('#searchSetting').inputValue(),'BPM');
  await el('#searchSetting').fill('claves api');
  await btn('setting','keys').click();
  assert.equal(await el('#stage [data-act="key"]').count(),4);
  await btn('nav','settings').click();
  await el('#searchSetting').fill('no existe');
  await btn('clearSetting').click();
  const settings=await el('#stage .jumpGroup .jumpRow').evaluateAll(rows=>rows.map(r=>r.dataset.id));
  assert.deepEqual(settings,['beat','play','lyrics','timer','connection','sources','analysis','air','soul','voice','station','look','keys','backup','models','about']);
  for(const [id,sel] of [['connection','[data-opt=streamCache]'],['play','[data-tune=eq4]'],['look','[data-opt=shape]'],['models','[data-act=modelInstall]'],['lyrics','#lyricSettings .ol-settings'],['analysis','#analysis'],['backup','[data-act=backupExport]'],['about','.card>p'],['sources','.sourcecard'],['air','#studio'],['voice','#voice'],['station','[data-opt=station]'],['soul','#djSoul']]){
    await nav('settings');
    await btn('setting',id).click();
    await verify(sel);
    if(id==='about')assert.match(await el('#stage').innerText(),/Motor de audio · Rust 2[.]0/);
    if(id==='backup')await verify('[data-act=backupImport]');
    if(['play','look','lyrics','sources','voice','soul'].includes(id))await shot(id);
  }
  await el('#djSoul').fill('Mi prueba de personalidad');
  await btn('djSection','voice').click();
  await btn('djSection','soul').click();
  assert.equal(await el('#djSoul').inputValue(),'Mi prueba de personalidad');
  await btn('soulUndo').click();
  await btn('djSection','air').click();
  await select('mode','fixed');await verify('[data-opt=interval]');
  await select('mode','random');await verify('[data-opt=min]');await verify('[data-opt=max]');
  await select('mode','auto');
  await btn('voiceTools').click();
  for(const [engine,selector] of [['eleven','#elevenTools'],['openai','[data-opt=voiceModel]'],['magnific','[data-opt=magModel]'],['kokoro','[data-act=modelInstall]'],['piper','[data-act=modelInstall]'],['remote','#voice'],['studio','[data-opt=studioMode]'],['system','#voice']]){
    await select('engine',engine);
    await verify(selector);
    if(['studio','eleven'].includes(engine))await shot(engine);
  }
  await nav('library');
  for(const group of ['artist','album','genre']){
    await btn('group',group).click();
    await verify('.albums .album');
  }
  await btn('group','album').click();
  await el('.albums .album').first().click();
  await btn('undo','','#bar').click();
  await verify('.albums .album');
  await btn('group','all').click();
  await btn('like','d1').click();
  await nav('favs');await verify('.song');
  await nav('library');
  await btn('import').click();
  await verify('dialog [data-id=subsonic]');
  await btn('close','','dialog').click();
  await nav('radio');
  await btn('queue','','#bar').click();
  await shot('radioWide');
  await btn('sound','','#transport').click();
  await btn('setting','beat','dialog').click();
  await verify('[data-opt=mixSeconds]');
  await verify('#beatStatus');
  await btn('queue','','#bar').click();
  await nav('radio');
  await win.evaluate(()=>{
   const t=player.track;
   t.title='Un título que se extiende durante varias líneas sin tapar la carátula de esta canción';
   t.artist='Un nombre artístico también muy largo para revisar la maquetación';
   t.album='Un álbum muy largo en la colección';window.onPlayer('track');
  });
  await shot('longTitle');
  await btn('blocks','','#upcoming').click();
  await verify('dialog #preferred');
  await btn('close','','dialog').click();
  await nav('lyrics');await shot('lyric');
  await nav('radio');
  assert.deepEqual(errors,[]);
  console.log('OK',width,height,theme)
 }finally{
   if(app)await app.close();
   fs.rmSync(home,{force:true,recursive:true});
 }
}
(async()=>{await run(1300,850,'dark');await run(920,654,'light')})().catch(err=>{console.error(err);process.exitCode=1});
