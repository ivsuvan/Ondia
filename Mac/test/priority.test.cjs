'use strict';
const test=require('node:test'),assert=require('node:assert/strict');
const {setTimeout:sleep}=require('node:timers/promises');
const fs=require('node:fs'),os=require('node:os'),{join}=require('node:path');
const {VoiceQueue}=require('../studio/queue.cjs');
const speech=require('../speech.cjs'),create=require('../studio.cjs');
const clip=join(__dirname,'../studio/luna-ref.wav'),wav=fs.readFileSync(clip);

test('Una orden manual interrumpe la precarga, espera su salida y la reanuda sin solapar trabajos',async()=>{
 const q=new VoiceQueue(),events=[];
 let start=0;
 const active=q.submit(async signal=>{
  events.push('fondo');
  if(++start===1){
   try{await sleep(5000,null,{signal})}
   finally{await sleep(5);events.push('pausa')}
  }
  return 1;
 });
 const another=q.submit(async()=>{events.push('segunda');return 2});
 const trial=q.submit(async()=>{events.push('prueba');return 3},null,true);
 assert.deepEqual(await Promise.all([active,another,trial]),[1,2,3]);
 assert.deepEqual(events,['fondo','pausa','prueba','fondo','segunda']);
});
test('Si el oyente pasa de pista se retiran la locución interrumpida y las que aún no empezaron',async()=>{
 const q=new VoiceQueue(),ctrl=new AbortController();
 let runs=0;
 const background=q.submit(async signal=>{runs++;await sleep(5000,null,{signal})},ctrl.signal);
 const skipped=q.submit(async()=>{runs++},ctrl.signal);
 const urgent=q.submit(async()=>{ctrl.abort();return 'voz'},null,true);
 await Promise.all([assert.rejects(background,{name:'AbortError'}),assert.rejects(skipped,{name:'AbortError'})]);
 assert.equal(await urgent,'voz');assert.equal(runs,1);
 assert.equal(q.pending.length,0);
 assert.equal(await q.submit(async()=>42),42);
});
test('Detener libera también las peticiones en espera y no vuelve a lanzar el trabajo aplazado',async()=>{
 const q=new VoiceQueue();
 const active=q.submit(signal=>sleep(5000,null,{signal}));
 const trial=q.submit(async()=>assert.fail('No debe ejecutarse'),null,true);
 q.stop();
 await Promise.all([assert.rejects(active,/detenido/),assert.rejects(trial,/detenido/)]);
 assert.equal(await q.submit(async()=>7),7);
});
function setup(t){
 const home=fs.mkdtempSync(join(os.tmpdir(),'Estudio-'));
 const calls=[];
 const worker={quit(){},async generate(args,signal){
  const ref=fs.readFileSync(args.reference);
  calls.push({signal,text:args.text,file:args.reference,ref});
  if(args.text==='Prueba de error.')throw Error('VoxCPM2 ha tardado demasiado.');
  if(args.text==='Cancelar.'||args.text==='En cola.'&&calls.filter(c=>c.text===args.text).length===1)
   await sleep(5000,null,{signal});
  return wav;
 }};
 const options={home,getWindow:()=>null,dialog:{showOpenDialog:async()=>({filePaths:[clip]})},
  adapters:{installed:()=>true,convert:fs.promises.copyFile,worker}};
 const studio=create(options);
 t.after(()=>{studio.close();fs.rmSync(home,{recursive:true,force:true})});
 return {calls,studio,options};
}
test('Perfil importado, guardado, prueba con el DJ activo, salto, intervención y reapertura sin servidor',async t=>{
 const {studio,calls,options}=setup(t);
 const choice=await studio.handle('labChoose',{consent:true});
 const preview=await studio.handle('labPreview',{fromClip:true});
 const {id}=await studio.handle('labSave',{name:'Mi emisora',nonce:preview.nonce});
 const config={engine:'studio',voice:id,studioMode:'local'};
 const keys={studio:studio.direct()};
 assert.ok(!keys.studio.url&&!keys.studio.token);
 const voices=await speech.voices('studio',keys);
 assert.equal(voices.find(v=>v.id===id).name,'Mi emisora');
 const run=(script,params={})=>speech.render({script,options:config,keys,...params});
 const first=run('En cola.');
 const second=run('Siguiente canción.');
 const trial=await run('Locución manual.',{preview:true,moment:'now'});
 assert.deepEqual(trial.data,wav);
 await Promise.all([first,second]);
 assert.ok(calls[1].signal.aborted);
 assert.deepEqual(calls.slice(1).map(c=>c.text),['En cola.','Locución manual.','En cola.','Siguiente canción.']);
 const ctrl=new AbortController();
 const cancel=run('Cancelar.',{preview:true,moment:'now',signal:ctrl.signal});
 ctrl.abort();await assert.rejects(cancel,{name:'AbortError'});
 await assert.rejects(run('Prueba de error.',{preview:true}),/VoxCPM2 ha tardado demasiado/);
 assert.deepEqual((await run('Ahora mismo.',{moment:'now'})).data,wav);
 studio.close();
 const reopened=create(options);t.after(()=>reopened.close());
 const again=await run('Tras reiniciar.',{keys:{studio:reopened.direct()},preview:true});
 assert.deepEqual(again.data,wav);
 for(const c of calls.slice(1)){
  assert.ok(c.file.endsWith('/'+id+'.wav'));
  assert.deepEqual(c.ref,choice.data);
 }
});
test('Cancelar el diseño conserva la grabación y deja probarla otra vez',async t=>{
 const {studio}=setup(t);
 await studio.handle('labChoose',{consent:true});
 const first=studio.handle('labPreview',{fromClip:true});
 await studio.handle('labStopPreview');
 await assert.rejects(first,/cancelada/);
 const retry=await studio.handle('labPreview',{fromClip:true});
 assert.deepEqual(retry.data,wav);
});
