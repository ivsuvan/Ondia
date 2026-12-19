const fs=require('node:fs'),path=require('node:path'),os=require('node:os');
const {_electron}=require('playwright'),assert=require('node:assert/strict');
const home=fs.mkdtempSync(path.join(os.tmpdir(),'ondia-skin-'));
const base=path.resolve(__dirname,'..');
const states=['surco','prisma','pulso','cinta','cyber','brisa','pixel','linde','classic'];
(async()=>{
 let app;
 try{
  fs.writeFileSync(path.join(home,'radio.json'),JSON.stringify({options:{theme:'dark',tray:false,autoAnalyse:false,levelMusic:false,talkIntro:false,enabled:false},shuffle:true,queue:['d1','d2','d3']}));
  app=await _electron.launch({env:{...process.env,ONDIA_TEST_DIR:home},executablePath:process.env.ELECTRON_BIN||require('electron'),
   args:['--mute-audio','--disable-gpu','--disable-background-networking','--ozone-platform=headless','--password-store=basic','--user-data-dir='+home,base]});
  const w=await app.firstWindow(),errors=[];
  w.on('pageerror',e=>{console.log(e);errors.push(e.message)});w.setDefaultTimeout(4500);
  await w.locator('.mainart').waitFor();await w.evaluate(()=>document.fonts.ready);
  const nav=id=>w.locator('#rail button[data-id="'+id+'"]').click();
  const open=id=>w.locator('.jumpRow[data-id="'+id+'"]').click();
  const shot=name=>process.env.SHOTS_DIR?w.screenshot({path:path.join(process.env.SHOTS_DIR,'mac-'+name+'.png')}):null;
  await w.setViewportSize({width:1320,height:820});
  await w.locator('#transport button[data-act=toggle]').click();
  await nav('settings');await open('connection');
  await w.selectOption('[data-opt=streamCache]','3');assert.equal(await w.evaluate(()=>player.options.streamCache),3);
  await nav('settings');await open('beat');
  for(let k of ['wideMix','djShuffle']) {
   await w.locator('[data-id="'+k+'"]').first().click();
   assert.equal(await w.evaluate(k=>player.options[k],k),false);await w.locator('[data-id="'+k+'"]').first().click();
  }
  await w.locator('#mixDock [data-id=beatMix]').click();
  await shot('mix');
  for(let k of states){
   await nav('settings');await open('look');await w.locator('[data-act=skin][data-id='+k+']').click();
   assert.equal(await w.evaluate(()=>player.options.skinId),k);
   if(k==='surco')await shot('look');
   await w.locator('#stage button[data-act=nav][data-id=radio]').click();
   for(let [width,height] of [[1320,820],[1440,890],[960,640],[1070,700]]){
    await w.setViewportSize({width,height});
    await w.waitForTimeout(80);
    const q=await w.evaluate(()=>{
     let bad=[];
     const container=document.querySelector('#stage'),r=container.getBoundingClientRect();
     if(container.scrollWidth>container.clientWidth+1||container.scrollHeight>container.clientHeight+1)bad.push(['container',container.scrollWidth-container.clientWidth,container.scrollHeight-container.clientHeight]);
     for(const s of ['#strip','.htitle','.heroTop','.mainart','.heroActions']){
      const el=document.querySelector(s),b=el.getBoundingClientRect();
      if(b.width>0&&(b.left<r.left-1||b.right>r.right+1||b.top<r.top-1||b.bottom>r.bottom+1))bad.push([s,b.y,b.bottom,b.x,b.right])
     }
     return bad
    });
    assert.deepEqual(q,[],k+' a '+width+' px');
    if(width!==1070)await shot(k+width);
   }
  }
  await w.locator('.arcSteps button').last().click();
  await w.waitForFunction(()=>player.index===2);
  assert.equal(await w.locator('.arcSteps [aria-current=step]').innerText(),'Cierre');
  await w.evaluate(()=>player.saveNow());
  const readSaved=()=>JSON.parse(fs.readFileSync(path.join(home,'radio.json')));
  for(let j=0;j<50&&readSaved().index!==2;j++)await w.waitForTimeout(60);
  const state=readSaved();
  assert.equal(state.options.streamCache,3);
  assert.equal(state.options.skinId,'classic');
  assert.equal(state.index,2);
  assert.deepEqual(errors,[]);
  console.log('App version',await app.evaluate(({app})=>app.getVersion()),'playing',await w.evaluate(()=>player.isPlaying));
 }finally{if(app)await app.close();fs.rmSync(home,{recursive:true,force:true})}
})().catch(e=>{console.error(e);process.exitCode=1})
