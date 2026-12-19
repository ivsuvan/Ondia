'use strict';
const http=require('node:http'),os=require('node:os'),net=require('node:net');
const {randomBytes,timingSafeEqual}=require('node:crypto');
const token=()=>randomBytes(18).toString('base64url');
function privateIP(ip){
 if(!net.isIPv4(ip))return false;
 const [a,b]=ip.split('.').map(Number);
 return a===10||a===192&&b===168||a===172&&b>=16&&b<=31||a===100&&b>=64&&b<128;
}
function addresses(){
 try{ return Array.from(new Set(Object.values(os.networkInterfaces()).flat().filter(a=>!a.internal&&privateIP(a.address)).map(a=>a.address))); } catch { return [] }
}
function authorized(header,secret){
 if(!header||!secret)return false;
 const actual=Buffer.from(header),target=Buffer.from('Bearer '+secret);
 return actual.length===target.length&&timingSafeEqual(actual,target);
}
function speechRequest(p){
 if(!p||typeof p.input!=='string'||!p.input.trim()||p.input.length>1000||
    p.response_format&&p.response_format!=='wav'||p.voice&&typeof p.voice!=='string'||
    p.speed!=null&&(!Number.isFinite(p.speed)||p.speed<.8||p.speed>1.25))return null;
 const voice=p.voice||'default';
 if(!/^[a-z0-9_]{1,48}$/.test(voice))return null;
 const clean=s=>s.replace(/[\p{C}\s]+/gu,' ').replace(/[()（）]/g,' ').trim();
 const text=clean(p.input);
 if(!/[\p{L}\d]/u.test(text))return null;
 return {voice,text,speed:p.speed??1,instructions:typeof p.instructions==='string'?clean(p.instructions).slice(0,350):''};
}
function openServer({host,port=3976,voices,render}){
 return new Promise((resolve,reject)=>{
  const secret=token(),isLocal=host==='127.0.0.1';
  if(!isLocal&&!addresses().includes(host))return reject(Error('Selecciona una dirección privada de este Mac.'));
  let active=0,ended=false;
  const srv=http.createServer({maxHeaderSize:4096,requestTimeout:12000,headersTimeout:12000},async(req,res)=>{
   const send=(status,value={})=>{
    if(res.destroyed||res.headersSent)return;
    const audio=Buffer.isBuffer(value),data=audio?value:Buffer.from(JSON.stringify(value));
    res.writeHead(status,{'Content-Type':audio?'audio/wav':'application/json','Content-Length':data.length,
     'Cache-Control':'no-store','X-Content-Type-Options':'nosniff',Connection:'close'});
    res.end(data)
   };
   if(ended||(!isLocal&&!privateIP(req.socket.remoteAddress))||req.headers.origin||
      !authorized(req.headers.authorization,secret))return send(401);
   if(req.method==='GET'&&req.url==='/v1/audio/voices')return send(200,{ondia:true,voices:voices()});
   if(req.method!=='POST'||req.url!=='/v1/audio/speech')return send(404);
   if(!/^application\/json(?:\s*;|$)/i.test(req.headers['content-type']||''))return send(415);
   if(active>=(isLocal?5:2))return send(429);
   active++;
   const abort=new AbortController();
   res.once('close',()=>abort.abort());
   try{
    let bytes=0;const chunks=[];
    for await(const buf of req){bytes+=buf.length;if(bytes>16384)return send(413);chunks.push(buf)}
    let args;try{args=speechRequest(JSON.parse(Buffer.concat(chunks).toString()))}catch{}
    if(!args||args.voice!=='default'&&!voices().some(v=>v.id===args.voice))return send(422);
    abort.signal.throwIfAborted();
    send(200,await render(args,abort.signal));
   }catch{send(503)}finally{active--}
  });
  const unbind=()=>{ended=true;srv.close();srv.closeAllConnections()};
  srv.maxConnections=12;srv.keepAliveTimeout=1000;
  srv.on('error',()=>{unbind();reject(Error('No se pudo abrir el puerto de voz. Comprueba si lo usa otra aplicación.'))});
  srv.listen({host,port,exclusive:true},()=>resolve({
   token:secret,url:'http://'+host+':'+srv.address().port,ondia:true,close:unbind
  }));
 });
}
module.exports={openServer,addresses,privateIP,authorized,speechRequest};

