// Navega con todos los recursos reales de la app. El único doble es el puente Android.
// CHROMIUM=/ruta/chromium node extras/test-writer/integration.cjs
'use strict';
const {chromium}=require('playwright');
const path=require('node:path');
const assert=require('node:assert/strict');
const root=path.resolve(__dirname,'../../app/src/main/assets');
(async function(){
 const browser=await chromium.launch({executablePath:process.env.CHROMIUM || '/usr/bin/chromium',args:['--no-sandbox']});
 try{
  const page=await browser.newPage({viewport:{width:390,height:844},hasTouch:true,isMobile:true});
  page.setDefaultTimeout(3800);
  const errors=[];
  page.on('pageerror',e=>{errors.push(e.message);console.error(e.message)});
  await page.route('**/*',async route=>{
   const url=new URL(route.request().url()),file=path.resolve(root,'.'+url.pathname);
   if(url.hostname!=='localhost'||!file.startsWith(root+path.sep)||!/\.(?:css|js|html|ttf|svg|png|woff2?)$/.test(file))return route.abort();
   await route.fulfill({path:file});
  });
  await page.addInitScript(()=>{
   window.sent=[];
   window.Ondia={lyricsLanguage:()=> 'es-ES',send:raw=>sent.push(JSON.parse(raw))};
  });
  await page.goto('http://localhost/index.html');
  await page.evaluate(()=>{
   const tracks=[
    {id:'item1',title:'Demo uno',artist:'Nubes',genre:'Indie',album:'Niebla',duration:79000,src:'local'},
    {id:'item2',title:'Demo dos',artist:'Sol',genre:'Soul',album:'Bruma',duration:87000,src:'local'}
   ];
   receive('tracks',tracks);
   receive('boot',{credentials:{openai:true,gemini:true},options:{engine:'direct'},voices:[],shelves:{fav:[],lists:[],tags:{}}});
   receive('queue',{ids:tracks.map(t=>t.id),index:0,shuffle:false,repeat:1});
   receive('state',{id:'item1',index:0,duration:79000,playing:true,position:1000});
  });
  const button=(name,attr='')=>page.locator('[data-a="'+name+'"]'+attr).first();
  const ly=name=>page.locator('[data-ly="'+name+'"]').first();
  const tab=name=>button('tab','[data-page="'+name+'"]').click();
  const filter=name=>button('filter','[data-value="'+name+'"]').click();
  const last=action=>page.evaluate(action=>sent.filter(c=>c.action===action).at(-1),action);
  await tab('library');
  await button('menu','[data-id="item1"]').click();
  await button('c24Tag').click();
  await page.fill('#tagEntry','Carretera');await page.press('#tagEntry','Enter');
  await page.fill('#tagEntry','carretéra');await button('c24Add').click();
  assert.equal(await page.locator('[data-a=c24Drop]').count(),1);
  await page.fill('#tagEntry','<Noche>');await button('c24Save').click();
  const saved=await last('shelves');
  assert.deepEqual(saved.value.tags.item1,['Carretera','<Noche>']);
  await page.evaluate(s=>receive('shelves',s),saved.value);
  await filter('tags');
  await button('group','[data-value="Carretera"]').click();
  assert.equal(await page.locator('#results .catalogSongs .track').count(),1);
  await filter('lists');
  await button('c24Ask').click();
  assert.match(await page.locator('#sheet').innerText(),/OpenAI/);
  await button('c24Example').click();
  assert.ok((await page.inputValue('#musicWish')).length>0);
  await page.fill('#wishSize','2');await button('c24Send').click();
  const first=await last('djList');assert.equal(first.count,2);
  assert.equal(first.provider,'OpenAI');
  await button('close').click();
  assert.equal((await last('writerCancel')).request,first.request);
  await button('c24Ask').click();await button('c24Send').click();
  const second=await last('djList');
  await page.evaluate(request=>receive('writerResult',{kind:'djList',request,ids:['item1'],title:'Tarde'}),first.request);
  assert.equal(await page.locator('#proposalName').count(),0);
  await page.evaluate(request=>receive('writerResult',{kind:'djList',request,ids:['item2','item1'],title:'Niebla',provider:'OpenAI'}),second.request);
  assert.equal(await page.inputValue('#proposalName'),'Niebla');
  await button('c24Keep').click();
  assert.deepEqual((await last('shelves')).value.lists[0].ids,['item2','item1']);
  await tab('radio');await button('lyrics').click();
  await page.evaluate(()=>receive('lyrics',{id:'item1',text:'[00:01.00]Test file\n[00:07.00]Sample'}));
  await ly('translate').click();
  assert.match(await page.locator('.ly-pop').innerText(),/OpenAI/);
  await ly('confirmLanguage').click();
  const job=await last('translateLyrics');assert.equal(job.id,'item1');assert.equal(job.text,undefined);
  assert.equal(job.provider,'OpenAI');
  assert.equal(job.language,'es-ES');
  await page.evaluate(job=>receive('writerResult',{...job,kind:'translateLyrics',text:'[00:01.00]Archivo\n[00:07.00]Muestra'}),job);
  assert.equal(await page.locator('.ly-current .lyric-source').innerText(),'Test file');
  assert.equal(await page.locator('.ly-current .lyric-note').innerText(),'(Archivo)');
  await page.evaluate(()=>receive('tick',7200));
  assert.equal(await page.locator('.ly-current .lyric-source').innerText(),'Sample');
  assert.equal(await page.locator('.ly-current .lyric-note').innerText(),'(Muestra)');
  await ly('translate').click();
  assert.equal(await page.locator('.ly-current').innerText(),'Sample');
  await ly('close').click();
  await page.evaluate(()=>receive('options',{engine:'eleven',elevenWriter:'gemini'}));
  await tab('mic');await button('c24Ask').click();
  assert.match(await page.locator('#sheet').innerText(),/Gemini/);
  await page.fill('#musicWish','Madrugar');await button('c24Send').click();
  const third=await last('djList');
  assert.equal(third.provider,'Gemini');
  await page.evaluate(request=>receive('writerResult',{kind:'djList',request,error:'Prueba de error'}),third.request);
  assert.match(await page.locator('#sheet [role=alert]').innerText(),/Prueba de error/);
  assert.equal(await page.inputValue('#musicWish'),'Madrugar');
  await button('close').click();
  // Distintos motores de voz mantienen el modelo que el usuario eligió para los guiones.
  for(const options of [{engine:'magnific',magWriter:true},{engine:'studio',studioWriter:true},{engine:'eleven',elevenWriter:'openai'}]){
   await page.evaluate(options=>receive('options',options),options);
   await button('c24Ask').click();
   assert.match(await page.locator('#sheet').innerText(),/OpenAI/);
   await button('close').click();
  }
  await page.evaluate(()=>receive('options',{engine:'android'}));
  await button('c24Ask').click();
  assert.equal(await button('c24Send').count(),0);
  await button('c24Configure').click();
  assert.equal(await page.locator('.djPage').getAttribute('data-panel'),'script');
  await page.evaluate(()=>{receive('options',{engine:'eleven',elevenWriter:'gemini'});receive('credentials',{openai:true})});
  await tab('radio');await button('lyrics').click();
  await page.evaluate(()=>receive('lyrics',{id:'item1',text:'[00:00.00]Test file'}));
  await ly('translate').click();
  assert.match(await page.locator('.ly-pop').innerText(),/Conecta Gemini en Cuentas y consumo/);
  await ly('configureWriter').click();
  assert.equal(await page.locator('#sheet').getAttribute('data-dialog'),'account');
  assert.equal(await page.evaluate(()=>sent.filter(c=>c.action==='translateLyrics').length),1);
  assert.deepEqual(errors,[]);
  console.log('OK · puente Android, etiquetas y filtro, listas, cancelación, letra y guionistas');
 }finally{await browser.close();}
})().catch(err=>{console.error(err);process.exitCode=1;});
