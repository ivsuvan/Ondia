'use strict';
const v=require('../ui/vocal.js'),fs=require('node:fs'),path=require('node:path');
const assert=require('node:assert/strict'),test=require('node:test');
test('Detector de canto con silencio, límites y ataques breves dudosos',()=>{
  assert.equal(v.detect(new Float32Array(480000)),-1);
  assert.equal(v.detect(new Float32Array(16000)),-1);
  assert.equal(v.onset([0,.96,0,0]),0);
  assert.equal(v.onset([.4,.32,0,0,0]),0);
  const a=Array(20).fill(.01);
  a[12]=.71;a[16]=.86;a[18]=.82;
  assert.equal(v.onset(a),6144);
  a[11]=.38;a[10]=.37;
  assert.equal(v.onset(a),5120);
  a[16]=0;
  assert.equal(v.onset(a),-1)
});
test('La muestra de voz de Ondia se reconoce antes y después de una intro',()=>{
  const b=fs.readFileSync(path.resolve(__dirname,'../ui/voces/alex.wav'));
  const pcm=b.indexOf('data')+8,rate=b.readUInt32LE(24),n=Math.floor(b.readUInt32LE(pcm-4)/2*16000/rate);
  const x=Float32Array.from({length:n},(_,i)=>b.readInt16LE(pcm+2*Math.floor(i*rate/16000))/32768);
  assert.equal(v.detect(x),0);
  const withIntro=new Float32Array(n+128000);
  withIntro.set(x,128000);const ms=v.detect(withIntro);
  assert.ok(ms>=6400&&ms<=8800,'ms '+ms)
});

