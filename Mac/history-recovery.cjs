'use strict';
// SPDX-License-Identifier: GPL-3.0-only
const {join,basename}=require('node:path');
const fs=require('node:fs/promises');
const {session,BrowserWindow,app}=require('electron');
const legacyHistory=require('./ui/legacy-history.js');

// A Finder puede llegar una copia de Time Machine de cualquiera de estos tres
// niveles. Solo se abre una copia privada de la base del origen de Ondia.
async function previousProfile(folder){
  const origin='ondia_desk_0.indexeddb.leveldb';
  const notFound=()=>Error('No se encontró el historial de Ondia. Selecciona la carpeta Ondia o IndexedDB de la copia anterior.');
  if(!(await fs.lstat(folder)).isDirectory())throw notFound();
  let src=folder;
  if(basename(src)!==origin){
    if(basename(src)!=='IndexedDB'){
      const child=join(src,'IndexedDB');
      if(await fs.lstat(child).then(s=>s.isDirectory(),()=>false))src=child;
    }
    src=join(src,origin);
  }
  if(!(await fs.lstat(src).then(s=>s.isDirectory(),()=>false)))throw notFound();
  const temp=await fs.mkdtemp(join(app.getPath('temp'),'ondia-escuchas-'));
  let panel,profile;
  try{
    const dst=join(temp,'IndexedDB',origin);
    await fs.mkdir(dst,{recursive:true,mode:0o700});
    let size=0;
    for(const entry of await fs.readdir(src,{withFileTypes:true})){
      if(!entry.isFile()||!/^(?:CURRENT|MANIFEST-[0-9]+|[0-9]+\.(?:ldb|sst|log))$/.test(entry.name))continue;
      const file=join(src,entry.name);
      size+=(await fs.lstat(file)).size;
      if(size>256*1024*1024)throw Error('Esta copia del perfil es demasiado grande.');
      await fs.copyFile(file,join(dst,entry.name));
    }
    if(!size)throw notFound();
    profile=session.fromPath(temp,{cache:false});
    profile.setPermissionRequestHandler((wc,p,cb)=>cb(false));
    profile.webRequest.onBeforeRequest((req,cb)=>cb({cancel:req.url!=='ondia://desk/index.html'}));
    profile.protocol.handle('ondia',()=>new Response('<!DOCTYPE html><title>Ondia</title>',
      {headers:{'Content-Type':'text/html','Content-Security-Policy':"default-src 'none'"}}));
    panel=new BrowserWindow({show:false,webPreferences:{session:profile,sandbox:true,nodeIntegration:false,contextIsolation:true}});
    await panel.loadURL('ondia://desk/index.html');
    return await panel.webContents.executeJavaScript('('+legacyHistory.toString()+')()');
  }finally{
    panel?.destroy();
    if(profile)await profile.clearStorageData().catch(()=>{});
    await fs.rm(temp,{recursive:true,force:true,maxRetries:3}).catch(()=>{});
  }
}
module.exports={previousProfile};
