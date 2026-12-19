// Perfil temporal, sin leer la biblioteca real. Ejecutar con node test/titles.cjs.
'use strict';
const { _electron } = require('playwright');
const assert = require('node:assert/strict');
const fs = require('node:fs'), os = require('node:os'), path = require('node:path');
const home = fs.mkdtempSync(path.join(os.tmpdir(),'ondia-titles-'));
const title = 'El último baile de la estación de los veranos largos — En directo (versión extendida) '.repeat(3).trim();

async function check(page, selector) {
 const row = page.locator(selector).first();
 await row.locator('.songRun').waitFor();
 await page.waitForFunction(s => document.querySelector(s)?.querySelector('.songRun')?.getAnimations().length === 1,selector);
 const report = await row.evaluate(el => {
   const span = el.querySelector('.songRun'), anim = span.getAnimations()[0];
   const { duration, delay } = anim.effect.getTiming();
   anim.pause();
   anim.currentTime = delay + 600;
   const start = span.getBoundingClientRect().left - el.getBoundingClientRect().left;
   anim.currentTime = delay + duration - 600;
   const end = span.getBoundingClientRect().right - el.getBoundingClientRect().right;
   anim.play();
   return { start, end, text:el.textContent };
 });
 assert.equal(report.text,title);
 assert.ok(Math.abs(report.start)<2 && Math.abs(report.end)<2,JSON.stringify({selector,report}));
}
(async () => {
 let app;
 try {
   fs.writeFileSync(path.join(home,'radio.json'),JSON.stringify({options:{tray:false,autoAnalyse:false,levelMusic:false,enabled:false},queue:['d1','d2','d3']}));
   app = await _electron.launch({env:{...process.env,ONDIA_TEST_DIR:home},
     executablePath:process.env.ELECTRON_BIN || require('electron'),
     args:['--mute-audio','--disable-gpu','--disable-background-networking','--ozone-platform=headless','--password-store=basic','--user-data-dir='+home,path.resolve(__dirname,'..')]});
   const w = await app.firstWindow(), errors = [];
   w.setDefaultTimeout(3500);
   w.on('pageerror',e=>errors.push(e.message));
   await w.locator('.mainart').waitFor();
   await w.evaluate(() => document.fonts.ready);
   await w.evaluate(text => { player.track.title = text; player.tracks.get('d2').title = 'Sol'; }, title);
   for (const skin of ['surco','prisma','pulso','cinta','cyber','brisa','pixel','linde','classic']) {
     await w.evaluate(id => { player.options.skinId = id; draw(); }, skin);
     await check(w,'.htitle h1');
     await check(w,'.dockArt b');
     await check(w,'.qscroll .current b');
     assert.equal(await w.locator('.qscroll [data-index="1"] .songRun').count(),0);
   }
   const height = () => w.locator('.htitle h1').first().evaluate(el=>el.clientHeight);
   const original = await height();
   await w.evaluate(() => document.querySelector('.htitle h1').classList.add('mixWheel'));
   await w.waitForFunction(() => !document.querySelector('.htitle h1 .songRun').getAnimations().length);
   assert.equal(await height(),original);
   await w.evaluate(() => document.querySelector('.htitle h1').classList.remove('mixWheel'));
   await check(w,'.htitle h1');
   await w.setViewportSize({width:997,height:712});
   await w.waitForTimeout(90);
   await check(w,'.htitle h1');
   await w.locator('#rail [data-id=library]').click();
   await w.locator('#query').fill('estación');
   await check(w,'.song .info b');
   await w.emulateMedia({reducedMotion:'reduce'});
   await w.waitForFunction(()=> !document.querySelector('.song .songRun')?.getAnimations().length);
   await w.emulateMedia({reducedMotion:'no-preference'});
   const pop = app.waitForEvent('window',{timeout:5500});
   await w.locator('#utilities [data-act=mini]').click();
   const mini = await pop;
   mini.setDefaultTimeout(3500);
   await mini.locator('#track-title').waitFor();
   await mini.evaluate(text => refresh({title:text,artist:'Luna'}),title);
   await check(mini,'#track-title');
   await mini.evaluate(()=>refresh({title:'Sol'}));
   await mini.waitForFunction(()=>!document.querySelector('#track-title .songRun'));
   assert.deepEqual(errors,[]);
   console.log('Mac · títulos y extremos, nueve diseños, cola, búsqueda, controles y mini');
 } finally {
   if(app) await app.close();
   fs.rmSync(home,{recursive:true,force:true});
 }
})().catch(e=>{ console.error(e); process.exitCode=1; });
