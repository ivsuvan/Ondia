'use strict';
const test=require('node:test');
const assert=require('node:assert/strict');
const fs=require('node:fs'),path=require('node:path');
const backup=require('../backup.cjs');
const files=require('../backup-files.cjs');
const src=require('../sources.cjs');

const empty=()=>({state:{},catalog:{locations:[],tracks:[],links:{}},keys:{},vault:{}});
function fixture(){
  const keys={openai:'ficticia-openai',eleven:'ficticia-eleven',magnific:'ficticia-magnific',gemini:'ficticia-gemini',
    studio:{url:'https://studio.example.org',token:'ficticia-estudio',pin:'124625',phone:true},
    subsonic:src.subConfig({url:'https://music.example.org',mode:'token',port:'8443',user:'test',secret:'ficticia-subsonic'}),
    remote:src.remoteConfig({url:'https://example.org/radio',token:'ficticia-remote',ai:true})};
  const local={id:'local42',src:'local',title:'Salto',artist:'Ejemplo',duration:238000,path:'/never/export.mp3',cover:'/never/art.jpg',lyric:'/never/text.lrc'};
  const remote=src.restoreReference({src:'remote',key:'track-57',cover:true,hasLyrics:true,title:'Noche'},keys.remote);
  const sub=src.restoreReference({src:'subsonic',subId:'album/5',cover:'art/4',suffix:'mp3',title:'Reloj'},keys.subsonic);
  const queue=[local.id,sub.id,remote.id];
  const options={theme:'light',skinId:'winamp',ampBands:[2,3,2,1,0,0,-1,-1,0,3],eq:[0,0,0,1,-1],
    station:'La prueba',castMode:'dj',soul:'Pocas palabras y mucha música.',overrides:{local42:'Indie'},beatMix:true,enabled:false,
    writerProvider:'gemini',engine:'eleven',elevenVoice:'test',djGain:3,studioRevision:1720010191000};
  const state={options,queue,original:queue,index:1,position:17298,repeat:1,shuffle:false,
    favs:[sub.id,local.id],lists:[{id:'uno',name:'Mi lista',ids:queue}],pins:[2],listId:'uno',cursor:1,
    blocks:[{start:0,count:3,label:'Rock',reason:'mix'}],history:[{id:'local42',script:'¿Quién se apunta?'}],
    analysis:{local42:{stamp:'abc',gainDb:2,bpm:99,version:2}},beatChoices:[['local42',{stamp:'abc',scale:.5,target:81}]],
    tempoReadings:[['local42',{stamp:'abc',bpm:162,version:2}]]};
  return {state,keys,catalog:{tracks:[local,sub,remote],locations:['/never'],links:{}},vault:{},lyrics:{size:28,mode:'wifi'},windowSize:{width:1250,height:800}};
}
function folder(t){
  const dir=fs.mkdtempSync(path.join(__dirname,'ondia-test-'));
  t.after(()=>fs.rmSync(dir,{recursive:true,force:true}));
  return dir;
}

test('Mac → .ondia → Mac restaura la cabina y el catálogo, sin rutas ni claves en el resumen',async t=>{
  const before=fixture(),data=backup.capture(before);
  const file=path.join(folder(t),'prueba.ondia'),password='tres tonos ñ 🎧';
  await files.writeFile(file,data,password);
  assert.equal(fs.statSync(file).mode&0o777,0o600);
  assert.doesNotMatch(fs.readFileSync(file).toString(),/ficticia|La prueba|never/);
  const read=await files.readFile(file,password);
  assert.doesNotMatch(JSON.stringify(read),/never/);
  const plan=backup.prepare(read,before);
  assert.deepEqual(plan.state,before.state);
  assert.deepEqual(plan.window,before.windowSize);
  assert.deepEqual(plan.lyrics,before.lyrics);
  assert.deepEqual(plan.tracks.map(t=>t.id),before.catalog.tracks.map(t=>t.id));
  assert.equal(plan.tracks[0].path,before.catalog.tracks[0].path);
  assert.equal(plan.added.studio.pin,before.keys.studio.pin);
  assert.equal(plan.added.subsonic.scope,before.keys.subsonic.scope);
  assert.equal(plan.added.remote.ai,true);
  assert.doesNotMatch(backup.describe(plan),/ficticia|124625|never|La prueba/);
  await assert.rejects(files.readFile(file,'clave distinta'),/Contraseña/);
  const altered=fs.readFileSync(file);altered[55]^=1;fs.writeFileSync(file,altered);
  await assert.rejects(files.readFile(file,password),/dañada/);
});

test('Android → Mac vuelve a calcular identificadores, mueve listas y conserva las claves ausentes',async()=>{
  const data=backup.capture(fixture());
  data.platform='android';data.native={options:{path:'ignorar'}};
  const target=empty();
  target.catalog.tracks=[{...fixture().catalog.tracks[0],id:'localDestino',path:'/elegido.mp3'}];
  target.keys.openai='guardada';target.vault.openai='cifrada';target.state.options={tray:true};
  delete data.keys.openai;
  const old=data.tracks[1].id;
  const raw=JSON.parse(JSON.stringify(data).replaceAll(old,'android51'));
  raw.tracks[1].scope='inventado';raw.tracks[1].stream='https://invalid.example.org';raw.tracks[0].path='/private';
  const plan=backup.prepare(raw,target);
  assert.deepEqual(plan.state.favs,[old,'localDestino']);
  assert.deepEqual(plan.state.lists[0].ids,plan.state.queue);
  assert.equal(plan.state.options.overrides.localDestino,'Indie');
  assert.equal(plan.state.options.tray,true);
  assert.equal(plan.state.options.castMode,'dj');
  raw.options.castMode='song';
  assert.equal(backup.prepare(raw,target).state.options.castMode,'radio');
  assert.equal(plan.tracks[0].path,'/elegido.mp3');
  assert.equal(plan.tracks[1].stream,undefined);
  assert.equal(plan.tracks[1].scope,plan.added.subsonic.scope);
  const sealed=await backup.seal(plan,{...target,encrypt:async()=>'<llavero>'});
  assert.equal(sealed.vault.openai,'cifrada');
  assert.equal(sealed.vault.studio,'<llavero>');
  assert.equal(sealed.catalog.links.remote,'<llavero>');
  assert.doesNotMatch(JSON.stringify(sealed),/ficticia|124625/);
  await assert.rejects(backup.seal(plan,{...target,encrypt:async()=>{throw Error('bloqueado')}}),/bloqueado/);
  assert.deepEqual(target.vault,{openai:'cifrada'});
});

test('No se concede acceso a rutas de una copia local. Una coincidencia ambigua queda pendiente',()=>{
  const data=backup.capture(fixture()),target=empty();
  data.tracks[0].path='/etc/archivo';
  const plan=backup.prepare(data,target);
  assert.equal(plan.pending.length,1);
  assert.equal(plan.pending[0].path,undefined);
  assert.equal(plan.tracks.length,2);
  target.catalog.tracks=['a','b'].map(id=>({...fixture().catalog.tracks[0],id}));
  assert.equal(backup.prepare(data,target).pending.length,1);
});

test('Vincular una carpeta más tarde permite recuperar las referencias locales pendientes',async()=>{
  const plan=backup.prepare(backup.capture(fixture()),empty());
  const applied=await backup.seal(plan,{...empty(),encrypt:async()=>'llavero'});
  assert.equal(applied.catalog.pending[0].id,'local42');
  const again=backup.capture({...applied,keys:plan.added});
  assert.equal(again.tracks.find(row=>row.src==='local').id,'local42');
  applied.catalog.tracks.push({...fixture().catalog.tracks[0],id:'local43',title:'SALTO'});
  assert.deepEqual(backup.relink(applied.catalog),[['local42','local43']]);
  assert.equal(applied.catalog.pending.length,0);
});

test('Una copia no puede fijar rutas, destinos no seguros, prototipos ni campos sin validar',()=>{
  for(const change of [
    d=>d.keys.remote.url='file:///tmp/archivo',
    d=>d.keys.studio.pin='abc123',
    d=>d.keys.subsonic.url='http://abc.example.org',
    d=>d.keys.remote={url:'https://otro.example.org'},
    d=>d.tracks[2].key='../otra',
    d=>d.tracks[0].src='demo',
    d=>d.options.soul='password=ejemplo',
    d=>d.native.beatChoices=[[null,{}]],
    d=>d.shelves.lists[0].id='__proto__',
    d=>d.queue.index=2000,
    d=>d.version=9
  ]){
    const data=backup.capture(fixture());change(data);
    assert.throws(()=>backup.prepare(data,fixture()));
  }
  const data=backup.capture(fixture());
  data.options.extra={password:'oculta'};data.native.analysis.local42.path='/private';
  const clean=backup.prepare(data,fixture());
  assert.equal(clean.state.options.extra,undefined);
  assert.equal(clean.state.analysis.local42.path,undefined);
});

test('Transacción de restauración con fallo de escritura y recuperación tras un cierre',t=>{
  const dir=folder(t),file=name=>path.join(dir,name);
  const data={catalog:{tracks:[]},state:{index:1},vault:{openai:'cifrada'},lyrics:{size:28,mode:'all'}};
  files.commit(dir,data);
  const rename=fs.renameSync;
  let once=true;
  fs.renameSync=(from,to)=>{
    if(once&&to===file('keys.json')){once=false;throw Error('Sin espacio')}
    return rename(from,to);
  };
  try{assert.throws(()=>files.commit(dir,{state:{index:2},catalog:{tracks:[1]},vault:{}}),/conservado/)}
  finally{fs.renameSync=rename}
  assert.deepEqual(JSON.parse(fs.readFileSync(file('radio.json'))),data.state);
  assert.deepEqual(JSON.parse(fs.readFileSync(file('music.json'))),data.catalog);
  assert.deepEqual(JSON.parse(fs.readFileSync(file('keys.json'))),data.vault);
  fs.mkdirSync(file('.restaurando-ondia'));
  rename(file('radio.json'),file('.restaurando-ondia/state.old'));
  fs.writeFileSync(file('radio.json'),'{}');
  files.recover(dir);
  assert.deepEqual(JSON.parse(fs.readFileSync(file('radio.json'))),data.state);
  assert.equal(fs.existsSync(file('.restaurando-ondia')),false);
});

test('Las preferencias de letra de Android conservan el desfase sin importar texto de caché',async t=>{
  const data=backup.capture(fixture()),target=empty();
  data.platform='android';
  data.native={lyrics:{size:27,'offset-local42':-550,text:'ignorar'},'lyrics-sync':{mode:'off'}};
  const item={...fixture().catalog.tracks[0],id:'local43'};
  target.catalog.tracks=[item];
  const {lyrics}=backup.prepare(data,target);
  assert.deepEqual(lyrics,{size:27,mode:'off','offset-local43':-550});
  const home=folder(t);
  files.commit(home,{lyrics});
  const service=require('../lyrics.cjs').createLyrics({dir:path.join(home,'lyrics'),origin:async()=>''});
  try{
    await service.setLibrary([item]);
    const read=await service.handle('lyricGet',{id:item.id});
    assert.equal(read.offset,-550);
    assert.deepEqual(await service.preferences(),lyrics);
    await service.handle('lyricPrefs',{id:item.id,offset:250});
    assert.equal((await service.preferences())['offset-local43'],250);
  }finally{service.close()}
});
