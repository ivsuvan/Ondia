// Desde la raíz de Ondia, con Electron y Playwright instalados:
//   node extras/test-pill-ui/controls.cjs
// TEST_PATH admite el index.html extraído de un APK.
// El anfitrión compartido bloquea el tráfico web externo.
const fs=require('node:fs');
const path=require('node:path');
const assert=require('node:assert/strict');
const {_electron}=require('playwright');
const html=path.resolve(__dirname,process.env.TEST_PATH||'../../app/src/main/assets/index.html');
const host=path.resolve(__dirname,'../test-trips-ui/host.cjs');
const shots=process.env.SHOTS_DIR;
if(shots)fs.mkdirSync(shots,{recursive:true});

async function run(theme,width,height,unified,initial){
 const home=fs.mkdtempSync(path.join(require('node:os').tmpdir(),'ondia-player-'));
 let app;
 try{
  app=await _electron.launch({
   env:{...process.env,ANDROID_VIEW_FILE:html},
   executablePath:process.env.ELECTRON_BIN||require('electron'),
   args:['--disable-gpu','--disable-background-networking','--ozone-platform=headless',
         '--password-store=basic','--user-data-dir='+home,host],timeout:15000
  });
  const win=await app.firstWindow({timeout:15000}), errors=[];
  win.on('pageerror',e=>errors.push(e.message));
  win.setDefaultTimeout(4000);
  await win.setViewportSize({width,height});
  await win.waitForFunction(()=>typeof window.receive==='function');
  await win.evaluate(()=>{window.calls=[];window.Ondia={send:x=>window.calls.push(JSON.parse(x))}});
  const send=(event,data)=>win.evaluate(([e,d])=>window.receive(e,d),[event,data]);
  const commands=()=>win.evaluate(()=>window.calls.map(x=>x.action));
  const el=sel=>win.locator(sel);
  const button=action=>el('button[data-a="'+action+'"]');
  const title=button('showPanel').locator('.panelInfo b');
  const status=el('#chipStatus');
  const current={supported:true,unified,mode:'live',blocked:false,reason:unified?'active':'permission',
     permission:unified,notifications:unified,promotion:unified,channel:unified,active:unified,foreground:true};
  const command=()=>win.evaluate(()=>window.calls.at(-1));
  const mode=el('#playerMode'),playerStatus=el('#playerStatus'),service=el('#playerService');
  const opts={theme,enabled:true,chip:initial};
  const songs=[
   {id:'m1',title:'Before He Cheats',artist:'Carrie Underwood',src:'local',duration:199000},
   {id:'m2',title:'Fight Like a Girl',artist:'Evanescence feat. K.Flay',src:'local',duration:199000}
  ];
  const play=async(index,playing=true)=>{
   await send('queue',{ids:['m1','m2'],index,shuffle:false,repeat:1});
   await send('state',{id:songs[index].id,index,playing,position:index?67000:193000,duration:199000});
  };
  await send('tracks',songs);
  await send('boot',{options:opts,chip:current,voices:[],credentials:{}});
  await play(0);
  await el('#nav [data-page=settings]').click();
  assert.match(await button('chipSettings').innerText(),unified?/Controles multimedia/:/Píldora superior/);
  if(unified){
   await el('#prefFind').fill('Isla Origin');
   assert.equal(await button('chipSettings').isVisible(),true);
   await el('#prefFind').fill('');
  }
  await button('chipSettings').click();
  const checkSwitch=async enabled=>{
   const toggle=button('toggleChip');
   assert.equal(await toggle.count(),1);
   assert.equal(await toggle.getAttribute('aria-checked'),String(enabled));
   assert.equal(await toggle.isEnabled(),true);
   assert.equal(await button('showPanel').count(),1);
   assert.equal(await status.count(),1);
   if(unified){
    assert.equal(await toggle.getAttribute('aria-label'),'Abrir el panel de Ondia');
    assert.match(await status.textContent(),enabled?/panel de controles/:/abrirá la app/);
   }
   const sizes=await el('#sheet').evaluate(x=>[x.scrollWidth,x.clientWidth]);
   assert.ok(sizes[0]<=sizes[1],JSON.stringify(sizes));
  };
  await checkSwitch(initial);
  assert.equal(await title.textContent(),songs[0].title);
  if(unified){
   const live=async()=>{
    assert.equal(await button('permissions').count(),0);
    assert.deepEqual(await mode.locator('option').allTextContents(),['Píldora y tarjeta','Tarjeta clásica','Isla Origin','Compatibilidad 1.14']);
    assert.equal(await mode.inputValue(),'live');
    assert.match(await playerStatus.innerText(),/confirmado/);
    assert.match(await service.innerText(),/^Servicio de audio en primer plano/);
    assert.equal(await button('restorePlayer').count(),1);
   };
   await live();
   await send('chip',current);
   await checkSwitch(initial);
   await live();
   await play(1);
   assert.equal(await title.textContent(),songs[1].title);
   assert.doesNotMatch(await button('showPanel').innerText(),/Before He Cheats|Carrie Underwood/);
   if(shots){
    await win.waitForTimeout(140);
    const dest=path.resolve(shots,theme+'-panel-'+width+'.png');
    await app.evaluate(async({BrowserWindow},p)=>{
      const image=await BrowserWindow.getAllWindows()[0].webContents.capturePage();
      process.getBuiltinModule('node:fs').writeFileSync(p,image.toPNG());
    },dest);
   }
   await button('showPanel').click();
   assert.equal((await commands()).at(-1),'showPanel');
   for(const enabled of [!initial,initial]){
    await button('toggleChip').click();
    assert.equal((await commands()).at(-1),enabled?'chipOn':'chipOff');
    await send('options',{...opts,chip:enabled});
    await send('chip',current);
    await checkSwitch(enabled);
    await live();
    await play(1,enabled);
    assert.equal(await title.textContent(),songs[1].title);
   }
   assert.deepEqual((await commands()).filter(a=>['permissions','chipOn','chipOff','showPanel'].includes(a)),
     initial?['showPanel','chipOff','chipOn']:['showPanel','chipOn','chipOff']);
   const setState=data=>send('chip',{...current,active:false,...data});
   for(const [id,expected] of [['card',/notificación/],['system',/OriginOS recibe/],['legacy',/dos tarjetas/],['live',/Esperando/]]){
    await mode.selectOption(id);
    assert.deepEqual(await command(),{action:'playerMode',mode:id});
    await setState({mode:id,reason:id==='legacy'||id==='live'?'pending':id});
    assert.equal(await mode.inputValue(),id);
    assert.match(await el('#originHelp').innerText(),/Isla Origin/);
    if(id==='system')assert.match(await el('#originHelp').innerText(),/Notificaciones y barra de estado/);
    assert.match(await el('#sheet').innerText(),expected);
    if(id!=='legacy')assert.doesNotMatch(await el('#sheet').innerText(),/dos tarjetas/);
    await checkSwitch(id==='system'?false:initial);
    if(id==='system'){
      await button('toggleChip').click();assert.equal((await command()).action,'chipOn');
      await setState({mode:id,reason:id,originPanel:true});await checkSwitch(true);
      await button('toggleChip').click();assert.equal((await command()).action,'chipOff');
      await setState({mode:id,reason:id,originPanel:false});await checkSwitch(false);
    }
   }
   for(const reason of ['permission','notifications','promotion','channel']){
    await setState({reason,[reason]:false});
    assert.match(await service.innerText(),/^Servicio de audio en primer plano/);
    await button('permissions').click();
    assert.deepEqual(await command(),{action:'permissions',type:reason==='permission'?'notifications':reason});
   }
   for(const [reason,expected] of [['idle',/Al reproducir/],['paused',/en pausa/],['rejected',/no ha activado/],['demoted',/ha retirado/]]){
    await setState({reason});
    assert.match(await playerStatus.innerText(),expected);
    assert.equal(await button('permissions').count(),0);
   }
   await play(1,true);
   await setState({reason:'demoted',foreground:false});
   assert.match(await service.innerText(),/no está en primer plano/);
   await button('restorePlayer').click();
   assert.deepEqual(await command(),{action:'restorePlayer'});
   await send('chip',current);
   await live();
   await setState({supported:false,mode:undefined,reason:'card',promotion:false});
   assert.equal(await mode.inputValue(),'card');
   assert.deepEqual(await mode.locator('option').allTextContents(),['Tarjeta clásica','Isla Origin']);
   assert.equal(await button('permissions').count(),0);
   await checkSwitch(initial);
   await button('toggleChip').click();
   assert.equal((await commands()).at(-1),initial?'chipOff':'chipOn');
   await button('restorePlayer').click();
   assert.deepEqual(await command(),{action:'restorePlayer'});
  }else{
   assert.equal(await mode.count(),0);
   assert.equal(await button('restorePlayer').count(),0);
   assert.match(await el('#sheet').innerText(),/Actividad en directo/);
   assert.equal(await button('permissions').count(),1);
   await button('permissions').click();
   assert.equal((await commands()).at(-1),'permissions');
   await send('chip',{...current,permission:true,notifications:true,active:true,reason:'active'});
   assert.match(await status.textContent(),/Actividad en curso/);
   assert.equal(await button('permissions').count(),0);
   await send('chip',{supported:false,reason:'unsupported'});
   assert.equal(await button('toggleChip').isDisabled(),true);
   assert.match(await status.textContent(),/Android 16/);
  }
  assert.deepEqual(errors,[]);
  console.log('OK',theme,width,height,unified?'controles vivo/iQOO':'actividad opcional');
 }finally{
  if(app)await app.close();
  fs.rmSync(home,{recursive:true,force:true});
 }
}
(async()=>{
 await run('dark',390,836,true,true);
 await run('light',320,680,true,false);
 await run('dark',720,360,true,true);
 await run('light',390,836,false,true);
})().catch(e=>{console.error(e);process.exitCode=1});
