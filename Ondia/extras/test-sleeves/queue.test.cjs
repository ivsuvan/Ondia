'use strict';
const fs=require('node:fs'),vm=require('node:vm'),path=require('node:path');
const test=require('node:test'),assert=require('node:assert/strict');
const assets=path.resolve(__dirname,'../../app/src/main/assets');
const air=fs.readFileSync(path.join(assets,'air.js'),'utf8');

function player(ids,index,repeat=0){
 const queue={ids,index,repeat},state={index,id:ids[index]};
 const lookup=new Map([...new Set(ids)].map(id=>[id,{id,title:id,album:id}]));
 const stack={innerHTML:''},context={innerHTML:''};
 const env={window:{},document:{
   documentElement:{dataset:{skin:'classic'}},getElementById:id=>id==='main',
   querySelector:s=>s==='.stackPlace'?stack:s==='.airContext'?context:null
 },state,queue,lookup,track:()=>lookup.get(state.id),esc:x=>x,styleOf:()=>'',
 hasBlocks:()=>Object.keys(queue.blocks||{}).length>0,
 Scenes:{art:()=>''},cover:(t,cls)=>'<i class="'+cls+'">'+t.id+'</i>'};
 vm.runInNewContext(air,env);
 const sides=html=>['prevSleeve','nextSleeve'].map(cls=>html.match(new RegExp('class="'+cls+'">([^<]+)'))?.[1]??null);
 return {state,queue,lookup,
   render:()=>sides(env.window.Air.art(env.track(),'classic')),
   next:()=>{env.window.Air.refresh();return context.innerHTML.match(/class="nextArt">([^<]+)/)?.[1]??null},
   refresh:()=>{env.window.Air.refresh();return sides(stack.innerHTML)}
 };
}

test('Original coloca la anterior a la izquierda y la siguiente a la derecha',()=>{
 const css=fs.readFileSync(path.join(assets,'identity.css'),'utf8');
 assert.match(css,/\.prevSleeve\s*\{[^}]*left:/);
 assert.match(css,/\.nextSleeve\s*\{[^}]*right:/);
 const p=player(['a','b','c','d'],1);
 assert.deepEqual(p.render(),['a','c']);
 assert.deepEqual(p.refresh(),['a','c']);
 p.queue.shuffle=true;
 p.queue.ids=['d','b','a','c'];
 assert.deepEqual(p.refresh(),['d','a']);
 p.queue.ids=['a','d','b','c'];p.queue.index=2;
 assert.deepEqual(p.refresh(),['d','c']); // La cola llegó antes que el estado.
 p.state.index=2;
 assert.deepEqual(p.render(),['d','c']);
 p.queue.ids=['a','d','b'];p.queue.index=2;
 assert.deepEqual(p.refresh(),['d',null]);
 p.queue.ids=['a','d'];p.queue.index=1;
 assert.deepEqual(p.refresh(),[null,null]); // No mezclar portadas de dos colas.
});

test('Después sigue la cola confirmada, la repetición y las paradas del temporizador',()=>{
 const p=player(['a','b','c','d'],1);
 assert.equal(p.next(),'c');
 p.queue.ids=['c','a','b','d'];
 p.queue.index=2; // la posición del reloj todavía es la anterior
 assert.equal(p.next(),'d');
 p.state.index=2;
 p.queue.repeat=2;
 assert.equal(p.next(),null);
 p.queue.repeat=1;
 p.state.stopAfter=1;
 assert.equal(p.next(),null);
 p.state.stopAfter=2;
 p.queue.blocks={0:'tanda',3:'otra'};
 assert.equal(p.next(),null);
 delete p.queue.blocks[3];
 assert.equal(p.next(),'d');
 p.queue.ids=['d','a','b'];
 assert.equal(p.next(),null);
 p.state.stopAfter=0;
 assert.equal(p.next(),'d');
 p.queue.repeat=0;
 assert.equal(p.next(),null);
 p.queue.ids=['a','c','d','b'];
 assert.equal(p.next(),null);
});

test('Solo repetir cola conecta los dos extremos',()=>{
 for(const repeat of [0,1,2]){
   assert.deepEqual(player(['a'],0,repeat).render(),[null,null]);
   assert.deepEqual(player(['a','b','c'],0,repeat).render(),[repeat===1?'c':null,'b']);
   assert.deepEqual(player(['a','b','c'],2,repeat).render(),['b',repeat===1?'a':null]);
   assert.deepEqual(player(['a','b'],1,repeat).render(),['a',repeat===1?'a':null]);
 }
});

test('El índice distingue repeticiones y cada carátula se resuelve por separado',()=>{
 const p=player(['a','b','a','a','d'],2,2);
 p.state.stopAfter=1;
 assert.deepEqual(p.render(),['b','a']);
 p.state.stopAfter=2;
 p.lookup.delete('b');
 assert.deepEqual(p.refresh(),[null,'a']);
 p.state.index=3;
 assert.deepEqual(p.refresh(),['a','d']);
 p.lookup.delete('d');
 assert.deepEqual(p.refresh(),['a',null]);
});
