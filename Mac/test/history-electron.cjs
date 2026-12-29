'use strict';
// ELECTRON_BIN=/ruta/a/electron node test/history-electron.cjs
const {_electron}=require('playwright');
const fs=require('node:fs'),path=require('node:path');
const assert=require('node:assert/strict');
const {randomUUID}=require('node:crypto');
async function run(){
 const base=fs.mkdtempSync(path.join(__dirname,'ondia-smoke-'));
 const home=path.join(base,'home'),old=path.join(base,'Ondia'),shared=path.join(base,'nube');
 for(const folder of [home,old,shared])fs.mkdirSync(folder);
 const row={key:randomUUID(),id:'d2',title:'Camino',artist:'Luna',genre:'Indie',at:1740050000000,ms:23456,n:1};
 const password='Prueba 🎚️ 456';
 const errors=[];
 let app,win;
 const el=sel=>win.locator(sel);
 async function launch(){
  app=await _electron.launch({env:{...process.env,ONDIA_TEST_DIR:home},
   executablePath:process.env.ELECTRON_BIN||require('electron'),
   args:['--mute-audio','--disable-gpu','--disable-background-networking','--ozone-platform=headless','--password-store=basic','--user-data-dir='+home,path.resolve(__dirname,'..')],timeout:18000});
  win=await app.firstWindow({timeout:15000});
  win.on('pageerror',e=>errors.push(e.message));
  win.setDefaultTimeout(9000);
  await el('.mainart').waitFor();
  await win.evaluate(()=>Collection24.saveHistory());
 }
 async function select(file){
  await app.evaluate(({dialog},file)=>{
    dialog.showOpenDialog=async()=>({canceled:false,filePaths:[file]});
    dialog.showMessageBox=async()=>({response:1});
  },file);
 }
 const read=()=>win.evaluate(()=>api.call('historyRead'));
 const click=name=>el('[data-ls="'+name+'"]').click();
 try{
  await launch();
  // Recrear la base de 2.4.1 bajo el mismo origen sin tocar un perfil personal.
  await win.evaluate(row=>new Promise((resolve,reject)=>{
    const req=indexedDB.open('ondia-escuchas',1);
    req.onupgradeneeded=()=>req.result.createObjectStore('visits',{keyPath:'key'});
    req.onsuccess=()=>{
      const tx=req.result.transaction('visits','readwrite');
      tx.objectStore('visits').put(row);
      tx.oncomplete=()=>{req.result.close();resolve()};
      tx.onabort=()=>reject(tx.error);
    };
  }),row);
  await app.close();app=null;
  fs.cpSync(path.join(home,'IndexedDB'),path.join(old,'IndexedDB'),{recursive:true});
  fs.rmSync(path.join(home,'Escuchas'),{recursive:true});
  await launch();
  assert.equal((await read()).rows[0].visit,row.key);
  await win.evaluate(()=>Listening24.show());
  await el('.listen24').waitFor();
  assert.match(await el('.listen24').textContent(),/Camino/);
  console.log('OK · migración de la base 2.4.1 y lectura en la interfaz');
  await click('erase');await click('confirmErase');await el('[data-ls=sync]').waitFor();
  assert.equal((await read()).rows.length,0);
  await click('sync');await select(old);
  const oldFiles=path.join(old,'IndexedDB');
  const snapshot=()=>fs.readdirSync(oldFiles,{recursive:true}).map(f=>[f,fs.statSync(path.join(oldFiles,f)).mtimeMs]);
  const before=snapshot();
  const recovered=await win.evaluate(()=>api.call('historyProfile'));
  assert.equal(recovered.added,1);
  assert.deepEqual(snapshot(),before);
  assert.equal((await read()).rows[0].ms,row.ms);
  console.log('OK · recuperación de un perfil anterior sin tocar su contenido');
  await select(shared);
  await el('#syncPassword').fill(password);
  await el('#syncAgain').fill('diferente');
  await click('connect');
  assert.match(await el('.sync24 [role=status]').textContent(),/no coinciden/);
  await el('#syncAgain').fill(password);
  await click('connect');
  await win.waitForFunction(()=>document.querySelector('.sync24')?.ariaBusy!=='true');
  assert.equal((await read()).sync.enabled,true,await el('.sync24 [role=status]').textContent());
  assert.equal(fs.readdirSync(shared).length,1);
  const file=path.join(shared,fs.readdirSync(shared)[0]);
  assert.equal(fs.readFileSync(file).subarray(0,7).toString(),'ONDIABK');
  assert.equal(fs.readFileSync(path.join(home,'listening-sync.json'),'utf8').includes(password),false);
  await click('runSync');
  await win.waitForFunction(()=>document.querySelector('.sync24')?.ariaBusy!=='true');
  await app.close();app=null;
  await launch();
  await win.waitForFunction(async()=>!(await api.call('historyStatus')).busy);
  const result=await read();
  assert.equal(result.sync.enabled,true);assert.equal(result.rows.length,1);
  await win.evaluate(()=>api.call('historyClear'));
  assert.equal((await read()).sync.enabled,false);
  await select(file);
  assert.equal((await win.evaluate(password=>api.call('historyRestore',{password}),password)).added,1);
  assert.equal((await win.evaluate(password=>api.call('historyRestore',{password}),password)).added,0);
  assert.equal((await read()).rows.length,1);
  assert.deepEqual(errors,[]);
  console.log('OK · activar, reiniciar, desconectar y recuperar desde la copia sin duplicados');
 }finally{await app?.close();fs.rmSync(base,{recursive:true,force:true})}
}
run().catch(e=>{console.error(e);process.exitCode=1});
