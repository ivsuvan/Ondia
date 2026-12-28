// Pruebas del WebView y de escritorio con puentes simulados. Sin red ni cuentas.
const {chromium}=require('playwright'),fs=require('fs'),path=require('path'),assert=require('node:assert/strict');
(async()=>{
 const b=await chromium.launch({executablePath:process.env.CHROMIUM || undefined,args:['--no-sandbox','--disable-gpu']});
 try{
 for(const android of process.env.ANDROID_ONLY?[true]:[true,false]){
 const dir=path.resolve(__dirname,android?'../../app/src/main/assets':'../../../Mac/ui');
 const tracks=JSON.parse(fs.readFileSync(dir+'/demo/tracks.json'));
 const p=await b.newPage({viewport:android?{width:390,height:820}:{width:1250,height:840},isMobile:android,deviceScaleFactor:1}),errors=[];
 p.setDefaultTimeout(3300);
 p.on('pageerror',e=>{errors.push(e.message);console.log(String(e.stack).slice(0,320))});
 p.on('console',m=>{if(m.type()==='error')console.log(m.text().slice(0,210))});
 await p.route('**/*',r=>{
   const fname=new URL(r.request().url()).pathname.slice(1),loc=path.join(dir,fname);
   if(fname==='audio/d1'||fname==='audio/d2')return r.fulfill({path:path.join(dir,'demo/1.mp3')});
   return !fs.existsSync(loc)||fname==='favicon.ico'?r.fulfill({status:204}):r.fulfill({path:loc})
 });
 await p.addInitScript(({android,tracks})=>{
   window.calls=[];
   if(android)window.Ondia={send:c=>calls.push(JSON.parse(c))};
   else window.api={on(){},async call(action,input){
    calls.push({action,...input});
    if(action==='boot')return {tracks,state:{options:{enabled:false,autoAnalyse:false,talkIntro:false,levelMusic:false,skinId:'cyber'}},models:{},config:{locked:[],keys:{}},platform:'darwin'};
    if(action==='stationSearch')return [{name:'Emisora',url:'https://example.invalid/audio.mp3'}];
    return {};
   }};
 },{android,tracks});
 await p.goto('https://ondia.invalid/index.html');
 if(android)await p.evaluate(t=>{
  receive('tracks',t);
  receive('boot',{options:{skinId:'surco',theme:'dark',accent:'auto',enabled:true,beatMix:true},credentials:{},shelves:{},styles:{},voices:[],chip:{enabled:true,supported:true}});
  window.q={index:0,ids:t.map(t=>t.id),shuffle:true,blocks:{},sessionMood:'Apertura',repeat:1};
  window.testState={playing:false,index:0,id:'d1',duration:60000,position:0};
  receive('queue',q);receive('state',testState);
 },tracks);
 await p.evaluate(()=>document.fonts.ready);
 if(!android){
   console.log(await p.evaluate(()=>document.querySelector('#stage').textContent.slice(0,200)));
   for(const sk of ['cyber','brisa','linde','pixel','ipod','surco']){
    await p.evaluate(sk=>{o().skinId=sk;draw()},sk);await p.waitForTimeout(300);

   }
   await p.evaluate(()=>{p.play()});await p.waitForFunction(()=>p.songMs>2300);await p.evaluate(()=>p.pause());
   console.log('Mac clock',await p.evaluate(()=>p.songMs))
 }else{
   for(let ms of [0,30000,60000]){
    await p.evaluate(v=>{progress(v)},ms);await p.waitForTimeout(700);
    const tilt=await p.evaluate(()=>parseFloat(document.querySelector('.platter').style.getPropertyValue('--tilt')));
    const r=Math.sqrt(53.2**2+59.5**2-2*53.2*59.5*Math.cos((38.7-tilt)*Math.PI/180));
    assert(Math.abs(r-(41.4-19.55*ms/60000))<.1);
    await p.screenshot({path:'test24/arm-'+ms+'.png'})
   }
   await p.evaluate(()=>changePage('library'));

 }
 await p.click(android?'[data-a=c24Stats]':'[data-id=stats24]');
 if(android)await p.evaluate(()=>{
   const {request}=calls.findLast(x=>x.action==='listeningStats');
   const r=[{title:'La luz del patio',artist:'Sira Nilo',n:16,at:Date.now(),ms:540421}];
   receive('listeningStats',{request,page:0,totals:{n:21,songs:4,artists:3,genres:2,ms:9803422,first:Date.now()-1e8},id:r,genre:[{title:'Neo soul',n:17,ms:540421}],artist:[{title:'Sira Nilo',n:16,ms:540421}],rows:r});
 });
 await p.waitForTimeout(360);
 console.log(await p.evaluate(()=>document.querySelector('.c24')?.textContent.slice(0,100)));
 await p.click('[data-ls=wrapped]');await p.waitForTimeout(430);
 console.log('story size',await p.locator('#story24').boundingBox());

 for(let i=0;i<5;i++){
  const before=await p.evaluate(()=>calls.filter(x=>x.action==='shareStory').length);
  await p.click('[data-ls=share]');
  assert.equal(await p.evaluate(()=>calls.filter(x=>x.action==='shareStory').length),before+1);
  assert(await p.evaluate(()=>calls.findLast(x=>x.action==='shareStory')?.png.startsWith('iVBOR')));
  await p.click('[data-ls=next]');
 }
 await p.click(android?'#sheet [data-a=close]':'#modal [data-act=close]');
 await p.click(android?'#nav [data-page=fm]':'[data-id=stations24]');
 if(!android)await p.click('[data-ls=popular]');
 if(android)await p.evaluate(()=>receive('stationResult',{request:calls.findLast(x=>x.action==='stationSearch').request,rows:[{name:'Emisora',url:'https://example.invalid/audio.mp3'}]}));
 await p.click('[data-ls=fav]');await p.click('[data-ls=saved]');await p.click('[data-ls=url]');
 await p.fill('#stationUrl','https://radio.example.org/audio');await p.click('[data-ls=add]');
 assert.equal(await p.locator('.station24').count(),2);
 if(android){
   await p.click('[data-ls=play][data-i="0"]');await p.evaluate(()=>receive('state',{...testState,station:'Mi estación',playing:true}));
   await p.evaluate(()=>changePage('radio'));await p.click('[data-a=c24Stop]');
 }
 assert.deepEqual(errors,[]);console.log(android?'Android OK':'Mac OK');
 await p.close()
 }
 }finally{await b.close()}
})().catch(e=>{console.error(e);process.exitCode=1})
