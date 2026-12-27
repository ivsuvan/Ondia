'use strict';
// Receptor de medios finitos sobre TLS y HTTP en loopback. Las pruebas deciden
// cuándo termina cada carga, independientemente de la duración de la muestra.
const {Server}=require('castv2');
const {execFileSync}=require('node:child_process');
const fs=require('node:fs'),os=require('node:os'),path=require('node:path'),http=require('node:http');
module.exports=async function receiver(){
  const dir=fs.mkdtempSync(path.join(os.tmpdir(),'ondia-test-tracks-'));
  let server,active;
  try{
    const key=path.join(dir,'key');
    const cert=execFileSync('openssl',['req','-new','-x509','-nodes','-newkey','rsa:2048','-subj','/CN=localhost','-days','1','-keyout',key],{stdio:['ignore','pipe','pipe']});
    server=new Server({cert,key:fs.readFileSync(key)});
  }finally{fs.rmSync(dir,{recursive:true,force:true})}
  const host='127.0.0.1';
  const session={appId:'CC1AD845',sessionId:'session-1',transportId:'transport-1'};
  const box={packets:[],loads:[],requests:[],data:[],failures:[],ends:[]};
  server.on('message',(id,src,dest,ns,data)=>{
    const m=JSON.parse(data);
    box.packets.push(m);
    const send=(payload,broadcast=false)=>{
      if(server.clients[id])server.send(id,dest,broadcast?'*':src,ns,JSON.stringify({requestId:broadcast?0:m.requestId,...payload}));
    };
    if(m.type==='PING')send({type:'PONG'});
    if(m.type==='LAUNCH')send({type:'RECEIVER_STATUS',status:{applications:[session]}});
    if(m.type==='LOAD'){
      box.loads.push(m);
      const url=new URL(m.media.contentId);
      if(url.hostname!==host)throw Error('Destino externo en prueba de Cast');
      const s=active={mediaSessionId:box.loads.length,playerState:'BUFFERING',media:m.media,currentTime:m.currentTime};
      const status=()=>send({type:'MEDIA_STATUS',status:[s]},true);
      box.finish=(idleReason='FINISHED')=>{s.playerState='IDLE';s.idleReason=idleReason;status()};
      box.ends.push(box.finish);
      box.taken=()=>send({type:'MEDIA_STATUS',status:[{...s,media:{contentId:'otra emisión'},playerState:'PLAYING'}]},true);
      box.load=()=>{
        send({type:'MEDIA_STATUS',status:[s]});
        box.requests.push(http.get(url,{headers:{Range:'bytes=0-'}},res=>{
          const chunks=[];
          res.once('data',()=>{
            if(s.playerState==='BUFFERING'){
              s.playerState=m.autoplay?'PLAYING':'PAUSED';
              status();
            }
          });
          res.on('data',data=>chunks.push(data));
          res.on('end',()=>box.data.push({media:m.media,bytes:Buffer.concat(chunks),headers:res.headers,code:res.statusCode}));
        }).on('error',e=>box.failures.push(e)));
      };
      if(!box.hold)box.load();
    }else if(active&&m.mediaSessionId===active.mediaSessionId){
      if(m.type==='SEEK'){
        active.currentTime=m.currentTime;
        active.playerState=m.resumeState==='PLAYBACK_START'?'PLAYING':'PAUSED';
      }
      if(m.type==='PLAY')active.playerState='PLAYING';
      if(m.type==='PAUSE')active.playerState='PAUSED';
      if(m.type==='STOP'){active.playerState='IDLE';active.idleReason='CANCELLED'}
      if(m.type==='SET_VOLUME')active.volume=m.volume;
      send({type:'MEDIA_STATUS',status:[active]});
    }
  });
  await new Promise(resolve=>server.listen(0,host,resolve));
  box.device={host,port:server.server.address().port,name:'Salón'};
  box.close=()=>{for(const r of box.requests)r.destroy();server.close()};
  return box;
};
