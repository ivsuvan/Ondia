'use strict';
// SPDX-License-Identifier: GPL-3.0-only
// El historial pertenece al perfil, independientemente de la ventana y de la cola.
const fs=require('node:fs');
const {join}=require('node:path');
const {randomUUID}=require('node:crypto');
const {DatabaseSync}=require('node:sqlite');

const uuid=/^[a-f0-9]{8}(?:-[a-f0-9]{4}){3}-[a-f0-9]{12}$/i;
const limit=150000;
const invalid=()=>Error('Hay datos de escucha incompletos o incompatibles. Conserva la copia original.');
function entry(v){
  if(!v||!uuid.test(typeof v.visit==='string'?v.visit:'')||typeof v.id!=='string'||!/^[a-zA-Z0-9_-]{1,256}$/.test(v.id)
    ||![v.title,v.artist,v.genre].every(x=>typeof x==='string'&&x.length<=8192&&!/[\uD800-\uDFFF]/u.test(x))
    ||!Number.isSafeInteger(v.at)||v.at<1||v.at>253402300799999
    ||!Number.isSafeInteger(v.ms)||v.ms<1||v.ms>31557600000)throw invalid();
  return {visit:v.visit.toLowerCase(),id:v.id,title:v.title,artist:v.artist,genre:v.genre,at:v.at,ms:v.ms};
}
function visits(input){
  if(!Array.isArray(input)||input.length>limit)throw invalid();
  return input.map(entry);
}
function fromBackup(data){
  if(data?.format!=='ondia'||data.version!==1||!['mac','android','ios'].includes(data.platform))throw invalid();
  if(data.native?.listeningV1!==undefined)return visits(data.native.listeningV1);
  // En las copias anteriores de iOS, Date usa el 1 de enero de 2001 como referencia.
  const old=data.platform==='ios'?data.native?.ios?.listens:null;
  if(old==null)return [];
  if(!Array.isArray(old)||old.length>limit)throw invalid();
  return old.map(x=>{
    if(!Number.isFinite(x?.date)||!Number.isFinite(x?.seconds)||x.seconds<=0)throw invalid();
    const aliases=data.native.ios.aliases||{};
    const ref=Object.hasOwn(aliases,x.track)?aliases[x.track]:x.track;
    return entry({visit:x.id,id:ref,title:x.title,artist:x.artist,genre:x.genre,
      at:Math.round((x.date+978307200)*1000),ms:Math.max(1,Math.round(x.seconds*1000))});
  });
}
function snapshot(input){
  if(input?.format!=='ondia-listening'||input.version!==1||typeof input.device!=='string'||!uuid.test(input.device))throw invalid();
  return {format:'ondia-listening',version:1,device:input.device.toLowerCase(),visits:visits(input.visits)};
}
function localize(rows,tracks){
  const fold=s=>String(s||'').trim().normalize('NFC').toLowerCase();
  const match=t=>JSON.stringify([fold(t.title),fold(t.artist)]);
  const ids=new Set(),titles=new Map();
  for(const t of tracks){
    ids.add(t.id);
    const k=match(t);
    titles.set(k,titles.has(k)?null:t.id);
  }
  return rows.map(t=>{
    if(ids.has(t.id)||!t.title||!t.artist)return t;
    const id=titles.get(match(t));
    return id?{...t,id}:t;
  });
}
function atomic(file,text){
  const path=file+'.'+randomUUID()+'.tmp';
  try{
    fs.writeFileSync(path,text,{flag:'wx',mode:0o600,flush:true});
    fs.renameSync(path,file);
  }finally{fs.rmSync(path,{force:true})}
}
function openHistory(home){
  const base=join(home,'Escuchas'),file=join(base,'escuchas.sqlite'),copy=join(base,'historial.json');
  fs.mkdirSync(base,{recursive:true,mode:0o700});
  if(!fs.lstatSync(base).isDirectory())throw invalid();
  if(fs.existsSync(file)&&!fs.lstatSync(file).isFile())throw invalid();
  const db=new DatabaseSync(file);
  let dirty=false;
  try{
    fs.chmodSync(file,0o600);
    db.exec(`PRAGMA busy_timeout=2000; PRAGMA journal_mode=DELETE; PRAGMA synchronous=FULL;
      PRAGMA fullfsync=ON; PRAGMA secure_delete=ON;
      CREATE TABLE IF NOT EXISTS meta(k TEXT PRIMARY KEY, v TEXT NOT NULL);
      CREATE TABLE IF NOT EXISTS plays(visit TEXT PRIMARY KEY,id TEXT NOT NULL,title TEXT NOT NULL,
         artist TEXT NOT NULL,genre TEXT NOT NULL,at INTEGER NOT NULL,ms INTEGER NOT NULL);
      CREATE INDEX IF NOT EXISTS chronology ON plays(at,visit);`);
    const value=db.prepare('SELECT v FROM meta WHERE k=?');
    const mark=db.prepare('INSERT OR REPLACE INTO meta VALUES (?,?)');
    const upsert=db.prepare(`INSERT INTO plays VALUES(?,?,?,?,?,?,?) ON CONFLICT(visit)
      DO UPDATE SET ms=excluded.ms WHERE plays.ms<excluded.ms`);
    const query=db.prepare('SELECT * FROM plays ORDER BY at,visit');
    const count=db.prepare('SELECT COUNT(*) AS n FROM plays');
    const meta=k=>value.get(k)?.v;
    const all=()=>query.all().map(row=>({...row}));
    function transaction(body){
      db.exec('BEGIN IMMEDIATE');
      try{const result=body();db.exec('COMMIT');return result}
      catch(e){db.exec('ROLLBACK');throw e}
    }
    function merge(rows,{legacy=false,live=false,beforeCommit}={}){
      if(legacy&&meta('indexed'))return 0;
      const clean=visits(rows);
      const n=count.get().n;
      const cutoff=live?Number(meta('cleared')||0):0;
      const changed=transaction(()=>{
        let changes=0;
        for(const v of clean){
          if(v.at<=cutoff)continue;
          changes+=upsert.run(v.visit,v.id,v.title,v.artist,v.genre,v.at,v.ms).changes;
        }
        // El marcador y las visitas se confirman juntos, nunca antes del COMMIT.
        if(legacy)mark.run('indexed','1');
        if(beforeCommit)beforeCommit();
        return changes;
      });
      if(changed)dirty=true;
      return count.get().n-n;
    }
    // Si la base se perdió, se recupera la copia local antes de publicar datos.
    if(!meta('device')){
      const old=fs.existsSync(copy)?readLocal(copy):null;
      if(old)merge(old.visits);
      mark.run('device',randomUUID());
    }
    const device=meta('device');
    function checkpoint(){
      if(!dirty)return;
      atomic(copy,JSON.stringify({format:'ondia-listening',version:1,device,visits:all()}));
      dirty=false;
    }
    function clear(){
      // Primero retirar la copia. Una interrupción conserva la base transaccional.
      fs.rmSync(copy,{force:true});
      transaction(()=>{
        db.exec('DELETE FROM plays');
        mark.run('indexed','1');
        mark.run('cleared',String(Date.now()));
      });
      dirty=false;
    }
    return {all,merge,checkpoint,clear,device,needsLegacy:()=>!meta('indexed'),
      close(){try{checkpoint()}finally{db.close()}}};
  }catch(e){db.close();throw e}
}
function readLocal(file){
  const stat=fs.lstatSync(file);
  if(!stat.isFile()||stat.size>128*1024*1024)throw invalid();
  return snapshot(JSON.parse(fs.readFileSync(file,'utf8')));
}
module.exports={openHistory,atomic,readLocal,localize,visits,snapshot,fromBackup,limit};
