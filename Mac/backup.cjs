'use strict';
// V1 de Ondia compartido con Android e iOS. Este módulo solo se carga en el proceso
// principal. Nunca se copian rutas locales ni se importan objetos sin filtrar.
const history=require('./history.cjs');
const src=require('./sources.cjs');
const studio=require('./voice-studio.cjs');
const {validateSoul}=require('./speech.cjs');

const apis=['openai','gemini','grok','eleven','magnific'];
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
  skinId:'classic surco pulso prisma cinta cyber brisa pixel linde winamp ipod',platterSpeed:'33 45',
  engine:'system studio piper kokoro openai gemini google grok eleven magnific remote',studioMode:'local server',
  writerProvider:'local openai gemini google chatgpt grok',mode:'auto fixed random',style:'close fun night music',
  bias:'auto stories jokes music',length:'auto short long',blockMode:'mix style energy',
  backing:'auto groove rock night off',dialect:'es-ES sur canarias libre',
  scriptVariety:'auto save balanced fresh',expression:'natural soft bold',voiceModel:'mini full',magModel:'v4 v3 turbo',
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
  for(const k of ['voice','geminiVoice','grokVoice','openaiVoice','studioLocalVoice','studioServerVoice','studioModel','elevenVoice','station','listener','dedication']){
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
function radioStations(items){
  return array(items).map(row=>{
    const url=string(row.url,2047),u=new URL(url);
    check(u.protocol==='https:'&&!u.username&&!u.password);
    return {name:string(row.name,400),url}
  })
}
function songTags(input,remap=id){
  const entries=Object.entries(record(input||{}));
  check(entries.length<=300000);
  const tags={};
  for(const [key,values] of entries){
    const song=remap(id(key)),unique=new Map();
    for(const value of [...(tags[song]||[]),...array(values,64)]){
      const tag=string(value,80).trim();
      check(!/[\p{Cc}\p{Cf}\p{Cs}]/u.test(tag));
      if(tag)unique.set(tag.toLowerCase(),tag);
    }
    if(unique.size)tags[song]=[...unique.values()].slice(0,64);
  }
  return tags;
}
function capture({state:s,catalog,keys,lyrics,windowSize,listening}){
  const safe=credentials(keys);
  for(const name of ['subsonic','remote'])if(safe[name])delete safe[name].scope;
  const native=nativeState(s,id);
  if(listening)native.listeningV1=history.visits(listening);
  if(lyrics)native.lyrics=lyricsOptions(lyrics);
  if(windowSize)native.window=dimensions(windowSize);
  return {format:'ondia',version:1,platform:'mac',createdAt:Date.now(),keys:safe,
    options:preferences(s.options||{},keys,id),tracks:[...catalog.tracks,...catalog.pending||[]].map(trackRow),
    shelves:{fav:s.favs||[],...(s.stations?{stations:radioStations(s.stations)}:{}),...(s.tags?{tags:songTags(s.tags)}:{}),lists:(s.lists||[]).map(l=>({id:l.id,name:l.name,ids:l.ids}))},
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
function matchTracks(rows,added,catalog,foreign=false){
  const byID=new Map(),byTags=new Map(),bySecond=new Map(),mapped=new Map(),seen=new Set(),pending=[];
  const signature=t=>JSON.stringify([t.title.toLowerCase(),t.artist.toLowerCase()]);
  const index=(table,key,t)=>table.set(key,table.has(key)?null:t);
  const tracks=catalog.tracks.filter(t=>!added[t.src]||t.src==='local');
  const taken=new Set(['d1','d2','d3',...tracks.map(t=>t.id)]);
  for(const t of tracks)if(t.src==='local'){
    byID.set(t.id,t);
    const ref=src.publicTrack(t),tag=signature(ref);
    index(byTags,tag,t);
    index(bySecond,tag+Math.round(ref.duration/1000),t);
  }
  function localMatch(ref){
    // Los identificadores de iOS y Android no representan rutas de este Mac.
    // Los decodificadores pueden redondear a segundos contiguos. Cuando falta
    // la duración, solo se permite una coincidencia única por título y artista.
    if(!foreign&&byID.has(ref.id))return byID.get(ref.id);
    const tag=signature(ref),only=byTags.get(tag);
    function compatible(t){
      if(!t)return null;
      const target=src.publicTrack(t);
      if(ref.album&&target.album&&ref.album.toLowerCase()!==target.album.toLowerCase())return null;
      if(ref.trackNumber&&target.trackNumber&&ref.trackNumber!==target.trackNumber)return null;
      return t;
    }
    if(!ref.duration)return compatible(only);
    const second=Math.round(ref.duration/1000);
    let match;
    for(let d=second-1;d<=second+1;d++){
      const t=bySecond.get(tag+d);
      if(t===null||t&&match)return null;
      if(t)match=t;
    }
    return compatible(match||(!only?.duration?only:null));
  }
  const local=[];
  for(const row of rows){
    const old=id(record(row).id);
    check(!seen.has(old));seen.add(old);
    if(row.src==='local'){
      const ref=src.publicTrack(row);
      delete ref.stamp;
      local.push(ref);
    }else if(row.src==='subsonic'||row.src==='remote'){
      const t=src.restoreReference(row,added[row.src]);
      check(!taken.has(t.id));taken.add(t.id);
      tracks.push(t);mapped.set(old,t.id);
    }else check(row.src==='demo'&&/^d[123]$/.test(old));
  }
  let serial=0;
  for(const ref of local){
    const existing=localMatch(ref);
    if(existing){mapped.set(ref.id,existing.id);continue}
    if(taken.has(ref.id)){
      let key;
      do{key='lpending-'+(++serial)}while(taken.has(key)||seen.has(key));
      mapped.set(ref.id,key);
      ref.id=key;
    }
    taken.add(ref.id);
    pending.push(ref);
  }
  function remap(value){
    const key=id(value);
    // Un favorito huérfano de otro teléfono no puede vincularse por accidente
    // a una pista de este Mac sin una ficha que identifique la grabación.
    if(foreign&&!seen.has(key)&&taken.has(key))check(/^d[123]$/.test(key));
    return mapped.get(key)||key;
  }
  return {tracks,pending,mapped,remap};
}
// Si se omitió el selector de carpetas durante la importación, las altas
// locales posteriores pueden recuperar las listas y favoritos pendientes.
function relink(catalog){
  if(!catalog.pending?.length)return [];
  const {pending,mapped}=matchTracks(catalog.pending,{},catalog,true);
  catalog.pending=pending;
  return [...mapped];
}
// El reproductor filtra de la cola las pistas que todavía no se pueden
// reproducir. Una lista conserva el orden original y participa en relink().
function preserveQueue(next,pending){
  if(!pending.length||next.lists.length>=50000)return;
  const missing=new Set(pending.map(t=>t.id)),q=next.queue;
  if(!q.some(key=>missing.has(key)))return;
  if(next.lists.some(l=>l.ids.length===q.length&&l.ids.every((v,i)=>v===q[i])))return;
  const ids=new Set(next.lists.map(l=>l.id));
  let key='restored-queue',n=1;
  while(ids.has(key))key='restored-queue-'+(++n);
  next.lists.push({id:key,name:'Cola restaurada',ids:[...q]});
}
function prepare(data,{catalog,state,keys}){
  check(record(data).format==='ondia'&&data.version===1&&['mac','android','ios'].includes(data.platform));
  integer(data.createdAt,8640000000000000);
  const added=credentials(record(data.keys)),allKeys={...keys,...added};
  const mac=data.platform==='mac',android=data.platform==='android';
  const {tracks,pending,remap,mapped}=matchTracks(array(data.tracks),added,catalog,!mac);
  const q=record(data.queue),shelves=record(data.shelves),native=mac?record(data.native):{};
  const queue=array(q.ids).map(remap),index=integer(q.index,Math.max(0,queue.length-1));
  const options=preferences(record(data.options),allKeys,remap);
  if(data.options.castMode==='song')options.castMode='radio';
  if(!mac){
    if(Number.isInteger(data.options.streamCache)&&data.options.streamCache>4&&data.options.streamCache<=8)options.streamCache=4;
    if(options.engine==='eleven'&&!options.voice)options.voice=options.elevenVoice||'';
    if(options.engine==='magnific'&&!options.voice)options.voice=string(data.options.magVoice??'');
    if(options.engine==='studio'&&added.studio&&!options.studioMode)options.studioMode='server';
  }
  const extra=android?{original:q.original,pins:q.pins}:native;
  const next={...nativeState(extra,remap),queue,index,position:integer(q.position),repeat:integer(q.repeat,2),
    shuffle:q.shuffle===true,options:mac?options:{...state.options,...options},favs:array(shelves.fav).map(remap),
    ...(shelves.tags?{tags:songTags(shelves.tags,remap)}:{}),
    ...(shelves.stations?{stations:radioStations(shelves.stations)}:{}),
    lists:array(shelves.lists,50000).map(l=>({id:id(l.id),name:string(l.name,400),ids:array(l.ids).map(remap)}))};
  check(typeof q.shuffle==='boolean'&&new Set(next.lists.map(l=>l.id)).size===next.lists.length);
  preserveQueue(next,pending);
  const plan={state:next,added,tracks,pending,createdAt:data.createdAt,platform:data.platform};
  plan.listening=history.localize(history.fromBackup(data).map(row=>({...row,id:mapped.get(row.id)||row.id})),tracks);
  if(native.lyrics)plan.lyrics=lyricsOptions(native.lyrics,remap);
  if(android&&(data.native?.lyrics||data.native?.['lyrics-sync'])){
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
  const platform={mac:'Mac',android:'Android',ios:'iOS'}[plan.platform];
  const count=(n,label)=>n+' '+label+(n===1?'':'s');
  return [platform+' · '+new Date(plan.createdAt).toLocaleString('es-ES'),
    count(s.favs.length,'favorito')+' · '+count(s.lists.length,'lista')+' · '+s.queue.length+' en cola · '+count(providers,'clave')+' de API',
    ...hosts,plan.pending.length===1?'1 canción local pendiente de vincular.':
      plan.pending.length?plan.pending.length+' canciones locales pendientes de vincular.':'',
    plan.listening.length?'Se combinarán '+plan.listening.length+' registros con tu historial de escucha.':'Se conserva tu historial de escucha.',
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
