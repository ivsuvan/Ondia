'use strict';
// SPDX-License-Identifier: GPL-3.0-only
const fs=require('node:fs');
const {join,basename}=require('node:path');
const files=require('./backup-files.cjs');
const {snapshot,localize,atomic,limit}=require('./history.cjs');
const {isDeepStrictEqual}=require('node:util');

function portable(rows){
  const text=s=>/(:\/\/|(?:^|\s)(?:\/|~\/|[a-z]:\\)|\/(users|private|home|volumes|sdcard|storage)\/|\b(api[_-]?key|token|password|authorization)\s*[:=])/i.test(s)?'':s;
  return rows.map(({visit,id,title,artist,genre,at,ms})=>({visit,id,title:text(title),artist:text(artist),genre:text(genre),at,ms}));
}
async function exchange({folder,password,store,tracks}){
  const own='Ondia-listening-'+store.device+'.ondia';
  const dir=await fs.promises.lstat(folder);
  if(!dir.isDirectory())throw Error('Vuelve a elegir la carpeta de escuchas.');
  const entries=await fs.promises.readdir(folder);
  if(entries.some(f=>/^\.ondia-listening-.*\.ondia\.icloud$/i.test(f)))throw Error("Descarga los archivos de la carpeta en iCloud y vuelve a sincronizar.");
  const names=entries.filter(f=>/^ondia-listening-.*\.ondia$/i.test(f));
  if(names.length>32)throw Error('La carpeta contiene más de 32 archivos de historial.');
  let latest=null,total=0;
  const incoming=new Map();
  // Nunca se publica antes de autenticar todas las instantáneas de la carpeta.
  for(const name of names){
    const path=join(folder,name);
    const st=await fs.promises.lstat(path);
    total+=st.size;
    if(!st.isFile()||total>128*1024*1024)throw Error('No se puede leer esta carpeta de escuchas. Revisa los archivos.');
    const payload=snapshot(await files.readFile(path,password));
    if(name.toLowerCase()===own.toLowerCase()){
      if(payload.device!==store.device||name!==own)throw Error('Hay un conflicto de archivos para este dispositivo.');
      latest={st,rows:payload.visits};
    }
    for(const v of payload.visits){
      const previous=incoming.get(v.visit);
      if(!previous||previous.ms<v.ms)incoming.set(v.visit,v);
    }
    if(incoming.size>limit)throw Error('El historial combinado supera las 150.000 escuchas.');
  }
  if(names.length===32&&!latest)throw Error('Ya hay 32 dispositivos en esta carpeta.');
  const rows=localize([...incoming.values()],tracks());
  const ids=new Set(store.all().map(v=>v.visit));
  for(const row of rows)ids.add(row.visit);
  if(ids.size>limit)throw Error('El historial combinado supera las 150.000 escuchas.');
  const added=store.merge(rows);
  store.checkpoint();
  const outgoing=portable(store.all());
  const file=join(folder,own);
  if(!latest||!isDeepStrictEqual(outgoing,latest.rows)){
    // Cada instalación solo reemplaza su propio archivo. Comprobar también
    // que el proveedor no lo haya sustituido durante el cifrado.
    await files.writeFile(file,{format:'ondia-listening',version:1,device:store.device,visits:outgoing},password,async size=>{
      if(total-(latest?.st.size||0)+size>128*1024*1024)throw Error('La carpeta supera el espacio admitido.');
      const check=await fs.promises.lstat(file).catch(e=>{if(e.code!=='ENOENT')throw e});
      if(latest?(!check||check.ino!==latest.st.ino||check.mtimeMs!==latest.st.mtimeMs||check.size!==latest.st.size):check)
        throw Error('El historial cambió mientras se sincronizaba. Vuelve a intentarlo.');
      const current=await fs.promises.lstat(folder);
      if(current.ino!==dir.ino||current.dev!==dir.dev)throw Error('La carpeta ha cambiado.');
    });
  }
  return {added,count:outgoing.length};
}

function createSync({home,store,tracks,encrypt,decrypt,notify}){
  const config=join(home,'listening-sync.json');
  let active=null,busy=false,last=0,issue='',timer;
  const status=()=>({enabled:!!active,configured:!!active||fs.existsSync(config),busy,last,issue,
    name:active?basename(active.folder):''});
  async function run(setup){
    if(busy)throw Error('Hay una sincronización en curso.');
    const prefs=setup||active;
    if(!prefs)return;
    busy=true;
    try{
      const secret=setup?await encrypt(prefs):null;
      const result=await exchange({...prefs,store,tracks});
      if(setup){atomic(config,JSON.stringify({secret}));active=setup}
      last=Date.now();issue='';
      return result;
    }catch(error){
      if(!setup)issue='No se ha podido sincronizar. Revisa la carpeta, la contraseña y la disponibilidad de los archivos.';
      throw error;
    }finally{busy=false}
  }
  function background(){
    try{store.checkpoint()}catch{notify('No se pudo actualizar la copia local del historial. Comprueba el espacio disponible.')}
    if(!active||busy)return;
    const before=issue;
    run().catch(()=>{if(!before)notify(issue)});
  }
  async function start(){
    if(fs.existsSync(config)){
      try{
        const {secret}=JSON.parse(fs.readFileSync(config,'utf8'));
        const value=await decrypt(secret);
        if(typeof value?.folder!=='string'||typeof value.password!=='string')throw Error();
        active=value;
      }catch{issue='No se pudo abrir la configuración. Desbloquea el llavero y vuelve a conectar la carpeta.'}
    }
    timer=setInterval(background,120000);timer.unref();
    if(active)background();
  }
  function disconnect(){
    if(busy)throw Error('Espera a que termine la sincronización.');
    fs.rmSync(config,{force:true});active=null;last=0;issue='';
  }
  return {status,run,start,disconnect,stop:()=>clearInterval(timer)};
}
module.exports={portable,exchange,createSync};
