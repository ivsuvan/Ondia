'use strict';
// SPDX-License-Identifier: GPL-3.0-only
const {dialog}=require('electron');
const {extname}=require('node:path');
const history=require('./history.cjs');
const files=require('./backup-files.cjs');
const {createSync}=require('./history-sync.cjs');
const {previousProfile}=require('./history-recovery.cjs');

async function createHistory(options){
  const store=history.openHistory(options.home);
  const sync=createSync({...options,store});
  const apply=rows=>store.merge(history.localize(rows,options.tracks()));
  await sync.start();
  async function pick(title,isFolder){
    const choices=isFolder?{properties:['openDirectory','createDirectory']}:
      {properties:['openFile'],filters:[{name:'Escuchas y copias de Ondia',extensions:['json','ondia']}]};
    const result=await dialog.showOpenDialog(options.window(),{title,...choices});
    return result.canceled?null:result.filePaths[0];
  }
  async function recover(profile,password){
    const file=await pick(profile?'Buscar un historial anterior':'Recuperar solo las escuchas',profile);
    if(!file)return null;
    let rows;
    if(profile)rows=history.visits(await previousProfile(file));
    else if(extname(file).toLowerCase()==='.json')rows=history.readLocal(file).visits;
    else{
      const payload=await files.readFile(file,password);
      rows=payload.format==='ondia-listening'?history.snapshot(payload).visits:history.fromBackup(payload);
    }
    if(!rows.length)throw Error('Esta copia no contiene escuchas. Las versiones anteriores de Mac solo las guardaban en el perfil local.');
    const {response}=await dialog.showMessageBox(options.window(),{type:'question',message:'¿Combinar este historial?',
      detail:'Hay '+rows.length+' registros. Ondia conservará tus escuchas actuales y omitirá los duplicados. Se mantendrán la cola, las listas y las claves.',
      buttons:['Cancelar','Combinar'],defaultId:1,cancelId:0});
    if(response!==1)return null;
    const added=apply(rows);
    store.checkpoint();
    return {added};
  }
  async function handle(action,{rows,password}){
    switch(action){
      case 'historyWrite':return store.merge(rows,{live:true});
      case 'historyNeedsMigration':return store.needsLegacy();
      case 'historyMigrate':{
        const added=store.merge(rows,{legacy:true});
        store.checkpoint();
        return added;
      }
      case 'historyRead':return {rows:store.all(),sync:sync.status()};
      case 'historyStatus':return sync.status();
      case 'historyClear':sync.disconnect();store.clear();return;
      case 'historyDisconnect':sync.disconnect();return;
      case 'historyRun':return sync.run();
      case 'historySetup':{
        if(typeof password!=='string'||password.length<8||password.length>1024)
          throw Error('Usa una contraseña de entre 8 y 1024 caracteres.');
        const folder=await pick('Elige una carpeta de escuchas compartida con tus dispositivos',true);
        return folder?sync.run({folder,password}):null;
      }
      case 'historyRestore':case 'historyProfile':return recover(action==='historyProfile',password);
      default:throw Error('Acción no disponible.');
    }
  }
  return {store,sync,handle};
}
module.exports={createHistory};
