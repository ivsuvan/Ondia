// node extras/test-listening/story_audio.cjs · Playwright con Chromium o la variable CHROMIUM.
// Playwright controla la interfaz real. Solo se simulan las respuestas de Android.
'use strict';
const {chromium}=require('playwright');
const assert=require('node:assert/strict'),fs=require('node:fs'),path=require('node:path');
const dir=path.resolve(__dirname,'../../app/src/main/assets');
const tracks=JSON.parse(fs.readFileSync(path.join(dir,'demo/tracks.json')));
tracks[2].title+=' <b>directo</b> '+'sinespacios'.repeat(16);
const clips=[['d3'],['d1'],['d1'],['d2','d3'],['d2','d1']];

(async()=>{
 const browser=await chromium.launch({executablePath:process.env.CHROMIUM||undefined,args:['--no-sandbox','--disable-gpu']});
 try{
  const page=await browser.newPage({viewport:{width:390,height:820},isMobile:true,hasTouch:true});
  const errors=[],media=[];
  page.setDefaultTimeout(4000);
  page.on('pageerror',e=>errors.push(e.message));
  await page.route('**/*',route=>{
   const url=new URL(route.request().url()),file=path.join(dir,url.pathname);
   if(route.request().resourceType()==='media')media.push(url.pathname);
   if(url.origin!=='https://ondia.invalid'||!fs.existsSync(file))return route.fulfill({status:404});
   return route.fulfill({path:file});
  });
  await page.clock.install();
  await page.addInitScript(()=>{
   window.calls=[];
   window.Ondia={send:s=>calls.push(JSON.parse(s))};
  });
  await page.goto('https://ondia.invalid/index.html');
  await page.evaluate(rows=>{
   receive('tracks',rows);
   receive('boot',{options:{skinId:'classic',theme:'dark',accent:'auto'},credentials:{},shelves:{},styles:{},voices:[]});
   receive('queue',{index:0,ids:rows.map(t=>t.id),shuffle:false,blocks:{},repeat:1});
   receive('state',{playing:false,index:0,id:'d1',duration:60000,position:9100});
   changePage('library');
  },tracks);
  await page.evaluate(()=>document.fonts.ready);
  const click=key=>page.click('[data-ls='+key+']');
  const audio=()=>page.evaluate(()=>calls.filter(c=>c.action==='storyAudio'));
  const playing=async part=>{
   const c=(await audio()).at(-1);
   assert.equal(c?.op,'play','Falta la petición de audio de la historia '+(part+1));
   assert(c.request);
   assert.equal(c.part,part);
   assert.deepEqual(c.ids,clips[part]);
   assert(c.elapsed>=0&&c.elapsed<c.duration);
   assert.equal(await page.textContent('#storyCounter'),(part+1)+' / 5');
   return c;
  };
  const reply=(c,status='playing',id=c.ids[0])=>page.evaluate(r=>receive('storyAudio',r),
    {request:c.request,status,...(status==='playing'?{id}:{})});
  const track=()=>page.textContent('#storyTrack');
  const stats=()=>page.evaluate(({tracks,clips})=>{
   const {request}=calls.findLast(c=>c.action==='listeningStats');
   const rows=tracks.map((t,i)=>({...t,at:Date.now()-i*60000,n:4-i,ms:(4-i)*30000}));
   receive('listeningStats',{request,page:0,totals:{n:9,songs:3,artists:3,genres:2,ms:270000,first:Date.now()-86400000},
    id:rows,artist:[{title:tracks[0].artist,n:4,ms:120000}],genre:[{title:tracks[1].genre,n:5,ms:150000}],rows,clips});
  },{tracks,clips});
  await page.click('[data-a=c24Stats]');
  await stats();
  await click('wrapped');
  const first=await playing(0);
  await reply(first);
  assert((await track()).includes('Sal en el aire <b>directo</b>'));
  assert.equal(await page.locator('#storyTrack b').filter({hasText:'directo'}).count(),0);
  for(const [width,height,design='classic'] of [[390,820],[390,820,'winamp'],[820,390],[320,568],[350,340]]){
   await page.setViewportSize({width,height});
   await page.evaluate(async id=>{settings.skinId=id;skin();await document.fonts.ready},design);
   await page.evaluate(()=>new Promise(r=>requestAnimationFrame(()=>requestAnimationFrame(r))));
   const issues=await page.evaluate(()=>{
    const sheet=document.querySelector('#sheet'),bounds=sheet.getBoundingClientRect();
    const overflow=sheet.scrollWidth>sheet.clientWidth+1?['ancho de la pantalla']:[];
    for(const key of ['#story24','#storyTrack','#storyPause','#storySound','[data-ls=share]','[data-ls=back]']){
     const r=document.querySelector(key).getBoundingClientRect();
     if(!r.width||!r.height||r.left<bounds.left-1||r.right>bounds.right+1||r.bottom>bounds.bottom+1)overflow.push(key);
    }
    return overflow;
   });
   assert.deepEqual(issues,[],design+' '+width+'×'+height+' · elementos fuera de la vista');
  }
  await page.setViewportSize({width:390,height:820});
  await click('next');
  const second=await playing(1);
  await click('next');
  const third=await playing(2);
  assert.notEqual(third.request,second.request);
  await reply(third);
  const title=await track();
  assert(title.includes(tracks[0].title));
  await reply(first);
  await reply(second,'missing');
  assert.equal(await track(),title);
  await click('prev');
  const previous=await playing(1);
  assert.notEqual(previous.request,second.request);
  await click('next');
  await reply(await playing(2));
  await reply(previous,'interrupted');
  assert.equal(await track(),title);
  await click('music');
  assert.equal((await audio()).at(-1).op,'pause');
  const count=(await audio()).filter(x=>x.op==='play').length;
  await click('next');
  assert.equal((await audio()).filter(x=>x.op==='play').length,count);
  await click('music');
  const genre=await playing(3);
  await reply(genre,'playing','d3');
  assert((await track()).includes('Sal en el aire'));
  await page.waitForTimeout(120);
  await click('pause');
  assert.equal((await audio()).at(-1).op,'pause');
  await click('pause');
  const resumed=await playing(3);
  assert(resumed.elapsed>genre.elapsed);
  await reply(resumed);
  await click('share');
  const shared=await page.evaluate(()=>calls.findLast(c=>c.action==='shareStory'));
  assert.deepEqual(Object.keys(shared).sort(),['action','png']);
  const png=Buffer.from(shared.png,'base64');
  assert.equal(png.subarray(0,8).toString('hex'),'89504e470d0a1a0a');
  assert.deepEqual([png.readUInt32BE(16),png.readUInt32BE(20)],[1080,1920]);
  assert.equal((await audio()).at(-1).op,'pause');
  await click('pause');
  const pending=await playing(3);
  await click('back');
  assert.equal((await audio()).at(-1).op,'close');
  await reply(pending);
  assert.equal(await page.locator('#story24').count(),0);
  console.log('OK · tamaños, títulos, saltos, silencio, pausa, créditos, PNG y cierre');

  // El reloj virtual permite recorrer las cinco historias sin esperar a la red.
  await stats();
  await page.clock.pauseAt(new Date(await page.evaluate(()=>Date.now()+1000)));
  const tap=key=>page.evaluate(k=>document.querySelector('[data-ls='+k+']').click(),key);
  const advance=async ms=>{
   // La app limita a 250 ms el avance de cada fotograma al volver del segundo plano.
   while(ms>0){
    const step=Math.min(ms,200);
    await page.clock.fastForward(step);
    ms-=step;
   }
  };
  await tap('wrapped');
  const start=await playing(0);
  await advance(1200);
  assert.equal(await page.locator('.storyBars i').first().evaluate(i=>parseFloat(i.style.getPropertyValue('--played'))),0);
  await reply(start,'missing');
  assert(!(await track()).includes('Sal en el aire'));
  for(let i=0;i<5;i++){
   const c=await playing(i);
   if(i)await reply(c);
   await advance(c.duration+32);
  }
  const end=(await audio()).length;
  await advance(start.duration+32);
  assert.equal((await audio()).length,end);
  assert.equal(await page.textContent('#storyCounter'),'5 / 5');
  await tap('pause');
  const replay=await playing(0);
  assert.notEqual(start.request,replay.request);
  await reply(replay,'interrupted');
  const interrupted=(await audio()).length;
  await advance(start.duration+32);
  assert.equal((await audio()).length,interrupted);
  await tap('pause');
  const timeout=await playing(0);
  await advance(5200);
  assert.equal((await audio()).at(-1).op,'pause');
  const unavailable=await track();
  await reply(timeout);
  assert.equal(await track(),unavailable);
  await advance(timeout.duration);
  const next=await playing(1);
  await reply(next,'busy');
  assert.equal(await page.getAttribute('#storySound','aria-pressed'),'true');
  await tap('next');
  assert.equal((await audio()).at(-1).op,'pause');
  await tap('music');
  await reply(await playing(2));
  await page.evaluate(()=>{
   Object.defineProperty(document,'hidden',{configurable:true,value:true});
   document.dispatchEvent(new Event('visibilitychange'));
   delete document.hidden;
  });
  assert.equal((await audio()).at(-1).op,'pause');
  await page.evaluate(()=>goBack());
  assert.equal((await audio()).at(-1).op,'close');
  assert.deepEqual(await page.evaluate(()=>calls.filter(c=>['play','toggle','seek','next','prev','jump'].includes(c.action))),[]);
  assert.deepEqual(media,[]);
  assert.deepEqual(errors,[]);
  console.log('OK · avance y fin automáticos, repetición, demora, audio ocupado, interrupción, segundo plano y Atrás');
 }finally{await browser.close()}
})().catch(err=>{console.error(err);process.exitCode=1});
