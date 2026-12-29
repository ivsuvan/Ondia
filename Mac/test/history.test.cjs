'use strict';
// SPDX-License-Identifier: GPL-3.0-only
const test=require('node:test');
const assert=require('node:assert/strict');
const fs=require('node:fs');
const {join}=require('node:path');
const {randomUUID}=require('node:crypto');
const {openHistory,readLocal,localize,fromBackup}=require('../history.cjs');
const {exchange}=require('../history-sync.cjs');
const fixture=require('./backup-fixture.cjs');
const backup=require('../backup.cjs');
const files=require('../backup-files.cjs');
function folder(t){
 const home=fs.mkdtempSync(join(require('node:os').tmpdir(),'ondia-test-'));
 t.after(()=>fs.rmSync(home,{recursive:true,force:true}));
 return home;
}
function item(extra={}){
 return {visit:randomUUID(),id:'l2',title:'Vía',artist:'Noche',genre:'Indie',at:1700000000000,ms:14503,...extra};
}
function profile(t){
 const home=fs.mkdtempSync(join(require('node:os').tmpdir(),'ondia-test-'));
 const db=openHistory(home);
 t.after(()=>{try{db.close()}finally{fs.rmSync(home,{recursive:true,force:true})}});
 return db;
}

test('Migrar una vez, descartar escrituras atrasadas y recuperar desde la copia de disco',t=>{
 const home=folder(t),row=item();
 let db=openHistory(home);
 assert.equal(db.needsLegacy(),true);
 assert.throws(()=>db.merge([row,item({ms:-1})],{legacy:true}));
 assert.equal(db.needsLegacy(),true);
 assert.deepEqual(db.all(),[]);
 assert.equal(db.merge([row,row],{legacy:true}),1);
 assert.equal(db.merge([item()],{legacy:true}),0);
 const device=db.device;
 db.merge([{...row,ms:22000}],{live:true});db.merge([row],{live:true});
 db.close();
 db=openHistory(home);
 assert.equal(db.device,device);
 assert.equal(db.needsLegacy(),false);
 assert.deepEqual(db.all(),[{...row,ms:22000}]);
 db.close();
 fs.unlinkSync(join(home,'Escuchas','escuchas.sqlite'));
 db=openHistory(home);
 assert.equal(db.all()[0].ms,22000);
 db.clear();
 db.merge([row],{live:true});
 assert.deepEqual(db.all(),[]);
 db.close();
 db=openHistory(home);
 assert.equal(db.needsLegacy(),false);
 assert.deepEqual(db.all(),[]);
 db.close();
});
test('Un fallo del archivo de restauración revierte las nuevas escuchas',t=>{
 const db=profile(t),row=item();
 db.merge([row]);
 assert.throws(()=>db.merge([item()],{beforeCommit:()=>{throw Error('fallo de disco')}}));
 assert.deepEqual(db.all(),[row]);
});
test('Dos dispositivos, una escucha en curso y sincronizaciones repetidas',async t=>{
 const shared=folder(t),first=profile(t),second=profile(t);
 const password='Una historia 🎧';
 const sync=(store,key=password)=>exchange({store,folder:shared,password:key,tracks:()=>[]});
 const a=item(),b=item({title:'/Users/alguien/Music/a',artist:'https://ejemplo.test/?token=privado'});
 first.merge([a]);second.merge([b]);
 await sync(first);
 const path=join(shared,fs.readdirSync(shared)[0]);
 const bytes=fs.readFileSync(path);
 assert.equal(bytes.toString().includes(a.title),false);
 await assert.rejects(sync(second,'otra contraseña'));
 assert.equal(fs.readdirSync(shared).length,1);
 assert.deepEqual(second.all(),[b]);
 assert.deepEqual(await sync(second),{added:1,count:2});
 first.merge([{...a,ms:23000}]);
 assert.deepEqual(await sync(first),{added:1,count:2});
 assert.equal(first.all().find(r=>r.visit===b.visit).artist,'');
 await sync(second);
 assert.equal(second.all().find(r=>r.visit===a.visit).ms,23000);
 assert.equal(second.all().find(r=>r.visit===b.visit).title,b.title);
 const next=fs.readFileSync(path);
 assert.notDeepEqual(next,bytes);
 assert.deepEqual(await sync(first),{added:0,count:2});
 assert.deepEqual(fs.readFileSync(path),next);
 fs.writeFileSync(join(shared,'.Ondia-listening-pendiente.ondia.icloud'),'');
 await assert.rejects(sync(first),/iCloud/);
 fs.unlinkSync(join(shared,'.Ondia-listening-pendiente.ondia.icloud'));
 fs.writeFileSync(join(shared,'Ondia-listening-conflicto.ondia'),bytes.subarray(0,51));
 await assert.rejects(sync(first));
 assert.deepEqual(fs.readFileSync(path),next);
});
test('La exportación contiene escuchas y permite importar las fechas de iOS, Android y Mac',async t=>{
 const src=fixture(),row=item(),data=backup.capture({...src,listening:[row]});
 const path=join(folder(t),'escucha.ondia'),password='Diciembre 2026';
 await files.writeFile(path,data,password);
 assert.deepEqual(backup.prepare(await files.readFile(path,password),src).listening,[row]);
 assert.deepEqual(fromBackup({...data,platform:'android'}),[row]);
 assert.deepEqual(fromBackup({...data,platform:'ios',native:{ios:{aliases:{ref:'l2'},
   listens:[{...row,track:'ref',id:row.visit.toUpperCase(),date:row.at/1000-978307200,seconds:row.ms/1000}]}}}),[row]);
 assert.deepEqual(fromBackup({...data,native:{}}),[]);
 assert.throws(()=>fromBackup({...data,native:{listeningV1:[{...row,id:'../../bad'}]}}));
 assert.throws(()=>readLocal(path));
});
test('Solo se asocian coincidencias sin ambigüedad',()=>{
 const row=item(),other={...row,title:' vía ',id:'d2'};
 assert.equal(localize([row],[other])[0].id,'d2');
 assert.equal(localize([row],[other,{...other,id:'d3'}])[0].id,'l2');
});
