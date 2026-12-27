'use strict';
const fs=require('fs'),tls=require('tls'),path=require('path'),assert=require('assert/strict');
const dir=process.argv[2];
const modules=process.env.ONDIA_CAST_TEST_MODULES || path.resolve(__dirname,'../../../Mac/node_modules');
const protocol=path.join(modules,'castv2/lib/cast_channel.proto');
const packet=require(path.join(modules,'protobufjs')).loadSync(protocol).lookupType('extensions.api.cast_channel.CastMessage');
const ns='urn:x-cast:com.google.cast.';
const seen=new Set();
let index=0;
const tests=['start-idle','buffer-empty','pause-error','normal'];
const server=tls.createServer({key:fs.readFileSync(dir+'/key.pem'),cert:fs.readFileSync(dir+'/cert.pem')},socket=>{
 let which='',attempt=0,empty=0;
 let incoming=Buffer.alloc(0),count=0,session=40,url='',oldRequest=0,position=0,state='PLAYING',controls=[];
 function frame(from,to,namespace,message){
  const data=packet.encode({protocolVersion:0,sourceId:from,destinationId:to,namespace:ns+namespace,payloadType:0,payloadUtf8:JSON.stringify(message)}).finish();
  const len=Buffer.alloc(4);len.writeUInt32BE(data.length);
  return Buffer.concat([len,data]);
 }
 function send(from,to,namespace,message){
  if(socket.destroyed)return;
  const buffer=frame(from,to,namespace,message);
  socket.write(buffer.slice(0,3));socket.write(buffer.slice(3));
 }
 const app='transport-704';
 const receiver=(id,apps)=>send('receiver-0','sender-0','receiver',{type:'RECEIVER_STATUS',requestId:id,status:{applications:apps?[{appId:'CC1AD845',sessionId:'session',transportId:app}]:[]}});
 function reply(id,overrides={}){
  const row={mediaSessionId:session,media:{contentId:url},playerState:state,currentTime:position,...overrides};
  send(app,'*','media',{type:'MEDIA_STATUS',requestId:id,status:[row]});
 }
 function input(message){
  assert.equal(message.protocolVersion,0);assert.equal(message.payloadType,0);
  let {sourceId:from,destinationId:to,namespace}=message;
  const m=JSON.parse(message.payloadUtf8),id=m.requestId,type=m.type;
  if(to==='receiver-0')assert.equal(from,'sender-0');
  else{assert.equal(to,app);assert(from.startsWith('client-'));}
  assert(namespace.startsWith(ns));namespace=namespace.slice(ns.length);
  if(namespace==='tp.connection'){
   if(type==='CONNECT'&&to==='receiver-0'){
    send('receiver-0','sender-0','tp.heartbeat',{type:'PING'});
   }else if(type==='CONNECT'&&to===app){
    if(which==='closed')setTimeout(()=>send(app,from,'tp.connection',{type:'CLOSE'}),50);
    if(which==='appGone')setTimeout(()=>receiver(0,false),50);
    if(which==='broken')setTimeout(()=>socket.write(Buffer.from([0,1,0,1])),50);
   }else if(type==='CLOSE'&&to==='receiver-0')seen.add('closed');
   return;
  }
  if(namespace==='tp.heartbeat'){
   if(type==='PING'&&which!=='timeout')send('receiver-0','sender-0','tp.heartbeat',{type:'PONG'});
   if(type==='PONG')seen.add('pong');
   return;
  }
  assert(Number.isInteger(id)&&id>0);
  if(namespace==='receiver'){
   if(type==='GET_STATUS'&&index++===0){console.log('Primera consulta de estado omitida por el receptor');return;}
   if(type==='GET_STATUS')receiver(id,which==='join');
   else{
    assert.notEqual(which,'join');assert.equal(type,'LAUNCH');assert.equal(m.appId,'CC1AD845');
    if(which==='launchFailed')send('receiver-0',from,'receiver',{type:'LAUNCH_ERROR',requestId:id,reason:'UNKNOWN'});
    else receiver(id,true);
   }
   return;
  }
  assert.equal(namespace,'media');
  if(type==='LOAD'){
   assert(!['invalid','closed','timeout','appGone','launchFailed','broken'].includes(which));
   count++;
   assert.equal(m.media.metadata.metadataType,3);
   const previous=url;
   url=m.media.contentId;position=m.currentTime;
   which=url.split('/')[3];attempt=Number(url.split('/')[4]);
   if(which.startsWith('radio')){
    assert.equal(m.media.streamType,'LIVE');
    assert.equal(m.media.contentType,'audio/mpeg');
    assert.equal(m.media.duration,undefined);
    assert.equal(m.currentTime,undefined);
    assert(m.media.metadata.title);
    // El receptor informa del tiempo acumulado de emisión, no del tema.
    position=2113;
   }else if(which.startsWith('dj-')){
    assert.equal(m.media.streamType,'BUFFERED');
    assert.equal(attempt,count); // La voz y la canción deben compartir conexión.
    assert(count<=3);
    assert.equal(m.currentTime,count===1?37:0);
    assert.equal(m.media.duration,count===2?4.945:90);
    assert.equal(m.media.contentType,count===2?'audio/mpeg':'audio/mp4');
    if(count===2){
     assert(m.media.metadata.title&&m.media.metadata.artist);
    }else assert.equal(m.media.metadata.title,count===1?'Uno':'Dos');
    if(count===3){
     // El evento repetido pertenece a la presentación y no debe saltar Dos.
     reply(0,{media:{contentId:previous},playerState:'IDLE',idleReason:'FINISHED',currentTime:4.945});
    }
    session++;
   }else{
    assert.equal(m.media.streamType,'BUFFERED');
    assert.equal(m.media.metadata.title,'Uno');
   }
   state=m.autoplay?'PLAYING':'PAUSED';
   console.log(which+' #'+attempt+' LOAD '+JSON.stringify({autoplay:m.autoplay,currentTime:m.currentTime}));
   if(which.startsWith('dj-')&&count<=2){
    if(count===2&&which==='dj-unsupported'){
     send(app,'*','media',{type:'LOAD_FAILED',requestId:id,detailedErrorCode:104});
    }else{
     reply(id);
     reply(0,{playerState:'IDLE',idleReason:'FINISHED',currentTime:m.media.duration});
    }
   }
   else if(which==='invalid-start'&&attempt===1){
    send(app,'*','media',{type:'INVALID_PLAYER_STATE'});setTimeout(()=>reply(id),100);
   }
   else if(which==='start-idle'&&attempt===1)reply(id,{playerState:'IDLE'});
   else if(which==='buffer-empty'&&attempt===1)reply(id,{playerState:'BUFFERING'});
   else if(which==='pause-error'&&attempt===1){reply(id,{playerState:'PAUSED'});setTimeout(()=>socket.destroy(),200);}
   else if((which==='initial-pause'||which==='manual-pause')&&attempt===1){state='PAUSED';reply(id);}
   else if(which==='failed'&&attempt===1)reply(id,{playerState:'IDLE',idleReason:'ERROR'});
   else if(which==='double-failure'&&attempt<=2)send(app,'*','media',{type:'LOAD_FAILED',requestId:id});
   else if((which==='loss'||which==='radio-loss')&&attempt===1){reply(id);setTimeout(()=>socket.destroy(),100);}
   else if((which==='cancelled'||which==='seek-waiting')&&attempt===1)reply(id,{playerState:'IDLE',idleReason:'CANCELLED'});
   else reply(id);
   return;
  }
  if(type==='GET_STATUS'){
   if(which==='buffer-empty'&&attempt===1&&++empty<=2){console.log('Respuesta vacía '+id);send(app,'*','media',{type:'MEDIA_STATUS',requestId:id,status:[]});}
   else reply(id);
  }
  if(type==='SEEK'){assert(!which.startsWith('radio'));console.log(which+' SEEK '+m.currentTime);position=m.currentTime;reply(id);}
  if(type==='PLAY'){state='PLAYING';console.log(which+' PLAY');reply(id);}
  if(type==='PAUSE'){state='PAUSED';reply(id);}
 }
 socket.on('error',e=>{if(e.code!=='ECONNRESET'&&e.code!=='EPIPE')throw e;});
 socket.on('data',chunk=>{
  incoming=Buffer.concat([incoming,chunk]);
  while(incoming.length>=4){
   let length=incoming.readUInt32BE();assert(length<65537);
   if(incoming.length<4+length)return;
   input(packet.decode(incoming.subarray(4,4+length)));
   incoming=incoming.subarray(4+length);
  }
 });
 socket.on('close',()=>{
  console.log('OK receptor TLS',which);
  
 });
});
server.listen(0,'127.0.0.1',()=>fs.writeFileSync(dir+'/port',''+server.address().port));
