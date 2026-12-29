// SPDX-License-Identifier: GPL-3.0-only
'use strict';
const test=require('node:test');
const assert=require('node:assert/strict');
const {trace,columns,ticks,clamp}=require('../ui/dial.js');
const {valid,bank,recent,visible,target}=require('../ui/tuner.js');

test('El dial representa energía real, incluidas las fases opuestas y el silencio',()=>{
 const values=trace([[0,.5,-1,0],[0,-.5,1,0]],4);
 assert.deepEqual([...values],[0,.25,1,0]);
 assert.deepEqual(columns(values,4),[0,.25,1,0]);
 assert.deepEqual(columns(trace([[0,0,0]]),80),[]);
 assert.deepEqual([...trace([[0,0,0,1]],2)],[0,.5]);
 assert.deepEqual(trace([[],[1]]),[]);
 assert.equal(columns(values,3).length,3);
 assert.equal(clamp(Infinity),0);
});
test('La escala empieza y termina en los límites exactos incluso en programas largos',()=>{
 for(const ms of [125,55110,300000,5.1e7,1e10]){
   const marks=ticks(ms,308);
   assert.deepEqual(marks[0],[0,true]);
   assert.deepEqual(marks.at(-1),[308,true]);
   assert.ok(marks.slice(1).every(([x],i)=>x>marks[i][0]));
   assert.ok(marks.length<=63);
 }
 for(const ms of [0,NaN,Infinity,-20])assert.deepEqual(ticks(ms,150),[]);
});
const channel=n=>({name:'Radio '+n,url:'https://test.invalid/'+n});
test('FM numera por emisora sin duplicar favoritas ni alterar el orden al reproducir',()=>{
 const a=channel(10),b=channel(2),c=channel(1),d=channel(100);
 const recentList=recent([b,c,b],c);
 assert.deepEqual(recentList,[c,b]);
 assert.deepEqual(bank([a,b],recentList,d),[c,b,a,d]);
 assert.deepEqual(bank([a,b],recent(recentList,b),d),[c,b,a,d]);
 assert.deepEqual(bank([b],[],b),[b]);
 assert.equal(recent(Array.from({length:23},(_,i)=>channel(i)),d).length,20);
 assert.deepEqual(bank([],[{url:'https://emisora.invalid/1',name:' '}],null)[0].name,'emisora.invalid');
});
test('FM rechaza direcciones dañadas o con credenciales en datos antiguos',()=>{
 const invalid=[undefined,{},null,{url:'http://test.invalid/1'},{url:'https://user:pass@test.invalid/'},{url:'file:///tmp/station'}];
 assert.ok(invalid.every(r=>!valid(r)));
 assert.deepEqual(bank(invalid,invalid,null),[]);
});
test('El dial mantiene las memorias visibles durante el arrastre y descarta gestos verticales',()=>{
 const ids=visible(11,5,280);
 assert.deepEqual(ids,[3,4,5,6,7]);
 assert.deepEqual(visible(11,0,144),[0,1,2]);
 assert.deepEqual(visible(11,10,144),[8,9,10]);
 assert.deepEqual(visible(0,-1,280),[]);
 assert.deepEqual(visible(2,1,NaN),[]);
 assert.equal(target(ids,-10,280,-180,0),3);
 assert.equal(target(ids,72,280,2,2),4);
 assert.equal(target(ids,280,280,112,4),7);
 assert.equal(target(ids,144,280,4,7),null);
 assert.equal(target(ids,NaN,280,1,0),null);
});
