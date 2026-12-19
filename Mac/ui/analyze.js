'use strict';
(() => {
  const RATE=16000, VERSION=2, TEMPO_VERSION=2, CHUNK=4*1024*1024, HEADER=65536;
  const clip=x=>Number.isFinite(x)?Math.max(-1,Math.min(x,1)):0;

  // Misma referencia que en Android. Es una estimación RMS por canción
  // y por canal, sin ponderación LUFS ni compresor que altere la dinámica.
  function levels(windows){
    let peak=0;
    const blocks=windows.map(channels=>{
      const size=RATE*.4, length=channels[0].length;
      const result=[];
      for(let start=0;start<length;start+=size){
        const end=Math.min(start+size,length);
        let total=0;
        for(const channel of channels){
          for(let i=start;i<end;i++){
            const x=Number.isFinite(channel[i])?channel[i]:0;
            peak=Math.max(peak,Math.abs(x));
            total+=x*x;
          }
        }
        const power=total/((end-start)*channels.length);
        if(power>=1e-6 && (end-start===size || start===0))result.push(power);
      }
      return result;
    });
    // Con dos muestras del cuerpo ignoramos el nivel de la intro, pero
    // nunca sus picos. Evita subir de más un tema con arranque muy suave.
    const mains=blocks.slice(1).filter(group=>group.length);
    const valid=(mains.length>=2?mains:blocks).flat();
    if(!valid.length)return 0;
    try{
      const db=globalThis.OndiaEngine?.gain(valid,peak);
      if(Number.isFinite(db))return db;
    }catch{}
    const mean=a=>a.reduce((s,n)=>s+n,0)/a.length;
    const floor=mean(valid)/10;
    const power=mean(valid.filter(x=>x>=floor));
    const needed=-18-10*Math.log10(power);
    const headroom=Math.max(0,-1-20*Math.log10(peak));
    return Math.round(Math.max(-12,Math.min(needed,9,headroom))*10)/10 || 0;
  }
  function mono(channels){
    const out=new Float32Array(channels[0].length);
    for(const channel of channels){
      for(let i=0;i<out.length;i++)out[i]+=channel[i]/channels.length;
    }
    for(let i=0;i<out.length;i++)out[i]=clip(out[i]);
    return out;
  }

  // El trabajador recibe solo las ventanas PCM. No conoce rutas, etiquetas,
  // credenciales ni la biblioteca. Nunca se ejecuta la IA en la vista.
  if(typeof document==='undefined' && typeof importScripts==='function'){
    if(self.name==='ondia-outro'){
      // Desde el último fotograma hacia atrás. Medir los canales por
      // separado evita interpretar una mezcla en contrafase como silencio.
      self.onmessage=({data})=>{
        const size=RATE/50,length=data[0].length;
        let quiet=0;
        for(let end=length;end>=size;end-=size){
          let power=0,peak=0;
          for(const channel of data){
            let sum=0;
            for(let i=end-size;i<end;i++){
              const x=channel[i];
              sum+=x*x;
              peak=Math.max(peak,Math.abs(x));
            }
            power=Math.max(power,sum/size);
          }
          // Conservar reverberaciones, golpes aislados y finales suaves.
          if(!(power<2e-6&&peak<.006))break;
          quiet+=size;
        }
        self.postMessage(quiet>=RATE*.46?quiet/RATE:0);
      };
      return;
    }
    try{importScripts('ondia-engine.js')}catch{}
    self.module={exports:{}};
    importScripts('dj.js');
    const rhythm=self.module.exports.analyse;
    let measure;
    try{importScripts('beats.js');measure=self.module.exports.measure}catch{}
    delete self.module;
    try{importScripts('vocal.js');}catch{}
    self.onmessage=({data})=>{
      try{
        const intro=mono(data[0]);
        const groove=data[1]?mono(data[1]):intro;
        const result=rhythm(groove,RATE);
        // La clasificación de energía es independiente del tempo visible.
        // Usar solo las muestras ya leídas para la nivelación, sin más red.
        result.bpm=0;
        try{
          const measured=measure?.(data,RATE);
          if(measured)result.bpm=measured.bpm;
        }catch{}
        result.gainDb=levels(data);
        result.introMs=-1;
        try{
          const cue=self.VocalCue.detect(intro);
          if(Number.isFinite(cue)&&cue>=0&&cue<=(intro.length*1000/RATE))result.introMs=Math.round(cue);
        }catch{result.retryCue=true;}
        self.postMessage(result);
      }catch{self.postMessage(null);}
    };
    return;
  }

  let job=null,worker=null,paused=false;
  const local=t=>t?.src==='local' && /^[a-zA-Z0-9_-]+$/.test(t.id);
  const stamp=t=>(t.stamp||'')+'|'+(t.duration||0);
  const change=()=>window.dispatchEvent(new Event('analysis'));
  function valid(t,a){
    return a?.version===VERSION && a.stamp===stamp(t) && !a.retryCue &&
      Number.isFinite(a.gainDb) && a.gainDb>=-12 && a.gainDb<=9 &&
      Number.isInteger(a.introMs) && a.introMs>=-1 && a.introMs<=30000;
  }
  // Se llama al abrir y cada vez que cambia el catálogo. Las pistas
  // sustituidas o borradas no heredan la medida de la grabación anterior.
  function restore(player){
    const cache={};
    for(const t of player.library){
      if(!local(t))continue;
      const a=player.analysis[t.id];
      if(valid(t,a)){
        // Una estimación antigua no obliga a reanalizar todo el catálogo
        // ni a descartar la ganancia y el comienzo de la voz.
        if(a.tempoVersion!==TEMPO_VERSION)delete a.bpm;
        cache[t.id]=a;
        Object.assign(t,{gainDb:a.gainDb,introMs:a.introMs,measuredBpm:a.bpm||0,energy:a.energy,pulse:a.pulse});
      }else{
        delete t.gainDb;delete t.introMs;delete t.measuredBpm;
      }
    }
    player.analysis=cache;
  }
  function count(tracks){
    let total=0,leveled=0,intros=0,ready=0;
    for(const t of tracks){
      if(!local(t))continue;
      total++;
      if(Number.isFinite(t.gainDb))leveled++;
      if(t.introMs>3500)intros++;
      if(t.pulse)ready++;
    }
    return {total,leveled,intros,ready};
  }
  function summary(){
    const n=job?.stats || count(window.player.library);
    return {...n,done:job?job.done:n.leveled,running:!!job,paused};
  }
  function status(){
    if(job)return 'Analizando · '+job.done+' de '+job.total;
    const {total,leveled}=summary();
    if(!total)return 'Añade canciones del Mac para analizar su sonido.';
    return (paused&&leveled<total?'En pausa · ':'')+leveled+' de '+total+(total===1?' canción local analizada':' canciones locales analizadas');
  }
  function stopWorker(){
    worker?.terminate();worker=null;
  }
  function cancel(){
    if(!job)return;
    const current=job;
    paused=true;job=null;
    current.stop.abort();stopWorker();
    if(current.unsaved)window.player.save();
    change();
  }
  function whenFree(signal){
    return new Promise(resolve=>{
      if(signal.aborted)return resolve();
      if(window.requestIdleCallback)window.requestIdleCallback(()=>resolve(),{timeout:400});
      else setTimeout(resolve,16);
    });
  }
  function abortable(task,signal){
    if(signal.aborted)return Promise.reject(signal.reason);
    return new Promise((ok,fail)=>{
      const abort=()=>fail(signal.reason);
      signal.addEventListener('abort',abort,{once:true});
      task.then(ok,fail).finally(()=>signal.removeEventListener('abort',abort));
    });
  }

  // Rango del protocolo interno. El proceso principal traduce el ID local
  // a su archivo. Nunca se precarga música remota para analizar el catálogo.
  async function get(url,first,count,signal){
    signal.throwIfAborted();
    if(!Number.isSafeInteger(count)||count<=0||count>32*1024*1024||
       !Number.isSafeInteger(first)||first<0)throw Error('Rango incorrecto');
    const res=await fetch(url,{headers:{Range:'bytes='+first+'-'+(first+count-1)},signal,cache:'no-store'});
    const range=/^bytes (\d+)-(\d+)\/(\d+)$/i.exec(res.headers.get('content-range'));
    const bytes=Number(res.headers.get('content-length'));
    if(!res.ok || !Number.isSafeInteger(bytes) || bytes<=0 || bytes>count ||
       (res.status===206?(!range || Number(range[1])!==first):first!==0)){
      await res.body?.cancel();throw Error('Rango no disponible');
    }
    const data=await res.arrayBuffer();
    if(data.byteLength!==bytes)throw Error('Muestra incompleta');
    return {data,size:range?Number(range[3]):bytes,type:res.headers.get('content-type')||''};
  }
  function spans(seconds){
    const list=[[0,30]];
    if(seconds>30)list.push([seconds/3,9]);
    if(seconds>90)list.push([seconds*.70,9]);
    return list;
  }
  function tempoSpans(seconds){
    if(seconds<16)return [[0,Math.floor(seconds)]];
    const length=Math.min(20,Math.floor(seconds/3));
    return [.25,.5,.75].map(center=>[seconds*center-length/2,length]);
  }
  function channels(audio,offset,seconds){
    const start=Math.max(0,Math.floor(offset*RATE)),end=Math.min(start+RATE*seconds,audio.length);
    if(start>=end)throw Error('Muestra vacía');
    return Array.from({length:Math.min(2,audio.numberOfChannels)},(_,i)=>audio.getChannelData(i).slice(start,end));
  }

  // WAV, incluido el PCM que facilita macOS para otros contenedores.
  // Se leen solo los tramos necesarios, incluso en grabaciones muy largas.
  async function wav(url,head,signal,decode,windows=spans){
    const view=new DataView(head.data),u32=n=>view.getUint32(n,true);
    let fmt=0,fmtSize=0;
    for(let i=12;i+8<=view.byteLength;){
      const size=u32(i+4),part=i+8;
      if(u32(i)===0x20746d66){fmt=part;fmtSize=size;}
      if(u32(i)===0x61746164 && fmt && fmtSize>=16 && fmtSize<=1024){
        const rate=u32(fmt+4),block=view.getUint16(fmt+12,true);
        if(!block || block>64 || rate<8000 || rate>384000)break;
        const frames=Math.floor(Math.min(head.size-part,size||head.size)/block);
        const chunks=[];
        for(const [offset,length] of windows(frames/rate)){
          const start=Math.floor(offset*rate),end=Math.min(frames,start+length*rate);
          const n=Math.round((end-start)*RATE/rate);
          let out,at=0;
          for(let frame=start;frame<end;){
            const take=Math.min(Math.floor(CHUNK/block),end-frame);
            const bytes=take*block,raw=await get(url,part+block*frame,bytes,signal);
            if(raw.data.byteLength!==bytes)throw Error('WAV incompleto');
            const segment=new Uint8Array(28+fmtSize+bytes),meta=new DataView(segment.buffer);
            segment.set(new Uint8Array(head.data,0,12));
            meta.setUint32(4,segment.length-8,true);
            segment.set(new Uint8Array(head.data,fmt-8,8+fmtSize),12);
            meta.setUint32(20+fmtSize,0x61746164,true);
            meta.setUint32(24+fmtSize,bytes,true);
            segment.set(new Uint8Array(raw.data),28+fmtSize);
            const audio=await decode(segment.buffer);
            out ||= Array.from({length:Math.min(2,audio.numberOfChannels)},()=>new Float32Array(n));
            out.forEach((c,j)=>c.set(audio.getChannelData(j).subarray(0,n-at),at));
            at=Math.min(n,at+audio.length);
            frame+=take;
          }
          if(!out)throw Error('WAV vacío');
          chunks.push(out);
        }
        return chunks;
      }
      i=part+size+(size&1);
    }
    throw Error('Cabecera WAV no compatible');
  }

  // El decodificador AAC exige una trama ADTS completa en el primer byte.
  // Comprobar dos cabeceras evita confundir el audio con una marca de inicio.
  function adts(data){
    const b=new Uint8Array(data);
    const sync=i=>i+7<=b.length && b[i]===255 && (b[i+1]&0xf6)===0xf0 && (b[i+2]&60)!==60;
    const size=i=>((b[i+3]&3)<<11)+(b[i+4]<<3)+(b[i+5]>>5);
    for(let i=0;i<Math.min(b.length,32768);i++){
      if(!sync(i))continue;
      const step=size(i);
      if(step<7 || !sync(i+step) || b[i+2]!==b[i+step+2])continue;
      let end=i;
      while(sync(end)){
        const n=size(end);
        if(n<7 || end+n>b.length)break;
        end+=n;
      }
      if(end>i+step)return data.slice(i,end);
    }
    return data;
  }
  // MP3 y AAC/ADTS se pueden decodificar a partir de tramas intermedias.
  // La velocidad binaria variable desplaza levemente las ventanas de nivel.
  // La ventana de voz siempre empieza en la primera trama del archivo.
  async function mpeg(url,head,seconds,signal,decode,windows=spans){
    const bytes=new Uint8Array(head.data);
    let skip=0;
    if(bytes.length>=10&&bytes[0]===73&&bytes[1]===68&&bytes[2]===51){
      skip=10+((bytes[6]&127)<<21)+((bytes[7]&127)<<14)+((bytes[8]&127)<<7)+(bytes[9]&127);
      if(bytes[3]===4&&bytes[5]&16)skip+=10;
    }
    if(skip>=head.size)throw Error('Metadatos incompletos');
    const bps=(head.size-skip)/seconds, chunks=[];
    for(const [start,len] of windows(seconds)){
      const offset=start?Math.max(0,start-.25):0;
      const first=skip+Math.floor(offset*bps);
      const n=Math.min(head.size-first,CHUNK,Math.max(128000,Math.ceil(bps*(len*1.35+1))));
      const read=async n=>{
        const {data}=await get(url,first,n,signal);
        return decode(/aac/i.test(head.type)?adts(data):data);
      };
      let audio=await read(n);
      if(audio.duration<len&&n<CHUNK&&first+n<head.size){
        const more=Math.min(head.size-first,CHUNK,Math.ceil(n*(len+1)/audio.duration));
        audio=await read(more);
      }
      chunks.push(channels(audio,Math.min(start-offset,Math.max(0,audio.duration-len)),len));
    }
    return chunks;
  }
  // Para FLAC largo, validar la cabecera de cada trama con CRC-8. Así se
  // acota también el audio decodificado cuando hay minutos casi silenciosos.
  function flacFrame(b,i){
    if(i+6>b.length || b[i]!==255 || (b[i+1]&254)!==248 || b[i+3]&1)return 0;
    const block=b[i+2]>>>4,rate=b[i+2]&15;
    if(!block||rate===15)return 0;
    let j=i+4;
    const lead=b[j++];
    if(lead>=128){
      if(lead<192||lead===255)return 0;
      for(let bit=64;lead&bit;bit>>>=1)if((b[j++]&192)!==128)return 0;
    }
    const n=block===1?192:block<=5?576<<(block-2):block===6?b[j++]+1:
      block===7?b[j++]*256+b[j++]+1:256<<(block-8);
    j+=rate===12?1:rate>12?2:0;
    if(j>=b.length)return 0;
    let crc=0;
    for(let k=i;k<=j;k++){
      crc^=b[k];
      for(let bit=0;bit<8;bit++)crc=((crc<<1)&255)^((crc&128)?7:0);
    }
    return crc===0?n:0;
  }
  async function flac(url,head,seconds,signal,decode,edge='',windows=spans){
    const header=new Uint8Array(head.data),u32=new DataView(head.data);
    if(u32.getUint32(0)!==0x664c6143 || (u32.getUint32(4)&0x7fffffff)!==34)throw Error('FLAC sin STREAMINFO');
    const rate=u32.getUint32(18)>>>12;
    if(rate<8000||rate>384000)throw Error('Frecuencia FLAC');
    let at=4;
    for(let i=0;;i++){
      if(i>=128 || at+4>head.size)throw Error('Metadatos FLAC');
      const marker=at+4<=header.length?u32.getUint32(at):
        new DataView((await get(url,at,4,signal)).data).getUint32(0);
      at+=4+(marker&0xffffff);
      if(marker>>>31)break;
    }
    // Reutilizar solo STREAMINFO, sin las ilustraciones ni la suma de la
    // canción completa. La copia privada vive en memoria hasta decodificarse.
    const prefix=header.slice(0,42);
    prefix[4]=128;prefix[21]&=240;prefix.fill(0,22);
    const chunks=[],bps=(head.size-at)/seconds;
    for(const [offset,len] of edge?[[0,20]]:windows(seconds)){
      const tail=edge==='tail';
      const bytesNeeded=Math.max(131072,Math.ceil(bps*(len*1.35+1)));
      const limit=edge?3*1024*1024:12*1024*1024;
      const start=tail?Math.max(at,head.size-Math.min(bytesNeeded,limit)):at+Math.floor(bps*offset);
      const n=Math.min(limit,head.size-start,bytesNeeded);
      const bytes=new Uint8Array((await get(url,start,n,signal)).data);
      let begin=-1,end=bytes.length,samples=0;
      const recent=[];
      for(let i=0;i<bytes.length;i++){
        if(bytes[i]!==255)continue;
        const frames=flacFrame(bytes,i);
        if(!frames)continue;
        if(begin<0)begin=i;
        if(!tail&&samples>=(len+.1)*rate){end=i;break;}
        samples+=frames;
        if(tail){
          recent.push({at:i,frames});
          while(samples-recent[0].frames>=(len+.15)*rate)samples-=recent.shift().frames;
          begin=recent[0].at
        }
      }
      if(begin<0 || (!tail&&!offset&&begin!==0) || samples<(edge?6:len)*rate)throw Error('Tramo FLAC incompleto');
      const part=new Uint8Array(prefix.length+end-begin);
      part.set(prefix);
      part.set(bytes.subarray(begin,end),prefix.length);
      const audio=await decode(part.buffer);
      if(audio.duration<(edge?6:len-.1))throw Error('Tramo demasiado corto');
      chunks.push(channels(audio,tail?Math.max(0,audio.duration-len):0,len));
    }
    return chunks;
  }
  async function sample(track,context,signal,windows=spans){
    const url='audio/'+encodeURIComponent(track.id);
    const head=await get(url,0,HEADER,signal);
    const seconds=Math.max(0,Number(track.duration||0)/1000);
    const decode=async data=>{
      signal.throwIfAborted();
      const audio=await abortable(context.decodeAudioData(data),signal);
      if(!audio.length || audio.sampleRate!==RATE || audio.numberOfChannels<1)throw Error('PCM no disponible');
      return audio;
    };
    try{
      if(/flac/i.test(head.type) && seconds>60){
        try{return await flac(url,head,seconds,signal,decode,'',windows);}
        catch{signal.throwIfAborted();}
      }
      if(/wav/i.test(head.type))return await wav(url,head,signal,decode,windows);
      if(/audio\/(?:mpeg|aac)/i.test(head.type) && seconds>45){
        try{return await mpeg(url,head,seconds,signal,decode,windows);}
        catch{signal.throwIfAborted();}
      }
      // Los contenedores con índices al final requieren cabecera y cola.
      // Evitamos decodificar grabaciones grandes enteras en el renderizador.
      if(head.size>32*1024*1024 || seconds>260 || (!seconds&&head.size>CHUNK))throw Error('Contenedor largo');
      const audio=await decode(head.data.byteLength===head.size?head.data:(await get(url,0,head.size,signal)).data);
      return windows(audio.duration).map(([offset,length])=>channels(audio,offset,length));
    }catch{
      signal.throwIfAborted();
      const pcmUrl=url+'?pcm=1';
      return wav(pcmUrl,await get(pcmUrl,0,HEADER,signal),signal,decode,windows);
    }
  }
  async function measureTempo(track,signal){
    if(!track||!/^\w[\w-]*$/.test(track.id))throw Error('Pista desconocida');
    const windows=await sample(track,new OfflineAudioContext(1,1,RATE),signal,tempoSpans);
    signal.throwIfAborted();
    const task=new Worker('beats.js');
    try{
      return await abortable(new Promise((resolve,reject)=>{
        task.onmessage=e=>resolve(e.data);
        task.onerror=e=>{e.preventDefault();reject(Error('Sin detector'))};
        task.postMessage({windows},windows.flat().map(c=>c.buffer));
      }),signal);
    }finally{task.terminate()}
  }
  // La mezcla solo necesita dos bordes: salida de la canción en curso
  // y entrada de la siguiente. No se amplía el escaneo de la biblioteca.
  async function edgeSamples(track,tail,signal){
    const url='audio/'+encodeURIComponent(track.id)+'?beats=1';
    const remote=track.src!=='local'&&track.src!=='demo';
    const seconds=Number(track.duration)/1000;
    const context=new OfflineAudioContext(1,1,RATE);
    const decode=async data=>{
      signal.throwIfAborted();
      const audio=await abortable(context.decodeAudioData(data),signal);
      if(!audio.length||audio.sampleRate!==RATE||!audio.numberOfChannels)throw Error('Sin sonido');
      return audio;
    };
    const windows=length=>[[tail?Math.max(0,length-20):0,20]];
    const head=await get(url,0,HEADER,signal);
    const size=head.size;
    if(!Number.isSafeInteger(size)||size<=0)throw Error('Sin rango');
    const limit=3*1024*1024;
    if(/wav/i.test(head.type)){
      if(remote&&(!seconds||size*20/seconds>limit))throw Error('PCM largo');
      return (await wav(url,head,signal,decode,windows))[0];
    }
    if(/flac/i.test(head.type)&&seconds>0)
      return (await flac(url,head,seconds,signal,decode,tail?'tail':'start'))[0];
    let audio;
    if(/audio\/(?:mpeg|aac)/i.test(head.type)&&seconds>0){
      const b=new Uint8Array(head.data);
      let tag=0;
      if(b[0]===73&&b[1]===68&&b[2]===51)
        tag=10+((b[6]&127)<<21)+((b[7]&127)<<14)+((b[8]&127)<<7)+(b[9]&127)+(b[3]===4&&b[5]&16?10:0);
      if(tag>=size)throw Error('Cabecera incompleta');
      const bytes=Math.min(limit,size-tag,Math.max(128000,Math.ceil((size-tag)*30/seconds)));
      const part=await get(url,tail?size-bytes:tag,bytes,signal);
      audio=await decode(/aac/i.test(head.type)?adts(part.data):part.data);
    }else{
      // Si el índice del contenedor está al final no duplicar el streaming.
      if(remote)throw Error('Contenedor sin rango decodificable');
      try{
        if(size>24*1024*1024||!seconds||seconds>260)throw Error('Contenedor largo');
        audio=await decode(size===head.data.byteLength?head.data:(await get(url,0,size,signal)).data);
      }catch{
        signal.throwIfAborted();
        const pcm=url+'&pcm=1';
        return (await wav(pcm,await get(pcm,0,HEADER,signal),signal,decode,windows))[0];
      }
    }
    return channels(audio,tail?Math.max(0,audio.duration-20):0,20);
  }
  // Solo se solicita para una locución ya preparada. El último tramo se
  // obtiene por el mismo protocolo de rangos de la mezcla, aun con BPM apagado.
  const tails=new Map();
  async function tailSilence(track,signal){
    if(!track||!/^\w[\w-]*$/.test(track.id)||signal.aborted)return 0;
    const key=[track.src,track.id,stamp(track)].join('|');
    if(tails.has(key))return tails.get(key);
    const samples=await edgeSamples(track,true,signal);
    signal.throwIfAborted();
    const reader=new Worker('analyze.js',{name:'ondia-outro'});
    try{
      const seconds=await abortable(new Promise((resolve,reject)=>{
        reader.onmessage=e=>resolve(e.data);
        reader.onerror=e=>{e.preventDefault();reject(Error('Sin lectura del final'))};
        reader.postMessage(samples,samples.map(channel=>channel.buffer));
      }),signal);
      if(tails.size>=160)tails.delete(tails.keys().next().value);
      tails.set(key,seconds);
      return seconds;
    }finally{reader.terminate()}
  }
  const edges=new Map();
  async function beatEdge(track,tail,signal){
    if(!track||!/^\w[\w-]*$/.test(track.id)||signal.aborted)return null;
    const key=[track.id,stamp(track),tail].join('|');
    if(edges.has(key))return edges.get(key);
    const samples=await edgeSamples(track,tail,signal);
    signal.throwIfAborted();
    const worker=new Worker('beats.js');
    try{
      const grid=await abortable(new Promise((resolve,reject)=>{
        worker.onmessage=e=>resolve(e.data);
        worker.onerror=e=>{e.preventDefault();reject(Error('Sin detector'))};
        worker.postMessage({samples,tail},samples.map(channel=>channel.buffer));
      }),signal);
      if(edges.size>=160)edges.delete(edges.keys().next().value);
      edges.set(key,grid);
      return grid;
    }finally{worker.terminate()}
  }
  async function calculate(data,signal){
    signal.throwIfAborted();
    worker ||= new Worker('analyze.js');
    return abortable(new Promise((resolve,reject)=>{
      worker.onmessage=e=>resolve(e.data);
      worker.onerror=e=>{e.preventDefault();reject(Error('Sin trabajador'));};
      worker.postMessage(data,data.flat().map(c=>c.buffer));
    }),signal);
  }

  async function scan(current){
    const player=window.player,queue=player.library.filter(t=>local(t)&&(current.force||!valid(t,player.analysis[t.id])));
    current.total=queue.length;
    change();
    if(!queue.length)return;
    const context=new OfflineAudioContext(1,1,RATE);
    let saved=performance.now(),updated=0;
    const pending=new Map(queue.map(t=>[t.id,t])),remaining=pending.values();
    while(pending.size){
      await whenFree(current.stop.signal);
      if(current.stop.signal.aborted)return;
      // Dar prioridad a lo que se va a oír sin reordenar una biblioteca entera.
      let t;
      for(let i=0;i<8 && player.queue?.length;i++){
        t=pending.get(player.queue[(player.index+i)%player.queue.length]);
        if(t)break;
      }
      t ||= remaining.next().value;
      pending.delete(t.id);
      const signal=AbortSignal.any([current.stop.signal,AbortSignal.timeout(20000)]);
      try{
        const track=player.tracks?.get(t.id) || (!player.tracks && t);
        if(!local(track) || (!current.force&&valid(track,player.analysis[track.id])))continue;
        const identity=stamp(track);
        const result=await calculate(await sample(track,context,signal),signal);
        const actual=player.tracks?.get(t.id) || (!player.tracks && t);
        if(signal.aborted || !local(actual) || stamp(actual)!==identity || !Number.isFinite(result?.gainDb))continue;
        const {gainDb,introMs,energy,pulse}=result;
        const bpm=result.bpm||0;
        const value={version:VERSION,tempoVersion:TEMPO_VERSION,stamp:identity,bpm,energy,pulse,gainDb,introMs};
        if(result.retryCue)value.retryCue=true;
        const stats=current.stats;
        stats.ready+=Number(!!pulse)-Number(!!actual.pulse);
        stats.intros+=Number(introMs>3500)-Number(actual.introMs>3500);
        if(!Number.isFinite(actual.gainDb))stats.leveled++;
        player.analysis[actual.id]=value;
        Object.assign(actual,{measuredBpm:bpm,energy,pulse,gainDb,introMs});
        current.unsaved=true;
      }catch{
        // La cancelación de un lote antiguo no afecta al nuevo trabajador.
        if(job===current)stopWorker();
      }finally{
        current.done++;
        const now=performance.now();
        if(current.unsaved && now-saved>Math.max(5000,player.library.length/4)){
          player.save();saved=now;current.unsaved=false;
        }
        if(job===current && (now-updated>350 || t.id===player.track?.id)){change();updated=now;}
      }
      if(!current.stop.signal.aborted)await new Promise(r=>setTimeout(r,player.current?110:25));
    }
  }
  function run(force=false){
    if(job&&!force)return job.task;
    if(job)cancel();
    paused=false;
    const current=job={force,stop:new AbortController(),done:0,total:0,unsaved:false,stats:count(window.player.library)};
    current.task=scan(current).finally(()=>{
      if(job!==current)return;
      job=null;stopWorker();
      if(current.unsaved)window.player.save();
      change();
    });
    return current.task;
  }
  window.Analyze=Object.freeze({measureTempo,tempoVersion:TEMPO_VERSION,run,cancel,status,summary,restore,beatEdge,tailSilence,get running(){return !!job;}});
})();
