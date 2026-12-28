'use strict';
// Caché privada y cola asíncrona de Ondia. Cada proveedor solo recibe los
// campos de identificación de la grabación. Ningún enlace procede del servidor.
const fs = require('node:fs');
const path = require('node:path');
const crypto = require('node:crypto');
const {setTimeout: delay} = require('node:timers/promises');
const {SaxesParser} = require('saxes');

const LIMIT = 512 * 1024, RESPONSE = 2 * 1024 * 1024, MINUTE = 60000, DAY = 86400000;
const modes = new Set(['all','wifi','off']);
const timed = text => /[[<]\s*(?:\d{1,2}:)?\d{1,5}:[0-5]?\d(?:[.,:]\d{1,3})?\s*[\]>]/.test(text);
// Mismo criterio que LyricCue.java. El mezclador recibe el instante de la
// primera sílaba, sin descontar su margen ni aplicar la velocidad del audio.
const clockTag=String.raw`\s*(?:(\d{1,2}):(?=\d{2}:\d{2}[.,]))?(\d{1,5}):([0-5]?\d)(?:[.,:](\d{1,3}))?\s*`;
const lineTag=new RegExp('\\['+clockTag+'\\]','y'),wordTag=new RegExp('<'+clockTag+'>','g');
const tagMs=m=>((+m[1]||0)*3600+(+m[2])*60+(+m[3]))*1000+Number((m[4]||'').padEnd(3,'0'));
const metaTag=/^\[(?:ar|al|ti|au|by|re|ve|la|length|artist|title|album|language|id|tool|author|editor|version|source|encoding)\s*:/i;
const credits=/^(?:(?:lyrics?(?: by)?|letra(?: de)?|escrit[ao] por|written by|music(?: by)?|m[uú]sica|compos(?:er|itor|ed by)|produced by|producer|artista?|t[ií]tulo|title|[áa]lbum|cr[eé]ditos|subt[ií]tulos|sync(?:ed)?(?: by)?|sincronizad[ao](?: por)?|transcri(?:bed|pci[oó]n)|traduc(?:ci[oó]n|ida)|作词|作曲|编曲|作詞)\s*[:：]|(?:synced by|sync by|lyrics by|music by|written by|composed by|produced by|transcribed by|sincronizad[ao] por|letra de|subt[ií]tulos por)\s+|(?:https?:\/\/|www\.))/i;
const stage=/^(?:(?:intro|interlude|intro(?:ducci[oó]n)? instrumental|instrumental(?: intro)?|guitar solo|solo de guitarra|music|m[uú]sica|silencio|silence|interludio)|[\[(](?:intro|instrumental|music|m[uú]sica|interlude|interludio|verse|verso|estrofa|chorus|estribillo|pre[- ]?chorus|bridge|puente|guitar solo|solo de guitarra|silencio|silence|outro|break|coro)(?:\s+\d+)?(?:\s*:[^\])]{0,120})?[\])])[\s.…!♪♫]*$/i;
function vocalText(part){
  const s=part.trim();
  return /[\p{L}\p{N}]/u.test(s)&&!metaTag.test(s)&&!credits.test(s)&&!stage.test(s);
}
function heading(line,track){
  if(typeof track?.artist!=='string'||typeof track.title!=='string'||!track.artist||!track.title||line.length>500)return false;
  const [a,b,extra]=line.trim().toLowerCase().split(/\s+[-–—·/|]\s+/,3);
  if(!b||extra!==undefined)return false;
  const artist=track.artist.trim().toLowerCase(),title=track.title.trim().toLowerCase();
  return (a===artist&&b===title)||(b===artist&&a===title);
}
function firstLyricMs(text,offset=0,duration=0,track){
  if(typeof text!=='string'||text.length>LIMIT||!timed(text))return -1;
  let first=Infinity,delta=0,unsafe=false;
  for(let line of text.split(/[\r\n]/)){
    line=line.trim();
    const meta=line.match(/^\[offset\s*:\s*([+-]?\d+)\s*\]/i);
    if(meta){delta=Math.min(3600000,Math.max(-3600000,+meta[1]));line=line.slice(meta[0].length).trim();}
    if(!line||metaTag.test(line))continue;
    let m,at=0,origin=-1,earliest=Infinity;
    lineTag.lastIndex=0;
    while((m=lineTag.exec(line))){
      const time=tagMs(m);
      if(origin<0)origin=time;
      earliest=Math.min(earliest,time);
      at=lineTag.lastIndex;
    }
    const body=line.slice(at).trim(),enhanced=body.includes('<');
    const plain=enhanced?body.replace(wordTag,''):body;
    if(!vocalText(plain)||(origin<6000&&heading(plain,track)))continue;
    let voice=origin;
    if(enhanced){
      // Si una palabra ya existe antes del primer <tiempo>, su referencia
      // sigue siendo la de la línea. Un signo musical solo no cuenta.
      at=wordTag.lastIndex=0;
      while((m=wordTag.exec(body))){
        if(/[\p{L}\p{N}]/u.test(body.slice(at,m.index)))break;
        voice=tagMs(m);
        at=wordTag.lastIndex;
      }
    }
    if(voice<0){if(!Number.isFinite(first))unsafe=true;continue;}
    first=Math.min(first,voice+(origin<0?0:earliest-origin));
  }
  if(!Number.isFinite(first))return -1;
  const when=first-delta-Math.max(-30000,Math.min(30000,Math.round(Number(offset)||0)));
  if(unsafe||when<=0||when>=86400000||(duration>0&&when>=duration))return 0;
  return when;
}
const key = s => String(s||'').normalize('NFD').toLowerCase().replace(/[^\p{L}\p{N}]+/gu,'');
const creditID = /^[a-zA-Z0-9_-]{1,128}$/;
const untitled = /^(?:<unknown>|unknown(?: artist| album)?|artista desconocido|álbum desconocido|desconocido|sin título|null)$/i;
const feat = /\s+(?:feat(?:uring)?|ft)\.?\s+/i;
const master = /\s*[-–—([]\s*(?:\d{4}\s+)?(?:digital(?:ly)?\s+)?remaster(?:ed)?(?:\s+\d{4})?\s*[)\]]?$/i;
const safe = s => {
  if(typeof s!=='string'||s.length>240)return '';
  s=s.trim().replace(/\s+/g,' ');
  if(!s || untitled.test(s) || /:\/\/|\\|\.\.\/|(?:^|\s)(?:https?:|file:|content:|www\.|\/(?:Users|storage|mnt|sdcard|Volumes)\/)|\S+@\S+\.\S+|^[~/]|\p{Cc}/ui.test(s))return '';
  return s;
};
function clean(s,online=false){
  if(typeof s!=='string'||s.length>LIMIT||Buffer.byteLength(s)>LIMIT||s.includes('\0'))return '';
  s=s.replace(/^\uFEFF/,'').replace(/\r\n?/g,'\n').trim();
  if(!s || s.split('\n',5001).length>5000 || /^<(?:!doctype|html|head|body|script)\b/i.test(s))return '';
  let stripped=s.replace(/\[(?:[a-zA-Z]{1,20}:|\d)[^\]\n]{0,255}\]|<\d[0-9.,:]{3,18}>/g,'');
  if(!/[\p{L}\p{N}]/u.test(stripped))return '';
  if(online&&(/^\[?(?:instrumental|music|no lyrics(?: found)?|lyrics not found|not available)\]?\.?$/i.test(s)||/^\[source:Unison\|/i.test(s)))return '';
  return s;
}
function clock(value){
  const m=String(value||'').match(/^(?:(?:(\d{1,2}):)?(\d{1,4}):)?(\d{1,8}(?:[.,]\d{1,6})?)(ms|s)?$/);
  if(!m)return -1;
  let sec=Number(m[3].replace(',','.'));
  if(m[2]&&(sec>=60||m[4]))return -1;
  if(m[4]==='ms')sec/=1000;
  let ms=Math.round(((Number(m[1])||0)*3600+(Number(m[2])||0)*60+sec)*1000);
  return ms<=DAY?ms:-1;
}
const stamp = t => String(Math.floor(t/60000)).padStart(2,'0')+':'+String(Math.floor(t/1000)%60).padStart(2,'0')+'.'+String(t%1000).padStart(3,'0');
function ttml(xml,duration){
  if(typeof xml!=='string'||xml.length>LIMIT||/<!DOCTYPE|<!ENTITY/i.test(xml))return '';
  const parser=new SaxesParser(),out=[];
  let depth=0,skip=0,body=0,p=0,line='',start=-1,last=0;
  const fail=()=>{throw new Error('TTML no válido');};
  parser.on('doctype',fail);
  parser.on('opentag',node=>{
    if(++depth>64)fail();
    if(skip)return;
    const tag=node.name.split(':').pop();
    if(tag==='body'){
      const ms=clock(node.attributes.dur);
      if(ms>0&&duration>0&&Math.abs(ms-duration)>3000)fail();
      body=depth;return;
    }
    if(!body)return;
    if(['metadata','translation','transliteration'].includes(tag)){skip=depth;return;}
    const begin=clock(node.attributes.begin);
    if(tag==='p'){
      if(p||out.length>=5000)fail();
      p=depth;line='';start=begin;
    }else if(p&&tag==='span'&&begin>=0){
      if(start<0)start=begin;
      last=Math.max(last,begin);
      line+='<'+stamp(begin)+'>';
    }else if(p&&tag==='br')line+=' ';
  });
  const consume=s=>{if(p&&!skip)line+=s;};
  parser.on('text',consume);parser.on('cdata',consume);
  parser.on('closetag',()=>{
    if(skip===depth)skip=0;
    if(p===depth){
      last=Math.max(last,start);
      line=line.replace(/\s+/g,' ').trim();
      if(line)out.push((start<0?'':'['+stamp(start)+']')+line);
      p=0;
    }
    if(body===depth)body=0;
    depth--;
  });
  try{parser.write(xml).close();}catch{return '';}
  return duration>0&&last>duration+3000?'':clean(out.join('\n'),true);
}

function compatible(track,title,artist,album,duration){
  const unmaster=s=>key(track.duration?String(s||'').replace(master,''):s);
  if(!unmaster(title)||unmaster(title)!==unmaster(track.title))return false;
  const original=key(track.artist),primary=key(track.artist.split(feat)[0]);
  const a=String(artist||'');
  if(key(a)!==original){
    // No mezclar versiones con invitados distintos aunque coincida el cantante.
    const candidate=primary===original?a.split(feat)[0].split(/[,;]/)[0]:a;
    if(!primary||primary!==key(candidate))return false;
  }
  if(track.duration>0)return Number(duration)>0&&Math.abs(track.duration-1000*Number(duration))<=2600;
  return !!key(album)&&key(track.album)===key(album);
}
function pick(rows,track){
  let score=-1,best=null;
  for(const row of rows.slice(0,40)){
    if(!row||row.instrumental||!compatible(track,row.trackName,row.artistName,row.albumName,row.duration))continue;
    let text=clean(row.syncedLyrics,true);
    if(!timed(text))text=clean(row.plainLyrics,true)||text;
    if(!text)continue;
    const rank=(timed(text)?32:0)+(key(track.album)&&key(track.album)===key(row.albumName)?8:0)+
      (Math.abs(track.duration-row.duration*1000)<1000?4:0)+(key(track.title)===key(row.trackName)?2:0)+(key(track.artist)===key(row.artistName)?1:0);
    if(rank>score){best={text,source:'LRCLIB'};score=rank;}
  }
  return best;
}
function unison(json,track){
  const row=json?.data,by=row?.submitter;
  if(!json?.success||row?.hidden||!by||!compatible(track,row.song,row.artist,row.album,row.duration||track.duration/1000))return null;
  const video=String(row.videoId||''),id=String(by.keyId||''),name=String(by.displayName||'').replace(/[\p{Cc}\p{Cf}\[\]|<>]/gu,' ').replace(/\s+/g,' ').trim();
  if(!creditID.test(video)||!creditID.test(id)||!name||name.length>100)return null;
  const format=String(row.format||'').toLowerCase();
  const text=format==='ttml'?ttml(row.lyrics,track.duration):['plain','lrc'].includes(format)?clean(row.lyrics,true):'';
  return text?{text,source:'Unison',credit:{video,id,name}}:null;
}
const providers={lrc:['https://lrclib.net/api/',1400],uni:['https://unison.betterlyrics.org/lyrics?',500],ovh:['https://api.lyrics.ovh/v1/',1500]};
function webAccess(fetchFn){
  const next={},retry={};
  return async function web(name,suffix,signal){
    const [base,gap]=providers[name];
    const wait=(next[name]||0)-Date.now();
    if(wait>0)await delay(wait,null,{signal});
    signal.throwIfAborted();
    if(Date.now()<retry[name])throw new Error('Proveedor en pausa');
    next[name]=Date.now()+gap;
    const ctl=new AbortController();
    try{
      const response=await fetchFn(base+suffix,{redirect:'error',signal:AbortSignal.any([signal,ctl.signal,AbortSignal.timeout(9000)]),headers:{'User-Agent':'Ondia/1.15 (macOS)',Accept:'application/json'}});
      if([400,404,204].includes(response.status))return null;
      if(response.status===429||response.status===503){
        const header=response.headers.get('Retry-After');
        let ms=/^\d+$/.test(header)?Number(header)*1000:Date.parse(header)-Date.now();
        retry[name]=Date.now()+Math.max(60000,ms||0);
      }
      if(response.status!==200||Number(response.headers.get('content-length'))>RESPONSE)throw new Error('Respuesta inválida');
      const chunks=[];let total=0;
      for await(const part of response.body){
        signal.throwIfAborted();
        if((total+=part.byteLength)>RESPONSE)throw new Error('Respuesta demasiado grande');
        chunks.push(part);
      }
      return JSON.parse(Buffer.concat(chunks).toString('utf8'));
    }catch(error){
      if(!signal.aborted)retry[name]=Math.max(retry[name]||0,Date.now()+5000);
      throw error;
    }finally{
      ctl.abort();
      next[name]=Math.max(next[name],Date.now()+350);
    }
  };
}
async function search(item,signal,web,existing=false){
  const title=safe(item.title),artist=safe(item.artist),album=safe(item.album),duration=Number(item.duration)||0;
  if(!key(title)||!key(artist)||/\b(?:instrumental|karaoke)\b/i.test(title))return {};
  const track={title,artist,album,duration},sec=Math.round(duration/1000);
  const primary=artist.split(feat)[0],simple=(duration?title.replace(master,'').trim():title)||title;
  let plain=null,retry=false;
  async function lookup(name,query,read){
    signal.throwIfAborted();
    try{
      const row=await web(name,query,signal);
      signal.throwIfAborted();
      if(row){
        const found=read(row);
        if(found&&timed(found.text))return found;
        if(!existing&&!plain&&found)plain=found;
      }
    }catch{signal.throwIfAborted();retry=true;}
  }
  if(album||sec>0){
    const params=new URLSearchParams({track_name:title,artist_name:artist});
    if(album)params.set('album_name',album);
    if(sec>0)params.set('duration',sec);
    const exact=await lookup('lrc','get?'+params,row=>pick([row],track));
    if(exact)return exact;
    const other=await lookup('lrc','search?'+new URLSearchParams({track_name:simple,artist_name:primary}),rows=>pick(rows,track));
    if(other)return other;
    const alt=new URLSearchParams({song:simple,artist:primary});
    if(sec>0)alt.set('duration',sec);else alt.set('album',album);
    const curated=await lookup('uni',alt.toString(),row=>unison(row,track));
    if(curated)return curated;
  }
  if(!existing&&!plain){
    const last=await lookup('ovh',encodeURIComponent(artist)+'/'+encodeURIComponent(title),row=>{
      const text=clean(String(row.lyrics||'').replace(/^Paroles de la chanson [^\r\n]+ par [^\r\n]+[\r\n]+/i,''),true);
      return text?{text,source:'lyrics.ovh'}:null;
    });
    if(last)return last;
  }
  return plain||{retry};
}

function createLyrics({dir,origin,emit=()=>{},isWifi=async()=>false,fetchFn=globalThis.fetch,web=webAccess(fetchFn)}){
  const folder=path.join(dir,'lyrics-v1'),prefs=path.join(folder,'settings.json');
  fs.mkdirSync(folder,{recursive:true,mode:0o700});
  const entries=new Map(),lru=new Map(),queue=new Set();
  const hash=id=>crypto.createHash('sha256').update(id).digest('hex');
  const bound=(n,min,max)=>Math.round(Math.max(min,Math.min(max,Number(n)||0)));
  let mode='all',size=30,priorityId='',active=null,manual=null,closed=false,phase='idle';
  let timer=null,reportTimer=null,loading=0,revision=0,lastRetry=0;
  const offsets=new Map();
  let names,indexReady=Promise.resolve();
  try{
    const options=JSON.parse(fs.readFileSync(prefs,'utf8'));
    if(modes.has(options.mode))mode=options.mode;
    if(options.size)size=bound(options.size,16,48);
    for(const [k,n] of Object.entries(options))if(k.startsWith('offset-')&&Number.isInteger(n))
      offsets.set(k.slice(7),bound(n,-30000,30000));
  }catch{}
  function atomic(file,data){
    const temp=file+'.'+crypto.randomBytes(6).toString('hex')+'.tmp';
    try{
      fs.writeFileSync(temp,JSON.stringify(data),{mode:0o600,flag:'wx'});
      fs.renameSync(temp,file);
    }catch{
      try{fs.unlinkSync(temp);}catch{}
      throw new Error('No se pudo guardar la letra en este Mac.');
    }
  }
  // Los ajustes de sincronización viajan sin la letra o el texto de la caché.
  const preferences=()=>({mode,size,...Object.fromEntries([...offsets].map(([key,n])=>['offset-'+key,n]))});
  const savePrefs=()=>atomic(prefs,preferences());
  function relink(aliases){
    let changed=false;
    for(const [old,key] of aliases)if(old!==key&&offsets.has(old)){
      offsets.set(key,offsets.get(old));offsets.delete(old);changed=true;
    }
    if(changed)savePrefs();
  }
  // Solo se envían tiempos al mezclador. No hay que abrir la vista Letra ni
  // retener el texto completo de la biblioteca en el proceso de reproducción.
  let cueTask=null;
  const sendCue=e=>emit('lyricCue',{id:e.id,ms:e.cue??-1});
  function remember(e,data,updated=false){
    if(updated){
      if(data.offset)offsets.set(e.id,data.offset);else offsets.delete(e.id);
    }else if(offsets.has(e.id))data={...data,offset:offsets.get(e.id)};
    else if(data.offset)offsets.set(e.id,bound(data.offset,-30000,30000));
    // Solo los diez temas más recientes conservan el texto completo en RAM.
    e.meta={custom:!!data.custom,ready:!!data.text,timed:timed(data.text),due:data.due||0,removed:!!data.removed,missing:!!data.missing};
    if(updated||e.wantedCue){
      e.cue=firstLyricMs(data.text,data.offset,e.track.duration,e.track);
      if(updated)sendCue(e);
    }
    lru.delete(e);
    if(data.text){
      lru.set(e,data);
      if(lru.size>10)lru.delete(lru.keys().next().value);
    }
    return data;
  }
  function record(e,data){
    if(closed||entries.get(e.id)!==e)return;
    data={...data,stamp:e.stamp};
    atomic(e.file,data);
    names?.add(e.filename);
    e.rev++;
    remember(e,data,true);
    requeue(e);
  }
  async function read(e){
    if(lru.has(e))return lru.get(e);
    if(e.reading)return e.reading;
    const generation=e.rev;
    const load=async()=>{
      let row={};
      try{
        if(!names||names.has(e.filename)){
          const data=JSON.parse(await fs.promises.readFile(e.file,'utf8'));
          if(data.custom||data.stamp===e.stamp)row=data;
        }
      }catch{}
      if(generation!==e.rev)return lru.get(e)||{};
      if(closed||entries.get(e.id)!==e)return {};
      return remember(e,row);
    };
    e.reading=load().finally(()=>{e.reading=null;});
    return e.reading;
  }
  function packet(e,data,error=''){
    const {text='',source='',custom=false,credit=null,offset=0,removed=false,missing=false}=data;
    const pending=!removed&&!text&&!missing&&mode!=='off'&&e.track.src!=='demo';
    return {id:e.id,text,source,custom,credit,offset,size,removed,missing,pending,error,mode};
  }
  function eligible(e){
    return e?.meta&&e.track.src!=='demo'&&!e.meta.custom&&!e.meta.removed&&!e.meta.timed;
  }
  function requeue(e){
    if(eligible(e)&&e.meta.due<=Date.now())queue.add(e.id);
    else queue.delete(e.id);
  }
  function status(){
    let total=0,timedN=0,ready=0,waiting=0,missing=0,retryable=0;
    for(const e of entries.values()){
      if(e.track.src==='demo')continue;
      total++;
      if(e.meta?.ready){ready++;if(e.meta.timed)timedN++;}
      else if(e.meta?.missing||e.meta?.removed)missing++;
      else waiting++;
      if(eligible(e))retryable++;
    }
    const job=manual||active;
    return {mode,total,ready,timed:timedN,missing,waiting,retryable,
      phase:manual?'manual':mode==='off'?'off':active?'busy':loading?'loading':phase,
      current:job?.e.track.title||'',id:job?.e.id||''};
  }
  function report(){
    if(!closed&&!reportTimer){
      reportTimer=setTimeout(()=>{reportTimer=null;if(!closed)emit('lyricStatus',status());},150);
      reportTimer.unref?.();
    }
  }
  function cancel(e){
    if(active?.e===e)active.ctrl.abort();
    if(manual?.e===e)manual.ctrl.abort();
  }
  function wake(ms=0){
    clearTimeout(timer);
    if(closed||mode==='off'||active||manual)return;
    timer=setTimeout(()=>pump().catch(()=>{phase='paused';report();wake(MINUTE);}),ms);
    timer.unref?.();
  }
  async function permitted(){
    if(mode==='wifi'){
      try{return !!(await isWifi())&&mode!=='off';}catch{return false;}
    }
    return mode==='all';
  }
  async function home(e,signal){
    if(e.track.src==='demo')return {};
    const text=clean(await origin(e.track,signal));
    signal.throwIfAborted();
    if(!text)return {};
    return {text,source:({local:'En el Mac',remote:'Servidor de Ondia',subsonic:'Subsonic'})[e.track.src]||'Archivo de audio'};
  }
  // Prepara la pista y las cuatro siguientes en paralelo al audio. Una
  // búsqueda de tiempos no lanza consultas web, ni siquiera para Subsonic.
  async function prepareCues(ids){
    if(!Array.isArray(ids)||closed)return;
    cueTask?.abort();
    const task=cueTask=new AbortController();
    const local=[];
    for(const id of new Set(ids.slice(0,5))){
      const e=entries.get(id);
      if(!e)continue;
      e.wantedCue=true;
      if(e.cue==null){
        const data=await read(e);
        if(task.signal.aborted)return;
        if(closed||entries.get(id)!==e)continue;
        // Una lectura desde la caché LRU no vuelve a pasar por remember.
        e.cue??=firstLyricMs(data.text,data.offset,e.track.duration,e.track);
      }
      sendCue(e);
      if(e.track.src==='local'&&!e.probed&&!e.meta?.removed&&!e.meta?.custom&&!e.meta?.timed)
        local.push(e);
    }
    // También con las descargas apagadas se pueden leer etiquetas y LRC
    // adyacentes. Nada de esto bloquea los tiempos disponibles en caché.
    for(const e of local){
      if(task.signal.aborted)return;
      if(closed||entries.get(e.id)!==e||e.meta?.timed||e.meta?.removed||e.meta?.custom||
         active?.e===e||manual?.e===e)continue;
      const rev=e.rev;
      try{
        const data=await read(e);
        if(task.signal.aborted)return;
        const own=await home(e,AbortSignal.any([task.signal,AbortSignal.timeout(6000)]));
        if(task.signal.aborted||e.rev!==rev||closed||entries.get(e.id)!==e||manual?.e===e)continue;
        e.probed=true;
        if(timed(own.text)){
          if(active?.e===e)active.ctrl.abort();
          const value={...own,offset:data.offset||0};
          record(e,value);report();
          emit('lyricChanged',packet(e,value));
        }
      }catch{ /* Conservar la estimación acústica si falla el archivo local. */ }
    }
  }
  async function resolve(job,online){
    const {e,ctrl}=job,signal=ctrl.signal;
    const current=await read(e);
    signal.throwIfAborted();
    if(!online&&(current.custom||current.removed||timed(current.text)))return packet(e,current);
    let result={},failed=false;
    if(!online){
      try{result=await home(e,signal);}catch{signal.throwIfAborted();failed=true;}
      // Guardar y mostrar el texto del archivo enseguida. Si carece de
      // tiempos, continuar buscando una edición sincronizada en segundo plano.
      if(result.text&&!timed(result.text)&&!current.text){
        const copy={...result,offset:current.offset};
        record(e,copy);
        emit('lyricChanged',packet(e,copy));
      }
    }
    if(!timed(result.text)){
      const found=await search(e.track,signal,web,!online&&!!(result.text||current.text));
      signal.throwIfAborted();
      if(found.text)result=found;
      if(found.retry)failed=true;
    }
    if(online&&!result.text)return packet(e,current,failed?'Alguna fuente no está disponible. Prueba más tarde.':'Sin coincidencia para esta edición.');
    if(!result.text&&current.text)result=current;
    const due=Date.now()+(failed?15*MINUTE:result.text?7*DAY:2*DAY);
    const data={...result,offset:current.offset||0,missing:!result.text&&!failed,due};
    signal.throwIfAborted();
    record(e,data);
    const value=packet(e,data,!result.text&&failed?'Volveremos a intentarlo más tarde.':'');
    emit('lyricChanged',value);
    return value;
  }
  async function pump(){
    if(closed||active||manual||mode==='off')return;
    if(!queue.size){
      phase='idle';report();return;
    }
    const rev=revision;
    const allow=await permitted();
    if(closed||active||manual||mode==='off'||rev!==revision)return;
    if(!allow){phase='wifi';report();wake(30000);return;}
    const id=queue.has(priorityId)?priorityId:queue.values().next().value;
    queue.delete(id);
    const e=entries.get(id);
    if(!eligible(e)){wake();return;}
    const job=active={e,ctrl:new AbortController()};
    phase='busy';report();
    let wait=300;
    try{await resolve(job,false);}
    catch{
      if(job.ctrl.signal.aborted){
        if(entries.get(id)===e)requeue(e);
      }else{
        phase='paused';wait=30000;
        if(entries.get(id)===e)queue.add(id);
      }
    }finally{
      if(active===job)active=null;
      if(phase==='busy')phase='idle';
      report();wake(wait);
    }
  }
  async function loadIndex(batch){
    if(!batch.length)return;
    loading++;report();
    try{
      if(!names)names=new Set(await fs.promises.readdir(folder));
      for(let i=0;i<batch.length&&!closed;i+=32){
        await Promise.all(batch.slice(i,i+32).map(async e=>{
          if(entries.get(e.id)!==e)return;
          if(!e.meta){
            if(names.has(e.filename))await read(e);
            else remember(e,{});
          }
          if(entries.get(e.id)===e)requeue(e);
        }));
        if(i===0)wake();
        if(i%512===0){report();await delay(2);}
      }
    }finally{loading--;report();wake();}
  }
  function setMode(value){
    if(!modes.has(value))throw new Error('Modo de descarga incorrecto.');
    const previous=mode;
    mode=value;
    try{savePrefs();}catch(e){mode=previous;throw e;}
    if(previous!==value){
      active?.ctrl.abort();
      revision++;phase='idle';
    }
    report();wake();
  }
  function setLibrary(tracks,value){
    if(closed)return;
    if(modes.has(value)&&value!==mode)setMode(value);
    const keep=new Set(),pending=[];
    for(const track of tracks){
      if(!track?.id||keep.has(track.id))continue;
      const id=track.id,old=entries.get(id);
      keep.add(id);
      const stamp=JSON.stringify([track.src,track.title,track.artist,track.album,track.duration]);
      if(old&&old.stamp===stamp){old.track=track;continue;}
      if(old){cancel(old);lru.delete(old);queue.delete(id);if(old.cue>=0)sendCue({id});}
      const filename=hash(id)+'.json';
      const e={track,stamp,id,filename,file:path.join(folder,filename),rev:0};
      entries.set(id,e);pending.push(e);
    }
    for(const [id,e] of entries){
      if(keep.has(id))continue;
      cancel(e);lru.delete(e);queue.delete(id);entries.delete(id);if(e.cue>=0)sendCue({id});
    }
    revision++;report();wake();
    return indexReady=loadIndex(pending).catch(()=>{phase='paused';report();});
  }
  function priority(id){
    if(closed||!entries.has(id))return;
    priorityId=id;
    const e=entries.get(id);
    if(!e.meta)read(e).then(()=>{if(entries.get(e.id)===e){requeue(e);wake();}}).catch(()=>{});
    if(active&&active.e!==e&&queue.has(id))active.ctrl.abort();
    wake();
  }
  const sweep=setInterval(()=>{
    if(closed||mode==='off')return;
    for(const e of entries.values())if(e!==active?.e)requeue(e);
    wake();
  },MINUTE);
  sweep.unref?.();
  function close(){
    closed=true;active?.ctrl.abort();manual?.ctrl.abort();cueTask?.abort();
    clearTimeout(timer);clearTimeout(reportTimer);clearInterval(sweep);
    queue.clear();lru.clear();entries.clear();
  }

  async function handle(action,p={}){
    if(closed)return;
    switch(action){
    case 'lyricCues':return prepareCues(p.ids);
    case 'lyricStatus':return status();
    case 'lyricMode':setMode(p.mode);return status();
    case 'lyricRetry':
      if(Date.now()-lastRetry>=5000){
        lastRetry=Date.now();
        for(const e of entries.values())if(eligible(e)&&e!==active?.e)queue.add(e.id);
        report();wake();
      }
      return status();
    }
    const e=entries.get(p?.id);
    if(!e)throw new Error('La canción ya no está en la biblioteca.');
    if(e.track.src==='demo'&&action==='lyricLookup')return packet(e,await read(e),'Es una pista instrumental.');
    if(['lyricForget','lyricSave','lyricPrefs'].includes(action))cancel(e);
    let data=await read(e);
    if(closed||entries.get(e.id)!==e)return;
    switch(action){
    case 'lyricGet':
      priority(e.id);
      if(!data.text&&!data.removed&&e.track.src!=='demo'&&(mode==='off'||(e.track.src==='local'&&mode==='wifi'))){
        const rev=e.rev;
        try{
          const own=await home(e,AbortSignal.timeout(12000));
          if(e.rev!==rev||entries.get(e.id)!==e)return packet(e,await read(e));
          if(own.text){data={...own,offset:data.offset||0};record(e,data);report();}
        }catch{}
      }
      return packet(e,data);
    case 'lyricOpen':{
      const link=p.kind==='song'?'song':'curator';
      const key=link==='song'?data.credit?.video:data.credit?.id;
      if(!key||!creditID.test(key))throw new Error('Este enlace ya no está disponible.');
      return require('electron').shell.openExternal('https://unison.betterlyrics.org/'+link+'/'+key);
    }
    case 'lyricPrefs':
      if(p.size!=null){
        size=bound(p.size,16,48);savePrefs();
      }
      if(p.offset!=null){
        data={...data,offset:bound(p.offset,-30000,30000)};record(e,data);savePrefs();wake();
      }
      return packet(e,data);
    case 'lyricSave':{
      const text=clean(p.text);
      if(!text)throw new Error('Elige una letra LRC o TXT válida de hasta 512 KiB.');
      data={text,source:'Mi letra',custom:true,offset:p.reset?0:data.offset||0,credit:data.credit};
      break;
    }
    case 'lyricForget':data={removed:true};break;
    case 'lyricLookup':{
      manual?.ctrl.abort();active?.ctrl.abort();
      const job=manual={e,ctrl:new AbortController()};
      report();
      try{return await resolve(job,true);}
      catch{
        if(job.ctrl.signal.aborted)return packet(e,await read(e));
        return packet(e,data,'No se pudo completar la búsqueda.');
      }finally{
        if(manual===job)manual=null;
        report();wake();
      }
    }
    default:throw new Error('Acción de letras desconocida.');
    }
    record(e,data);savePrefs();report();wake();
    return packet(e,data);
  }
  // Traducir no inicia una búsqueda ni cambia la copia abierta.
  async function localText(id){
    const e=entries.get(id);
    if(closed||!e)return '';
    const row=await read(e);
    return !closed&&entries.get(id)===e&&typeof row.text==='string'?row.text:'';
  }
  return {setLibrary,priority,close,handle,relink,localText,preferences:async()=>{await indexReady;return preferences()}};
}

module.exports={createLyrics,clean,search,pick,unison,ttml,webAccess,timed,firstLyricMs};
