'use strict';

const assert=require('node:assert/strict');
const fs=require('node:fs/promises');
const {join}=require('node:path');
const codec=require('../../../Mac/backup-codec.cjs');

const pass='  España 🎧 café e\u0301  ';
const original=Buffer.from(JSON.stringify({
  version:1,
  label:'Canción de prueba 🎶',
  preset:'Málaga',
  data:'ejemplo'.repeat(8000)
}),'utf8');

async function test(temp,mode){
  if(mode==='init'){
    const a=await codec.encrypt(original,pass);
    const b=await codec.encrypt(original,pass);
    assert.equal(a.length,original.length+52);
    assert.ok(!a.includes('Canción de prueba'));
    assert.notDeepEqual(a,b);
    assert.deepEqual(await codec.decrypt(a,pass),original);
    await fs.writeFile(join(temp,'mac.ondia'),a);
    await fs.writeFile(join(temp,'source.json'),original);
    return;
  }
  const android=await fs.readFile(join(temp,'android.ondia'));
  assert.deepEqual(await codec.decrypt(android,pass),original);
  const wrong=/^Error: Contraseña incorrecta o copia dañada\.$/;
  await assert.rejects(codec.decrypt(android,pass.trim()),wrong);
  await assert.rejects(codec.decrypt(android,pass.normalize('NFC')),wrong);
  await assert.rejects(codec.decrypt(android,'corta'),/Usa una contraseña/);
  await assert.rejects(codec.decrypt(android,'a'.repeat(1025)),/Usa una contraseña/);
  await assert.rejects(codec.encrypt(original,'inválida\uD800'),/Vuelve/);
  await assert.rejects(codec.decrypt(Buffer.alloc(52),pass),/incompleta/);
  await assert.rejects(codec.decrypt(Buffer.alloc(codec.MAX_BYTES+1),pass),/supera/);
  await assert.rejects(codec.encrypt(Buffer.alloc(codec.MAX_PLAIN+1),pass),/supera/);
  for(const p of [7,8,24,36,android.length-1]){
    const copy=Buffer.from(android);copy[p]^=1;
    await assert.rejects(codec.decrypt(copy,pass),p===7?/compatible/:wrong);
  }
  await assert.rejects(codec.decrypt(android.subarray(0,-1),pass),wrong);
  console.log('OK · Java a Mac, Unicode, aleatoriedad, límites e integridad.');
}
test(process.argv[2],process.argv[3]).catch(e=>{console.error(e);process.exitCode=1});
