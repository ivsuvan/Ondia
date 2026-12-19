'use strict';
// ELECTRON_BIN=/ruta/a/electron node test/backup-electron.cjs
// Solo datos sintéticos, sin invocar Finder ni acceder a un llavero personal.
const { _electron }=require('playwright');
const fs=require('node:fs'),path=require('node:path'),assert=require('node:assert/strict');
async function run(){
 const home=fs.mkdtempSync(path.join(__dirname,'ondia-smoke-'));
 const file=path.join(home,'emisora.ondia'),password='ejemplo música';
 let app;
 try{
  const data={options:{tray:false,autoAnalyse:false,levelMusic:false,talkIntro:false,enabled:false,soul:'Habla con calma.'},
    queue:['d2','d1','d3'],index:1,position:12000,favs:['d3'],lists:[{name:'Tarde',id:'tarde',ids:['d2']}]};
  fs.writeFileSync(path.join(home,'radio.json'),JSON.stringify(data));
  app=await _electron.launch({env:{...process.env,ONDIA_TEST_DIR:home},
   executablePath:process.env.ELECTRON_BIN||require('electron'),
   args:['--mute-audio','--disable-gpu','--disable-background-networking','--ozone-platform=headless','--password-store=basic','--user-data-dir='+home,path.resolve(__dirname,'..')],timeout:15000});
  const win=await app.firstWindow({timeout:11000}),errors=[];
  win.on('pageerror',e=>errors.push(e.message));
  win.setDefaultTimeout(5800);
  const el=sel=>win.locator(sel);
  await el('.mainart').waitFor();
  await app.evaluate(({dialog},file)=>{
    dialog.showSaveDialog=async()=>({canceled:false,filePath:file});
    dialog.showOpenDialog=async()=>({canceled:false,filePaths:[file]});
    dialog.showMessageBox=async()=>({response:1});
  },file);
  await el('#rail [data-act="nav"][data-id="settings"]').click();
  await el('#stage button[data-act="setting"][data-id="backup"]').click();
  await el('#stage [data-act="backupExport"]').click();
  await el('#backupForm input[name=password]').fill(password);
  await el('#backupForm input[name=confirmation]').fill('otra diferente');
  await el('#backupForm button[type=submit]').click();
  assert.match(await el('#backupForm [role=alert]').textContent(),/no coinciden/);
  await el('#backupForm input[name=confirmation]').fill(password);
  await el('#backupForm button[type=submit]').click();
  await win.waitForFunction(()=>document.body.textContent.includes('Copia cifrada guardada.'));
  assert.equal(fs.readFileSync(file).subarray(0,7).toString(),'ONDIABK');
  await win.evaluate(async()=>{player.favs=[];player.lists=[];player.options.soul='';await player.saveNow()});
  await el('#stage [data-act="backupImport"]').click();
  await el('#backupForm input[name=password]').fill(password);
  await el('#backupForm button[type=submit]').click();
  await win.waitForFunction(()=>window.player?.options?.soul==='Habla con calma.'&&player.ready);
  const restored=await win.evaluate(()=>({favs:player.favs,lists:player.lists,queue:player.queue,index:player.index}));
  for(const key of Object.keys(restored))assert.deepEqual(restored[key],data[key]);
  assert.deepEqual(errors,[]);
  console.log('OK · formulario, confirmación, archivo cifrado, importación y recarga del reproductor.');
 }finally{await app?.close();fs.rmSync(home,{recursive:true,force:true})}
}
run().catch(e=>{console.error(e);process.exitCode=1});
