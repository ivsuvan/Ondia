'use strict';
// SPDX-License-Identifier: GPL-3.0-only
const fs=require('node:fs'),vm=require('node:vm'),path=require('node:path');
const assert=require('node:assert/strict'),test=require('node:test');
const src=['common.js','air.js'].map(name=>fs.readFileSync(path.resolve(__dirname,'../ui',name),'utf8')).join('\n');

function desk(){
  const place={},caption={};
  const document={documentElement:{dataset:{skin:'classic'}},getElementById:()=>null,addEventListener(){},
    querySelector:key=>({'.stackPlace':place,'.airContext':caption})[key]};
  const player={queue:['a','b','c','d'],index:1,repeat:0,
    tracks:new Map(['a','b','c','d'].map(id=>[id,{id,title:id,artist:'Grupo',art:true}])),
    get track(){return this.tracks.get(this.queue[this.index])}};
  const window={};
  vm.runInNewContext(src,{window,document,player,style:()=>'',Scenes:{art:()=>''}});
  const art=()=>window.Air.art(player.track,'classic');
  const refresh=()=>{window.Air.refresh();return place.innerHTML};
  return {player,art,refresh,prisma:()=>window.Air.entry(player.track,'prisma')};
}
function sides(markup){
  return ['prevSleeve','nextSleeve'].map(cls=>markup.match(new RegExp('data-sleeve="([^"]*)" class="art '+cls+'"'))?.[1]??null);
}

test('Original · izquierda anterior y derecha siguiente en la cola activa',()=>{
  const {player,art,refresh}=desk();
  assert.deepEqual(sides(art()),['a','c']);
  player.index=0;
  assert.deepEqual(sides(refresh()),[null,'b']);
  player.index=3;
  assert.deepEqual(sides(refresh()),['c',null]);
  player.repeat=1;
  assert.deepEqual(sides(refresh()),['c','a']);
  player.index=0;
  assert.deepEqual(sides(refresh()),['d','b']);
  player.repeat=2;
  assert.deepEqual(sides(refresh()),[null,'b']);
  player.index=2;
  assert.deepEqual(sides(refresh()),['b','d']);
});

test('Original · reordenación, duplicados, huecos y colas cortas',()=>{
  const {player,refresh}=desk();
  player.original=player.queue;
  player.shuffle=true;
  player.queue=['d','b','a','c'];
  assert.deepEqual(sides(refresh()),['d','a']);
  player.queue=['b','b','a','b'];
  assert.deepEqual(sides(refresh()),['b','a']);
  player.queue=['c','b','b','a'];
  assert.deepEqual(sides(refresh()),['c','b']);
  player.queue=['x','b','c'];
  assert.deepEqual(sides(refresh()),[null,'c']);
  player.repeat=1;
  player.queue=['c','b'];
  assert.deepEqual(sides(refresh()),['c','c']);
  player.index=0;
  player.queue=['b'];
  assert.equal(refresh(),'');
  player.queue=[];
  assert.equal(refresh(),'');
});

test('El temporizador limita el anuncio de Prisma, no los vecinos de Original',()=>{
  const {player,refresh,prisma}=desk();
  assert.match(prisma(),/sceneTitle">c</);
  player.stopAfter='track';
  assert.doesNotMatch(prisma(),/sceneTitle/);
  assert.deepEqual(sides(refresh()),['a','c']);
  player.stopAfter='block';
  player.details=()=>({start:0,count:2});
  assert.doesNotMatch(prisma(),/sceneTitle/);
  assert.deepEqual(sides(refresh()),['a','c']);
});
