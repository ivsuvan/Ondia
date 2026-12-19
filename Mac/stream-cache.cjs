'use strict';
// Una sola ventana por reproductor. Las pistas se guardan en ficheros anónimos
// de macOS. Al cerrar el último descriptor (incluso al salir por un fallo) se
// recupera su espacio. Ni URL, ni claves, ni nombres de canciones se escriben.
const fs = require('node:fs/promises');
const {tmpdir} = require('node:os');
const {join} = require('node:path');
const {randomBytes} = require('node:crypto');

const MB = 1024*1024, MAX_SONG = 96*MB, MAX_FILES = 6;
const valid = test=>{ if(!test)throw Error('Audio incompleto o demasiado grande.'); };
const discard = response=>response?.body?.cancel().catch(()=>{});
const wake = job=>{ job.resolve?.(); job.resolve=null; };
function progress(job){
  if(!job.resolve)job.progress=new Promise(resolve=>{ job.resolve=resolve; });
  return job.progress;
}
async function temporary(size){
  const dir=tmpdir(), disk=await fs.statfs(dir);
  valid(disk.bsize*disk.bavail>size+128*MB);
  const path=join(dir,'ondia-'+randomBytes(18).toString('hex'));
  const fd=await fs.open(path,'wx+',0o600);
  try { await fs.unlink(path); }
  catch (error) { await fd.close();throw error; }
  return fd;
}

class StreamCache {
  constructor(){
    this.items=new Map();
    this.open=new Set();
    this.notify=null;
  }
  status(){
    let total=0,ready=0,failed=0;
    for(const job of this.items.values()){
      if(job.key===this.active)continue;
      total++;
      if(job.ready)ready++;
      if(job.failed)failed++;
    }
    return {total,ready,failed,loading:ready+failed<total};
  }
  // Reutiliza la parte común entre dos colas y conserva el tema que pasa del
  // segundo plato al principal para sus búsquedas, análisis y cambios de formato.
  plan(active,tracks,notify,enabled=true){
    const next=new Map(),playing=this.items.get(active);
    if(playing && (playing.ready||playing.busy)) next.set(active,playing);
    for(const item of tracks.slice(0,4)){
      if(item.key===active||next.has(item.key))continue;
      const old=this.items.get(item.key);
      const entry=old&&(!old.failed||Date.now()-old.failed<30000) ? old :
        {...item,bytes:0,readers:0,controller:new AbortController()};
      next.set(item.key,entry);
    }
    const before=this.items;
    this.items=next;this.active=active;this.notify=notify;
    // Si se apaga la función, un lector que ya está sonando puede terminar.
    // Los lectores obsoletos de una cola sustituida sí se cortan de inmediato.
    for(const job of before.values())if(next.get(job.key)!==job)this.retire(job,enabled);
    this.pump();
    return this.status();
  }
  clear(source){
    if(!source)this.notify=null;
    for(const job of new Set([...this.items.values(),...this.open])){
      if(source&&job.src!==source)continue;
      if(this.items.get(job.key)===job)this.items.delete(job.key);
      this.retire(job,true);
    }
    this.pump();
  }
  retire(job,force=false){
    job.retired=true;
    if(force||!job.readers){
      job.controller.abort();wake(job);
      this.release(job);
    }
  }
  release(job){
    if(job.busy||!this.open.has(job))return;
    if(!job.failed&&(!job.retired||job.readers&&!job.controller.signal.aborted))return;
    this.open.delete(job);
    job.fd?.close().catch(()=>{});
    job.fd=null;
  }
  // Una descarga anticipada a la vez. Un salto puede dar prioridad al nuevo
  // plato de reserva sin esperar a que se complete una transferencia anterior.
  pump(){
    if(![...this.items.values()].some(j=>j.busy)){
      const next=[...this.items.values()].find(j=>!j.ready&&!j.failed&&!j.busy);
      if(next)this.start(next);
    }
    this.notify?.(this.status());
  }
  start(job){
    if(this.open.size>=MAX_FILES||[...this.open].filter(j=>j.busy).length>=2)return false;
    this.open.add(job);job.busy=true;
    this.download(job).then(()=>{
      if(!job.controller.signal.aborted)job.ready=true;
    },()=>{job.failed=Date.now();}).finally(()=>{
      job.busy=false;wake(job);
      this.release(job);this.pump();
    });
    return true;
  }
  async download(job){
    const stall=new AbortController();
    const signal=AbortSignal.any([job.controller.signal,stall.signal]);
    valid(!(job.size>MAX_SONG));
    const {response,mime}=await job.fetch(signal);
    // Una canción larga puede tardar varios minutos con una red lenta.
    // Cortar solo si la transferencia deja de progresar.
    const idle=setTimeout(()=>stall.abort(),30000);
    idle.unref?.();
    try{
      const h=response.headers, encoding=h.get('content-encoding');
      const length=Number(h.get('content-length')||0), range=h.get('content-range');
      valid(!encoding||encoding==='identity');
      valid(Number.isSafeInteger(length)&&length>=0);
      const full=/^bytes 0-(\d+)\/(\d+)$/i.exec(range||'');
      if(response.status===206||range)valid(full&&Number(full[1])+1===Number(full[2])&&(!length||length===Number(full[2])));
      const size=length||Number(full?.[2])||job.size||0;
      valid(size<=MAX_SONG);
      job.fd=await temporary(size||MAX_SONG);
      signal.throwIfAborted();
      job.mime=mime;job.total=size;
      for await(const chunk of response.body){
        signal.throwIfAborted();
        idle.refresh();
        valid(job.bytes+chunk.length<=(size||MAX_SONG));
        if(!job.bytes)valid(!/^\s*(?:<|\{")/.test(Buffer.from(chunk.subarray(0,64)).toString('utf8')));
        await job.fd.writeFile(chunk);
        job.bytes+=chunk.length;wake(job);
      }
      signal.throwIfAborted();
      valid(job.bytes>0&&(!size||job.bytes===size));
      job.total=job.bytes;
    } finally { clearTimeout(idle);discard(response); }
  }
  // Una lectura de la reserva comparte la descarga, incluso si todavía no ha
  // terminado. Leer o cancelar una ventana HTTP no detiene la precarga.
  async read(key,range,head,signal,{slice,info,rangeFail}){
    const job=this.items.get(key);
    if(!job||job.failed||(!job.ready&&!job.busy&&!this.start(job)))return null;
    job.readers++;
    let detached=false,streaming=false;
    const leave=()=>{
      if(detached)return;
      detached=true;signal?.removeEventListener('abort',leave);wake(job);
      if(!--job.readers&&job.retired){this.retire(job);this.pump();}
    };
    const check=()=>{signal?.throwIfAborted();job.controller.signal.throwIfAborted();};
    signal?.addEventListener('abort',leave,{once:true});
    try{
      check();
      // Un servidor sin Content-Length permite reproducir desde cero, pero
      // necesitamos la longitud definitiva para certificar un rango parcial.
      const sized=range&&(range.start!==0||range.end!=null);
      while((!job.bytes||sized&&!job.total)&&!job.failed){ await progress(job);check(); }
      if(job.failed)return null;
      const size=job.total;
      const part=size?slice(range,size):null;
      if(part&&part.bytes<=0)return rangeFail(size);
      let offset=part?.first||0;
      // Un salto al final de un fichero grande no debe esperar por el prefijo.
      if(offset>job.bytes+MB)return null;
      const end=part?part.last+1:Infinity;
      const options=info(job.mime,size?range:null,part,size||null);
      if(head)return new Response(null,options);
      const body=new ReadableStream({
        async pull(controller){
          try{
            check();
            while(!detached&&!job.ready&&!job.failed&&offset>=job.bytes){
              await progress(job);check();
            }
            if(detached)return;
            if(job.failed)throw Error();
            const n=Math.min(128*1024,job.bytes-offset,end-offset);
            if(n>0){
              const {bytesRead,buffer}=await job.fd.read(Buffer.alloc(n),0,n,offset);
              check();
              if(detached)return;
              valid(bytesRead>0);
              offset+=bytesRead;
              controller.enqueue(buffer.subarray(0,bytesRead));
            }
            if(offset===end||job.ready&&offset>=job.bytes){controller.close();leave();}
          }catch{controller.error(new Error('Se interrumpió la transmisión.'));leave();}
        },
        cancel:leave
      });
      streaming=true;
      return new Response(body,options);
    }finally{ if(!streaming)leave(); }
  }
}
module.exports={StreamCache};
