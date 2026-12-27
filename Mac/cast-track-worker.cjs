'use strict';
// El protocolo del altavoz vive en un hilo aislado. Aquí solo llegan la
// dirección efímera del relé, el estado del reproductor y texto de pantalla.
const {workerData:{host,port},parentPort}=require('node:worker_threads');
const {setTimeout:wait}=require('node:timers/promises');
const {Client,DefaultMediaReceiver}=require('castv2-client');
const {DeviceAuthMessage}=require('castv2');
const client=new Client();
let app,item,closed=false,next=0;
const retired=new Map();
const tidy=value=>{
  const text=String(value??'').replace(/[\x00-\x1f\x7f]/g,' ').trim();
  return /:\/\/|\/Users\/|[?&](?:apiKey|token|key|p|t)=|Bearer /i.test(text)?'':text.slice(0,150);
};
function send(type,extra={}){
  if(!app?.media||!client.client?.socket?.writable)return 0;
  const requestId=++next;
  app.media.send({type,requestId,...extra});
  return requestId;
}
function retire(stop){
  const old=item;
  if(!old)return;
  item=null;
  if(!old.url)return;
  if(retired.size>=24)retired.delete(retired.keys().next().value);
  retired.set(old.url,stop&&!old.mediaId);
  if(stop&&old.mediaId)send('STOP',{mediaSessionId:old.mediaId});
}
function finish(error){
  if(closed)return;
  closed=true;
  clearInterval(timer);
  retire(!error);
  if(error)parentPort.postMessage({error});
  try{client.client?.socket?.end()}catch{}
  setTimeout(()=>process.exit(0),100);
}
function lost(){finish('Se ha perdido la conexión con el receptor.')}
function update(state,error){
  if(!item||closed)return;
  const {serial,position,duration}=item;
  parentPort.postMessage({track:{serial,state,position,duration,...(error?{error}:{})}});
  if(state==='ended'||state==='error')retire(state==='error');
}
function failure(){
  update('error','El receptor no ha podido reproducir esta pista. Prueba «Emitir como radio».');
}
function seconds(ms){return Math.max(0,ms/1000)}
function volume(){
  if(!item.mediaId||item.volume==null)return;
  // El volumen de esta reproducción no debe tocar el volumen del dispositivo.
  item.volumeRequest=send('SET_VOLUME',{mediaSessionId:item.mediaId,volume:{level:item.volume}});
}
function apply(){
  if(!item.mediaId)return;
  const mediaSessionId=item.mediaId;
  if(item.seek!=null){
    const currentTime=seconds(item.seek);
    item.position=item.seek;item.seek=null;
    const resumeState=item.playing?'PLAYBACK_START':'PLAYBACK_PAUSE';
    item.control=send('SEEK',{mediaSessionId,currentTime,resumeState});
    item.changed=false;
  }else if(item.changed){
    item.control=send(item.playing?'PLAY':'PAUSE',{mediaSessionId});
    item.changed=false;
  }
}
function status(s,id){
  const url=s.media?.contentId;
  const mediaId=s.mediaSessionId;
  // Un STOP durante LOAD puede adelantarse al primer mediaSessionId.
  // Al recibirlo, detener solo esa carga, nunca la de otra aplicación.
  if(url&&retired.has(url)){
    if(retired.get(url)&&mediaId&&mediaId!==item?.mediaId&&s.playerState!=='IDLE'){
      retired.set(url,false);send('STOP',{mediaSessionId:mediaId});
    }
    return;
  }
  if(!item?.url||id&&id<item.loadId)return;
  if(url&&url!==item.url){
    if(item.mediaId&&s.playerState!=='IDLE')lost();
    return;
  }
  if(!Number.isSafeInteger(mediaId)||mediaId<1)return;
  if(!item.mediaId){
    if(url!==item.url&&id!==item.loadId)return;
    item.mediaId=mediaId;
    if(s.playerState!=='IDLE'){
      volume();
      apply();
    }
  }
  if(item.mediaId!==mediaId||id&&id<item.control&&s.playerState!=='IDLE')return;
  if(s.playerState==='IDLE'){
    if(s.idleReason==='FINISHED'){
      item.position=item.duration || item.position;
      update('ended');
    }else if(['CANCELLED','CANCELED','INTERRUPTED'].includes(s.idleReason))lost();
    else failure();
    return;
  }
  const state={PLAYING:'playing',PAUSED:'paused',LOADING:'buffering',BUFFERING:'buffering'}[s.playerState];
  if(!state)return;
  if(s.media?.duration>0&&Number.isFinite(s.media.duration))item.duration=Math.round(1000*s.media.duration);
  if(s.currentTime>=0&&Number.isFinite(s.currentTime))item.position=Math.round(1000*s.currentTime);
  if(item.duration)item.position=Math.min(item.position,item.duration);
  if(state!=='buffering')item.playing=state==='playing';
  item.last=Date.now();
  if(item.state!==state)item.since=item.last;
  item.state=state;
  update(state);
}
function message(m){
  if(closed||!m)return;
  const id=m.requestId;
  if(m.type==='MEDIA_STATUS'){
    for(const s of m.status||[])if(s)status(s,id);
  }else if(item?.loadId && id>=item.loadId){
    if(['LOAD_FAILED','LOAD_CANCELLED'].includes(m.type)&&id===item.loadId)failure();
    else if(['INVALID_REQUEST','INVALID_PLAYER_STATE','ERROR'].includes(m.type)&&
      (id===item.loadId||id===item.control))failure();
  }
}
parentPort.on('message',m=>{
  if(closed)return;
  if(m.stop){finish();return}
  if(m.prepare){
    retire(true);
    item={...m.prepare,last:Date.now(),state:'buffering',since:Date.now()};
    update('buffering');
    return;
  }
  if(!item||item.serial!==m.serial)return;
  if(m.load){
    const {contentId,contentType}=m.load;
    const metadata={metadataType:3,title:tidy(item.title)||'Ondia',artist:tidy(item.artist)||'Ondia',albumName:'Ondia'};
    const media={contentId,contentType,metadata,streamType:'BUFFERED'};
    item.duration=item.duration||m.load.duration||0;
    if(item.duration>0)media.duration=seconds(item.duration);
    item.url=contentId;
    item.position=item.seek??item.position;
    item.seek=null;item.changed=false;item.last=item.since=Date.now();
    item.loadId=send('LOAD',{media,autoplay:item.playing,currentTime:seconds(item.position)});
    return;
  }
  if(m.action==='stop'){retire(true);return}
  if(m.action==='volume'){item.volume=m.volume;volume();return}
  if(m.action==='seek')item.seek=m.position;
  if(typeof m.playing==='boolean')item.playing=m.playing;
  if(m.action==='play'||m.action==='pause')item.playing=m.action==='play';
  item.changed=true;
  apply();
});
const timer=setInterval(()=>{
  if(!item?.url||closed)return;
  const now=Date.now();
  if(now-item.last>18000 || item.state==='buffering'&&now-item.since>30000){failure();return}
  if(item.mediaId)send('GET_STATUS',{mediaSessionId:item.mediaId});
},2000);
async function connect(){
  while(!closed){
    try{DeviceAuthMessage.serialize({});break}
    catch(e){if(e.message!=='extension not loaded yet')throw e;await wait(10)}
  }
  if(closed)return;
  client.on('close',lost);client.on('error',lost);
  client.on('status',s=>{
    if(app?.session&&Array.isArray(s?.applications)&&!s.applications.some(a=>a.sessionId===app.session.sessionId))lost();
  });
  client.connect({host,port},()=>{
    if(closed)return;
    // El receptor puede cerrar su mitad de TLS sin enviar antes CLOSE de Cast.
    // Con audio finito no siempre queda un GET que señale esa desconexión.
    const socket=client.client.socket;
    socket.once('end',lost);socket.once('close',lost);
    const address=socket.localAddress;
    client.launch(DefaultMediaReceiver,(error,receiver)=>{
      if(closed)return;
      if(error||!receiver)return finish('No se pudo abrir el reproductor de Google Cast.');
      app=receiver;
      app.on('close',lost);app.media.on('message',message);
      parentPort.postMessage({address});
    });
  });
}
connect().catch(lost);
