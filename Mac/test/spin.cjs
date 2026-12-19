const fs=require('node:fs'),path=require('node:path'),os=require('node:os');
const {_electron}=require('playwright'),assert=require('node:assert/strict');
const home=fs.mkdtempSync(path.join(os.tmpdir(),'ondia-skin-'));
const base=path.resolve(__dirname,'..');
const states=['surco','prisma','pulso','cinta','classic'];
(async()=>{
 let app;
 try{
  fs.writeFileSync(path.join(home,'radio.json'),JSON.stringify({options:{theme:'dark',tray:false,autoAnalyse:false,skinId:"surco",beatMix:false,mixSeconds:8,mixLimit:8,wideMix:true,fade:0,levelMusic:false,talkIntro:false,enabled:false},shuffle:false,queue:['d1','d3','d2']}));
  app=await _electron.launch({env:{...process.env,ONDIA_TEST_DIR:home},executablePath:process.env.ELECTRON_BIN||require('electron'),
   args:['--mute-audio','--autoplay-policy=no-user-gesture-required','--disable-gpu','--disable-background-networking','--ozone-platform=headless','--password-store=basic','--user-data-dir='+home,base]});
  const w=await app.firstWindow(),errors=[];
  w.on('pageerror',e=>errors.push(e.message));
  await w.locator('.groove').waitFor();
  await w.evaluate(()=>{
    const vinyl=player.vinyl;
    window.spins=[];
    player.vinyl=command=>{const accepted=vinyl(command);spins.push({...command,accepted});return accepted};
  });
  await w.locator('#transport button[data-act=toggle]').click();
  await w.waitForFunction(()=>player.ms>1200);
  const box=await w.locator('.groove').boundingBox();
  const at=a=>w.mouse.move(box.x+box.width*(.5+.39*Math.cos(a)),box.y+box.height*(.5+.39*Math.sin(a)));
  await at(0);await w.mouse.down();await w.waitForTimeout(300);
  const pos=await w.evaluate(()=>player.ms);
  await w.waitForTimeout(160);
  assert.equal(await w.evaluate(()=>player.ms),pos);
  for(let i=1;i<=12;i++){await at(-i*Math.PI/12);await w.waitForTimeout(16)}
  await w.waitForTimeout(90);
  const back=await w.evaluate(()=>player.ms);
  assert(Math.abs(back-pos+900)<2,[pos,back]);
  for(let i=-11;i<=7;i++){await at(i*Math.PI/12);await w.waitForTimeout(16)}
  await w.mouse.up();await w.waitForTimeout(440);
  const actions=await w.evaluate(()=>spins);
  assert(actions.every(e=>e.accepted));
  assert.equal(actions.at(-1).phase,'release');
  assert.equal(actions.at(-1).delta,525);
  assert.equal(await w.locator('.mainart').count(),1);
  assert.equal(await w.locator('.vinylTouch').count(),0);
  assert((await w.evaluate(()=>player.ms))>pos+525);
  assert.deepEqual(errors,[]);
  console.log('Surco · el ratón frena, retrocede, acelera y suelta sin abrir la letra',pos,back,actions.at(-1));
 }finally{
  if(app)await app.close().catch(()=>{});
  fs.rmSync(home,{recursive:true,force:true});
 }
})().catch(e=>{console.error(e);process.exitCode=1});
