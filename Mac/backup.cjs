'use strict';
// V1 de Ondia compartido con Android. Este módulo solo se carga en el proceso
// principal. Nunca se copian rutas locales ni se importan objetos sin filtrar.
const src=require('./sources.cjs');
const studio=require('./voice-studio.cjs');
const {validateSoul}=require('./speech.cjs');

const apis=['openai','gemini','eleven','magnific'];
const services=['subsonic','remote','studio'];
const check=(ok)=>{if(!ok)throw Error('Datos incompletos o incompatibles en la copia de Ondia.')};
function record(v){check(v&&typeof v==='object'&&!Array.isArray(v));return v}
function array(v,max=300000){check(Array.isArray(v)&&v.length<=max);return v}
function string(v,max=400){check(typeof v==='string'&&v.length<=max&&!/[\x00-\x08\x0b\x0c\x0e-\x1f\x7f]/.test(v));return v}
function id(v){
  check(typeof v==='string'&&/^[\w-]{1,256}$/.test(v)&&!Object.hasOwn(Object.prototype,v)&&v!=='prototype');
  return v;
}
const integer=(v,max=2147483647)=>{check(Number.isSafeInteger(v)&&v>=0&&v<=max);return v};
function subset(obj,names){return Object.fromEntries(names.filter(k=>obj[k]!=null).map(k=>[k,obj[k]]))}

function credentials(raw){
  const found={};
  for(const name of apis){
    if(!raw[name])continue;
    check(typeof raw[name]==='string'&&/^[!-~]{1,2048}$/.test(raw[name]));
    found[name]=raw[name];
  }
  // No completar una URL importada con secretos que ya estuviesen en el Mac.
  if(raw.subsonic)found.subsonic=src.subConfig(record(raw.subsonic));
  if(raw.remote)found.remote=src.remoteConfig(record(raw.remote));
  if(raw.studio){
    const c=record(raw.studio);
    found.studio={...studio.connection(c),ondia:c.ondia===true,phone:c.phone===true,voiceStudio:c.voiceStudio===true};
  }
  return found;
}

const booleanOptions='tray resume autoAnalyse ampOn beatMix wideMix djShuffle enabled writer research djMuted talkIntro levelMusic'.split(' ');
const choices={
  castMode:'radio dj',
  theme:'dark light system',accent:'auto coral aqua violet rose amber',shape:'round square disc',
  skinId:'classic surco pulso prisma cinta cyber brisa pixel linde winamp',platterSpeed:'33 45',
  engine:'system studio piper kokoro openai eleven magnific remote',studioMode:'local server',
  writerProvider:'local openai gemini',mode:'auto fixed random',style:'close fun night music',
  bias:'auto stories jokes music',length:'auto short long',blockMode:'mix style energy',
  backing:'auto groove rock night off',dialect:'es-ES sur canarias libre',
  expression:'natural soft bold',voiceModel:'mini full',magModel:'v4 v3 turbo',
  elevenModel:'eleven_multilingual_v2 eleven_v4 eleven_v3 eleven_flash_v2_5'
};
const ranges={
  volume:[0,1],speed:[.8,1.25],fade:[0,5],skip:[1,60],ampPre:[-12,12],ampBalance:[-100,100],
  mixSeconds:[1,30],mixLimit:[1,20],streamCache:[0,4],rate:[.7,1.5],interval:[0,30],min:[1,30],
  max:[1,30],studioRevision:[0,Number.MAX_SAFE_INTEGER],blockSize:[0,30],bed:[0,1],djGain:[-12,12],
  magStability:[0,100],magSpeed:[70,120]
};
function preferences(o,keys,remap){
  const clean={};
  for(const k of booleanOptions)if(typeof o[k]==='boolean')clean[k]=o[k];
  for(const [k,allowed] of Object.entries(choices))if(allowed.split(' ').includes(o[k]))clean[k]=o[k];
  for(const [k,[min,max]] of Object.entries(ranges)){
    const v=o[k];
    if(Number.isFinite(v)&&v>=min&&v<=max)clean[k]=v;
  }
  for(const k of ['voice','studioLocalVoice','studioServerVoice','studioModel','elevenVoice','station','listener','dedication']){
    if(o[k]!=null)clean[k]=string(o[k]);
  }
  if(o.soul!=null)clean.soul=validateSoul(o.soul,keys);
  for(const [k,n] of [['eq',5],['ampBands',10]]){
    if(Array.isArray(o[k])&&o[k].length===n&&o[k].every(v=>Number.isFinite(v)&&Math.abs(v)<=12))clean[k]=o[k];
  }
  if(o.overrides)clean.overrides=Object.fromEntries(Object.entries(record(o.overrides)).map(([k,v])=>[remap(k),string(v,100)]));
  return clean;
}

function trackRow(t){
  const fields=src.publicTrack(t);
  delete fields.stamp;
  const row={...fields,...subset(t,['size','revision','suffix','subId','key','hasLyrics'])};
  if(t.src!=='local'){row.cover=t.cover;row.contentType=t.type}
  return row;
}
function capture({state:s,catalog,keys,lyrics,windowSize}){
  const safe=credentials(keys);
  for(const name of ['subsonic','remote'])if(safe[name])delete safe[name].scope;
  const native=nativeState(s,id);
  if(lyrics)native.lyrics=lyricsOptions(lyrics);
  if(windowSize)native.window=dimensions(windowSize);
  return {format:'ondia',version:1,platform:'mac',createdAt:Date.now(),keys:safe,
    options:preferences(s.options||{},keys,id),tracks:[...catalog.tracks,...catalog.pending||[]].map(trackRow),
    shelves:{fav:s.favs||[],lists:(s.lists||[]).map(l=>({id:l.id,name:l.name,ids:l.ids}))},
    queue:{ids:s.queue||[],index:s.index??0,position:s.position??0,repeat:s.repeat??1,shuffle:!!s.shuffle},native};
}
function dimensions(v){return {width:Math.max(920,integer(v.width,32768)),height:Math.max(654,integer(v.height,32768))}}
function lyricsOptions(v,remap=id){
  check(['all','wifi','off'].includes(v.mode));
  const result={mode:v.mode,size:Math.max(16,integer(v.size,48))};
  for(const [k,n] of Object.entries(v))if(k.startsWith('offset-')){
    check(Number.isSafeInteger(n)&&Math.abs(n)<=30000);
    result['offset-'+remap(k.slice(7))]=n;
  }
  return result;
}
function measure(v,names) {
  const clean={stamp:string(record(v).stamp,256)};
  for(const k of names)if(Number.isFinite(v[k])&&Math.abs(v[k])<=30000)clean[k]=v[k];
  if(v.retryCue===true)clean.retryCue=true;
  return clean;
}
function nativeState(s,remap){
  const clean={original:array(s.original||[]).map(remap),pins:array(s.pins||[]).map(n=>integer(n)),
    cursor:integer(s.cursor??0),listId:s.listId&&s.listId!==':favs'?id(s.listId):(s.listId||'')};
  clean.blocks=array(s.blocks||[]).map(b=>({start:integer(b.start),count:integer(b.count),
    label:string(b.label),reason:string(b.reason||'',1200)}));
  clean.history=array(s.history||[],32).map(h=>{
    const row={script:string(record(h).script,4000)};
    if(h.id)row.id=remap(h.id);
    for(const k of ['kind','form','length','artist','title','intent','fact','sourceTitle','sourceUrl']){
      if(typeof h[k]==='string')row[k]=string(h[k],2048);
    }
    if(h.index!=null&&h.index>=0)row.index=integer(h.index);
    for(const k of ['research','interrupted'])if(typeof h[k]==='boolean')row[k]=h[k];
    return row;
  });
  const stats=['version','tempoVersion','bpm','energy','pulse','gainDb','introMs'];
  clean.analysis=Object.fromEntries(Object.entries(record(s.analysis||{})).map(([k,v])=>[remap(k),measure(v,stats)]));
  for(const [k,names] of [['beatChoices',['target','scale']],['tempoReadings',['version','bpm']]]){
    clean[k]=array(s[k]||[]).map(pair=>[remap(array(pair,2)[0]),measure(pair[1],names)]);
  }
  return clean;
}

// O(n) incluso con listas muy grandes. Ante dos grabaciones equivalentes no
// elegimos al azar. El usuario puede volver a vincular su carpeta en Finder.
function matchTracks(rows,added,catalog){
  const byID=new Map(),byTags=new Map(),mapped=new Map(),seen=new Set(),pending=[];
  const signature=t=>JSON.stringify([t.title.trim().toLowerCase(),t.artist.trim().toLowerCase(),Math.round(t.duration/1000)]);
  const tracks=catalog.tracks.filter(t=>!added[t.src]||t.src==='local');
  for(const t of tracks)if(t.src==='local'){
    byID.set(t.id,t);
    const tag=signature(t);byTags.set(tag,byTags.has(tag)?null:t);
  }
  const normalized=new Set();
  for(const row of rows){
    const old=id(record(row).id);
    check(!seen.has(old));seen.add(old);
    if(row.src==='local'){
      const ref=src.publicTrack(row),existing=byID.get(old)||byTags.get(signature(ref));
      if(existing)mapped.set(old,existing.id);
      else pending.push(ref);
    }else if(row.src==='subsonic'||row.src==='remote'){
      const t=src.restoreReference(row,added[row.src]);
      check(!normalized.has(t.id));normalized.add(t.id);
      tracks.push(t);mapped.set(old,t.id);
    }else check(row.src==='demo'&&/^d[123]$/.test(old));
  }
  return {tracks,pending,mapped,remap:key=>mapped.get(id(key))||key};
}
// Si se omitió el selector de carpetas durante la importación, las altas
// locales posteriores pueden recuperar las listas y favoritos pendientes.
function relink(catalog){
  if(!catalog.pending?.length)return [];
  const {pending,mapped}=matchTracks(catalog.pending,{},catalog);
  catalog.pending=pending;
  return [...mapped];
}
function prepare(data,{catalog,state,keys}){
  check(record(data).format==='ondia'&&data.version===1&&['mac','android'].includes(data.platform));
  integer(data.createdAt,8640000000000000);
  const added=credentials(record(data.keys)),allKeys={...keys,...added};
  const {tracks,pending,remap}=matchTracks(array(data.tracks),added,catalog);
  const q=record(data.queue),shelves=record(data.shelves),mac=data.platform==='mac',native=mac?record(data.native):{};
  const queue=array(q.ids).map(remap),index=integer(q.index,Math.max(0,queue.length-1));
  const options=preferences(record(data.options),allKeys,remap);
  if(data.options.castMode==='song')options.castMode='radio';
  const extra=mac?native:{original:q.original,pins:q.pins};
  const next={...nativeState(extra,remap),queue,index,position:integer(q.position),repeat:integer(q.repeat,2),
    shuffle:q.shuffle===true,options:mac?options:{...state.options,...options},favs:array(shelves.fav).map(remap),
    lists:array(shelves.lists,50000).map(l=>({id:id(l.id),name:string(l.name,256),ids:array(l.ids).map(remap)}))};
  check(typeof q.shuffle==='boolean'&&new Set(next.lists.map(l=>l.id)).size===next.lists.length);
  const plan={state:next,added,tracks,pending,createdAt:data.createdAt,platform:data.platform};
  if(native.lyrics)plan.lyrics=lyricsOptions(native.lyrics,remap);
  if(!mac&&(data.native?.lyrics||data.native?.['lyrics-sync'])){
    plan.lyrics=lyricsOptions({size:30,...data.native.lyrics,mode:data.native['lyrics-sync']?.mode||'all'},remap);
  }
  if(native.window)plan.window=dimensions(native.window);
  return plan;
}

function describe(plan){
  const {state:s,added}=plan;
  const providers=apis.filter(k=>added[k]).length;
  const hosts=services.filter(k=>added[k]).map(k=>{
    const u=new URL(added[k].url);
    if(added[k].port)u.port=added[k].port;
    return k+' · '+u.origin;
  });
  return [(plan.platform==='mac'?'Mac':'Android')+' · '+new Date(plan.createdAt).toLocaleString('es-ES'),
    s.favs.length+' favoritos · '+s.lists.length+' listas · '+s.queue.length+' en cola · '+providers+' claves de API',
    ...hosts,plan.pending.length?plan.pending.length+' canciones locales pendientes de vincular.':'',
    'Reemplazará los ajustes compatibles, las listas, los favoritos y la cola. Solo se actualizarán las claves y conexiones incluidas. Ondia volverá a cargar el reproductor.',
    'Importa únicamente copias de confianza. El DJ puede usar servicios de pago.'].filter(Boolean).join('\n');
}

// Las claves se vuelven a cifrar con el llavero de destino antes de tocar disco.
async function seal(plan,{catalog,vault,encrypt}){
  const next={...catalog,tracks:plan.tracks,pending:plan.pending,links:{...catalog.links}},nextVault={...vault};
  for(const [name,value] of Object.entries(plan.added)){
    const target=['remote','subsonic'].includes(name)?next.links:nextVault;
    target[name]=await encrypt(value);
  }
  return {catalog:next,vault:nextVault,state:plan.state,lyrics:plan.lyrics,window:plan.window};
}
module.exports={capture,prepare,describe,seal,relink};
