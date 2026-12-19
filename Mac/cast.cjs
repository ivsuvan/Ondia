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

function createCast({emit,find=discover}){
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
    clearTimeout(s.timer);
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
  function start({id,session,rate},track){
    const device=devices.get(id);
    if(!device||device.expires<Date.now())throw Error('Vuelve a buscar el dispositivo en la red local.');
    if(typeof session!=='string'||!/^[\w-]{1,64}$/.test(session)||!Number.isInteger(rate)||rate<16000||rate>192000)
      throw Error('No se puede enviar el audio con este formato.');
    stop();
    return new Promise((resolve,reject)=>{
      const worker=new Worker(join(__dirname,'cast-worker.cjs'),{
        workerData:{host:device.host,port:device.port,rate,title:track.title,artist:track.artist},
        resourceLimits:{maxOldGenerationSizeMb:96}
      });
      const s=current={session,worker,resolve,reject,track:track.id,backlog:0};
      const fail=error=>{if(current===s)stop(session,error||'Se ha perdido la conexión con el receptor.')};
      s.timer=setTimeout(()=>fail('El receptor no ha podido reproducir la emisión. Revisa la red local y el cortafuegos.'),23000);
      worker.on('error',()=>fail());
      worker.once('exit',()=>fail());
      worker.on('message',m=>{
        if(current!==s)return;
        if(m.ready){s.ready=true;clearTimeout(s.timer);resolve(true)}
        if(m.error)fail(m.error);
        if(m.ack)s.backlog--;
      });
    });
  }
  function audio({session,pcm}){
    if(!current||current.session!==session||!(pcm instanceof Int16Array)||pcm.length!==9216)return;
    if(current.backlog>=12){stop(session,'No se ha podido mantener el ritmo de la emisión.');return}
    current.backlog++;
    current.worker.postMessage({pcm},[pcm.buffer]);
  }
  function update({id,title,artist}){
    if(!current||id===current.track)return;
    current.track=id;current.worker.postMessage({title,artist});
  }
  function close(){
    scan?.abort();scan=null;devices.clear();stop();
  }
  return {search,start,audio,stop,close,update};
}
module.exports={createCast,discover};
