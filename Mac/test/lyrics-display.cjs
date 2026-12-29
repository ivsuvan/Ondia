'use strict';
// CHROMIUM=/ruta/chromium node test/lyrics-display.cjs
// Pruebas de interacción con datos sintéticos, sin cuentas ni conexión.
const {chromium}=require('playwright');
const assert=require('node:assert/strict');
const path=require('node:path');
const root=path.resolve(__dirname,'../ui');
async function run(){
 const browser=await chromium.launch({executablePath:process.env.CHROMIUM||'/usr/bin/chromium',args:['--no-sandbox']});
 try{
  const page=await browser.newPage({viewport:{width:560,height:670},locale:'en-GB'});
  page.setDefaultTimeout(5000);
  const errors=[];
  page.on('pageerror',e=>{errors.push(e.message);console.error(e.message)});
  await page.route('**/*',route=>route.request().url()==='http://localhost/'?route.fulfill({contentType:'text/html',body:'<!doctype html>'}):route.abort());
  await page.goto('http://localhost/');
  await page.setContent('<html lang="es"><body style="background:#141416;--text:#fff;--muted:#aaa;--bg:#141416;--accent:orange;font-family:system-ui"><div id="view" style="height:600px"></div></body></html>');
  await page.addStyleTag({path:path.join(root,'lyrics.css')});
  await page.evaluate(()=>{
   Object.assign(window,{
    cfg:{lyricsLanguage:'ca-ES'},jobs:[],notices:[],seeks:[],toast:s=>notices.push(s),
    player:{seek:ms=>seeks.push(ms)},
    WriterPanel:{provider:()=>'openai',providerName:()=>'OpenAI'},
    api:{on(){},async call(action,p){
      if(action==='lyricGet')return {id:p.id,text:source};
      if(action==='writer')return new Promise(resolve=>jobs.push({p,resolve}));
    }},
    openSong:(id,text)=>{
      window.source=text;
      Lyrics.mount(document.querySelector('#view'),{id,artist:'Demo',title:'Test',duration:130000});
    },
    finish:text=>{const {p,resolve}=jobs.at(-1);resolve({...p,text});}
   });
  });
  await page.addScriptTag({path:path.join(root,'lyrics.js')});
  const el=sel=>page.locator(sel);
  const press=name=>el('[data-ly="'+name+'"]').first().click();
  const open=async(id,text)=>{await page.evaluate(([id,text])=>openSong(id,text),[id,text]);await el('.ol-line').first().waitFor()};
  const translate=async()=>{await press('translate');await press('confirmLanguage')};
  const source='[ar:Test]\n[offset:100]\n[00:01.00][00:10.00]<00:01.00>Test <00:01.60>file\n[00:04.00]\n[00:05.00]Test';
  await open('a',source);
  await page.evaluate(()=>Lyrics.tick(1110));
  await press('translate');
  assert.equal(await el('select').count(),0);
  assert.match(await el('.ol-box').innerText(),/catalán/);
  assert.equal(await page.evaluate(()=>jobs.length),0);
  await press('confirmLanguage');
  assert.equal(await page.evaluate(()=>jobs[0].p.language),'ca-ES');
  await page.evaluate(()=>finish('[ar:Test]\n[offset:100]\n[00:01.00][00:10.00](Fitxer de prova)\n[00:04.00]\n[00:05.00]Test'));
  const current='.ol-current ';
  const pair=async()=>{
    assert.equal(await el(current+'.lyric-source').innerText(),'Test file');
    assert.equal(await el(current+'.lyric-note').innerText(),'(Fitxer de prova)');
    assert.equal(await el(current+'.lyric-note').getAttribute('lang'),'ca-ES');
    assert.equal(await el('.lyric-note').count(),2);
  };
  await pair();
  assert.equal(await el('.ol-sung').count(),1);
  assert.equal(await page.evaluate(()=>{
    const source=document.querySelector('.ol-current .lyric-source'),note=source.nextElementSibling;
    return parseFloat(getComputedStyle(source).fontSize)>parseFloat(getComputedStyle(note).fontSize)&&
      source.getBoundingClientRect().bottom<=note.getBoundingClientRect().top+1;
  }),true);
  await page.evaluate(()=>Lyrics.tick(10900));
  await pair();assert.equal(await el('.ol-sung').count(),2);
  await el(current+'.lyric-note').click();
  await el(current+'.ol-word').last().click();
  assert.deepEqual(await page.evaluate(()=>seeks),[9900,10500]);
  await press('translate');assert.equal(await el('.lyric-note').count(),0);
  await press('translate');await pair();
  assert.equal(await page.evaluate(()=>jobs.length),1);
  await press('menu');await press('editor');
  assert.equal(await el('textarea').inputValue(),source);
  await press('close');
  await page.evaluate(()=>{cfg.lyricsLanguage='ar-EG'});
  await open('b','One\n\nTwo');
  await translate();
  await page.evaluate(()=>finish('واحد\n\nاثنان'));
  assert.equal(await el('.lyric-note').first().getAttribute('lang'),'ar-EG');
  assert.equal(await el('.lyric-note').first().evaluate(n=>getComputedStyle(n).direction),'rtl');
  assert.equal(await el('.ol-line').last().innerText(),'Two\n(اثنان)');
  await open('c','A\nB');
  await translate();
  await page.evaluate(()=>finish('I'));
  assert.equal(await el('.lyric-note').count(),0);
  assert.deepEqual(await el('.lyric-source').allTextContents(),['A','B']);
  await translate();await press('translate');await page.evaluate(()=>finish('I\nII'));
  assert.equal(await el('.lyric-note').count(),0);
  await translate();await open('d','C');
  await page.evaluate(()=>finish('X\nY'));
  assert.equal(await el('.ol-line').innerText(),'C');
  await translate();await page.evaluate(()=>finish('<img src=x>'));
  assert.equal(await el('.lyric-note img').count(),0);
  assert.equal(await el('.lyric-note').innerText(),'(<img src=x>)');
  assert.deepEqual(errors,[]);
  console.log('OK · lectura bilingüe, palabras, saltos, edición, dirección y respuestas tardías');
 }finally{await browser.close()}
}
run().catch(e=>{console.error(e);process.exitCode=1});
