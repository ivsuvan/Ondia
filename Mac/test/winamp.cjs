'use strict';
const fs=require('node:fs'),path=require('node:path'),os=require('node:os');
const {_electron}=require('playwright'),assert=require('node:assert/strict');
const home=fs.mkdtempSync(path.join(os.tmpdir(),'ondia-test-winamp-'));
const base=path.resolve(__dirname,'..');
(async()=>{
 let app;
 try{
  fs.writeFileSync(path.join(home,'radio.json'),JSON.stringify({options:{skinId:'classic',accent:'auto',theme:'dark',tray:false,autoAnalyse:false,levelMusic:false,talkIntro:false,fade:0,enabled:false},queue:['d1','d2','d3']}));
  app=await _electron.launch({env:{...process.env,ONDIA_TEST_DIR:home},executablePath:process.env.ELECTRON_BIN||require('electron'),
   args:['--mute-audio','--disable-gpu','--disable-background-networking','--ozone-platform=headless','--password-store=basic','--user-data-dir='+home,base]});
  const w=await app.firstWindow(),errors=[];
  w.on('pageerror',e=>{console.log(e);errors.push(e.message)});w.setDefaultTimeout(4500);
  await w.locator('#rail .navlink').first().waitFor();
  await w.locator('#rail [data-id=settings]').click();
  await w.locator('.jumpRow[data-id=look]').click();
  await w.locator('[data-act=skin][data-id=winamp]').click();
  await w.locator('#stage button[data-act=nav][data-id=radio]').click();
  await w.evaluate(()=>document.fonts.ready);
  await w.waitForSelector('.wa-mac');
  const key=name=>w.locator('[data-amp="'+name+'"]').first();
  const tap=name=>key(name).click();
  const setRange=(name,n)=>w.evaluate(([name,n])=>{
   const range=document.querySelector('[data-wa-range="'+name+'"]');
   range.value=n;for(const type of ['input','change'])range.dispatchEvent(new Event(type,{bubbles:true}))
  },[name,n]);
  await tap('play');
  await w.waitForFunction(()=>player.isPlaying&&player.ampLevels()?.some(n=>n>0));
  assert.deepEqual(await w.evaluate(()=>player.ampInfo()),{kbps:128,khz:44.1,channels:2});
  const pan=await w.evaluate(async()=>{
    const {master,ctx}=player.castSource(),split=ctx.createChannelSplitter(2);
    const meters=[ctx.createAnalyser(),ctx.createAnalyser()];
    master.connect(split);meters.forEach((meter,n)=>split.connect(meter,n));
    const result=[];
    for(const value of [-100,100,0]){
      player.update({ampBalance:value});
      await new Promise(resolve=>setTimeout(resolve,240));
      result.push(meters.map(meter=>{
        const samples=new Float32Array(meter.fftSize);meter.getFloatTimeDomainData(samples);
        return Math.max(...samples.map(Math.abs))>.00001
      }))
    }
    master.disconnect(split);split.disconnect();return result
  });
  assert.deepEqual(pan,[[true,false],[false,true],[true,true]]);
  await w.evaluate(()=>{
    const select=document.querySelector('.wa-presets select');
    select.value='Rock';select.dispatchEvent(new Event('change',{bubbles:true}))
  });
  assert.equal(await w.evaluate(()=>player.options.ampOn),true);
  await setRange('-1',-5);await setRange('5',6);await setRange('pan',-22);await setRange('vol',63);
  assert.deepEqual(await w.evaluate(()=>{const o=player.options;return [o.ampPre,o.ampBands[5],o.ampBalance,o.volume]}),[-5,6,-22,.63]);
  await setRange('seek',20000);
  await w.waitForFunction(()=>player.ms>=20000&&player.ms<23000);
  await tap('clock');assert.equal(await w.locator('.wa-time').getAttribute('data-value').then(s=>s[0]),'-');
  await tap('meter');await tap('on');assert.equal(await w.evaluate(()=>player.options.ampOn),false);
  await tap('next');await w.waitForFunction(()=>player.index===1);
  assert.match(await w.locator('.wa-song').getAttribute('aria-label'),/Kilómetro azul/);
  await tap('stop');await w.waitForFunction(()=>!player.isPlaying&&player.ms===0);
  await tap('play');await tap('pause');await tap('pause');
  await tap('eq');await tap('eq');await tap('plOpen');await tap('plOpen');
  await tap('sound');await w.locator('#modal [data-tune=ampBand5]').waitFor();await w.keyboard.press('Escape');
  await w.evaluate(()=>navigate('library'));
  const box=await w.locator('#seek').boundingBox();
  await w.mouse.move(box.x+box.width*.22,box.y+box.height/2);
  await w.mouse.down();
  await w.mouse.move(box.x+box.width*.7,box.y+box.height/2,{steps:10});
  await w.mouse.up();
  const fraction=await w.evaluate(()=>player.ms/player.duration);
  assert.ok(fraction>.61&&fraction<.78,'Seek '+fraction);
  await w.evaluate(()=>{player.update({skinId:'classic'});navigate('radio')});
  await w.waitForSelector('.mainart');
  assert.equal(await w.evaluate(()=>player.ampLevels()),null);
  await w.evaluate(()=>player.update({skinId:'winamp'}));
  await w.waitForFunction(()=>player.ampLevels()?.some(n=>n>0));
  await w.waitForSelector('.wa-mac');
  assert.deepEqual(errors,[]);
  console.log('Mac · Winamp, mezcla de audio, ecualizador, balance, lista, seek y reversibilidad comprobados.');
 }finally{if(app)await app.close();fs.rmSync(home,{recursive:true,force:true})}
})().catch(err=>{console.error(err);process.exitCode=1});
