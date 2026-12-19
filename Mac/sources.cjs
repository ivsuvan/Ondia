'use strict';
// Módulo del proceso principal. Solo publicTrack sale de aquí hacia el reproductor.
const fs = require('node:fs/promises');
const { constants } = require('node:fs');
const path = require('node:path');
const { Readable } = require('node:stream');
const { createHash, randomBytes } = require('node:crypto');
const { StreamCache } = require('./stream-cache.cjs');
const ahead = new StreamCache();

const MB = 1024 * 1024;
const MAX_ART = 8 * MB, MAX_LYRICS = MB / 2, MAX_SONGS = 100000;
const TYPES = new Map(Object.entries({
  mp4:'audio/mp4', caf:'audio/x-caf', mp3: 'audio/mpeg', mp2: 'audio/mpeg', m4a: 'audio/mp4', m4b: 'audio/mp4', alac: 'audio/mp4',
  aac: 'audio/aac', flac: 'audio/flac', wav: 'audio/wav', wave: 'audio/wav', aif: 'audio/aiff',
  aiff: 'audio/aiff', oga: 'audio/ogg', ogg: 'audio/ogg', opus: 'audio/ogg', webm: 'audio/webm',
  mka: 'audio/x-matroska', wma: 'audio/x-ms-wma', amr: 'audio/amr'
}));
const typeFor = file => TYPES.get(path.extname(file).toLowerCase().slice(1));
const hash = text => createHash('sha256').update(text).digest('hex').slice(0,32);
const clean = v => typeof v === 'string' ? v.normalize('NFC').replace(/[\x00-\x1f\x7f\s]+/gu,' ').trim().slice(0,400) : '';
const num = (v, max=2147483647) => Number.isFinite(+v) ? Math.min(max, Math.max(0,Math.round(+v))) : 0;
const arr = v => Array.isArray(v) ? v : v == null ? [] : [v];
const yes = v => v === true || v === 'true' || v === 1;
const check = signal => signal?.throwIfAborted();

class SourceError extends Error {
  constructor(message,code=-1) { super(message); this.code = code; }
}
function requireValue(test,message='El servidor ha enviado una biblioteca incompleta.') {
  if (!test) throw new SourceError(message);
}
function capacity(n) {
  requireValue(n <= MAX_SONGS,'La biblioteca supera el límite de 100.000 canciones por fuente.');
}
function publicTrack(t) {
  const stamp=t.src==='local' ? String(t.stamp||0)+'|'+(t.size||0) :
    /^[a-f0-9]{32}$/.test(t.revision||'') ? t.revision : t.size ? String(t.size) : '';
  return {
    id:t.id, src:t.src, ...(stamp ? {stamp} : {}), title:clean(t.title) || 'Sin título', artist:clean(t.artist) || 'Artista desconocido',
    album:clean(t.album), genre:/^<?unknown>?$/i.test(t.genre) ? '' : clean(t.genre),
    trackNumber:num(String(t.trackNumber ?? '').split('/')[0],99999),
    duration:num(t.duration), year:num(t.year,9999), bpm:num(t.bpm,999), art:!!t.art,
    kbps:num(t.kbps,100000),sampleRate:num(t.sampleRate,768000),channels:num(t.channels,64)
  };
}
// La revisión solo identifica la edición del audio dentro de su catálogo.
const revisionOf=row=>hash(JSON.stringify([row.size,row.modified,row.updated,row.etag,row.created,row.stamp]));

// Las rutas se conservan solo en el catálogo local. No se siguen enlaces encontrados
// dentro de carpetas. El acceso a un archivo auxiliar requiere que sea un vecino real.
const sortNames = new Intl.Collator('es',{numeric:true, sensitivity:'base'});
const fileKey = name => name.normalize('NFC').toLowerCase();
function neighbouring(folder, names, baseName) {
  const match = list => list.map(name=>names.get(fileKey(name))).find(Boolean);
  const cover = match([baseName,'cover','folder','front','portada','albumart']
    .flatMap(name=>['jpg','jpeg','png','webp'].map(ext=>name+'.'+ext)));
  const lyric = match([baseName+'.lrc',baseName+'.txt']);
  return {cover: cover && path.join(folder,cover), lyric: lyric && path.join(folder,lyric)};
}
async function regular(file) {
  const stat = await fs.lstat(file);
  requireValue(stat.isFile() && stat.size>0,'El archivo ya no está disponible.');
  return stat;
}
async function neighbourBytes(t,file,limit) {
  if (!file || path.dirname(file)!==path.dirname(t.path)) return null;
  try {
    const handle = await fs.open(file, constants.O_RDONLY | constants.O_NOFOLLOW | constants.O_NONBLOCK);
    try {
      const stat = await handle.stat();
      if (!stat.isFile() || stat.size<1 || stat.size>limit) return null;
      const buffer = Buffer.alloc(stat.size);
      const {bytesRead} = await handle.read(buffer,0,buffer.length,0);
      return buffer.subarray(0,bytesRead);
    } finally { await handle.close(); }
  } catch { return null; }
}
function picture(common) {
  const images = arr(common.picture);
  return images.find(image => /front/i.test(image.type)) || images[0];
}
function fromName(base) {
  const stem = base.replace(/^\d{1,3}(?:[. _-]+\s*)/,'') || base;
  const pair = /^(.+?)\s+[-–—]\s+(.+)$/.exec(stem);
  return {title:pair?.[2] || stem,artist:pair?.[1] || '',no:/^(\d{1,3})[. _-]+/.exec(base)?.[1]};
}
// CAF puede contener PCM, AAC o ALAC. Leemos las etiquetas y la duración sin cargar
// el audio en memoria. Para reproducirlo, el convertidor de macOS prepara PCM.
async function caf(file) {
  const fd=await fs.open(file,constants.O_RDONLY|constants.O_NOFOLLOW|constants.O_NONBLOCK);
  try {
    const stat=await fd.stat();
    const header=Buffer.alloc(52);
    requireValue(stat.isFile() && (await fd.read(header,0,52,0)).bytesRead===52 &&
      header.toString('ascii',0,4)==='caff' && header.readUInt16BE(4)===1 &&
      header.toString('ascii',8,12)==='desc' && header.readBigInt64BE(12)===32n);
    const rate=header.readDoubleBE(20), codec=header.toString('ascii',28,32);
    const bytes=header.readUInt32BE(36), frames=header.readUInt32BE(40);
    const tags=new Map();
    let position=52, samples=0, size=0;
    for (let i=0;i<256 && position+12<=stat.size;i++) {
      if ((await fd.read(header,0,12,position)).bytesRead!==12) break;
      const key=header.toString('ascii',0,4);
      position+=12;
      let length=Number(header.readBigInt64BE(4));
      if (length===-1 && key==='data') length=stat.size-position;
      if (length<0 || length>stat.size-position) break;
      if (key==='data') size=length-4;
      if (key==='pakt' && length>=24 && (await fd.read(header,0,16,position)).bytesRead===16)
        samples=Number(header.readBigInt64BE(8));
      if (key==='info' && length>4 && length<=MAX_LYRICS) {
        const buf=Buffer.alloc(length);
        await fd.read(buf,0,length,position);
        const parts=buf.toString('utf8',4).split('\0',4096);
        for (let j=0;j+1<parts.length;j+=2) tags.set(parts[j].toLowerCase(),parts[j+1]);
      }
      position+=length;
    }
    requireValue(size>0);
    const duration=(samples || (bytes?size/bytes*frames:0))/rate;
    const common=Object.fromEntries(['title','artist','album','genre','lyrics','year','bpm'].map(name=>[name,tags.get(name)]));
    common.track={no:tags.get('track number')||tags.get('track')};
    return {common,format:{codec,container:'CAF',duration},native:{}};
  } finally {await fd.close();}
}
async function localEntry(file, names, parseFile) {
  const stat = await regular(file);
  const stem = path.basename(file,path.extname(file));
  const alternative = fromName(stem);
  const side = neighbouring(path.dirname(file), names, stem);
  const {common,format} = await (typeFor(file)==='audio/x-caf' ? caf(file) : parseFile(file, {duration:true}));
  if (format.hasAudio===false) return null;
  if (!format.codec && !format.container && !format.duration) return null;
  const embedded = picture(common);
  const fields = publicTrack({
    id:'l'+hash(file),src:'local',title:clean(common.title)||alternative.title,
    artist:clean(common.artist)||clean(common.albumartist)||alternative.artist,album:common.album,
    genre:arr(common.genre).map(clean).filter(Boolean).join(' / '),
    trackNumber:common.track?.no || alternative.no, duration:format.duration*1000,
    kbps:format.bitrate/1000,sampleRate:format.sampleRate,channels:format.numberOfChannels,
    year:common.year, bpm:common.bpm, art:!!side.cover || (embedded?.data?.length <= MAX_ART)
  });
  return {...fields, path:file, size:stat.size, stamp:stat.mtimeMs, type:typeFor(file),
    codec:clean(format.codec),embedded:!!embedded, ...side};
}
async function scanLocal(paths,progress,signal) {
  requireValue(Array.isArray(paths),'Elige una carpeta o archivos de música.');
  check(signal);
  const {parseFile} = await import('music-metadata');
  const seen = new Set(), folders = new Set(), roots = [], tracks = [];
  let inaccessible=false;
  for (const raw of paths) {
    check(signal);
    try { roots.push(await fs.realpath(raw)); } catch { inaccessible=true; }
  }
  async function visit(place, single) {
    if (!single && folders.has(place)) return;
    if (!single) folders.add(place);
    check(signal);
    let entries;
    try {
      entries = await fs.readdir(place,{withFileTypes:true});
    } catch {
      inaccessible=true;
      if (!single) return;
      entries = []; // Un permiso de archivo no siempre permite enumerar toda su carpeta.
    }
    const names = new Map(), subdirs = [], songs = [];
    for (const entry of entries) {
      if (entry.name.startsWith('.') || entry.isSymbolicLink()) continue;
      if (entry.isFile()) {
        names.set(fileKey(entry.name),entry.name);
        if (!single && typeFor(entry.name)) songs.push(path.join(place,entry.name));
      } else if (!single && entry.isDirectory() && !/\.(?:app|photoslibrary|musiclibrary|bundle|framework|pkg)$/i.test(entry.name)) {
        subdirs.push(path.join(place,entry.name));
      }
    }
    if (single) for (const file of single) if (typeFor(file)) songs.push(file);
    songs.sort(sortNames.compare);
    for (let i=0; i<songs.length; i+=4) {
      check(signal);
      const results = await Promise.all(songs.slice(i,i+4).map(async file=>{
        if (seen.has(file)) return;
        seen.add(file);
        try { return await localEntry(file,names,parseFile); }
        catch { inaccessible=true; }
      }));
      check(signal);
      for (const track of results) if (track) {
        tracks.push(track);
        capacity(tracks.length);
        if (tracks.length===1 || tracks.length%20===0) progress?.(tracks.length);
      }
    }
    for (const child of subdirs.sort(sortNames.compare)) await visit(child);
  }
  // Una misma carpeta puede llegar desde el Finder como cientos de archivos sueltos.
  // Localizamos sus portadas y letras adyacentes con una sola lectura del directorio.
  const selected=new Map();
  for (const root of roots) {
    check(signal);
    let details;
    try {details=await fs.lstat(root);} catch {inaccessible=true;continue;}
    if (details.isDirectory()) await visit(root);
    else if (details.isFile()) {
      const dir=path.dirname(root);
      if (!selected.has(dir)) selected.set(dir,[]);
      selected.get(dir).push(root);
    }
  }
  for (const [dir,files] of selected) if (!folders.has(dir)) await visit(dir,files);
  check(signal);
  if (!tracks.length && inaccessible) throw new SourceError('No se pudieron leer las canciones. Revisa los permisos y el formato.');
  if (tracks.length!==1 && tracks.length%20) progress?.(tracks.length);
  return tracks;
}

// La conexión se valida al crearla y al recuperarla. Nunca se reenvían credenciales
// a URL incluidas en las fichas remotas, ni se siguen redirecciones HTTP.
function endpoint(raw,requested,mode) {
  const bad='Comprueba la URL y el puerto (1 a 65535). Usa una dirección sin parámetros ni claves.';
  const source=String(raw || '').trim();
  const explicit=String(requested ?? '').trim();
  let address;
  try {
    if (!source || source.length>1600 || /[?#\\\x00-\x20\x7f]|%(?:2f|5c)/i.test(source)) throw Error();
    const decoded = decodeURIComponent(source);
    if (/[\\\x00-\x1f\x7f]/.test(decoded) || /(?:^|\/)\.{1,2}(?:$|\/)/.test(decoded)) throw Error();
    const full=source.includes('://') ? source : 'https://'+source;
    if (!/^https?:\/\/[^/@]+(?:\/|$)/i.test(full) || /:(?:\/|$)/.test(full.split('://')[1].split('/')[0])) throw Error();
    address=new URL(full);
    if (address.username || address.password || address.port==='0') throw Error();
    if (explicit) {
      if (!/^\d{1,5}$/.test(explicit) || +explicit<1 || +explicit>65535) throw Error();
      address.port=explicit;
    }
  } catch { throw new SourceError(bad); }
  const http=address.protocol==='http:', h=address.hostname;
  const loop=['127.0.0.1','localhost','[::1]'].includes(h);
  const lan=/^(?:10\.|192\.168\.|172\.(?:1[6-9]|2\d|3[01])\.)/.test(h) && /^\d+(?:\.\d+){3}$/.test(h);
  requireValue(!http || loop || (lan && ['remote','token'].includes(mode)),
    'Usa HTTPS para las claves de Music y los servidores externos.');
  let pathname=address.pathname.replace(/\/+$/,'');
  if (mode!=='remote') pathname=pathname.replace(/\/rest(?:\/ping(?:\.view)?)?$/i,'');
  const base=address.origin+pathname;
  return {base, url:address.protocol+'//'+h+pathname, port:address.port || (http?'80':'443')};
}
// El acceso a Music utiliza la misma URL validada que el formulario.
// Nunca recibe el usuario ni la clave para abrir la página en el navegador.
function musicPage(raw) {
  const {base}=endpoint(raw?.url,raw?.port,'key');
  requireValue(/\/apps\/music\/subsonic$/i.test(new URL(base).pathname),'Indica la URL de Subsonic de tu instalación de Music.');
  return base.slice(0,-'subsonic'.length);
}
function credentials(value,label,max=2048,trim=true) {
  const s=typeof value==='string' ? (trim ? value.trim() : value) : '';
  requireValue(s.trim() && s.length<=max && !/[\x00-\x1f\x7f]/.test(s),'Revisa '+label+'.');
  return s;
}
function subConfig(raw) {
  requireValue(raw && typeof raw==='object','Vuelve a configurar Subsonic.');
  const mode=raw?.mode || 'key';
  requireValue(['key','music','token'].includes(mode),'Elige cómo acceder a Subsonic.');
  const {base,url,port}=endpoint(raw.url,raw.port,mode);
  const secret=credentials(raw.secret,mode==='token'?'la contraseña':'la clave de Music',2048,mode!=='token');
  const user=mode==='key' ? '' : credentials(raw.user,'el usuario',512);
  const account=mode==='key' ? clean(raw.account) : user;
  const scope=hash(base+'\n'+(account?'user\n'+account:'key\n'+secret));
  return {url,port,mode,user,secret,account,scope};
}
function remoteConfig(raw) {
  requireValue(raw && typeof raw==='object','Vuelve a configurar el servidor de Ondia.');
  const {base} = endpoint(raw.url,raw.port,'remote');
  const token=credentials(raw.token,'el código del servidor de Ondia');
  requireValue(/^[\x21-\x7e]+$/.test(token),'Comprueba el código del servidor de Ondia.');
  return {url:base,token,scope:hash(base),ai:!!raw.ai};
}
function failure(code) {
  let message='Error del servidor ('+code+').';
  if ([40,44,401,403].includes(code)) message='Acceso rechazado. Revisa la clave o los datos de tu cuenta.';
  else if (code===41) message='Tu servidor requiere una clave de Music. Cambia el método de acceso.';
  else if ([10,42,43].includes(code)) message='Revisa el método de acceso y los datos de Subsonic.';
  else if ([20,30].includes(code)) message='El servidor utiliza una versión de Subsonic incompatible.';
  else if (code===50) message='La cuenta no tiene permiso para esta operación.';
  else if (code===404 || code===405) message='No se encontró el servicio. Comprueba la ruta completa.';
  else if (code===429) message='El servidor ha recibido demasiadas peticiones. Prueba dentro de unos minutos.';
  else if (code>=300 && code<400) message='Introduce la URL final del servidor. Ondia evita redirigir las claves.';
  return new SourceError(message,code);
}
function transport(e,signal) {
  check(signal);
  if (e instanceof SourceError) return e;
  return new SourceError(e?.name==='TimeoutError'?'El servidor ha tardado demasiado en responder.':'No se pudo leer el servidor. Revisa la dirección, la conexión y el certificado.');
}
function stopBody(response) { response?.body?.cancel().catch(()=>{}); }
const deadlines=new WeakMap();
async function request(config, op, params, signal, range, streaming=false) {
  check(signal);
  const headers={'Accept-Encoding':'identity','User-Agent':'Ondia/1.1 (macOS)'};
  const timer=new AbortController();
  const timeout=setTimeout(()=>timer.abort(new DOMException('Tiempo agotado','TimeoutError')),30000);
  timeout.unref?.();
  const options={headers,redirect:'manual',signal:signal ? AbortSignal.any([signal,timer.signal]) : timer.signal};
  if (range) headers.Range=range;
  let url;
  try {
    if (config.mode) {
      const base=endpoint(config.url,config.port,config.mode).base;
      url=base+'/rest/'+op+'.view';
      const form=new URLSearchParams({v:'1.16.1',c:'Ondia',f:'json',...params});
      if (config.mode==='key') form.set('apiKey',config.secret);
      else {
        form.set('u',config.user);
        if (config.mode==='music') form.set('p','enc:'+Buffer.from(config.secret).toString('hex'));
        else {
          const salt=randomBytes(16).toString('hex');
          form.set('s',salt);
          form.set('t',createHash('md5').update(config.secret+salt).digest('hex'));
        }
      }
      if (config.mode==='token') url+='?'+form;
      else { options.method='POST'; options.body=form; }
    } else {
      headers.Authorization='Bearer '+config.token;
      url=config.url+'/v1/'+op;
    }
    const response=await fetch(url,options);
    if (response.status!==200 && !(streaming && response.status===206)) {
      stopBody(response);
      throw failure(response.status);
    }
    if (streaming) clearTimeout(timeout);
    else deadlines.set(response,timeout);
    return response;
  } catch (e) {clearTimeout(timeout);throw transport(e,signal);}
}
async function bounded(response,limit,signal) {
  const message='La respuesta supera el tamaño admitido.';
  try {
    if (+response.headers.get('content-length') > limit) {stopBody(response);throw new SourceError(message);}
    const chunks=[];
    let size=0;
    for await (const chunk of response.body) {
      check(signal);
      size+=chunk.byteLength;
      requireValue(size<=limit,message);
      chunks.push(chunk);
    }
    return Buffer.concat(chunks,size);
  } catch (e) {throw transport(e,signal);}
  finally {clearTimeout(deadlines.get(response));deadlines.delete(response);}
}
async function json(config,op,params,signal) {
  const response=await request(config,op,params,signal);
  const bytes=await bounded(response,(config.mode ? 8 : 32)*MB,signal);
  let data;
  try {data=JSON.parse(bytes.toString('utf8').replace(/^\uFEFF/,''));}
  catch {throw new SourceError('El servidor no ha devuelto el catálogo esperado. Revisa la URL.');}
  if (!config.mode) return data;
  const result=data?.['subsonic-response'];
  requireValue(result && typeof result.status==='string','La respuesta no corresponde a Subsonic. Revisa la URL.');
  if (result.status!=='ok') throw failure(Number(result.error?.code) || 0);
  return result;
}
const unavailable = error => [0,10,20,30,50,70,404,405,501].includes(error.code);
function identifier(row,required=true) {
  const value=row?.id;
  const id=typeof value==='string' || typeof value==='number' ? String(value) : '';
  requireValue((!required || id.trim()) && !/[\x00-\x1f\x7f]/.test(id) && id.length<=1024,'Identificador de canción no válido.');
  return id;
}
function notify(progress) {
  let last=0;
  return (n,force=false)=>{
    if (n>last && (n===1 || n-last>=100 || force)) {last=n;progress?.(n);}
  };
}

async function scanSub(raw,progress,signal) {
  check(signal);
  let config=subConfig({...raw,account:''});
  const call=(op,params={})=>json(config,op,params,signal);
  await call('ping');
  if (config.mode==='key') {
    try {const info=(await call('tokenInfo')).tokenInfo; config=subConfig({...config,account:info?.username});}
    catch (e) {if (!unavailable(e)) throw e;}
  }
  const tracks=new Map(), report=notify(progress);
  function add(row,album) {
    check(signal);
    const subId=identifier(row);
    if (yes(row.isDir) || yes(row.isVideo) || ['video','podcast'].includes(row.type) || tracks.has(subId)) return;
    const label=(r,name)=>clean(r?.[name]) || clean(r?.[name+'s']?.[0]?.name);
    const cover=identifier({id:row.coverArt || album?.coverArt},false);
    const id='s'+hash(config.scope+'\n'+subId);
    const fields=publicTrack({
      id,src:'subsonic',title:row.title,artist:label(row,'artist')||label(album,'artist'),
      album:row.album||album?.name,trackNumber:row.track,year:row.year||album?.year,
      bpm:row.bpm,genre:label(row,'genre')||label(album,'genre'),
      duration:row.duration*1000,art:!!cover,kbps:row.bitRate,sampleRate:row.samplingRate,channels:row.channelCount
    });
    const suffix=clean(row.suffix).toLowerCase();
    tracks.set(subId,{...fields,scope:config.scope,subId,cover,revision:revisionOf(row),size:num(row.size,Number.MAX_SAFE_INTEGER),
      type:TYPES.get(suffix) || audioType(row.contentType),suffix:TYPES.has(suffix)?suffix:''});
    capacity(tracks.size);
    report(tracks.size);
  }
  async function pages(search,query) {
    const group=search?'searchResult3':'albumList2';
    const seen=new Set();
    let offset=0;
    for (;;) {
      check(signal);
      let result;
      try {
        result=search ? await call('search3',{query,artistCount:0,albumCount:0,songCount:250,songOffset:offset})
                      : await call('getAlbumList2',{type:'alphabeticalByName',size:250,offset});
      } catch (e) {
        if (!offset && unavailable(e)) return;
        throw e;
      }
      if (!offset && !(group in result)) return;
      const body=result[group];
      requireValue(group in result && (body==null || typeof body==='object') && (!Array.isArray(body) || !body.length));
      const rows=arr(body?.[search?'song':'album']);
      if (!rows.length) return;
      const before=seen.size;
      for (const row of rows) {
        const id=identifier(row);
        if (seen.has(id)) continue;
        seen.add(id);
        if (search) add(row);
        else {
          const album=(await call('getAlbum',{id})).album;
          const songs=arr(album?.song);
          requireValue(album && songs.length>=Math.max(num(row.songCount),num(album.songCount))
            && (songs.length || 'songCount' in album),'El servidor ha devuelto un álbum incompleto.');
          for (const song of songs) add(song,album);
        }
      }
      requireValue(seen.size!==before,'Subsonic repitió una página. Se conserva la biblioteca anterior.');
      // Algunos servidores devuelven menos canciones de las pedidas incluso en páginas intermedias.
      offset+=rows.length;
      capacity(offset);
      report(tracks.size,true);
    }
  }
  await pages(true,'');
  if (!tracks.size) await pages(true,'*');
  if (!tracks.size) await pages(false);
  if (!tracks.size) {
    const {indexes}=await call('getIndexes');
    const dirs=new Set();
    function enqueue(rows,directory=false) {
      for (const row of arr(rows)) {
        if (directory || yes(row?.isDir)) {dirs.add(identifier(row));capacity(dirs.size);}
        else add(row);
      }
    }
    for (const index of arr(indexes?.index)) enqueue(index?.artist,true);
    enqueue(indexes?.shortcut,true);
    enqueue(indexes?.child);
    for (const id of dirs) {
      const {directory}=await call('getMusicDirectory',{id});
      requireValue(directory);
      enqueue(directory.child);
    }
  }
  check(signal);
  requireValue(tracks.size,'Subsonic no ha devuelto canciones. Comprueba los permisos y la indexación en Music.');
  report(tracks.size,true);
  check(signal);
  return {tracks:[...tracks.values()],config};
}
async function scanRemote(raw,progress,signal) {
  check(signal);
  const config=remoteConfig(raw);
  const library=await json(config,'library',null,signal);
  requireValue(Array.isArray(library?.tracks),'El servidor no ha devuelto una biblioteca de Ondia.');
  capacity(library.tracks.length);
  config.ai=!!library.ai;
  const report=notify(progress), tracks=new Map();
  for (const row of library.tracks) {
    check(signal);
    const key=identifier(row);
    requireValue(/^[\w-]{1,128}$/.test(key),'El servidor no reconoce el identificador de una canción.');
    const cover=!!row.cover, hasLyrics=row.lyrics==='/v1/lyrics/'+key;
    const revision=revisionOf(row);
    const fields=publicTrack({...row,revision,id:'r'+config.scope+'_'+key,src:'remote',art:cover});
    tracks.set(key,{...fields,scope:config.scope,key,cover,hasLyrics,revision});
    report(tracks.size);
  }
  report(tracks.size,true);
  check(signal);
  return {tracks:[...tracks.values()],config};
}
function verified(t,raw) {
  const sub=t.src==='subsonic';
  const config=sub ? subConfig(raw) : remoteConfig(raw);
  const ok=sub ? t.subId && t.id==='s'+hash(config.scope+'\n'+t.subId)
               : t.src==='remote' && /^[\w-]{1,128}$/.test(t.key) && t.id==='r'+config.scope+'_'+t.key;
  requireValue(ok && config.scope===t.scope,'Esta canción pertenece a otra conexión.');
  return config;
}

// Solo se propagan cabeceras multimedia, nunca cookies, credenciales ni destinos remotos.
const safeHeaders={
  'Cache-Control':'private, no-store', 'X-Content-Type-Options':'nosniff',
  'Content-Security-Policy':"default-src 'none'; sandbox"
};
const errorResponse=(code=404,headers={})=>new Response(null,{status:code,headers:{...safeHeaders,...headers}});
function audioType(raw) {
  const mime=String(raw || '').split(';')[0].trim().toLowerCase();
  if (mime==='application/ogg') return 'audio/ogg';
  if (mime==='video/mp4') return 'audio/mp4';
  if (mime==='video/webm') return 'audio/webm';
  return /^audio\/[\w.+-]+$/.test(mime) ? mime : '';
}
function parseRange(value) {
  if (!value) return null;
  const m=/^bytes=(\d*)-(\d*)$/i.exec(value.trim());
  if (!m || !m[1]&&!m[2]) throw failure(416);
  const start=m[1]==='' ? null : Number(m[1]), end=m[2]==='' ? null : Number(m[2]);
  if ((start!=null && !Number.isSafeInteger(start)) || (end!=null && !Number.isSafeInteger(end))
      || (start!=null && end!=null && end<start) || (start==null && !end)) throw failure(416);
  return {start,end,header:'bytes='+m[1]+'-'+m[2]};
}
function slice(range,size) {
  const first=range?.start ?? (range ? Math.max(0,size-range.end) : 0);
  const last=range?.start!=null && range.end!=null ? Math.min(size-1,range.end) : size-1;
  return {first,last,bytes:last-first+1};
}
function rangeFail(size) {return errorResponse(416,size?{'Content-Range':'bytes */'+size}:{});}
function info(type,range,chunk,total) {
  const headers={...safeHeaders,'Accept-Ranges':'bytes','Content-Type':type};
  if (chunk) {
    headers['Content-Length']=String(chunk.bytes);
    if (range) headers['Content-Range']=`bytes ${chunk.first}-${chunk.last}/${total ?? '*'}`;
  } else headers['Accept-Ranges']='none';
  return {status:range && chunk?206:200,headers};
}
function privateFile(t) {
  if (/^d[1-3]$/.test(t.id) && t.path===path.join(__dirname,'ui','demo',t.id.slice(1)+'.mp3')) return;
  requireValue(path.isAbsolute(t.path) && t.id==='l'+hash(t.path) && typeFor(t.path),'Archivo no disponible.');
}
async function localStream(file,type,range,head,signal) {
  const handle=await fs.open(file,constants.O_RDONLY|constants.O_NOFOLLOW|constants.O_NONBLOCK);
  let inUse=false;
  try {
    const stat=await handle.stat();
    if (!stat.isFile() || !stat.size) return errorResponse();
    const chunk=slice(range,stat.size);
    if (chunk.bytes<=0) return rangeFail(stat.size);
    const options=info(type,range,chunk,stat.size);
    if (head) return new Response(null,options);
    check(signal);
    const body=handle.createReadStream({start:chunk.first,end:chunk.last,autoClose:true,signal});
    inUse=true;
    return new Response(Readable.toWeb(body,{strategy:{highWaterMark:262144,size:chunk=>chunk.byteLength}}),options);
  } finally {if (!inUse) await handle.close();}
}
function segment(stream,skip,remaining) {
  // Si el servidor devuelve 200 pese a Range, descartamos únicamente el prefijo.
  // El resto fluye bajo demanda, sin acumular archivos completos en el proceso principal.
  const reader=stream.getReader();
  const cancel=()=>reader.cancel().catch(()=>{});
  return new ReadableStream({
    async pull(controller) {
      try {
        for (;;) {
          const {done,value}=await reader.read();
          if (done) {
            if (remaining>0 && Number.isFinite(remaining)) throw Error();
            controller.close();return;
          }
          if (value.byteLength<=skip) {skip-=value.byteLength;continue;}
          const piece=value.subarray(skip,Math.min(value.length,skip+remaining));
          skip=0;
          controller.enqueue(piece);
          remaining-=piece.length;
          if (!remaining) {controller.close();void cancel();}
          return;
        }
      } catch { controller.error(new Error('Se interrumpió la transmisión.')); void cancel(); }
    },
    cancel
  });
}
async function remoteAudio(t,config,range,signal) {
  return t.src==='subsonic'
    ? request(config,'stream',{id:t.subId,format:'raw'},signal,range?.header,true)
    : request(config,'audio/'+t.key,null,signal,range?.header,true);
}
function getMime(response,t) {
  const type=response.headers.get('content-type')?.split(';')[0].toLowerCase().trim() || '';
  if (!type || type==='application/octet-stream' || type==='binary/octet-stream')
    return audioType(t.type) || 'audio/mpeg';
  const mime=audioType(type);
  requireValue(mime,'No se ha recibido audio del servidor.');
  return mime;
}
// Los identificadores de catálogo se conservan al renovar una clave. Una
// transferencia, una conversión o una portada jamás se heredan entre claves.
const scopeFor=config=>hash(JSON.stringify([config.scope,config.mode,config.user,config.secret||config.token]));
const cacheKey=(t,config)=>hash(JSON.stringify([scopeFor(config),t.id,t.size,t.duration,t.revision]));
function precache({active,ids,streamCache},library,getConfig,notify) {
  const count=streamCache===3||streamCache===4?streamCache:0;
  const entry=id=>{
    const t=library.get(id);
    if(!t || (t.src!=='subsonic' && t.src!=='remote'))return null;
    try{
      const config=verified(t,getConfig(t));
      return {key:cacheKey(t,config),src:t.src,size:t.size,
        async fetch(signal) {
          const response=await remoteAudio(t,config,null,signal);
          try{return {response,mime:getMime(response,t)};}
          catch(error){stopBody(response);throw error;}
        }
      };
    }catch{return null;}
  };
  const tracks=Array.isArray(ids)?ids.slice(0,count).map(entry).filter(Boolean):[];
  return ahead.plan(count?entry(active)?.key:null,tracks,notify,!!count);
}
function clearStreaming(source){
  ahead.clear(source);
  if(source)for(const job of transcodes.values())if(job.src===source)dispose(job);
}
const readAhead=(t,config,range,head,signal)=>
  ahead.read(cacheKey(t,config),range,head,signal,{slice,info,rangeFail});
// Hay servidores que ignoran Range y además envían el original por fragmentos
// sin Content-Length. Un salto explícito solo retiene la ventana pedida, incluso
// si el decodificador necesita el índice del final de un M4A.
async function unknownRange(response,mime,range,head,signal) {
  const suffix=range.start===null;
  const capacity=Math.min(4*MB,suffix ? range.end : range.end==null ? Infinity : range.end-range.start+1);
  const buffer=Buffer.allocUnsafe(capacity);
  let total=0,written=0,ended=true;
  const first=range.start || 0;
  for await (const chunk of response.body) {
    check(signal);
    if (suffix) {
      // Búfer circular con los últimos N bytes. Si se pide más de lo que cabe,
      // la respuesta 200 convencional es la única que no simula un tamaño falso.
      const bytes=chunk.subarray(Math.max(0,chunk.length-capacity));
      const at=(total+chunk.length-bytes.length)%capacity;
      const n=Math.min(capacity-at,bytes.length);
      buffer.set(bytes.subarray(0,n),at);
      if (n<bytes.length) buffer.set(bytes.subarray(n),0);
      written=Math.min(capacity,written+bytes.length);
    } else if (total+chunk.length>first) {
      const start=Math.max(0,first-total);
      const n=Math.min(chunk.length-start,capacity-written);
      buffer.set(chunk.subarray(start,start+n),written);
      written+=n;
      if (written===capacity) {ended=false;break;}
    }
    total+=chunk.length;
  }
  if (!written) return rangeFail(total);
  const start=suffix ? total-written : first;
  const options=info(mime,range,{first:start,last:start+written-1,bytes:written},ended?total:null);
  let data=buffer.subarray(0,written);
  if (suffix && total>capacity) {
    const split=total%capacity;
    data=Buffer.concat([data.subarray(split),data.subarray(0,split)]);
  }
  return new Response(head ? null : data,options);
}
async function remoteStream(t,config,range,head,signal,edge=false) {
  // El análisis opcional jamás recorre un fichero para llegar a su final.
  // Para reproducir se conserva el comportamiento habitual con servidores 200.
  if(edge && (range?.start==null || range.end==null || range.end-range.start>=3*MB))return rangeFail(t.size);
  const cached=await readAhead(t,config,range,head,signal);
  if(cached)return cached;
  const response=await remoteAudio(t,config,range,signal);
  let inUse=false;
  try {
    if(edge && response.status!==206)return rangeFail(t.size);
    const h=response.headers;
    const mime=getMime(response,t);
    requireValue(!h.get('content-encoding') || h.get('content-encoding')==='identity');
    const length=Number(h.get('content-length')) || 0;
    let size=length || t.size || 0;
    let chunk=size ? slice(range,size) : null, skip=chunk?.first||0;
    if (response.status===206) {
      const match=/^bytes +(\d+)-(\d+)\/(\d+|\*)$/i.exec(h.get('content-range') || '');
      requireValue(match);
      const first=Number(match[1]), last=Number(match[2]);
      size=match[3]==='*' ? t.size || null : Number(match[3]);
      requireValue(last>=first && (!length || length===last-first+1) && (!size || last<size));
      const expected=size ? slice(range,size) : null;
      requireValue(first===(expected?.first ?? range?.start ?? 0) && (!expected || last<=expected.last));
      chunk={first,last,bytes:last-first+1};
      skip=0;
    }
    if (!chunk && range && (range.start!==0 || range.end!=null) && (range.start!=null || range.end<=4*MB)) {
      return await unknownRange(response,mime,range,head,signal);
    }
    if (chunk && chunk.bytes<=0) return rangeFail(size);
    const options=info(mime,range||response.status===206,chunk,size);
    if (head) return new Response(null,options);
    check(signal);
    const body=segment(response.body,skip,chunk?.bytes??Infinity);
    inUse=true;
    return new Response(body,options);
  } finally {if (!inUse) stopBody(response);}
}


// Segundo intento para códecs que Chromium no lee. afconvert solo se ejecuta en macOS.
// La caché reside en una carpeta privada aleatoria. WAV acotado y máximo dos conversiones.
const {execFile}=require('node:child_process');
const os=require('node:os');
const {mkdtempSync,rmSync}=require('node:fs');
const transcodes=new Map();
const MAX_INPUT=160*MB, MAX_WAV=512*MB;
let tempRoot='';
function dispose(job) {
  if (transcodes.get(job.key)===job) transcodes.delete(job.key);
  clearTimeout(job.expire);
  job.abort.abort();
  for (const file of [job.input,job.output]) if (file) fs.unlink(file).catch(()=>{});
}
function expire(job) {
  clearTimeout(job.expire);
  job.expire=setTimeout(()=>dispose(job),600000);
  job.expire.unref?.();
}
async function temporaryAudio(track,config,job) {
  const signal=AbortSignal.any([job.abort.signal,AbortSignal.timeout(120000)]);
  const response=await readAhead(track,config,null,false,signal)||await remoteAudio(track,config,null,signal);
  let file;
  try {
    const mime=getMime(response,track);
    requireValue(response.status===200 || /^bytes 0-(\d+)\/\d+$/.test(response.headers.get('content-range') || ''));
    requireValue(+response.headers.get('content-length')<=MAX_INPUT);
    const ext=(TYPES.has(track.suffix)?track.suffix:null) || [...TYPES].find(pair=>pair[1]===mime)?.[0] || 'audio';
    job.input=job.output+'.'+(TYPES.has(ext)?ext:'audio');
    file=await fs.open(job.input,'wx',0o600);
    let total=0;
    for await (const chunk of response.body) {
      check(signal);
      total+=chunk.byteLength;
      requireValue(total<=MAX_INPUT);
      await file.writeFile(chunk);
    }
    requireValue(total>0 && (response.status===200 || response.headers.get('content-range')===`bytes 0-${total-1}/${total}`));
    return job.input;
  } finally {stopBody(response);await file?.close();}
}
async function transcode(track,config,job) {
  const signal=job.abort.signal;
  try {
    const disk=await fs.statfs(tempRoot);
    requireValue(disk.bsize*disk.bavail>MAX_WAV+MAX_INPUT+64*MB,'No hay suficiente espacio para convertir el audio.');
    check(signal);
    const source=track.src==='local' ? track.path : await temporaryAudio(track,config,job);
    check(signal);
    await new Promise((resolve,reject)=>{
      const child=execFile('/usr/bin/afconvert',['-f','WAVE','-d','LEI16@44100','-c','2',source,job.output],
        {signal,timeout:120000,maxBuffer:16384}, err=>{
          clearInterval(watch);
          if (err) reject(new SourceError('macOS no pudo leer este formato de audio.'));
          else resolve();
        });
      const watch=setInterval(async ()=>{
        const stat=await fs.stat(job.output).catch(()=>null);
        if (stat?.size>MAX_WAV) child.kill();
      },200);
      watch.unref?.();
    });
    check(signal);
    const stat=await regular(job.output);
    requireValue(stat.size<=MAX_WAV && stat.size>44);
    job.ready=true;
    expire(job);
    return job.output;
  } catch(e) {dispose(job);throw e;}
  finally {if (job.input) await fs.unlink(job.input).catch(()=>{});}
}
async function pcm(t,config,signal) {
  check(signal);
  const local=t.src==='local';
  const stamp=local ? (await regular(t.path)).mtimeMs : t.size || 0;
  check(signal);
  const key=local?t.id+'-'+stamp:cacheKey(t,config);
  let job=transcodes.get(key);
  if (!job) {
    requireValue(process.platform==='darwin' && num(t.duration)*176.4<MAX_WAV);
    if (transcodes.size>=2) {
      const oldest=[...transcodes.values()].find(old=>old.ready);
      requireValue(oldest,'Espera a que termine la conversión.');
      dispose(oldest);
    }
    if (!tempRoot) tempRoot=mkdtempSync(path.join(os.tmpdir(),'Ondia-'));
    const output=path.join(tempRoot,randomBytes(16).toString('hex')+'.wav');
    job={key,src:t.src,output,abort:new AbortController(),ready:false,waiters:0};
    transcodes.set(key,job);
    job.promise=transcode(t,config,job);
  }
  job.waiters++;
  const leave=()=>{if (--job.waiters===0 && !job.ready) dispose(job);};
  signal?.addEventListener('abort',leave,{once:true});
  try {
    const result=await job.promise;
    check(signal);
    expire(job);
    return result;
  } finally {
    signal?.removeEventListener('abort',leave);
    if (!signal?.aborted) leave();
  }
}
async function media(t,raw,req,force=false) {
  try {
    const head=req?.method==='HEAD', signal=req?.signal;
    if (req?.method && !head && req.method!=='GET') return errorResponse(405);
    check(signal);
    const range=parseRange(req?.headers.get('range'));
    const local=t.src==='local';
    const config=local ? null : verified(t,raw);
    if (local) privateFile(t);
    if (force || (local && process.platform==='darwin' && (/\.aiff?$|\.(?:alac|caf)$/i.test(t.path) || /\balac\b|apple lossless/i.test(t.codec)))) {
      return await localStream(await pcm(t,config,signal),'audio/wav',range,head,signal);
    }
    return local ? await localStream(t.path,typeFor(t.path),range,head,signal)
                 : await remoteStream(t,config,range,head,signal,
                   !!req?.url && new URL(req.url).searchParams.get('beats')==='1');
  } catch (e) {
    if (e.code===416) return rangeFail(t?.size);
    return errorResponse(req?.signal?.aborted?499:e.code==='ENOENT'?404:502);
  }
}

// Caché LRU solo en memoria. Nunca se sirven SVG ni HTML en el origen de la interfaz.
const posters=new Map(), drawing=new Map(), posterQueue=[];
let posterBytes=0, decoding=0;
async function loadPoster(t,config) {
  if (decoding>=4) await new Promise(resolve=>posterQueue.push(resolve));
  else decoding++;
  try {return await poster(t,config);}
  finally {
    const next=posterQueue.shift();
    if (next) next();
    else decoding--;
  }
}
function imageType(b) {
  if (!b || b.length<12 || b.length>MAX_ART) return '';
  if (b[0]===255 && b[1]===216 && b[2]===255) return 'image/jpeg';
  if (b.readUInt32BE(0)===0x89504e47 && b.readUInt32BE(4)===0x0d0a1a0a) return 'image/png';
  if (b.toString('ascii',0,4)==='RIFF' && b.toString('ascii',8,12)==='WEBP') return 'image/webp';
  if (/^GIF8[79]a$/.test(b.toString('ascii',0,6))) return 'image/gif';
  return '';
}
async function poster(t,config) {
  if (t.src==='local') {
    if (t.embedded) {
      try {
        await regular(t.path);
        const {parseFile}=await import('music-metadata');
        const image=picture((await parseFile(t.path)).common);
        if (image?.data?.length<=MAX_ART) {
          const bytes=Buffer.from(image.data);
          if (imageType(bytes)) return bytes;
        }
      } catch { /* Probar la carátula de la carpeta. */ }
    }
    return neighbourBytes(t,t.cover,MAX_ART);
  }
  if (config.mode) {
    const get=async size=>bounded(await request(config,'getCoverArt',{id:t.cover,size}),MAX_ART);
    try {return await get(768);}
    catch (e) {if (e.code!==-1) throw e; return get(320);}
  }
  return bounded(await request(config,'cover/'+t.key,null),MAX_ART);
}
async function art(t,raw) {
  if (!t?.art) return errorResponse();
  try {
    const local=t.src==='local';
    const config=local?null:verified(t,raw);
    if (local) privateFile(t);
    const key=local ? t.id+'-'+t.stamp : scopeFor(config)+'\n'+(t.subId?t.cover:t.key);
    let entry=posters.get(key);
    if (entry && entry.until<=Date.now()) {
      posterBytes-=entry.bytes.length;
      posters.delete(key);
      entry=null;
    }
    if (entry) {posters.delete(key);posters.set(key,entry);}
    else {
      if (!drawing.has(key)) {
        const task=loadPoster(t,config).then(bytes=>{
          const type=imageType(bytes);
          if (!type) return null;
          const item={bytes,type,until:Date.now()+30*60000};
          posters.set(key,item);posterBytes+=bytes.length;
          while(posterBytes>48*MB || posters.size>1024) {
            const id=posters.keys().next().value;
            posterBytes-=posters.get(id).bytes.length;
            posters.delete(id);
          }
          return item;
        }).finally(()=>drawing.delete(key));
        drawing.set(key,task);
      }
      entry=await drawing.get(key);
    }
    if (!entry) return errorResponse();
    return new Response(entry.bytes,{headers:{...safeHeaders,'Content-Type':entry.type,
      'Content-Length':String(entry.bytes.length)}});
  } catch {return errorResponse();}
}
function close() {
  clearStreaming();
  for (const job of transcodes.values()) dispose(job);
  if (tempRoot) {try {rmSync(tempRoot,{force:true,recursive:true});} catch {} tempRoot='';}
  posters.clear();posterBytes=0;missing.clear();
}


const rawText=v=>typeof v==='string' ? v : '';
function lyricText(value) {
  const text=rawText(value).replace(/^\uFEFF/,'').replace(/\r\n?/g,'\n').trim();
  return !text.includes('\0') && Buffer.byteLength(text)<=MAX_LYRICS && !/^<(?:!doctype|html|head|body|script)\b/i.test(text)
    && !/^\[source:Unison\|/i.test(text) ? text : '';
}
function decodeLyrics(data) {
  if (!data?.length) return '';
  const bom=data.length>1 ? data.readUInt16BE() : 0;
  try {
    const encoding=bom===0xfffe?'utf-16le':bom===0xfeff?'utf-16be':'utf-8';
    return lyricText(new TextDecoder(encoding,{fatal:true}).decode(data));
  } catch {return lyricText(new TextDecoder('windows-1252').decode(data));}
}
function stamp(ms) {
  const pad=n=>String(n).padStart(2,'0');
  return pad(Math.floor(ms/60000))+':'+pad(Math.floor(ms%60000/1000))+'.'+String(ms%1000).padStart(3,'0');
}
function validTime(value) {
  return value!==null && value!=='' && Number.isInteger(+value) && +value>=0 && +value<=86400000;
}
function enhanced(start,text,row) {
  if (!row || row.value!==text || !Array.isArray(row.cue) || row.cue.length>512) return text;
  const bytes=Buffer.from(text);
  let result='',next=0;
  for (const cue of row.cue) {
    const first=+cue?.byteStart, last=+cue?.byteEnd, ms=+cue?.start;
    if (!Number.isInteger(first)||!Number.isInteger(last)||first<next||last<first||last>=bytes.length||ms<start||!validTime(ms)) return text;
    const word=bytes.toString('utf8',first,last+1);
    if (word.includes('\ufffd') || word!==cue.value) return text;
    result+=bytes.toString('utf8',next,first)+'<'+stamp(ms)+'>'+word;
    start=ms;next=last+1;
  }
  return result+bytes.toString('utf8',next);
}
function structured(list) {
  let best='',score=-1;
  for (const v of arr(list).slice(0,64)) {
    const lines=arr(v?.line);
    if (!lines.length || lines.length>5000 || !lines.some(l=>clean(l?.value))) continue;
    const synced=yes(v.synced) && lines.every(l=>!clean(l?.value) || validTime(l.start));
    const cues=new Map(arr(v.cueLine).map(c=>[+c?.index,c]));
    const header=synced && Number.isInteger(+v.offset) && +v.offset && Math.abs(+v.offset)<=3600000 ? '[offset:'+Number(v.offset)+']\n' : '';
    const candidate=lyricText(header+lines.map((l,i)=>{
      const text=rawText(l?.value);
      if (!synced || !validTime(l?.start)) return text;
      return '['+stamp(+l.start)+']'+enhanced(+l.start,text,cues.get(i)).replace(/[\r\n]/g,' ');
    }).join('\n'));
    const rank=(synced?8:0)+(!v.kind || v.kind==='main'?4:0)+(/^(?:es|spa)$/i.test(v.lang)?1:0);
    if (candidate && rank>score) {best=candidate;score=rank;}
  }
  return best;
}
async function localLyrics(t,signal) {
  privateFile(t);
  const sidecar=decodeLyrics(await neighbourBytes(t,t.lyric,MAX_LYRICS));
  check(signal);
  if (sidecar) return sidecar;
  await regular(t.path);
  const {parseFile,TimestampFormat}=await import('music-metadata');
  const {common,native}=await (typeFor(t.path)==='audio/x-caf' ? caf(t.path) : parseFile(t.path,{skipCovers:true}));
  check(signal);
  let plain='';
  for (const tag of arr(common.lyrics)) {
    const lyrics=lyricText(tag?.text || tag);
    if (/\[\d+:\d\d/.test(lyrics)) return lyrics;
    if (tag?.syncText?.length && tag.timeStampFormat===TimestampFormat.milliseconds) {
      const lrc=lyricText(tag.syncText.filter(line=>validTime(line.timestamp))
        .map(line=>'['+stamp(+line.timestamp)+']'+clean(line.text)).join('\n'));
      if (lrc) return lrc;
    }
    plain||=lyrics;
  }
  // ffmpeg y otras herramientas guardan a veces USLT como etiqueta de texto libre.
  for (const group of Object.values(native)) for (const tag of group) {
    if (!/^(?:TXXX:)?(?:USLT|LYRICS|UNSYNC(?:ED)?LYRICS|SYNCEDLYRICS)(?:$|:)/i.test(tag.id)) continue;
    const lyrics=lyricText(tag.value?.text || tag.value);
    if (/\[\d+:\d\d/.test(lyrics)) return lyrics;
    plain||=lyrics;
  }
  return plain;
}
const fold=value=>clean(value).toLocaleLowerCase('es').replace(/[^\p{L}\d]/gu,'');
const missing=new Map();
async function lyrics(t,raw,signal) {
  check(signal);
  if (t?.src==='demo') return '';
  if (t?.src==='local') {
    try {return await localLyrics(t,signal);}
    catch (e) {check(signal);throw new SourceError('No se pudo leer la letra local.');}
  }
  const config=verified(t,raw);
  if (!config.mode) {
    if (!t.hasLyrics) return '';
    try {
      const r=await request(config,'lyrics/'+t.key,null,signal);
      return decodeLyrics(await bounded(r,MAX_LYRICS,signal));
    } catch (e) {if (e.code===404) return '';throw e;}
  }
  async function lookup(op,params) {
    const key=config.scope+op;
    if (missing.get(key)>Date.now()) return null;
    try {return await json(config,op,params,signal);}
    catch (e) {
      if (!unavailable(e)) throw e;
      if (e.code!==70) missing.set(key,Date.now()+1800000);
      return null;
    }
  }
  const byID=await lookup('getLyricsBySongId',{id:t.subId,enhanced:true});
  const body=structured(byID?.lyricsList?.structuredLyrics);
  if (body || /nextcloud/i.test(byID?.type) || !t.title || !t.artist) return body;
  check(signal);
  const row=(await lookup('getLyrics',{title:t.title,artist:t.artist}))?.lyrics;
  if (!row || row.artist && fold(row.artist)!==fold(t.artist) || row.title && fold(row.title)!==fold(t.title)) return '';
  return lyricText(row.value);
}

// Las copias portátiles solo aportan referencias. Las URL, el ámbito, el tipo
// MIME y los identificadores se reconstruyen igual que en los escaneos.
function restoreReference(row,config) {
  requireValue(config && (row.src==='subsonic'||row.src==='remote'));
  const scope=config.scope,revision=typeof row.revision==='string'&&/^[a-f0-9]{32}$/.test(row.revision)?row.revision:'';
  const size=num(row.size,Number.MAX_SAFE_INTEGER);
  const fields=publicTrack({...row,revision,size});
  if(row.src==='subsonic'){
    const subId=identifier({id:row.subId}),cover=identifier({id:row.cover},false);
    const suffix=clean(row.suffix).toLowerCase();
    return {...fields,id:'s'+hash(scope+'\n'+subId),scope,subId,cover,art:!!cover,revision,size,
      type:TYPES.get(suffix)||audioType(row.contentType),suffix:TYPES.has(suffix)?suffix:''};
  }
  const key=row.key,cover=row.cover===true;
  requireValue(typeof key==='string' && /^[\w-]{1,128}$/.test(key));
  return {...fields,id:'r'+scope+'_'+key,scope,key,cover,art:cover,hasLyrics:row.hasLyrics===true,revision};
}
module.exports={subConfig,remoteConfig,restoreReference,scanLocal,scanSub,scanRemote,media,art,lyrics,publicTrack,precache,clearStreaming,close,musicPage};
