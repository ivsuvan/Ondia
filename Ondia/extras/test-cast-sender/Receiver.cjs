'use strict';
const fs=require('fs'),tls=require('tls'),path=require('path'),assert=require('assert/strict');
const dir=process.argv[2];
const modules=process.env.ONDIA_CAST_TEST_MODULES || path.resolve(__dirname,'../../../Mac/node_modules');
const protocol=path.join(modules,'castv2/lib/cast_channel.proto');
const packet=require(path.join(modules,'protobufjs')).loadSync(protocol).lookupType('extensions.api.cast_channel.CastMessage');
const ns='urn:x-cast:com.google.cast.';
const seen=new Set();
let index=0;
const tests=['normal','join','loadError','closed','invalid','timeout','cancelled','appGone','launchFailed','startup','paused','volume','remote','replacement','legacy','network','broken'];
const server=tls.createServer({key:fs.readFileSync(dir+'/key.pem'),cert:fs.readFileSync(dir+'/cert.pem')},socket=>{
 const which=tests[index++];assert(which);
 let active=false,advertised=false,mediaQueried=false,levelChanges=0;
 let incoming=Buffer.alloc(0),count=0,session=40,url='',oldRequest=0,position=0,state='PLAYING',controls=[];
 function frame(from,to,namespace,message){
  const data=packet.encode({protocolVersion:0,sourceId:from,destinationId:to,namespace:ns+namespace,payloadType:0,payloadUtf8:typeof message==='string'?message:JSON.stringify(message)}).finish();
  const len=Buffer.alloc(4);len.writeUInt32BE(data.length);
  return Buffer.concat([len,data]);
 }
 function send(from,to,namespace,message){
  if(socket.destroyed)return;
  const buffer=frame(from,to,namespace,message);
  socket.write(buffer.slice(0,3));socket.write(buffer.slice(3));
 }
 const app='transport-704';
 const receiver=(id,apps,ready=true,token='session')=>{
  active=apps;advertised=apps&&ready;
  const status={applications:apps?[{appId:'CC1AD845',sessionId:token,transportId:app,namespaces:ready?[{name:ns+'media'}]:[]}]:[]};
  if(which==='volume')status.volume={level:.37,controlType:'attenuation',muted:false};
  send('receiver-0','sender-0','receiver',{type:'RECEIVER_STATUS',requestId:id,status});
 };
 function changed(volume){send('receiver-0','*','receiver',{type:'RECEIVER_STATUS',status:{volume}})}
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
   if(type==='CONNECT'){
    assert.equal(m.userAgent,'Ondia/Android');assert.deepEqual(m.origin,{});
    assert.equal(m.senderInfo.platform,1);assert.equal(m.senderInfo.connectionType,1);
   }
   if(type==='CONNECT'&&to==='receiver-0'){
    send('receiver-0','sender-0','tp.heartbeat',{type:'PING'});
   }else if(type==='CONNECT'&&to===app){
    assert(advertised);
    if(which==='startup')send(app,from,'auxiliary','texto auxiliar sin formato JSON');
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
   if(type==='GET_STATUS')receiver(id,active||which==='join');
   else if(type==='SET_VOLUME'){
    assert.equal(which,'volume');levelChanges++;
    assert.deepEqual(m.volume,{level:.62});
    changed({level:.62});
    setTimeout(()=>changed({controlType:'fixed',level:.62}),65);
    setTimeout(()=>changed({controlType:'master',level:.34}),135);
    setTimeout(()=>changed({muted:true,level:.34}),210);
    setTimeout(()=>changed({muted:false,level:.34}),300);
   }else{
    assert.notEqual(which,'join');assert.equal(type,'LAUNCH');assert.equal(m.appId,'CC1AD845');
    if(which==='launchFailed')send('receiver-0',from,'receiver',{type:'LAUNCH_ERROR',requestId:id,reason:'UNKNOWN'});
    else if(which==='startup'){
     receiver(id,true,false);setTimeout(()=>receiver(0,true),120);
    }else receiver(id,true);
   }
   return;
  }
  assert.equal(namespace,'media');
  if(type==='GET_STATUS'&&!count){
   mediaQueried=true;
   if(which==='legacy')return;
   send(app,from,'media',{type:'MEDIA_STATUS',requestId:id,status:[]});
   if(which==='closed')setTimeout(()=>send(app,from,'tp.connection',{type:'CLOSE'}),90);
   if(which==='appGone')setTimeout(()=>receiver(0,false),90);
   if(which==='broken')setTimeout(()=>socket.write(Buffer.from([0,1,0,1])),90);
   return;
  }
  if(type!=='GET_STATUS')assert.equal(m.sessionId,'session');
  if(type==='LOAD'){
   assert(mediaQueried);assert.deepEqual(m.customData,{});
   assert(!['invalid','closed','timeout','appGone','launchFailed','volume','legacy','broken'].includes(which));
   count++;
   assert.equal(m.media.metadata.metadataType,3);
   assert.equal(m.media.metadata.artist,'Música 🎸');assert.equal(m.media.metadata.title,'Café con té');
   assert.equal(m.media.duration,180);assert.equal(m.media.contentType,'audio/mpeg');
   assert.equal(m.media.contentId,'http://127.0.0.1:42000/audio/'+count);assert.equal(m.media.contentUrl,m.media.contentId);
   assert.equal(m.autoplay,count!==3);assert.equal(m.currentTime,12.345);assert.equal(m.repeatMode,'REPEAT_OFF');
   if(which==='network'){send(app,from,'media',{type:'LOAD_FAILED',requestId:id,detailedErrorCode:103});return;}
   if(which==='loadError'){send(app,from,'media',{type:'LOAD_FAILED',requestId:id});return;}
   if(count===2){
    reply(0,{playerState:'IDLE',idleReason:'INTERRUPTED'});
    reply(id,{playerState:'IDLE',idleReason:'INTERRUPTED'});
    send(app,from,'media',{type:'LOAD_CANCELLED',requestId:oldRequest});
   }
   oldRequest=id;session++;url=m.media.contentId;position=m.currentTime;state=m.autoplay?'PLAYING':'PAUSED';
   if(which==='paused'){session=0;state='PAUSED';}
   if(which==='startup'){
    changed({level:.5,controlType:'master'});
    receiver(0,false);setTimeout(()=>receiver(0,true),130);
    reply(id,{playerState:'IDLE',idleReason:null,media:undefined});
    reply(0,{playerState:'BUFFERING',media:undefined});
    reply(0,{playerState:'IDLE'});
    send(app,from,'media',{type:'MEDIA_STATUS',requestId:id,status:[]});
    send(app,from,'media',{type:'MEDIA_STATUS',requestId:id,status:[]});
    setTimeout(()=>reply(0,{media:undefined}),220);
    return;
   }
   setTimeout(()=>{
    reply(id,{playerState:'BUFFERING'});
    reply(id);
    if(count===2){
     reply(0,{mediaSessionId:session-1,playerState:'IDLE',idleReason:'INTERRUPTED'});
     setTimeout(()=>reply(0,{playerState:'IDLE',idleReason:'FINISHED',currentTime:180}),50);
    }
    if(which==='remote')setTimeout(()=>receiver(0,true,true,'new-session'),85);
    if(which==='cancelled')setTimeout(()=>reply(0,{playerState:'IDLE',idleReason:'CANCELLED'}),50);
   },100);
   return;
  }
  if(type==='GET_STATUS'){
    seen.add('poll');
    if(which==='replacement'){
     reply(id,{mediaSessionId:session+1,media:{contentId:'https://other.invalid/new'}});return;
    }
    if(state==='PLAYING')position+=2.25;
    reply(id);return;
  }
  assert.equal(m.mediaSessionId,session);controls.push(type);
  if(type==='STOP'){
    if(which==='normal'){
      assert.equal(count,3);assert.deepEqual(controls,['SEEK','PAUSE','PLAY','STOP']);
    }else if(which==='paused')assert.deepEqual(controls,['PLAY','STOP']);
    else assert.equal(which,'startup');
    seen.add('stop');return;
  }
  if(type==='PLAY')state='PLAYING';
  else if(type==='PAUSE')state='PAUSED';
  else if(type==='SEEK'){assert.equal(m.currentTime,42.135);position=m.currentTime;}
  else assert.fail(type);
  reply(id);
 }
 socket.on('error',e=>{if(e.code!=='ECONNRESET')throw e;});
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
  if(which==='volume')assert.equal(levelChanges,1);
  console.log('OK receptor TLS',which);
  if(which==='broken'){
   assert.deepEqual([...seen].sort(),['closed','poll','pong','stop']);
   server.close();
  }
 });
});
server.listen(0,'127.0.0.1',()=>fs.writeFileSync(dir+'/port',''+server.address().port));
