// Node + Playwright. Las estaciones y el puente de Android se simulan sin red.
const {chromium}=require('playwright'),assert=require('node:assert/strict'),path=require('node:path');
const dir=path.resolve(__dirname,'../../app/src/main/assets');
const tracks=require(dir+'/demo/tracks.json');
const rows=['Aire','Banda','Costa','Delta','Estudio','Faro','Guía'].map((name,i)=>({name,url:'https://example.invalid/'+i}));
const station=r=>({station:r.name,stationUrl:r.url,playing:true,duration:0});
const skins=['classic','surco','pulso','prisma','cinta','cyber','brisa','pixel','linde','winamp','ipod'];
(async()=>{
 const browser=await chromium.launch({executablePath:process.env.CHROMIUM||undefined,args:['--no-sandbox','--disable-gpu']});
 const errors=[];
 try{
  const p=await browser.newPage({viewport:{width:390,height:820},isMobile:true,hasTouch:true,reducedMotion:'reduce'});
  p.on('pageerror',err=>errors.push(err.message));
  p.setDefaultTimeout(4000);
  await p.addInitScript(()=>{window.calls=[];window.Ondia={send:s=>calls.push(JSON.parse(s))}});
  await p.goto('file://'+dir+'/index.html');
  await p.evaluate(({tracks,rows})=>{
   receive('tracks',tracks);
   receive('boot',{dialAnalysis:true,options:{theme:'light',skinId:'classic'},voices:[],stationHistory:[rows[3],rows[2],rows[1],rows[2]],shelves:{stations:[rows[0],rows[2],...rows.slice(4)]}});
   receive('queue',{index:1,ids:['d1','d2','d3'],shuffle:true,blocks:{},repeat:1});
   receive('state',{playing:true,index:1,id:'d2',duration:55556,position:22370});
  },{tracks,rows});
  const calls=action=>p.evaluate(a=>calls.filter(c=>c.action===a),action);
  const event=(name,data)=>p.evaluate(([name,data])=>receive(name,data),[name,data]);
  const image=()=>p.evaluate(()=>document.querySelector('.odTrace').toDataURL());
  assert.equal((await calls('dialRequest'))[0].id,'d2');
  const empty=await image(),bins=Array.from({length:192},(_,i)=>i);
  await event('dialWave',{id:'d1',bins});assert.equal(await image(),empty);
  await event('dialWave',{id:'d2',bins});assert.notEqual(await image(),empty);
  assert.equal(await p.textContent('#elapsed'),'0:22');
  await p.tap('.odClock');assert.equal(await p.textContent('#elapsed'),'−0:34');
  const animations=()=>p.locator('#elapsed').evaluate(el=>el.getAnimations().length);
  assert.equal(await animations(),0);
  await p.tap('.odClock');
  await p.emulateMedia({reducedMotion:'no-preference'});
  const played=await p.locator('.odClock').evaluate(button=>{
    const value=button.querySelector('#elapsed');
    let runs=0;
    const animate=value.animate;
    value.animate=function(...args){runs++;return animate.apply(this,args)};
    button.click();
    const changed=runs;
    progress(23000);progress(24000);
    const automatic=runs-changed;
    button.click();
    delete value.animate;
    return {changed,automatic};
  });
  assert.ok(played.changed>0);
  assert.equal(played.automatic,0);
  await p.emulateMedia({reducedMotion:'reduce'});
  await p.waitForFunction(()=>!document.querySelector('#elapsed').getAnimations().length);
  await p.evaluate(()=>progress(22370));
  await p.focus('#seek');await p.keyboard.press('ArrowRight');
  assert.equal((await calls('seek')).at(-1).ms,27370);
  const bar=await p.locator('#seek').boundingBox();
  await p.mouse.move(bar.x+8,bar.y+18);await p.mouse.down();
  await p.mouse.move(bar.x+bar.width-10,bar.y+18);
  assert.equal((await calls('seek')).length,1);await p.mouse.up();
  assert.ok((await calls('seek')).at(-1).ms>49000);
  for(const [width,height] of [[320,568],[844,390],[390,820],[768,1024]]){
   await p.setViewportSize({width,height});
   for(const skin of skins){
    await p.evaluate(skinId=>{receive('options',{skinId,theme:'light',enabled:true});changePage('radio')},skin);
    await p.evaluate(()=>document.fonts.ready);
    const ok=await p.evaluate(()=>{
     const r=document.querySelector('.odTrace').getBoundingClientRect();
     const main=document.querySelector('#main').getBoundingClientRect();
     return r.width>65&&r.height>12&&r.x>=main.x-1&&r.right<=main.right+1&&r.y>=main.y-1&&r.bottom<=main.bottom+1;
    });
    assert.ok(ok,skin+' '+width+'x'+height);
   }
  }
  await p.setViewportSize({width:390,height:820});
  await event('state',station(rows[2]));
  assert.equal((await calls('stationPlay')).length,0);
  assert.equal(await p.textContent('.odChannel'),'03');assert.equal(await p.textContent('.odCount'),'3 / 7');
  const tick=n=>p.locator('[data-slot="'+n+'"]');
  const start=await tick(1).boundingBox(),end=await tick(4).boundingBox();
  const session=await p.context().newCDPSession(p);
  const touch=(type,target)=>session.send('Input.dispatchTouchEvent',{type,touchPoints:target?[{x:target.x+10,y:target.y+16}]:[]});
  await touch('touchStart',start);await touch('touchMove',end);await touch('touchCancel');
  assert.equal((await calls('stationPlay')).length,0);
  assert.equal(await p.textContent('.odChannel'),'03');
  await p.mouse.move(start.x+10,start.y+15);await p.mouse.down();await p.mouse.move(end.x+14,end.y+15);
  assert.equal(await p.textContent('.odIdentity h1'),'Estudio');
  assert.equal((await calls('stationPlay')).length,0);
  await event('state',station(rows[2]));
  await p.mouse.up();assert.deepEqual((await calls('stationPlay')).map(c=>c.url),[rows[4].url]);
  await event('stationHistory',[rows[4],rows[2],rows[1],rows[3]]);
  await event('state',station(rows[4]));
  assert.equal(await p.textContent('.odChannel'),'05');
  await p.tap('[data-ls=previousStation]');assert.equal((await calls('stationPlay')).at(-1).url,rows[3].url);
  await p.tap('[data-ls=nextStation]');assert.equal((await calls('stationPlay')).at(-1).url,rows[5].url);
  await tick(3).tap();assert.equal((await calls('stationPlay')).at(-1).url,rows[3].url);
  await tick(4).tap();assert.equal((await calls('stationPlay')).length,4);
  await p.focus('.odStations');await p.keyboard.press('Home');assert.equal((await calls('stationPlay')).at(-1).url,rows[0].url);
  await p.click('.odTransport [data-a=timer]');
  assert.equal(await p.locator('#sheet [data-a=stopAfter]').count(),0);
  await p.click('#sheet [data-a=sleep][data-i="15"]');
  assert.equal((await calls('timer')).at(-1).minutes,15);
  await p.click('.odBrowse');await p.click('[data-ls=history]');
  assert.equal(await p.locator('.station24.isTuned').count(),1);
  await p.locator('[data-ls=forget]').first().click();assert.equal((await calls('stationForget')).at(-1).url,rows[4].url);
  await p.click('#mini [data-page=radio]');
  await event('boot',{options:{skinId:'classic'},voices:[],shelves:{}});
  assert.equal(await p.locator('.odStations').count(),0);
  assert.ok(await p.isDisabled('[data-ls=nextStation]')&&await p.isDisabled('[data-ls=previousStation]'));
  assert.deepEqual(errors,[]);
  console.log('Dial Android · 11 diseños, 4 formatos, energía, contador, salto, gestos y memorias FM OK');
 }finally{await browser.close()}
})().catch(err=>{console.error(err);process.exitCode=1});
