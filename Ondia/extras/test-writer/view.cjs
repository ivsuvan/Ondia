// Probar con Node + Playwright y Chromium local, siempre sin red.
const {chromium}=require('playwright');
const path=require('node:path');
const assert=require('node:assert/strict');
const root=path.resolve(__dirname,'../../app/src/main/assets');
(async function(){
 const browser=await chromium.launch({executablePath:process.env.CHROMIUM || '/usr/bin/chromium',args:['--no-sandbox']});
 try{
  const page=await browser.newPage({locale:'de-DE',viewport:{width:320,height:680}});
  const errors=[];
  page.on('pageerror',e=>errors.push(e.message));
  await page.route('**/*',route=>route.abort());
  await page.setContent('<html lang="es" data-skin="classic"><body><div id="shell"></div></body></html>');
  for(const css of ['styles','lyrics','wide-dialog'])await page.addStyleTag({path:path.join(root,css+'.css')});
  await page.evaluate(()=>{
   Object.assign(window,{
    $:s=>document.querySelector(s),esc:s=>s.replace(/&/g,'&amp;').replace(/</g,'&lt;').replace(/>/g,'&gt;'),I:()=>'',cover:()=>'',fmt:ms=>ms/1000+'s',
    playing:{id:'x',artist:'Test',title:'Demo'},track:()=>playing,playIcon:()=>'play',messages:[],send:(action,data)=>messages.push({action,...data}),toast:msg=>messages.push({msg}),
    Ondia:{lyricsLanguage:()=> 'es-419'},settings:{engine:'direct'},keys:{openai:true},state:{position:1070,duration:9000}
   });
  });
  // La vista de letras aislada usa la selección real de cuenta de Mi DJ.
  const app=require('node:fs').readFileSync(path.join(root,'app.js'),'utf8');
  await page.addScriptTag({content:app.slice(app.indexOf('function aiReady('),app.indexOf('function writerLabel('))});
  await page.addScriptTag({path:path.join(root,'collection24.js')});
  await page.addScriptTag({path:path.join(root,'lyrics.js')});
  page.setDefaultTimeout(5000);
  const button=key=>page.locator('[data-ly="'+key+'"]');
  await page.evaluate(()=>{LyricView.open();LyricView.receive({id:'x',text:'[00:01.00]Example\n[00:02.00]Sample'});});
  assert.equal(await button('translate').innerText(),'Traducir');
  await button('translate').click();
  assert.match(await page.locator('.ly-pop').innerText(),/OpenAI/);
  assert.equal(await page.locator('select').count(),0);
  assert.equal(await page.evaluate(()=>messages.filter(x=>x.action==='translateLyrics').length),0);
  await button('confirmLanguage').click();
  const first=await page.evaluate(()=>messages.at(-1));
  assert.equal(first.language,'es-419');
  assert.equal(first.action,'translateLyrics');assert.equal(first.text,undefined);
  await button('translate').click();
  assert.equal(await page.evaluate(()=>messages.at(-1).action),'writerCancel');
  await page.evaluate(first=>LyricView.translated({...first,text:'[00:01.00]Tarde'}),first);
  assert.equal(await page.locator('.ly-current').innerText(),'Example');
  await button('translate').click();await button('confirmLanguage').click();
  await page.evaluate(()=>LyricView.translated({...messages.at(-1),text:'[00:01.00]Ejemplo <img>\n[00:02.00]Muestra'}));
  assert.equal(await page.locator('.ly-current .lyric-source').innerText(),'Example');
  assert.equal(await page.locator('.ly-current .lyric-note').innerText(),'(Ejemplo <img>)');
  assert.equal(await page.locator('.ly-lines img').count(),0);
  await button('translate').click();
  assert.equal(await page.locator('.ly-current').innerText(),'Example');
  await button('translate').click();
  assert.equal(await page.locator('.ly-current .lyric-source').innerText(),'Example');
  assert.equal(await page.locator('.ly-current .lyric-note').innerText(),'(Ejemplo <img>)');
  await page.evaluate(()=>{playing.id='y';LyricView.sync();LyricView.receive({id:'y',text:'Unsigned'});});
  await button('translate').click();await button('confirmLanguage').click();
  await page.evaluate(()=>LyricView.translated({...messages.at(-1),text:'Sin firmar'}));
  assert.equal(await button('edit').isVisible(),false);
  assert.equal(await page.locator('.lyric-note').innerText(),'(Sin firmar)');
  assert.equal(await page.locator('.lyric-source').innerText(),'Unsigned');
  await button('translate').click();assert.equal(await button('edit').isVisible(),true);
  assert.equal(await page.locator('.ly-line').innerText(),'Unsigned');
  await button('translate').click();
  assert.equal(await page.evaluate(()=>messages.filter(x=>x.action==='translateLyrics').length),3);
  await button('translate').click();
  await page.evaluate(()=>{Ondia.lyricsLanguage=()=> 'ca-ES'});
  await button('options').click();await button('toggleNotes').click();
  assert.equal(await page.locator('select').count(),0);
  await button('confirmLanguage').click();
  assert.equal(await page.evaluate(()=>messages.at(-1).language),'ca-ES');
  await page.evaluate(()=>{const msg=messages.at(-1);playing.id='z';LyricView.sync();LyricView.receive({id:'z',text:'New'});LyricView.translated({...msg,text:'Late'});});
  assert.equal(await page.locator('.ly-line').innerText(),'New');
  await page.evaluate(()=>{delete window.Ondia;LyricView.receive({id:'z',text:'[00:01.00][00:06.00]<00:01.00>Test <00:01.90>file\n[00:03.00]\n[00:04.00]Instrumental'});state.position=1150;LyricView.sync();});
  await button('translate').click();await button('confirmLanguage').click();
  assert.equal(await page.evaluate(()=>messages.at(-1).language),'de-DE');
  await page.evaluate(()=>LyricView.translated({...messages.at(-1),text:'[00:01.00][00:06.00]Testdatei\n[00:03.00]\n[00:04.00]Instrumental'}));
  assert.equal(await page.locator('.lyric-note').count(),2);
  assert.equal(await page.locator('.ly-current .ly-word.ly-sung').count(),1);
  assert.equal(await page.locator('.ly-current .lyric-note').innerText(),'(Testdatei)');
  assert.equal(await page.locator('.ly-current .lyric-note').getAttribute('lang'),'de-DE');
  await page.evaluate(()=>{state.position=7150;LyricView.sync();});
  assert.equal(await page.locator('.ly-current .ly-word.ly-sung').count(),2);
  assert.equal(await page.locator('.lyric-note').count(),2);
  await page.locator('.ly-current .lyric-note').click();
  assert.equal(await page.evaluate(()=>messages.at(-1).ms),6000);
  await page.locator('.ly-current .ly-word').last().click();
  assert.equal(await page.evaluate(()=>messages.at(-1).ms),6900);
  await page.evaluate(()=>{LyricView.receive({id:'z',text:'[00:01]One\n[00:02]Two'});});
  await button('translate').click();await button('confirmLanguage').click();
  await page.evaluate(()=>LyricView.translated({...messages.at(-1),text:'[00:01]Eins\n[00:03]Zwei'}));
  assert.equal(await page.locator('.lyric-note').count(),0);
  assert.deepEqual(await page.locator('.lyric-source').allTextContents(),['One','Two']);
  assert.deepEqual(errors,[]);
  console.log('OK · confirmar, cancelar, sincronizar, alternar la traducción, elegir idioma automáticamente y editar el original');
 }finally{await browser.close();}
})().catch(err=>{console.error(err);process.exitCode=1;});
