'use strict';
// Sin Electron. ONDIA_FIXTURES puede apuntar al directorio con las salidas
// android-fixture.json e ios-fixture.json de los otros dos clientes.
const test=require('node:test');
const assert=require('node:assert/strict');
const fs=require('node:fs');
const path=require('node:path');
const os=require('node:os');
const backup=require('../backup.cjs');
const files=require('../backup-files.cjs');
const fixture=require('./backup-fixture.cjs');

const empty=()=>({catalog:{tracks:[],links:{}},state:{options:{tray:true}},keys:{},vault:{}});
const phone=()=>({
  format:'ondia',version:1,platform:'ios',createdAt:1798214475576,
  keys:{
    eleven:'ficticia-eleven',openai:'ficticia-openai',
    subsonic:{url:'https://music.example.org',port:'8443',mode:'token',secret:'ficticia-subsonic',user:'test'},
    remote:{url:'https://example.org/radio',token:'ficticia-remote',ai:true}
  },
  options:{theme:'light',skinId:'winamp',enabled:false,beatMix:true,engine:'eleven',elevenVoice:'test',
    writerProvider:'openai',soul:'Pocas palabras y mucha música.',djGain:3,talkIntro:true,eq:[1,2,0,-1,0]},
  tracks:[
    {src:'local',id:'lPhone',title:'Salto',artist:'Ejemplo',duration:238000},
    {src:'subsonic',id:'sPhone',title:'Reloj',subId:'album/5',cover:'art/4',duration:215000},
    {src:'remote',id:'rPhone',title:'Noche',key:'track-57',cover:true,hasLyrics:true,duration:190000}
  ],
  queue:{ids:['lPhone','sPhone','rPhone'],index:1,position:17298,repeat:1,shuffle:false},
  shelves:{fav:['lPhone','sPhone'],lists:[{id:'uno',name:'Mi lista',ids:['lPhone','sPhone','rPhone']}]},
  native:{ios:{custom:'no-importar',settings:{endpoint:'https://custom.example.org'}}}
});

async function imported(t,data){
  const dir=fs.mkdtempSync(path.join(os.tmpdir(),'ondia-test-'));
  t.after(()=>fs.rmSync(dir,{recursive:true,force:true}));
  const archive=path.join(dir,'radio.ondia'),password='Ensayo español 🎧';
  await files.writeFile(archive,data,password);
  assert.doesNotMatch(fs.readFileSync(archive).toString(),/ficticia|La prueba|never/);
  const target=empty();
  target.catalog.tracks=[{...fixture().catalog.tracks[0],id:'lDestino',path:'/solo-local/cancion.mp3'}];
  const plan=backup.prepare(await files.readFile(archive,password),target);
  const ids=['lDestino',...fixture().catalog.tracks.slice(1).map(t=>t.id)];
  assert.deepEqual(plan.state.queue,ids);
  assert.deepEqual(plan.state.lists[0].ids,ids);
  assert.deepEqual(new Set(plan.state.favs),new Set(ids.slice(0,2)));
  assert.equal(plan.state.index,1);
  assert.equal(plan.state.position,17298);
  assert.equal(plan.state.repeat,1);
  assert.equal(plan.state.shuffle,false);
  assert.equal(plan.pending.length,0);
  assert.equal(plan.state.options.tray,true);
  assert.equal(plan.state.options.skinId,'winamp');
  assert.equal(plan.state.options.soul,'Pocas palabras y mucha música.');
  assert.equal(plan.state.options.voice,'test');
  assert.equal(plan.state.options.enabled,false);
  assert.equal(plan.added.subsonic.port,'8443');
  assert.equal(plan.added.eleven,'ficticia-eleven');
  assert.equal(plan.tracks.find(t=>t.src==='remote').art,true);
  assert.equal(plan.tracks.find(t=>t.src==='subsonic').cover,'art/4');
  assert.doesNotMatch(backup.describe(plan),/ficticia|custom.example|124625|solo-local/);
  const sealed=await backup.seal(plan,{...target,encrypt:async()=>'<llavero>'});
  assert.equal(sealed.vault.eleven,'<llavero>');
  assert.equal(sealed.catalog.links.remote,'<llavero>');
  assert.doesNotMatch(JSON.stringify(sealed),/ficticia|no-importar|custom.example/);
  const portable=backup.capture({...sealed,keys:plan.added});
  assert.doesNotMatch(JSON.stringify(portable),/solo-local|no-importar|custom.example/);
  assert.deepEqual(backup.prepare(portable,target).state.queue,ids);
  return plan;
}

test('iOS → .ondia → Mac restaura la parte común y descarta preferencias privadas',async t=>{
  const data=phone();
  data.native.window={width:4000,height:4000};
  data.native.lyrics={mode:'wifi',size:24};
  data.native.history=[{script:'no-importar'}];
  data.tracks[0].path='/no-importar';
  data.tracks[2].stream='https://custom.example.org';
  const plan=await imported(t,data);
  assert.match(backup.describe(plan),/^iOS ·/);
  assert.equal(plan.lyrics,undefined);
  assert.equal(plan.window,undefined);
  assert.deepEqual(plan.state.history,[]);
  assert.deepEqual(plan.state.options.eq,data.options.eq);
});

test('Vinculación diferida conserva la cola, evita colisiones y tolera cambios de redondeo',async()=>{
  const data=phone(),target=empty();
  data.shelves.lists=[{id:'restored-queue',name:'Otra',ids:['sPhone']}];
  data.tracks[0].stamp='/no-importar';
  data.tracks[0].path='/no-importar';
  data.options.overrides={lPhone:'Indie'};
  target.catalog.tracks=[{id:'lPhone',src:'local',title:'Otra',artist:'Otra',duration:210000}];
  const plan=backup.prepare(data,target),ref=plan.pending[0];
  assert.ok(ref.id.startsWith('l')&&ref.id!=='lPhone');
  assert.doesNotMatch(JSON.stringify(ref),/no-importar/);
  assert.equal(plan.state.favs[0],ref.id);
  assert.equal(plan.state.options.overrides[ref.id],'Indie');
  const list=plan.state.lists[1];
  assert.notEqual(list.id,'restored-queue');
  assert.deepEqual(list.ids,plan.state.queue);
  assert.notEqual(list.ids,plan.state.queue);
  const applied=await backup.seal(plan,{...target,encrypt:async()=>'<llavero>'});
  const exported=backup.capture({...applied,keys:plan.added});
  assert.equal(backup.prepare(exported,target).state.lists.length,2);
  applied.catalog.tracks.push({...fixture().catalog.tracks[0],id:'lNuevo',duration:238560});
  assert.deepEqual(backup.relink(applied.catalog),[[ref.id,'lNuevo']]);
  assert.equal(applied.catalog.pending.length,0);
});

test('No se asignan canciones ambiguas ni otra edición con álbum o número de pista distintos',()=>{
  const data=phone(),target=empty(),song={...data.tracks[0],id:'lUno'};
  data.tracks[0].album='Primero';
  data.tracks[0].trackNumber=1;
  for(const rows of [
    [{...song,album:'Segundo'}],[{...song,trackNumber:2}],
    [song,{...song,id:'lDos',duration:237100}]
  ]){
    target.catalog.tracks=rows;
    assert.equal(backup.prepare(data,target).pending.length,1);
  }
  target.catalog.tracks=[song];
  data.tracks[0].duration=0;
  assert.equal(backup.prepare(data,target).state.queue[0],'lUno');
});

test('No se reutilizan claves de destino ni se admiten identificadores peligrosos',()=>{
  const target=fixture();
  for(const mutate of [
    x=>delete x.keys.remote, x=>delete x.keys.subsonic,
    x=>x.shelves.fav.push('local42'),
    x=>x.tracks[1].id='__proto__',x=>x.queue.ids[0]='constructor',
    x=>x.tracks.push({...x.tracks[2],id:'otra'}),
    x=>x.keys.subsonic.url='file:///tmp/no',x=>x.platform='desconocido'
  ]){
    const data=phone();mutate(data);
    assert.throws(()=>backup.prepare(data,target));
  }
});

if(process.env.ONDIA_FIXTURES){
  for(const platform of ['android','ios']){
    test('Salida real '+platform+' → Mac → reexportación de Mac',async t=>{
      const file=path.join(process.env.ONDIA_FIXTURES,platform+'-fixture.json');
      const data=JSON.parse(fs.readFileSync(file,'utf8'));
      assert.equal(data.platform,platform);
      const plan=await imported(t,data);
      assert.equal(plan.added.studio.token,'ficticia-estudio');
      if(platform==='android'){
        assert.equal(plan.lyrics['offset-lDestino'],-284);
        assert.equal(plan.state.options.overrides.lDestino,'Indie');
      }else assert.equal(plan.lyrics,undefined);
    });
  }
}
