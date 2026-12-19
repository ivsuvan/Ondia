'use strict';
const test=require('node:test'),assert=require('node:assert/strict');
const fs=require('node:fs'),{join}=require('node:path');
const {slices,RATE}=require('../studio/slice.cjs');
const {pcmInfo,audioInfo}=require('../studio/engine.cjs');
const file=fs.readFileSync(join(__dirname,'../studio/luna-ref.wav'));
const voice=file.subarray(pcmInfo(file).offset,pcmInfo(file).offset+pcmInfo(file).size);
const BPS=RATE*2;
function recording(seconds,positions=[],extra=0){
 const buf=Buffer.alloc(44+BPS*seconds+extra*2);
 file.copy(buf,0,0,36);
 buf.writeUInt32LE(buf.length-8,4);
 buf.write('data',36);buf.writeUInt32LE(buf.length-44,40);
 for(const t of positions)voice.copy(buf,44+Math.round(t*BPS));
 return buf;
}
function tone(buf,seconds){
 for(let i=0;i<seconds*RATE;i++){
  const t=2*Math.PI*i/RATE;
  buf.writeInt16LE(6000*(Math.sin(t*440)+Math.sin(t*550)+Math.sin(t*660)),44+2*i);
 }
 return buf;
}
test('Dos minutos exactos, con la única frase al final, y una muestra por encima del límite',()=>{
 const full=recording(120,[115.7]),orig=Buffer.from(full);
 const [s]=slices(full);
 assert.ok(s.start>=115.4&&s.duration>3.9);
 assert.equal(s.sourceDuration,120);
 assert.equal(s.duration,audioInfo(s.data).duration);
 const start=44+Math.round(s.start*BPS);
 assert.deepEqual(s.data.subarray(44),full.subarray(start,start+s.data.length-44));
 assert.deepEqual(full,orig);
 assert.throws(()=>slices(recording(120,[115],1)),/2 minutos/);
 assert.throws(()=>slices(recording(120)),/voz clara/);
});
test('Las tomas breves conservan cada muestra. Se eliminan los metadatos de entrada',()=>{
 for(const seconds of [.5,1,2,4,10,15]){
  const buf=tone(recording(seconds),seconds);
  const x=slices(buf);
  assert.equal(x.length,1);assert.deepEqual(x[0].data,buf);
 }
 const clean=recording(4,[0]);
 const tagged=Buffer.concat([clean.subarray(0,36),Buffer.from('JUNK\x09\x00\x00\x00mis datos\x00'),clean.subarray(36)]);
 tagged.writeUInt32LE(tagged.length-8,4);
 assert.deepEqual(slices(tagged)[0].data,clean);
 assert.throws(()=>slices(tone(recording(.25),.25)),/breve/);
});
test('Prefiere una frase a un acorde sostenido y ofrece otros tramos diferentes',()=>{
 const buf=tone(recording(120,[30,34.45,51,55.45,95,99.45]),20);
 const picks=slices(buf);
 assert.ok(picks.length>=3&&picks.length<=5);
 assert.ok(picks[0].start>29&&picks[0].duration>=7);
 assert.deepEqual(picks,slices(buf));
 for(const p of picks){
  assert.ok(p.duration>=.5&&p.duration<=15);
  assert.ok(p.start+p.duration<=120);
  assert.equal(p.duration,audioInfo(p.data).duration);
 }
});
test('Una toma continua se recorta sin obligar a editarla antes',()=>{
 const buf=recording(120,Array.from({length:29},(_,i)=>4.28*i));
 const picks=slices(buf);
 assert.equal(picks.length,5);
 for(const {duration} of picks)assert.ok(duration>=6&&duration<=15);
});
test('M4A a 2 minutos con relleno del último paquete AAC y duración de reproducción comprobada',async t=>{
 const {importedSlices}=require('../studio/slice.cjs');
 const dir=fs.mkdtempSync(join(require('node:os').tmpdir(),'ondia-test-'));
 t.after(()=>fs.rmSync(dir,{recursive:true,force:true}));
 const name=join(dir,'toma.m4a');
 const head=Buffer.alloc(64);
 head.writeUInt32BE(8,0);head.write('ftyp',4);
 head.writeUInt32BE(56,8);head.write('moov',12);
 head.writeUInt32BE(48,16);head.write('mvhd',20);
 head.writeUInt32BE(1000,36);head.writeUInt32BE(120000,40);
 fs.writeFileSync(name,head);
 const padded=recording(120,[114],12);
 assert.equal((await importedSlices(padded,name))[0].sourceDuration,120);
 await assert.rejects(importedSlices(padded,'toma.wav'),/2 minutos/);
 await assert.rejects(importedSlices(recording(121,[114]),name),/2 minutos/);
 head.writeUInt32BE(120001,40);fs.writeFileSync(name,head);
 await assert.rejects(importedSlices(padded,name),/2 minutos/);
 fs.writeFileSync(name,head.subarray(0,39));
 await assert.rejects(importedSlices(padded,name),/2 minutos/);
});
