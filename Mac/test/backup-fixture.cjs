'use strict';
// Datos ficticios para pruebas cruzadas. node test/backup-fixture.cjs > mac-fixture.json
const src=require('../sources.cjs');
const backup=require('../backup.cjs');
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

if(require.main===module)process.stdout.write(JSON.stringify(backup.capture(fixture()),null,2)+'\n');
module.exports=fixture;
