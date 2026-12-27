'use strict';
// El catálogo y sus credenciales se quedan en el proceso principal. Solo
// existe una URL aleatoria por pista y únicamente la puede abrir el receptor.
const {randomBytes}=require('node:crypto');
const http=require('node:http');
const {isIPv4}=require('node:net');
const {Readable}=require('node:stream');
const {pipeline}=require('node:stream/promises');
const {open,unlink}=require('node:fs/promises');
const {tmpdir}=require('node:os');
const {join}=require('node:path');
const formats=new Map(Object.entries({
  'audio/mpeg':'mp3','audio/mp4':'m4a','audio/aac':'aac','audio/ogg':'ogg',
  'audio/webm':'webm','audio/wav':'wav','audio/flac':'flac'
}));
function format(value){
  const type=String(value||'').split(';')[0].trim().toLowerCase();
  if(type==='audio/x-wav'||type==='audio/wave')return 'audio/wav';
  if(type==='audio/mp3')return 'audio/mpeg';
  if(type==='audio/x-flac')return 'audio/flac';
  if(type==='audio/x-m4a')return 'audio/mp4';
  if(formats.has(type))return type;
  throw Error('Formato no disponible en el receptor.');
}
function voiceType(bytes,mime){
  const magic=bytes.toString('latin1',0,4);
  const detected=magic==='RIFF'&&bytes.toString('latin1',8,12)==='WAVE'?'audio/wav':
    magic==='fLaC'?'audio/flac':magic==='OggS'?'audio/ogg':
    bytes.toString('latin1',4,8)==='ftyp'?'audio/mp4':
    magic.startsWith('ID3')||bytes[0]===255&&(bytes[1]&224)===224?'audio/mpeg':'';
  if(!detected||mime&&detected!==format(mime))throw Error('Locución no disponible.');
  return detected;
}
function interval(value,size){
  if(!value)return [0,size-1];
  const m=/^bytes=(\d*)-(\d*)$/i.exec(value.trim());
  if(!m||!m[1]&&!m[2]||!Number.isSafeInteger(+m[1])||!Number.isSafeInteger(+m[2]))return;
  const start=m[1]?+m[1]:Math.max(0,size-Number(m[2]));
  const end=m[1]&&m[2]?Math.min(size-1,+m[2]):size-1;
  if(end>=start)return [start,end];
}
const token=()=>randomBytes(24).toString('hex');
const acceptedSize=n=>Number.isSafeInteger(n)&&n>0;

// Solo para servidores sin tamaño, ni en el catálogo ni en el HTTP.
// Fichero privado sin nombre en disco. Desaparece al cerrar el descriptor.
async function spool(item,response){
  if(!response.ok||!response.body)throw Error();
  const path=join(tmpdir(),'ondia-cast-'+token());
  const file=await open(path,'wx+',0o600);
  try{
    await unlink(path);
    let size=0;
    for await(const data of response.body){
      item.job.signal.throwIfAborted();
      size+=data.byteLength;
      if(size>160*1024*1024)throw Error();
      await file.writeFile(data);
    }
    item.job.signal.throwIfAborted();
    if(!size)throw Error();
    item.size=size;item.file=file;
  }catch(error){await file.close();throw error}
}
async function* bytes(file,start,end,signal){
  while(start<=end){
    signal.throwIfAborted();
    const part=Buffer.allocUnsafe(Math.min(128*1024,end-start+1));
    const {bytesRead}=await file.read(part,0,part.length,start);
    if(!bytesRead)throw Error();
    yield part.subarray(0,bytesRead);start+=bytesRead;
  }
}
function createRelay(host,media,failed){
  let current,base,closed=false;
  const server=http.createServer({headersTimeout:5500,requestTimeout:12000},(req,res)=>{
    const item=current;
    if(closed||!item?.path||req.socket.remoteAddress!==host||req.url!==item.path||
       !['HEAD','GET','OPTIONS'].includes(req.method)){
      res.writeHead(404,{Connection:'close'});res.end();return;
    }
    const headers={
      'Content-Type':item.mime,'Accept-Ranges':'bytes','Cache-Control':'private, no-store, no-transform',
      'X-Content-Type-Options':'nosniff','Access-Control-Allow-Origin':'*',
      'Access-Control-Allow-Methods':'GET, HEAD, OPTIONS','Access-Control-Allow-Private-Network':'true',
      'Access-Control-Allow-Headers':'Range, Content-Type','Access-Control-Expose-Headers':'Accept-Ranges, Content-Range, Content-Length'
    };
    if(req.method==='OPTIONS'){res.writeHead(204,headers);res.end();return}
    const range=req.headers.range;
    const pair=interval(range,item.size);
    if(!pair){
      res.writeHead(416,{...headers,'Content-Range':'bytes */'+item.size});res.end();return;
    }
    const [start,end]=pair;
    headers['Content-Length']=String(end-start+1);
    if(range)headers['Content-Range']='bytes '+start+'-'+end+'/'+item.size;
    const status=range?206:200;
    if(req.method==='HEAD'){res.writeHead(status,headers);res.end();return}
    const cancel=new AbortController(),signal=AbortSignal.any([cancel.signal,item.job.signal]);
    res.once('close',()=>cancel.abort());
    serve(item,start,end,!!range,signal).then(body=>{
      if(signal.aborted){body.destroy();return}
      res.writeHead(status,headers);
      return pipeline(body,res,{signal});
    }).catch(()=>{
      if(res.destroyed)return;
      if(res.headersSent)res.destroy();
      else{res.writeHead(502,{Connection:'close'});res.end()}
    });
  });
  server.maxConnections=8;
  server.setTimeout(45000,socket=>socket.destroy());
  server.on('connection',s=>{if(s.remoteAddress!==host)s.destroy()});
  server.on('error',()=>{if(!closed)failed()});
  async function serve(item,start,end,range,signal){
    if(item.clip)return Readable.from([item.clip.subarray(start,end+1)]);
    if(item.file)return Readable.from(bytes(item.file,start,end,signal));
    const headers=new Headers();
    if(range)headers.set('range','bytes='+start+'-'+end);
    const response=await media(item.id,{method:'GET',headers,signal});
    if(signal.aborted||response?.status!==(range?206:200)||!response.body||
       Number(response.headers.get('content-length'))!==end-start+1||
       range&&response.headers.get('content-range')!=='bytes '+start+'-'+end+'/'+item.size){
      await response?.body?.cancel().catch(()=>{});throw Error();
    }
    return Readable.fromWeb(response.body);
  }
  function listen(address,ready){
    if(!isIPv4(address)||address==='0.0.0.0'){failed();return}
    server.listen(0,address,()=>{
      if(closed){server.close();return}
      base='http://'+address+':'+server.address().port;
      ready();
    });
  }
  function revoke(serial){
    const item=current;
    if(!item||serial!=null&&serial!==item.serial)return;
    current=null;item.job.abort();
    item.file?.close().catch(()=>{});
  }
  async function publish({serial,id,voice,mime,duration}){
    revoke();
    const item=current={serial,id,job:new AbortController()};
    const {signal}=item.job;
    try{
      if(voice!=null){
        if(id!=null||!(voice instanceof Uint8Array)||voice.byteLength<12||voice.byteLength>16*1024*1024)throw Error();
        item.clip=Buffer.from(voice);
        item.size=item.clip.length;
        item.mime=voiceType(item.clip,mime);
        if(!duration){
          // Las intervenciones recién generadas todavía no han pasado por
          // el reproductor local. Leer solo su duración, sin llevar etiquetas.
          try{
            const {parseBuffer}=await import('music-metadata');
            const tags=await parseBuffer(item.clip,{mimeType:item.mime,size:item.size},{duration:true,skipCovers:true});
            const seconds=tags.format.duration;
            if(Number.isFinite(seconds)&&seconds>0)item.duration=Math.round(1000*seconds);
          }catch{} // El propio receptor también puede dar la duración.
        }
      }else{
        if(typeof id!=='string'||!/^[\w-]{1,256}$/.test(id))throw Error();
        const head=await media(id,{method:'HEAD',headers:new Headers(),signal});
        signal.throwIfAborted();
        if(!head?.ok)throw Error();
        item.mime=format(head.headers.get('content-type'));
        item.size=Number(head.headers.get('content-length'));
        if(!acceptedSize(item.size))await spool(item,await media(id,{method:'GET',headers:new Headers(),signal}));
      }
      signal.throwIfAborted();
      item.path='/'+token()+'.'+formats.get(item.mime);
      return {contentId:base+item.path,contentType:item.mime,duration:item.duration};
    }catch{
      if(current!==item)return null;
      revoke(serial);
      throw Error('No se pudo preparar la pista para el receptor. Prueba «Emitir como radio».');
    }
  }
  function close(){closed=true;revoke();server.close();server.closeAllConnections()}
  return {listen,publish,revoke,close};
}
module.exports={createRelay};
