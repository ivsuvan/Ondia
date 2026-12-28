// Ejecutar con node y Playwright. El directorio y el servicio son locales a la prueba.
const {chromium}=require('playwright'),fs=require('fs'),path=require('path'),assert=require('node:assert/strict');
const dir=path.resolve(__dirname,'../../app/src/main/assets');
const labels=['En el aire','Mi DJ','Biblioteca','Radio FM','Ajustes'];
const skins=['classic','surco','cinta','pulso','prisma','winamp','ipod','cyber','brisa','pixel','linde'];
const tracks=JSON.parse(fs.readFileSync(dir+'/demo/tracks.json'));
const activity=fs.readFileSync(path.join(dir,'../java/es/ivsu/ondia/MainActivity.java'),'utf8');
const selector=activity.match(/!!document.querySelector\('([^']+)'\)/)[1];
const live={station:'Radio del Parque',stationInfo:'España · Jazz · MP3 128 kb/s',stationUrl:'https://example.invalid/stream',playing:true,duration:0};
const rows=['Radio del Parque','Radio del Mar','Jazz Mediterráneo','Radio de la Sierra'].map((name,i)=>({name,url:'https://example.invalid/stream'+(i||''),country:'ES',codec:'MP3',bitrate:128,tags:'jazz,blues'}));
(async()=>{
 const b=await chromium.launch({executablePath:process.env.CHROMIUM||undefined,args:['--no-sandbox','--disable-gpu']});
 const errors=[],issues=[];
 try{
 const p=await b.newPage({viewport:{width:390,height:820},isMobile:true,deviceScaleFactor:1});
 p.setDefaultTimeout(3000);
 p.on('pageerror',e=>{errors.push(e.message);console.log(String(e.stack).slice(0,300))});
 await p.route('**/*',r=>{
   const fname=new URL(r.request().url()).pathname.slice(1),loc=path.join(dir,fname);
   return !fs.existsSync(loc)||fname==='favicon.ico'?r.fulfill({status:204}):r.fulfill({path:loc})
 });
 await p.addInitScript(()=>{window.calls=[];window.Ondia={send:c=>calls.push(JSON.parse(c))}});
 async function boot(station,sk='classic'){
  await p.goto('https://ondia.invalid/index.html');
  assert.equal(await p.locator(selector).count(),0);
  await p.evaluate(({tracks,station,sk})=>{
   receive('tracks',tracks);
   receive('boot',{options:{skinId:sk,theme:'dark',accent:'auto',enabled:true,beatMix:true},credentials:{},shelves:{},styles:{},voices:[],chip:{enabled:true,supported:true}});
   receive('queue',{index:0,ids:tracks.map(t=>t.id),shuffle:true,blocks:{},repeat:1});
   window.testState={playing:false,index:0,id:'d1',duration:60000,position:0,...station};
   receive('state',testState)
  },{tracks,station,sk});
  assert.equal(await p.locator(selector).count(),1);
  assert.deepEqual(await p.locator('#nav b').allTextContents(),labels)
 }
 const last=action=>p.evaluate(a=>calls.findLast(x=>x.action===a),action);
 const result=(request,extra)=>p.evaluate(o=>receive('stationResult',o),{request,...extra});
 const countries=()=>p.evaluate(()=>receive('stationCountries',{ES:'España',IT:'Italia',MX:'México',GB:'Reino Unido',US:'Estados Unidos'}));
 const click=key=>p.click('[data-ls='+key+']');
 await boot({},'ipod');
 assert.deepEqual((await p.locator('#cwMenu .cwList button').allTextContents()).slice(0,5),labels);
 await boot({});
 assert.equal(await last('stationSearch'),undefined);
 await p.click('#nav [data-page=fm]');
 await countries();
 assert.match(await p.textContent('.fmNotice'),/solo funcionan con conexión a internet/);
 const initial=await last('stationSearch');
 assert.equal(initial.country,'ES');
 await p.selectOption('#fmCountry','MX');await p.selectOption('#fmGenre','rock');
 await p.fill('#radioQuery','Estéreo');await p.press('#radioQuery','Enter');
 const search=await last('stationSearch');
 assert.deepEqual([search.country,search.genre,search.query,search.offset],['MX','rock','Estéreo',0]);
 await result(search.request,{rows:[rows[0],rows[0],{url:'http://example.invalid',name:'HTTP'}],next:50});
 await result(initial.request,{rows:[]});
 assert.equal(await p.locator('.station24').count(),1);
 await click('moreFM');const more=await last('stationSearch');assert.equal(more.offset,50);
 await result(more.request,{rows:[rows[0],rows[1]]});assert.equal(await p.locator('.station24').count(),2);
 await p.locator('.star').first().click();await click('saved');
 assert.equal(await p.locator('.station24').count(),1);
 await p.selectOption('#fmCountry','MX');assert.equal(await p.locator('.station24').count(),0);
 await click('clearFM');await click('play');
 assert.equal((await last('stationPlay')).url,live.stationUrl);
 await p.evaluate(l=>receive('state',{...testState,...l}),live);
 await p.click('.station24.isTuned [data-ls=play]');assert(await last('toggle'));
 await p.click('#mini [data-page=radio]');await p.click('[data-a=c24Radio]');
 await click('directory');
 assert.equal(await p.inputValue('#fmCountry'),'MX');
 assert.equal(await p.inputValue('#radioQuery'),'Estéreo');
 await click('clearFM');const all=await last('stationSearch');
 assert.deepEqual([all.country,all.genre,all.query],['','','']);
 await result(all.request,{error:'Comprueba tu conexión a internet.'});await click('retryFM');
 await result((await last('stationSearch')).request,{rows});
 await p.selectOption('#fmCountry','ES');
 await p.selectOption('#fmGenre','jazz');
 await result((await last('stationSearch')).request,{rows});
 await p.click('#nav [data-page=library]');await p.click('#nav [data-page=fm]');
 assert.equal(await p.inputValue('#fmGenre'),'jazz');
 assert.equal(await p.locator('.station24').count(),4);
 console.log('Filtros, navegación, favoritos, paginación, errores y respuestas atrasadas OK');
 for(const [width,height] of [[320,440],[320,600],[480,472],[550,800],[568,320],[600,850],[360,780],[390,820],[412,860],[680,320],[860,406],[768,980],[1000,720]]){
  await p.setViewportSize({width,height});
  for(const id of skins){
   await p.evaluate(async id=>{
     settings.skinId=id;settings.theme=innerWidth===360||innerWidth===600?'light':'dark';skin();render(true);
     await document.fonts.ready;
     await new Promise(resolve=>requestAnimationFrame(()=>requestAnimationFrame(resolve)))
   },id);
   const broken=await p.evaluate(()=>{
    const nav=document.querySelector('#nav'),n=nav.getBoundingClientRect(),main=document.querySelector('#main');
    let failures=[];
    const buttons=Array.from(nav.querySelectorAll('button'));
    if(buttons.map(b=>b.dataset.page).join()!=='radio,mic,library,fm,settings')failures.push('Orden');
    const rail=['wide','book'].includes(document.body.dataset.layout);
    const first=buttons[0].getBoundingClientRect();
    for(const a of buttons){
     const t=a.querySelector('b'),r=a.getBoundingClientRect();
     if(Math.abs(r.width-first.width)>.05||Math.abs(r.height-first.height)>.05||
        Math.abs(rail?r.x-first.x:r.y-first.y)>.05)failures.push('Medidas distintas '+t.textContent);
     // El peso de la tipografía puede cambiar al activar cada pestaña.
     const selected=a.classList.contains('active');
     for(const active of [false,true]){
      a.classList.toggle('active',active);
      const s=t.getBoundingClientRect();
      if(t.scrollWidth>t.clientWidth+1||s.left<r.left-1||s.right>r.right+1||r.bottom>n.bottom+1||r.right>n.right+1||s.bottom>r.bottom+1||r.width<43||r.height<40)
       failures.push(t.textContent+' '+Math.round(s.width)+'/'+Math.round(r.width)+'x'+Math.round(r.height));
     }
     a.classList.toggle('active',selected)
    }
    if(main.scrollWidth>main.clientWidth+1)failures.push('Ancho '+main.scrollWidth+'/'+main.clientWidth);
    const tabs=document.querySelector('.fmTabs');
    if(tabs.scrollWidth>tabs.clientWidth+1)failures.push('Pestañas');
    return failures
   });
   if(broken.length)issues.push([width,id,broken]);
   if(process.env.FM_SHOTS&&[320,360,390,680].includes(width))await p.screenshot({path:process.env.FM_SHOTS+'/'+id+width+'.png'});
  }
 }
 if(issues.length)console.log(JSON.stringify(issues));
 for(const id of skins){
   await boot(live,id);
   assert.equal(await p.locator('.stationPage24 h1').textContent(),live.station);
   assert.equal(await last('stationPlay'),undefined);
   await p.click('[data-a=c24Radio]');await p.click('#mini [data-a=c24Stop]');
   assert(await last('stationStop'));
 }
 console.log('Reapertura de la actividad con emisora ya en marcha OK');
 assert.deepEqual(errors,[]);assert.equal(issues.length,0);
 console.log('Los 11 diseños en 13 formatos OK');
 }finally{await b.close()}
})().catch(err=>{console.error(err);process.exitCode=1});
