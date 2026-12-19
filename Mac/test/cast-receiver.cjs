'use strict';
// Receptor de prueba. Usa el protocolo Cast v2 por TLS y abre la URL que
// reciba, siempre sobre loopback. Ninguna clave ni clip quedan guardados.
const {Server}=require('castv2');
const {execFileSync}=require('node:child_process');
const fs=require('node:fs'),os=require('node:os'),path=require('node:path'),http=require('node:http');
module.exports=async function receiver({icy=false,direct=false}={}){
  const dir=fs.mkdtempSync(path.join(os.tmpdir(),'ondia-cast-'));
  let server;
  try{
    const key=path.join(dir,'key');
    const cert=execFileSync('openssl',['req','-new','-x509','-nodes','-newkey','rsa:2048','-subj','/CN=localhost','-days','1','-keyout',key],{stdio:['ignore','pipe','pipe']});
    server=new Server({cert,key:fs.readFileSync(key)});
  }finally{fs.rmSync(dir,{recursive:true,force:true})}
  const host='127.0.0.1';
  const session={appId:'CC1AD845',sessionId:'session-1',transportId:'transport-1'};
  const test={packets:[],requests:[],failures:[],chunks:[],loads:[],pause:null};
  server.on('message',(id,src,dest,ns,data)=>{
    const m=JSON.parse(data);
    test.packets.push(m.type);
    const reply=payload=>{
      if(server.clients[id])server.send(id,dest,src,ns,JSON.stringify({requestId:m.requestId,...payload}));
    };
    if(m.type==='PING')reply({type:'PONG'});
    if(m.type==='LAUNCH')reply({type:'RECEIVER_STATUS',status:{applications:[session]}});
    if(m.type==='LOAD'){
      test.loads.push(m);
      const url=new URL(m.media.contentId);
      if(url.hostname!==host)throw Error('Dirección externa en la prueba');
      const status={mediaSessionId:7,playerState:'BUFFERING',media:m.media};
      reply({type:'MEDIA_STATUS',status:[status]});
      test.requests.push(http.get(url,{headers:{Range:'bytes=0-',...(icy?{'Icy-MetaData':'1'}:{})}},res=>{
        test.headers=res.headers;
        test.pause=()=>server.send(id,dest,direct?src:'*',ns,JSON.stringify({type:'MEDIA_STATUS',status:[{...status,playerState:'PAUSED'}]}));
        res.once('data',()=>server.send(id,dest,direct?src:'*',ns,JSON.stringify({type:'MEDIA_STATUS',status:[{...status,playerState:'PLAYING'}]})));
        res.on('data',d=>test.chunks.push(d));
      }).on('error',err=>test.failures.push(err)));
    }
  });
  await new Promise(resolve=>server.listen(0,host,resolve));
  test.device={host,port:server.server.address().port,name:'Salón'};
  test.close=()=>{for(const r of test.requests)r.destroy();server.close()};
  return test;
};
