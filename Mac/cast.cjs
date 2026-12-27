'use strict';
const {Worker}=require('node:worker_threads');
const {join}=require('node:path');
const {randomUUID}=require('node:crypto');
const os=require('node:os');
const net=require('node:net');
const target='_googlecast._tcp.local';
const number=ip=>ip.split('.').reduce((n,p)=>n*256+Number(p),0);
function onLink(host,nics){
  if(!net.isIPv4(host)||/^(0|127|22[4-9]|23\d|24\d|25\d)\./.test(host))return false;
  return nics.some(n=>!n.internal&&n.family==='IPv4'&&n.address!==host&&number(n.netmask)!==0&&
    ((number(n.address)^number(host)) & number(n.netmask))===0);
}
// Solo la dirección de origen del anuncio puede recibir audio. No seguimos
// nombres DNS ni direcciones devueltas en registros adicionales de terceros.
function discover(signal,{socket=require('multicast-dns'),nics=Object.values(os.networkInterfaces()).flat(),delay=3700}={}){
  return new Promise((resolve,reject)=>{
    const mdns=socket({loopback:false}),devices=new Map(),requested=new Set();
    const question=()=>mdns.query(target,'PTR');
    let ended=false;
    const retry=setTimeout(question,1560),timeout=setTimeout(done,delay);
    signal.addEventListener('abort',cancel,{once:true});
    function cancel(){done()}
    function done(error){
      if(ended)return;
      ended=true;clearTimeout(retry);clearTimeout(timeout);
      signal.removeEventListener('abort',cancel);
      try{mdns.destroy()}catch{}
      if(error)reject(Error('Revisa el permiso de red local de Ondia.'));
      else resolve([...devices.values()].filter(d=>d.port&&d.name));
    }
    mdns.on('error',done);
    mdns.on('warning',error=>{if(['EACCES','EPERM'].includes(error.code))done(error)});
    mdns.on('response',(packet,info)=>{
      const host=info.address;
      if(ended||!onLink(host,nics))return;
      for(const {name,type,data,ttl} of [...packet.answers,...packet.additionals]){
        const key=name.toLowerCase();
        if(!key.endsWith('.'+target)||!['SRV','TXT'].includes(type))continue;
        const id=host+'/'+key;
        if(!ttl){devices.delete(id);continue}
        if(devices.size>=128&&!devices.has(id))continue;
        const entry=devices.get(id)||{host};
        // Los grupos de altavoces publican un puerto alto asignado por Cast.
        if(type==='SRV'&&(data.port===8009||data.port>=32768))entry.port=data.port;
        if(type==='TXT'){
          const fields=data.map(v=>v.toString('utf8'));
          const fn=fields.find(v=>v.startsWith('fn='))||fields.find(v=>v.startsWith('md='));
          if(fn)entry.name=fn.slice(3).replace(/[\x00-\x1f\x7f<>\u202a-\u202e\u2066-\u2069]/g,'').trim().slice(0,96);
        }
        devices.set(id,entry);
      }
      for(const a of packet.answers.slice(0,16)){
        if(a.type!=='PTR'||a.name.toLowerCase()!==target||!a.ttl)continue;
        const name=a.data.toLowerCase(),d=devices.get(host+'/'+name);
        if(!name.endsWith('.'+target)||Buffer.byteLength(name)>240||d?.port&&d.name)continue;
        if(requested.size>=128||requested.has(name))continue;
        requested.add(name);
        mdns.query([{name,type:'SRV'},{name,type:'TXT'}]);
      }
    });
    question();
  });
}

function createCast({emit,find=discover,media}){
  const devices=new Map();
  let scan,current;
  async function search(){
    scan?.abort();
    const job=scan=new AbortController();
    const found=await find(job.signal);
    if(scan!==job)return [];
    scan=null;devices.clear();
    return found.sort((a,b)=>a.name.localeCompare(b.name,'es')).map(d=>{
      const id=randomUUID();devices.set(id,{...d,expires:Date.now()+180000});
      return {id,name:d.name};
    });
  }
  function stop(session,error){
    const s=current;
    if(!s||(session&&s.session!==session))return;
    current=null;
    clearTimeout(s.timer);s.relay?.close();
    if(error){
      if(s.ready)emit('castLost',{session:s.session,error});
      else s.reject(Error(error));
    }else s.resolve(false);
    if(s.worker.threadId===-1)return;
    // Una orden de parada termina cuando el hilo ya ha cerrado el servidor.
    return new Promise(done=>{
      const kill=setTimeout(()=>s.worker.terminate(),500);
      s.worker.once('exit',()=>{clearTimeout(kill);done()});
      s.worker.postMessage({stop:true});
    });
  }
  function start({id,session,mode,rate},track={}){
    const tracks=mode==='tracks';
    const device=devices.get(id);
    if(!device||device.expires<Date.now())throw Error('Vuelve a buscar el dispositivo en la red local.');
    if(typeof session!=='string'||!/^[\w-]{1,64}$/.test(session)||!tracks&&(!Number.isInteger(rate)||rate<16000||rate>192000))
      throw Error('No se puede enviar el audio con este formato.');
    stop();
    return new Promise((resolve,reject)=>{
      const worker=new Worker(join(__dirname,tracks?'cast-track-worker.cjs':'cast-worker.cjs'),{
        workerData:{host:device.host,port:device.port,...(tracks?{}:{rate,title:track.title,artist:track.artist})},
        resourceLimits:{maxOldGenerationSizeMb:96}
      });
      const s=current={session,worker,resolve,reject,track:track.id,backlog:0};
      const fail=error=>{if(current===s)stop(session,error||'Se ha perdido la conexión con el receptor.')};
      const ready=()=>{if(current===s){s.ready=true;clearTimeout(s.timer);resolve(true)}};
      if(tracks)s.relay=require('./cast-tracks.cjs').createRelay(device.host,media,()=>fail('Revisa el acceso a la red local del Mac.'));
      s.timer=setTimeout(()=>fail('El receptor no ha podido reproducir la emisión. Revisa la red local y el cortafuegos.'),23000);
      worker.on('error',()=>fail());
      worker.once('exit',()=>fail());
      worker.on('message',m=>{
        if(current!==s)return;
        if(tracks&&m.address)s.relay.listen(m.address,ready);
        if(tracks&&m.track&&m.track.serial===s.active){
          if(['ended','error'].includes(m.track.state)){
            s.relay.revoke(s.active);s.active=null;
          }
          emit('castTrack',{...m.track,session});
        }
        if(!tracks&&m.ready)ready();
        if(m.error)fail(m.error);
        if(m.ack)s.backlog--;
      });
    });
  }
  const ms=v=>Number.isFinite(v)?Math.max(0,Math.min(2147483647,Math.round(v))):0;
  const level=v=>Number.isFinite(v)?Math.max(0,Math.min(1,v)):undefined;
  async function track(p){
    const s=current;
    if(!s?.relay||!s.ready||s.session!==p.session)return false;
    const {serial}=p;
    if(!Number.isSafeInteger(serial)||serial<1||serial<=s.latest)return false;
    s.latest=s.active=serial;
    const duration=ms(p.duration),position=Math.min(ms(p.position),duration||Infinity);
    s.worker.postMessage({prepare:{serial,duration,position,playing:p.playing!==false,volume:level(p.volume),
      title:String(p.title||'').slice(0,200),artist:String(p.artist||'').slice(0,200)}});
    try{
      const load=await s.relay.publish(p);
      if(!load||current!==s||s.active!==serial)return false;
      s.worker.postMessage({serial,load});
      return true;
    }catch(error){
      if(current!==s||s.active!==serial)return false;
      control({session:p.session,serial,action:'stop'});
      throw error;
    }
  }
  function control({session,serial,action,position,playing,volume}){
    const s=current;
    if(!s?.relay||!s.ready||s.session!==session||!s.active||serial!==s.active)return false;
    if(!['play','pause','seek','stop','volume'].includes(action))return false;
    if(action==='seek'&&!Number.isFinite(position)||action==='volume'&&!Number.isFinite(volume))return false;
    if(action==='stop'){s.relay.revoke(serial);s.active=null}
    s.worker.postMessage({serial,action,position:ms(position),playing:typeof playing==='boolean'?playing:undefined,volume:level(volume)});
    return true;
  }
  function audio({session,pcm}){
    if(!current||current.relay||current.session!==session||!(pcm instanceof Int16Array)||pcm.length!==9216)return;
    if(current.backlog>=12){stop(session,'No se ha podido mantener el ritmo de la emisión.');return}
    current.backlog++;
    current.worker.postMessage({pcm},[pcm.buffer]);
  }
  function update({id,title,artist}){
    if(!current||current.relay||id===current.track)return;
    current.track=id;current.worker.postMessage({title,artist});
  }
  function close(){
    scan?.abort();scan=null;devices.clear();stop();
  }
  return {search,start,audio,track,control,stop,close,update};
}
module.exports={createCast,discover};
