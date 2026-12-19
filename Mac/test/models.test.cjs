'use strict';
const test = require('node:test');
const assert = require('node:assert/strict');
const fs=require('node:fs');
const {join,basename}=require('node:path');
const os=require('node:os');
const {Readable}=require('node:stream');
const {setTimeout:wait}=require('node:timers/promises');
const {createModels}=require('../models.cjs');

function setup(t){
  const dir=fs.mkdtempSync(join(os.tmpdir(),'Ondia Pruebas ')),events=[];
  const models=createModels({dir,emit:(name,m)=>{assert.equal(name,'models');events.push(m);}});
  const original=global.fetch;
  t.after(()=>{global.fetch=original;models.close();fs.rmSync(dir,{recursive:true,force:true});});
  return {models,events,dir};
}
async function finish(models,engine='piper',retries=200){
  while(models.state()[engine].busy && retries-->0)await wait(15);
  const loaded=models.state()[engine];
  assert.ok(!loaded.busy,'El paquete sigue ocupado');
  return loaded;
}
test('Voces locales · catálogo y selección segura',async t=>{
  const {models}=setup(t);
  const state=await models.handle('modelState');
  assert.equal(state.piper.bytes,23477120);
  assert.equal(state.kokoro.bytes,349886476);
  assert.deepEqual(state.kokoro.voices.map(x=>x.id),['alex','dora','santa']);
  assert.deepEqual(state.piper.voices.map(x=>x.id),['1','0']);
  state.piper.voices[0].id='alterado';
  assert.equal(models.state().piper.voices[0].id,'1');
  for(const name of ['../foo','__proto__','bad','constructor',null]){
    await assert.rejects(models.handle('modelRemove',{engine:name}),/Kokoro/);
    await assert.rejects(models.render({engine:name,script:'Hola'}),/Kokoro/);
  }
  await assert.rejects(models.render({engine:'kokoro',script:'Prueba'}),/Instala/);
  await assert.rejects(models.handle('modelWrong',{engine:'piper'}),/desconocida/);
  const ac=new AbortController();ac.abort();
  await assert.rejects(models.render({engine:'piper',script:'Prueba',signal:ac.signal}),{name:'AbortError'});
  models.close();
  await assert.rejects(models.handle('modelInstall',{engine:'piper'}),{name:'AbortError'});
});
test('Voces locales · no se siguen redirecciones arbitrarias',async t=>{
  const {models,events}=setup(t);
  for(const url of ['http://github.com/x','https://github.com.sitio.invalid/','https://github.com@servidor.invalid/','https://release-assets.githubusercontent.com:8080/a']){
    let calls=0;
    global.fetch=async (u,o)=>{
      calls++;assert.equal(o.redirect,'manual');assert.equal(o.credentials,'omit');
      assert.equal(u.host,'github.com');assert.ok(!o.headers.Authorization);
      return Response.redirect(url,302);
    };
    await models.handle('modelInstall',{engine:'piper',url});
    const result=await finish(models);
    assert.equal(calls,1);assert.match(result.error,/destino/);
    assert.equal(result.installed,false);
  }
  assert.equal(events.at(-1).piper.busy,false);
});
test('Voces locales · descarga cancelable, no se solapan instalaciones',async t=>{
  const {models,dir}=setup(t);
  global.fetch=(_,o)=>new Promise((resolve,reject)=>{
    o.signal.throwIfAborted();o.signal.addEventListener('abort',()=>reject(o.signal.reason),{once:true});
  });
  const state=await models.handle('modelInstall',{engine:'piper'});
  assert.equal(state.piper.busy,true);
  await assert.rejects(models.handle('modelInstall',{engine:'kokoro'}),/Espera/);
  await models.handle('modelCancel',{engine:'kokoro'});
  assert.equal(models.state().piper.busy,true);
  await models.handle('modelCancel',{engine:'piper'});
  const result=await finish(models);
  assert.equal(result.error,'');assert.equal(result.installed,false);
  assert.deepEqual(fs.readdirSync(join(dir,'voces-locales')),[]);
});
test('Voces locales · verificación del tamaño, hash y limpieza del paquete rechazado',async t=>{
  const {models,events,dir}=setup(t);
  const bytes=models.state().piper.bytes;
  for(const fake of [
    ()=>new Response('error',{status:404}),
    ()=>new Response('error',{headers:{'content-length':'5'}}),
    ()=>new Response('incompleto'),
    ()=>new Response(new Uint8Array(bytes),{headers:{'content-length':String(bytes)}})
  ]){
    global.fetch=async()=>fake();
    await models.handle('modelInstall',{engine:'piper'});
    const s=await finish(models);
    assert.ok(s.error);assert.equal(s.installed,false);
    assert.deepEqual(fs.readdirSync(join(dir,'voces-locales')),[]);
  }
  assert.ok(events.some(e=>e.piper.percent===85));
  assert.ok(!events.some(e=>e.piper.phase==='extract'));
});
test('Voces locales · borrar no sigue enlaces fuera de la aplicación',async t=>{
  const {models,dir}=setup(t);
  const canary=join(dir,'archivo');
  fs.writeFileSync(canary,'ok');
  fs.symlinkSync(dir,join(dir,'voces-locales','piper'),'dir');
  await models.handle('modelRemove',{engine:'piper'});
  assert.equal(fs.readFileSync(canary,'utf8'),'ok');
  assert.equal(models.state().piper.installed,false);
});
test('Voces locales · binarios incluidos para Apple Silicon',()=>{
  for(const basename of ['sherpa-onnx.node','libonnxruntime.dylib','libsherpa-onnx-c-api.dylib']){
    const file=join(__dirname,'..','model-runtime',basename);
    const h=Buffer.alloc(8);const fd=fs.openSync(file,'r');
    try{fs.readSync(fd,h);}finally{fs.closeSync(fd);}
    assert.equal(h.readUInt32LE(0),0xfeedfacf);
    assert.equal(h.readUInt32LE(4),0x0100000c);
  }
});

// Sin transferencias de red. Opcionalmente usar los dos .tar.bz2 oficiales
// guardados en la carpeta ONDIA_TEST_MODEL_PACKS para verificar los datos reales.
const folder=process.env.ONDIA_TEST_MODEL_PACKS;
test('Voces locales · instalación completa, reinicio y síntesis en Apple Silicon',{skip:!folder},async t=>{
  const {models,dir}=setup(t);
  global.fetch=async url=>{
    const f=join(folder,basename(url.pathname));
    return new Response(Readable.toWeb(fs.createReadStream(f)),{headers:{'content-length':String(fs.statSync(f).size)}});
  };
  for(const engine of ['piper','kokoro']){
    await models.handle('modelInstall',{engine});
    const s=await finish(models,engine,20000);
    assert.equal(s.error,'');assert.equal(s.installed,true);
    const newSession=createModels({dir});
    try{
      assert.equal(newSession.state()[engine].installed,true);
      if(process.platform==='darwin' && process.arch==='arm64'){
        for(const v of s.voices){
          const {mime,data}=await newSession.render({engine,voice:v.id,script:'¿Quién se apunta? Ponemos algo de música en Ondia, tu emisora.'});
          assert.equal(mime,'audio/wav');
          assert.equal(data.toString('ascii',0,4),'RIFF');
          assert.equal(data.readUInt32LE(24),engine==='piper'?22050:24000);
          assert.equal(data.readUInt32LE(40),data.length-44);
        }
      }
      await newSession.handle('modelRemove',{engine});
      assert.equal(newSession.state()[engine].installed,false);
    }finally{newSession.close();}
  }
});
