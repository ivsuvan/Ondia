const fs=require('node:fs'),path=require('node:path'),os=require('node:os');
const {_electron}=require('playwright'),assert=require('node:assert/strict');
const home=fs.mkdtempSync(path.join(os.tmpdir(),'ondia-skin-'));
const base=path.resolve(__dirname,'..');
const states=['surco','prisma','pulso','cinta','cyber','brisa','pixel','linde','winamp','classic'];
(async()=>{
 let app;
 try{
  fs.writeFileSync(path.join(home,'radio.json'),JSON.stringify({options:{theme:'dark',tray:false,autoAnalyse:false,levelMusic:false,talkIntro:false,enabled:false},shuffle:true,queue:['d1','d2','d3']}));
  app=await _electron.launch({env:{...process.env,ONDIA_TEST_DIR:home},executablePath:process.env.ELECTRON_BIN||require('electron'),
   args:['--mute-audio','--disable-gpu','--disable-background-networking','--ozone-platform=headless','--password-store=basic','--user-data-dir='+home,base]});
  const w=await app.firstWindow(),errors=[];
  w.on('pageerror',e=>{console.log(e);errors.push(e.message)});w.setDefaultTimeout(4500);
  await w.locator('.mainart').waitFor();await w.evaluate(()=>document.fonts.ready);
  const shot=name=>process.env.SHOTS_DIR?w.screenshot({path:path.join(process.env.SHOTS_DIR,'mac-'+name+'.png')}):null;
  const pop = app.waitForEvent('window',{timeout:5500});
  await w.locator('#utilities [data-act=mini]').click();
  const mini=await pop;
  mini.setDefaultTimeout(4200);
  mini.on('pageerror',e=>errors.push(e.message));
  await mini.locator('#track-title').waitFor();
  const report=[],seen=new Set();
  for(const skinId of states)for(const theme of ['dark','light']){
    const choice={skinId,theme,accent:skinId==='classic'?'coral':'auto'};
    await w.evaluate(options=>player.update(options),choice);
    await mini.waitForFunction(({skinId,theme})=>document.documentElement.matches('[data-skin='+skinId+'][data-theme='+theme+']'),choice);
    if(process.env.SHOTS_DIR)await mini.waitForTimeout(200);
    if(process.env.SHOTS_DIR)await mini.screenshot({path:path.join(process.env.SHOTS_DIR,'mini-'+skinId+'-'+theme+'.png')});
    assert(await mini.evaluate(()=>[...document.querySelectorAll('.transport .ib')].every(b=>b.getBoundingClientRect().bottom<=innerHeight+1)));
    for(const width of [920,1320]){
      await w.setViewportSize({width,height:width===920?654:820});
      for(const page of ['library','sources','dj','lyrics','settings']){
        await w.evaluate(id=>navigate(id),page);
        const inspect=await w.evaluate(()=>new Promise(resolve=>requestAnimationFrame(()=>{
          const nodes=['#stage','#rail','#upcoming','#transport','#bar','.sectionNav','.qscroll'];
          const overflow=nodes.filter(x=>{const el=document.querySelector(x);return el&&el.scrollWidth>el.clientWidth+1});
          const colors=nodes.slice(0,5).map(x=>getComputedStyle(document.querySelector(x)).background);
          resolve({overflow,colors});
        })));
        if(inspect.overflow.length)report.push({skinId,theme,width,page,overflow:inspect.overflow});
        seen.add(inspect.colors.join('|'));
        if(width===1320)await shot([page,skinId,theme].join('-'));
      }
    }
  }
  assert(seen.size>=10);
  assert.deepEqual(report,[]);
  assert.deepEqual(errors,[]);
  console.log('Mac · diez diseños en claro y oscuro, cinco vistas, dos tamaños y cambio de tema en la ventana mini');
 }finally{
  if(app)await app.close();
  fs.rmSync(home,{recursive:true,force:true});
 }
})().catch(e=>{console.error(e);process.exitCode=1})
