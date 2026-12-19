'use strict';
const test=require('node:test');
const assert=require('node:assert/strict');
const {EventEmitter}=require('node:events');
const {PassThrough}=require('node:stream');
const {readFileSync}=require('node:fs');
const {join}=require('node:path');
const {setImmediate:tick}=require('node:timers/promises');
const {VoiceWorker}=require('../studio/engine.cjs');
const clip=readFileSync(join(__dirname,'../studio/luna-ref.wav'));
const wav=clip.toString('base64');
const request={text:'Una frase breve de prueba.'};

function simulated(t,limits={}){
 const sessions=[],progress=[];
 const worker=new VoiceWorker(__dirname,s=>progress.push(s),(_cmd,args,opts)=>{
  assert.equal(args.at(-1),'3');
  assert.equal(opts.stdio[3],'pipe');
  const proc=new EventEmitter();
  proc.stdin=new PassThrough();proc.stdout=new PassThrough();
  proc.stdio=[proc.stdin,proc.stdout,null,new PassThrough()];
  proc.jobs=[];proc.cancels=[];
  proc.stdin.on('data',buf=>proc.jobs.push(JSON.parse(buf)));
  proc.stdio[3].on('data',buf=>proc.cancels.push(buf.toString().trim()));
  proc.kill=signal=>{proc.killed=signal;return true};
  proc.send=message=>proc.stdout.write(JSON.stringify(message)+'\n');
  proc.boot=(canCancel=true)=>proc.send({ready:true,device:'mps',canCancel});
  proc.answer=()=>proc.send({id:proc.jobs.at(-1).id,wav});
  sessions.push(proc);
  return proc;
 },limits);
 t.after(()=>worker.quit());
 return {worker,sessions,progress};
}

test('Saltar durante la carga mantiene una sola instancia y no genera la frase descartada',async t=>{
 const {worker,sessions}=simulated(t);
 const c=new AbortController(),a=worker.generate(request,c.signal);
 c.abort();
 await assert.rejects(a,{name:'AbortError'});
 const b=worker.generate(request);
 const [first]=sessions;
 assert.equal(sessions.length,1);
 first.boot();await tick();
 assert.equal(first.jobs.length,1);
 first.answer();
 assert.deepEqual(await b,clip);
 assert.equal(first.killed,undefined);
 assert.equal(first.cancels.length,0);
});

test('Señal de cancelación por identificador, progreso y reutilización del proceso tras el acuse',async t=>{
 const {worker,sessions,progress}=simulated(t);
 const c=new AbortController(),a=worker.generate(request,c.signal);
 const [proc]=sessions;
 proc.boot();await tick();
 const {id}=proc.jobs[0];
 proc.send({id,phase:'reference'});
 proc.send({id,phase:'step',step:12,part:1,parts:2});
 assert.ok(progress.some(s=>s.includes('Paso 12')&&s.includes('Tramo 1 de 2')));
 assert.ok(!progress.join(' ').includes(request.text));
 c.abort();
 assert.deepEqual(proc.cancels,[id]);
 await assert.rejects(worker.generate(request),/ocupado/);
 proc.send({id,cancelled:true});
 await assert.rejects(a,{name:'AbortError'});
 const next=worker.generate(request);
 await tick();
 assert.notEqual(proc.jobs[1].id,id);
 proc.answer();
 assert.deepEqual(await next,clip);
 assert.equal(proc.killed,undefined);
 assert.equal(sessions.length,1);
});

test('Un audio recibido al mismo tiempo que la cancelación no se entrega al DJ',async t=>{
 const {worker,sessions}=simulated(t);
 const c=new AbortController(),a=worker.generate(request,c.signal);
 const [proc]=sessions;
 proc.boot();await tick();
 c.abort();proc.answer();
 await assert.rejects(a,{name:'AbortError'});
 assert.equal(proc.killed,undefined);
});

test('Si Python se queda bloqueado, se interrumpe y la siguiente petición crea un proceso limpio',async t=>{
 const {worker,sessions}=simulated(t,{cancel:35});
 const c=new AbortController(),a=worker.generate(request,c.signal);
 const [old]=sessions;
 old.boot();await tick();
 c.abort();
 await assert.rejects(a,{name:'AbortError'});
 assert.equal(old.killed,'SIGKILL');
 const b=worker.generate(request);
 old.answer();old.emit('close');
 const fresh=sessions[1];
 fresh.boot();await tick();fresh.answer();
 assert.deepEqual(await b,clip);
 assert.equal(fresh.killed,undefined);
});

test('Si no hay canal auxiliar, cancelar también desatasca el turno',async t=>{
 const {worker,sessions}=simulated(t);
 const c=new AbortController(),a=worker.generate(request,c.signal);
 const [old]=sessions;
 old.boot(false);await tick();c.abort();
 await assert.rejects(a,{name:'AbortError'});
 assert.equal(old.killed,'SIGKILL');
 assert.equal(old.cancels.length,0);
});

test('La falta de progreso, una carga detenida y un trabajo interminable tienen límites propios',async t=>{
 for(const limit of ['inactive','load','total']){
  const {worker,sessions}=simulated(t,{[limit]:45});
  const a=worker.generate(request);
  const [old]=sessions;
  let timer;
  if(limit!=='load'){old.boot();await tick()}
  if(limit==='total')timer=setInterval(()=>old.send({id:old.jobs[0].id,phase:'step',step:1}),5);
  try{await assert.rejects(a,/demasiado/)}finally{clearInterval(timer)}
  assert.equal(old.killed,'SIGKILL');
 }
});

test('Una petición descartada antes de arrancar no toca el modelo',async t=>{
 const {worker,sessions}=simulated(t);
 await assert.rejects(worker.generate(request,AbortSignal.abort()),{name:'AbortError'});
 assert.equal(sessions.length,0);
});

test('Una falta de memoria libera el proceso y conserva el diagnóstico',async t=>{
 const {worker,sessions}=simulated(t);
 const a=worker.generate(request);
 const [old]=sessions;
 old.boot();await tick();
 old.send({id:old.jobs[0].id,restart:true,error:'Memoria insuficiente.'});
 await assert.rejects(a,/Memoria insuficiente/);
 assert.equal(old.killed,'SIGKILL');
 assert.equal(worker.session,null);
});
