'use strict';
const assert=require('node:assert/strict');
const test=require('node:test');
const {detect,measure,consensus,plan,boundedSpan,compensate}=require('../ui/beats.js');
const rate=16000;
function clicks(bpm,phase=.17,length=20){
 const samples=new Float32Array(length*rate);
 for(let t=phase;t<length;t+=60/bpm)for(let i=0;i<800;i++)
   samples[Math.round(t*rate)+i]=Math.exp(-i/130)*Math.sin(i*.07);
 return [samples]
}
const phaseError=(a,b,period)=>Math.abs(a-b-Math.round((a-b)/period)*period);

test('El tempo global se decide por mayoría sin promediar octavas ni inventar un valor de desempate',()=>{
 assert.deepEqual(measure([clicks(81),clicks(162),clicks(81)],rate),{bpm:81,segments:2});
 assert.deepEqual(measure([clicks(162),clicks(81),clicks(162)],rate),{bpm:162,segments:2});
 assert.equal(measure([clicks(81),clicks(162),[new Float32Array(20*rate)]],rate),null);
 assert.equal(consensus([{bpm:81,confidence:.50}]),null);
 assert.deepEqual(consensus([{bpm:81,confidence:.51},null,null]),{bpm:81,segments:1});
 assert.equal(consensus([80,90,110].map(bpm=>({bpm,confidence:.95}))),null);
 assert.equal(consensus([115,116,140].map(bpm=>({bpm,confidence:.95}))).bpm,115.5);
});
test('Tempos, fases, desfases de inicio y final, metrónomo rápido y velocidades no enteras',()=>{
 for(const tempo of [64,73,80,98,106.4,108,116,124,138.3,157,176,185])for(const tail of [false,true]){
   const g=detect(clicks(tempo),rate,tail);
   assert.ok(g&&Math.abs(g.bpm-tempo)<.09,String(tempo));
   assert.ok(phaseError(g.phase,.17-(tail?20:0),60/tempo)<.012);
 }
});
test('Silencio, ruido, tono sostenido y muestra insuficiente no generan pulsos',()=>{
 let seed=414;
 const noise=()=>{seed=(seed*1664525+1013904223)>>>0;return seed/2147483648-1};
 for(const waveform of [()=>0,noise,(_,i)=>Math.sin(i*.15)]) {
   const pcm=Float32Array.from({length:rate*18},waveform);
   assert.equal(detect([pcm],rate,true),null)
 }
 assert.equal(detect(clicks(120,.17,4),rate),null)
});
test('El inicio audible de la entrante cae en la rejilla saliente, también a doble o medio tempo',()=>{
 for(const [a,b] of [[120,114],[96,98],[108,122],[90,175],[180,91]]){
   const out=detect(clicks(a,.135),rate,true),into=detect(clicks(b,.31),rate);
   for(const speed of [.75,1,1.25])for(const mixSeconds of [4,8,12,16]){
     const m=plan(out,into,{mixSeconds,mixLimit:12,speed});
     assert.equal(m.sync,true);
     assert.ok(m.span<=mixSeconds*speed+1e-7&&m.span>mixSeconds*speed-m.period-1e-7);
     assert.ok(Math.abs(m.ratio-1)<=.12001);
     assert.ok(phaseError(m.span+out.phase,into.phase/m.ratio,m.period)<1e-7);
     const short=boundedSpan(m,3.8);
     assert.ok(short<=3.8&&short<=m.span);
     assert.ok(phaseError(short+out.phase,into.phase/m.ratio,m.period)<1e-7);
   }
 }
});
test('La corrección de fase respeta el límite y descarta oscilaciones pequeñas',()=>{
 assert.equal(compensate(1,.08,2,8),1.025);
 assert.equal(compensate(.98,-.10,2,4),.96);
 assert.equal(compensate(1.075,.08,2,8),1.08);
 assert.equal(compensate(1.05,.014,2,8),1.05);
 assert.equal(compensate(1.05,.090,.35,8),1.05)
});
test('Con poca confianza o tempos alejados hay fundido sin modificar el tempo',()=>{
 const g=bpm=>({bpm,confidence:.85,phase:.1});
 for(const incoming of [null,g(143),g(82),{...g(120),confidence:.19}]){
   const m=plan(g(120),incoming,{mixLimit:8,mixSeconds:12,speed:1.25});
   assert.deepEqual([m.sync,m.ratio,m.span],[false,1,15]);
 }
 assert.equal(plan(g(108),g(122),{mixLimit:8}).sync,false);
 assert.equal(plan(g(108),g(122),{mixLimit:12}).sync,true)
});


test('El cruce de tempos dispares respeta el margen y destaca dos golpes coincidentes',()=>{
 const {windowFor,crossPosition}=require('../ui/beats.js');
 const grid=(bpm,phase)=>({bpm,phase,confidence:.82});
 for(const [a,b,label] of [[84,122,'3∶2'],[120,80,'2∶3'],[128,96,'3∶4'],[100,125,'5∶4'],[150,90,'3∶5'],[60,185,'Relevo']]){
   const out=grid(a,.175),into=grid(b,.082);
   const m=plan(out,into,{wideMix:true,mixLimit:4,mixSeconds:12});
   assert.ok(m.sync&&m.wide.label.includes(label),a+' → '+b);
   assert.ok(Math.abs(m.ratio-1)<=.040001);
   if(!m.wide.figure)assert.equal(m.ratio,1);
   for(const limit of [12,9.6,6.03,4,2.8]){
     const {at,span}=windowFor(m,limit);
     assert.ok(span<=limit+1e-8&&span>limit-60/a-1e-8);
     assert.ok(phaseError(at,into.phase/m.ratio,60/b/m.ratio)<1e-7);
     assert.ok(phaseError(at,span+out.phase,60/a)<1e-7);
     const cursor=t=>crossPosition(m,span,at,t);
     assert.equal(cursor(0),0);
     assert.ok(Math.abs(cursor(at)-.5)<1e-7);
     assert.ok(Math.abs(cursor(span)-1)<1e-7);
     for(let i=1;i<=50;i++)assert.ok(cursor(i/50*span)>=cursor((i-1)/50*span));
   }
 }
 for(const [a,b] of [[80,160],[170,85],[120,122]]){
   const m=plan(grid(a,.15),grid(b,.13),{wideMix:true,mixLimit:4});
   assert.ok(m.sync&&!m.wide);
 }
 assert.equal(plan(grid(80,.2),null,{wideMix:true}).sync,false)
});

test('Distingue los acentos a 81 de los 162 pulsos reales y conserva su fase',()=>{
 for(const phase of [.161,.593])for(const tail of [false,true]){
   const pcm=clicks(162,phase,18);
   const p=60/162;
   for(let i=0;i<pcm[0].length;i++){
     if(Math.round((i/rate-phase)/p)%2)pcm[0][i]*=.52;
     pcm[0][i]+=.06*Math.sin(2*Math.PI*330*i/rate);
   }
   const slow=detect(pcm,rate,tail);
   assert.ok(slow&&Math.abs(slow.bpm-81)<.1);
   assert.ok(phaseError(slow.phase,phase-(tail?18:0),p*2)<.015);
   for(const beats of [162,174]){
     const fast=clicks(beats,phase,18);
     for(let i=0;i<fast[0].length;i++)
       if(Math.round((i/rate-phase)*beats/60)%4)fast[0][i]*=.7;
     const g=detect(fast,rate,tail);
     assert.ok(g&&Math.abs(g.bpm-beats)<.1);
   }
 }
});
