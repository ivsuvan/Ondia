'use strict';
// Un hilo por emisión. La codificación y el protocolo del receptor quedan
// aislados tanto de la ventana como del hilo de audio de la mesa.
const {workerData,parentPort}=require('node:worker_threads');
const {randomBytes}=require('node:crypto');
const http=require('node:http');
const {Client,DefaultMediaReceiver}=require('castv2-client');
const {DeviceAuthMessage}=require('castv2');
const {setTimeout:wait}=require('node:timers/promises');
const {host,port,rate}=workerData;
const client=new Client();
const path='/'+randomBytes(24).toString('hex')+'.mp3';
const streams=new Map(),interval=16384;
let receiver,encoder,url,sessionId,metadata,playing=false,sent=false,ready=false,closed=false;
let lastAudio=Date.now(),lost,stalled,timer;
const tidy=value=>String(value??'').replace(/[\x00-\x1f\x7f]/g,' ').trim().slice(0,150);
function now({title,artist}){
  metadata={metadataType:3,title:tidy(title)||'Ondia',artist:tidy(artist)||'Ondia',albumName:'Ondia'};
}
now(workerData);

function finish(error){
  if(closed)return;
  closed=true;
  clearInterval(timer);clearTimeout(lost);clearTimeout(stalled);
  if(error)parentPort.postMessage({error});
  // Solo paramos la sesión de medios que hemos cargado nosotros.
  if(sessionId&&client.client?.socket?.writable&&receiver?.media){
    try{receiver.media.send({type:'STOP',mediaSessionId:sessionId,requestId:99999})}catch{}
  }
  for(const res of streams.keys())res.destroy();
  server.close();server.closeAllConnections();
  try{client.client?.socket?.end()}catch{}
  setTimeout(()=>process.exit(0),90);
}
function disconnected(){finish('Se ha interrumpido la emisión. El audio ha vuelto al Mac.')}
function confirm(){
  if(!closed&&!ready&&playing&&streams.size&&sent){
    ready=true;parentPort.postMessage({ready:true});
  }
}
function status(s){
  if(!s||closed)return;
  if((s.media?.contentId&&s.media.contentId!==url)||(sessionId&&s.mediaSessionId&&s.mediaSessionId!==sessionId)){
    if(ready){sessionId=null;disconnected()}
    return;
  }
  if(s.playerState==='IDLE'&&!ready&&!s.media?.contentId)return;
  if(s.mediaSessionId)sessionId=s.mediaSessionId;
  if(s.playerState==='IDLE'||ready&&s.playerState==='PAUSED'){disconnected();return}
  if(s.playerState){
    playing=s.playerState==='PLAYING';
    if(playing){clearTimeout(stalled);stalled=null;confirm()}
    else if(ready&&!stalled)stalled=setTimeout(disconnected,9500);
  }
}
// Los receptores que solicitan metadatos ICY pueden leer cada cambio de
// canción sin volver a cargar el medio ni interrumpir las mezclas.
function send(res,state,bytes){
  if(res.writableLength>49152){res.destroy();return}
  if(!state.icy){res.write(bytes);return}
  while(bytes.length>=state.left){
    res.write(bytes.subarray(0,state.left));bytes=bytes.subarray(state.left);
    const title=[metadata.artist,metadata.title].join(' — ').replace(/[';]/g,' ');
    if(state.last===title)res.write(Buffer.alloc(1));
    else{
      const msg=Buffer.from("StreamTitle='"+title+"';"),size=Math.ceil(msg.length/16);
      const block=Buffer.alloc(1+16*size);block[0]=size;msg.copy(block,1);
      res.write(block);state.last=title;
    }
    state.left=interval;
  }
  if(bytes.length){res.write(bytes);state.left-=bytes.length}
}
const server=http.createServer({headersTimeout:5000,requestTimeout:8000},(req,res)=>{
  if(closed||req.socket.remoteAddress!==host||req.url!==path||!['GET','HEAD','OPTIONS'].includes(req.method)){
    res.writeHead(404,{'Connection':'close'});res.end();return;
  }
  const headers={
    'Content-Type':'audio/mpeg','Cache-Control':'no-store, no-transform','Accept-Ranges':'none',
    'Access-Control-Allow-Origin':'*','Access-Control-Allow-Methods':'GET, HEAD, OPTIONS',
    'Access-Control-Allow-Headers':'Range, Icy-MetaData, Content-Type','Access-Control-Allow-Private-Network':'true',
    'icy-name':'Ondia','icy-br':'192'
  };
  const icy=req.headers['icy-metadata']==='1';
  if(icy)headers['icy-metaint']=interval;
  if(req.method!=='GET'){
    res.writeHead(req.method==='OPTIONS'?204:200,headers);res.end();return;
  }
  if(streams.size>=3){res.writeHead(503);res.end();return}
  clearTimeout(lost);
  streams.set(res,{icy,left:interval});
  res.once('close',()=>{
    streams.delete(res);
    if(!streams.size&&!closed)lost=setTimeout(disconnected,4600);
  });
  res.on('error',()=>res.destroy());
  res.writeHead(200,headers);res.flushHeaders();
});
server.maxConnections=8;
server.on('connection',socket=>{
  if(socket.remoteAddress!==host)socket.destroy();
  else socket.setNoDelay(true);
});
server.on('error',()=>finish('No se puede iniciar la emisión en la red local.'));
// El limitador actúa sobre los dos canales antes de comprimir. Cada
// emisión empieza con ganancia unidad y conserva su propia recuperación.
let core=null,ceiling=1;
try{core=require('./ui/ondia-engine.js')}catch{}
const chunk=4608;
parentPort.on('message',data=>{
  if(closed)return;
  if(data.stop){finish();return}
  if(!data.pcm){now(data);return}
  lastAudio=Date.now();
  if(streams.size&&encoder){
    if(core)try{ceiling=core.limit(data.pcm,ceiling,rate)}catch{core=null}
    const bytes=encoder.encodeBuffer(data.pcm.subarray(0,chunk),data.pcm.subarray(chunk));
    if(bytes.length){
      const out=Buffer.from(bytes);
      for(const [res,state] of streams)send(res,state,out);
      sent=true;confirm();
    }
  }
  parentPort.postMessage({ack:true});
});
timer=setInterval(()=>{if(Date.now()-lastAudio>4800)disconnected()},1000);
async function connect(){
  const {Mp3Encoder}=await import('@breezystack/lamejs');
  // castv2 lee el esquema protobuf de forma asíncrona y no expone un
  // evento de disponibilidad. Verificarlo antes del primer CONNECT también
  // en un receptor muy rápido. Este mensaje vacío nunca se envía.
  while(!closed){
    try{DeviceAuthMessage.serialize({});break}
    catch(error){
      if(error.message!=='extension not loaded yet')throw error;
      await wait(10);
    }
  }
  if(closed)return;
  encoder=new Mp3Encoder(2,rate,192);
  client.on('error',disconnected);
  client.on('close',disconnected);
  client.on('status',s=>{
    if(ready&&receiver?.session&&Array.isArray(s?.applications)&&
      !s.applications.some(x=>x.sessionId===receiver.session.sessionId)){
      sessionId=null;disconnected();
    }
  });
  client.connect({host,port},()=>{
    if(closed)return;
    // Escuchar únicamente en la interfaz que usa la conexión Cast.
    const address=client.client.socket.localAddress;
    server.listen(0,address,()=>{
      if(closed)return;
      url='http://'+address+':'+server.address().port+path;
      client.launch(DefaultMediaReceiver,(err,app)=>{
        if(closed)return;
        if(err||!app)return finish('No se pudo abrir el reproductor de Google Cast.');
        receiver=app;
        app.on('close',disconnected);app.on('status',status);
        // Algunos receptores responden al emisor concreto en vez de emitir
        // el cambio a todos los mandos. El evento status solo cubre lo segundo.
        app.media.on('message',(message,broadcast)=>{
          if(!broadcast&&!message.requestId&&message.type==='MEDIA_STATUS')status(message.status?.[0]);
        });
        app.load({contentId:url,contentType:'audio/mpeg',streamType:'LIVE',duration:-1,metadata},
          {autoplay:true},(error,response)=>{
            if(error)finish('El receptor no ha podido abrir la emisión. Revisa el acceso a la red local.');
            else status(response);
          });
      });
    });
  });
}
connect().catch(disconnected);
