'use strict';
// Comparar solo el cálculo de pulso. La decodificación con ffmpeg se hace una vez antes de medir.
const child=require('node:child_process'),path=require('node:path');
const ref=require.resolve('../ui/beats.js');
const active=require('../ui/ondia-engine.js');if(!active)throw Error('need engine');
function load(core){
 globalThis.OndiaEngine=core;delete require.cache[ref];return require(ref);
}
const rust=load(active),classic=load(null),rate=16000;
const sets=[1,2,3].map(i=>{
 const b=child.execFileSync('ffmpeg',['-v','error','-i',path.join(__dirname,'../ui/demo/'+i+'.mp3'),'-ac','1','-ar','16000','-f','s16le','-'],{maxBuffer:4000000});
 const f=Float32Array.from(new Int16Array(b.buffer,b.byteOffset,b.byteLength/2),x=>x/32768);
 const duration=f.length/rate,length=Math.min(20,Math.floor(duration/3));
 return [.25,.5,.75].map(center=>{const off=Math.floor((duration*center-length/2)*rate);return [f.slice(off,off+length*rate)]})
});
function measure(player){
 const begin=performance.now();const reads=sets.map(s=>player.measure(s,rate));const ms=performance.now()-begin;
 if(reads.some((v,i)=>!v||Math.abs(v.bpm-[84,108,122][i])>.11))throw Error(JSON.stringify(reads));
 return ms;
}
console.log(process.version,active.backend,sets.map(s=>s.map(p=>p[0].length/rate)));
console.log('rust',sets.map(s=>rust.measure(s,rate)),'classic',sets.map(s=>classic.measure(s,rate)));
console.log('raw grids',sets.map(s=>s.map(p=>active.detect(p[0],rate)?.[0])));
for(let i=0;i<5;i++){measure(classic);measure(rust)}
const values={rust:[],classic:[]};
for(let i=0;i<21;i++){
 const order=i%2?[['rust',rust],['classic',classic]]:[['classic',classic],['rust',rust]];
 for(const [name,player] of order)values[name].push(measure(player));
}
for(const [k,v] of Object.entries(values)){v.sort((a,b)=>a-b);console.log(k,'ms min/median/max',v[0],v[10],v.at(-1))}
