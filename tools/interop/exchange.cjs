'use strict';
const fs = require('node:fs/promises');
const {join} = require('node:path');
const assert = require('node:assert/strict');
const backup = require('../../Mac/backup.cjs');
const files = require('../../Mac/backup-files.cjs');
const sample = require('../../Mac/test/backup-fixture.cjs');
const password = 'Una prueba con acento á 🪩';
(async function run(dir,mode){
  if (mode === 'create') {
    await files.writeFile(join(dir,'mac.ondia'),backup.capture(sample()),password);
    return;
  }
  for(const producer of ['ios','android']){
    const path = join(dir, producer+'.ondia');
    const data = await files.readFile(path,password);
    assert.equal(data.platform,producer);
    assert.ok(!(await fs.readFile(path)).includes('ficticia'));
    const plan = backup.prepare(data,{catalog:{tracks:[],links:{},locations:[]},state:{},keys:{},vault:{}});
    assert.equal(plan.added.eleven,'ficticia-eleven');
    assert.equal(plan.added.remote.url,'https://example.org/radio');
    assert.equal(String(plan.added.subsonic.port),'8443');
    assert.equal(plan.state.position,17298);
    assert.equal(plan.state.favs.length,2);
    assert.equal(plan.state.lists[0].ids.length,3);
    assert.equal(plan.state.queue.length,3);
    assert.equal(plan.state.index,1);
    console.log('OK · '+producer+' → Mac');
  }
})(process.argv[2],process.argv[3]).catch(e=>{console.error(e);process.exitCode=1;});
