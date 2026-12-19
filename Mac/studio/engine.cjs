'use strict';
const {join}=require('node:path');
const {spawn}=require('node:child_process');
const files=require('./install.cjs');
const {randomUUID}=require('node:crypto');

function pcmInfo(buf){
 if(!Buffer.isBuffer(buf)||buf.length<46||buf.toString('ascii',0,4)!=='RIFF'||buf.toString('ascii',8,12)!=='WAVE')throw Error('La muestra de voz no se ha podido abrir.');
 let rate=0;
 for(let p=12;p+8<=buf.length;){
  const key=buf.toString('ascii',p,p+4),size=buf.readUInt32LE(p+4);p+=8;
  if(p+size>buf.length)break;
  if(key==='fmt '&&size>=16&&[1,65534].includes(buf.readUInt16LE(p))&&buf.readUInt16LE(p+2)===1&&buf.readUInt16LE(p+14)===16){
   rate=buf.readUInt32LE(p+4);
  }
  if(key==='data'&&rate>=8000&&rate<=96000&&size>0&&size%2===0){
   return {rate,duration:size/(2*rate),offset:p,size};
  }
  p+=size+(size&1);
 }
 throw Error('Se esperaba una voz en formato WAV.');
}
function audioInfo(buf){
 const {rate,duration,offset,size}=pcmInfo(buf);
 let energy=0;
 for(let j=offset;j<offset+size;j+=2)energy+=buf.readInt16LE(j)**2;
 if(energy/(size/2)<20**2)throw Error('La muestra apenas se oye. Acerca el micrófono y vuelve a grabar.');
 return {rate,duration};
}

const stopped=()=>new DOMException('Locución cancelada.','AbortError');
const timeout='VoxCPM2 ha tardado demasiado. Se ha liberado el motor. Prueba con una frase más corta.';
const limits={load:150000,inactive:75000,total:220000,cancel:7000,idle:480000};

// Varias peticiones pueden sucederse mientras el único modelo se está
// cargando. Cancelar la espera de una pista no interrumpe la carga común.
async function ready(promise,signal){
 if(!signal)return promise;
 let cancel;
 const abort=new Promise((_,reject)=>{
  cancel=()=>reject(stopped());
  signal.addEventListener('abort',cancel,{once:true});
  if(signal.aborted)cancel();
 });
 try{return await Promise.race([promise,abort])}
 finally{signal.removeEventListener('abort',cancel)}
}

class VoiceWorker{
 constructor(dir,report=()=>{},launch=spawn,timing={}){
  this.dir=dir;this.report=report;this.launch=launch;this.limits={...limits,...timing};
 }
 quit(reason='Se ha detenido el motor de voz.'){
  clearTimeout(this.idle);
  const old=this.session;if(!old)return;
  this.session=null;
  old.pending?.reject(Error(reason));
  old.proc.stdin.destroy();old.control?.destroy();old.proc.kill('SIGKILL');
  this.report('');
 }
 wait(s,id,duration,signal){
  const {inactive,cancel}=this.limits;
  return new Promise((resolve,reject)=>{
   const expired=()=>{if(this.session===s&&s.pending===p)this.quit(timeout)};
   const deadline=setTimeout(expired,Math.max(1,duration));
   let alarm,aborted=false;
   const release=()=>{
    clearTimeout(alarm);clearTimeout(deadline);
    signal?.removeEventListener('abort',interrupt);
    if(s.pending===p)s.pending=null;
   };
   // No ceder el turno hasta que Python confirme la cancelación. Si el
   // cálculo nativo no responde, solo se descarta este proceso.
   const interrupt=()=>{
    if(s.pending!==p||aborted)return;
    aborted=true;clearTimeout(alarm);
    if(!s.canCancel||!s.control?.writable)return this.quit();
    alarm=setTimeout(expired,cancel);
    try{s.control.write(id+'\n')}catch{this.quit()}
   };
   const p=s.pending={
    id,
    resolve:v=>{release();if(aborted)reject(stopped());else resolve(v)},
    reject:e=>{release();reject(aborted?stopped():e)},
    progress:m=>{
     if(aborted)return;
     clearTimeout(alarm);alarm=setTimeout(expired,inactive);
     if(!m)return;
     const device=s.device==='mps'?'GPU del Mac':'CPU';
     const part=m.parts>1?' · Tramo '+m.part+' de '+m.parts:'';
     const step=m.step>0?' · Paso '+m.step:'';
     if(m.phase==='reference')this.report('Preparando el timbre de la voz…');
     else if(m.phase==='encode')this.report('Ajustando el audio…');
     else this.report('Generando en la '+device+part+step+'…');
    }
   };
   if(id)p.progress();
   signal?.addEventListener('abort',interrupt,{once:true});
  });
 }
 start(){
  const root=this.dir;
  // El descriptor 3 es un canal privado para los identificadores que
  // caducan durante la inferencia. Nunca contiene voz ni texto del DJ.
  const proc=this.launch(files.python(root),['-I','-B','-u',join(__dirname,'worker.py'),files.model(root),'3'],
   {env:files.env(root),cwd:root,stdio:['pipe','pipe','ignore','pipe'],shell:false});
  const session=this.session={proc,line:'',control:proc.stdio?.[3]};
  const failed=()=>{if(this.session===session)this.quit('No se pudo ejecutar VoxCPM2. Comprueba la memoria libre o reinstala el motor.')};
  proc.on('error',failed);proc.on('close',failed);proc.stdin.on('error',failed);
  session.control?.on('error',failed);
  proc.stdout.setEncoding('utf8');
  proc.stdout.on('data',part=>{
   if(this.session!==session)return;
   session.line+=part;
   if(session.line.length>10*1024*1024)return failed();
   for(let i;(i=session.line.indexOf('\n'))>=0;){
    const l=session.line.slice(0,i);session.line=session.line.slice(i+1);
    let response;
    try{response=JSON.parse(l)}catch{return failed()}
    const pending=session.pending;
    if(!pending||!response||typeof response!=='object'||pending.id&&response.id!==pending.id)return failed();
    if(response.error){
     const text=String(response.error).slice(0,200);
     if(!pending.id||response.restart===true){this.quit(text);return}
     pending.reject(Error(text));continue;
    }
    if(!pending.id){
     if(!response.ready)return failed();
     session.device=response.device;
     session.canCancel=response.canCancel===true;
    }else if(response.phase){pending.progress(response);continue}
    else if(response.cancelled){pending.reject(stopped());continue}
    pending.resolve(response);
   }
  });
  session.ready=this.wait(session,null,this.limits.load);
  return session;
 }
 async generate(args,signal){
  signal?.throwIfAborted();
  if(this.busy)throw Error('El motor de voz está ocupado.');
  this.busy=true;clearTimeout(this.idle);
  const start=Date.now();
  try{
   const s=this.session||this.start();
   if(!s.device)this.report('Cargando VoxCPM2 en memoria…');
   await ready(s.ready,signal);
   signal?.throwIfAborted();
   if(this.session!==s)throw stopped();
   const id=randomUUID(),data=JSON.stringify({...args,id})+'\n';
   this.report(s.device==='mps'?'Generando en la GPU del Mac…':'Generando en la CPU…');
   signal?.throwIfAborted();
   const answer=this.wait(s,id,this.limits.total-(Date.now()-start),signal);
   try{s.proc.stdin.write(data)}catch{this.quit()}
   const out=await answer;
   signal?.throwIfAborted();
   const wav=Buffer.from(out.wav||'','base64');
   if(wav.length>7*1024*1024||audioInfo(wav).duration<.15)throw Error('La voz recibida está incompleta.');
   return wav;
  }finally{
   this.busy=false;this.report('');
   if(this.session){this.idle=setTimeout(()=>this.quit(),this.limits.idle);this.idle.unref()}
  }
 }
}
module.exports={audioInfo,pcmInfo,VoiceWorker};
