'use strict';
const test=require('node:test'),assert=require('node:assert/strict');
const fs=require('node:fs'),os=require('node:os'),{join}=require('node:path');
const {setTimeout:wait}=require('node:timers/promises');
const create=require('../studio.cjs'),speech=require('../speech.cjs');
const {privateIP,authorized,speechRequest,openServer}=require('../studio/server.cjs');
const {audioInfo}=require('../studio/engine.cjs');
const files=require('../studio/install.cjs');
function sound(seconds=4){
 const a=Buffer.alloc(44+seconds*32000);a.write('RIFF');a.writeUInt32LE(a.length-8,4);
 a.write('WAVEfmt ',8);a.writeUInt32LE(16,16);a.writeUInt16LE(1,20);a.writeUInt16LE(1,22);
 a.writeUInt32LE(16000,24);a.writeUInt32LE(32000,28);a.writeUInt16LE(2,32);a.writeUInt16LE(16,34);
 a.write('data',36);a.writeUInt32LE(a.length-44,40);
 for(let i=44;i<a.length;i+=2)a.writeInt16LE(16000*Math.sin(i/15),i);return a;
}
function setup(t,installed=true){
 const home=fs.mkdtempSync(join(os.tmpdir(),'Voces de Ondia '));
 const clip=join(home,'audio.wav');fs.writeFileSync(clip,sound());
 let jobs=0,peak=0,calls=[];
 const opts={home,emit(){},getWindow:()=>null,dialog:{showMessageBox:async()=>({response:1}),showOpenDialog:async()=>({filePaths:[clip]})},
  adapters:{installed:()=>installed,port:0,convert:fs.promises.copyFile,worker:{quit(){},async generate(req){
   jobs++;peak=Math.max(jobs,peak);calls.push(req);await wait(15);jobs--;
   if(req.reference)assert.ok(fs.existsSync(req.reference));return sound();
  }}}};
 const engine=create(opts);
 t.after(()=>{engine.close();fs.rmSync(home,{recursive:true,force:true})});
 return {home,engine,opts,clip,calls,peak:()=>peak};
}
test('Estudio local · protege el catálogo y el audio, comparte un proceso, nunca expone las grabaciones',async t=>{
 const {home,engine,calls,peak}=setup(t);
 const [c,c2]=await Promise.all([engine.connect(),engine.connect()]);
 assert.deepEqual(c,c2);
 assert.ok(!JSON.stringify(engine.state()).includes(c.token));
 const headers={Authorization:'Bearer '+c.token};
 assert.equal((await fetch(c.url+'/v1/audio/voices')).status,401);
 assert.equal((await fetch(c.url+'/v1/audio/voices',{headers:{...headers,Origin:'https://example.org'}})).status,401);
 assert.equal((await fetch(c.url+'/v1/audio/speech',{method:'POST',headers:{...headers,'Content-Type':'application/json'},body:'{'})).status,422);
 assert.equal((await fetch(c.url+'/v1/audio/speech',{method:'POST',headers:{...headers,'Content-Type':'application/json'},body:'x'.repeat(20000)})).status,413);
 assert.equal((await fetch(c.url+'/v1/audio/voices/luna.wav',{headers})).status,404);
 const list=await speech.voices('studio',{studio:c});
 assert.deepEqual(list.map(x=>x.id),['default','luna','bruno','vera','leo']);
 assert.equal(calls.length,0);
 const speak=script=>speech.render({script,keys:{studio:c},options:{engine:'studio',voice:'bruno',style:'fun',rate:1.05}});
 const audio=await Promise.all(['Comienza la noche.','Y ahora la siguiente.'].map(speak));
 assert.equal(peak(),1);assert.equal(calls.length,3);assert.ok(calls[0].description.includes('Spain'));
 assert.equal(calls[1].reference,calls[2].reference);assert.equal(calls[2].speed,1.05);
 assert.ok(calls[1].reference.startsWith(home));
 assert.equal(audioInfo(audio[0].data).duration,4);
 await engine.handle('labRelease');const next=await engine.connect();
 assert.notEqual(c.token,next.token);
 await speech.render({script:'Otra vez.',keys:{studio:next},options:{engine:'studio',voice:'bruno'}});
 assert.equal(calls.length,4);
});
test('Diseñar, escuchar, guardar, recuperar y eliminar una voz. Solo se conserva la referencia aprobada',async t=>{
 const {engine,opts,clip,calls}=setup(t);
 const preview=await engine.handle('labPreview',{description:'warm adult woman'});
 assert.equal(calls.length,2);assert.equal(audioInfo(preview.data).duration,4);
 await assert.rejects(engine.handle('labSave',{nonce:'fake',name:'DJ'}),/Prueba/);
 await assert.rejects(engine.handle('labSave',{nonce:preview.nonce,name:''}),/nombre/);
 const row=await engine.handle('labSave',{nonce:preview.nonce,name:'Mi DJ'});
 assert.match(row.id,/^v_[a-f0-9]{16}$/);
 await assert.rejects(engine.handle('labSave',{nonce:preview.nonce,name:'DJ'}),/Prueba/);
 const copy=join(opts.home,'export.wav');
 opts.dialog.showSaveDialog=async()=>({canceled:false,filePath:copy});
 const e=await engine.handle('labExport',{id:row.id});
 assert.ok(e.text.startsWith('Llevo toda la mañana'));
 assert.equal(e.duration,4);
 assert.equal(audioInfo(fs.readFileSync(copy)).rate,16000);
 await assert.rejects(engine.handle('labExport',{id:'../test'}),/perfil/);
 const second=create(opts);t.after(()=>second.close());
 assert.deepEqual(second.state().profiles,[row]);
 assert.equal(await second.handle('labDelete',{id:'../audio'}),false);
 assert.equal(await second.handle('labDelete',{id:row.id}),true);
 assert.equal(second.state().profiles.length,0);
 assert.equal(fs.existsSync(clip),true);
 await assert.rejects(second.handle('labChoose',{}),/permiso/);
 await assert.rejects(second.handle('labPreview',{fromClip:true}),/muestra/);
 const meta=await second.handle('labChoose',{consent:true});assert.equal(meta.duration,4);
 const p=await second.handle('labPreview',{fromClip:true});
 assert.equal(calls.length,3);await second.handle('labDiscard');
 await assert.rejects(second.handle('labSave',{nonce:p.nonce,name:'Sin guardar'}),/Prueba/);
 fs.writeFileSync(clip,sound(2));
 assert.equal((await second.handle('labChoose',{consent:true})).duration,2);
});
test('Sin instalar no hay generación, descarga implícita ni servidor',async t=>{
 const {engine,calls}=setup(t,false);
 await assert.rejects(engine.connect(),/Instala/);assert.equal(calls.length,0);
 await assert.rejects(engine.handle('labPreview',{description:'prueba de radio'}),/Instala/);
 await assert.rejects(engine.handle('labShare',{host:'127.0.0.1'}),/Instala/);
 assert.equal(await engine.handle('labPairCode'),'');
});
test('Entrada y salida de voz limitadas, la red pública y las rutas locales no se admiten',async()=>{
 for(const a of ['192.168.10.8','172.31.12.3','10.9.4.3','100.88.2.2'])assert.ok(privateIP(a));
 for(const a of ['::','::1','0.0.0.0','192.167.1.1','172.32.0.1','localhost','10.0.0.1.example.org','127.0.0.1','100.63.1.2'])assert.ok(!privateIP(a));
 assert.equal(authorized('Bearer token','token'),true);assert.equal(authorized('Bearer x','token'),false);
 await assert.rejects(openServer({host:'0.0.0.0'}),/privada/);
 for(const p of [{},{input:' '},{input:'Hola',voice:'../../prueba'},{input:'hola',speed:2},{input:'a'.repeat(1024)}])assert.equal(speechRequest(p),null);
 assert.deepEqual(speechRequest({input:'Hola',reference:'/tmp/x',file:'x'}),{voice:'default',text:'Hola',speed:1,instructions:''});
 assert.throws(()=>audioInfo(Buffer.alloc(9000)),/abrir/);
 const empty=sound();empty.fill(0,44);assert.throws(()=>audioInfo(empty),/apenas/);
});
test('Descargas de VoxCPM2 con tamaño, versión y hash fijos',async t=>{
 assert.equal(files.MANIFEST.length,6);let bytes=0;
 for(const [,size,hash] of files.MANIFEST){assert.match(hash,/^[a-f0-9]{64}$/);bytes+=size}
 assert.ok(bytes>4.95e9&&bytes<4.97e9);
 const {home,clip}=setup(t);
 const target=join(home,'target');fs.copyFileSync(clip,target+'.part');
 const hash=await files.checksum(clip);
 await files.fetchVerified('unused',target,fs.statSync(clip).size,hash,new AbortController().signal);
 assert.equal(await files.checksum(target),hash);assert.ok(!fs.existsSync(target+'.part'));
 assert.equal(files.installed(home),false);
});


test('Luna está disponible en los dos formatos y no se vuelve a diseñar',async t=>{
 const {engine,calls}=setup(t);
 const c=await engine.connect();
 await speech.render({script:'¿Otra vez esta canción?',keys:{studio:c},options:{engine:'studio',voice:'default'}});
 assert.equal(calls.length,1);
 const ref=audioInfo(fs.readFileSync(calls[0].reference)),demo=audioInfo(fs.readFileSync(join(__dirname,'../ui/voces/luna.wav')));
 assert.equal(ref.rate,16000);assert.equal(demo.rate,48000);assert.equal(ref.duration,demo.duration)
});

test('Importar sin límite de bytes, elegir otro fragmento y guardar solo el aprobado',async t=>{
 const {home,engine,opts,clip}=setup(t);
 const original=join(home,'toma-estereo.wav');
 fs.writeFileSync(original,Buffer.alloc(120*44100*4));
 const raw=sound(120);
 opts.dialog.showOpenDialog=async()=>({filePaths:[original]});
 // The test converter simulates the system PCM conversion.
 const alt=create({...opts,adapters:{...opts.adapters,convert:async(src,out)=>{
  assert.equal(src,original);await fs.promises.writeFile(out,raw);
 }}});
 t.after(()=>alt.close());
 const choose=()=>alt.handle('labChoose',{consent:true});
 const first=await choose();
 assert.equal(first.sourceDuration,120);assert.ok(first.count>1);
 assert.ok(first.duration<=15);
 opts.dialog.showOpenDialog=async()=>({canceled:true});
 assert.equal(await choose(),null);
 const before=await alt.handle('labPreview',{fromClip:true});
 await assert.rejects(alt.handle('labAnother'),/permiso/);
 const second=await alt.handle('labAnother',{consent:true});
 assert.notEqual(first.start,second.start);
 await assert.rejects(alt.handle('labSave',{nonce:before.nonce,name:'Antigua'}),/Prueba/);
 const after=await alt.handle('labPreview',{fromClip:true});
 const row=await alt.handle('labSave',{nonce:after.nonce,name:'Nueva'});
 const saved=fs.readFileSync(join(home,'Estudio','voces',row.id+'.wav'));
 assert.deepEqual(saved,second.data);
 assert.equal(alt.state().hasClip,false);
 assert.equal(fs.statSync(original).size,120*44100*4);
 assert.ok(!fs.readdirSync(join(home,'Estudio')).some(n=>/^(clip|prueba)-/.test(n)));
 assert.equal(engine.state().hasClip,false);
 assert.ok(fs.existsSync(clip));
});
test('Descartar durante la conversión o la prueba no recupera audio obsoleto',async t=>{
 const {engine,opts,clip}=setup(t);
 fs.writeFileSync(clip,sound(24));
 let done;
 const deferred=new Promise(resolve=>{done=resolve});
 const other=create({...opts,adapters:{...opts.adapters,convert:async(src,dst)=>{
  await deferred;await fs.promises.copyFile(src,dst);
 }}});
 t.after(()=>other.close());
 const action=other.handle('labChoose',{consent:true});
 await wait(5);
 await other.handle('labDiscard');done();
 assert.equal(await action,null);assert.equal(other.state().hasClip,false);
 await engine.handle('labChoose',{consent:true});
 const preview=engine.handle('labPreview',{fromClip:true});
 await engine.handle('labDiscard');
 await assert.rejects(preview,/cambiado/);
 assert.equal(engine.state().hasClip,false);
});
